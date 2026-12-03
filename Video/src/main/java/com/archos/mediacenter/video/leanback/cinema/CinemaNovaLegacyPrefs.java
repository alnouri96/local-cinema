package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.archos.mediacenter.video.leanback.VideosByListActivity;
import com.archos.mediacenter.video.leanback.settings.VideoSettingsActivity;
import com.archos.mediacenter.video.player.PlayerActivity;
import com.archos.mediacenter.video.utils.VideoPreferencesCommon;
import com.meedx.providers.UnifiedSubtitleConfig;

/**
 * Explicit quarantine & compatibility bridge for legacy Nova preferences and screens.
 *
 * <p>All modern Local Cinema settings live in {@link CinemaSettingsActivity},
 * {@link UnifiedSubtitleConfig}, {@link HomePreferences}, and {@link CinemaEngineBoundary}.
 * Legacy Nova keys required by {@code MediaLib}, {@code FileCoreLibrary}, or {@code PlayerActivity}
 * are isolated here so {@code engine-v2} can retire them cleanly without touching modern UI code.
 */
public final class CinemaNovaLegacyPrefs {
    /** Preserved dual-subtitle vertical placement key shared across players and Phone sync. */
    public static final String KEY_DUAL_SUB_POSITION = "pref_dual_sub_position";

    /** Legacy Nova keys quarantined behind helper methods. */
    public static final String KEY_LEGACY_DYNAMIC_AUDIO_DELAY = VideoPreferencesCommon.KEY_ENABLE_DYNAMIC_AUDIO_DELAY;
    public static final String KEY_LEGACY_UI_LANG = VideoPreferencesCommon.KEY_UI_LANG;
    public static final String VALUE_LEGACY_UI_LANG_SYSTEM = VideoPreferencesCommon.KEY_UI_LANG_SYSTEM;
    public static final String KEY_LEGACY_PLAYBACK_SPEED = VideoPreferencesCommon.KEY_PLAYBACK_SPEED;
    public static final String KEY_LEGACY_SMBJ = VideoPreferencesCommon.KEY_SMBJ;

    static final int CLASSIC_REQUEST = 6254;

    private CinemaNovaLegacyPrefs() {}

    public static String getUiLanguageRaw(SharedPreferences sp) {
        if (sp == null) return "";
        return sp.getString(KEY_LEGACY_UI_LANG, "");
    }

    public static boolean isSystemUiLanguage(String uiLang) {
        return uiLang == null || uiLang.isBlank() || VALUE_LEGACY_UI_LANG_SYSTEM.equalsIgnoreCase(uiLang);
    }

    public static void writeUiLanguage(SharedPreferences.Editor editor, String localeTag) {
        if (editor == null) return;
        editor.putString(KEY_LEGACY_UI_LANG,
                (localeTag == null || localeTag.isEmpty()) ? VALUE_LEGACY_UI_LANG_SYSTEM : localeTag);
    }

    public static boolean isDynamicAudioDelayEnabled(Context context) {
        if (context == null) return true;
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(KEY_LEGACY_DYNAMIC_AUDIO_DELAY, true);
    }

    public static void setDynamicAudioDelayEnabled(Context context, boolean enabled) {
        if (context == null) return;
        PreferenceManager.getDefaultSharedPreferences(context)
                .edit()
                .putBoolean(KEY_LEGACY_DYNAMIC_AUDIO_DELAY, enabled)
                .apply();
    }

    public static boolean isLegacySmbjKey(String key) {
        return KEY_LEGACY_SMBJ.equals(key);
    }

    public static void enableLegacyPlaybackSpeedPref(SharedPreferences.Editor editor) {
        if (editor != null) {
            editor.putBoolean(KEY_LEGACY_PLAYBACK_SPEED, true);
        }
    }

    /** Mirrors {@link UnifiedSubtitleConfig} into legacy Nova player SharedPreferences keys. */
    public static void mirrorUnifiedSubtitlesToLegacyPlayer(Context appContext, SharedPreferences sp) {
        if (appContext == null || sp == null) return;
        int outlineLvl = UnifiedSubtitleConfig.outlineLevel(appContext);
        sp.edit()
                .putString(CinemaLanguagePreferences.KEY_PRIMARY_SUB, UnifiedSubtitleConfig.primaryLanguage(appContext))
                .putString(CinemaLanguagePreferences.KEY_SECONDARY_SUB, UnifiedSubtitleConfig.secondaryLanguage(appContext))
                .putBoolean("subsource_enabled", UnifiedSubtitleConfig.autoSubtitlesEnabled(appContext))
                .putBoolean(CinemaUi.DUAL_SUBS_ENABLED, UnifiedSubtitleConfig.dualSubtitlesEnabled(appContext))
                .putInt(KEY_DUAL_SUB_POSITION, UnifiedSubtitleConfig.dualSubPosition(appContext))
                .putInt(PlayerActivity.KEY_SUBTITLE_SIZE, UnifiedSubtitleConfig.textSize(appContext))
                .putInt(PlayerActivity.KEY_SUBTITLE_VPOS, UnifiedSubtitleConfig.vpos(appContext))
                .putInt(PlayerActivity.KEY_SUBTITLE_COLOR, UnifiedSubtitleConfig.textColor(appContext))
                .putBoolean(PlayerActivity.KEY_SUBTITLE_BG, UnifiedSubtitleConfig.opaqueBg(appContext))
                .putInt(PlayerActivity.KEY_SUBTITLE_BG_OPACITY, UnifiedSubtitleConfig.bgOpacity(appContext))
                .putInt(PlayerActivity.KEY_SUBTITLE_OUTLINE_LEVEL, outlineLvl)
                .putInt(PlayerActivity.KEY_SUBTITLE_OUTLINE_COLOR, UnifiedSubtitleConfig.outlineColor(appContext))
                .putBoolean(PlayerActivity.KEY_SUBTITLE_OUTLINE, outlineLvl > 0)
                .apply();
    }

    /** Opens legacy Nova decoder / passthrough / A-V preferences screen (isolated for Engine v2 removal). */
    public static void openLegacyAdvancedPlayerSettings(Context context) {
        if (context == null) return;
        openSection(context, CinemaPlayerPreferences.PLAYBACK);
    }

    static void openSection(Context context, String section) {
        Intent intent = new Intent(context, VideoSettingsActivity.class)
                .putExtra(CinemaPlayerPreferences.SECTION, section)
                .putExtra(CinemaPlayerGlass.EXTRA_PLAYER_SIDEBAR, CinemaPlayerGlass.player(context) != null);
        if (CinemaPlayerPreferences.CLASSIC.equals(section) && context instanceof android.app.Activity activity) {
            activity.startActivityForResult(intent, CLASSIC_REQUEST);
        } else {
            context.startActivity(intent);
        }
    }

    /** Opens legacy custom video lists screen. */
    public static void openLegacyCustomVideoLists(Context context) {
        if (context == null) return;
        context.startActivity(new Intent(context, VideosByListActivity.class));
    }
}
