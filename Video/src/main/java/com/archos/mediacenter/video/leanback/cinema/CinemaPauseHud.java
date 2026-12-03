package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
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

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.*;

/** The title and timeline have a lifetime independent of the focusable transport controls. */
public final class CinemaPauseHud {
    private final TextView title, time;
    private final LinearLayout panel;
    private final ProgressBar progress;
    private boolean paused;
    private final Runnable timeout = this::hide;

    public CinemaPauseHud(ViewGroup root) {
        Context c = root.getContext();
        title = text(c, 16, false);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setShadowLayer(3f, 1f, 1f, android.graphics.Color.BLACK);
        attach(root, title, true);
        panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        panel.setPadding(dp(c, 16), dp(c, 6), dp(c, 16), dp(c, 6));
        panel.setBackgroundResource(com.archos.mediacenter.video.R.drawable.cinema_subtitle_hub_glass);
        time = text(c, 14, true);
        time.setGravity(Gravity.CENTER);
        panel.addView(time);
        progress = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(CinemaSettingsStyle.GLOW));
        panel.addView(progress, new LinearLayout.LayoutParams(-1, dp(c, 8)));
        attach(root, panel, false);
        hide();
    }

    private static void attach(ViewGroup root, View child, boolean top) {
        Context c = root.getContext();
        int width = Math.min(dp(c, top ? 640 : 420), c.getResources().getDisplayMetrics().widthPixels * 3 / 4);
        int margin = dp(c, top ? 12 : 2);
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
        time.setText(duration > 0 ? elapsed + " / " + DateUtils.formatElapsedTime(duration / 1000L) : elapsed);
    }

    public void rearm() {
        panel.removeCallbacks(timeout);
        if (!paused) return;
        title.setVisibility(View.VISIBLE);
        panel.setVisibility(View.VISIBLE);
        int ms = CinemaHudTimeout.PAUSE.milliseconds(panel.getContext());
        if (ms > 0) panel.postDelayed(timeout, ms);
    }

    public void hide() {
        title.setVisibility(View.GONE);
        panel.setVisibility(View.GONE);
    }

    // Both timelines occupy the same bottom lane. Reserve it even while the HUD is hidden.
    public static int toolbarBottomMargin(Context c) {
        TextView sample = text(c, 14, true);
        return (int) Math.ceil(sample.getPaint().getFontSpacing()) + dp(c, 32);
    }

    public View timeline() { return panel; }
}
