package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;

import java.util.function.IntSupplier;

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.*;

/** The title and timeline have a lifetime independent of the focusable transport controls. */
public final class CinemaPauseHud {
    static final int MEDIA3_BOTTOM_LIFT_DP = 15;
    private final TextView title, time;
    private final LinearLayout panel;
    private final ProgressBar progress;
    private boolean paused;
    private final Runnable timeout = this::hide;
    private final CinemaPlaybackClockCard clock;
    private final TextView remaining, delta;
    private final IntSupplier seekPosition;
    private int duration;
    private boolean live;
    private float speed = 1f;
    private final Runnable seekTick = this::refreshSeek;
    private final Runnable seekTimeout = this::clearSeek;

    public CinemaPauseHud(ViewGroup root) {
        this(root, null, null);
    }

    CinemaPauseHud(ViewGroup root, CinemaPlaybackClockCard clock, IntSupplier seekPosition) {
        this.clock = clock;
        this.seekPosition = seekPosition;
        Context c = root.getContext();
        title = text(c, 16, false);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setShadowLayer(3f, 1f, 1f, android.graphics.Color.BLACK);
        attach(root, title, true, clock != null);
        panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        panel.setPadding(dp(c, 16), dp(c, 6), dp(c, 16), dp(c, 6));
        panel.setBackgroundResource(com.archos.mediacenter.video.R.drawable.cinema_subtitle_hub_glass);
        LinearLayout center = panel;
        if (clock != null) {
            panel.setOrientation(LinearLayout.HORIZONTAL);
            panel.setGravity(Gravity.CENTER_VERTICAL);
            remaining = timeLabel(c);
            panel.addView(remaining, new LinearLayout.LayoutParams(dp(c, 90), -2));
            center = new LinearLayout(c);
            center.setOrientation(LinearLayout.VERTICAL);
            panel.addView(center, new LinearLayout.LayoutParams(0, -2, 1));
            delta = timeLabel(c);
            delta.setTextColor(CinemaSettingsStyle.GLOW);
            delta.setBackground(rounded(0x26FBBF24, dp(c, 9), 0x55FBBF24));
            delta.setPadding(0, dp(c, 3), 0, dp(c, 3));
            var badge = new LinearLayout.LayoutParams(dp(c, 76), -2);
            badge.setMarginStart(dp(c, 14));
            panel.addView(delta, badge);
        } else {
            remaining = null;
            delta = null;
        }
        time = clock != null ? timeLabel(c) : text(c, 14, true);
        time.setGravity(Gravity.CENTER);
        center.addView(time, new LinearLayout.LayoutParams(-1, -2));
        progress = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(CinemaSettingsStyle.GLOW));
        center.addView(progress, new LinearLayout.LayoutParams(-1, dp(c, 8)));
        attach(root, panel, false, clock != null);
        hide();
    }

    private static TextView timeLabel(Context context) {
        TextView label = text(context, 14, true);
        label.setGravity(Gravity.CENTER);
        label.setTextDirection(View.TEXT_DIRECTION_LTR);
        label.setSingleLine();
        return label;
    }

    private static void attach(ViewGroup root, View child, boolean top, boolean media3) {
        Context c = root.getContext();
        int screenWidth = c.getResources().getDisplayMetrics().widthPixels;
        int available = screenWidth * 3 / 4;
        if (top && media3) {
            available = Math.min(available, Math.max(dp(c, 80),
                    screenWidth - 2 * dp(c, CinemaPlaybackClockCard.MAX_WIDTH_DP + 24)));
        }
        int width = Math.min(dp(c, top ? 640 : media3 ? 500 : 420), available);
        int margin = dp(c, top ? 12 : (media3 ? 2 + MEDIA3_BOTTOM_LIFT_DP : 2));
        if (root instanceof FrameLayout frame) {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, -2,
                    Gravity.CENTER_HORIZONTAL | (top ? Gravity.TOP : Gravity.BOTTOM));
            if (top) lp.topMargin = margin; else lp.bottomMargin = margin;
            frame.addView(child, lp);
        } else {
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(width, -2);
            lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
            lp.addRule(top ? RelativeLayout.ALIGN_PARENT_TOP : RelativeLayout.ALIGN_PARENT_BOTTOM);
            if (top) lp.topMargin = margin; else lp.bottomMargin = margin;
            root.addView(child, lp);
        }
    }

    public void state(boolean nowPaused, String name, int position, int duration) {
        if (!nowPaused) {
            paused = false;
            panel.removeCallbacks(timeout);
            hide();
            return;
        }
        title.setText(name);
        update(position, duration);
        if (!paused) {
            paused = true;
            rearm();
        }
    }

    public void update(int position, int duration) {
        int pos = Math.max(0, position);
        progress.setVisibility(duration > 0 ? View.VISIBLE : View.GONE);
        progress.setMax(Math.max(1, duration));
        progress.setProgress(pos);
        String elapsed = DateUtils.formatElapsedTime(pos / 1000L);
        String total = duration > 0 ? " / " + DateUtils.formatElapsedTime(duration / 1000L)
                : clock != null && !live ? " / —" : "";
        time.setText(elapsed + total);
    }

    void state(boolean nowPaused, String name, int position, int duration, boolean live, float speed) {
        this.duration = duration;
        this.live = live;
        this.speed = speed;
        if (!nowPaused && paused) {
            paused = false;
            hide();
            return;
        }
        if (live && isSeeking()) clearSeek();
        if (!nowPaused && !isSeeking()) return;
        renderTimeline(position);
        if (nowPaused && !paused) {
            paused = true;
            title.setText(name);
            rearm();
        }
    }

    void showSeek(int position, int deltaMs) {
        if (live) return;
        int seconds = Math.round(Math.abs(deltaMs) / 1_000f);
        boolean minutes = seconds >= 60 && seconds % 60 == 0;
        String unit = minutes ? label(panel.getContext(), "د", "m") : label(panel.getContext(), "ث", "s");
        delta.setText((deltaMs < 0 ? "-" : "+") + (minutes ? seconds / 60 : seconds) + unit);
        delta.setVisibility(View.VISIBLE);
        if (paused) rearm();
        panel.setVisibility(View.VISIBLE);
        renderTimeline(position);
        panel.removeCallbacks(seekTick);
        panel.postDelayed(seekTick, 250);
        panel.removeCallbacks(seekTimeout);
        panel.postDelayed(seekTimeout, CinemaHudTimeout.MAIN.milliseconds(panel.getContext()));
    }

    boolean dismissSeek() {
        if (!isSeeking()) return false;
        clearSeek();
        return true;
    }

    private boolean isSeeking() {
        return delta.getVisibility() == View.VISIBLE;
    }

    private void refreshSeek() {
        renderTimeline(seekPosition.getAsInt());
        panel.postDelayed(seekTick, 250);
    }

    private void clearSeek() {
        panel.removeCallbacks(seekTick);
        panel.removeCallbacks(seekTimeout);
        delta.setVisibility(View.INVISIBLE);
        if (!paused) panel.setVisibility(View.GONE);
    }

    private void renderTimeline(int position) {
        int pos = duration > 0 ? Math.min(position, duration) : position;
        long remainingMs = duration > 0 ? duration - pos : -1;
        update(pos, duration);
        remaining.setVisibility(live ? View.INVISIBLE : View.VISIBLE);
        remaining.setText(remainingMs < 0 ? "—" : "-" + DateUtils.formatElapsedTime(remainingMs / 1_000));
        clock.update(remainingMs, speed, live);
    }

    public void rearm() {
        panel.removeCallbacks(timeout);
        if (!paused) return;
        title.setVisibility(View.VISIBLE);
        panel.setVisibility(View.VISIBLE);
        if (clock != null) clock.setVisible(true);
        int ms = CinemaHudTimeout.PAUSE.milliseconds(panel.getContext());
        if (ms > 0) panel.postDelayed(timeout, ms);
    }

    public boolean isVisible() {
        return title.getVisibility() == View.VISIBLE
                || panel.getVisibility() == View.VISIBLE
                || (delta != null && delta.getVisibility() == View.VISIBLE)
                || (clock != null && clock.isVisible());
    }

    public void hide() {
        panel.removeCallbacks(timeout);
        if (clock != null) {
            clearSeek();
            clock.setVisible(false);
        }
        title.setVisibility(View.GONE);
        panel.setVisibility(View.GONE);
    }

    // Both timelines occupy the same bottom lane. Reserve it even while the HUD is hidden.
    public static int toolbarBottomMargin(Context c) {
        TextView sample = text(c, 14, true);
        return (int) Math.ceil(sample.getPaint().getFontSpacing()) + dp(c, 32);
    }

    static int media3ToolbarBottomMargin(Context c) {
        return toolbarBottomMargin(c) + dp(c, MEDIA3_BOTTOM_LIFT_DP);
    }

    public View timeline() { return panel; }
}
