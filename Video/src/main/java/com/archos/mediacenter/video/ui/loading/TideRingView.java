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

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.animation.PathInterpolator;
import com.archos.mediacenter.video.R;

public final class TideRingView extends LoadingMotionView {
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final PathInterpolator SWEEP = new PathInterpolator(.55f, .1f, .35f, .95f);

    public TideRingView(Context context) { this(context, null); }
    public TideRingView(Context context, AttributeSet attrs) {
        // Three sweep cycles and two turns share a seamless 4.8 second clock.
        super(context, attrs, 4800);
        brush.setStyle(Paint.Style.STROKE);
        describe(R.string.player_loading_video);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(dp(72), w), resolveSize(dp(72), h));
    }

    @Override protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight());
        float x = getWidth() / 2f, y = getHeight() / 2f, r = size * .34f;
        float half = (phase * 6) % 2;
        float wave = half < 1 ? SWEEP.getInterpolation(half) : 1 - SWEEP.getInterpolation(half - 1);
        brush.setStrokeWidth(size * .08f);
        brush.setColor(0x26e4e4e7);
        canvas.drawCircle(x, y, r, brush);
        brush.setColor(0xfffbbf24);
        canvas.drawArc(x-r, y-r, x+r, y+r, -90 + phase * 720, 360 * (.08f + .64f * wave), false, brush);
    }
}
