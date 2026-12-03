# Local Cinema handoff

Start with [AGENTS.md](AGENTS.md) and [docs/RELEASE.md](docs/RELEASE.md).

> Update the active patch section in place while release work is pending. After publication, record the release in [CHANGELOG.md](CHANGELOG.md) and clear the active patch section.

## Published status

- **Official Repository:** `alnouri96/local-cinema` (branch `main`)
- **Published Latest:** [`v1.0.3`](https://github.com/alnouri96/local-cinema/releases/tag/v1.0.3) (`versionCode = 23`, 2026-12-03).
- **Official OTA Feed:** https://meedx.pages.dev/api/v2/version.json
- **Website Downloads Center:** https://meedx.pages.dev/downloads (Downloader code `3213660`)
- **Release Checksum Record:** [`releases/v1.0.3/checksums.txt`](releases/v1.0.3/checksums.txt)

## Permanent UI & Settings Architecture Rules

- **Single Functional Owner & Contextual Shortcuts:** Give each active Local Cinema setting one owner in its functional section. Contextual shortcuts (such as in-player HUD toggles, SMB access/reset, preferred audio priority, subtitle appearance, and QR phone pairing) open the exact same editor or mutate the same persisted preference and setter.
- **`v2.0` Legacy Quarantine & Engine Scoping:** Expose only modern Local Cinema settings in `CinemaSettingsActivity` and `CinemaPlayerDialog`. Keep legacy Nova (`aos-AVP`) and `AVOS` preference definitions and persisted `SharedPreferences` keys intact (`app:isPreferenceVisible="false"` + `CinemaPlayerPreferences` scope guard) for upgrade continuity, while hiding all retired Nova categories (`preferences_about`, `category_user_interface`, `category_leanback_user_interface`, `subtitle_category`, `trakt_category`, `netshare_category`, `scraper_category`, `storage_category`, `torrent_category`, `about_category`) and non-TV/duplicate keys (`favAudioLang`, `allow_3rd_party_player`, `enable_cutout_*`, `activate_tv_switch`, `disable_downmix`, `make_time_negative`, `hide_trailer_row`, `show_by_rating`, custom video lists). Hide all `AVOS / FFmpeg` options whenever `Media3` is selected; reveal `Advanced video & audio settings` (`preferences_category_video`) only when the user manually switches the playback engine to `AVOS`.
- **Semantic Lucide & Brand Iconography:** Use a function-specific 24 dp Lucide glyph (2-unit round stroke) for each settings row, keeping distinct symbols per action on every screen and Simple Icons vectors on branded provider/platform links.
- **Settings status.** Reserve emerald `#34D399` for grants and recommendations and coral `#F87171` for denials and warnings. Read the installed TV version from `BuildConfig.VERSION_NAME`.
- **Single Animated Focus Border.** Draw the active control’s border in its ViewOverlay above artwork, including the selected ListView row when the list owns focus. Use a 2 dp continuous `#88F59E0B` stroke and `#12F59E0B` inner tint. Rotate a broad `#00FBBF24 → #E6FDE68A → #FFFBEB → #E6FDE68A → #00FBBF24` sweep on display frames. Stop on blur or detach and honor reduced motion. Clip scroll viewports and keep 10 dp of focus clearance.
- **In-Player Glass Standard.** Use `#B80E0E12` glass with a fine silver–gold edge on Settings, Network & Library Sources, Add-ons, Live TV and their dialogs. Use gold `#FBBF24` headings, gold and silver badges and 0.25 dialog dimming. Remote Back dismisses sheets. Retain save, apply and confirmation actions.

- **Subtitle Center.** “مركز الترجمة” / “Subtitle Center” installs its window content and fixes its bounds before show at 80% viewport width, 83% viewport height and a 14 dp top margin. Keep a weight-one scroll viewport. Post track and appearance setup after the first draw. Retain the pre-play preview and live timing shortcut.
- **Home poster focus and settings.** At the rail-facing edge (Right in Arabic, Left in English), consume held D-pad repeats. A fresh key-down opens the rail. Preserve the launcher, TV banner and home row/banner geometry. Keep the 48 × 26 dp RTL-aware switch and semantic summaries with gold technical names and silver paths and values.
- **Playback controls.** Center Play/Pause, Subtitles, Audio, Rotate, Speed and Preferences in both players. Preferences owns Family Watch and Skip Ads. Anchor transport, seek and pause timelines at the bottom. Translate overlapping captions to clear the highest visible bar by 10 dp, then restore their configured positions. Preserve dual track ordering and bitmap placement.
- **Subtitle backgrounds and loading.** Draw one rounded pill per non-empty laid-out line with the configured opacity and a transparent gap, including wrapped Arabic and English text. Center the loading label beneath a gold `#FBBF24` ring on a silver `#26E4E4E7` track.
- **Pause and timeouts.** Show the media title and timeline on pause and hide them immediately on play. In-player Preferences owns two independent, persistent, live D-pad sliders with minus, plus and a centered value. Both use one-second steps from 1 to 30 and default to 3 seconds. Only the pause slider adds “طوال فترة الإيقاف” / “While paused” at its right endpoint.

## Active Unreleased Patch

- **Approved for publication.** TV and Manager v1.0.4 (24) built sequentially. The official release staging checks passed for package IDs, ABIs, signing certificate continuity and both APK credential audits. The staged TV APK also passed its independent audit.
- **Signed distribution files.** See [checksums.txt](releases/v1.0.4/checksums.txt) for `LocalCinema-TV-v1.0.4.apk` and `LocalCinema-Manager-Phone-v1.0.4.apk`.
- **TV installation reference.** `releases/_local/v1.0.4-translucent-gold-20261203-201910/LocalCinema-TV-1.0.4-test.apk`, SHA-256 `5f8ce2648c34ff8bb414c1935f4b0d93af2484474ebee67c8cff2084e55f3370`. All 2,222 uncompressed entries match the final TV package.
- **Next step.** Publish the approved Git tag and bilingual GitHub Release, verify uploaded asset digests, then close this checkpoint.
