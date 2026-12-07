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
 * as a mirror of {@link UnifiedSubtitleConfig} and pushes changes to connected Phone peers.
 */
public final class CinemaSubtitleSyncBridge {
    private static final String SECONDARY_SOURCE = "cinema_secondary_subtitle_source";
    private static final LruCache<String, Typeface> SUBTITLE_TYPEFACES = new LruCache<>(16);

    static void setSubtitleFont(Context context, UnifiedSubtitleConfig.SubtitleFont font) {
        UnifiedSubtitleConfig.setSubtitleFont(context, font);
        onTvSubtitleConfigChanged(context);
    }

    static void setSubtitleFont(Context context, boolean secondary, UnifiedSubtitleConfig.SubtitleFont font) {
        UnifiedSubtitleConfig.setSubtitleFont(context, secondary, font);
        onTvSubtitleConfigChanged(context);
    }

    static void resetAppearanceDefaults(Context context) {
        UnifiedSubtitleConfig.resetAppearanceDefaults(context);
        onTvSubtitleConfigChanged(context);
    }

    static void resetPrimaryAppearanceDefaults(Context context) {
        resetAppearanceDefaults(context);
    }

    static void resetSecondaryAppearanceDefaults(Context context) {
        resetAppearanceDefaults(context);
    }

    public static Typeface subtitleTypeface(Context context, boolean secondary) {
        return subtitleTypeface(context, secondary, UnifiedSubtitleConfig.boldText(context));
    }

    public static Typeface subtitleTypeface(Context context, boolean secondary, boolean bold) {
        Typeface preview = CinemaSubtitleHubDialog.previewTypeface(context, secondary);
        if (preview != null) return bold ? Typeface.create(preview, Typeface.BOLD) : preview;
        return subtitleTypeface(context, UnifiedSubtitleConfig.subtitleFont(context, secondary), bold);
    }

    static Typeface subtitleTypeface(Context context, UnifiedSubtitleConfig.SubtitleFont font) {
        return subtitleTypeface(context, font, UnifiedSubtitleConfig.boldText(context));
    }

    static Typeface subtitleTypeface(Context context, UnifiedSubtitleConfig.SubtitleFont font, boolean bold) {
        String id = font.id();
        Typeface fallback = bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        if (UnifiedSubtitleConfig.SYSTEM_SUBTITLE_FONT.equals(id)) return fallback;
        Typeface cached = SUBTITLE_TYPEFACES.get(id);
        if (cached != null) return bold ? Typeface.create(cached, Typeface.BOLD) : cached;
        try {
            Typeface resolved;
            if (id.matches("custom:[a-f0-9]{64}\\.(ttf|otf)")) {
                var file = new java.io.File(customFontDirectory(context), id.substring("custom:".length()));
                if (!file.isFile()) return fallback;
                resolved = Typeface.createFromFile(file);
            } else if (id.matches("[a-z_]+\\.ttf")) {
                resolved = Typeface.createFromAsset(context.getAssets(), "fonts/" + id);
            } else {
                return fallback;
            }
            SUBTITLE_TYPEFACES.put(id, resolved);
            return bold ? Typeface.create(resolved, Typeface.BOLD) : resolved;
        } catch (RuntimeException unavailable) {
            return fallback;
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
    public record NativeSecondarySubtitle(CinemaSubtitleCodec.DecodedSubtitle decoded, String name) {}

    public static NativeSecondarySubtitle fetchNativeSecondarySubtitle(Context context, Uri media,
            String title, String imdbId, int year, int season, int episode, String language,
            java.util.function.BooleanSupplier canceled) {
        Uri saved = SubtitleStorage.secondaryBinding(context, media, language);
        if (saved != null && !canceled.getAsBoolean()) {
            try {
                return new NativeSecondarySubtitle(CinemaSubtitleCodec.cacheFromUri(context, saved), saved.getLastPathSegment());
            } catch (Exception unavailable) {
                // Re-fetch a sidecar that was removed on the server.
            }
        }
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
                            if (SubtitleStorage.isSmb(media)) {
                                SubtitleStorage.retainSecondary(context, media, decoded, language, false,
                                        () -> !canceled.getAsBoolean());
                            }
                            return new NativeSecondarySubtitle(decoded, file.name);
                        }
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return null;
    }

    private CinemaSubtitleSyncBridge() {}

    public static void ensureBootstrapped(Context context) {
        if (context == null) return;
        UnifiedSubtitleConfig.restoreSettings(context);
        applyUnifiedToTvPrefs(context);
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
