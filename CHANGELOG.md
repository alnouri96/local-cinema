# Local Cinema Changelog / سجل تغييرات Local Cinema

## v1.0.4 (`versionCode = 24`, 2026-12-03)

### English

#### Local Cinema TV

- **Gold focus and glass surfaces**. Settings, Network & Library Sources, Add-ons, Live TV and player dialogs share dark translucent glass (#B80E0E12), gold headings and silver accents. A rotating 2 dp gold border appears in front of the focused icon or poster. Remote Back dismisses selection sheets.

- **Subtitle Center**. The center opens at 80% of the viewport width and 83% of its height, 14 dp from the top. Track setup runs after the first frame. Translucent cards include a single live timing shortcut. Each visible text line has its own rounded background, including wrapped captions.

- **Playback controls and remote navigation**. Media3 and AVOS center six actions at the bottom. Overlapping subtitles rise to leave a 10 dp gap, then return to their saved position. Preferences offers independent 1–30 second timers for the controls and pause HUD, plus a “While paused” option. Holding the D-pad at the home row edge keeps focus on the row until a fresh press opens the rail.

- **Playback and network subtitles**. Media3 uses a 192 MiB target buffer. Read-only SMB shares use a silent subtitle fallback and a per-share write cooldown. A gold loading ring has its status centered beneath it.

#### Local Cinema Manager

- **Coordinated release**. Local Cinema Manager moves to 1.0.4 (24) alongside the TV release. The only change to the phone app is its version.

#### Shared across TV and Phone

- **Signed downloads**. The public release includes signed TV (ARMv7) and Manager (ARM64) APKs and a SHA-256 checksum for each download.

<div dir="rtl" align="right">

### العربية

#### تطبيق التلفاز <bdi>Local Cinema TV</bdi>

- **إطار التركيز والزجاج الشفاف**. تستخدم الإعدادات والشبكة ومصادر المكتبة والإضافات والبث المباشر وحوارات المشغّل زجاجاً داكناً شفافاً (#B80E0E12) بعناوين ذهبية ولمسات فضية. يدور إطار ذهبي بسماكة 2dp أمام الأيقونة أو الملصق المحدّد. يُغلق زر الرجوع في الريموت قوائم الاختيار.

- **مركز الترجمة**. يفتح المركز بعرض 80% وارتفاع 83% من مساحة العرض وعلى بُعد 14dp من الأعلى. يبدأ تجهيز المسارات بعد الإطار الأول. تتضمن البطاقات الشفافة اختصاراً موحّداً لضبط توقيت الترجمة أثناء المشاهدة. لكل سطر نصّي خلفية مستديرة مستقلة، حتى عند التفاف النص.

- **شريط المشغّل والتنقّل بالريموت**. تتمركز ستة أزرار أسفل المشغّل في Media3 وAVOS. ترتفع الترجمة المتداخلة لتترك مسافة 10dp فوق الشريط ثم تعود إلى موضعها المحفوظ. تضم «تفضيلات» مؤقّتَين مستقلّين من 1 إلى 30 ثانية لشريط التحكّم وشريط الإيقاف المؤقت، مع خيار «طوال فترة الإيقاف». عند حافة صفّ الرئيسية، تُفتح القائمة الجانبية بضغطة جديدة.

- **التشغيل والترجمة عبر الشبكة**. يستخدم Media3 مخزناً مؤقتاً مستهدفاً بحجم 192 MiB. تنتقل ترجمة مشاركات SMB المخصّصة للقراءة فقط إلى الحفظ البديل بصمت، مع مهلة مستقلة لإعادة محاولة الكتابة لكل مشاركة. تتوسط رسالة التحميل أسفل الحلقة الذهبية.

#### تطبيق المدير <bdi>Local Cinema Manager</bdi>

- **توحيد رقم الإصدار**. يحمل مدير Local Cinema الإصدار 1.0.4 (24) بالتزامن مع تطبيق التلفاز. يقتصر التغيير في تطبيق الهاتف على رقم الإصدار.

#### المشترك بين التلفاز والهاتف

- **التنزيلات الموقّعة**. يتضمن الإصدار العام حزمتَي APK موقّعتين للتلفاز (ARMv7) والهاتف (ARM64)، مع بصمة SHA-256 مستقلة لكل تنزيل.

</div>

## v1.0.3 (`versionCode = 23`, 2026-12-03)

### English

#### Local Cinema TV

- **Embedded multichannel audio**. Media3 uses FFmpeg audio decoding on Android 8 and later and mixes 7.1 PCM to 5.1 or stereo when the output requires it. If Media3 cannot decode or output an embedded track such as TrueHD, MLP, or E-AC-3 7.1, playback switches to AVOS at the same position. The player honors manual selection and marks the active track with ✓.

- **Unified Subtitles Hub**. The green Active badge, subtitle name, language and source path appear on the selected source row. The channel switch and enable controls show only their own labels. Settings save atomically, with millisecond timing and placement controls for dual subtitles.

- **Playback after standby**. AVOS reopens the source and rebuilds playback. Media3 reattaches the video surface and prepares network playback again. Both resume from the saved position and reapply the HDMI display mode.

- **Live TV navigation and favorites**. Focus starts on the first channel or Settings, and opening search brings up the keyboard immediately. Country dialogs show one focus ring. Favorites store ISO country codes and support selecting or clearing all. Reload bypasses the cache and shows the number of unique channels.

#### Local Cinema Manager

- **Browser scrolling and direct links**. The Qualities and Downloads sheets scroll smoothly with momentum. Direct media links retain the session headers they need.

<div dir="rtl" align="right">

### العربية

#### تطبيق التلفاز <bdi>Local Cinema TV</bdi>

- **الصوت المدمج متعدد القنوات**. يفكّ Media3 الصوت باستخدام FFmpeg على Android 8 فأحدث، ويمزج PCM من 7.1 إلى 5.1 أو ستيريو بحسب قدرة المخرج. إذا تعذّر فكّ ترميز مسار مثل TrueHD أو MLP أو E-AC-3 7.1 أو إخراجه، ينتقل التشغيل إلى AVOS عند الموضع نفسه. يحترم المشغّل الاختيار اليدوي ويضع علامة ✓ بجانب المسار الفعلي.

- **مركز الترجمة الموحّد**. تظهر شارة «شغّال» الخضراء واسم الترجمة ولغتها ومسارها في صف المصدر المختار فقط. يعرض زر تبديل القناة وصف التفعيل وظيفة كل منهما. تُحفَظ الإعدادات ذرياً، مع ضبط التوقيت بالملي ثانية وموضع الترجمتين.

- **استعادة التشغيل بعد السكون**. يعيد AVOS فتح المصدر وتهيئة التشغيل. يعيد Media3 ربط سطح الفيديو وتهيئة تشغيل الشبكة. يستأنف المحرّكان من الموضع المحفوظ ويعيدان تطبيق وضع شاشة HDMI.

- **التنقّل والمفضلة في البث المباشر**. يبدأ التركيز على أول قناة أو الإعدادات، وتفتح لوحة المفاتيح فور فتح البحث. تعرض قوائم الدول إطار تركيز واحداً. تُحفَظ الدول المفضلة برموز ISO، مع خيارَي تحديد الكل ومسح الكل. يتجاوز التحديث ذاكرة التخزين المؤقت ويعرض عدد القنوات بعد إزالة التكرار.

#### تطبيق الهاتف <bdi>Local Cinema Manager</bdi>

- **تمرير المتصفح والروابط المباشرة**. أصبح التمرير بالقصور الذاتي أكثر سلاسة في نافذتَي الجودات والتحميلات. تحتفظ روابط الوسائط المباشرة بترويسات الجلسة اللازمة لها.

</div>

[SHA-256 checksums / بصمات SHA-256](releases/v1.0.3/checksums.txt)

## v1.0.2 (`versionCode = 22`, 2026-12-01)

### English

#### Local Cinema TV

- **Password entry from the phone**. Enter passwords and text directly at the caret in Local Cinema TV dialogs. Other apps can receive keyboard input through the selected Remote Keys keyboard or, where available, Local ADB.

- **Hide the TV keyboard while typing**. Gboard or the active TV keyboard hides when phone typing starts. The same field keeps focus and its caret, and the accessibility keyboard mode is restored at the end of the session.

- **Pixel-aligned mouse clicks and dragging**. Clicks and drags follow the pointer position scaled to the display, including 4K TVs. The remote can tap keyboard keys and dialog controls through Local ADB or accessibility, with a local tap available in a focused Local Cinema window.

- **Left-to-right network fields**. Server name or IP address, port, share path, username and password use left-to-right entry. Typing appends after the default `/`, the focused field stays selected through keyboard transitions, and mixed Arabic and Latin hints read in the intended order.

#### Local Cinema Manager

- **Quick entry that keeps existing TV text**. Quick entry sends insertions and deletions at the caret. Suggestions and autocorrect are disabled, so existing TV text such as the leading `/` stays in place.

- **Clear and refocus quick entry**. The quick-entry field uses left-to-right alignment. It clears when a different TV field gains focus, and the `×` button clears the phone field locally.

- **Cleaner keyboard and direct mouse controls**. The floating remote covers background content while the phone keyboard is open. Both the floating and TV Hub touchpads send pointer clicks and drag events directly in mouse mode.

#### Shared Across TV & Phone

- **Focus and pointer events over WebSocket**. Both apps sync the focused field type over WebSocket port `8765`. `FOCUS_FIELD_CHANGED` carries only the field type. The protocol also carries pointer clicks and drags for the TV to scale to its display.

<div dir="rtl" align="right">

### العربية

#### تطبيق التلفاز <bdi>Local Cinema TV</bdi>

- **إدخال كلمة المرور من الهاتف**. اكتب كلمات المرور والنصوص عند المؤشر داخل حوارات Local Cinema TV. تستقبل التطبيقات الخارجية الإدخال عبر لوحة Remote Keys عند اختيارها أو عبر Local ADB عند توفره.

- **إخفاء كيبورد التلفاز أثناء الكتابة**. تختفي Gboard أو لوحة المفاتيح النشطة عند بدء الكتابة من الهاتف. يحتفظ الحقل نفسه بالتركيز ومؤشر الكتابة، ويُستعاد وضع لوحة المفاتيح في خدمة الوصول عند انتهاء الجلسة.

- **نقر وسحب عند موضع المؤشر**. تستخدم النقرات والسحب إحداثيات المؤشر بعد معايرتها لأبعاد الشاشة، بما فيها شاشات 4K. يمكن النقر على مفاتيح الكيبورد وأزرار الحوارات عبر Local ADB أو خدمة الوصول، مع مسار نقر محلي داخل نافذة Local Cinema المركّزة.

- **إدخال الحقول التقنية من اليسار إلى اليمين**. تستخدم حقول الخادم أو IP والمنفذ والمسار واسم المستخدم وكلمة المرور اتجاه LTR. تبدأ الكتابة بعد `/` الافتراضية، ويحتفظ الحقل بتركيزه خلال فتح الكيبورد وإغلاقه، وتظهر التلميحات العربية المختلطة بالإنجليزية بالترتيب المقصود.

#### تطبيق الهاتف <bdi>Local Cinema Manager</bdi>

- **كتابة سريعة تحافظ على نص التلفاز**. يرسل حقل الكتابة السريعة الإضافات والحذف عند المؤشر ويعطّل الاقتراحات والتصحيح التلقائي. يظل النص الموجود على التلفاز في مكانه، مثل `/` في بداية المسار.

- **مسح الحقل ومزامنة التركيز**. يستخدم حقل الكتابة السريعة اتجاه LTR ويُفرّغ تلقائياً عند انتقال التركيز إلى حقل آخر على التلفاز. يمسح زر `×` حقل الهاتف محلياً.

- **واجهة كيبورد أوضح وتحكم مباشر بالماوس**. تحجب واجهة الريموت العائم المحتوى الخلفي أثناء فتح كيبورد الهاتف. يرسل لوحا اللمس في الريموت العائم وTV Hub أحداث النقر والسحب مباشرة في وضع الماوس.

#### التحديثات المشتركة بين التلفاز والهاتف

- **مزامنة التركيز والمؤشر عبر WebSocket**. يزامن التطبيقان نوع الحقل المركّز عبر منفذ WebSocket ‏`8765`. يحمل `FOCUS_FIELD_CHANGED` نوع الحقل فقط. ينقل البروتوكول أيضاً أحداث النقر والسحب ليعايرها التلفاز وفق أبعاد شاشته.

</div>

## v1.0.1 (`versionCode = 21`, 2026-12-01)

### English

#### Local Cinema TV

- **Independent dual subtitles and a live preview**. Media3 and Nova render independent primary and secondary tracks in four layouts. Each track has its own language, source priority and appearance. The translucent in-player center previews fonts on D-pad focus, saves on OK and restores focus after Back. Appearance reset preserves the active subtitle and timing. Both players offer session-only timing changes in ±0.1-second steps.

- **Eleven bundled subtitle fonts**. Six Arabic fonts include Cairo, Tajawal, Almarai, Noto Sans Arabic, IBM Plex Sans Arabic and Noto Naskh Arabic Bold. Five other bundled fonts are Inter, Montserrat, Noto Sans, Open Sans and Roboto. Import your own .ttf or .otf fonts, or view the bundled SIL Open Font License notices in Settings.

- **Smart subtitle search and season ZIP packs**. At startup, the primary Auto mode checks preferred-language embedded tracks, then the video folder, then enabled online providers. Smart Search can use the original title, indexed IMDb or TMDb IDs and episode numbers. It searches providers concurrently and ranks releases by episode match, release group, source, resolution and HDR. ZIP packs match season and episode numbers and use the video's filename plus a language suffix.

- **SMB writes and TV storage fallback**. Subtitle downloads try the SMB folder with its saved account and preserve existing subtitles. If the share rejects a write, the current subtitle is enabled from TV app storage or the cache. Matched episodes in a readable season folder can also use local copies. The notification names the storage used.

- **Favorites, Watchlist and Watched on TV**. Open the three lists directly from the rail. Add a favorite from movie or series details, sync on demand, and see account status and the last successful sync. Gold watched and favorite badges sit at the upper left and episode counts sit at the upper right in both interface directions. Local Favorites and Watchlist edits remain queued until Trakt confirms them.

- **Playback, audio and network performance**. Media3 library playback preserves the file identity, playback position and subtitle bindings. D-pad preview seeking and digits jump through a title, physical volume keys go to Android, and audio track choice is remembered per title. SMB bulk reads, buffering, signing and HTTP range handling were refined for high-bitrate playback. Compatible TCL G08 configurations use PCM for E-AC-3 on the internal speaker.

- **Remote settings, permissions and TV music**. Connections & Phone Sync centralizes web remote, Local ADB, accessibility and keyboard options. The hybrid status view retains diagnostics and tests. The permissions wizard starts at Storage & Media Files Access. The music player uses the original high-resolution logo inside the existing pulse and reactive spectrum.

#### Local Cinema Manager

- **First connection to Local Cinema TV**. The Connection tab guides new users through installing Local Cinema TV and pairing over the local network. It includes the project website, GitHub and Downloader code 3213660. The guide disappears after the first successful connection.

- **Subtitle management and backup**. Set the secondary subtitle language and appearance independently in Subtitle Appearance & Sync. The phone keeps the latest TV settings snapshot for a combined Drive backup and retries transient Drive failures while protecting newer settings.

- **Launcher icon**. The adaptive and legacy launcher icons use the original black-and-gold mark over a full-bleed soft-black background.

#### Shared Across TV & Phone

- **Persistent, encrypted Trakt pairing**. The phone hands the OAuth session to the TV after authorization and on reconnect. The TV encrypts it at rest, retains newer rotated credentials and refreshes from Trakt's official authorization host. The TV can sync independently. Both apps offer disconnect, and the phone retries a queued disconnect on reconnect. An older refresh token rejected during Trakt's authorization migration needs a new authorization.

- **Subtitle preferences and companion controls**. The TV and phone sync subtitle preferences and per-title choices. Remote commands use the active playback window, Android Accessibility or configured Local ADB. Volume and mute use the current Android media stream.

- **About & Licenses**. Both apps show the installed version, MEEDX attribution and open-source component details directly from main Settings.

<div dir="rtl" align="right">

### العربية

#### تطبيق التلفاز <bdi>Local Cinema TV</bdi>

- **ترجمتان مستقلتان ومعاينة حيّة**. يعرض Media3 وNova مساري ترجمة مستقلين بأربعة تخطيطات، مع لغة وأولوية مصدر ومظهر لكل مسار. يعرض مركز الترجمة الشفّاف معاينة الخط عند نقل تركيز الريموت، ويحفظه عند الضغط على OK ويستعيد التركيز عند الرجوع. تحافظ استعادة المظهر الافتراضي على الترجمة وتوقيتها. يتيح المشغّلان تعديل التوقيت بخطوات ±0.1 ثانية للجلسة الحالية.

- **أحد عشر خطاً مدمجاً للترجمة**. تضم الخطوط العربية الستة كايرو وتجوّل والمراعي ونوتو سانس عربي وآي بي إم بلكس عربي ونوتو نسخ عربي عريض. الخطوط الخمسة الأخرى هي إنتر ومونتسيرات ونوتو سانس وأوبن سانس وروبوتو. يمكنك استيراد خطوط ‎.ttf‎ أو ‎.otf‎ وقراءة إشعارات ترخيص الخطوط المدمجة من الإعدادات.

- **بحث ذكي عن الترجمات وباكجات مواسم ZIP**. يفحص الوضع التلقائي للترجمة الرئيسية المسارات المدمجة باللغة المفضّلة، ثم مجلد الفيديو، ثم المزوّدين المفعّلين. يستخدم البحث الاسم الأصلي ومعرّفات IMDb أو TMDb وأرقام الحلقات عند توفرها، ويبحث لدى المزوّدين بالتوازي ويرتّب النتائج بحسب تطابق الحلقة ومجموعة الإصدار والمصدر والدقّة وHDR. يطابق باكج ZIP الموسم والحلقة ويحفظ الترجمة باسم الفيديو مع لاحقة اللغة.

- **الكتابة على SMB والحفظ البديل على الشاشة**. تحاول تنزيلات الترجمة الحفظ في مجلد SMB ببيانات الاعتماد المسجّلة وتحافظ على الترجمات الموجودة. عند رفض الكتابة، تُفعّل الترجمة الحالية من ذاكرة تطبيق التلفاز أو الكاش. ويمكن حفظ نسخ محلية للحلقات المطابقة إذا كان مجلد الموسم قابلاً للقراءة. يوضّح الإشعار مكان الحفظ.

- **المفضلة وقائمة المشاهدة وتمت المشاهدة على التلفاز**. افتح القوائم الثلاث مباشرةً من الشريط، وأضف المفضلة من تفاصيل الفيلم أو المسلسل. تعرض القوائم حالة الحساب وآخر مزامنة ناجحة وتتيح المزامنة عند الطلب. تظهر شارات المشاهدة والمفضلة أعلى يسار البوستر، وعدد الحلقات أعلى يمينه في الاتجاهين. تُحفظ تعديلات المفضلة وقائمة المشاهدة في قائمة انتظار إلى أن يؤكّدها Trakt.

- **تحسينات التشغيل والصوت وأداء الشبكة**. يحافظ Media3 على هوية الملف وموضع الاستئناف والترجمات المرتبطة به. يدعم الريموت المعاينة أثناء القفز والأزرار الرقمية، ويمرّر أزرار الصوت إلى أندرويد ويحفظ اختيار المسار لكل عنوان. تحسّنت القراءة المجمّعة والتخزين المؤقت والتوقيع وطلبات HTTP Range عند تشغيل ملفات مرتفعة البت عبر SMB. وتستخدم تهيئات TCL G08 المتوافقة خرج PCM لصوت E-AC-3 عبر السماعة الداخلية.

- **الريموت والصلاحيات وموسيقى التلفاز**. تجمع صفحة الاتصال ومزامنة الهاتف إعدادات ريموت الويب وADB المحلي وخدمة الوصول ولوحة المفاتيح، وتعرض نافذة الحالة التشخيص والاختبار. يبدأ معالج الصلاحيات بخيار الوصول إلى الملفات والتخزين. يستخدم مشغّل الموسيقى الشعار الأصلي عالي الدقّة داخل الحركة والموجات الصوتية التفاعلية.

#### تطبيق الهاتف <bdi>Local Cinema Manager</bdi>

- **دليل أول اتصال بتطبيق Local Cinema TV**. يوضّح تبويب الاتصال للمستخدم الجديد طريقة تثبيت تطبيق التلفاز وربطه بالهاتف عبر الشبكة المحلية، ويعرض موقع المشروع وGitHub ورمز Downloader ‏3213660. تختفي البطاقة بعد أول اتصال ناجح.

- **إدارة الترجمة والنسخ الاحتياطي**. اضبط لغة الترجمة الثانوية ومظهرها بشكل مستقل من «مظهر الترجمة والمزامنة». يحتفظ الهاتف بآخر لقطة لإعدادات الشاشة لاستخدامها في النسخة المشتركة على Drive، ويعيد محاولة الرفع عند الإخفاقات المؤقتة مع حماية الإعدادات الأحدث.

- **أيقونة مشغّل الهاتف**. تعرض الأيقونتان التكيفية والتقليدية الشعار الأسود والذهبي الأصلي فوق خلفية داكنة ممتدة إلى الحواف.

#### التحديثات المشتركة بين التلفاز والهاتف

- **ربط مشفّر ومستمر مع Trakt**. يرسل الهاتف جلسة OAuth إلى التلفاز بعد التفويض وعند إعادة الاتصال. يحفظها التلفاز مشفّرة ويحتفظ بأحدث بيانات الاعتماد، ويجدّدها عبر خادم التفويض الرسمي لـ Trakt. يستطيع التلفاز المزامنة بصورة مستقلة. يتيح التطبيقان قطع الربط ويعيد الهاتف إرسال طلب القطع المؤجل عند الاتصال. تتطلب رموز التحديث القديمة التي يرفضها Trakt بعد نقل خدمة التفويض إعادة التفويض.

- **مزامنة تفضيلات الترجمة والتحكم من الهاتف**. يزامن التلفاز والهاتف تفضيلات الترجمة والاختيارات الخاصة بكل عنوان. يمرّ التحكم عبر نافذة التشغيل أو خدمة إمكانية الوصول أو ADB المحلي المضبوط، وتعمل أوامر الصوت والكتم على قناة الوسائط الحالية في أندرويد.

- **حول التطبيق والتراخيص**. يعرض التطبيقان الإصدار المثبّت ومعلومات مشروع MEEDX وتفاصيل تراخيص المكوّنات المفتوحة المصدر مباشرةً من الإعدادات الرئيسية.

</div>

### Downloads and SHA-256 / التنزيل والبصمات

| APK | SHA-256 |
| --- | --- |
| [LocalCinema-TV-v1.0.1.apk](https://github.com/alnouri96/local-cinema/releases/download/v1.0.1/LocalCinema-TV-v1.0.1.apk) | `e488b77979e1ffbdb4db1fe8a4266bff98a7f905fe2addba96b06ee66e688ee2` |
| [LocalCinema-Manager-Phone-v1.0.1.apk](https://github.com/alnouri96/local-cinema/releases/download/v1.0.1/LocalCinema-Manager-Phone-v1.0.1.apk) | `23606bf8ead823d376bed0ff3065275d7a914b32c94194202607e1fd3651c85b` |

[Download checksums.txt](https://github.com/alnouri96/local-cinema/releases/download/v1.0.1/checksums.txt)

## Local Cinema v1.0.0 (`versionCode = 20`, 2026-11-27)

### English

#### Local Cinema TV

- **First stable TV foundation**. A remote-first Leanback Cinema interface with local and USB libraries and playback from SMB shares on the local network.

- **Stremio add-ons and Live TV**. Expanded direct playback for Live TV and channels from Stremio (tv/channel). The player forwards provider-required headers and follows redirects between HTTP and HTTPS. Catalog lookups connect Kitsu, TMDB, and IMDb identifiers (kitsu:, tmdb:, and tt). Seven new curated add-ons are available, and Add-on Settings brings installed add-ons and their logos together in one list.

- **Family Viewing and Skip Ads**. Turn on Family Viewing and Skip Ads from Settings or the player. The app checks multiple sources for matching content or ad markers and shows a brief on-screen notice when a rule is applied. Availability depends on the title and source.

- **Continue Watching and persistent watched marks**. Continue Watching updates on screen immediately when an item is removed or changed, and a removed item stays off the row unless playback resumes. Replaying a completed title keeps its gold checkmark at the top-left of the poster. Series with no known episodes are no longer shown as watched, and missing posters are fetched automatically.

- **Faster Home, redesigned menus, and network sources**. Return to Home without waiting for a full library reload, including in libraries of 150 or more films, with focus and scroll position restored. Home shows Continue Watching and indexed library folders. Context and sort menus use the dark-and-gold design. Browse SMB, UPnP, and WebDAV folders directly from Network & Sources, use Delete from Source in media details, and find language and audio preferences in their own sections.

#### Local Cinema Manager

- **First stable phone companion**. Pair over the local network to control TV playback, cast media and manage TV settings.

- **Video and HLS downloads and browser improvements**. A gold download button sits beside each supported detected stream quality. Save MP4 and HLS (.m3u8) streams to Local Cinema/Download with a live progress notification, including HLS sources that require request headers or AES-128 decryption. The browser filters misleading ad titles to recover the actual film or episode name, scrolls without pull-to-refresh, and offers a redesigned icon menu with a Desktop Mode switch. The RSS Feeds button is now in RSS Settings.

- **Libraries, Trakt pairing, and cloud backup**. Libraries opens the phone’s Anime, Download, Movies, and TV Shows folders directly. The Trakt account card sends the pairing information to the TV. Backup & Restore Options uses dark-and-gold cards and includes confirmed permanent deletion of Google Drive backups. Background backup sync and restore compare settings versions to protect newer TV settings, and a combined backup can use the last saved TV snapshot if a live snapshot is unavailable.

#### Shared Across TV & Phone

- **Unified Subtitles Hub**. Search and fetch subtitles in one tap from Subsource, OpenSubtitles v3 and its keyless fallback, and dedicated subtitle add-ons including USS and SubSense. Results match the title, season, episode, and release. Set Arabic as the preferred language for automatic selection, display two subtitles together, and sync subtitle preferences between TV and phone.

- **Unified live subtitle appearance**. A rounded background fits around the subtitle lines. Live controls include nine text colors, five outline colors, background opacity from 0% to 100%, and a translucent timing overlay over the video. Thumbnail tracks marked #xywh= are filtered out.

<div dir="rtl" align="right">

### العربية

#### تطبيق التلفاز <bdi>Local Cinema TV</bdi>

- **أساس أول إصدار مستقر للتلفاز**. واجهة Leanback Cinema مصمّمة للريموت، مع مكتبات التخزين المحلي وUSB وتشغيل الملفات من مشاركات SMB عبر الشبكة المحلية.

- **إضافات Stremio والبث المباشر**. توسّع دعم التشغيل المباشر لقنوات Stremio والبث الحي (tv/channel)، مع تمرير الترويسات التي تطلبها المصادر واتباع التحويلات بين HTTP وHTTPS. أصبح البحث يربط معرّفات Kitsu وTMDB وIMDb ‏(kitsu: وtmdb: وtt). أُضيفت سبع إضافات مقترحة، وتجمع «إعدادات الإضافات» الإضافات المثبّتة وشعاراتها في قائمة واحدة.

- **المشاهدة العائلية وتخطّي الإعلانات**. يمكن تفعيل «المشاهدة العائلية» و«تخطّي الإعلانات» من الإعدادات أو المشغّل. يبحث التطبيق في عدة مصادر عن قواعد المحتوى وعلامات الإعلانات المطابقة، ويعرض إشعاراً خفيفاً عند تطبيقها. يتوقّف التوفّر على العنوان والمصدر.

- **متابعة المشاهدة وثبات علامة المشاهدة**. يتحدّث صف «متابعة المشاهدة» على الشاشة فور حذف عنصر أو تغيير حالته، ويظل العنصر المحذوف خارج الصف حتى استئناف تشغيله. تبقى علامة الصح الذهبية في الركن الأعلى الأيسر من البوستر عند إعادة مشاهدة عمل مكتمل. لا تظهر المسلسلات بلا حلقات معروفة كمشاهَدة، وتُجلب البوسترات الناقصة تلقائياً.

- **عودة أسرع إلى الرئيسية وقوائم ومركز شبكة محدّثة**. تعود إلى الرئيسية من دون انتظار إعادة تحميل المكتبة كاملةً، حتى في مكتبات تضم 150 فيلماً أو أكثر، مع استعادة موضع التركيز والتمرير. تعرض الرئيسية «متابعة المشاهدة» ومجلدات المكتبة المفهرسة. أُعيد تصميم قوائم السياق والفرز بالهوية الداكنة والذهبية. يمكنك تصفّح مجلدات SMB وUPnP وWebDAV مباشرةً من «الشبكة والمصادر»، واستخدام «الحذف من المصدر» من تفاصيل الوسائط، والوصول إلى إعدادات اللغة والصوت في أقسامها المخصّصة.

#### تطبيق الهاتف <bdi>Local Cinema Manager</bdi>

- **أول إصدار مستقر للتطبيق المرافق**. اقتران بالتلفاز على الشبكة المحلية للتحكم بالتشغيل وبث الوسائط وإدارة إعدادات الشاشة.

- **تنزيل الفيديو وHLS وتطوير المتصفح**. أُضيف زر تنزيل ذهبي بجانب كل جودة مدعومة يكتشفها المتصفح. تُحفَظ بثوث MP4 وHLS ‏(.m3u8) في Local Cinema/Download مع إشعار مباشر بالتقدّم، بما في ذلك مصادر HLS التي تتطلّب ترويسات الطلب أو فك تشفير AES-128. يستبعد المتصفح عناوين الإعلانات المموّهة لاستخراج اسم الفيلم أو الحلقة، ويدعم التمرير من دون السحب للتحديث، ويعرض قائمة أيقونات جديدة مع مفتاح وضع سطح المكتب. انتقل زر خلاصات RSS إلى إعدادات RSS.

- **المكتبات وربط Trakt والنسخ الاحتياطي السحابي**. تفتح «المكتبات» مجلدات Anime وDownload وMovies وTV Shows على الهاتف مباشرةً. ترسل بطاقة حساب Trakt بيانات الربط إلى التلفاز. تعرض نافذة «خيارات النسخ الاحتياطي والاستعادة» بطاقات داكنة وذهبية وتتيح الحذف النهائي للنسخ من Google Drive بعد التأكيد. تقارن المزامنة في الخلفية والاستعادة إصدارات الإعدادات لحماية إعدادات التلفاز الأحدث، ويمكن للنسخة المشتركة استخدام آخر لقطة محفوظة للتلفاز إذا تعذّرت القراءة الحية.

#### التحديثات المشتركة بين التلفاز والهاتف

- **قسم الترجمة الموحدة الذكية**. ابحث عن الترجمات واجلبها بضغطة واحدة عبر Subsource وOpenSubtitles v3 ومصدره الاحتياطي بلا مفتاح، وإضافات الترجمة المتخصصة مثل USS وSubSense. تُطابَق النتائج بحسب العنوان والموسم والحلقة والنسخة. يمكنك اختيار العربية كلغة مفضّلة ليُعطيها التطبيق الأولوية تلقائياً، وعرض ترجمتين معاً، ومزامنة تفضيلات الترجمة بين التلفاز والهاتف.

- **المظهر الحي الموحّد للترجمة**. أصبحت خلفية الترجمة صندوقاً مستديراً يحيط بسطور النص. تشمل إعدادات المظهر الحي تسعة ألوان للنص وخمسة ألوان للحدود وشفافية من 0% إلى 100% وشريط توقيت شبه شفاف فوق الفيديو. تُستبعد مسارات الصور المصغّرة التي تحمل ‎#xywh=‎.

</div>

[First stable release and checksums](https://github.com/alnouri96/local-cinema/releases/tag/v1.0.0)

[Pre-stable archive / أرشيف الإصدارات التجريبية](CHANGELOG-CINEMA.md)
