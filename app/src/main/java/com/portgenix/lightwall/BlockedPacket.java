package com.portgenix.lightwall;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;

/**
 * Minimal view of a packet read from the VPN interface that is about to be dropped,
 * parsed straight from the raw bytes.
 *
 * Also builds the TCP reset sent back for a blocked connection attempt: without it the
 * app sees a silent drop and keeps retransmitting SYNs with backoff for a minute or more
 * (holding wakelocks and stalling UI); with it, connect() fails immediately.
 */
final class BlockedPacket {

    static final int PROTO_ICMP = 1;
    static final int PROTO_TCP = 6;
    static final int PROTO_UDP = 17;
    static final int PROTO_ICMPV6 = 58;

    private static final int TCP_FIN = 0x01;
    private static final int TCP_SYN = 0x02;
    private static final int TCP_RST = 0x04;
    private static final int TCP_ACK = 0x10;

    // IPv6 extension headers: hop-by-hop, routing, fragment, AH, destination options,
    // mobility, HIP, shim6
    private static final int IP6_FRAGMENT = 44;
    private static final int IP6_AUTH = 51;
    private static final int MAX_IP6_EXTENSIONS = 8;

    private static boolean isIp6Extension(int header) {
        switch (header) {
            case 0: case 43: case IP6_FRAGMENT: case IP6_AUTH: case 60: case 135: case 139: case 140:
                return true;
            default:
                return false;
        }
    }

    private static final int IP4_HEADER = 20;
    private static final int IP6_HEADER = 40;
    private static final int TCP_HEADER = 20;

    final int version;
    final int protocol;
    final byte[] sourceAddr;
    final byte[] destAddr;
    final int sourcePort;
    final int destPort;
    /** TCP only */
    final int tcpFlags;
    final long tcpSeq;
    /** TCP payload length, needed to acknowledge the segment being reset */
    final int tcpPayloadLength;

    private BlockedPacket(int version, int protocol, byte[] sourceAddr, byte[] destAddr,
                          int sourcePort, int destPort, int tcpFlags, long tcpSeq, int tcpPayloadLength) {
        this.version = version;
        this.protocol = protocol;
        this.sourceAddr = sourceAddr;
        this.destAddr = destAddr;
        this.sourcePort = sourcePort;
        this.destPort = destPort;
        this.tcpFlags = tcpFlags;
        this.tcpSeq = tcpSeq;
        this.tcpPayloadLength = tcpPayloadLength;
    }

    /** Parses an IPv4/IPv6 packet occupying [0, length) of the buffer; null if malformed. */
    static BlockedPacket parse(ByteBuffer buf, int length) {
        if (length < 1) return null;
        int version = (buf.get(0) >> 4) & 0x0F;
        int protocol;
        int l4;
        int totalLength;
        byte[] src;
        byte[] dst;
        if (version == 4) {
            if (length < IP4_HEADER) return null;
            int ihl = (buf.get(0) & 0x0F) * 4;
            if (ihl < IP4_HEADER || ihl > length) return null;
            protocol = buf.get(9) & 0xFF;
            src = bytes(buf, 12, 4);
            dst = bytes(buf, 16, 4);
            l4 = ihl;
            totalLength = Math.min(length, readU16(buf, 2));
        } else if (version == 6) {
            if (length < IP6_HEADER) return null;
            src = bytes(buf, 8, 16);
            dst = bytes(buf, 24, 16);
            totalLength = Math.min(length, IP6_HEADER + readU16(buf, 4));
            // Skip extension headers (e.g. hop-by-hop on MLD reports) to reach the real protocol
            protocol = buf.get(6) & 0xFF;
            l4 = IP6_HEADER;
            for (int i = 0; i < MAX_IP6_EXTENSIONS && isIp6Extension(protocol); i++) {
                if (totalLength < l4 + 8) return null;
                int next = buf.get(l4) & 0xFF;
                int extLength;
                if (protocol == IP6_FRAGMENT) {
                    // Later fragments carry no transport header: keep them as "fragment"
                    if ((readU16(buf, l4 + 2) & 0xFFF8) != 0) break;
                    extLength = 8;
                } else if (protocol == IP6_AUTH) {
                    extLength = ((buf.get(l4 + 1) & 0xFF) + 2) * 4;
                } else {
                    extLength = ((buf.get(l4 + 1) & 0xFF) + 1) * 8;
                }
                protocol = next;
                l4 += extLength;
            }
            if (l4 > totalLength) return null;
        } else {
            return null;
        }

        int sourcePort = 0, destPort = 0, flags = 0, payload = 0;
        long seq = 0;
        if (protocol == PROTO_TCP || protocol == PROTO_UDP) {
            if (totalLength < l4 + 4) return null;
            sourcePort = readU16(buf, l4);
            destPort = readU16(buf, l4 + 2);
        }
        if (protocol == PROTO_TCP) {
            if (totalLength < l4 + TCP_HEADER) return null;
            seq = buf.getInt(l4 + 4) & 0xFFFFFFFFL;
            int dataOffset = ((buf.get(l4 + 12) >> 4) & 0x0F) * 4;
            flags = buf.get(l4 + 13) & 0xFF;
            payload = Math.max(0, totalLength - l4 - dataOffset);
        }
        return new BlockedPacket(version, protocol, src, dst, sourcePort, destPort, flags, seq, payload);
    }

