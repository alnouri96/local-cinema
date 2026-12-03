package com.archos.mediacenter.video.leanback.cinema;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.archos.mediacenter.video.R;

import java.util.Locale;

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.arabic;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.dp;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.text;

/** Top-center subtitle offset control shared by both playback engines. */
public final class CinemaSubtitleTimingOverlay {
    public static final long MIN_DELAY_MS = -60_000L;
    public static final long MAX_DELAY_MS = 60_000L;
    private static final int STEP_MS = 100;
    private static final int FINE_STEP_MS = 1;
    private static final int GOLD = CinemaSettingsStyle.GOLD;
    private static final int SOFT_WHITE = CinemaSettingsStyle.BODY;

    public interface Listener {
        /** Positive offsets delay subtitles. Negative offsets advance them. */
        void onOffsetChanged(long offsetMs);
    }

    /** A short press opens subtitles. Holding Captions opens the offset control. */
    public static final class CaptionsShortcut {
        private boolean openedOffset;

        public boolean handle(KeyEvent event, Runnable openSubtitles, Runnable openOffset) {
            if (event.getKeyCode() != KeyEvent.KEYCODE_CAPTIONS) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    openedOffset = false;
                } else if (!openedOffset) {
                    openedOffset = true;
                    openOffset.run();
                }
            } else if (event.getAction() == KeyEvent.ACTION_UP && !openedOffset && !event.isCanceled()) {
                openSubtitles.run();
            }
            return true;
        }
    }

    private final Activity activity;
    private final LinearLayout panel;
    private final LinearLayout controls;
    private final TextView status;
    private final TextView leftArrow;
    private final TextView rightArrow;
    private final OffsetRail rail;
    private final android.util.SparseLongArray capturedKeys = new android.util.SparseLongArray();
    private final Runnable clearGlow = () -> setArrowGlow(0);
    private Listener listener;
    private long offsetMs;
    private boolean showing;
    private View previousFocus;

    public CinemaSubtitleTimingOverlay(Activity activity, ViewGroup root) {
        this.activity = activity;
        boolean rtl = arabic(activity);
        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        panel.setPadding(dp(activity, 16), dp(activity, 9), dp(activity, 16), dp(activity, 7));
        panel.setBackground(surface(activity.getColor(R.color.cinema_subtitle_glass), 14,
                activity.getColor(R.color.cinema_subtitle_glass_edge)));
        panel.setElevation(dp(activity, 12));
        panel.setVisibility(View.GONE);

        LinearLayout heading = new LinearLayout(activity);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        TextView title = text(activity, 14, true);
        title.setText(rtl ? "إزاحة الترجمة" : "Subtitle offset");
        title.setTextColor(SOFT_WHITE);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        status = text(activity, 13, true);
        status.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-2, -2);
        statusParams.setMarginStart(dp(activity, 12));
        heading.addView(status, statusParams);

        controls = new LinearLayout(activity);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        controls.setFocusable(true);
        controls.setOnClickListener(v -> setOffset(0));
        controls.setContentDescription(rtl
                ? "اليسار للتقديم واليمين للتأخير، أعلى وأسفل لضبط الملي ثانية، موافق للتصفير"
                : "Left to advance, right to delay, Up and Down for single milliseconds, OK to reset");
        panel.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        leftArrow = arrow("<", -STEP_MS);
        controls.addView(leftArrow, new LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 36)));
        rail = new OffsetRail(activity, rtl);
        controls.addView(rail, new LinearLayout.LayoutParams(0, dp(activity, 36), 1f));
        rightArrow = arrow(">", STEP_MS);
        controls.addView(rightArrow, new LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 36)));
        TextView closeHint = text(activity, 10, false);
        closeHint.setText(rtl ? "أعلى وأسفل للضبط بمقدار ١ مللي ثانية · رجوع للإغلاق"
                : "Up or Down to adjust by 1 ms · Back to close");
        closeHint.setTextColor(CinemaSettingsStyle.SILVER);
        closeHint.setGravity(Gravity.END);
        panel.addView(closeHint, new LinearLayout.LayoutParams(-1, -2));

        int width = Math.min(dp(activity, 446),
                activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 24));
        int topMargin = dp(activity, 20);
        if (root instanceof FrameLayout) {
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                    width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            params.topMargin = topMargin;
            root.addView(panel, params);
        } else if (root instanceof RelativeLayout) {
            RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            params.addRule(RelativeLayout.CENTER_HORIZONTAL);
            params.topMargin = topMargin;
            root.addView(panel, params);
        } else {
            root.addView(panel, new ViewGroup.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private TextView arrow(String symbol, int step) {
        TextView arrow = text(activity, 18, true);
        arrow.setText(symbol);
        arrow.setTextColor(SOFT_WHITE);
        arrow.setGravity(Gravity.CENTER);
        arrow.setOnClickListener(v -> adjust(step, false));
        arrow.setFocusable(false);
        return arrow;
    }

    public void show(long initialOffsetMs, Listener listener) {
        if (!showing) previousFocus = activity.getCurrentFocus();
        this.listener = listener;
        offsetMs = clamp(initialOffsetMs);
        showing = true;
        updateStatus();
        rail.moveTo(offsetMs, false);
        setArrowGlow(0);
        panel.setVisibility(View.VISIBLE);
        panel.bringToFront();
        controls.requestFocus();
    }

    public void dismiss() {
        if (!showing) return;
        showing = false;
        panel.removeCallbacks(clearGlow);
        rail.cancelAnimation();
        panel.setVisibility(View.GONE);
        listener = null;
        if (previousFocus != null && previousFocus.isShown()) previousFocus.requestFocus();
        previousFocus = null;
    }

    public boolean isShowing() {
        return showing;
    }

    public boolean handleKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int action = event.getAction();
        int keyIndex = capturedKeys.indexOfKey(code);
        boolean captured = keyIndex >= 0 && capturedKeys.valueAt(keyIndex) == event.getDownTime();
        if (action == KeyEvent.ACTION_UP && captured) {
            capturedKeys.delete(code);
            if (showing && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                setArrowGlow(0);
            }
            return true;
        }
        if (!showing) return captured;

        boolean close = code == KeyEvent.KEYCODE_BACK;
        boolean otherMenu = code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_CAPTIONS
                || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_BUTTON_B;
        boolean direction = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean reset = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean vertical = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN;
        if (!close && !direction && !reset && !vertical && !otherMenu) return false;
        if (action != KeyEvent.ACTION_DOWN) return true;

        capturedKeys.put(code, event.getDownTime());
        if (close && event.getRepeatCount() == 0) dismiss();
        else if (direction) adjust(code == KeyEvent.KEYCODE_DPAD_LEFT ? -STEP_MS : STEP_MS, true);
        else if (vertical) setOffset(offsetMs + (code == KeyEvent.KEYCODE_DPAD_DOWN ? -FINE_STEP_MS : FINE_STEP_MS));
        else if (reset && event.getRepeatCount() == 0) setOffset(0);
        return true;
    }

    private void adjust(int step, boolean heldByRemote) {
        setOffset(offsetMs + step);
        setArrowGlow(step);
        panel.removeCallbacks(clearGlow);
        if (!heldByRemote) panel.postDelayed(clearGlow, 180L);
    }

    private void setOffset(long candidate) {
        long next = clamp(candidate);
        if (next != offsetMs) {
            offsetMs = next;
            updateStatus();
            rail.moveTo(offsetMs, true);
            if (listener != null) listener.onOffsetChanged(offsetMs);
        }
    }

    private void setArrowGlow(int direction) {
        leftArrow.setTextColor(direction < 0 ? GOLD : SOFT_WHITE);
        rightArrow.setTextColor(direction > 0 ? GOLD : SOFT_WHITE);
    }

    private void updateStatus() {
        status.setText(formatOffsetStatus(activity, offsetMs));
        status.setTextColor(offsetMs == 0 ? CinemaSettingsStyle.TITLE : GOLD);
    }

    static String formatOffsetStatus(Context context, long offsetMs) {
        boolean rtl = arabic(context);
        String seconds = String.format(Locale.US, "%.3f", Math.abs(offsetMs) / 1000.0);
        String label = offsetMs > 0 ? (rtl ? "متأخرة بمقدار: " : "Delayed by: ")
                : offsetMs < 0 ? (rtl ? "متقدمة بمقدار: " : "Ahead by: ")
                : (rtl ? "متزامنة: " : "Synced: ");
        return label + "\u2066" + seconds + (rtl ? "\u2069 ث" : "s\u2069");
    }

    private GradientDrawable surface(int fill, int radiusDp, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(activity, radiusDp));
        drawable.setStroke(dp(activity, 1), stroke);
        return drawable;
    }

    public static long clamp(long ms) {
        return Math.max(MIN_DELAY_MS, Math.min(MAX_DELAY_MS, ms));
    }

    private static final class OffsetRail extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String zeroLabel;
        private final float density;
        private final float labelSize;
        private ValueAnimator animation;
        private float fraction;

        OffsetRail(Context context, boolean rtl) {
            super(context);
            zeroLabel = rtl ? "0.000 ث" : "0.000s";
            density = getResources().getDisplayMetrics().density;
            labelSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 9,
                    getResources().getDisplayMetrics());
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void moveTo(long offsetMs, boolean animate) {
            // Spread small timing changes near zero while keeping the full ±60 s range.
            float target = (float) Math.copySign(
                    Math.log1p(Math.abs(offsetMs) / 250d) / Math.log1p(MAX_DELAY_MS / 250d), offsetMs);
            cancelAnimation();
            if (animate) {
                animation = ValueAnimator.ofFloat(fraction, target).setDuration(95L);
                animation.addUpdateListener(value -> {
                    fraction = (float) value.getAnimatedValue();
                    invalidate();
                });
                animation.start();
            } else {
                fraction = target;
                invalidate();
            }
        }

        void cancelAnimation() {
            if (animation != null) animation.cancel();
            animation = null;
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float inset = 7 * density;
            float end = getWidth() - inset;
            if (end <= inset) return;
            float center = getWidth() / 2f;
            float y = 14 * density;
            float radius = 3 * density;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x26111111);
            canvas.drawRoundRect(inset, y - radius, end, y + radius, radius, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(density);
            paint.setColor(0x66FFFFFF);
            canvas.drawRoundRect(inset, y - radius, end, y + radius, radius, radius, paint);
            canvas.drawLine(center, y - 5 * density, center, y + 6 * density, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(GOLD);
            canvas.drawCircle(center + (center - inset) * fraction, y, 5 * density, paint);
            paint.setColor(SOFT_WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(labelSize);
            canvas.drawText(zeroLabel, center, 32 * density, paint);
        }
    }

    /** Formats a subtitle timing offset cleanly with explicit LRE/PDF BiDi isolation: e.g. "0.0 ث", "+0.3 ث", "-0.5s". */
    public static String formatDelaySeconds(Context context, long delayMs) {
        double sec = delayMs / 1000.0;
        String sign = delayMs > 0 ? "+" : (delayMs < 0 ? "-" : "");
        String abs = String.format(Locale.US, "%.1f", Math.abs(sec));
        if (abs.equals("0.0")) sign = "";
        String isolated = "\u202A" + sign + abs + "\u202C";
        return context.getString(R.string.cinema_sub_timing_sec_unit, isolated);
    }

    /** Formats the top menu shortcut title including the active timing offset. */
    public static String formatShortcutTitle(Context context, long delayMs) {
        return context.getString(R.string.cinema_sub_timing_shortcut_value,
                formatDelaySeconds(context, delayMs));
    }

    /** Compact title for the native player TVMenu card so it never wraps or overflows. */
    public static String formatCompactShortcutTitle(Context context, long delayMs) {
        return context.getString(R.string.cinema_sub_timing_shortcut_compact,
                formatDelaySeconds(context, delayMs));
    }

    /** Formats an audio or timing delay value in localized ms / م.ث with explicit LRE/PDF BiDi isolation. */
    public static String formatAudioDelayMs(Context context, long delayMs) {
        String sign = delayMs > 0 ? "+" : (delayMs < 0 ? "-" : "");
        String isolated = "\u202A" + sign + Math.abs(delayMs) + "\u202C";
        return context.getString(R.string.cinema_audio_delay_ms_unit, isolated);
    }
}
