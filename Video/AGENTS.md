# Local Cinema TV (`Video/`)

Start with [root AGENTS.md](../AGENTS.md) and [HANDOFF.md](../HANDOFF.md). Gradle root: `Video/`. Package ID: `com.meedx.localcinema.tv`.
Base Java path: `Video/src/main/java/com/archos/mediacenter/video/`.

## Functional TV file map

- `CinemaPlayerControls.java` lays out the shared playback toolbar (with RTL/LTR auto-mirrored skip-previous/skip-next episode vectors). `PlayerActionButton.java` handles icons, locale layout direction, focus and toggle badges. `CinemaPlayerDialog.java` contains in-player preferences. `NativePlayerToolbar.java` connects AVOS transport actions. `CinemaHudTimeout.java` owns the timeout settings and sliders, `CinemaPauseHud.java` renders the title and Media3 pause/seek capsule, `CinemaPlaybackClockCard.java` renders the Media3 wall clock and finish estimate, `CinemaToolbarPlacement.java` measures the bottom HUD clearance and smooths caption movement, and `CinemaMedia3CaptionPlacement.java` handles Media3 descender-safe physical bottom-edge (`vpos = 0` default) and dual-subtitle placement.
- `res/drawable/ic_brand_*.xml` (YouTube, TMDB, Trakt, Dolby, FFmpeg, GitHub) and `ic_ui_*.xml` (Lucide playback, preferences, permissions, storage and status icons) are 24 dp vectors. `res/raw/player_icon_licenses.txt` bundles upstream notices.
- `CinemaPlayerPreferences.java` hides retired Nova XML categories while preserving stored keys and scopes `preferences_category_video` exclusively to manual `AVOS` engine selection. `SmbSubtitleAccess.java` stores the write mode and the per-share retry time.

### 1. Playback Engine & Nova Quarantine Boundary (`leanback/cinema/` & `player/`) — *Engine v2 Ready*

- `ui/loading/LoadingMotionView.java`, `TideRingView.java`, `SignalReturnView.java`, `SkeletonShimmerDrawable.java`, `FluentSpinnerView.java` and `ButtonLoadingController.java` implement the UI Moments playback, search, grid and button animations with visibility and reduced-motion handling.
- **Engine Routing & Boundaries (`leanback/cinema/`):**
  - `CinemaRemoteSeek.java` — Media3 remote key acceleration, numeric mapping and deferred seek.
  - `CinemaLibraryPlayback.java` — Media3 library identity, season navigation and activity result forwarding.
  - `CinemaEpisodeNavigation.java` — Media3 episode actions for library queues and same-season Stremio neighbors.
  - `CinemaPlaybackRouter.java` — Single entry point for launching local/SMB movies, season episodes, VOD/addon/torrent streams, and Live TV channels + canonical bookmark constants (`BOOKMARK_COMPLETED`, `BOOKMARK_UNKNOWN`).
  - `CinemaEngineBoundary.java` — Isolates HDMI display mode/refresh-rate matching (`cinema_display_mode`, `cinema_display_delay_ms`), HDR/RAM hardware profiling, aspect constants, and `VideoMetadata` probing.
  - `CinemaNovaLegacyPrefs.java` — Quarantines legacy Nova `SharedPreferences` keys (`ui_lang`, `enable_dynamic_audio_delay`, `playback_speed`, `pref_smbj`, `PlayerActivity.KEY_SUBTITLE_*`, `pref_dual_sub_position`) and legacy Nova preference/list screens away from modern Cinema UI.
  - `CinemaPlaybackOption.java` & `CinemaPlaybackFilters.java` — Family Viewing (`CleanStream` / `MovieHavenDB` / `.mcf` / caption cues) and Skip Ads (`.edl` / chapters) engine.
  - `CinemaTrackChoices.java` & `CinemaEmbeddedChapters.java` — Per-media remembered audio/embedded-subtitle track indices and MKV/MP4 chapter parsing.
  - `CinemaEmbeddedAudio.java` orders Media3 tracks by container index and handles embedded audio selection. `CinemaPcmOutput.java` negotiates PCM channels and mixes decoded audio before AudioTrack.
