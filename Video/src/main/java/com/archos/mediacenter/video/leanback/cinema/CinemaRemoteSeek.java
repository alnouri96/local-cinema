package com.archos.mediacenter.video.leanback.cinema;

import android.os.Handler;
import android.view.KeyEvent;
import java.util.function.IntConsumer;

/** Accumulates directional key events while Media3 finishes its current range request. */
final class CinemaRemoteSeek {
    private final Handler handler;
    private final IntConsumer seek;
    private int target = -1;
    private int lastDirection;
    private int level;
    private long lastEvent;
    private final Runnable commit = this::commit;

    CinemaRemoteSeek(Handler handler, IntConsumer seek) {
        this.handler = handler;
        this.seek = seek;
    }

    int targetOr(int position) { return target >= 0 ? target : position; }

    int step(KeyEvent event, int position, int duration) {
        int direction = event.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
        long now = event.getEventTime();
        level = direction == lastDirection && now - lastEvent < 550 ? Math.min(3, level + 1) : 0;
        lastEvent = now;
        lastDirection = direction;
        int delta = direction * (15000 << level);
        int previous = targetOr(position);
        target = (int) Math.max(0, Math.min(duration, (long) previous + delta));
        handler.removeCallbacks(commit);
        handler.postDelayed(commit, 250);
        return target - previous;
    }

    static int digit(int key) {
        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) return key - KeyEvent.KEYCODE_0;
        if (key >= KeyEvent.KEYCODE_NUMPAD_0 && key <= KeyEvent.KEYCODE_NUMPAD_9) return key - KeyEvent.KEYCODE_NUMPAD_0;
        return -1;
    }

    void cancel() {
        handler.removeCallbacks(commit);
        target = -1;
        lastDirection = 0;
    }

    private void commit() {
        int position = target;
        target = -1;
        if (position >= 0) seek.accept(position);
    }
}
