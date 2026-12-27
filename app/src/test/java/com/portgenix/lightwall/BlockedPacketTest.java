package com.portgenix.lightwall;

import org.junit.Test;

import java.nio.ByteBuffer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BlockedPacketTest {

    private static final byte[] APP_V4 = {10, 0, 0, 2};
    private static final byte[] SERVER_V4 = {93, (byte) 184, (byte) 216, 34};

    /** IPv4 + TCP SYN from the app, seq 1000, no payload. */
    private static ByteBuffer tcpSyn4() {
        ByteBuffer b = ByteBuffer.allocate(16384);
        b.put((byte) 0x45).put((byte) 0).putShort((short) 40).putShort((short) 1)
                .putShort((short) 0x4000).put((byte) 64).put((byte) 6).putShort((short) 0)
                .put(APP_V4).put(SERVER_V4);
        b.putShort((short) 40000).putShort((short) 443).putInt(1000).putInt(0)
                .put((byte) 0x50).put((byte) 0x02).putShort((short) 65535)
                .putShort((short) 0).putShort((short) 0);
        b.flip();
        return b;
    }

    @Test
    public void parsesIpv4Syn() {
        BlockedPacket p = BlockedPacket.parse(tcpSyn4(), 40);
        assertNotNull(p);
        assertEquals(4, p.version);
        assertTrue(p.isTcpSyn());
        assertTrue(p.shouldReset());
        assertEquals(40000, p.sourcePort);
        assertEquals(443, p.destPort);
        assertEquals(1000, p.tcpSeq);
        assertEquals("TCP", p.protocolName());
    }

    @Test
    public void resetForIpv4SynIsValid() {
        BlockedPacket p = BlockedPacket.parse(tcpSyn4(), 40);
        ByteBuffer out = ByteBuffer.allocate(16384);
        p.writeReset(out);
        assertEquals(40, out.position()); // position is the packet length
        out.flip();

        BlockedPacket rst = BlockedPacket.parse(out, out.limit());
        assertNotNull(rst);
        // Addresses and ports swapped
        assertArrayEquals(SERVER_V4, rst.sourceAddr);
        assertArrayEquals(APP_V4, rst.destAddr);
        assertEquals(443, rst.sourcePort);
        assertEquals(40000, rst.destPort);
        // RST|ACK acknowledging the SYN
        assertEquals(0x14, rst.tcpFlags);
        assertEquals(1001, out.getInt(20 + 8) & 0xFFFFFFFFL);
        assertFalse(rst.shouldReset());

        // Checksums verify to zero
        assertEquals(0, BlockedPacket.checksum(0, out, 0, 20));
        long pseudo = sum(SERVER_V4) + sum(APP_V4) + 6 + 20;
        assertEquals(0, BlockedPacket.checksum(pseudo, out, 20, 20));
    }

    @Test
    public void resetAcknowledgesPayload() {
        ByteBuffer b = tcpSyn4();
        // Turn into ACK|PSH with 10 bytes payload
        b.putShort(2, (short) 50);
        b.put(33, (byte) 0x18);
        b.limit(50);
        BlockedPacket p = BlockedPacket.parse(b, 50);
        assertFalse(p.isTcpSyn());
        assertEquals(10, p.tcpPayloadLength);
        ByteBuffer out = ByteBuffer.allocate(100);
        p.writeReset(out);
        assertEquals(1010, out.getInt(28) & 0xFFFFFFFFL);
    }

    @Test
    public void resetForIpv6SynIsValid() {
        byte[] app = new byte[16];
        byte[] server = new byte[16];
        app[0] = (byte) 0xfd; app[15] = 1;
        server[0] = 0x20; server[1] = 0x01; server[15] = 0x55;
        ByteBuffer b = ByteBuffer.allocate(100);
        b.putInt(0x60000000).putShort((short) 20).put((byte) 6).put((byte) 64).put(app).put(server);
        b.putShort((short) 50000).putShort((short) 80).putInt(-1).putInt(0)
                .put((byte) 0x50).put((byte) 0x02).putShort((short) 1000)
                .putShort((short) 0).putShort((short) 0);
        b.flip();

        BlockedPacket p = BlockedPacket.parse(b, 60);
        assertNotNull(p);
        assertEquals(6, p.version);
        assertEquals(0xFFFFFFFFL, p.tcpSeq);

        ByteBuffer out = ByteBuffer.allocate(100);
        p.writeReset(out);
        assertEquals(60, out.position());
        out.flip();
        // seq + 1 wraps around
        assertEquals(0, out.getInt(40 + 8));
        long pseudo = sum(server) + sum(app) + 6 + 20;
        assertEquals(0, BlockedPacket.checksum(pseudo, out, 40, 20));
    }

    /** IPv6 header (next header 0 = hop-by-hop) + 8-byte hop-by-hop header + {@code l4}. */
    private static ByteBuffer ip6WithHopByHop(int l4Protocol, byte[] l4) {
        byte[] src = new byte[16];
        byte[] dst = new byte[16];
        src[0] = (byte) 0xfe; src[1] = (byte) 0x80; src[15] = 1;
        dst[0] = (byte) 0xff; dst[1] = 0x02; dst[15] = 0x16; // MLDv2 reports go to ff02::16
        ByteBuffer b = ByteBuffer.allocate(200);
        b.putInt(0x60000000).putShort((short) (8 + l4.length)).put((byte) 0).put((byte) 1)
                .put(src).put(dst);
        // Hop-by-hop: next header, length 0 (8 bytes), router alert option, padding
        b.put((byte) l4Protocol).put((byte) 0)
                .put((byte) 0x05).put((byte) 0x02).putShort((short) 0).put((byte) 1).put((byte) 0);
        b.put(l4);
        b.flip();
        return b;
    }

    @Test
    public void ipv6ExtensionHeadersAreSkipped() {
        // MLD report: ICMPv6 behind hop-by-hop, previously logged as protocol 0
        byte[] mld = {(byte) 143, 0, 0, 0, 0, 0, 0, 0};
        BlockedPacket p = BlockedPacket.parse(ip6WithHopByHop(58, mld), 40 + 8 + mld.length);
        assertNotNull(p);
        assertEquals(BlockedPacket.PROTO_ICMPV6, p.protocol);
        assertEquals("ICMP", p.protocolName());
    }

    @Test
    public void tcpBehindIpv6ExtensionHeaderParsesPorts() {
        ByteBuffer tcp = ByteBuffer.allocate(20);
        tcp.putShort((short) 50000).putShort((short) 443).putInt(7).putInt(0)
                .put((byte) 0x50).put((byte) 0x02).putShort((short) 1000)
                .putShort((short) 0).putShort((short) 0);
        BlockedPacket p = BlockedPacket.parse(ip6WithHopByHop(6, tcp.array()), 40 + 8 + 20);
        assertNotNull(p);
        assertTrue(p.isTcpSyn());
        assertEquals(50000, p.sourcePort);
        assertEquals(443, p.destPort);
        assertEquals(7, p.tcpSeq);
        assertEquals(0, p.tcpPayloadLength);
    }

    @Test
    public void laterIpv6FragmentsHaveNoTransportHeader() {
        // Fragment header with offset 1 (8 bytes in): no TCP header follows, so no reset
        byte[] frag = {6, 0, 0, 8, 0, 0, 0, 1, 1, 2, 3, 4, 5, 6, 7, 8};
        ByteBuffer b = ip6WithHopByHop(44, frag);
        BlockedPacket p = BlockedPacket.parse(b, 40 + 8 + frag.length);
        assertNotNull(p);
        assertEquals(44, p.protocol);
        assertFalse(p.shouldReset());
    }

    @Test
    public void rejectsTruncatedIpv6ExtensionChain() {
        byte[] mld = {(byte) 143, 0, 0, 0, 0, 0, 0, 0};
        assertNull(BlockedPacket.parse(ip6WithHopByHop(58, mld), 44)); // cut inside hop-by-hop
    }

    @Test
    public void rejectsTruncatedPackets() {
        assertNull(BlockedPacket.parse(tcpSyn4(), 10));
        assertNull(BlockedPacket.parse(tcpSyn4(), 30)); // IP header but no full TCP header
    }

    private static long sum(byte[] a) {
        long s = 0;
        for (int i = 0; i < a.length; i += 2) s += ((a[i] & 0xFF) << 8) | (a[i + 1] & 0xFF);
        return s;
    }
}
