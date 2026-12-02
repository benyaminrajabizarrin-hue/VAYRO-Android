# VAYRO Android

VAYRO is a modern Android VPN client project built with Kotlin and Jetpack Compose.

## Version 0.2.0

This release focuses on a polished, easy-to-use application experience and local configuration management.

### Included
- Redesigned dashboard with clear connection status and quick actions
- Four-section navigation: Home, Servers, Tools, and Settings
- Five visual themes: Midnight, Deep Ocean, Emerald, Nebula, and Clean Light
- Persistent local storage for imported configurations
- Import one or multiple VLESS, VMess, Trojan, and Shadowsocks links
- Search configurations by name, protocol, or host
- Select and delete saved configurations
- Export a plain-text configuration backup through Android sharing
- Persian-first interface and responsive Compose layouts

### Not enabled yet
The actual VPN tunnel is not active in this milestone. VAYRO does not claim to connect until a compatible, license-compatible VPN core and Android VpnService lifecycle have been integrated and tested. QR scanning, traffic statistics, and connectivity diagnostics are planned for later releases.

## Build
Open the project in Android Studio (Giraffe or newer) and use JDK 17. CI builds a debug APK with Gradle.

## Roadmap
1. UI and local configuration foundation
2. QR import and improved backup/restore
3. Integrate a vetted VPN core after license review
4. Implement Android VpnService lifecycle and permission flow
5. Add diagnostics, traffic statistics, automated tests, and release builds

Only use servers and configurations you are authorized to use. Do not use this application to intercept, inspect, or modify other people's traffic.
