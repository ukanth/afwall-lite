package com.portgenix.lightwall;

import org.junit.Test;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class DnsSettingTest {

    private static final List<String> GOOGLE = Collections.singletonList("8.8.8.8");

    private static List<InetAddress> network(String... literals) throws Exception {
        List<InetAddress> list = new ArrayList<>();
        for (String literal : literals) list.add(InetAddress.getByName(literal));
        return list;
    }

    @Test
    public void networkModeUsesTheNetworksIpv4Servers() throws Exception {
        assertEquals(Arrays.asList("192.168.1.1", "1.1.1.1"), DnsSetting.choose("network", null,
                network("2001:4860:4860::8888", "192.168.1.1", "1.1.1.1", "192.168.1.1")));
    }

    @Test
    public void networkModeFallsBackWhenThereIsNoUsableServer() throws Exception {
        assertEquals(GOOGLE, DnsSetting.choose("network", null, network()));
        assertEquals(GOOGLE, DnsSetting.choose("network", null, network("2001:4860:4860::8888")));
        assertEquals(GOOGLE, DnsSetting.choose("network", null, network("127.0.0.1")));
    }

    @Test
    public void explicitChoicesIgnoreTheNetwork() throws Exception {
        assertEquals(GOOGLE, DnsSetting.choose("google", "9.9.9.9", network("192.168.1.1")));
        assertEquals(Collections.singletonList("9.9.9.9"),
                DnsSetting.choose("custom", " 9.9.9.9 ", network("192.168.1.1")));
    }

    @Test
    public void unusableSettingsCountAsNetwork() throws Exception {
        for (String custom : new String[] {null, "", "dns.example.com", "999.1.1.1"}) {
            assertEquals(Collections.singletonList("192.168.1.1"),
                    DnsSetting.choose("custom", custom, network("192.168.1.1")));
        }
        assertEquals(Collections.singletonList("192.168.1.1"),
                DnsSetting.choose("from a newer version", null, network("192.168.1.1")));
        assertEquals(Collections.singletonList("192.168.1.1"),
                DnsSetting.choose(null, null, network("192.168.1.1")));
    }

    @Test
    public void acceptsOnlyUsableIpv4Addresses() {
        for (String ok : new String[] {"1.1.1.1", "9.9.9.9", "192.168.0.255", "10.0.0.1", "223.255.255.1"}) {
            assertEquals(ok, DnsSetting.normalize(ok));
        }
        for (String bad : new String[] {"", " ", "1.1.1", "1.1.1.1.1", "1.1.1.", ".1.1.1", "256.1.1.1",
                "1.1.1.-1", "01.1.1.1", "1.1.1.1:53", "1,1,1,1", "2606:4700::1111", "0.0.0.0", "127.0.0.1",
                "224.0.0.251", "255.255.255.255", "99999999999.1.1.1", "\u0661.1.1.1",
                FirewallVpnService.TUNNEL_ADDRESS}) {
            assertNull(bad, DnsSetting.normalize(bad));
        }
    }
}