- `player/PlayerPerformanceHudView.java` and `leanback/cinema/PlayerPerformanceHudSettings.java` share the non-focusable overlay, four physical corners and playback settings. `leanback/cinema/Media3PerformanceStats.java` and `player/NativePerformanceStats.java` sample the active engine.
- **Stream, Torrent & Cast Players (`leanback/cinema/`):**
  - `CinemaHlsActivity.java` — ExoPlayer / Media3 VOD, HLS/DASH, Stremio add-on, torrent, and Live TV player with custom HTTP headers, rotation-safe `AspectRatioFrameLayout`, live subtitle hub, and failover sources.
  - `CinemaTorrentStream.java` & `CinemaTorrentHttpServer.java` — Sequential `libtorrent4j` piece streaming and local HTTP range server for magnet/torrent playback.
  - `CinemaLocalMediaActivity.java` & `AudioReactiveCanvasView.java` — Phone-cast audio/photo receiver with `MediaSession` and reactive audio visualizer.
- **Native AVOS/FFmpeg Player (`player/`):**
  - `PlayerActivity.java`, `PlayerService.java`, `Player.java`, `PlayerController.java`, `SurfaceController.java` — Legacy native video player, playback lifecycle, OSD, and surface aspect controller (Info action routes to `CinemaMediaMoreDialog`).
  - `CinemaNativeAudioActivity.java` opens an AVOS audio fallback in the same task while the calling player owns its stream proxy.
  - `CinemaDisplayModes.java` & `HardwareCapabilityProfiler.java` — Refresh-rate/resolution HDMI mode matcher and Dolby Vision / HDR10+ / RAM capability detector (accessed via `CinemaEngineBoundary`).
  - `CinemaDpadSeek.java` — Accelerated D-pad scrubbing helper shared across players.
  - `SubtitleManager.java`, `SubtitleTextView.java`, `Subtitle3DTextView.java`, `SubtitleGfxView.java`, `CinemaSecondarySubtitle.java`, `CinemaSubtitleAppearance.java`, `CinemaSubtitleText.java`, `AdaptiveSubtitleContrast.java` — Primary/dual subtitle rendering and tight per-line rounded background boxes.

### 2. Home, Library, Details & Unified More Sheet (`leanback/cinema/`)

- `CinemaHomeFragment.java` & `CinemaHomeLoader.java` — Main TV home screen, hero backdrop/logo banner, Continue Watching, indexed folder rows (`lib:<FolderName>`), and `CursorLoader` queries.
- `CinemaContextDialog.java` — Shared glass D-pad modal menu for poster long-press options and row `Sort By` (vector icons, active badge, Back-to-close).
- `HomePreferences.java` — Home row visibility, priority ordering, poster grid density, backdrop quality, and clock/weather toggles.
- `CinemaNavigation.java`, `CinemaActionMenu.java`, `CinemaActionChip.java` — Collapsible RTL/LTR left/right navigation rail, docked sidebar sub-panels (`Libraries`, `Search`), and Plex-style icon action chips.
- `CinemaDetailsActivity.java` — Movie & single-episode details screen, multi-ratings, cast strip, audio/subtitle pickers, and trailer launcher.
- `CinemaSeriesActivity.java` — Series & multi-season browser, season pills, episode progress cards, and binge playback.
- `CinemaMediaMoreDialog.java` — Unified `#171717` / `#E5A93B` «More / Technical Details & Media Actions» modal replacing Nova's legacy `VideoInfoActivity` / `VideoDetailsActivity` / `TvshowActivity` across Details, Series, Home, Watchlist, and `PlayerActivity`.
- `CinemaWatchlistActivity.java`, `CinemaWatchStore.java`, `CinemaMediaTime.java` — Watchlist & Watched poster grids, local/Phone/Trakt watch-state DB & sync store, and in-memory/DB resume position tracker.
- `CinemaCollections.java`, `res/drawable/cinema_heart.xml` — Favorites and Watchlist edits, shared media identity matching, and gold poster badges.
- `CinemaActorActivity.java`, `CinemaTrailersActivity.java`, `CinemaYouTubeLauncher.java`, `CinemaDiscover.java` — Cast filmography & add-on stream lookup, trailers row/screen, SmartTube/YouTube launcher, and curated discovery rows.
- `CinemaWeatherWidget.java`, `CinemaUi.java`, `CinemaTokens.java` — Home clock/weather widget, shared `#171717`/`#E5A93B` D-pad UI primitives, and design tokens.

