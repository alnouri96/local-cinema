# Local Cinema Changelog · سجل تحديثات Local Cinema

## [Unreleased]

### TV

### Phone

### Shared

---

## [2.1.0] - 2026-12-31 (`versionCode = 27`)

<div dir="rtl" align="right">

> **ملاحظة الترقية:**
> يمثّل **`v2.1.0`** ترقيةً مباشرةً فوق **`v2.0.0`** دون الحاجة لإزالة التطبيق، مع الحفاظ الكامل على الإعدادات والبيانات المحلية. إذا كنت ما تزال على **`v1.0.5`** القديمة، فاحذفها لمرة واحدة فقط قبل تثبيت **`v2.1.0`** من https://meedx.pages.dev/downloads (كود Downloader: `3213660`).

### العربية

#### التلفاز · <bdi>Local Cinema TV</bdi> (`com.meedx.localcinema.tv`)

- **وضع «سينمانا شبكتي» الجديد بالكامل:** إضافة وضع «سينمانا شبكتي» الكامل داخل التطبيق مع زر تبديل سريع من القائمة الجانبية (شعارا CS/LC)، وتصفّح للأفلام والمسلسلات والمجموعات و«قائمتي» مع زر «تحديث» مدمج بجانب التبويبات، وتسجيل دخول مستقل على التلفاز، وبث حتى 4K، وتخطّي المقدمة التلقائي و«المشاهدة العائلية»، ومزامنة اختيارية باتجاه واحد مع Trakt.
- **جودات ذكية وبحث متقدّم في سينمانا:** اختيار أعلى دقة متاحة تلقائياً مع تسميات نظيفة، وكشف وإخفاء الجودات الوهمية (4K) وتفادي أخطاء HTTP 403 بصمت، وإخفاء زر اختيار الصوت عند وجود مسار واحد فقط، مع فلاتر بحث منسدلة (القسم، تصنيفات متعددة مع بحث داخلي، سنوات تنازلية 2026 → 1905 باختصارات سريعة، التقييم، و12 خيار ترتيب) وتحميل صفحات إضافية عبر «عرض المزيد ↓» عند التنقّل للأسفل.
- **واجهة تفاصيل موحّدة وتبويبات مواسم بلا سقف:** توحيد شاشات تفاصيل الأفلام والمسلسلات بين المكتبة المحلية وسينمانا والإضافات مع Trakt، بما يشمل عرض بوستر الموسم والحلقات 16:9، ودوائر الممثلين وصفحة الممثل، وشارات التقييمات والمعلومات التقنية، ونافذة الوصف الكامل، ودعم المسلسلات ذات أكثر من 10 مواسم مع أسهم تمرير وتنقّل سلس، وإعدادات تشغيل موحّدة عبر المصادر.
- **هوية بصرية دافئة وقائمة جانبية دائمة وخلفيات 16:9 سلسة:** تعميق لوحة الألوان الفحمية الدافئة وتحديث إطار التركيز الذهبي-الفضي المتحرّك، وتثبيت القائمة الجانبية العائمة وحجز عمودها بدقّة في العربية (RTL) والإنجليزية (LTR)، مع اختيار ذكي للخلفيات العريضة 16:9 وتلاشي حواف سلس وتلوين محيطي متناسق ورفع وضوح الشعارات الداكنة وجلب الخلفيات العريضة عند التوقف، وتحسين استقرار أداء الرسوميات.
- **تفضيل صيغة ولغة الصوت والفحص المسبق:** ترتيب أولوية لغات الصوت حتى 3 مستويات مع تفضيل صيغة الصوت (مثل Dolby Atmos وTrueHD وDTS) باللغة أولاً ومزامنتها سحابياً، والفحص المسبق لمسارات صوت ملفات المكتبة قبل التشغيل وحفظ تفضيل الصوت لكل عمل، مع الحفاظ على خرج PCM 0 dB الآمن.
- **وضع الفن بإطار اللوحة المتحفية:** تطوير وضع الفن بتصميم إطار لوحة متحفية أنيق وخيارات إطارات متعددة ومجموعات فنية منسّقة مع شاشات تحميل سلسة، مع تحسين جودة صور الأعمال الفنية والإعلانات بنسبة 16:9.
- **لوحة مفاتيح تلفاز ذكية وإدخال حيّ محسّن:** ترقية لوحة المفاتيح المدمجة والإدخال الحيّ من الهاتف باختصارات سريعة، وحذف متسارع عند الضغط المطوّل، وضبط ذكي لاتجاه النص العربي والإنجليزي والروابط، ومؤشّر كتابة حيّ من الهاتف.
- **المشغّل ومؤشّر التحميل ومركز الترجمة:** عزل شريطَي المشغّل ومؤقّتَيهما المستقلّين، وتحديث مؤشّر التحميل إلى نقاط متحرّكة نظيفة بلا صندوق أو نص، وتجميع خطوط الترجمة العربية أولاً في مركز الترجمة مع معاينة فورية وحفظ موضع التنقّل وعزل أسهم أشرطة الضبط.
- **فحص تلقائي للمكتبة ومزامنة WebDAV واستعادة التركيز:** فحص خلفي غير معطّل للمكتبة ومزامنة تلقائية لمجلدات الهاتف المنشورة عبر WebDAV دون المساس بمشاركات SMB، واستعادة دقيقة لموضع التركيز في الرئيسية والتفاصيل والإعدادات، وتعميم حارس منع فتح القائمة الجانبية بالخطأ أثناء التمرير السريع، وإسكات الإشعارات العائمة الروتينية.
- **الربط مع الهاتف والتعافي التلقائي وكفاءة التخزين:** شاشة ربط هادئة ومنظّمة مع تدوير آمن لرموز الاقتران ومنع تكرار الأجهزة المقترنة، وتشخيص محسّن لمسارات الريموت الهجين، والتعافي التلقائي لخدمة إمكانية الوصول مع حفظ خدمات النظام الأخرى، وتحديث بطاقة الساعة والطقس والتحية ونافذة إشعارات المكتبات المفتوحة، وتحسين كفاءة حفظ الإعدادات وتقليل استهلاك الذاكرة.

