package com.portgenix.lightwall;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DnsCacheTest {

    @Test
    public void skipsAddressesWithoutPublicNames() {
        assertFalse(DnsCache.worthResolving("ff02::16"));   // MLD reports
        assertFalse(DnsCache.worthResolving("ff02::2"));    // all routers
        assertFalse(DnsCache.worthResolving("224.0.0.251")); // mDNS
        assertFalse(DnsCache.worthResolving("fe80::1"));
        assertFalse(DnsCache.worthResolving("169.254.1.1"));
        assertFalse(DnsCache.worthResolving("127.0.0.1"));
        assertFalse(DnsCache.worthResolving("::"));
    }

    @Test
    public void skipsNonLiterals() {
        assertFalse(DnsCache.worthResolving("?"));
        assertFalse(DnsCache.worthResolving("example.com"));
    }

    @Test
    public void resolvesPublicAddresses() {
        assertTrue(DnsCache.worthResolving("8.8.8.8"));
        assertTrue(DnsCache.worthResolving("2404:6800:4000:1025::bc"));
        assertTrue(DnsCache.worthResolving("10.0.0.2")); // private, but may have a local name
    }
}
