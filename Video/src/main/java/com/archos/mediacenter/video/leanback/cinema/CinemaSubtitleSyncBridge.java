package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.util.LruCache;

import androidx.preference.PreferenceManager;

import com.meedx.providers.UnifiedSubtitleConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps TV legacy SharedPreferences (isolated via {@link CinemaNovaLegacyPrefs})
 * in lockstep with {@link UnifiedSubtitleConfig} and pushes changes to connected Phone peers.
 */
public final class CinemaSubtitleSyncBridge {
    private static final String SECONDARY_SOURCE = "cinema_secondary_subtitle_source";
    private static final LruCache<String, Typeface> SUBTITLE_TYPEFACES = new LruCache<>(16);

    static void setSubtitleFont(Context context, boolean secondary, UnifiedSubtitleConfig.SubtitleFont font) {
        UnifiedSubtitleConfig.setSubtitleFont(context, secondary, font);
        onTvSubtitleConfigChanged(context);
    }

    static void resetPrimaryAppearanceDefaults(Context context) {
        UnifiedSubtitleConfig.resetPrimaryAppearanceDefaults(context);
        onTvSubtitleConfigChanged(context);
    }

    static void resetSecondaryAppearanceDefaults(Context context) {
        UnifiedSubtitleConfig.resetSecondaryAppearanceDefaults(context);
        onTvSubtitleConfigChanged(context);
    }

    public static Typeface subtitleTypeface(Context context, boolean secondary) {
        Typeface preview = CinemaSubtitleHubDialog.previewTypeface(context, secondary);
        if (preview != null) return preview;
        return subtitleTypeface(context, UnifiedSubtitleConfig.subtitleFont(context, secondary));
    }

    static Typeface subtitleTypeface(Context context, UnifiedSubtitleConfig.SubtitleFont font) {
        String id = font.id();
        if (UnifiedSubtitleConfig.SYSTEM_SUBTITLE_FONT.equals(id)) return Typeface.DEFAULT_BOLD;
        Typeface cached = SUBTITLE_TYPEFACES.get(id);
        if (cached != null) return cached;
        try {
            Typeface resolved;
            if (id.matches("custom:[a-f0-9]{64}\\.(ttf|otf)")) {
                var file = new java.io.File(customFontDirectory(context), id.substring("custom:".length()));
                if (!file.isFile()) return Typeface.DEFAULT_BOLD;
                resolved = Typeface.createFromFile(file);
            } else if (id.matches("[a-z_]+\\.ttf")) {
                resolved = Typeface.createFromAsset(context.getAssets(), "fonts/" + id);
            } else {
                return Typeface.DEFAULT_BOLD;
            }
            SUBTITLE_TYPEFACES.put(id, resolved);
            return resolved;
        } catch (RuntimeException unavailable) {
            return Typeface.DEFAULT_BOLD;
        }
    }

    static java.io.File customFontDirectory(Context context) {
        return new java.io.File(context.getFilesDir(), "custom_fonts");
    }

    public static final List<String> OFFLINE_SUBTITLE_ORDER =
            List.of(UnifiedSubtitleConfig.PRIO_SOURCE, UnifiedSubtitleConfig.PRIO_EMBEDDED);

    public static final List<String> PRIMARY_STARTUP_ORDER =
            List.of(UnifiedSubtitleConfig.PRIO_EMBEDDED, UnifiedSubtitleConfig.PRIO_SOURCE,
                    UnifiedSubtitleConfig.PRIO_ONLINE);

    static void setSecondaryDefaultSource(Context context, UnifiedSubtitleConfig.SecondaryDefaultSource source) {
        if (UnifiedSubtitleConfig.secondaryDefaultSource(context) == source) return;
        UnifiedSubtitleConfig.setSecondaryDefaultSource(context, source);
        onTvSubtitleConfigChanged(context);
    }

    static void setSecondarySource(Context context, UnifiedSubtitleConfig.SecondarySource source) {
        setSecondaryDefaultSource(context, UnifiedSubtitleConfig.SecondaryDefaultSource.valueOf(source.name()));
    }

    static void setSecondaryAutoPriorityOrder(Context context, List<String> order) {
        UnifiedSubtitleConfig.setSecondaryAutoPriorityOrder(context, order);
        onTvSubtitleConfigChanged(context);
    }

    public static int primaryMode(Context context, Uri media) {
        return switch (CinemaTrackChoices.embedded(context, media)) {
            case -1 -> UnifiedSubtitleConfig.SUB_MODE_OFF;
            case -3 -> UnifiedSubtitleConfig.SUB_MODE_MOVIE_SOURCE;
            case -4 -> UnifiedSubtitleConfig.SUB_MODE_EMBEDDED;
            default -> UnifiedSubtitleConfig.preferredSubtitleMode(context);
        };
    }

    public static boolean isOfflineMode(int mode) {
        return mode == UnifiedSubtitleConfig.SUB_MODE_MOVIE_SOURCE || mode == UnifiedSubtitleConfig.SUB_MODE_EMBEDDED;
    }