#### الهاتف · <bdi>Local Cinema Manager</bdi> (`com.meedx.localcinema.manager`)

- **إدخال نصّي حيّ محسّن للتلفاز:** ترقية حقل الكتابة المباشرة للتلفاز لدعم اقتراحات لوحة مفاتيح الهاتف والتصحيح التلقائي والكتابة العربية والإنجليزية التنبؤية والمزامنة العكسية مع التلفاز.
- **بطاقة حساب سينمانا مستقلة وتحسينات العرض:** إضافة بطاقة حساب سينمانا مستقلة عن جلسة التلفاز لفتح سينمانا مباشرةً من المتصفح المدمج، مع إصلاح قصّ النص الإنجليزي على الشاشات القياسية.
- **مزامنة فورية للمجلدات ومفاتيح المزوّدين:** مزامنة فورية لتبديل إظهار أو إخفاء مجلدات الهاتف المنشورة على التلفاز، ودفع قسري لمفاتيح المزوّدين الخمسة مع تأكيد الاستلام من التلفاز، وإصلاح موضع التمرير في قسم المكتبات لمنع قصّ المجلد الأول.
- **ثبات زر الماوس الهوائي وتجربة الريموت:** تثبيت ظهور زر تبديل الماوس الهوائي على لوحة اللمس مع إخفاء المؤشر تلقائياً عند فتح لوحة المفاتيح وتحرير تركيز حقل النص فور إغلاقها.
- **اتصال أذكى واستقرار إعادة الاتصال:** إيقاف حلقة إعادة الاتصال التلقائية عند انتهاء صلاحية المصادقة وتحديث مؤشرات حالة الاتصال بدقة، مع إصلاح اقتران رمز الدخول.
- **الفقاعة العائمة وتشغيل الموسيقى:** ضبط موضع الفقاعة العائمة في العربية والإنجليزية وإخفاؤها تلقائياً أثناء النوافذ المفتوحة، ومنع إعادة تشغيل الأغنية النشطة عند النقر عليها في قسم الموسيقى مع الإبقاء على شريط تحكم مصغّر واحد.

#### المشترك · التلفاز والهاتف

- **النسخ الاحتياطي السحابي v3 والاستقرار العام:** توسيع النسخ الاحتياطي السحابي v3 ليشمل إعدادات الصوت المفضّل وفلاتر وتفضيلات سينمانا غير السرّية وإعدادات المشغّل الموحّدة، مع تحسينات شاملة للأداء والاستقرار في التطبيقين.
- **ترقية مباشرة فوق v2.0.0 وأمان ومحاذاة كاملة:** الحفاظ الكامل على شهادة التوقيع للترقية المباشرة فوق v2.0.0 دون مسح البيانات، ومحاذاة 16 KB على arm64-v8a، وخلو تام من أي مفاتيح أو أسرار مضمّنة.

</div>

---

> **Upgrade notice:**
> **`v2.1.0`** installs directly in-place over **`v2.0.0`**, preserving all settings and local data. Users still on legacy **`v1.0.5`** should uninstall it once before installing **`v2.1.0`** from https://meedx.pages.dev/downloads (Downloader code `3213660`).

### English

#### TV · Local Cinema TV (`com.meedx.localcinema.tv`)

