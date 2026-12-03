package com.archos.mediacenter.video.leanback.settings;

import com.archos.mediacenter.video.leanback.cinema.CinemaPreferenceCards;
import android.content.SharedPreferences;
import android.os.Bundle;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.leanback.preference.LeanbackPreferenceFragmentCompat;
import androidx.leanback.preference.LeanbackSettingsFragmentCompat;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.leanback.cinema.CinemaSettingsActivity;
import com.archos.mediacenter.video.utils.ThemeManager;
import com.archos.mediacenter.video.utils.VideoPreferencesCommon;

public class VideoSettingsMoreLeanbackFragment extends LeanbackSettingsFragmentCompat {

    private SharedPreferences.OnSharedPreferenceChangeListener mThemeChangeListener;

    @Override
    public void onPreferenceStartInitialScreen() {
        startPreferenceFragment(new PrefsFragment());
    }

    @Override
    public boolean onPreferenceStartFragment(PreferenceFragmentCompat caller, Preference pref) {
        return false;
    }

    @Override
    public boolean onPreferenceStartScreen(PreferenceFragmentCompat caller, PreferenceScreen pref) {
        final PrefsFragment f = new PrefsFragment();
        final Bundle args = new Bundle(1);
        args.putString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, pref.getKey());
        f.setArguments(args);
        startPreferenceFragment(f);
        return true;
    }

    @Override
    public void onViewCreated(android.view.View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        CinemaPreferenceCards.watchFocus(view);

        // Note: Don't apply window theme for leanback preferences
        // The activity uses MyLeanbackTheme.Preferences which has translucent window
        // Applying a background would break the overlay appearance

        // Set up theme change listener to recreate activity when theme changes
        mThemeChangeListener = (sharedPreferences, key) -> {
            if (key.equals(VideoPreferencesCommon.KEY_APP_THEME)) {
                requireActivity().recreate();
            }
        };
        PreferenceManager.getDefaultSharedPreferences(requireContext())
                .registerOnSharedPreferenceChangeListener(mThemeChangeListener);
    }

    @Override
    public void onDestroyView() {
        // Unregister theme change listener
        if (mThemeChangeListener != null) {
            PreferenceManager.getDefaultSharedPreferences(requireContext())
                    .unregisterOnSharedPreferenceChangeListener(mThemeChangeListener);
        }
        super.onDestroyView();
    }

    public static class PrefsFragment extends LeanbackPreferenceFragmentCompat {

        @Override
        protected androidx.recyclerview.widget.RecyclerView.Adapter onCreateAdapter(androidx.preference.PreferenceScreen screen) {
            return new CinemaPreferenceCards(screen);
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            addPreferencesFromResource(R.xml.preferences_more_leanback);
            for (String key : new String[]{"open_playback_settings", "open_library_settings"}) {
                Preference destination = findPreference(key);
                destination.setIntent(CinemaSettingsActivity.sectionIntent(requireContext(), "open_playback_settings".equals(key)));
            }
        }

        @Override
        public void onViewCreated(android.view.View view, Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);
            CinemaPreferenceCards.styleScreen(view, getListView());
        }
    }
}