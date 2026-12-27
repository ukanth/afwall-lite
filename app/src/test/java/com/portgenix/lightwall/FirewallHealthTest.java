package com.portgenix.lightwall;

import org.junit.Test;
import java.util.Arrays;
import java.util.HashSet;
import static com.portgenix.lightwall.FirewallHealth.State.*;
import static com.portgenix.lightwall.FirewallHealth.state;
import static org.junit.Assert.*;

public class FirewallHealthTest {
    private FirewallHealth snapshot(boolean open, boolean reading, boolean failed) {
        return new FirewallHealth(open, reading, failed, false, NetworkStateManager.NetworkType.WIFI,
                "Home", 1, true, new HashSet<>(Arrays.asList(10100, 10101, 10102)), 1);
    }

    @Test public void distinguishesStoppedInterruptedAndStarting() {
        assertEquals(OFF, state(null, false, true, false));
        assertEquals(INTERRUPTED, state(null, true, false, false));
        FirewallHealth starting = new FirewallHealth(false, false, false, false, null, null, -1, false,
                new HashSet<>(), 0);
        assertEquals(STARTING, state(starting, false, true, false));
    }

    @Test public void checksInterfaceReaderPermissionAndRouting() {
        FirewallHealth ready = snapshot(true, true, false);
        assertEquals(ACTIVE, state(ready, true, true, true));
        assertEquals(CHECK, state(ready, true, false, true));
        assertEquals(CHECK, state(ready, true, true, false));
        assertEquals(CHECK, state(snapshot(false, true, false), true, true, true));
        assertEquals(CHECK, state(snapshot(true, false, false), true, true, true));
        assertEquals(CHECK, state(snapshot(true, true, true), true, true, true));
    }

    @Test public void countsOnlyUniqueInternetUidsInAppliedPlan() {
        FirewallHealth ready = snapshot(true, true, false);
        assertEquals(1, ready.countAllowed(new HashSet<>(Arrays.asList(10101, 10101, 10103))));
    }
}