- **All-New Cinemana Shabakaty Mode:** Added a full Cinemana Shabakaty mode with a quick sidebar mode switcher (CS/LC), browsing for movies, series, collections, and My Lists (with an inline Refresh button alongside the tabs), independent TV sign-in, streaming up to 4K, auto skip intro and Family Watch, and optional one-way Trakt sync.
- **Smart Quality Selection & Advanced Search in Cinemana:** Automatic highest-quality selection with clean labels, silent detection and hiding of unavailable or fake 4K entries to prevent HTTP 403 errors, hiding the audio selector button when only a single audio track is available, plus dropdown search filters (section, multi-select genres with inline search, descending years 2026 → 1905 with quick shortcuts, rating, and 12 sort modes) and paged "Load more ↓" loading on D-pad Down.
- **Unified Details Experience & Unlimited Season Tabs:** Unified movie and series detail screens across Local Library, Cinemana, and Add-ons with Trakt, featuring 16:9 episode rows, circular cast profiles and actor pages, ratings and technical badges, full overview sheet, support for shows with more than 10 seasons with smooth scroll arrows, and shared playback settings across sources.
- **Warm Obsidian-Gold Polish, Persistent Sidebar & Seamless 16:9 Backdrops:** Refined the deeper Warm Obsidian-Gold palette with an animated gold-silver focus border, persistent floating sidebar with a cleanly reserved column in Arabic (RTL) and English (LTR), smart 16:9 wide backdrop selection with seamless edge feathering, adaptive ambient tinting, dark logo legibility boost, on-demand wide backdrop fetching, and major GPU stability improvements.
- **Audio Language & Format Priority with Pre-Playback Probe:** Added 3-level audio language priority alongside preferred audio format selection (such as Dolby Atmos, TrueHD, and DTS) ranked after language and synced via Cloud Backup, plus pre-playback audio track probing for library files and per-title audio preferences, while preserving safe PCM 0 dB output.
- **Museum Matte Frame Art Mode:** Upgraded Art Mode with a museum-style matte frame canvas, selectable frame styles, curated fine-art collections, and smooth loading placeholders, alongside cleaner 16:9 artwork for trailers.
- **Smart TV Keyboard & Live Typing Upgrades:** Upgraded the built-in TV keyboard and live phone typing with quick shortcuts, accelerating delete on long press, smart Arabic/English/URL text direction handling, and a live phone-typing indicator.
- **Player Controls, Dots Loading Indicator & Subtitle Center:** Separated the two player bars with independent timers, replaced spinners with a clean dots-only loading animation, grouped Arabic fonts first in the Subtitle Center with live focus preview, and isolated D-pad slider navigation.
- **Auto Library Scan, WebDAV Sync & Focus Reliability:** Added non-blocking background library scanning and automatic sync for published mobile WebDAV folders without touching SMB shares, accurate focus restoration across Home, Details, and Settings, a generalized sidebar edge guard preventing accidental opens during fast scrolling, and quieter routine toast notifications.
- **Phone Link, Accessibility Auto-Heal & Storage Efficiency:** Added a calmer Phone Link screen with secure pairing code rotation and duplicate-device prevention, enhanced hybrid remote diagnostics, automatic Accessibility service self-healing that preserves other services, improved Weather & Clock greetings, an updated third-party notices modal, and batched preference writes for lower memory and I/O overhead.

#### Phone · Local Cinema Manager (`com.meedx.localcinema.manager`)

- **Upgraded Live TV Typing:** Upgraded the live TV text field to support phone keyboard suggestions, autocorrect, predictive Arabic/English typing, and reverse sync with the TV.
- **Independent Cinemana Account Card:** Added an independent Cinemana account card decoupled from the TV session for direct access in the built-in browser, and fixed English text truncation on standard phone widths.
- **Instant Folder Visibility & Provider Key Sync:** Added instant Phone-to-TV sync when toggling mobile library folder visibility, forced push of all five provider keys with TV confirmation, and fixed top scroll anchoring in Libraries so the first folder is never clipped.
- **Persistent Air Mouse Toggle & Remote Polish:** Kept the Air Mouse toggle button always visible on the touchpad, automatically hiding the cursor while typing and clearing text field focus when the keyboard closes.
- **Smarter Reconnection & Auth Handling:** Stopped automatic reconnect loops on expired authentication with accurate connection status badges, and fixed code-based pairing flow.
- **Floating Bubble Placement & Music Tap Fix:** Improved floating bubble placement for RTL/LTR with automatic hiding while sheets are open, and prevented active music tracks from restarting on tap while keeping a single compact mini-player bar.

#### Shared · TV & Phone

- **Cloud Backup v3 & Overall Reliability:** Extended Cloud Backup v3 to include preferred audio format, non-secret Cinemana preferences/search filters, and unified player settings, alongside broad performance and stability improvements across both apps.
- **Direct In-Place Upgrade from v2.0.0, Security & Alignment:** Preserved signing certificate continuity for direct in-place upgrades over v2.0.0 without data loss, 16 KB page alignment on arm64-v8a, and zero embedded provider keys or secrets.

### Downloads & SHA-256

| APK | Package ID | Version Code | Size (bytes) | SHA-256 |
| --- | --- | ---: | ---: | --- |
| `LocalCinema-TV-v2.1.0.apk` | `com.meedx.localcinema.tv` | `27` | `41,934,041` | `50176ed5935ed78a27352652e0aa67f18e572c16c04a9c06dead504c1235eb48` |
| `LocalCinema-Manager-Phone-v2.1.0.apk` | `com.meedx.localcinema.manager` | `27` | `209,577,079` | `fb1367cea4243fd1246989d2630ea4b4f4686314fd1a082500c145ebb7c70897` |

Signing certificate SHA-256: `ea8ac52649340e79b6fcddf3a9e9942e56c4c5e16f2de1f63d7d70e99cf398ec`

---

## v2.0.0 (`versionCode = 26`, 2026-12-28)

> **Important one-time upgrade notice (from v1.0.5):**
> `v2.0.0` is a complete clean-slate rebuild of both apps. If you have **`v1.0.5`** installed, please **uninstall it once** before installing **`v2.0.0`** from https://meedx.pages.dev/downloads (Downloader code `3213660`). Uninstalling clears local app data on the device — create a cloud backup first if needed. Starting from **`v2.0.0+`**, all future updates install directly in-place through the dedicated `/api/v3/version.json` update channel.

<div dir="rtl" align="right">

