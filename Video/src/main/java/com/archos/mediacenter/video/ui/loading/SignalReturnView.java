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
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.view.Gravity;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.archos.mediacenter.video.R;

public final class SignalReturnView extends LoadingMotionView {
    private static final PathInterpolator EASE_OUT = new PathInterpolator(0, 0, .58f, 1);
    private final Path outbound = polygon(10,61, 30.5f,61, 57.5f,28, 90,28, 90,30, 58.5f,30, 31.5f,63, 10,63);
    private final Path inbound = polygon(10,72, 39.5f,72, 66.5f,39, 90,39, 90,41, 67.5f,41, 40.5f,74, 10,74);
    private final PathMeasure route = new PathMeasure(polygon(10,62, 31,62, 58,29, 90,29, 90,40, 67,40, 40,73, 10,73), true);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] position = new float[2], tangent = new float[2];

    public SignalReturnView(Context context) {
        super(context, null, 2650);
        describe(R.string.loading_search);
    }

    private static Path polygon(float... points) {
        Path p = new Path();
        p.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) p.lineTo(points[i], points[i+1]);
        p.close();
        return p;
    }

    public static SignalReturnView beside(LinearLayout parent, TextView label) {
        var signal = new SignalReturnView(parent.getContext());
        signal.setVisibility(GONE);
        var row = new LinearLayout(parent.getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        var slot = new LinearLayout.LayoutParams(signal.dp(32), signal.dp(32));
        slot.setMarginEnd(signal.dp(8));
        row.addView(signal, slot);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return signal;
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(dp(32), w), resolveSize(dp(32), h));
    }

    private void terminal(Canvas canvas, float x, float y, float t, float stroke) {
        float scale, opacity;
        if (t < .76f) {
            float e = EASE_OUT.getInterpolation(Math.min(1, t / .18f));
            scale = .8f + .8f * e;
            opacity = .8f - .62f * e;
        } else if (t < .88f) {
            float e = EASE_OUT.getInterpolation((t - .76f) / .12f);
            scale = 1.6f - .8f * e;
            opacity = .18f + .62f * e;
        } else {
            float e = EASE_OUT.getInterpolation((t - .88f) / .12f);
            scale = .8f + .2f * e;
            opacity = .8f + .2f * e;
        }
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(stroke * scale);
        ink.setAlpha(Math.round(255 * opacity));
        canvas.drawCircle(x, y, (6.5f + stroke / 2) * scale, ink);
    }

    @Override protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight());
        if (size <= 0) return;
        canvas.save();
        canvas.translate((getWidth()-size)/2, (getHeight()-size)/2);
        canvas.scale(size / 100, size / 100);
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(0x47e8e8ed);
        canvas.drawPath(outbound, ink);
        canvas.drawPath(inbound, ink);
        float stroke = getResources().getDisplayMetrics().density * 100 / size;
        terminal(canvas, 10, 67.5f, phase, stroke);
        terminal(canvas, 90, 34.5f, (phase + .5f) % 1, stroke);
        float fraction = phase < .48f ? Math.max(0, (phase-.08f)/.40f)*.5f
                : .5f + Math.min(1, Math.max(0, (phase-.58f)/.38f))*.5f;
        route.getPosTan(route.getLength() * fraction, position, tangent);
        canvas.translate(position[0], position[1]);
        canvas.rotate((float)Math.toDegrees(Math.atan2(tangent[1], tangent[0])));
        ink.setStyle(Paint.Style.FILL);
        ink.setAlpha(255);
        canvas.drawOval(-6, -2.5f, 6, 2.5f, ink);
        canvas.restore();
    }
}
