package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.view.View;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import com.archos.mediacenter.video.ui.loading.SignalReturnView;
import java.util.WeakHashMap;

/** Main-thread count, scoped to the player or details activity that requested subtitle searches. */
final class SubtitleSearchProgress {
    private static final WeakHashMap<Activity, MutableLiveData<Integer>> counts = new WeakHashMap<>();

    static void change(Activity activity, int delta) {
        activity.runOnUiThread(() -> {
            var count = counts.computeIfAbsent(activity, key -> new MutableLiveData<>(0));
            count.setValue(count.getValue() + delta);
        });
    }

    static void bind(Activity activity, SignalReturnView bars) {
        var count = counts.computeIfAbsent(activity, key -> new MutableLiveData<>(0));
        Observer<Integer> observer = active -> bars.setVisibility(active > 0 ? View.VISIBLE : View.GONE);
        bars.setVisibility(View.GONE);
        bars.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { count.observeForever(observer); }
            @Override public void onViewDetachedFromWindow(View v) { count.removeObserver(observer); }
        });
        if (bars.isAttachedToWindow()) count.observeForever(observer);
    }

    private SubtitleSearchProgress() {}
}
