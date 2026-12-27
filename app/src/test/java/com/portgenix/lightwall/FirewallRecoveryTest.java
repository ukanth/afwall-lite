package com.portgenix.lightwall;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FirewallRecoveryTest {
    private static final long START = 1_000_000_000L;

    @Test
    public void crashesCloseTogetherShareAWindow() {
        assertFalse(FirewallRecovery.isNewCrashWindow(START, START));
        assertFalse(FirewallRecovery.isNewCrashWindow(START, START + FirewallRecovery.CRASH_WINDOW_MS));
    }

    @Test
    public void laterCrashOrClockRollbackStartsNewWindow() {
        assertTrue(FirewallRecovery.isNewCrashWindow(START, START + FirewallRecovery.CRASH_WINDOW_MS + 1));
        assertTrue(FirewallRecovery.isNewCrashWindow(START, START - 1));
    }
}