> **تنبيه هام للترقية لمرة واحدة (من v1.0.5):**
> يمثّل الإصدار **`v2.0.0`** إعادة بناء كاملة من الصفر للتطبيقين. إذا كان لديك إصدار **`v1.0.5`** مثبّتاً، يُرجى **حذفه لمرة واحدة فقط** قبل تثبيت **`v2.0.0`** من https://meedx.pages.dev/downloads (كود Downloader: `3213660`). ملاحظة: حذف التطبيق يمسح البيانات المحلية على الجهاز، لذا يُفضّل أخذ نسخة احتياطية سحابية أولاً عند الحاجة. اعتباراً من **`v2.0.0+`** ستصلك جميع التحديثات القادمة وتُثبَّت مباشرةً فوق التطبيق عبر قناة `/api/v3/version.json` المستقلة.

</div>

### English

#### Local Cinema TV (`com.meedx.localcinema.tv`)

- **Clean Kotlin & Jetpack Compose for TV architecture**: Full modern rebuild with Obsidian-Gold glass overlays (`#B80E0E12`), a crisp gold focus ring from the first frame, automatic focus & scroll restore on `BACK`, no unwanted auto-keyboard on focus, and full Arabic RTL / English LTR parity.
- **Media3 1.11.1, Rotation & Safe 4K Audio**: FFmpeg decoding, G08 Safe `0 dB` PCM multichannel downmix, automatic `SURFACE_VIEW` / `TEXTURE_VIEW` selection for rotated streams, and strict isolation of `DIRECT_FILE_OR_SMB` playback from Live TV, add-ons, Room progress, and Trakt.
- **SMB 3.1.1 Read-Only Streaming**: Read-ahead buffering (`64 MiB` target, `16 MiB` ring buffer) tuned for smooth high-bitrate 4K/HDR playback over local network shares.
- **Full-Screen Music Visualizer & Dedicated Fade Controls**: Lock-free 1024-sample Hann FFT `MusicSpectrum` and smooth `GoldenSpectrum` Canvas visualizer (`0.00%` jank), paired with quadratic ease-out `Music Fade-In` (`0.5s` default) and `Next Track Fade` (`0s` default) plus a compact 4-section `⚙` Playback Settings overlay synced live with the phone.
- **Unified & Per-Media Subtitles**: Independent dual subtitles with 11 bundled fonts, custom font import, per-episode bindings, live timing bar, and a `96 MiB` LRU local fallback store.
- **Add-ons, P2P Streaming, Live TV & Art Mode**: Stremio-compatible add-ons, `libtorrent4j 2.1.0-39` P2P streaming (16 KB ELF aligned on `arm64-v8a`), deduplicated Live TV playlists with searchable countries, museum artwork gallery & looping 4K screensaver.
- **CinemaLink `:8765`, Accessibility & IME**: Background `TvLinkService` WebSocket server, hybrid remote diagnostics, Accessibility control, and sequential phone-to-TV keyboard typing (`IME_DELTA` / `IME_ACK`).
- **Scoped Cloud Backup v3 & Dedicated V2+ OTA Channel**: SHA-256 verified backups, direct in-place updates via `/api/v3/version.json`, and clean `#000000` launcher and banner artwork.

#### Local Cinema Manager (`com.meedx.localcinema.manager`)

- **Modern Kotlin & Jetpack Compose Obsidian-Gold UI**: Five fixed LTR icon tabs (`Connection`, `Local Media`, `TV Remote`, `Browser`, `Settings`), Smart Start flow, and fast automatic reconnect (`1700 ms`).
- **Hybrid TV Remote, Touchpad, Air Mouse & Gamepad**: Unified remote customization sheet, responsive pointer/drag control, quick text input synced to TV fields, and `PlaybackServiceGate` media notification.
- **Mobile Libraries & Casting**: Direct HTTP casting on `:8766` and published WebDAV libraries on `:8080` with per-folder visibility toggles.
- **Smooth Music Playback Settings & Bidirectional Sync**: Stable inline `Playback Settings` overlay (`0.29%` jank) with `seq`-guarded two-way sync for playback speed, `Music Fade-In`, `Next Track Fade`, and `Hide TV Controls`.
- **Ad-Blocking GeckoView Browser & Universal Downloader**: Built-in ad/popup blocking, saved sites with reordering, pure-JVM `UniversalMediaExtractor`, and MP4/HLS background downloads via `CinemaMediaDownloader` (no torrent engine on phone).
- **Scoped Cloud Backup v3 & Dedicated V2+ OTA Channel**: Phone-scoped backups with Google Drive OAuth, Trakt PKCE S256 pairing, and direct in-place updates via `/api/v3/version.json`.

#### Shared Across TV & Phone

- **Dual Isolated Update Channels**: `v1.0.5` receives mandatory uninstall-and-reinstall guidance on `/api/v2/version.json`, while `V2.0.0+` uses `/api/v3/version.json` for direct future OTA updates.
- **Security, Alignment & Continuity**: Preserved signing certificate fingerprint (`ea8ac52649340e79b6fcddf3a9e9942e56c4c5e16f2de1f63d7d70e99cf398ec`), `zipalign -P 16 4`, `16 KB` ELF `PT_LOAD` alignment on `arm64-v8a` (`16KiB_BAD=0` on both apps), and zero embedded provider keys.

<div dir="rtl" align="right">

### العربية

#### تطبيق التلفاز <bdi>Local Cinema TV</bdi> (`com.meedx.localcinema.tv`)

