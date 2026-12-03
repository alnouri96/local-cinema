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
 *
 * Fluent UI React Components, used by the UI Moments gallery:
 * MIT License
 *
 * Copyright (c) Microsoft Corporation.
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 *
 * NOTE: Usage of the fonts and icons referenced in Fluent UI React is subject to the terms listed at https://aka.ms/fluentui-assets-license
 */
package com.archos.mediacenter.video.ui.loading;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.animation.PathInterpolator;
import com.archos.mediacenter.video.R;

/** Fluent tiny spinner. The union of the two 135° segments clipped by the 105° mask is one arc. */
final class FluentSpinnerView extends LoadingMotionView {
    private static final PathInterpolator EASE = new PathInterpolator(.33f, 0, .67f, 1);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader track, tail;
    private float radius;

    FluentSpinnerView(Context context) {
        super(context, null, 1500);
        describe(R.string.loading_action);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        radius = Math.min(w, h) / 2f;
        if (radius <= 0) return;
        // At 20dp: 2dp stroke, with the original 1dp radial mask feather on either edge.
        float[] stops = {0, .7f, .8f, .9f, 1};
        track = mask(0xff0e4775, stops);
        tail = mask(0xff479ef5, stops);
    }

    private Shader mask(int color, float[] stops) {
        int clear = color & 0xffffff;
        return new RadialGradient(0, 0, radius, new int[]{clear, clear, color, color, clear}, stops, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (radius <= 0) return;
        boolean first = phase < .5f;
        float e = EASE.getInterpolation(first ? 2 * phase : 2 * phase - 1);
        float tailTurn = first ? -135 + 135 * e : 225 * e;
        float start = -90 + 360 * phase + tailTurn + 105;
        float sweep = 30 + 225 * (first ? e : 1 - e);
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) canvas.scale(-1, 1);
        ink.setShader(track);
        canvas.drawArc(-radius, -radius, radius, radius, start + sweep, 360 - sweep, true, ink);
        ink.setShader(tail);
        canvas.drawArc(-radius, -radius, radius, radius, start, sweep, true, ink);
        canvas.restore();
    }
}
