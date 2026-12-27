package com.portgenix.lightwall;

import java.util.HashSet;
import java.util.Set;

/** Snapshot of routing, independent of any unsaved edits in the app list. */
final class FirewallHealth {
    enum State { OFF, INTERRUPTED, STARTING, CHECK, ACTIVE }

    final boolean open, reading, refreshFailed, recoveryStart;
    final NetworkStateManager.NetworkType network;
    final String status;
    final long profileId;
    final boolean allowlist;
    final Set<Integer> allowed;
    final int temporary;

    FirewallHealth(boolean open, boolean reading, boolean refreshFailed, boolean recoveryStart,
                   NetworkStateManager.NetworkType network, String status, long profileId,
                   boolean allowlist, Set<Integer> allowed, int temporary) {
        this.open = open;
        this.reading = reading;
        this.refreshFailed = refreshFailed;
        this.recoveryStart = recoveryStart;
        this.network = network;
        this.status = status;
        this.profileId = profileId;
        this.allowlist = allowlist;
        this.allowed = new HashSet<>(allowed);
        this.temporary = temporary;
    }

    static State state(FirewallHealth snapshot, boolean wanted, boolean consent, boolean matches) {
        if (snapshot == null) return wanted ? State.INTERRUPTED : State.OFF;
        if (snapshot.network == null) return State.STARTING;
        if (!snapshot.open || !snapshot.reading || snapshot.refreshFailed || !consent || !matches) {
            return State.CHECK;
        }
        return State.ACTIVE;
    }

    int countAllowed(Set<Integer> internetUids) {
        int count = 0;
        for (int uid : internetUids) if (allowed.contains(uid)) count++;
        return count;
    }
}
