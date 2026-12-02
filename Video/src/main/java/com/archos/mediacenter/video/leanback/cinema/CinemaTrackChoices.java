package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.net.Uri;
import com.meedx.providers.UnifiedSubtitleConfig;
import androidx.preference.PreferenceManager;

/** Explicit per-file choices bridge the details UI to NOVA's existing track selection. */
public final class CinemaTrackChoices {
    private static String key(Uri uri){return SubtitleStorage.preferenceKey(uri);}
    private static Uri audioUri(Uri uri) {
        return uri.getScheme() == null && uri.toString().startsWith("/")
                ? Uri.fromFile(new java.io.File(uri.getPath())) : uri;
    }
    public static int audio(Context context, Uri uri) {
        if (uri == null) return -1;
        var prefs = PreferenceManager.getDefaultSharedPreferences(context);
        Uri canonical = audioUri(uri);
        int saved = prefs.getInt(key(canonical) + "_audio", -1);
        if (saved < 0 && "file".equals(canonical.getScheme()) && canonical.getEncodedPath() != null) {
            saved = prefs.getInt(key(Uri.parse(canonical.getEncodedPath())) + "_audio", -1);
        }
        return saved;
    }
    public static void audio(Context context, Uri uri, int track) {
        if (uri != null) PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putInt(key(audioUri(uri)) + "_audio", track).apply();
    }
    /** -2 automatic, -1 off, nonnegative embedded-track ordinal. */
    public static int embedded(Context context, Uri uri) {
        if (uri == null) return -2;
        return embeddedOrdinal(context, uri, subtitle(context, uri, false));
    }

    public static int embeddedOrdinal(Context context, Uri uri, String choice) {
        if (uri == null) return -2;
        if (choice.startsWith("track:")) {
            try { return Integer.parseInt(choice.substring(6)); } catch (NumberFormatException ignored) {}
        }
        if (choice.startsWith("file:")) return -3;
        var prefs = PreferenceManager.getDefaultSharedPreferences(context);
        for (Uri candidate : mediaUris(uri)) {
            String legacy = key(candidate) + "_embedded";
            if (prefs.contains(legacy)) return prefs.getInt(legacy, -2);
        }
        return -2;
    }

    public static void embedded(Context context, Uri uri, int ordinal) {
        if (uri == null) return;
        PreferenceManager.getDefaultSharedPreferences(context).edit().putInt(key(uri) + "_embedded", ordinal)
                .putBoolean(key(uri) + "_manual", ordinal != -2).remove(key(uri) + "_name").apply();
        saveSubtitle(context, uri, false, "track:" + ordinal);
    }

    public static void clearEmbedded(Context context, Uri uri) {
        if (uri == null) return;
        PreferenceManager.getDefaultSharedPreferences(context).edit().remove(key(uri) + "_embedded").apply();
        saveSubtitle(context, uri, false, "track:-2");
    }

    private static java.util.Set<Uri> mediaUris(Uri uri) {
        var keys = new java.util.LinkedHashSet<Uri>();
        String path = uri.getPath();
        if (path != null && path.startsWith("/")
                && (uri.getScheme() == null || "file".equalsIgnoreCase(uri.getScheme()))) {
            keys.add(Uri.fromFile(new java.io.File(path)));
            keys.add(uri);
            keys.add(Uri.parse(Uri.encode(path, "/")));
        } else {
            keys.add(uri);
        }
        return keys;
    }

    public static String subtitle(Context context, Uri uri, boolean secondary) {
        if (uri == null) return "";
        for (Uri candidate : mediaUris(uri)) {
            String choice = UnifiedSubtitleConfig.subtitleTrackChoice(context, key(candidate), secondary);
            if (!choice.isEmpty()) return choice;
        }
        return "";
    }

    public static String primaryChoice(Context context, Uri uri) {
        String explicit = subtitle(context, uri, false);
        if (!explicit.isEmpty() || uri == null) return explicit;
        int legacyOrdinal = embeddedOrdinal(context, uri, "");
        if (legacyOrdinal >= 0 || legacyOrdinal == -1) return "track:" + legacyOrdinal;
        try (SubtitleStorage storage = new SubtitleStorage(context)) {
            for (Uri candidate : mediaUris(uri)) {
                Uri saved = storage.lookupManual(candidate);
                if (saved != null) return "file:" + saved;
            }
            return "";
        } catch (android.database.sqlite.SQLiteException error) {
            android.util.Log.w("CinemaTrackChoices", "Could not read saved subtitle", error);
            return "";
        }
    }

    public static int primaryMode(Context context, Uri media) {
        String choice = subtitle(context, media, false);
        int ordinal = choice.startsWith("file:") ? -2 : embeddedOrdinal(context, media, choice);
        return switch (ordinal) {
            case -1 -> UnifiedSubtitleConfig.SUB_MODE_OFF;
            case -3 -> UnifiedSubtitleConfig.SUB_MODE_MOVIE_SOURCE;
            case -4 -> UnifiedSubtitleConfig.SUB_MODE_EMBEDDED;
            default -> UnifiedSubtitleConfig.preferredSubtitleMode(context);
        };
    }

    public static boolean hasManualPrimary(Context context, Uri uri) {
        return isManualPrimary(primaryChoice(context, uri));
    }

    public static boolean isManualPrimary(String choice) {
        if (choice.startsWith("file:") || "track:-1".equals(choice)) return true;
        if (!choice.startsWith("track:")) return false;
        try {
            return Integer.parseInt(choice.substring(6)) >= 0;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    public static Uri subtitleFile(String choice) {
        if (!choice.startsWith("file:") || choice.length() <= 5) return null;
        String path = choice.substring(5);
        return path.startsWith("/") ? Uri.fromFile(new java.io.File(path)) : Uri.parse(path);
    }

    public static void saveSubtitle(Context context, Uri uri, boolean secondary, String choice) {
        if (uri == null || choice.equals(subtitle(context, uri, secondary))) return;
        UnifiedSubtitleConfig.setSubtitleTrackChoice(context, key(mediaUris(uri).iterator().next()), secondary, choice);
        CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(context);
    }

    public static void saveSecondary(Context context, Uri video, String choice) {
        UnifiedSubtitleConfig.setDualSubtitlesEnabled(context, true);
        saveSubtitle(context, video, true, choice);
        CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(context);
    }
}
