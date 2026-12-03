package com.archos.mediacenter.video.leanback.cinema;

import android.animation.ValueAnimator;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.LinearInterpolator;
import android.widget.AbsListView;

/** Paints the active control through its overlay without replacing its foreground or focus listener. */
final class FocusGlowHelper extends Drawable implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnGlobalFocusChangeListener, ViewTreeObserver.OnWindowFocusChangeListener,
        ViewTreeObserver.OnPreDrawListener {
    private final View root;
    private final float defaultCorner;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix rotation = new Matrix();
    private final SweepGradient beam = new SweepGradient(0, 0,
            new int[]{0x00fbbf24, 0xe6fde68a, 0xfffffbeb, 0xe6fde68a, 0x00fbbf24},
            new float[]{0, .15f, .21f, .27f, .42f});
    private final ContentObserver motionChanges = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { updateMotion(); }
    };
    private boolean trackingLayout;
    private View target;
    private ValueAnimator animator;
    private float angle;
    private boolean defaultFocusHighlight;
    private final float density;

    static void watch(View root) {
        watch(root, false);
    }

    static void watchHome(View root) {
        watch(root, true);
    }

    private static void watch(View root, boolean posters) {
        FocusGlowHelper glow = new FocusGlowHelper(root, posters);
        root.addOnAttachStateChangeListener(glow);
        if (root.isAttachedToWindow()) glow.onViewAttachedToWindow(root);
    }

    private FocusGlowHelper(View root, boolean posters) {
        this.root = root;
        density = root.getResources().getDisplayMetrics().density;
        defaultCorner = (posters ? 8 : 14) * density;
        paint.setStyle(Paint.Style.STROKE);
    }

    @Override public void onViewAttachedToWindow(View v) {
        ViewTreeObserver tree = root.getViewTreeObserver();
        tree.addOnGlobalFocusChangeListener(this);
        tree.addOnWindowFocusChangeListener(this);
        sync();
    }

    @Override public void onViewDetachedFromWindow(View v) {
        ViewTreeObserver tree = root.getViewTreeObserver();
        if (tree.isAlive()) {
            tree.removeOnGlobalFocusChangeListener(this);
            tree.removeOnWindowFocusChangeListener(this);
            if (trackingLayout) tree.removeOnPreDrawListener(this);
        }
        trackingLayout = false;
        clear();
    }

    @Override public void onGlobalFocusChanged(View oldFocus, View newFocus) { sync(); }
    @Override public void onWindowFocusChanged(boolean focused) { if (focused) sync(); else { trackLayout(false); clear(); } }
    @Override public boolean onPreDraw() { sync(); return true; }

    private void trackLayout(boolean active) {
        if (trackingLayout == active) return;
        trackingLayout = active;
        if (active) root.getViewTreeObserver().addOnPreDrawListener(this);
        else root.getViewTreeObserver().removeOnPreDrawListener(this);
    }

    private void sync() {
        View next = root.hasWindowFocus() && root.getWindowVisibility() == View.VISIBLE && root.isShown()
                ? root.findFocus() : null;
        trackLayout(next != null);
        // A ListView owns D-pad focus while its selected adapter child is the visible target.
        if (next instanceof AbsListView list) next = list.getSelectedView();
        if (next == root && !root.isClickable()) next = null;
        if (next != null && (!next.isShown() || !next.isEnabled())) next = null;
        if (next != target) {
            clear();
            target = next;
            if (target != null) {
                if (Build.VERSION.SDK_INT >= 26) {
                    defaultFocusHighlight = target.getDefaultFocusHighlightEnabled();
                    target.setDefaultFocusHighlightEnabled(false);
                }
                target.getOverlay().add(this);
                root.getContext().getContentResolver().registerContentObserver(
                        Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, motionChanges);
                updateMotion();
            }
        }
        if (target != null) setBounds(0, 0, target.getWidth(), target.getHeight());
    }

    private void clear() {
        if (target == null) return;
        stopMotion();
        root.getContext().getContentResolver().unregisterContentObserver(motionChanges);
        target.getOverlay().remove(this);
        if (Build.VERSION.SDK_INT >= 26) target.setDefaultFocusHighlightEnabled(defaultFocusHighlight);
        target = null;
    }

    private void stopMotion() {
        if (animator == null) return;
        animator.cancel();
        animator.removeAllUpdateListeners();
        animator = null;
    }

    private void updateMotion() {
        if (target == null) return;
        stopMotion();
        angle = 0;
        invalidateSelf();
        if (!PlayerActionButton.motion(root.getContext())) return;
        animator = ValueAnimator.ofFloat(0f, 360f);
        animator.setDuration(2400);
        animator.setInterpolator(new LinearInterpolator());
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.addUpdateListener(frame -> {
            angle = (float) frame.getAnimatedValue();
            invalidateSelf();
        });
        animator.start();
    }

    @Override public void draw(Canvas canvas) {
        if (target == null) return;
        Rect bounds = getBounds();
        float inset = density;
        if (bounds.width() <= 2 * inset || bounds.height() <= 2 * inset) return;
        Drawable background = target.getBackground();
        float corner = defaultCorner;
        Drawable current = background == null ? null : background.getCurrent();
        if (Build.VERSION.SDK_INT >= 24 && current instanceof GradientDrawable shape) corner = shape.getCornerRadius();
        else if (current instanceof CinemaSettingsStyle.Surface surface) corner = surface.radius;
        float radius = Math.max(0, Math.min(corner, Math.min(bounds.width(), bounds.height()) / 2f) - inset);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x12f59e0b);
        canvas.drawRoundRect(inset, inset, bounds.width() - inset, bounds.height() - inset, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * inset);
        paint.setColor(0x88f59e0b);
        canvas.drawRoundRect(inset, inset, bounds.width() - inset, bounds.height() - inset, radius, radius, paint);
        rotation.setRotate(angle);
        // Scale the sweep to the card aspect ratio so the highlight travels along its long edges.
        rotation.postScale(bounds.width(), bounds.height());
        rotation.postTranslate(bounds.exactCenterX(), bounds.exactCenterY());
        beam.setLocalMatrix(rotation);
        paint.setColor(android.graphics.Color.WHITE);
        paint.setShader(beam);
        paint.setStrokeWidth(2 * inset);
        canvas.drawRoundRect(inset, inset, bounds.width()-inset, bounds.height()-inset, radius, radius, paint);
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
