package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import java.util.function.Consumer;

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.*;

/** Persistent TV overlay durations. The last pause-only step means until playback resumes. */
public enum CinemaHudTimeout {
    MAIN("cinema_controls_seconds", "مدة إخفاء شريط المشغّل الرئيسي", "Player controls timeout", 30),
    PAUSE("cinema_pause_hud_seconds", "مدة إخفاء شريط الإيقاف المؤقت", "Pause display timeout", 31);

    private final String key, ar, en;
    private final int max;

    CinemaHudTimeout(String key, String ar, String en, int max) {
        this.key = key;
        this.ar = ar;
        this.en = en;
        this.max = max;
    }

    private int seconds(Context c) {
        return Math.max(1, Math.min(max, PreferenceManager.getDefaultSharedPreferences(c).getInt(key, 3)));
    }

    public int milliseconds(Context c) {
        int value = seconds(c);
        return value == 31 ? 0 : value * 1000;
    }

    private String valueText(Context c, int value) {
        if (value == 31) return label(c, "طوال فترة الإيقاف", "While paused");
        return value + label(c, " ث", " s");
    }

    void addRow(Context c, LinearLayout rows, boolean media3, Consumer<CinemaHudTimeout> changed) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setFocusable(true);
        card.setBackground(TvSettingsRow.focusBackground(c));
        int pad = dp(c, 12);
        card.setPadding(pad, pad, pad, pad);
        String title = media3 ? c.getString(this == MAIN
                ? com.archos.mediacenter.video.R.string.cinema_controls_timeout
                : com.archos.mediacenter.video.R.string.cinema_pause_hud_timeout) : label(c, ar, en);
        TextView heading = text(c, 16, true);
        heading.setText(title);
        card.addView(heading);
        LinearLayout line = new LinearLayout(c);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.addView(line);
        TextView minus = step(c, line, "−");
        LinearLayout middle = new LinearLayout(c);
        middle.setOrientation(LinearLayout.VERTICAL);
        line.addView(middle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = text(c, 14, true);
        value.setGravity(Gravity.CENTER);
        middle.addView(value);
        SeekBar bar = new SeekBar(c);
        bar.setFocusable(false);
        bar.setMax(max - 1);
        bar.setProgress(seconds(c) - 1);
        bar.setProgressTintList(null);
        android.graphics.drawable.ClipDrawable fill = new android.graphics.drawable.ClipDrawable(
                new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[]{CinemaSettingsStyle.GOLD, CinemaSettingsStyle.POLISHED}),
                Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable track = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{rounded(CinemaSettingsStyle.EDGE, dp(c, 3), 0), fill});
        track.setId(1, android.R.id.progress);
        bar.setProgressDrawable(track);
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(CinemaSettingsStyle.GLOW));
        middle.addView(bar);
        TextView plus = step(c, line, "+");
        Runnable render = () -> {
            String current = valueText(c, bar.getProgress() + 1);
            value.setText(current);
            card.setContentDescription(title + " · " + current);
        };
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar v) {}
            public void onStopTrackingTouch(SeekBar v) {}
            public void onProgressChanged(SeekBar v, int progress, boolean user) {
                PreferenceManager.getDefaultSharedPreferences(c).edit().putInt(key, progress + 1).apply();
                render.run();
                changed.accept(CinemaHudTimeout.this);
            }
        });
        minus.setOnClickListener(v -> bar.incrementProgressBy(-1));
        plus.setOnClickListener(v -> bar.incrementProgressBy(1));
        card.setOnKeyListener((v, code, event) -> {
            if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN)
                bar.incrementProgressBy(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
            return true;
        });
        render.run();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(c, 8);
        rows.addView(card, lp);
    }

    private static TextView step(Context c, LinearLayout line, String symbol) {
        TextView button = text(c, 21, true);
        button.setText(symbol);
        button.setGravity(Gravity.CENTER);
        button.setTextColor(CinemaSettingsStyle.GLOW);
        button.setFocusable(false);
        line.addView(button, new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
        return button;
    }
}