- **إعادة بناء كاملة بلغة Kotlin وJetpack Compose للتلفاز**: نوافذ زجاجية داكنة ولمسات ذهبية (`#B80E0E12`) وإطار تركيز ذهبي واضح من أول إطار، واستعادة التركيز وموضع التمرير عند `BACK`، ومنع فتح الكيبورد تلقائياً، ودعم كامل للعربية `RTL` والإنجليزية `LTR`.
- **مشغّل Media3 1.11.1 والدوران والصوت الآمن**: فك ترميز FFmpeg، ومزج صوت `PCM 0 dB` الآمن لأجهزة G08، واختيار تلقائي بين `SURFACE_VIEW` و`TEXTURE_VIEW` للفيديو المدوّر، وعزل كامل لتشغيل `DIRECT_FILE_OR_SMB` عن البث المباشر والإضافات وتقدّم Room وTrakt.
- **بث SMB 3.1.1 للقراءة فقط**: تخزين مسبق متداخل (`64 MiB` هدف و`16 MiB` حلقة) لتشغيل `4K/HDR` بسلاسة عبر الشبكة المحلية.
- **المؤثّر البصري للموسيقى والتدرّج الصوتي المخصّص**: محلّل `MusicSpectrum` (نافذة Hann بـ `1024` عينة FFT) وواجهة `GoldenSpectrum` (`0.00%` تقطيع)، مع `Music Fade-In` (`0.5 ث` افتراضياً) و`Next Track Fade` (`مباشر 0 ث` افتراضياً) ونافذة إعدادات `⚙` مدمجة من 4 أقسام متزامنة لحظياً مع الهاتف.
- **مركز الترجمة الموحّد والخاص بكل وسيط**: ترجمتان مستقلتان مع 11 خطاً مدمجاً واستيراد خطوط مخصّصة وحفظ لكل حلقة وشريط توقيت مباشر ومخبأ محلي `96 MiB` بنظام LRU.
- **الإضافات وبث P2P والبث المباشر ووضع الفن**: إضافات متوافقة مع Stremio ومحرك `libtorrent4j 2.1.0-39` (محاذاة `16 KB` على `arm64-v8a`)، وقنوات بث مباشر خالية من التكرار مع بحث الدول، ولوحات متحفية وشاشة توقف `4K`.
- **CinemaLink ‏`:8765` وإمكانية الوصول ولوحة المفاتيح**: خدمة خلفية مستقرة عبر WebSocket، وتشخيص مسارات الريموت الهجين، وإدخال متسلسل للنصوص (`IME_DELTA` / `IME_ACK`).
- **النسخ الاحتياطي السحابي v3 وقناة تحديث V2+ مستقلة**: نسخ موثّقة ببصمة SHA-256، وتحديثات مستقبلية مباشرة عبر `/api/v3/version.json`، وشعار ولافتة بخلفية `#000000` نقية.

#### تطبيق الهاتف <bdi>Local Cinema Manager</bdi> (`com.meedx.localcinema.manager`)

- **واجهة Obsidian-Gold حديثة بـ Kotlin وJetpack Compose**: خمسة تبويبات أيقونات ثابتة بترتيب LTR (`Connection`، `Local Media`، `TV Remote`، `Browser`، `Settings`)، وبداية ذكية، وإعادة اتصال سريعة (`1700 ms`).
- **ريموت هجين ولوحة لمس وماوس هوائي ويد ألعاب**: نافذة تخصيص موحّدة للريموت، ونقر وسحب دقيق، وإدخال نصي سريع لحقول التلفاز، وإشعار تشغيل عبر `PlaybackServiceGate`.
- **المكتبات المحمولة والبث**: بث مباشر عبر HTTP ‏`:8766` ومكتبات WebDAV ‏`:8080` مع خيار إظهار/إخفاء لكل مجلد.
- **إعدادات الموسيقى السلسة والمزامنة ثنائية الاتجاه**: طبقة `Playback Settings` ثابتة (`0.29%` تقطيع) مع مزامنة مانعة للارتداد (`seq`) لسرعة التشغيل وتدرّج البدء وتدرّج المقطع التالي ومؤقت إخفاء أزرار التلفاز.
- **متصفح GeckoView المانع للإعلانات والتنزيل الشامل**: حجب الإعلانات والنوافذ المنبثقة، ومواقع محفوظة قابلة للترتيب، واستخراج وسائط نقي (`UniversalMediaExtractor`)، وتنزيل MP4 وHLS في الخلفية عبر `CinemaMediaDownloader` (بدون محرك تورنت على الهاتف).
- **النسخ الاحتياطي السحابي v3 وقناة تحديث V2+ مستقلة**: نسخ مستقلة لنطاق الهاتف عبر Google Drive وربط Trakt بـ PKCE S256 وتحديثات مباشرة مستقبلية عبر `/api/v3/version.json`.

#### المشترك بين التلفاز والهاتف

- **فصل كامل لقنوات التحديث**: يتلقى مستخدمو `v1.0.5` رسالة الحذف وإعادة التثبيت عبر `/api/v2/version.json`، بينما يستخدم `V2.0.0+` قناة `/api/v3/version.json` لتحديثات مباشرة لاحقاً.
- **الأمان والمحاذاة والاستمرارية**: الحفاظ على بصمة شهادة التوقيع (`ea8ac52649340e79b6fcddf3a9e9942e56c4c5e16f2de1f63d7d70e99cf398ec`)، ومحاذاة `zipalign -P 16 4` و`16 KB ELF` على `arm64-v8a` (`16KiB_BAD=0` للتطبيقين)، وخلو كامل من المفاتيح المضمّنة.

