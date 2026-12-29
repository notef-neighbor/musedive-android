# Third-party notices

Created: 2026-12-16

Code and data this repository is based on. The project itself is licensed under the Apache License 2.0 ([LICENSE](LICENSE)).

## Muse Gadget SDK (Meta Platforms, Inc., Apache-2.0)

<https://github.com/facebookincubator/muse-gadget-sdk> (commit `6a1630e`).
Copyright (c) Meta Platforms, Inc. and affiliates. The license text is the same Apache License 2.0 as [LICENSE](LICENSE).

The Kotlin port follows MuseDive for iPhone's Swift port of the same SDK. Each ported file carries a header naming
its SDK sources and stating that it was modified.

| File in this repository | Based on |
|---|---|
| `core/src/main/kotlin/.../muse/MuseNoiseException.kt`, `MuseProto.kt`, `MuseEnvelopes.kt`, `MuseNoiseFrame.kt`, `MuseCipherState.kt`, `MuseNoiseHandshake.kt` | `linux/src/musegadget/noise/`, translated and modified |
| `core/src/main/kotlin/.../muse/MuseTransport.kt`, `MuseControl.kt` | `linux/src/musegadget/noise/` and `link_client.py`, translated and modified |
| `core/src/main/kotlin/.../muse/MuseHosts.kt` | `linux/src/musegadget/server_hosts.py` and `ble_setup.py`, translated and modified |
| `core/src/main/kotlin/.../muse/MusePairingRecord.kt` | `linux/src/musegadget/muse_api.py` and `ble_setup.py`, translated and modified |
| `core/src/main/kotlin/.../muse/MuseBleFraming.kt` | `linux/src/musegadget/ble_framing.py`, translated and modified |
| `core/src/main/kotlin/.../muse/MusePairingSession.kt` | `linux/src/musegadget/pairing.py`, translated and modified |
| `core/src/main/kotlin/.../link/GadgetSession.kt`, `GadgetConnection.kt`, `MuseApi.kt` | `linux/src/musegadget/link_client.py` and `muse_api.py`, translated and modified |
| `core/src/main/kotlin/.../pairing/PairingResponder.kt` | `linux/src/musegadget/ble_setup.py` and `linux/src/musegadget/data/ble_helper.swift` from the unmerged pull request #702 (not in commit `6a1630e`), adapted |
| `core/src/test/kotlin/.../muse/MuseProtocolTest.kt`, `pairing/PairingResponderTest.kt` | The SDK's test vectors `link_pairing_v5.json` and `vm-select-v1.json`, copied |
| `core/src/test/kotlin/.../muse/MuseNoiseXXResponder.kt` | `linux/src/musegadget/noise/`, translated and modified (test only) |

## cacophony test vectors (public domain)

<https://github.com/haskell-cryptography/cacophony>, `vectors/cacophony.txt`, released into the public domain
(The Unlicense). The `Noise_XX_25519_AESGCM_SHA256` entry is copied into
`core/src/test/kotlin/.../muse/NoiseVectorTest.kt`.

## Libraries fetched at build time (not in the repository)

| Library | License |
|---|---|
| Bouncy Castle `bcprov-jdk18on` | Bouncy Castle License (MIT-style) |
| kotlinx-coroutines, kotlinx-serialization | Apache-2.0 |
| OkHttp | Apache-2.0 |
| AndroidX / Jetpack Compose | Apache-2.0 |
| JUnit | Eclipse Public License 2.0 (tests only) |

## Avatar renderer

The APK includes the Muse Gadget SDK pixel renderer from commit
`6a1630e38ee1444b648beea70b02a2ef10bc9ac1` under Apache-2.0.
See [avatar/README.md](avatar/README.md) for the source files and [NOTICE](NOTICE) for attribution.

## Bouncy Castle 1.87

MIT License (https://opensource.org/licenses/MIT)

Copyright (c) 2000-2026 The Legion of the Bouncy Castle Inc. (https://www.bouncycastle.org).
Permission is hereby granted, free of charge, to any person obtaining a copy of this software and
associated documentation files (the "Software"), to deal in the Software without restriction,
including without limitation the rights to use, copy, modify, merge, publish, distribute,
sub license, and/or sell copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions: The above copyright notice and this
permission notice shall be included in all copies or substantial portions of the Software.

**THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT
NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT
OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.**


## Local QR scanning

- JourneyApps ZXing Android Embedded 4.3.0 (Apache-2.0): https://github.com/journeyapps/zxing-android-embedded
- ZXing core (Apache-2.0): https://github.com/zxing/zxing
- Apache License 2.0 text: see LICENSE in this repository.
