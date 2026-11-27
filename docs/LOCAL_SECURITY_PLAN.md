# Tellyscope Local — security scope

## Pinned upstream inputs

- Application: man15h/tellyscope @ 3a72cf4db339a034eb358baf2289112b742d698f
- Device catalog candidate: man15h/tellyscope-devices @ 59406e5feb035f80a336a86799527ed2f4d02e15
- These pins establish reproducible review inputs, not an endorsement of every file. Verify licensing, hashes, signatures where present, and contents before embedding.

## Approved scope

1. Restrict application-initiated network communication to the local TV connection and necessary LAN discovery.
2. Embed reviewed device catalogs, launcher metadata, and artwork in the APK.
3. Remove runtime update checks.
4. Remove runtime custom catalog URLs.
5. Remove automatic APK downloads; retain manually selected local APK installation.
6. Strengthen protection of core TV packages, especially networking, ADB, Bluetooth, input and stock Home components.
7. Review and strengthen operation history and undo, accurately distinguish irreversible actions.
8. Require explicit confirmation for risky operations, including bulk disable, DNS changes, reset and file deletion.
9. Gate interactive ADB shell behind explicit advanced mode.
10. Implement a read-only mode that prevents mutation at the operation boundary.
11. Evaluate Android Keystore-backed protection of the ADB private key and compatibility before implementation.
12. Verify device identity on reconnect; never silently accept an identity mismatch.
13. Use a distinct application ID and signing key.
14. Review source, dependencies, native code and TV-side helpers.
15. Verify actual network traffic on the installed build.

Not approved: enforcing TLS-only ADB, disabling auto-reconnect, disabling automatic LAN discovery. Additional product changes require approval.

## Initial static review

- DeviceLists.kt: two runtime catalogs; custom HTTPS URLs, network fetch and cache; device catalog constructor has no signature keys. Pin and embed reviewed snapshots, fail closed for absent/invalid assets.
- Launchers.kt / AdbDeviceSource.kt: shared catalog startup/foreground refresh; unsigned data can still be displayed/used in some paths. Remove runtime fetch entry points, not just UI.
- Connector.kt: persistent ADB private key via Kadb file store; inspect upstream key handling and evaluate encryption compatibility. INTERNET permission remains necessary for LAN sockets and alone does not distinguish LAN from WAN.
- DeviceLink.kt / DeviceStore.kt: reconnect and persisted endpoint identity require review, including existing wireless service identifier.
- Protected.kt / Actions.kt / Reset.kt: existing protections must cover all mutating entry points including reset, bulk and undo; do not claim a package is safe solely because its name is absent from a denylist.
- AdbShell.kt / Files.kt: shell, install, sync push, reboot and exec are separate mutation paths; enforce read-only policy across all of them. Review TV-side monitoring helpers for temporary writes before promising strict read-only semantics.
- Tweaks.kt: DNS test invokes a public connectivity hostname from the TV; distinguish TV-initiated traffic from phone traffic and remove unsolicited public probes under local-only policy. Audit all remaining commands that may initiate external traffic.
- NetworkNames.kt / LanScanner.kt: reverse DNS can generate outbound queries; audit resolver and discovery behavior. Validate actual Wi-Fi/Ethernet route and resolved addresses, including IPv6, not simply RFC1918 prefix checks.
- gradle/libs.versions.toml: Kadb 2.1.5, kadb-mdns 2.1.4; inspect actual resolved dependency graph and source; no conclusions about absence of vulnerabilities yet.
- Build flavors: use the Play-like local-only path as baseline, exclude GitHub downloader/update sources; audit merged manifest and all runtime network APIs. Preserve GPL and third-party notices.

## Acceptance gates

- Pin and verify the source and data snapshots; offline cold start with functioning catalog and no runtime external URL retrieval.
- Static inventory of all runtime networking and mutation paths, plus dependency review.
- Automated tests for public/non-LAN destinations, malformed catalogs, changed TV identity, read-only mutation rejection, protected-package enforcement, confirmation and undo outcomes.
- Build with separate application ID and owner-controlled signing; inspect final APK, merged manifest, dependencies and embedded assets.
- Real-device network capture and functional checks: no unsolicited WAN traffic from the app; necessary LAN ADB/discovery works; no destructive test on production TV without explicit operator approval.
- Do not claim completion until the corresponding evidence exists.

Status: initial targeted source review only; implementation, complete audit, build and real-device verification pending.
