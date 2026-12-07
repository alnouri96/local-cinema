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

import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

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
        int dir = CinemaUi.arabic(c) ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(true);
        setClickable(true);
        setMinimumHeight(dp(36));
        setBackground(TvSettingsRow.focusBackground(c, 9));
        icon = new ImageView(c);
        addView(icon, new LayoutParams(dp(18), dp(18)));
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
        setLayoutDirection(dir);
        setPaddingRelative(dp(8), dp(5), dp(8), dp(5));
        icon.setLayoutDirection(dir);
        setIcon(image);
        setText(title);
        syncIconDirection(dir);
        setOnClickListener(v -> action.run());
    }

    private int dp(int n) { return CinemaUi.dp(getContext(), n); }

    static boolean motion(Context c) {
        return Build.VERSION.SDK_INT >= 26 ? ValueAnimator.areAnimatorsEnabled()
                : Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0;
    }

    private int localeDirection() {
        Context context = getContext();
        return context != null && CinemaUi.arabic(context) ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR;
    }

    private void syncIconDirection(int dir) {
        if (icon == null) return;
        if (icon.getLayoutDirection() != dir) icon.setLayoutDirection(dir);
        var drawable = icon.getDrawable();
        if (drawable != null && DrawableCompat.getLayoutDirection(drawable) != dir) {
            DrawableCompat.setLayoutDirection(drawable, dir);
            icon.invalidate();
        }
    }

    public void syncLocaleDirection() {
        int dir = localeDirection();
        if (getLayoutDirection() != dir) setLayoutDirection(dir);
        syncIconDirection(dir);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncLocaleDirection();
    }

    @Override public void onRtlPropertiesChanged(int layoutDirection) {
        super.onRtlPropertiesChanged(layoutDirection);
        syncIconDirection(localeDirection());
    }

    public void setIcon(int image) {
        if (icon == null) return;
        int dir = localeDirection();
        if (iconId == image && icon.getDrawable() != null
                && DrawableCompat.getLayoutDirection(icon.getDrawable()) == dir) return;
        iconId = image;
        var drawable = ContextCompat.getDrawable(getContext(), image);
        if (drawable != null) {
            drawable = drawable.mutate();
            DrawableCompat.setLayoutDirection(drawable, dir);
            icon.setImageDrawable(drawable);
        } else {
            icon.setImageResource(image);
        }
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