    boolean isTcp() { return protocol == PROTO_TCP; }
    boolean isUdp() { return protocol == PROTO_UDP; }

    /** A new outgoing connection attempt (SYN without ACK). */
    boolean isTcpSyn() {
        return isTcp() && (tcpFlags & TCP_SYN) != 0 && (tcpFlags & TCP_ACK) == 0;
    }

    /** Never answer a reset with a reset. */
    boolean shouldReset() {
        return isTcp() && (tcpFlags & TCP_RST) == 0;
    }

    InetAddress source() { return address(sourceAddr); }
    InetAddress destination() { return address(destAddr); }

    String protocolName() {
        switch (protocol) {
            case PROTO_TCP: return "TCP";
            case PROTO_UDP: return "UDP";
            case PROTO_ICMP:
            case PROTO_ICMPV6: return "ICMP";
            default: return "IP/" + protocol;
        }
    }

    /**
     * Writes a RST|ACK answering this TCP segment into {@code out}, from index 0 with the
     * position left at the end (not flipped), so the position is the packet length.
     * Addresses and ports are swapped; per RFC 793 the reset acknowledges everything the
     * segment occupied in sequence space, so the stack accepts it.
     */
    void writeReset(ByteBuffer out) {
        out.clear();
        long ack = tcpSeq + tcpPayloadLength
                + ((tcpFlags & TCP_SYN) != 0 ? 1 : 0)
                + ((tcpFlags & TCP_FIN) != 0 ? 1 : 0);
        int ipHeader = version == 4 ? IP4_HEADER : IP6_HEADER;
        int total = ipHeader + TCP_HEADER;

        if (version == 4) {
            out.put((byte) 0x45);
            out.put((byte) 0);
            out.putShort((short) total);
            out.putShort((short) 0);          // identification
            out.putShort((short) 0x4000);     // don't fragment
            out.put((byte) 64);               // TTL
            out.put((byte) PROTO_TCP);
            out.putShort((short) 0);          // checksum, filled below
            out.put(destAddr);
            out.put(sourceAddr);
            out.putShort(10, (short) checksum(0, out, 0, IP4_HEADER));
        } else {
            out.putInt(0x60000000);
            out.putShort((short) TCP_HEADER);
            out.put((byte) PROTO_TCP);
            out.put((byte) 64);               // hop limit
            out.put(destAddr);
            out.put(sourceAddr);
        }

        int tcp = out.position();
        out.putShort((short) destPort);
        out.putShort((short) sourcePort);
        out.putInt(0);                        // seq
        out.putInt((int) ack);
        out.put((byte) (5 << 4));             // data offset: 5 words
        out.put((byte) (TCP_RST | TCP_ACK));
        out.putShort((short) 0);              // window
        out.putShort((short) 0);              // checksum, filled below
        out.putShort((short) 0);              // urgent pointer

        // Pseudo-header: addresses, protocol, TCP length
        long sum = 0;
        sum = addWords(sum, destAddr);
        sum = addWords(sum, sourceAddr);
        sum += PROTO_TCP + TCP_HEADER;
        out.putShort(tcp + 16, (short) checksum(sum, out, tcp, TCP_HEADER));

        out.position(total);
    }

    private static long addWords(long sum, byte[] data) {
        for (int i = 0; i + 1 < data.length; i += 2) {
            sum += ((data[i] & 0xFF) << 8) | (data[i + 1] & 0xFF);
        }
        return sum;
    }

    /** Ones' complement checksum of buf[offset, offset+len) plus a precomputed partial sum. */
    static int checksum(long sum, ByteBuffer buf, int offset, int len) {
        int i = offset;
        for (; i + 1 < offset + len; i += 2) {
            sum += ((buf.get(i) & 0xFF) << 8) | (buf.get(i + 1) & 0xFF);
        }
        if (i < offset + len) sum += (buf.get(i) & 0xFF) << 8;
        while ((sum >> 16) != 0) sum = (sum & 0xFFFF) + (sum >> 16);
        return (int) (~sum & 0xFFFF);
    }

    private static int readU16(ByteBuffer buf, int index) {
        return ((buf.get(index) & 0xFF) << 8) | (buf.get(index + 1) & 0xFF);
    }

    private static byte[] bytes(ByteBuffer buf, int index, int len) {
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) out[i] = buf.get(index + i);
        return out;
    }

    private static InetAddress address(byte[] raw) {
        try {
            return InetAddress.getByAddress(raw); // literal bytes: no DNS lookup
        } catch (UnknownHostException e) {
            return null; // only for an invalid length, which parse() never produces
        }
    }
}