### 3. Posters, Artwork & Multi-Ratings (`leanback/cinema/` & `com/meedx/providers/`)

- `CinemaArtwork.java`, `CinemaPosters.java`, `CinemaMetadataCache.java`, `CinemaMetadataPrefetcher.java`, `MetadataLanguage.java` — Bilingual AR/EN poster/backdrop/logo resolution, disk/memory caching, background prefetching, and manual poster chooser.
- `CinemaRatingBadge.java`, `CinemaRatingsActivity.java`, `CinemaImdbRatings.java`, `CinemaOmdbRatings.java` — Multi-rating badge renderer (IMDb, TMDb, RT, Metacritic), offline IMDb dataset importer, and OMDb client.
- `Video/src/main/java/com/meedx/providers/OpenMetadata.java` — Keyless open metadata/artwork/cast lookup and TMDb bridge.

### 4. Network Hub (`SMB` / `UPnP` / Indexed Sources) & File Browser (`leanback/cinema/`)

- `CinemaNetworkActivity.java` — Modern `#171717` / `#E5A93B` Network & Library Sources screen replacing Nova's `NetworkRootActivity`, with in-place SMB/UPnP/WebDAV folder browsing, dark/gold server credentials dialog, auto-scan dialog, and one-tap folder indexing.
- `CinemaNetworkController.java` — Isolated network controller encapsulating `SambaDiscovery` (SMB), `UpnpServiceManager` (DLNA/UPnP), `ShortcutDbAdapter.VIDEO` (indexed folders), `ShortcutDb.STATIC` (saved servers), `NetworkCredentialsDatabase`, and async `RawListerFactoryWithUpnp` listing.
- `CinemaLibraryScan.java` & `NetworkUtils.java` — Smart SMB host reachability watcher, media scanner trigger, playback filter warmer, and LAN IPv4 resolver.
- `CinemaFileBrowserActivity.java` & `CinemaFileOperations.java` — Unified local/USB/Art-Gallery/subtitle file browser (reuse for all local/subtitle/image picking) with multi-select copy/move/delete and SAF/MediaStore handling.

### 5. Unified Subtitles & Preferred Audio (`leanback/cinema/`)

- `SubtitleSearchProgress.java` reports active subtitle fetches to the visible hub. `ui/loading/PlayerLoadingOverlay.java` pairs the playback ring with its status.
- `CinemaSubtitleHubDialog.java`, `CinemaSubtitleAppearanceSection.java`, `CinemaSubtitleStylePopups.java`, `CinemaSubtitleAppearancePanel.java`, `CinemaSubtitleColorPickerDialog.java`, `CinemaSubtitleTimingOverlay.java` — Unified live & pre-play Subtitle Hub, full-width D-pad Left/Right `Font Size` & `Vertical Position` (`vpos = 0` bottom-edge default) sliders, unified 11-bundled-font + custom `.ttf`/`.otf` picker, merged obsidian-gold glass popups (`Text Color & Opacity`, `Background Color & Opacity`, `Outline Style, Color & Opacity`), `Bold Text` / `Remove SDH Cues` / `HDR & Dolby Vision Brightness Dimmer` switches applied uniformly to primary & secondary tracks, and translucent live timing offset bar.
- `CinemaSubtitleRenderersFactory.java` tracks Media3 subtitle timing on the playback clock and applies the session offset in the text renderer.
- `CinemaSubtitleSyncBridge.java` — Syncs `UnifiedSubtitleConfig` with legacy TV prefs (`CinemaNovaLegacyPrefs`) and broadcasts changes to paired Phones.
- `CinemaAutoSubtitleFetcher.java`, `CinemaAutoSubtitles.java`, `SubtitleSources.java`, `SubtitleStorage.java`, `CinemaSubtitleLabels.java`, `CinemaSubtitleCodec.java` — One-tap auto-fetch, background matcher, seed builder, persistent video-to-subtitle binding DB, Arabic/RTL label formatter, and charset/encoding normalizer.
- `SubsourceSearchActivity.java`, `SubsourceSettingsActivity.java`, `SubsourceClient.java`, `OpenSubtitleSearch.java` — Smart interactive subtitle search UI, Unified Subtitle Settings screen, Subsource API client, and OpenSubtitles client.
- `res/values/cinema_smb_subtitles.xml` and `res/values-ar/cinema_smb_subtitles.xml` — SMB access options, reset action and season-pack summaries.
- `CinemaLanguagePreferences.java` & `CinemaPreferredAudio.java` — Primary/secondary subtitle language helpers and preferred audio track auto-selector.

