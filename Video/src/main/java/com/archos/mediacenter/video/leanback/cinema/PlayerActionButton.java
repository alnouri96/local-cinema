package com.archos.mediacenter.video.leanback.cinema;

import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.archos.mediacenter.video.R;

/** Compact D-pad action shared by both players and the playback preferences dialog. */
public final class PlayerActionButton extends LinearLayout {
    static final PathInterpolator EASE = new PathInterpolator(.4f, 0, .2f, 1);
    private final TextView label;
    private final ImageView icon;
    private final ImageView status;
    private int iconId;
    private Boolean checked;

    public PlayerActionButton(Context c, int image, String title, Runnable action) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(true);
        setClickable(true);
        setPaddingRelative(dp(8), dp(5), dp(8), dp(5));
        setMinimumHeight(dp(36));
        setBackground(TvSettingsRow.focusBackground(c, 9));
        icon = new ImageView(c);
        addView(icon, new LayoutParams(dp(18), dp(18)));
        setIcon(image);
        label = CinemaUi.text(c, 13, false);
        label.setTextColor(CinemaSettingsStyle.TITLE);
        label.setMaxLines(2);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LayoutParams textParams = new LayoutParams(0, -2, 1f);
        textParams.setMarginStart(dp(5));
        addView(label, textParams);
        status = new ImageView(c);
        status.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        status.setVisibility(GONE);
        LayoutParams badge = new LayoutParams(dp(15), dp(15));
        badge.setMarginStart(dp(4));
        addView(status, badge);
        setText(title);
        setOnClickListener(v -> action.run());
    }

    private int dp(int n) { return CinemaUi.dp(getContext(), n); }

    static boolean motion(Context c) {
        return Build.VERSION.SDK_INT >= 26 ? ValueAnimator.areAnimatorsEnabled()
                : Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0;
    }

    public void setIcon(int image) {
        if (iconId == image) return;
        iconId = image;
        icon.setImageResource(image);
        icon.setColorFilter(CinemaSettingsStyle.accent(image));
    }

    public void setText(String title) {
        label.setText(title);
        describe();
    }

    private void describe() {
        String state = checked == null ? "" : ", " + CinemaUi.label(getContext(),
                checked ? "مفعّل" : "غير مفعّل", checked ? "On" : "Off");
        setContentDescription(label.getText().toString() + state);
    }

    public void setAvailable(boolean available) {
        setEnabled(available);
        setFocusable(available);
        setAlpha(available ? 1f : .5f);
    }

    public void setChecked(boolean value) {
        if (checked != null && checked == value) return;
        checked = value;
        status.setImageResource(value ? R.drawable.ic_ui_check : R.drawable.ic_ui_x);
        status.setColorFilter(value ? CinemaSettingsStyle.CANVAS : CinemaSettingsStyle.BRIGHT_SILVER);
        status.setBackground(TvSettingsRow.shape(getContext(),
                value ? CinemaSettingsStyle.GOLD : CinemaSettingsStyle.RAISED,
                value ? CinemaSettingsStyle.GLOW : CinemaSettingsStyle.SILVER, 1, 8));
        status.setVisibility(VISIBLE);
        describe();
    }
}
