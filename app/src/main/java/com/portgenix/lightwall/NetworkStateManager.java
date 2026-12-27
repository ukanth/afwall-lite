package com.portgenix.lightwall;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.List;

public class NetworkStateManager {

    private static final String TAG = "NetworkStateManager";

    public enum NetworkType {
        WIFI,
        MOBILE_DATA,
        VPN,
        ETHERNET,
        ROAMING,
        NONE
    }

    private final Context context;
    private final ConnectivityManager connectivityManager;
    private final TelephonyManager telephonyManager;

    public NetworkStateManager(Context context) {
        this.context = context.getApplicationContext();
        this.connectivityManager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        this.telephonyManager = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
    }

    /**
     * Get the underlying (non-VPN) network.
     * When our VPN is running, getActiveNetwork() returns the VPN itself,
     * which only reports TRANSPORT_VPN — hiding the real WiFi/Mobile transport.
     * This method iterates through all networks to find the real one.
     */
    private Network getUnderlyingNetwork() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // Our own package is excluded from our VPN, so the active network seen by
            // this process is normally the real system default (e.g. WiFi even while
            // cellular stays up in the background). Prefer it over scanning, since
            // getAllNetworks() order is arbitrary and may return cellular first.
            Network active = connectivityManager.getActiveNetwork();
            NetworkCapabilities activeCaps = active != null
                    ? connectivityManager.getNetworkCapabilities(active) : null;
            if (activeCaps != null && !activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                return active;
            }
            Network[] allNetworks = connectivityManager.getAllNetworks();
            if (allNetworks != null) {
                for (Network network : allNetworks) {
                    NetworkCapabilities caps = connectivityManager.getNetworkCapabilities(network);
                    if (caps == null) continue;
                    // Skip VPN networks — we want the real transport
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
                    // Must have internet capability
                    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
                    return network;
                }
            }
            // Fallback to active network if nothing found
            return connectivityManager.getActiveNetwork();
        }
        return null;
    }

    /** DNS servers of the real network, never those of our own VPN; empty if unknown. */
    public List<InetAddress> getDnsServers() {
        Network network = getUnderlyingNetwork();
        LinkProperties link = network != null ? connectivityManager.getLinkProperties(network) : null;
        return link != null ? link.getDnsServers() : java.util.Collections.emptyList();
    }

    public boolean isWifiConnected() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network network = getUnderlyingNetwork();
            if (network == null) return false;
            NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
            return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } else {
            NetworkInfo networkInfo = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_WIFI);
            return networkInfo != null && networkInfo.isConnected();
        }
    }

    public boolean isMobileDataConnected() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network network = getUnderlyingNetwork();
            if (network == null) return false;
            NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
            return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
        } else {
            NetworkInfo networkInfo = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_MOBILE);
            return networkInfo != null && networkInfo.isConnected();
        }
    }

    public boolean isVpnConnected() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // For VPN detection, we DO want the active network (not underlying)
            Network network = connectivityManager.getActiveNetwork();
            if (network == null) return false;
            NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
            return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        } else {
            NetworkInfo networkInfo = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_VPN);
            return networkInfo != null && networkInfo.isConnected();
        }
    }

    public boolean isEthernetConnected() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network network = getUnderlyingNetwork();
                if (network == null) return false;
                NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
                if (capabilities == null) return false;

                // Check for Ethernet transport
                boolean hasEthernet = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);

                // Also check if network is validated (actually connected)
                boolean isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                return hasEthernet && isValidated;
            } else {
                NetworkInfo networkInfo = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_ETHERNET);
                return networkInfo != null && networkInfo.isConnected();
            }
        } catch (Exception e) {
            // Ethernet might not be supported on some devices
            return false;
        }
    }

    /**
     * Check if device is on a local area network (LAN)
     * This includes:
     * - Physical Ethernet connections
     * - WiFi on private IP ranges (192.168.x.x, 10.x.x.x, 172.16-31.x.x)
     * - WiFi hotspot connections
     */
    public boolean isOnLocalNetwork() {
        // Check physical Ethernet first
        if (isEthernetConnected()) {
            Log.d(TAG, "LAN detected: Physical Ethernet");
            return true;
        }

        // FIX: Do not treat WiFi as "Local Network" (Ethernet) just because it has a private IP.
        // This was causing WiFi connections to fall under LAN rules instead of WiFi rules.
        /*
        // Check WiFi on local network
        if (isWifiConnected() && isLocalIpAddress()) {
            Log.d(TAG, "LAN detected: WiFi on local network");
            return true;
        }
        */

        return false;
    }

    /**
     * Check if current IP address is in private/local range
     * Private ranges:
     * - 10.0.0.0 - 10.255.255.255 (10.0.0.0/8)
     * - 172.16.0.0 - 172.31.255.255 (172.16.0.0/12)
     * - 192.168.0.0 - 192.168.255.255 (192.168.0.0/16)
     */
    private boolean isLocalIpAddress() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network network = getUnderlyingNetwork();
                if (network == null) return false;

                LinkProperties linkProperties = connectivityManager.getLinkProperties(network);
                if (linkProperties == null) return false;

                // Use getLinkAddresses() instead of getAddresses()
                for (android.net.LinkAddress linkAddress : linkProperties.getLinkAddresses()) {
                    InetAddress address = linkAddress.getAddress();
                    
                    // Only check IPv4 addresses
                    if (address instanceof Inet4Address) {
                        byte[] ip = address.getAddress();
                        
                        // Check for private IP ranges
                        if (isPrivateIpAddress(ip)) {
                            Log.d(TAG, "Local IP detected: " + address.getHostAddress());
                            return true;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error checking local IP", e);
        }
        return false;
    }

    /**
     * Check if IP address is in private range
     */
    private boolean isPrivateIpAddress(byte[] ip) {
        if (ip.length != 4) return false;

        int first = ip[0] & 0xFF;
        int second = ip[1] & 0xFF;

        // 10.0.0.0/8
        if (first == 10) {
            return true;
        }

        // 172.16.0.0/12 (172.16.0.0 - 172.31.255.255)
        if (first == 172 && second >= 16 && second <= 31) {
            return true;
        }

        // 192.168.0.0/16
        if (first == 192 && second == 168) {
            return true;
        }

        return false;
    }

    public boolean isRoaming() {
        if (telephonyManager != null) {
            return telephonyManager.isNetworkRoaming();
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network network = getUnderlyingNetwork();
            if (network == null) return false;
            NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
            if (capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                return telephonyManager.isNetworkRoaming();
            }
        } else {
            NetworkInfo networkInfo = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_MOBILE);
            if (networkInfo != null && networkInfo.isConnected()) {
                return networkInfo.isRoaming();
            }
        }
        return false;
    }

    public NetworkType getCurrentNetworkType() {
        // Priority 1: Check for LAN (Ethernet OR WiFi on local network)
        if (isOnLocalNetwork()) {
            android.util.Log.d("NetworkStateManager", "Detected network: ETHERNET (LAN)");
            return NetworkType.ETHERNET;
        }
        
        // Priority 2: Check WiFi (non-local)
        if (isWifiConnected()) {
            android.util.Log.d("NetworkStateManager", "Detected network: WIFI");
            return NetworkType.WIFI;
        }
        
        // Priority 3: Check Mobile Data with roaming state
        if (isMobileDataConnected()) {
            // If on cellular and roaming, return ROAMING
            if (isRoaming()) {
                android.util.Log.d("NetworkStateManager", "Detected network: ROAMING");
                return NetworkType.ROAMING;
            }
            android.util.Log.d("NetworkStateManager", "Detected network: MOBILE_DATA");
            return NetworkType.MOBILE_DATA;
        }
        
        // Priority 4: Check for external VPN (skip if our own VPN is running)
        if (isVpnConnected() && !isOwnVpnRunning()) {
            android.util.Log.d("NetworkStateManager", "Detected network: VPN (external)");
            return NetworkType.VPN;
        }
        
        android.util.Log.w("NetworkStateManager", "Detected network: NONE");
        return NetworkType.NONE;
    }

    /**
     * Check if it's our own VPN running (to avoid detecting ourselves)
     */
    private boolean isOwnVpnRunning() {
        return FirewallVpnService.isRunning();
    }

    public boolean isNetworkAvailable() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network network = getUnderlyingNetwork();
            if (network == null) return false;
            NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
            return capabilities != null &&
                   (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
        } else {
            NetworkInfo networkInfo = connectivityManager.getActiveNetworkInfo();
            return networkInfo != null && networkInfo.isConnected();
        }
    }

    public String getNetworkTypeString() {
        return getNetworkTypeString(getCurrentNetworkType());
    }

    String getNetworkTypeString(NetworkType type) {
        switch (type) {
            case WIFI:
                return context.getString(R.string.network_wifi);
            case MOBILE_DATA:
                return context.getString(R.string.network_mobile_data);
            case VPN:
                return context.getString(R.string.network_vpn_external);
            case ETHERNET:
                return context.getString(R.string.network_ethernet_lan);
            case ROAMING:
                return context.getString(R.string.network_mobile_roaming);
            default:
                return context.getString(R.string.network_no_connection);
        }
    }

    /**
     * Get detailed network information including roaming state
     */
    public String getDetailedNetworkInfo() {
        NetworkType type = getCurrentNetworkType();
        StringBuilder info = new StringBuilder();

        switch (type) {
            case WIFI:
                info.append(context.getString(R.string.network_wifi));
                break;
            case MOBILE_DATA:
                info.append(context.getString(R.string.network_mobile_data));
                break;
            case VPN:
                info.append(context.getString(R.string.network_vpn_external));
                break;
            case ETHERNET:
                info.append(context.getString(R.string.network_ethernet_lan));
                break;
            case ROAMING:
                info.append(context.getString(R.string.network_mobile_roaming));
                break;
            default:
                info.append(context.getString(R.string.network_no_connection));
        }

        // Add additional state info
        if (isOwnVpnRunning()) {
            info.append(context.getString(R.string.network_suffix_lightwallvpn));
        }

        return info.toString();
    }
}