### 6. Stremio Add-ons, Live TV & Ambient Art Mode (`leanback/cinema/`)

- `CinemaAddonsActivity.java`, `CinemaAddonsSectionController.java`, `CinemaAddonTilePresenter.java`, `CinemaAddonsManagerDialog.java`, `CinemaAddonsOrderStore.java`, `CinemaAddonPicker.java` — Stremio add-ons catalog hub, category rows, unified add-on manager with logos, ordering store, and movie/episode stream picker.
- `CinemaLiveActivity.java`, `CinemaLivePlaylists.java`, `CinemaLiveCategories.java` — Live TV / IPTV player grid, M3U/playlist parser, country/category filters, and channel favorites.
- `CinemaAmbientLauncherDialog.java`, `CinemaArtModeActivity.java`, `CinemaArtFrameView.java`, `CinemaArtSettingsSheet.java`, `CinemaArtStorage.java`, `CinemaAmbientYoutubeActivity.java`, `AmbientYoutubeFetcher.java`, `AmbientYoutubeSettingsDialog.java` — Art Gallery frame mode and 4K YouTube ambient screensaver.

### 7. Settings, Cache Cleaner, Phone Link & Remote Services (`leanback/cinema/`)

- `CinemaSettingsActivity.java` & `CinemaCacheMaintenance.java` — Grouped `#171717`/`#E5A93B` TV Settings hub (with strict language deduplication: App & Poster languages in `Language & Priorities`, Audio priority exclusively in `Playback, Audio & Subtitles`, and Preferred Subtitle Language exclusively in `SubsourceSettingsActivity`) and safe cache analyzer/self-maintenance cleaner.
- `CinemaLinkServer.java` (WS `8765`, HTTP `8766`), `CinemaPhoneLink.java`, `CinemaPhoneLinkActivity.java`, `CinemaTextImportActivity.java` — Bidirectional Phone WebSocket/HTTP server (remote, cast, Trakt/Add-on/Subtitle/Backup sync, deterministic `tv_settings_updated_at` + `tv_settings_hash` tracking across all API keys/OMDb/Stremio add-on configs & order/SMB shares & credentials/Home rows/Family Watch, and instant `TV_SETTINGS_CHANGED` push to connected Phones), QR pairing UI, and text paste receiver.
- `TvSettingsRow.java` builds settings cards. `CinemaSwitchView.java` and `res/layout/cinema_preference_switch.xml` render accessible RTL-aware animated switches. `CinemaSettingsStyle.java` owns semantic badges and summary spans. `res/values/cinema_settings_palette.xml` scopes the TV dialog themes and `res/drawable/cinema_subtitle_hub_glass.xml` supplies the shared TV dialog glass surface. `CinemaPlayerGlass.java` scopes the in-player dialog styling and the AVOS sidebar entry. `FocusGlowHelper.java` draws the focused control’s traveling border. `CinemaPreferenceCards.java` binds AndroidX rows and sizes the fixed title. `TvAdbSetupDialog.java` presents interactive local ADB setup and live addresses inside `TvPermissionsWizardDialog.java`. The wizard owns grants and SMB write policy. System diagnostics owns the HUD and its corner, with shortcuts in `CinemaPlayerDialog.java`.
- **About & Licenses** in `CinemaSettingsActivity.java` uses `shared-updater/src/com/meedx/updates/ProjectLicenses.java` for library details and bundled font notices.
- `TvPermissionsWizardDialog.java`, `TvLocalAdbBridge.java`, `TvRemoteAccessibilityService.java`, `TvRemoteImeService.java`, `TvRemotePermissionKeeper.java`, `TvBackgroundConnectionService.java`, `TvBootReceiver.java` — Onboarding permissions wizard, hybrid Local ADB + Accessibility + IME remote input services, TCL/OEM background sleep guard, and boot starter.

### 8. Quarantined Legacy Nova Packages (Do Not Expand)

