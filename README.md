# AFWall+ Lite

A non-root Android firewall from the author of [AFWall+](https://github.com/ukanth/afwall). It uses Android's VPN API to control which apps can use the network. Filtering happens on the device; there is no remote VPN server.

## Features

- Per-app rules for Wi-Fi, mobile data, LAN, VPN and roaming
- Allowlist mode (block everything except checked apps) and Denylist mode (allow everything except checked apps)
- Profiles with separate rule sets, such as Home and Work
- Temporary allow or block for an app
- Choice of DNS server for blocked apps
- Log of blocked connections, with export and statistics
- Rule and settings backup to a JSON file
- Quick Settings tile and home screen widget
- Tasker / Locale plugin (off by default)
- Start on boot, and app lock using the device's screen lock or biometrics

Requires Android 7.0 (API 24) or later.

## How it works

Allowed apps are excluded from the VPN and use the normal connection. Blocked apps are routed into a local VPN interface, which drops their traffic. Rules are re-applied when the network type changes.

### Limitations

- Android allows one active VPN at a time, so this app cannot run alongside another VPN app.
- Rules are per app. Blocking by port, protocol or domain is not supported.
- **DNS, NTP and mDNS are always forwarded over IPv4** (UDP ports 53, 123 and 5353), even for blocked apps, because system services depend on them. A blocked app can therefore still send packets to those ports.
- Only blocked connections are logged. Allowed apps bypass the VPN, so their traffic is not visible to this app.
- The "DNS for blocked apps" setting does not affect allowed apps, which always use the network's own DNS. It is therefore not a way to block ads or domains in allowed apps.

### DNS for blocked apps

Blocked apps can still look up names (see above). Choose who answers under Settings > Firewall Rules > DNS for blocked apps:

- **Same as my network** (default): the DNS servers of the current Wi-Fi or mobile network. If the network offers no IPv4 server, Google Public DNS (`8.8.8.8`) is used.
- **Google**: always `8.8.8.8`.
- **Custom**: one IPv4 address of your choice, such as `9.9.9.9` or a server at home. A home server cannot be reached from mobile data, so lookups by blocked apps fail there.

## Building

You need JDK 17 and the Android SDK (API 36). Open the project in Android Studio, or set `ANDROID_HOME` and use Gradle.

There are two flavors with the same application ID, so only one can be installed at a time:

| Flavor | Contents |
|--------|----------|
| `foss` | No Google Play Billing and no donation page |
| `play` | Google Play release, with optional donations through the proprietary Play Billing library |

```bash
git clone https://github.com/ukanth/afwall-lite.git
cd afwall-lite

./gradlew assembleFossDebug     # build
./gradlew installFossDebug      # install on a connected device
./gradlew test                  # unit tests, both flavors
```

APKs are written to `app/build/outputs/apk/`. Release builds are unsigned; supply your own signing key.

## Contributing

Bug reports and pull requests are welcome through [GitHub issues](https://github.com/ukanth/afwall-lite/issues). For bugs, include the Android version, device model, firewall mode and steps to reproduce. Check logs for private information before posting them.

Open pull requests against `main`, and run `./gradlew test` first. Keep Google Play code inside `app/src/play` so the `foss` flavor stays free of it.

## Privacy

There are no ads or analytics. See the [privacy policy](PRIVACY.md) and [terms](TERMS.md).

## License

Licensed under the [GNU General Public License, version 3](LICENSE).
