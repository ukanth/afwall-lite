package com.portgenix.lightwall;

import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import android.util.Log;

import java.io.FileDescriptor;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Handles everything blocked apps send into the VPN interface: drops it, logs new attempts and
 * resets TCP connections so apps fail fast. DNS, NTP and mDNS are relayed instead, because the
 * system services behind them have no package that could be excluded from the VPN.
 *
 * A single thread sleeps in poll() on the interface, the relay sockets and a wake-up pipe, so an
 * idle firewall causes no wake-ups. The interface stays owned by the caller, which must call
 * {@link #stop()} before closing it.
 */
final class BlockingTunnel {

    private static final String TAG = "BlockingTunnel";

    private static final int DNS = 53;
    private static final int NTP = 123;
    private static final int MDNS = 5353;

    // SOCK_NONBLOCK; the same value on every Android ABI, but not in OsConstants on old versions
    private static final int NONBLOCKING = 0x800;

    private static final int MAX_RELAYS = 64;
    private static final long RELAY_IDLE_MS = 60_000;
    private static final int STOP_TIMEOUT_MS = 500;
    // Attributing an attempt to an app is a binder call: a flood must not stall the thread
    private static final int MAX_LOGGED_PER_SECOND = 20;

    /** A socket relaying one app-server exchange. */
    private static final class Relay {
        final UdpDatagram.Endpoints endpoints;
        final StructPollfd poll;
        long lastUsed;

        Relay(UdpDatagram.Endpoints endpoints, FileDescriptor socket) {
            this.endpoints = endpoints;
            this.poll = readable(socket);
        }
    }

    private final VpnService vpn;
    private final UidResolver uidResolver;
    private final ConnectionLogger logger;
    private final StructPollfd tun;
    private final StructPollfd wake;
    private final FileDescriptor wakeWriter;
    private final Thread thread = new Thread(this::run, TAG);
    private volatile boolean stopping;

    // Used by the thread only. Relays are ordered from least to most recently used.
    private final ByteBuffer buffer = ByteBuffer.allocate(0xFFFF);
    private final Map<UdpDatagram.Endpoints, Relay> relays = new LinkedHashMap<>(16, 0.75f, true);
    private long logSecond;
    private int loggedThisSecond;

    BlockingTunnel(VpnService vpn, FileDescriptor tunnel, UidResolver uidResolver,
                   ConnectionLogger logger) throws IOException {
        this.vpn = vpn;
        this.uidResolver = uidResolver;
        this.logger = logger;
        tun = readable(tunnel);
        try {
            FileDescriptor[] pipe = Os.pipe();
            wake = readable(pipe[0]);
            wakeWriter = pipe[1];
        } catch (ErrnoException e) {
            throw new IOException(e);
        }
    }

    void start() {
        thread.start();
    }

    boolean isAlive() {
        return thread.isAlive();
    }

    /** Ends the thread and waits briefly for it. */
    void stop() {
        stopping = true;
        close(wakeWriter); // hangs up the pipe, which ends poll()
        try {
            thread.join(STOP_TIMEOUT_MS);
            if (thread.isAlive()) Log.w(TAG, "Still busy after " + STOP_TIMEOUT_MS + " ms");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void run() {
        try {
            while (!stopping) {
                List<Relay> polled = new ArrayList<>(relays.values());
                waitForInput(polled);
                if (stopping) break;
                if ((tun.revents & ~OsConstants.POLLIN) != 0) {
                    Log.i(TAG, "Interface closed");
                    break;
                }
                // Replies first: handling a packet from the device may close relays
                for (Relay relay : polled) {
                    if (relay.poll.revents != 0) receiveReply(relay);
                }
                if (tun.revents != 0) {
                    int length = Os.read(tun.fd, buffer.array(), 0, buffer.capacity());
                    if (length > 0) handleOutgoing(length);
                }
            }
        } catch (ErrnoException | IOException e) {
            if (!stopping) Log.e(TAG, "Tunnel failed", e);
        } finally {
            for (Relay relay : relays.values()) close(relay.poll.fd);
            relays.clear();
            close(wake.fd);
        }
    }

    private void waitForInput(List<Relay> polled) throws ErrnoException {
        StructPollfd[] all = new StructPollfd[polled.size() + 2];
        all[0] = tun;
        all[1] = wake;
        for (int i = 0; i < polled.size(); i++) all[i + 2] = polled.get(i).poll;
        for (StructPollfd entry : all) entry.revents = 0;
        try {
            Os.poll(all, -1);
        } catch (ErrnoException e) {
            if (e.errno != OsConstants.EINTR) throw e;
            for (StructPollfd entry : all) entry.revents = 0;
        }
    }

    private void handleOutgoing(int length) {
        UdpDatagram datagram = UdpDatagram.parse(buffer, length);
        if (datagram != null && isRelayed(datagram.endpoints.remotePort)) {
            relay(datagram);
            return;
        }
        BlockedPacket blocked;
        try {
            blocked = BlockedPacket.parse(buffer, length);
        } catch (IndexOutOfBoundsException e) {
            return; // malformed
        }
        if (blocked == null) return;

        // Later segments and retransmissions of a connection are reset but not logged again
        if ((!blocked.isTcp() || blocked.isTcpSyn()) && mayLog()) {
            // Before the reset: once the socket closes there is no owner to find
            int uid = uidResolver.getUid(blocked.protocol, blocked.source(), blocked.sourcePort,
                    blocked.destination(), blocked.destPort);
            logger.logBlocked(blocked, uid);
        }
        if (blocked.shouldReset()) {
            blocked.writeReset(buffer);
            int resetLength = buffer.position();
            buffer.clear();
            sendToDevice(resetLength);
        }
    }

    static boolean isRelayed(int port) {
        return port == DNS || port == NTP || port == MDNS;
    }

    private boolean mayLog() {
        long second = SystemClock.elapsedRealtime() / 1000;
        if (second != logSecond) {
            logSecond = second;
            loggedThisSecond = 0;
        }
        return loggedThisSecond++ < MAX_LOGGED_PER_SECOND;
    }

    private void relay(UdpDatagram datagram) {
        Relay relay = relays.get(datagram.endpoints);
        try {
            if (relay == null) {
                makeRoom();
                relay = openRelay(datagram.endpoints);
                relays.put(relay.endpoints, relay);
            }
            relay.lastUsed = SystemClock.elapsedRealtime();
            Os.write(relay.poll.fd, buffer.array(), datagram.payloadOffset, datagram.payloadLength);
        } catch (ErrnoException | IOException e) {
            // UDP gives no delivery guarantee: the sender retries
            Log.w(TAG, "Could not relay to port " + datagram.endpoints.remotePort + ": " + e);
            if (relay != null && !isTemporary(e)) drop(relay);
        }
    }

    private Relay openRelay(UdpDatagram.Endpoints endpoints) throws ErrnoException, IOException {
        FileDescriptor socket = Os.socket(OsConstants.AF_INET,
                OsConstants.SOCK_DGRAM | NONBLOCKING, OsConstants.IPPROTO_UDP);
        boolean ready = false;
        // Protection belongs to the socket, not the descriptor, so it outlives the duplicate
        try (ParcelFileDescriptor duplicate = ParcelFileDescriptor.dup(socket)) {
            if (!vpn.protect(duplicate.getFd())) throw new IOException("socket not protected");
            Os.connect(socket, InetAddress.getByAddress(endpoints.remoteAddressBytes()),
                    endpoints.remotePort);
            ready = true;
            return new Relay(endpoints, socket);
        } finally {
            if (!ready) close(socket);
        }
    }

    /** Closes idle relays, and the least recently used one if there are still too many. */
    private void makeRoom() {
        long idleSince = SystemClock.elapsedRealtime() - RELAY_IDLE_MS;
        Iterator<Relay> oldestFirst = relays.values().iterator();
        while (oldestFirst.hasNext()) {
            Relay oldest = oldestFirst.next();
            if (oldest.lastUsed > idleSince && relays.size() < MAX_RELAYS) return;
            close(oldest.poll.fd);
            oldestFirst.remove();
        }
    }

    private void receiveReply(Relay relay) {
        try {
            int length = Os.read(relay.poll.fd, buffer.array(), UdpDatagram.REPLY_PAYLOAD_OFFSET,
                    UdpDatagram.MAX_REPLY_PAYLOAD);
            relay.lastUsed = SystemClock.elapsedRealtime();
            sendToDevice(UdpDatagram.writeReplyHeaders(buffer, relay.endpoints, length));
        } catch (ErrnoException | IOException e) {
            if (!isTemporary(e)) drop(relay); // e.g. port unreachable
        }
    }

    private void sendToDevice(int length) {
        try {
            Os.write(tun.fd, buffer.array(), 0, length);
        } catch (ErrnoException | IOException e) {
            Log.w(TAG, "Could not answer the device: " + e);
        }
    }

    private void drop(Relay relay) {
        relays.remove(relay.endpoints);
        close(relay.poll.fd);
    }

    private static boolean isTemporary(Exception e) {
        if (!(e instanceof ErrnoException)) return false;
        int errno = ((ErrnoException) e).errno;
        return errno == OsConstants.EAGAIN || errno == OsConstants.EINTR;
    }

    private static StructPollfd readable(FileDescriptor fd) {
        StructPollfd entry = new StructPollfd();
        entry.fd = fd;
        entry.events = (short) OsConstants.POLLIN;
        return entry;
    }

    private static void close(FileDescriptor fd) {
        try {
            if (fd.valid()) Os.close(fd);
        } catch (ErrnoException e) {
            Log.w(TAG, "close failed: " + e);
        }
    }
}
