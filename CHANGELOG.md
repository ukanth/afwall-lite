# Changelog

## 1.3.0

### Added
- Temporary access: allow or block an app for a limited time without changing its saved rules.
- Firewall health screen: shows whether the firewall is running and what needs attention.
- Blocked connections in the firewall notification, with actions to review them and pause alerts.
- DNS for blocked apps: use your network's DNS server, Google, or your own (Settings > Firewall Rules).
- `foss` build flavor without Google Play Billing.

### Changed
- Blocked apps now use your network's DNS server by default instead of Google's (`8.8.8.8`).
- Rewritten packet handling, which uses no CPU time while there is no traffic to handle.
- The source code is now public, under the GNU General Public License, version 3.

### Fixed
- The app showed Android's generic icon on devices that do not use round icons.

## 1.2.0

- Profiles with separate rule sets
- Statistics
- Tasker / Locale plugin
- Faster app list
- Optional donations through Google Play