</div>

---

## Historical Archive · أرشيف الإصدارات السابقة (`v1.x`)

## v1.0.5 (`versionCode = 25`, 2026-12-07)

### English
- **Bottom-Edge Subtitle Alignment & Anti-Clipping:** Default vertical subtitle offset (`0`) places captions cleanly along the bottom edge with descender protection (`م`، `ي`، `ق`، `و`، `g`، `p`، `q`، `y`) and automatic `+10dp` lift above visible player bars.
- **Two-Step Back Dismiss in Player:** First `Back` press hides visible player HUD layers; second `Back` press exits playback.
- **RTL / LTR Episode Arrow Mirroring:** Automatic directional mirroring for Previous/Next episode icons in Arabic and English.
- **Unified Subtitle Center & Sync:** Single appearance source of truth with full-width D-pad Left/Right size and offset rows, 3 glass popups (Text, Background, Outline), Bold, SDH filter, HDR/Dolby Vision dimming, live preview, and TV/Phone/Google Drive sync.
- **Player HUD Polish:** Raised Media3 bottom bars by `+15dp` and removed the duplicate Subtitle Tracks entry from Preferences.

<div dir="rtl" align="right">

### العربية
- **محاذاة الترجمة عند الحافة السفلية ومنع القصّ:** تثبيت الإزاحة الرأسية الافتراضية على الصفر مع حماية الحروف الهابطة والارتفاع التلقائي بمقدار 10dp فوق أشرطة المشغّل الظاهرة.
- **إخفاء واجهات المشغّل بزر الرجوع:** الضغطة الأولى تُخفي الواجهة الظاهرة دون الخروج، والثانية تُنهي التشغيل.
- **عكس أسهم الحلقات تلقائياً (RTL/LTR):** عكس أيقونتَي الحلقة السابقة والتالية حسب لغة الواجهة.
- **مركز الترجمة الموحّد والمزامنة الشاملة:** إعدادات مظهر موحّدة مع صفوف تحكم بالأسهم و3 نوافذ زجاجية ومعاينة حية ومزامنة بين التلفاز والهاتف وGoogle Drive.
- **تحسينات واجهة المشغّل:** رفع الأشرطة السفلية بمقدار 15dp وإزالة صف مسارات الترجمة المكرّر.

</div>

## v1.0.4 (`versionCode = 24`, 2026-12-03)

### English
- **Gold focus and glass surfaces:** Shared dark translucent glass (`#B80E0E12`), gold headings, silver accents, and a rotating `2 dp` gold focus border across TV screens.
- **Subtitle Center:** Compact translucent layout (`80% × 83%`), deferred track setup after first frame, live timing shortcut, and rounded per-line backgrounds.
- **Playback controls and remote navigation:** Six centered bottom actions in the TV player, automatic `10 dp` subtitle lift, independent HUD timers, and edge-safe home row navigation.
- **Playback and network subtitles:** Larger Media3 buffer target and silent fallback for read-only SMB shares.
- **Phone Manager:** Coordinated version update alongside the TV release.

<div dir="rtl" align="right">

### العربية
- **إطار التركيز والزجاج الشفاف:** زجاج داكن شفاف موحّد (`#B80E0E12`) وعناوين ذهبية وإطار تركيز دوّار بسماكة `2dp`.
- **مركز الترجمة:** أبعاد مدمجة (`80% × 83%`) وتجهيز مسارات مؤجل بعد الإطار الأول واختصار توقيت حي وخلفية مستديرة لكل سطر.
- **شريط المشغّل والتنقّل بالريموت:** ستة أزرار سفلية متمركزة في مشغّل التلفاز وارتفاع تلقائي للترجمة ومؤقّتان مستقلان للواجهة.
- **التشغيل والترجمة عبر الشبكة:** مخزن مؤقت أكبر وحفظ بديل صامت للترجمة على مشاركات SMB للقراءة فقط.
- **تطبيق الهاتف:** تحديث متزامن لرقم الإصدار مع التلفاز.

</div>

## v1.0.3 (`versionCode = 23`, 2026-12-03)

### English
- **Embedded multichannel audio:** FFmpeg audio decoding on Android 8+ with 7.1 PCM downmixing to 5.1/stereo and automatic fallback to the secondary playback path for unsupported formats.
- **Unified Subtitles Hub:** Active indicator badge, language and source path on the selected row, atomic saves, and millisecond timing controls.
- **Playback after standby:** Reopens network sources, reattaches the video surface, resumes from the saved position, and reapplies the HDMI display mode.
- **Live TV navigation and favorites:** Automatic first-item focus, ISO country favorites with Select/Clear All, and cache-bypassing reload.
- **Phone Manager:** Smooth momentum scrolling in Qualities and Downloads sheets and preserved session headers on direct media links.

<div dir="rtl" align="right">

