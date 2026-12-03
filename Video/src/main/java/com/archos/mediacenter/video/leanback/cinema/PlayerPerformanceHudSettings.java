package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;

import androidx.preference.PreferenceManager;

import com.archos.mediacenter.video.R;

public final class PlayerPerformanceHudSettings {
    public static final String ENABLED = "pref_player_perf_hud_enabled";
    public static final String POSITION = "pref_player_perf_hud_position";

    private enum Corner {
        TOP_RIGHT("top_right", R.string.perf_top_right, true, true),
        TOP_LEFT("top_left", R.string.perf_top_left, true, false),
        BOTTOM_RIGHT("bottom_right", R.string.perf_bottom_right, false, true),
        BOTTOM_LEFT("bottom_left", R.string.perf_bottom_left, false, false);

        final String key;
        final int label;
        final boolean top;
        final boolean right;

        Corner(String key, int label, boolean top, boolean right) {
            this.key = key;
            this.label = label;
            this.top = top;
            this.right = right;
        }
    }

    private PlayerPerformanceHudSettings() {}

    private static SharedPreferences prefs(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    public static boolean enabled(Context context) {
        return prefs(context).getBoolean(ENABLED, false);
    }

    static void toggle(Context context) {
        prefs(context).edit().putBoolean(ENABLED, !enabled(context)).apply();
    }

    private static Corner position(Context context) {
        String key = prefs(context).getString(POSITION, Corner.TOP_RIGHT.key);
        for (Corner corner : Corner.values()) if (corner.key.equals(key)) return corner;
        return Corner.TOP_RIGHT;
    }

    static String positionLabel(Context context) {
        return context.getString(position(context).label);
    }

    public static int gravity(Context context, int parentDirection) {
        Corner corner = position(context);
        boolean atEnd = corner.right != (parentDirection == View.LAYOUT_DIRECTION_RTL);
        return (corner.top ? Gravity.TOP : Gravity.BOTTOM) | (atEnd ? Gravity.END : Gravity.START);
    }

    static void choosePosition(Context context, Runnable changed) {
        Corner[] corners = Corner.values();
        String[] labels = new String[corners.length];
        for (Corner corner : corners) labels[corner.ordinal()] = context.getString(corner.label);
        CinemaUi.settingsDialog(context).setTitle(R.string.perf_position)
                .setSingleChoiceItems(labels, position(context).ordinal(), (dialog, index) -> {
                    prefs(context).edit().putString(POSITION, corners[index].key).apply();
                    dialog.dismiss();
                    changed.run();
                }).show();
    }
}
