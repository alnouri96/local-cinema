/*
 * Android TV adaptation of UI Moments
 * https://github.com/guanmo-ai/ui-moments/tree/a82d4693aa965034e676f0abf3bd4fcbdac8243c
 *
 * MIT License
 *
 * Copyright (c) 2026 guanmo-ai
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package com.archos.mediacenter.video.ui.loading;

import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.leanback.cinema.CinemaUi;

public final class PlayerLoadingOverlay extends LinearLayout {
    private final TextView status;

    public PlayerLoadingOverlay(FrameLayout parent, int message) {
        super(parent.getContext());
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        var ring = new TideRingView(getContext());
        int size = ring.dp(72);
        setPadding(ring.dp(16), ring.dp(8), ring.dp(16), ring.dp(8));
        int glass = getContext().getColor(R.color.cinema_subtitle_glass);
        setBackground(CinemaUi.rounded(glass, ring.dp(12), getContext().getColor(R.color.cinema_subtitle_glass_edge)));
        addView(ring, new LayoutParams(size, size));
        status = CinemaUi.text(getContext(), 16, true);
        status.setText(message);
        status.setTextColor(0xffffffff);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        status.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        addView(status, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        parent.addView(this, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
    }

    public void setText(int message) { status.setText(message); }
}
