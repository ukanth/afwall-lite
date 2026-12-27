package com.portgenix.lightwall;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.portgenix.lightwall.TemporaryRules.Duration.*;

public class TemporaryRulesTest {
    private final TemporaryRules rules = new TemporaryRules();

    @Test public void replacementAndIndependentExpiry() {
        rules.put(10, new TemporaryRules.Rule(true, ONE, 0));
        rules.put(10, new TemporaryRules.Rule(false, FIVE, 100));
        rules.put(11, new TemporaryRules.Rule(true, ONE, 100));
        assertEquals(60100, rules.nextDeadline());
        assertFalse(rules.expire(60099, null));
        assertTrue(rules.expire(60100, null));
        assertNull(rules.get(11));
        assertFalse(rules.get(10).allow);
        assertEquals(300100, rules.nextDeadline());
        rules.put(10, null);
        assertEquals(0, rules.size());
    }

    @Test public void eventRulesOnlyEndOnMatchingEventOrCancellation() {
        rules.put(1, new TemporaryRules.Rule(true, SCREEN_OFF, 0));
        rules.put(2, new TemporaryRules.Rule(false, NETWORK_CHANGE, 0));
        assertEquals(Long.MAX_VALUE, rules.nextDeadline());
        assertTrue(rules.expire(100, SCREEN_OFF));
        assertNull(rules.get(1));
        assertFalse(rules.expire(101, SCREEN_OFF));
        assertTrue(rules.expire(102, NETWORK_CHANGE));
        assertEquals(0, rules.size());
    }
}
