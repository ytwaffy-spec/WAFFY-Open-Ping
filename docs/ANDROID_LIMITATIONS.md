# OpenPing – Android Platform Limitations & Privacy Guarantees

OpenPing is strictly **non-root** and uses only documented public Android APIs (`minSdk 26`, `targetSdk 35`). This document clearly describes what OpenPing **can** and **cannot** do.

## What OpenPing DOES (Supported Without Root)

| Capability | Android API Used | Notes |
|------------|------------------|-------|
| Real UDP relay RTT, jitter (RFC 3550), packet-loss measurement | `DatagramSocket` + `SystemClock.elapsedRealtimeNanos()` | Uses monotonic clock; never fabricates numbers. |
| Per-app split-tunnel VPN | `VpnService.Builder.addAllowedApplication()` | Routes selected game traffic through the configured relay while protecting relay sockets with `VpnService.protect()`. |
| Automatic best-route selection & anti-flap switching | Pure Kotlin engine (`RouteScorer`, `RelaySelector`) | Falls back to direct play if a relay scores worse than direct connectivity. |
| UDP packet sequencing, 256-bit deduplication & loss-triggered redundancy | `PacketCodec`, `SequenceWindow`, `RedundancyController` | Redundancy only activates when measured loss exceeds threshold and battery policy allows. |
| Clear OpenPing's own temporary cache | `context.cacheDir`, `context.codeCacheDir` | Reports real bytes freed inside OpenPing only. |
| Stop OpenPing's own idle background jobs | Kotlin Coroutines job cancellation | Never claims to kill other apps. |
| Game Mode status & shortcut | `GameManager.getGameMode()` (API 31+) | Read-only check on third-party apps; directs user to system Game Mode settings where supported. |
| Thermal status monitoring | `PowerManager.OnThermalStatusChangedListener` (API 29+) | Reports real OS thermal state (`NONE` → `SHUTDOWN`). |
| Battery-aware optimization | `BatteryManager`, `PowerManager.isPowerSaveMode` | Slows probe rate and disables packet redundancy when battery < 20% and discharging. |
| Device RAM availability & OpenPing CPU time | `ActivityManager.MemoryInfo`, `Process.getElapsedCpuTime()` | Reports real device RAM and **OpenPing's own** CPU time. |
| Optional Do Not Disturb & Display shortcuts | `NotificationManager.isNotificationPolicyAccessGranted` + system settings intents | Only enabled with explicit user permission. |
| Installed game discovery & launch | `<queries>` manifest declarations + `PackageManager.getLaunchIntentForPackage()` | Includes Brawl Stars (`com.supercell.brawlstars`) preset without requesting `QUERY_ALL_PACKAGES`. |

## What OpenPing CANNOT Do (Android Security Boundaries)

1. **No clearing other apps' private caches** — Android sandboxes app storage. Only the user (via System Settings) or device owner/root can clear another app's cache.
2. **No force-stopping unrelated apps** — Android prohibits third-party apps from killing other foreground/background apps to boost gaming performance.
3. **No guaranteed ping reduction** — Network latency depends on physical distance, ISP routing, Wi-Fi/cellular signal quality, and game server location. If a relay is slower than your direct route, OpenPing **explicitly warns you and offers Direct Play**.
4. **No system-wide CPU % / GPU / RAM "overclock"** — Since Android 8+, `/proc/stat` is restricted from untrusted apps, and normal apps cannot alter CPU/GPU governors or magically create RAM.
5. **No raw ICMP sockets** — Standard non-root Android apps cannot send arbitrary raw ICMP packets reliably; OpenPing uses UDP echo probes with monotonic timestamps against real relay servers.
6. **Single active VPN slot** — Android permits only one `VpnService` connection at a time. Starting OpenPing's VPN disconnects any other active VPN.
7. **Relay payload encryption caveat** — The companion custom UDP relay focuses on low-overhead telemetry, HMAC-SHA256 authenticated probes/control headers, sequencing, and deduplication. It is **not** a substitute for WireGuard/TLS full-tunnel privacy encryption on untrusted networks.
8. **No private key exposure** — Optional relay PSKs are stored using Android Keystore-backed encrypted preferences (`EncryptedSharedPreferences`) and are stripped from all logs and diagnostics exports.

## Brawl Stars Fair-Play Safety (Anti-Ban Considerations)

- **Zero modification or hooking:** OpenPing never alters Brawl Stars APK files, never injects memory/overlays, never reads screen contents, and never uses Accessibility Services or automation.
- **Zero packet tampering:** Probes and health checks use OpenPing's own control packets only; game traffic payloads are never inspected or modified.
- **Direct-play default:** Brawl Stars uses a Fair-Play Safe Profile with `autoVpnEnabled = false` by default, preventing unnecessary IP/region hopping that could look suspicious.
- **Honest disclaimer:** No third-party app can *guarantee* a game publisher's enforcement decisions. Playing directly on your normal connection is always the lowest-risk option for competitive/ranked Brawl Stars sessions.