    public static List<String> secondarySourceOrder(Context context, boolean offlineOnly) {
        return switch (UnifiedSubtitleConfig.secondaryDefaultSource(context)) {
            case EMBEDDED -> List.of(UnifiedSubtitleConfig.PRIO_EMBEDDED);
            case MOVIE_FOLDER -> List.of(UnifiedSubtitleConfig.PRIO_SOURCE);
            case MOVIE_FOLDER_AND_EMBEDDED -> OFFLINE_SUBTITLE_ORDER;
            case OFF -> List.of();
            case ONLINE -> offlineOnly ? List.of() : List.of(UnifiedSubtitleConfig.PRIO_ONLINE);
            case AUTO -> {
                List<String> order = UnifiedSubtitleConfig.secondaryAutoPriorityOrder(context);
                if (!offlineOnly) yield order;
                var local = new ArrayList<>(order);
                local.remove(UnifiedSubtitleConfig.PRIO_ONLINE);
                yield local;
            }
        };
    }

    /** Resolves the online secondary slot for the native player before trying the next source. */
    public static CinemaSubtitleCodec.DecodedSubtitle fetchNativeSecondarySubtitle(Context context, Uri media,
            String title, String imdbId, int year, int season, int episode, String language,
            java.util.function.BooleanSupplier canceled) {
        try {
            var query = com.meedx.providers.UnifiedSubtitleEngine.resolveQuery(context, title, null, null,
                    imdbId, 0L, year, season > 0, season, episode, false);
            String leaf = media == null ? title : media.getLastPathSegment();
            var candidates = com.meedx.providers.UnifiedSubtitleEngine.search(context, query, List.of(language),
                    UnifiedSubtitleConfig.selectedSearchSources(context),
                    new com.meedx.providers.UnifiedSubtitleEngine.VideoParams(leaf, 0L, "", ""));
            for (var candidate : candidates.subList(0, Math.min(3, candidates.size()))) {
                if (canceled.getAsBoolean()) return null;
                try {
                    for (var file : com.meedx.providers.UnifiedSubtitleEngine.download(context, candidate, season, episode)) {
                        var decoded = CinemaSubtitleCodec.decodeAndCache(context, file.utf8Bytes, file.name);
                        if (decoded == null || decoded.utf8Bytes() == null) continue;
                        String contents = new String(decoded.utf8Bytes(), java.nio.charset.StandardCharsets.UTF_8);
                        if ((contents.contains("-->") || contents.contains("Dialogue:"))
                                && !com.archos.mediacenter.video.player.CinemaSubtitleText.isEntirelyStoryboardVtt(contents)) {
                            return decoded;
                        }
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return null;
    }

    private CinemaSubtitleSyncBridge() {}

    /** One-time bootstrap from TV legacy prefs if UnifiedSubtitleConfig has never been saved yet. */
    public static void ensureBootstrapped(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(app);
        UnifiedSubtitleConfig.migrateSecondarySource(app, sp.getString(SECONDARY_SOURCE, null));
        UnifiedSubtitleConfig.migrateSecondarySize(app, CinemaNovaLegacyPrefs.readLegacySecondarySubtitleSize(sp));
        if (UnifiedSubtitleConfig.updatedAt(app) > 0L) return;
        List<String> langs = new ArrayList<>();
        String p = sp.getString(CinemaLanguagePreferences.KEY_PRIMARY_SUB, "arabic");
        String s = sp.getString(CinemaLanguagePreferences.KEY_SECONDARY_SUB, "english");
        if (p != null && !p.isBlank()) langs.add(p);
        if (s != null && !s.isBlank() && !s.equalsIgnoreCase(p)) langs.add(s);
        if (!langs.isEmpty()) UnifiedSubtitleConfig.setLanguagePriorities(app, langs);
        UnifiedSubtitleConfig.setSecondaryLanguage(app, s != null ? s : "");
        UnifiedSubtitleConfig.setAutoSubtitlesEnabled(app, sp.getBoolean("subsource_enabled", true));
        UnifiedSubtitleConfig.setDualSubtitlesEnabled(app, sp.getBoolean(CinemaUi.DUAL_SUBS_ENABLED, false));
        var legacy = CinemaNovaLegacyPrefs.readLegacySubtitleSnapshot(sp);
        if (sp.contains("pref_dual_sub_position")) {
            UnifiedSubtitleConfig.setDualSubPosition(app, legacy.dualSubPosition());
        }
        UnifiedSubtitleConfig.saveAppearance(
                app,
                legacy.textSize(),
                legacy.vpos(),
                legacy.textColor(),
                legacy.opaqueBg(),
                legacy.bgOpacity(),
                legacy.outlineLevel(),
                legacy.outlineColor(),
                0L);
    }

    /** Mirrors UnifiedSubtitleConfig into TV legacy preference keys read by players & loaders. */
    public static void applyUnifiedToTvPrefs(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(app);
        CinemaNovaLegacyPrefs.mirrorUnifiedSubtitlesToLegacyPlayer(app, sp);
        sp.edit().putString(SECONDARY_SOURCE, UnifiedSubtitleConfig.secondarySource(app).name()).apply();
    }

    /** Call after any TV subtitle settings mutation to sync legacy prefs and push to connected Phones. */
    public static void onTvSubtitleConfigChanged(Context context) {
        if (context == null) return;
        applyUnifiedToTvPrefs(context);
        CinemaLinkServer.notifyTvSettingsMutated(context);
        CinemaLinkServer.broadcastSubtitleConfig(context.getApplicationContext());
    }
}
