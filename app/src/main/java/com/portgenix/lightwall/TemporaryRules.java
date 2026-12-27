package com.portgenix.lightwall;

import java.util.HashMap;
import java.util.Map;

/** Service-lifetime overrides. Android routes all packages sharing a UID together. */
final class TemporaryRules {
    enum Duration {
        ONE(1), FIVE(5), FIFTEEN(15), HOUR(60), SCREEN_OFF(0), NETWORK_CHANGE(0);
        final int minutes;
        Duration(int minutes) { this.minutes = minutes; }
    }

    static final class Rule {
        final boolean allow;
        final Duration duration;
        final long deadline;

        Rule(boolean allow, Duration duration, long now) {
            this.allow = allow;
            this.duration = duration;
            deadline = duration.minutes == 0 ? Long.MAX_VALUE : now + duration.minutes * 60000L;
        }
    }

    private final Map<Integer, Rule> rules = new HashMap<>();

    synchronized void put(int uid, Rule rule) {
        if (rule == null) rules.remove(uid);
        else rules.put(uid, rule);
    }

    synchronized Rule get(int uid) { return rules.get(uid); }
    synchronized int size() { return rules.size(); }
    synchronized void clear() { rules.clear(); }

    synchronized boolean expire(long now, Duration event) {
        return rules.values().removeIf(rule -> rule.deadline <= now || rule.duration == event);
    }

    synchronized long nextDeadline() {
        long next = Long.MAX_VALUE;
        for (Rule rule : rules.values()) next = Math.min(next, rule.deadline);
        return next;
    }

    synchronized Map<Integer, Rule> snapshot() { return new HashMap<>(rules); }
}
