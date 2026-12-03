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
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

public final class SkeletonShimmerDrawable extends Drawable {
    private static final android.view.animation.PathInterpolator WAVE = new android.view.animation.PathInterpolator(.42f, 0, .58f, 1);
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix transform = new Matrix();
    private final float radius;
    private LinearGradient gradient;

    private SkeletonShimmerDrawable(float radius) { this.radius = radius; }

    @Override protected void onBoundsChange(Rect bounds) {
        float w = Math.max(1, bounds.width());
        gradient = new LinearGradient(0, 0, w, 0,
                new int[]{0xff575757, 0xff333333, 0xff575757}, null, Shader.TileMode.CLAMP);
        brush.setShader(gradient);
    }

    private void position(float phase, boolean rtl) {
        Rect b = getBounds();
        float travel = WAVE.getInterpolation(phase);
        if (rtl) travel = 1f - travel;
        transform.setTranslate(b.left + b.width() * (travel * 2f - 1), b.top);
        gradient.setLocalMatrix(transform);
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        // The reference stacks 16px and 12px items with a 4px gap. Fit that pair to the card.
        float gap = Math.min(radius, b.height() / 8f);
        float split = b.top + (b.height() - gap) * 16f / 28f;
        canvas.drawRoundRect(b.left, b.top, b.right, split, radius, radius, brush);
        canvas.drawRoundRect(b.left, split + gap, b.right, b.bottom, radius, radius, brush);
    }
    @Override public void setAlpha(int alpha) { brush.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { brush.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    public static View card(Context context) {
        return new LoadingMotionView(context, null, 3000) {
            private final SkeletonShimmerDrawable item = new SkeletonShimmerDrawable(dp(4));
            { describe(com.archos.mediacenter.video.R.string.loading_items); }

            @Override protected void onDraw(Canvas canvas) {
                if (getWidth() == 0 || getHeight() == 0) return;
                item.setBounds(0, 0, getWidth(), getHeight());
                item.position(phase, getLayoutDirection() == LAYOUT_DIRECTION_RTL);
                item.draw(canvas);
            }
        };
    }

    /** Draws actual placeholder slots with one animator and shader for the entire viewport. */
    public static View grid(Context context, java.util.function.IntSupplier columns, int heightDp,
                            float aspect, int gapDp, int footerDp) {
        return new LoadingMotionView(context, null, 3000) {
            private final SkeletonShimmerDrawable card = new SkeletonShimmerDrawable(dp(4));
            { describe(com.archos.mediacenter.video.R.string.loading_items); }
            @Override protected void onDraw(Canvas canvas) {
                int count = Math.max(1, columns.getAsInt());
                float cell = (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) count;
                int gap = dp(gapDp);
                int w = (int)cell - gap;
                if (w <= 0) return;
                int h = heightDp > 0 ? dp(heightDp) : Math.max(1, Math.round(w / aspect));
                if (heightDp > 0 && aspect > 0) w = Math.min(w, Math.round(h * aspect));
                card.setBounds(0, 0, w, h);
                card.position(phase, getLayoutDirection() == LAYOUT_DIRECTION_RTL);
                for (int y = getPaddingTop(); y < getHeight() - getPaddingBottom(); y += h + gap + dp(footerDp)) {
                    for (int i = 0; i < count; i++) {
                        canvas.save();
                        canvas.translate(getPaddingLeft() + i * cell + (cell - w) * 0.5f, y + gap * 0.5f);
                        card.draw(canvas);
                        canvas.restore();
                    }
                }
            }
        };
    }
}
