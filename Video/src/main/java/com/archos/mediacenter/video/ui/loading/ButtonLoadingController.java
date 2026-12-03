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

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Decorates the leading icon of an existing D-pad button without replacing its click or focus target. */
public final class ButtonLoadingController {
    private final TextView button;
    private final FluentSpinnerView ring;
    private final TextView check;
    private final FrameLayout host;
    private Drawable original;
    private boolean busy;
    private final Runnable restore = this::restoreIcon;

    public ButtonLoadingController(TextView button) {
        this.button = button;
        ViewGroup parent = (ViewGroup) button.getParent();
        int index = parent.indexOfChild(button);
        var params = button.getLayoutParams();
        parent.removeViewAt(index);
        host = new FrameLayout(button.getContext()) {
            @Override protected void onDetachedFromWindow() {
                if (!busy && check != null && check.getVisibility() == VISIBLE) restoreIcon();
                super.onDetachedFromWindow();
            }
        };
        host.setClipToPadding(false);
        host.setClipChildren(false);
        parent.addView(host, index, params);
        host.addView(button, new FrameLayout.LayoutParams(-1, params.height == ViewGroup.LayoutParams.WRAP_CONTENT ? -2 : -1));
        ring = new FluentSpinnerView(button.getContext());
        check = new TextView(button.getContext());
        check.setText("✓");
        check.setTextSize(15);
        check.setTextColor(0xffe5a93b);
        check.setGravity(Gravity.CENTER);
        check.setIncludeFontPadding(false);
        check.setContentDescription(button.getContext().getString(com.archos.mediacenter.video.R.string.loading_complete));
        int size = ring.dp(20);
        var slot = new FrameLayout.LayoutParams(size, size, Gravity.START | Gravity.CENTER_VERTICAL);
        slot.setMarginStart(button.getPaddingStart());
        host.addView(ring, slot);
        host.addView(check, new FrameLayout.LayoutParams(slot));
        ring.setVisibility(View.GONE);
        check.setVisibility(View.GONE);
    }

    private void leading(Drawable icon) {
        var icons = button.getCompoundDrawablesRelative();
        button.setCompoundDrawablesRelative(icon, icons[1], icons[2], icons[3]);
    }

    public void start() {
        if (busy) return;
        host.removeCallbacks(restore);
        if (check.getVisibility() != View.VISIBLE) original = button.getCompoundDrawablesRelative()[0];
        busy = true;
        var space = new ColorDrawable(Color.TRANSPARENT);
        space.setBounds(0, 0, ring.dp(20), ring.dp(20));
        leading(space);
        check.setVisibility(View.GONE);
        ring.setVisibility(View.VISIBLE);
    }

    public void finish(boolean success) {
        if (!busy) return;
        busy = false;
        ring.setVisibility(View.GONE);
        if (success && host.isAttachedToWindow() && host.isShown()) {
            check.setVisibility(View.VISIBLE);
            host.postDelayed(restore, 1000);
        } else restoreIcon();
    }

    private void restoreIcon() {
        host.removeCallbacks(restore);
        check.setVisibility(View.GONE);
        leading(original);
        original = null;
    }
}
