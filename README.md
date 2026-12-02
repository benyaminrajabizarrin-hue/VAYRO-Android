# VAYRO Android

VAYRO is a Persian-first Android VPN client project built with Kotlin and Jetpack Compose.

## License

VAYRO is being developed under GPL-3.0-or-later. The bundled sing-box libbox engine is also GPL-3.0-or-later; corresponding source and third-party notices must accompany distributed builds.

## Version 0.2.1

This maintenance build adds the VAYRO adaptive launcher icon and updates the app version metadata. The app still provides local configuration management only.

### Included
- Modern Persian dashboard and four-section navigation
- Five visual themes
- Persistent local configuration storage
- Import multiple VLESS, VMess, Trojan, and Shadowsocks links
- Search, select, and delete saved configurations
- Export a plain-text configuration backup
- Adaptive VAYRO launcher icon

### Important limitation
The actual VPN tunnel is not active in this build. VAYRO does not claim to connect until a compatible VPN core and Android VpnService lifecycle have been integrated and tested. Automatic server latency selection is also not active yet.

## Next engineering milestone
- Integrate a vetted VPN core with license compliance
- Implement Android VpnService lifecycle and permission flow
- Parse supported share links into tested core configurations
- Add latency tests and automatic selection of the fastest reachable server
- Add reconnect handling, traffic statistics, and automated tests

## Build
Use Android Studio and JDK 17. GitHub Actions builds a debug APK.

Only use servers and configurations you are authorized to use. Do not use this application to intercept, inspect, or modify other people's traffic.
