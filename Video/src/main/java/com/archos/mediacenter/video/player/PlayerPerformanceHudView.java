package com.archos.mediacenter.video.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.leanback.cinema.CinemaUi;
import com.archos.mediacenter.video.leanback.cinema.PlayerPerformanceHudSettings;

public final class PlayerPerformanceHudView extends TextView implements SharedPreferences.OnSharedPreferenceChangeListener {
    public interface Source {
        default void start() {}
        void sample(PlayerPerformanceHudView view, long now);
        void stop();
    }

    public static final String UNKNOWN = "—";
    private final Source source;
    private boolean resumed;
    private boolean sampling;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!sampling) return;
            source.sample(PlayerPerformanceHudView.this, SystemClock.elapsedRealtime());
            postDelayed(this, 1000);
        }
    };

    public PlayerPerformanceHudView(FrameLayout parent, Source source) {
        super(parent.getContext());
        this.source = source;
        Context context = getContext();
        setVisibility(GONE);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setTextDirection(TEXT_DIRECTION_LOCALE);
        setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        setTextColor(Color.WHITE);
        setTextSize(13);
        setMaxWidth(CinemaUi.dp(context, 384));
        setHorizontallyScrolling(false);
        setFontFeatureSettings("tnum");
        int pad = CinemaUi.dp(context, 10);
        setPadding(pad, pad, pad, pad);
        var background = CinemaUi.rounded(0xCC0B0E14, CinemaUi.dp(context, 8), 0);
        background.setStroke(CinemaUi.dp(context, 1), 0xff726347);
        setBackground(background);
        var params = new FrameLayout.LayoutParams(-2, -2);
        int margin = CinemaUi.dp(context, 24);
        params.setMargins(margin, margin, margin, margin);
        parent.addView(this, params);
    }

    public void setResumed(boolean value) {
        if (resumed == value) return;
        resumed = value;
        var prefs = PreferenceManager.getDefaultSharedPreferences(getContext());
        if (resumed) prefs.registerOnSharedPreferenceChangeListener(this);
        else prefs.unregisterOnSharedPreferenceChangeListener(this);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        setResumed(false);
        super.onDetachedFromWindow();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (key == null || PlayerPerformanceHudSettings.ENABLED.equals(key)
                || PlayerPerformanceHudSettings.POSITION.equals(key)) refresh();
    }

    @Override public void onRtlPropertiesChanged(int direction) {
        super.onRtlPropertiesChanged(direction);
        if (sampling) place(direction);
    }

    private void place(int direction) {
        var params = (FrameLayout.LayoutParams) getLayoutParams();
        int gravity = PlayerPerformanceHudSettings.gravity(getContext(), direction);
        if (params.gravity != gravity) {
            params.gravity = gravity;
            setLayoutParams(params);
        }
    }

    private void refresh() {
        boolean enabled = resumed && PlayerPerformanceHudSettings.enabled(getContext());
        if (enabled) place(((View) getParent()).getLayoutDirection());
        if (enabled == sampling) return;
        sampling = enabled;
        setVisibility(enabled ? VISIBLE : GONE);
        if (enabled) {
            source.start();
            tick.run();
        } else {
            removeCallbacks(tick);
            source.stop();
        }
    }

    public String line(int resource, Object... values) {
        return getResources().getString(resource, values);
    }

    public String number(double value) {
        return value < 0 ? UNKNOWN : line(R.string.perf_decimal, value);
    }

    public static String dimensions(int width, int height) {
        return width > 0 && height > 0 ? width + " × " + height : UNKNOWN;
    }

    public void showSample(String text, String drops, int newDrops) {
        if (drops == null) {
            setText(text);
            return;
        }
        var styled = new SpannableStringBuilder(text).append('\n');
        int start = styled.length();
        styled.append(drops);
        if (newDrops >= 0) styled.setSpan(new ForegroundColorSpan(newDrops == 0 ? 0xff83e59c : 0xffff956b),
                start, styled.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        setText(styled);
    }
}
