package com.archos.mediacenter.video.leanback.cinema;

import android.os.SystemClock;
import android.view.View;

/** Animated bottom exclusion in playback viewport coordinates. The bars keep their layout anchors. */
public final class CinemaToolbarPlacement {
    private final View root;
    private final int[] location = new int[2];
    private final int gap;
    private int from, target, current;
    private long started;

    public CinemaToolbarPlacement(View root) {
        this.root = root;
        gap = CinemaUi.dp(root.getContext(), 10);
    }

    public int bottomInset(View toolbar, View timeline) {
        return bottomInset(toolbar, timeline, false);
    }

    public int bottomInset(View toolbar, View timeline, boolean snapImmediate) {
        root.getLocationInWindow(location);
        int bottom = location[1] + root.getHeight();
        int next = Math.max(clearance(toolbar, bottom), clearance(timeline, bottom));
        long now = SystemClock.uptimeMillis();
        if (target != next) {
            from = current;
            target = next;
            started = now;
            if (snapImmediate || !PlayerActionButton.motion(root.getContext())) current = target;
        } else if (snapImmediate && current != target) {
            current = target;
        }
        if (current != target) {
            float t = Math.min(1f, (now - started) / 150f);
            current = Math.round(from + (target - from) * PlayerActionButton.EASE.getInterpolation(t));
            root.postInvalidateOnAnimation();
        }
        return current;
    }

    private int clearance(View bar, int bottom) {
        if (bar == null || !bar.isShown() || bar.getHeight() == 0) return 0;
        bar.getLocationInWindow(location);
        return Math.max(0, bottom - location[1] + gap);
    }
}
