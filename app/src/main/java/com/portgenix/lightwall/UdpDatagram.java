package com.portgenix.lightwall;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** An unfragmented IPv4 UDP packet (RFC 791, RFC 768), and the builder for its replies. */
final class UdpDatagram {

    /** IPv4 header without options plus UDP header: where a reply's payload starts. */
    static final int REPLY_PAYLOAD_OFFSET = 28;
    static final int MAX_REPLY_PAYLOAD = 0xFFFF - REPLY_PAYLOAD_OFFSET;

    private static final int IP_HEADER = 20;
    private static final int UDP_HEADER = 8;
    private static final int FRAGMENT_BITS = 0x3FFF; // "more fragments" flag and offset

    final Endpoints endpoints;
    final int payloadOffset;
    final int payloadLength;

    private UdpDatagram(Endpoints endpoints, int payloadOffset, int payloadLength) {
        this.endpoints = endpoints;
        this.payloadOffset = payloadOffset;
        this.payloadLength = payloadLength;
    }

    /** Reads the packet in [0, length); null if it is anything else, fragmented or malformed. */
    static UdpDatagram parse(ByteBuffer packet, int length) {
        if (length < IP_HEADER + UDP_HEADER) return null;
        int first = packet.get(0) & 0xFF;
        if (first >> 4 != 4 || packet.get(9) != BlockedPacket.PROTO_UDP) return null;

        int udp = (first & 0x0F) * 4;
        int total = u16(packet, 2);
        if (udp < IP_HEADER || total > length || total < udp + UDP_HEADER) return null;
        if ((u16(packet, 6) & FRAGMENT_BITS) != 0) return null;

        int udpLength = u16(packet, udp + 4);
        if (udpLength < UDP_HEADER || udp + udpLength > total) return null;

        Endpoints endpoints = new Endpoints(packet.getInt(12), u16(packet, udp),
                packet.getInt(16), u16(packet, udp + 2));
        return new UdpDatagram(endpoints, udp + UDP_HEADER, udpLength - UDP_HEADER);
    }

    /**
     * Puts headers in front of a reply payload already stored at {@link #REPLY_PAYLOAD_OFFSET}.
     * @param request endpoints of the packet being answered; the reply travels the other way
     * @return total packet length
     */
    static int writeReplyHeaders(ByteBuffer out, Endpoints request, int payloadLength) {
        int udpLength = UDP_HEADER + payloadLength;
        int total = IP_HEADER + udpLength;

        out.putInt(0, 0x45000000 | total);          // version, header length, total length
        out.putInt(4, 0x00004000);                  // no id, don't fragment
        out.putInt(8, 64 << 24 | BlockedPacket.PROTO_UDP << 16); // TTL, protocol, checksum 0
        out.putInt(12, request.remoteAddress);
        out.putInt(16, request.localAddress);
        out.putShort(10, (short) BlockedPacket.checksum(0, out, 0, IP_HEADER));

        out.putShort(IP_HEADER, (short) request.remotePort);
        out.putShort(IP_HEADER + 2, (short) request.localPort);
        out.putInt(IP_HEADER + 4, udpLength << 16); // length, checksum 0
        // The pseudo-header's addresses sit right before the UDP header, so sum them together
        int sum = BlockedPacket.checksum(BlockedPacket.PROTO_UDP + udpLength, out, 12, 8 + udpLength);
        out.putShort(IP_HEADER + 6, (short) (sum == 0 ? 0xFFFF : sum)); // 0 means "no checksum"
        return total;
    }

    private static int u16(ByteBuffer buffer, int index) {
        return buffer.getShort(index) & 0xFFFF;
    }

    /** The app's side (local) and the server's side (remote) of an exchange. */
    static final class Endpoints {
        final int localAddress;
        final int localPort;
        final int remoteAddress;
        final int remotePort;

        Endpoints(int localAddress, int localPort, int remoteAddress, int remotePort) {
            this.localAddress = localAddress;
            this.localPort = localPort;
            this.remoteAddress = remoteAddress;
            this.remotePort = remotePort;
        }

        byte[] remoteAddressBytes() {
            return ByteBuffer.allocate(4).putInt(remoteAddress).array();
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Endpoints)) return false;
            Endpoints o = (Endpoints) other;
            return localAddress == o.localAddress && localPort == o.localPort
                    && remoteAddress == o.remoteAddress && remotePort == o.remotePort;
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(new int[] {localAddress, localPort, remoteAddress, remotePort});
        }
    }
}
