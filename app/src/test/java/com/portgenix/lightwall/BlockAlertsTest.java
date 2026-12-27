package com.portgenix.lightwall;

import org.junit.Test;
import static org.junit.Assert.*;

public class BlockAlertsTest {
    private static final String APP = "example.client";
    private static final String[] OWNER = {APP};

    @Test public void onlyMatchingSingleOwnerCanAct() {
        assertTrue(BlockAlerts.uniqueOwner(10234, APP, OWNER));
        assertTrue(BlockAlerts.uniqueOwner(1010234, APP, OWNER));
        assertFalse(BlockAlerts.uniqueOwner(10234, "example.other", OWNER));
        assertFalse(BlockAlerts.uniqueOwner(10234, APP, new String[]{APP, "example.shared"}));
        assertFalse(BlockAlerts.uniqueOwner(10234, APP, null));
        assertFalse(BlockAlerts.uniqueOwner(10234, null, OWNER));
    }

    @Test public void systemAndIsolatedIdsAreNeverTargets() {
        for (int uid : new int[]{-1, 0, 1000, 1051, 9999, 99000, 1001000}) {
            assertFalse(BlockAlerts.uniqueOwner(uid, APP, OWNER));
        }
    }
}
