package com.portgenix.lightwall;

import org.junit.Test;

import dao.Connectivity;
import com.portgenix.lightwall.NetworkStateManager.NetworkType;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RulePolicyTest {

    @Test
    public void allowlist_checkedIsAllowed() {
        assertTrue(RulePolicy.isAllowed(true, true));
        assertFalse(RulePolicy.isAllowed(false, true));
    }

    @Test
    public void denylist_checkedIsBlocked() {
        assertFalse(RulePolicy.isAllowed(true, false));
        assertTrue(RulePolicy.isAllowed(false, false));
    }

    @Test
    public void unconfiguredApp_blockedInAllowlist_allowedInDenylist() {
        assertFalse(RulePolicy.isAllowed(RulePolicy.DEFAULT_CHECKED, true));
        assertTrue(RulePolicy.isAllowed(RulePolicy.DEFAULT_CHECKED, false));
    }

    @Test
    public void networkRules_pickTheMatchingColumn() {
        // wifi, data, vpn, lan, roam
        Connectivity wifiOnly = new Connectivity("a.b", true, false, false, false, false);
        assertTrue(RulePolicy.isCheckedOnNetwork(wifiOnly, NetworkType.WIFI));
        assertFalse(RulePolicy.isCheckedOnNetwork(wifiOnly, NetworkType.MOBILE_DATA));
        assertFalse(RulePolicy.isCheckedOnNetwork(wifiOnly, NetworkType.ROAMING));
        assertFalse(RulePolicy.isCheckedOnNetwork(wifiOnly, NetworkType.VPN));
        // LAN falls back to the WiFi column
        assertTrue(RulePolicy.isCheckedOnNetwork(wifiOnly, NetworkType.ETHERNET));
        // Unknown network: WiFi or mobile
        assertTrue(RulePolicy.isCheckedOnNetwork(wifiOnly, NetworkType.NONE));

        Connectivity roamOnly = new Connectivity("a.b", false, false, false, false, true);
        assertTrue(RulePolicy.isCheckedOnNetwork(roamOnly, NetworkType.ROAMING));
        assertFalse(RulePolicy.isCheckedOnNetwork(roamOnly, NetworkType.MOBILE_DATA));
    }

    @Test
    public void networkRules_unconfiguredAppIsUnchecked() {
        for (NetworkType type : NetworkType.values()) {
            assertFalse(RulePolicy.isCheckedOnNetwork(null, type));
        }
    }

    @Test
    public void denylist_wifiCheckedBlocksOnlyOnWifi() {
        Connectivity wifiChecked = new Connectivity("a.b", true, false, false, false, false);
        assertFalse(RulePolicy.isAllowed(RulePolicy.isCheckedOnNetwork(wifiChecked, NetworkType.WIFI), false));
        assertTrue(RulePolicy.isAllowed(RulePolicy.isCheckedOnNetwork(wifiChecked, NetworkType.MOBILE_DATA), false));
    }
}
