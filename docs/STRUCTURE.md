# Structure

Created: 2026-12-16

| Path | Contents |
|---|---|
| `core/` | Pure Kotlin/JVM module: Muse protocol port, gadget link session, command logic, plan language, cues. Unit-tested with `./gradlew :core:test`; no Android imports |
| `app/` | Android app module: accessibility service, foreground link service, talking, pairing, notifications, Compose UI |
| `docs/` | Design and reference documents (`DESIGN.md`, `API-REFERENCE.md`) |
| `gradle/` | Version catalog (`libs.versions.toml`) and the Gradle wrapper |
| `README.md` / `README.ja.md` | Overview and build steps (English / Japanese) |
| `LICENSE` / `NOTICE` | Apache-2.0 text / copyright and Muse Gadget SDK attribution |
| `THIRD_PARTY_NOTICES.md` | Each file ported from the Muse Gadget SDK and its origin; test-vector sources; build-time libraries |
| `core/src/testFixtures/` | Fake Muse REST and WebSocket server (fake), Link Control (link), Noise responder (muse), emulator instructions |
| `app/src/debug/res/xml/` | Debug-only loopback network policy for the link test |
| `mac-relay/` | One-time Mac Bluetooth relay over USB for Muse and MuseDive on the same Android phone |
| `linux-relay/` | One-time Linux (BlueZ) Bluetooth relay over ADB for Muse and MuseDive on the same Android phone |
| `avatar/` | Pixel renderer, native builds and pose tests |
| `app/src/main/kotlin/gg/neighbor/musedive/ui/theme/` | Instrument palette and shared Compose components |
| `app/src/test/kotlin/gg/neighbor/musedive/ui/` | Roborazzi captures and interaction tests |
| `app/src/test/kotlin/gg/neighbor/musedive/ui/home/` | Home state and main key tests |
