package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;

import com.archos.mediacenter.video.R;

/**
 * Quarantine scope for legacy XML preferences.
 *
 * <p>All Nova categories stay hidden while preserving stored {@code SharedPreferences} keys.
 * Only {@code preferences_category_video} can open when the user explicitly switches the engine
 * from {@code Media3} to {@code AVOS}.
 */
public final class CinemaPlayerPreferences {
    public static final String SECTION = "cinema.legacy.section";
    public static final String PLAYBACK = "playback";
    static final String LIBRARY = "library";
    static final String SUBTITLES = "subtitles";
    static final String CLASSIC = "classic";
    static final String COMPONENTS = "components";

    private static final String[] HIDDEN_AVOS_DUPLICATES = {
            "display_resume_box",
            "favAudioLang",
            "allow_3rd_party_player",
            "enable_cutout_mode_short_edges",
            "enable_cutout_both_sidesx",
            "activate_tv_switch",
            "disable_downmix"
    };

    private CinemaPlayerPreferences() {}

    public static boolean forwardUnscoped(Activity activity) {
        String section = activity.getIntent().getStringExtra(SECTION);
        if (PLAYBACK.equals(section) && !CinemaEngineBoundary.usesMedia3(activity)) {
            return false;
        }
        Intent target = PLAYBACK.equals(section) || SUBTITLES.equals(section)
                ? CinemaSettingsActivity.sectionIntent(activity, true)
                : LIBRARY.equals(section)
                        ? CinemaSettingsActivity.sectionIntent(activity, false)
                        : CinemaSettingsActivity.rootIntent(activity);
        activity.startActivity(target.addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT));
        activity.finish();
        return true;
    }

    public static void applyScope(PreferenceFragmentCompat fragment) {
        Context context = fragment.requireContext();
        String section = fragment.requireActivity().getIntent().getStringExtra(SECTION);
        boolean avosPlayback = PLAYBACK.equals(section) && !CinemaEngineBoundary.usesMedia3(context);
        PreferenceGroup root = fragment.getPreferenceScreen();
        if (avosPlayback) {
            root.setTitle(R.string.cinema_advanced_video_and_audio_settings);
        }
        for (int index = 0; index < root.getPreferenceCount(); index++) {
            Preference category = root.getPreference(index);
            category.setVisible(avosPlayback && "preferences_category_video".equals(category.getKey()));
        }
        for (String key : HIDDEN_AVOS_DUPLICATES) {
            Preference pref = fragment.findPreference(key);
            if (pref != null) pref.setVisible(false);
        }
    }
}