- `leanback/network/*` (superseded by `CinemaNetworkActivity`; `NetworkRootActivity` redirects automatically), `leanback/details/*` & `info/*` (superseded by `CinemaDetailsActivity` & `CinemaMediaMoreDialog`), `leanback/tvshow/*` (superseded by `CinemaSeriesActivity`), `leanback/settings/*` & `utils/VideoPreferences*` (quarantined behind `CinemaNovaLegacyPrefs`), `leanback/search/*` (`VideoSearchActivity` / `VideoSearchFragment` — clicks route via `VideoViewClickedListener` to `CinemaDetailsActivity` / `CinemaSeriesActivity`).

## Permanent UI & Settings Architecture Rules

- **Single Animated Focus Border.** Draw the active control’s border in its ViewOverlay above artwork, including the selected ListView row when the list owns focus. Use a 2 dp continuous `#88F59E0B` stroke and `#12F59E0B` inner tint. Rotate a broad `#00FBBF24 → #E6FDE68A → #FFFBEB → #E6FDE68A → #00FBBF24` sweep on display frames. Stop on blur or detach and honor reduced motion. Clip scroll viewports and keep 10 dp of focus clearance.
- **In-Player Glass Standard.** Use `#B80E0E12` glass with a fine silver–gold edge on Settings, Network & Library Sources, Add-ons, Live TV and their dialogs. Use gold `#FBBF24` headings, gold and silver badges and 0.25 dialog dimming. Remote Back dismisses sheets. Retain save, apply and confirmation actions.
- **Zero Blue/Purple AI-Slop.** Keep settings and playback chrome neutral obsidian, gold and silver.

- **Subtitle Center.** “مركز الترجمة” / “Subtitle Center” installs its window content and fixes its bounds before show at 80% viewport width, 83% viewport height and a 14 dp top margin. Keep a weight-one scroll viewport. Post track and appearance setup after the first draw. Retain the pre-play preview and live timing shortcut.
- **Home poster focus and settings.** At the rail-facing edge (Right in Arabic, Left in English), consume held D-pad repeats. A fresh key-down opens the rail. Preserve the launcher, TV banner and home row/banner geometry. Keep the 48 × 26 dp RTL-aware switch and semantic summaries with gold technical names and silver paths and values.
- **Media3 playback controls.** Center Play/Pause, Subtitles, Audio and Preferences. For series, place Previous Episode and Next Episode around Play/Pause and keep unavailable neighbors disabled. Preferences owns rotation, speed, Family Viewing and Skip Ads. Keep the toolbar visible behind its dialogs. Measure the unified bottom pause/seek capsule for 10 dp of caption clearance and preserve dual track ordering and bitmap placement.
- **Subtitle backgrounds and loading.** Draw one rounded pill per non-empty laid-out line with the configured opacity and a transparent gap, including wrapped Arabic and English text. Center the loading label beneath a gold `#FBBF24` ring on a silver `#26E4E4E7` track.
- **Pause and timeouts.** Show the media title and timeline on pause and hide them immediately on play. In-player Preferences owns two independent, persistent, live D-pad sliders with minus, plus and a centered value. Both use one-second steps from 1 to 30 and default to 3 seconds. Only the pause slider adds “طوال فترة الإيقاف” / “While paused” at its right endpoint.

## Published release

- [Local Cinema TV v1.0.4 (24)](https://github.com/alnouri96/local-cinema/releases/tag/v1.0.4) is published. The signed ARMv7 distribution hash is recorded in [checksums.txt](../releases/v1.0.4/checksums.txt).

## Active Unreleased Patch

## Build & TV guardrails

- **Build:** Follow [docs/RELEASE.md](../docs/RELEASE.md) sequentially (`assembleNoamazonRelease -x :FileCoreLibrary:ndkBuild -x :MediaLib:ndkBuild --no-daemon --max-workers=2`; staging selects `armeabi-v7a`).
- **Visual Identity & Zero-Clipping:** Soft Black `#171717`, Gold `#E5A93B`, White `#FFFFFF`. Keep `clipChildren="false"`, `clipToPadding="false"`, and `>= 10dp` padding on focusable rows/cards; wrap scrolling grids/lists in a clipped viewport (`clipChildren="true"`, `clipToPadding="true"`). Full `AR RTL` / `EN LTR` support.
- **Preservation:** Keep positive `900_000_000L+` synthetic IDs, `AspectRatioFrameLayout` (`RESIZE_MODE_FIT`) rotation handling, and `pref_dual_sub_position`.