### العربية
- **الصوت المدمج متعدد القنوات:** فك ترميز FFmpeg على Android 8 فأحدث مع مزج 7.1 PCM وانتقال تلقائي إلى المسار البديل عند الحاجة.
- **مركز الترجمة الموحّد:** شارة الحالة الخضراء ومسار الملف في الصف المختار، وحفظ ذري، وضبط توقيت بالملي ثانية.
- **استعادة التشغيل بعد السكون:** إعادة فتح المصدر وربط سطح الفيديو والاستئناف من الموضع المحفوظ وإعادة تطبيق وضع HDMI.
- **التنقّل والمفضلة في البث المباشر:** تركيز تلقائي على أول قناة، وحفظ الدول برموز ISO، وتحديث يتجاوز الكاش.
- **تطبيق الهاتف:** تمرير أكثر سلاسة في نافذتَي الجودات والتحميلات والاحتفاظ بترويسات الجلسة للروابط المباشرة.

</div>

## v1.0.2 (`versionCode = 22`, 2026-12-01)

### English
- **Password & caret-accurate text entry from phone:** Types directly into TV dialogs while hiding the TV on-screen keyboard and restoring accessibility mode afterward.
- **Pixel-aligned mouse clicks and dragging:** Scaled pointer coordinates for 4K displays across Accessibility and Local ADB paths.
- **LTR network fields:** Clean left-to-right entry for server IP, port, share path, username, and password.
- **Phone quick entry & WebSocket sync:** Disables autocorrect, preserves existing `/` prefixes, clears on TV field change, and syncs `FOCUS_FIELD_CHANGED` and pointer events over `:8765`.

<div dir="rtl" align="right">

### العربية
- **إدخال كلمات المرور والنصوص من الهاتف:** كتابة مباشرة عند المؤشر مع إخفاء كيبورد التلفاز مؤقتاً واستعادة وضع خدمة الوصول عند الانتهاء.
- **نقر وسحب دقيق عند المؤشر:** معايرة إحداثيات المؤشر لشاشات 4K عبر خدمة الوصول أو Local ADB.
- **حقول الشبكة باتجاه LTR:** إدخال نظيف للخادم والمنفذ والمسار واسم المستخدم وكلمة المرور.
- **الكتابة السريعة ومزامنة WebSocket:** تعطيل التصحيح التلقائي والحفاظ على `/` الافتراضية ومزامنة نوع الحقل وأحداث المؤشر عبر `:8765`.

</div>

## v1.0.1 (`versionCode = 21`, 2026-12-01)

### English
- **Independent dual subtitles & live preview:** Four layouts, independent language/source/appearance, focus-based font preview, and session timing steps (`±0.1s`).
- **Eleven bundled subtitle fonts:** Six Arabic fonts (Cairo, Tajawal, Almarai, Noto Sans Arabic, IBM Plex Sans Arabic, Noto Naskh Arabic Bold) and five Latin fonts (Inter, Montserrat, Noto Sans, Open Sans, Roboto), plus custom `.ttf`/`.otf` import.
- **Smart subtitle search & season ZIP packs:** Parallel multi-provider search ranked by episode, release group, resolution, and HDR, with automatic ZIP episode matching.
- **SMB write fallback & Favorites/Watchlist/Watched:** Silent TV storage fallback for read-only shares and direct rail access to Trakt-synced lists.
- **Encrypted Trakt pairing & companion controls:** Persistent encrypted OAuth token handoff from phone to TV, refreshed directly against Trakt.
- **First-connection guide & launcher icons:** New-user TV setup guide in Phone Manager and full-bleed black-and-gold launcher icons.
- **Third-party library notices:** Installed version, MEEDX attribution, and bundled library notices directly inside Settings.

<div dir="rtl" align="right">

### العربية
- **ترجمتان مستقلتان ومعاينة حية:** أربعة تخطيطات مع لغة ومصدر ومظهر مستقل لكل مسار ومعاينة فورية للخط وتعديل التوقيت (`±0.1 ث`).
- **أحد عشر خطاً مدمجاً:** ستة خطوط عربية وخمسة لاتينية مع دعم استيراد خطوط `.ttf` و`.otf`.
- **بحث ذكي وباكجات مواسم ZIP:** بحث متوازٍ لدى المزوّدين ومطابقة تلقائية لحلقات المواسم داخل ملفات ZIP.
- **الحفظ البديل للترجمة وقوائم المتابعة:** تخزين بديل تلقائي على التلفاز لمشاركات SMB للقراءة فقط ووصول سريع للمفضلة وقائمة المشاهدة وتمت المشاهدة.
- **ربط Trakt مشفّر ومستمر:** تسليم مشفّر لجلسة OAuth من الهاتف إلى التلفاز مع تحديث مستقل.
- **دليل أول اتصال وأيقونات المشغّل:** بطاقة إرشاد للمستخدم الجديد في الهاتف وأيقونات سوداء وذهبية ممتدة إلى الحواف.
- **إشعارات المكتبات المدمجة:** عرض رقم الإصدار ومعلومات MEEDX وإشعارات المكتبات داخل الإعدادات.

</div>

## v1.0.0 (`versionCode = 20`, 2026-11-27)

### English
- **Remote-first Android TV foundation:** Local, USB, SMB, UPnP, and WebDAV browsing with instant Home return and dark-and-gold context/sort menus.
- **Stremio add-ons & Live TV:** Direct playback for channels, forwarded provider headers, HTTP/HTTPS redirects, Kitsu/TMDB/IMDb lookups, and seven curated add-ons.
- **Family Viewing & Skip Ads:** Optional content and ad-marker checks inside Settings and the player.
- **Continue Watching & persistent watched marks:** Instant updates on removal and gold checkmarks preserved on replay.
- **Phone Manager companion:** Gold download buttons for MP4 and HLS (`.m3u8`, AES-128) streams, browser ad-title filtering, Libraries folders (`Anime`, `Download`, `Movies`, `TV Shows`), dark-and-gold Cloud Backup & Restore options, and Unified Subtitles Hub (`Subsource`, `OpenSubtitles v3`, keyless fallback, `USS`, `SubSense`).

