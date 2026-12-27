# Privacy Policy for AFWall+ Lite

**Last updated: December 27, 2026**

AFWall+ Lite is published by PortGeniX. This policy describes how the app handles information.

## Summary

The app has no ads, analytics, crash reporting or user accounts. PortGeniX does not receive your firewall rules, logs, app list or network traffic.

## Data stored on your device

- Firewall rules, profiles and settings
- The list of installed apps, used to show and apply rules
- A log of blocked connections: app, time, network type, protocol, addresses and ports. Logs are kept for 7 days by default. You can change this and clear the log in the app.

This data is excluded from Android cloud backup and device transfer. It leaves the app only if you export it to a file. Uninstalling the app or clearing its data removes it.

## Network traffic

The app uses Android's VPN API to create a local interface. It does not connect to a remote VPN server.

- Allowed apps bypass the interface and use your normal connection.
- Traffic from blocked apps is dropped, except IPv4 DNS, NTP and mDNS packets, which are forwarded to their destination so that system services keep working.
- By default, DNS queries from blocked apps go to your current network's DNS server. Under Settings > Firewall Rules you can choose Google Public DNS (`8.8.8.8`) or your own server instead. The operator of that server receives the queries, and its privacy policy applies.
- Google Public DNS is also used if your network offers no IPv4 DNS server. Queries sent there are subject to Google's privacy policy.
- When you view logs, the app may ask your network's DNS server for the host names of logged IP addresses.

## Google Play donations

The Google Play version offers optional donations through Google Play Billing. Google handles the payment under its own privacy policy. The app processes a purchase token to complete the donation; it does not receive your card details. Donations do not unlock features. The FOSS version does not contain Google Play Billing.

## Permissions

- **VPN service**: create the local interface that applies your rules
- **Query all packages**: list installed apps
- **Internet**: forward the DNS, NTP and mDNS packets described above and look up host names for logs
- **Network state**: detect the current network type
- **Boot completed**: start the firewall at boot, if you turn this on
- **Notifications** and **foreground service**: show status and keep the firewall running
- **Biometric**: optional app lock. Android handles authentication; the app receives only the result.

## Children

The app does not knowingly collect personal information from anyone, including children.

## Changes and contact

Changes to this policy will be posted on this page. For questions, contact contact@portgenix.com or open an issue at https://github.com/ukanth/afwall-lite/issues.
