# Local Cinema

<p>
  <a href="https://github.com/alnouri96/local-cinema/releases/latest">
    <img src="https://img.shields.io/github/v/release/alnouri96/local-cinema?style=for-the-badge&label=Latest_Release&color=E5A93B&labelColor=171717&logo=github&logoColor=FFFFFF" alt="Latest Release" />
  </a>
  <a href="https://github.com/alnouri96/local-cinema/releases/download/v1.0.2/LocalCinema-TV-v1.0.2.apk">
    <img src="https://img.shields.io/badge/Android_TV-Download_APK-E5A93B?style=for-the-badge&logo=android&logoColor=FFFFFF&labelColor=171717" alt="Download Local Cinema TV APK" />
  </a>
  <a href="https://github.com/alnouri96/local-cinema/releases/download/v1.0.2/LocalCinema-Manager-Phone-v1.0.2.apk">
    <img src="https://img.shields.io/badge/Android_Phone-Manager_APK-E5A93B?style=for-the-badge&logo=android&logoColor=FFFFFF&labelColor=171717" alt="Download Local Cinema Manager Phone APK" />
  </a>
  <a href="https://meedx.pages.dev/downloads">
    <img src="https://img.shields.io/badge/MEEDX-Downloads_%26_Guide-E5A93B?style=for-the-badge&logo=googlechrome&logoColor=FFFFFF&labelColor=171717" alt="Downloads and Setup Guide" />
  </a>
</p>

Local Cinema TV plays your library on Android TV from device storage, USB, or SMB. Local Cinema Manager controls the TV and casts supported media from your phone over the local network.

Both apps are **open source and 100% free**.

التطبيقان **مفتوحا المصدر ومجانيان بالكامل**. يشغّل تطبيق التلفاز مكتبتك من وحدة تخزين أو من مشاركة SMB. يدير تطبيق الهاتف التلفاز ويرسل الوسائط إليه عبر الشبكة المحلية.

[Source code / الكود المصدري](https://github.com/alnouri96/local-cinema) · [Third-party licenses / تراخيص الجهات الخارجية](docs/THIRD_PARTY.md)

**Current stable release / الإصدار المستقر** · `v1.0.2` (`versionCode = 22`)

[Downloads Center](https://meedx.pages.dev/downloads) · [Setup and add-ons](https://meedx.pages.dev/apps/local-cinema) · [Bilingual changelog / سجل التغييرات](CHANGELOG.md)

| Android APK | SHA-256 |
| --- | --- |
| [LocalCinema-TV-v1.0.2.apk](https://github.com/alnouri96/local-cinema/releases/download/v1.0.2/LocalCinema-TV-v1.0.2.apk) | `94a48d7babb7b6c500d3e1eb5d300f5599f3631e46b9dba2c2f4271ae3ab0b7d` |
| [LocalCinema-Manager-Phone-v1.0.2.apk](https://github.com/alnouri96/local-cinema/releases/download/v1.0.2/LocalCinema-Manager-Phone-v1.0.2.apk) | `39632b74b2a8242611aadf169a9b704eb025c6215e0e089f220d9dcd730aa78d` |

[Checksum file / ملف البصمات](https://github.com/alnouri96/local-cinema/releases/download/v1.0.2/checksums.txt)

## Features / الميزات

- Play local, USB and SMB libraries with Media3 or Nova. Both players support independent dual subtitles, eleven bundled fonts, imported fonts, smart search and season ZIP subtitle packs.
- TV Favorites, Watchlist and Watched sync with Trakt. The phone companion supports QR pairing, remote navigation, casting and TV settings management.
- يدعم تطبيق التلفاز المكتبات المحلية وUSB وSMB، والترجمة المزدوجة المستقلة، و11 خطاً مدمجاً، والبحث التلقائي وباكجات ترجمة المواسم.
- تتزامن المفضلة وقائمة المشاهدة وتمت المشاهدة مع Trakt. يدعم تطبيق الهاتف الاقتران عبر QR والريموت وبث الوسائط وإدارة إعدادات التلفاز.

## Source and development

Clone with the pinned native submodules to build either app.

```sh
git clone --recurse-submodules https://github.com/alnouri96/local-cinema.git
```

| Path | Purpose |
| --- | --- |
| [Video](Video/) | Android TV interface and player |
| [Phone](Phone/) | Android companion, browser, casting, and TV control |
| [MediaLib](MediaLib/) and [FileCoreLibrary](FileCoreLibrary/) | Media indexing, playback integration, and file access |
| [shared-providers](shared-providers/) and [shared-updater](shared-updater/) | Provider clients and app updates |

Start with [AGENTS.md](AGENTS.md) and [HANDOFF.md](HANDOFF.md). Use the [release procedure](docs/RELEASE.md) to build signed APKs and verify them on both devices. See [third-party sources and licenses](docs/THIRD_PARTY.md) for attribution.

## Website and releases

The MEEDX WEB checkout tracks the [public site repository](https://github.com/alnouri96/meedx). It serves the download links, setup guide, and OTA feed. Build the Android packages here. Use the website checkout's `docs/RELEASE.md` for the public release and Cloudflare Pages steps.