<div dir="rtl" align="right">

### العربية
- **الأساس المستقر لتطبيق التلفاز:** تصفح محلي وUSB وSMB وUPnP وWebDAV مع عودة فورية للرئيسية وقوائم سياق وفرز بالهوية الداكنة والذهبية.
- **إضافات Stremio والبث المباشر:** تشغيل مباشر للقنوات وتمرير الترويسات واتباع التحويلات وربط معرّفات Kitsu وTMDB وIMDb.
- **المشاهدة العائلية وتخطّي الإعلانات:** فحص اختياري للمحتوى وعلامات الإعلانات من الإعدادات أو المشغّل.
- **متابعة المشاهدة وثبات علامة المشاهدة:** تحديث فوري عند الحذف وحفظ العلامة الذهبية عند إعادة المشاهدة.
- **تطبيق الهاتف:** أزرار تنزيل ذهبية لبثوث MP4 وHLS ‏(AES-128)، وتصفية عناوين الإعلانات، وتصفح مجلدات المكتبات، وخيارات النسخ السحابي، ومركز الترجمة الموحّد.

</div>

## v1.0.0-beta.19 (`versionCode = 19`, 2026-11-24)

### English
- **Unified Subtitle Center (TV & Phone):** Single synced subtitle config across TV, Phone, and Google Drive with open subtitle providers, optional API keys, grouped embedded dropdown, live top timing bar (`±0.1s`), and one-click Arabic translation.
- **Home Customization & Smart Cache Maintenance:** Reorder/show/hide Home rows, improved Continue Watching accuracy, adaptive cache maintenance, and safe cache cleaner.
- **Phone Browser & Install on TV:** Updated default sites (`MEEDX WEB`, `Cinemana`, `YTS`, `TorrentGalaxy`), long-press reordering, lighter Phone add-ons, and one-tap **Install on TV** for `stremio://` links.
- **Background Update Popup:** Bilingual in-app update dialog on `/api/v2/version.json` with Android TV focus and Downloader code `3213660`.

<div dir="rtl" align="right">

### العربية
- **مركز الترجمة الموحّد:** توحيد إعدادات ومصادر الترجمة مع المزامنة الثنائية والنسخ السحابي وقائمة منسدلة للمدمجة وشريط توقيت علوي (`±0.1 ث`) وترجمة فورية للعربية.
- **تخصيص الرئيسية والصيانة الذكية:** إعادة ترتيب وإظهار/إخفاء صفوف الرئيسية وصيانة تكيّفية وتنظيف آمن للكاش.
- **متصفح الهاتف والتثبيت على التلفاز:** تحديث المواقع الافتراضية وإعادة الترتيب بالضغط المطوّل وتخفيف الإضافات والتثبيت المباشر على الشاشة لروابط `stremio://`.
- **نافذة التحديثات داخل التطبيق:** نافذة ثنائية اللغة عبر `/api/v2/version.json` مع دعم ريموت التلفاز وكود Downloader ‏`3213660`.

</div>

## v1.0.0-beta.17 (`versionCode = 17`, 2026-11-23)

### English
- **Live TV Upgrades:** First-channel auto focus, bilingual saved M3U categories, merged Favorite Countries with searchable world picker, and Nexonic IPTV alongside `iptv-org`.
- **Add-on Management & Audio Priority:** High-contrast gold checkboxes, per-add-on settings with two-way sync, direct live channel playback with HLS/MPEG-TS failover, and ordered Audio Language Priority list.

<div dir="rtl" align="right">

### العربية
- **تطوير البث المباشر:** تركيز تلقائي على أول قناة وتصنيفات معرّبة ومحفوظة ودمج قنوات الدول المفضلة مع بحث عالمي وإضافة Nexonic IPTV.
- **إدارة الإضافات وأولوية الصوت:** مربعات اختيار ذهبية وإعدادات لكل إضافة بمزامنة فورية وتشغيل مباشر للقنوات وقائمة أولوية مرتّبة للغات الصوت.

</div>

## v1.0.0-beta.16 (`versionCode = 16`, 2026-11-23)

### English
- **TV Add-ons Grid & Art Mode:** Six-column add-ons grid with official logos and custom ordering, plus museum paintings, resizable frames, and looping 4K YouTube screensaver.
- **Unified File Browser & Details:** Video/image/subtitle browsing with copy/move/paste/delete, faster details screens, multi-source subtitle search, and Google Drive sync for favorite countries.

<div dir="rtl" align="right">

### العربية
- **شبكة الإضافات ووضع الفن:** شبكة من 6 أعمدة بشعارات رسمية وقابلية ترتيب، ولوحات متحفية وإطارات مرنة وشاشة توقف يوتيوب `4K`.
- **مستعرض الملفات والتفاصيل:** تصفح الفيديو والصور والترجمات مع النسخ والنقل واللصق والحذف، والبحث متعدد المصادر عن الترجمات، ومزامنة الدول المفضلة عبر Google Drive.

</div>
