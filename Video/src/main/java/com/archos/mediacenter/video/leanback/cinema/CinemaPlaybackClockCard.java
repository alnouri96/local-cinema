package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.archos.mediacenter.video.R;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/** Wall-clock time and a finish estimate for the visible Media3 pause display. */
final class CinemaPlaybackClockCard {
    static final int MAX_WIDTH_DP = 152;
    private final LinearLayout card;
    private final TextView current;
    private final TextView finish;
    private final boolean arabic;
    private final SimpleDateFormat time = new SimpleDateFormat("h:mm", Locale.US);
    private final Runnable tick = this::render;
    private long remainingMs;
    private float speed = 1f;
    private boolean live;

    CinemaPlaybackClockCard(FrameLayout root) {
        Context context = root.getContext();
        arabic = CinemaUi.arabic(context);
        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(arabic ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        card.setBackgroundResource(R.drawable.cinema_subtitle_hub_glass);
        current = CinemaUi.text(context, 16, true);
        current.setTextColor(CinemaSettingsStyle.GLOW);
        finish = CinemaUi.text(context, 13, false);
        for (TextView line : new TextView[]{current, finish}) {
            line.setGravity(Gravity.RIGHT);
            line.setTextDirection(arabic ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
            line.setMaxWidth(CinemaUi.dp(context, MAX_WIDTH_DP - 24));
            card.addView(line);
        }
        var position = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        position.topMargin = CinemaUi.dp(context, 16);
        position.rightMargin = CinemaUi.dp(context, 20);
        card.setVisibility(View.GONE);
        root.addView(card, position);
    }

    void update(long remainingMs, float speed, boolean live) {
        this.remainingMs = remainingMs;
        this.speed = speed;
        this.live = live;
        if (card.getVisibility() == View.VISIBLE) render();
    }

    boolean isVisible() {
        return card.getVisibility() == View.VISIBLE;
    }

    void setVisible(boolean visible) {
        card.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) render();
        else card.removeCallbacks(tick);
    }

    private void render() {
        card.removeCallbacks(tick);
        long now = System.currentTimeMillis();
        time.setTimeZone(TimeZone.getDefault());
        setText(current, format(now));
        finish.setVisibility(live ? View.GONE : View.VISIBLE);
        if (!live) {
            String estimate = remainingMs < 0 ? "—" : format(now + (long) (remainingMs / (double) speed));
            setText(finish, card.getContext().getString(R.string.cinema_clock_ends, estimate));
        }
        card.postDelayed(tick, 1_000 - now % 1_000);
    }

    private String format(long millis) {
        time.getCalendar().setTimeInMillis(millis);
        String period = time.getCalendar().get(Calendar.AM_PM) == Calendar.AM
                ? (arabic ? "ص" : "AM") : (arabic ? "م" : "PM");
        return "\u2066" + time.format(new java.util.Date(millis)) + "\u2069 " + period;
    }

    private static void setText(TextView view, String value) {
        if (!TextUtils.equals(view.getText(), value)) view.setText(value);
    }
}
