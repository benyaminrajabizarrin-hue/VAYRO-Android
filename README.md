# VAYRO Android

A modern Android VPN client project. This repository starts with the VAYRO UI and configuration-management foundation.

## Current milestone
- Jetpack Compose dark interface
- Add configuration links (VLESS, VMess, Trojan, Shadowsocks)
- Local in-memory configuration list for the first UI prototype
- Honest connection state: VPN connection is not enabled until a compatible core is integrated and tested

## Build
Open this project in Android Studio (Giraffe or newer) and let Gradle sync. Use JDK 17.

## Roadmap
1. UI and configuration foundation
2. Persistent configuration storage and QR import
3. Integrate a vetted, license-compatible VPN core
4. Implement Android VpnService lifecycle and permission flow
5. Add diagnostics, traffic stats, tests, and release builds

Do not use this app to intercept, inspect, or modify other people's traffic. Only connect to servers and configurations you are authorized to use.
