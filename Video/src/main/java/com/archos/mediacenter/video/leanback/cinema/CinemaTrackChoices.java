package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.net.Uri;
import androidx.preference.PreferenceManager;

/** Explicit per-file choices bridge the details UI to NOVA's existing track selection. */
public final class CinemaTrackChoices {
    private static String key(Uri uri){return SubtitleStorage.preferenceKey(uri);}
    public static int audio(Context c,Uri uri){return uri==null?-1:PreferenceManager.getDefaultSharedPreferences(c).getInt(key(uri)+"_audio",-1);}
    public static void audio(Context c,Uri uri,int track){if(uri==null)return;PreferenceManager.getDefaultSharedPreferences(c).edit().putInt(key(uri)+"_audio",track).apply();}
    /** -2 automatic, -1 off, nonnegative embedded-track ordinal. */
    public static int embedded(Context context, Uri uri) {
        if (uri == null) return -2;
        String choice = subtitle(context, uri, false);
        if (choice.startsWith("track:")) {
            try { return Integer.parseInt(choice.substring(6)); } catch (NumberFormatException ignored) {}
        }
        if (choice.startsWith("file:")) return -3;
        return PreferenceManager.getDefaultSharedPreferences(context).getInt(key(uri) + "_embedded", -2);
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
        saveSubtitle(context, uri, false, "");
    }

    public static String subtitle(Context context, Uri uri, boolean secondary) {
        return uri == null ? "" : com.meedx.providers.UnifiedSubtitleConfig.subtitleTrackChoice(context, key(uri), secondary);
    }

    public static void saveSubtitle(Context context, Uri uri, boolean secondary, String choice) {
        if (uri == null || choice.equals(subtitle(context, uri, secondary))) return;
        com.meedx.providers.UnifiedSubtitleConfig.setSubtitleTrackChoice(context, key(uri), secondary, choice);
        CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(context);
    }

    public static void saveSecondary(Context context, Uri video, String choice) {
        com.meedx.providers.UnifiedSubtitleConfig.setDualSubtitlesEnabled(context, true);
        saveSubtitle(context, video, true, choice);
        CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(context);
    }
}
