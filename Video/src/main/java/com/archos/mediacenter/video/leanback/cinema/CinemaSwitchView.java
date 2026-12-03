package com.archos.mediacenter.video.leanback.cinema;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Checkable;

import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

/** A single D-pad stop belongs to the row. The widget also binds directly to CheckBoxPreference. */
public final class CinemaSwitchView extends View implements Checkable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tick = new Path();
    private boolean checked;
    private float position;
    private ValueAnimator slide;

    public CinemaSwitchView(Context context) { this(context, null); }

    public CinemaSwitchView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setFocusable(false);
        setClickable(false);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        tick.moveTo(-4, 0);
        tick.lineTo(-1, 3);
        tick.lineTo(4, -3);
        snapTo(false);
    }

    @Override protected void onMeasure(int width, int height) {
        setMeasuredDimension(resolveSize(CinemaUi.dp(getContext(), 48), width),
                resolveSize(CinemaUi.dp(getContext(), 26), height));
    }

    @Override public boolean isChecked() { return checked; }
    @Override public void toggle() { setChecked(!checked); }

    private void describe(boolean value) {
        String state = value ? CinemaUi.label(getContext(), "مفعّل", "Enabled")
                : CinemaUi.label(getContext(), "غير مفعّل", "Disabled");
        setContentDescription(state);
        if (getParent() instanceof View row && row.isFocusable()) {
            ViewCompat.setStateDescription(row, state);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        describe(checked);
    }

    void snapTo(boolean value) {
        if (slide != null) slide.cancel();
        checked = value;
        position = value ? 1f : 0f;
        describe(value);
        invalidate();
    }

    @Override public void setChecked(boolean value) {
        if (checked == value) return;
        if (!isAttachedToWindow() || !isShown() || !PlayerActionButton.motion(getContext())) {
            snapTo(value);
            return;
        }
        if (slide != null) slide.cancel();
        checked = value;
        describe(value);
        slide = ValueAnimator.ofFloat(position, checked ? 1f : 0f);
        slide.setDuration(180);
        slide.setInterpolator(new FastOutSlowInInterpolator());
        slide.addUpdateListener(a -> { position = (float) a.getAnimatedValue(); invalidate(); });
        slide.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) { slide = null; }
        });
        slide.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.scale(getWidth() / 48f, getHeight() / 26f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ColorUtils.blendARGB(CinemaSettingsStyle.SWITCH_EDGE, CinemaSettingsStyle.GOLD, position));
        canvas.drawRoundRect(0, 0, 48, 26, 13, 13, paint);
        paint.setColor(ColorUtils.blendARGB(CinemaSettingsStyle.SWITCH_OFF, CinemaSettingsStyle.SWITCH_ON, position));
        canvas.drawRoundRect(1, 1, 47, 25, 12, 12, paint);
        float travel = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? 1f - position : position;
        canvas.translate(13 + 22 * travel, 13);
        paint.setColor(ColorUtils.blendARGB(CinemaSettingsStyle.SILVER, CinemaSettingsStyle.TITLE, position));
        canvas.drawCircle(0, 0, 10, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        paint.setColor(CinemaSettingsStyle.CANVAS);
        paint.setAlpha(Math.round(255 * position));
        canvas.drawPath(tick, paint);
        canvas.restore();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Switch");
        info.setCheckable(true);
        info.setChecked(checked);
    }

    @Override protected void onDetachedFromWindow() {
        snapTo(checked);
        super.onDetachedFromWindow();
    }
}
