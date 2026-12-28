# Third-Party Library Notices · إشعارات المكتبات المدمجة

This document lists only the third-party libraries and components actually bundled inside **Local Cinema TV** (`com.meedx.localcinema.tv`) and **Local Cinema Manager** (`com.meedx.localcinema.manager`) version **2.0.0**.

---

## Local Cinema TV Audio Visualizer (`Apache-2.0`)

- `MusicSpectrum.kt` (lock-free ring-buffered, Hann-windowed 1024-sample FFT analyzer) and `GoldenSpectrum.kt` (full-screen Canvas visualizer) carry `SPDX-License-Identifier: Apache-2.0`.
- Licensed under the Apache License, Version 2.0: https://www.apache.org/licenses/LICENSE-2.0

---

## Local Cinema TV (`com.meedx.localcinema.tv`)

| Component | License | Upstream / Notice |
| --- | --- | --- |
| AndroidX Jetpack (Compose, Room, DataStore, Core, AppCompat, Lifecycle) | Apache-2.0 | https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt |
| AndroidX Media3 / ExoPlayer (`1.11.1`) | Apache-2.0 | https://github.com/androidx/media |
| `media3-ffmpeg-decoder` (`1.11.1+2`) | Apache-2.0 / LGPL-2.1 | https://github.com/androidx/media |
| `libtorrent4j` (`2.1.0-39`) | MIT | https://github.com/aldenml/libtorrent4j/blob/master/LICENSE.md |
| `libtorrent` (via `libtorrent4j`) | BSD-3-Clause | https://www.libtorrent.org/license.html |
| SMBJ (`0.14.0`) | Apache-2.0 | https://github.com/hierynomus/smbj |
| Rapid7 DCERPC (`0.12.13`) | Apache-2.0 | https://github.com/rapid7/vm-dcerpc |
| Coil 3 Compose (`3.1.0`) | Apache-2.0 | https://github.com/coil-kt/coil |
| Java-WebSocket (`1.6.0`) | MIT | https://github.com/TooTallNate/Java-WebSocket |
| ZXing Core (`3.5.4`) | Apache-2.0 | https://github.com/zxing/zxing/blob/master/COPYING |
| SLF4J (`2.0.17`) | MIT | https://www.slf4j.org/license.html |
| Kotlin Coroutines (`1.11.0`) | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| Lucide Icons | ISC | https://lucide.dev/license |
| Bundled Subtitle Fonts (Almarai, Cairo, IBM Plex Sans Arabic, Inter, Montserrat, Noto Naskh Arabic, Noto Sans, Noto Sans Arabic, Open Sans, Roboto, Tajawal) | SIL Open Font License 1.1 | Bundled `*_OFL.txt` notices inside the app |

---

## Local Cinema Manager (`com.meedx.localcinema.manager`)

| Component | License | Upstream / Notice |
| --- | --- | --- |
| AndroidX Jetpack (Compose, WorkManager, DocumentFile, Core, AppCompat, Lifecycle) | Apache-2.0 | https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt |
| Mozilla GeckoView (`160.0`) | MPL-2.0 | https://www.mozilla.org/MPL/2.0/ |
| NanoHTTPD (embedded HTTP / WebDAV server) | BSD-3-Clause | https://github.com/NanoHttpd/nanohttpd |
| OkHttp (`5.3.2`) | Apache-2.0 | https://github.com/square/okhttp |
| NewPipe Extractor (`v0.27.1`) | GPL-3.0-or-later | https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.27.1#license |
| jsoup (`1.24.1`) | MIT | https://github.com/jhy/jsoup |
| ZXing Android Embedded (`4.3.0`) | Apache-2.0 | https://github.com/journeyapps/zxing-android-embedded |
| Backdrop (`kyant0`, `2.0.1`) | Apache-2.0 | https://github.com/Kyant0/AndroidLiquidGlass |
| Kotlin Coroutines (`1.11.0`) | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| Lucide Icons | ISC | https://lucide.dev/license |
| Google Play Services Auth (`21.3.0`) | Google Terms | https://developers.google.com/android/guides/overview |
