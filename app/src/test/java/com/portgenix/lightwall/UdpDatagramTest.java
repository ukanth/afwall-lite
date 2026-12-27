package com.portgenix.lightwall;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class UdpDatagramTest {

    private static final int APP = 0x0A000002;    // 10.0.0.2
    private static final int SERVER = 0xC8080808; // 200.8.8.8: top bit set on purpose
    private static final byte[] QUERY = "query".getBytes(StandardCharsets.US_ASCII);

    /** App port 60000 to server port 53, with the given number of IP option words. */
    private static ByteBuffer request(int optionWords) {
        int header = 20 + optionWords * 4;
        ByteBuffer b = ByteBuffer.allocate(header + 8 + QUERY.length);
        b.put((byte) (0x40 | header / 4)).put((byte) 0).putShort((short) b.capacity());
        b.putShort((short) 7).putShort((short) 0x4000);
        b.put((byte) 64).put((byte) 17).putShort((short) 0).putInt(APP).putInt(SERVER);
        b.position(header);
        b.putShort((short) 60000).putShort((short) 53)
                .putShort((short) (8 + QUERY.length)).putShort((short) 0).put(QUERY);
        return b;
    }

    private static UdpDatagram parse(ByteBuffer b) {
        return UdpDatagram.parse(b, b.capacity());
    }

    @Test
    public void readsEndpointsAndPayload() {
        for (int options : new int[] {0, 1, 10}) {
            ByteBuffer b = request(options);
            UdpDatagram d = parse(b);
            assertNotNull(d);
            assertEquals(new UdpDatagram.Endpoints(APP, 60000, SERVER, 53), d.endpoints);
            assertEquals(28 + options * 4, d.payloadOffset);
            assertEquals(QUERY.length, d.payloadLength);
        }
        assertArrayEquals(new byte[] {(byte) 200, 8, 8, 8},
                parse(request(0)).endpoints.remoteAddressBytes());
    }

    @Test
    public void ignoresBytesAfterThePacket() {
        ByteBuffer padded = ByteBuffer.allocate(200).put(request(0).array());
        assertEquals(QUERY.length, UdpDatagram.parse(padded, 200).payloadLength);
    }

    @Test
    public void rejectsEveryTruncation() {
        ByteBuffer b = request(1);
        for (int length = 0; length < b.capacity(); length++) {
            assertNull("length " + length, UdpDatagram.parse(b, length));
        }
    }

    @Test
    public void rejectsOtherAndMalformedPackets() {
        assertNull("IPv6", parse(request(0).put(0, (byte) 0x65)));
        assertNull("TCP", parse(request(0).put(9, (byte) 6)));
        assertNull("short IP header", parse(request(0).put(0, (byte) 0x44)));
        assertNull("IP header past the end", parse(request(0).put(0, (byte) 0x4F)));
        assertNull("total length past the end", parse(request(0).putShort(2, (short) 0xFFFF)));
        assertNull("UDP length too small", parse(request(0).putShort(24, (short) 7)));
        assertNull("UDP length too big", parse(request(0).putShort(24, (short) 500)));
    }

    @Test
    public void rejectsFragments() {
        assertNull("first", parse(request(0).putShort(6, (short) 0x2000)));
        assertNull("later", parse(request(0).putShort(6, (short) 0x0010)));
    }

    @Test
    public void randomBytesNeverThrowOrPointOutsideThePacket() {
        java.util.Random random = new java.util.Random(1);
        for (int i = 0; i < 200_000; i++) {
            byte[] bytes = new byte[random.nextInt(80)];
            random.nextBytes(bytes);
            if (bytes.length > 9) { // get past the first checks most of the time
                bytes[0] = (byte) (0x40 | bytes[0] & 0x0F);
                bytes[9] = 17;
                bytes[2] = 0;
                bytes[6] = bytes[7] = 0;
            }
            UdpDatagram d = UdpDatagram.parse(ByteBuffer.wrap(bytes), bytes.length);
            if (d != null) assertTrue(d.payloadOffset + d.payloadLength <= bytes.length);
        }
    }

    @Test
    public void replyGoesBackWithValidChecksums() {
        UdpDatagram.Endpoints endpoints = parse(request(0)).endpoints;
        for (int size : new int[] {0, 1, 2, 511, 1400, UdpDatagram.MAX_REPLY_PAYLOAD}) {
            ByteBuffer out = ByteBuffer.allocate(0xFFFF);
            for (int i = 0; i < size; i++) out.put(28 + i, (byte) (i * 31));
            for (int i = 0; i < 28; i++) out.put(i, (byte) 0xAA); // left over from earlier packets

            int total = UdpDatagram.writeReplyHeaders(out, endpoints, size);
            assertEquals(28 + size, total);

            UdpDatagram reply = UdpDatagram.parse(out, total);
            assertNotNull(reply);
            assertEquals(new UdpDatagram.Endpoints(SERVER, 53, APP, 60000), reply.endpoints);
            assertEquals(28, reply.payloadOffset);
            assertEquals(size, reply.payloadLength);
            // A checksum over data that includes its own checksum comes out as zero
            assertEquals(0, onesComplement(0, out, 0, 20));
            assertEquals(0, onesComplement(17 + 8 + size, out, 12, 16 + size));
            assertNotEquals("0 would mean no checksum", 0, out.getShort(26));
            for (int i = 0; i < size; i++) assertEquals((byte) (i * 31), out.get(28 + i));
        }
    }

    /** Written separately from the production checksum so that it can catch mistakes in it. */
    private static int onesComplement(long sum, ByteBuffer b, int from, int length) {
        for (int i = 0; i < length; i++) {
            int value = b.get(from + i) & 0xFF;
            sum += i % 2 == 0 ? value * 256L : value;
        }
        int remainder = (int) (sum % 0xFFFF);
        return remainder == 0 ? 0 : 0xFFFF - remainder;
    }

    @Test
    public void exchangesAreToldApartByEveryEndpointField() {
        UdpDatagram.Endpoints e = new UdpDatagram.Endpoints(1, 2, 3, 4);
        assertEquals(e, new UdpDatagram.Endpoints(1, 2, 3, 4));
        assertEquals(e.hashCode(), new UdpDatagram.Endpoints(1, 2, 3, 4).hashCode());
        assertNotEquals(e, new UdpDatagram.Endpoints(9, 2, 3, 4));
        assertNotEquals(e, new UdpDatagram.Endpoints(1, 9, 3, 4));
        assertNotEquals(e, new UdpDatagram.Endpoints(1, 2, 9, 4));
        assertNotEquals(e, new UdpDatagram.Endpoints(1, 2, 3, 9));
    }

    @Test
    public void onlySystemServicePortsAreRelayed() {
        assertTrue(BlockingTunnel.isRelayed(53));
        assertTrue(BlockingTunnel.isRelayed(123));
        assertTrue(BlockingTunnel.isRelayed(5353));
        assertFalse(BlockingTunnel.isRelayed(443));
        assertFalse(BlockingTunnel.isRelayed(0));
    }
}
