// Copyright 2017 Archos SA
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.archos.mediacenter.video.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.Layout;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.Surface;

import androidx.appcompat.widget.AppCompatTextView;

import com.meedx.providers.UnifiedSubtitleConfig;

/**
 * Shared subtitle TextView that draws:
 * 1) A tight word/line-bounded rounded dark background box ONLY around non-empty text (never full-screen).
 * 2) A smooth ROUND-join text outline (Levels 0..3) that preserves connected Arabic ligatures without gaps or spikes.
 * 3) Clean cinematic drop shadow when outline is off.
 */
public class SubtitleTextView extends AppCompatTextView {

    private static final String DESCENDER_PROBE = "ميقورزنلاىجحخعغgpqy[]()،؛";

    private Surface mExternalSurface = null;

    private boolean mFieldsReady = false;
    private int mBaseTextColor = UnifiedSubtitleConfig.DEFAULT_TEXT_COLOR;
    private int mTextOpacity = 100;
    private boolean mHdrDimActive = false;
    private int mOutlineLevel = 0; // 0=none, 1=thin, 2=medium, 3=bold
    private int mOutlineColor = Color.BLACK;
    private int mOutlineOpacity = 100;
    private boolean mBgEnabled = false;
    private int mBgColor = UnifiedSubtitleConfig.DEFAULT_BG_COLOR;
    private int mBgOpacity = 70;   // 0..100 in 10% steps
    private boolean mBoldText = false;
    private boolean mRemoveSdh = false;
    private boolean mAdaptive = false;
    private int mAdaptiveText = Color.WHITE;
    private CharSequence mOriginalStyled;

    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBgRect = new RectF();
    private final Rect mProbeBounds = new Rect();
    private final Rect mLineBounds = new Rect();
    private final Rect r = new Rect();
    private final int[] location = new int[2];

    public SubtitleTextView(Context context) {
        this(context, null);
    }

    public SubtitleTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mFieldsReady = true;
        mBaseTextColor = getCurrentTextColor() != 0 ? getCurrentTextColor() : UnifiedSubtitleConfig.DEFAULT_TEXT_COLOR;
        setBackgroundColor(Color.TRANSPARENT);
        applyPaddingAndShadow();
    }

    /** Maps the shared vertical setting (0..200) to the viewport; 0 sits at the protected physical bottom edge. */
    public static int bottomInsetPx(Context context, int viewportHeight, int vpos) {
        int position = UnifiedSubtitleConfig.clampVpos(vpos);
        if (position <= 0) return 0;
        return Math.round(Math.max(0, viewportHeight) * position / 720f);
    }

    public void setRemoveSdh(boolean removeSdh) {
        mRemoveSdh = removeSdh;
    }

    public void setMedia3Cues(java.util.List<androidx.media3.common.text.Cue> cues) {
        StringBuilder text = new StringBuilder();
        android.graphics.drawable.Drawable image = null;
        for (var cue : cues) {
            String line = CinemaSubtitleText.displayText(cue.text, mRemoveSdh);
            if (!line.isBlank()) {
                if (text.length() > 0) text.append('\n');
                text.append(line);
            } else if (image == null && cue.bitmap != null) {
                image = new android.graphics.drawable.BitmapDrawable(getResources(), cue.bitmap);
                int available = Math.min(getMaxWidth(), getResources().getDisplayMetrics().widthPixels);
                int width = Math.min(available,
                        cue.size > 0f ? Math.round(available * cue.size) : cue.bitmap.getWidth());
                int height = Math.max(1, Math.round(width * (float) cue.bitmap.getHeight() / cue.bitmap.getWidth()));
                image.setBounds(0, 0, width, height);
            }
        }
        setCompoundDrawables(null, image, null, null);
        setText(text);
        setVisibility(text.length() > 0 || image != null ? VISIBLE : GONE);
    }

    public static boolean captionVisible(android.view.View view) {
        return view != null && view.isShown() && view.getHeight() > 0;
    }

    /** Applies vertical offsets after wrapping, using both captions' measured pixel heights. */
    public static final class DualPlacement {
        private final int[] position = new int[2];
        private android.view.View lastPrimary;

        public void update(android.view.View root, android.view.View primary, android.view.View secondary,
                           int mode, int primaryTop, int secondaryTop) {
            update(root, primary, null, secondary, mode, primaryTop, secondaryTop);
        }

        public void update(android.view.View root, android.view.View primary, Rect primaryBounds,
                           android.view.View secondary, int mode, int primaryTop, int secondaryTop) {
            if (lastPrimary != primary) reset(lastPrimary);
            lastPrimary = primary;
            if (!captionVisible(primary) || !captionVisible(secondary)) {
                if (captionVisible(primary) && mode == 2) {
                    placeAtTop(root, primary, primaryBounds, primaryTop);
                } else {
                    reset(primary);
                }
                if (captionVisible(secondary) && mode == 1) {
                    placeAtTop(root, secondary, null, secondaryTop);
                } else {
                    reset(secondary);
                }
                return;
            }
            int gap = Math.round(12 * root.getResources().getDisplayMetrics().density);
            if (root.getHeight() <= gap) return;
            root.getLocationInWindow(position);
            int rootTop = position[1];
            Rect primaryBlock = primaryBounds != null ? primaryBounds : textBounds(primary);
            Rect secondaryBlock = textBounds(secondary);
            boolean primaryUpper = mode == 2;
            android.view.View upper = primaryUpper ? primary : secondary;
            android.view.View lower = primaryUpper ? secondary : primary;
            Rect upperBlock = primaryUpper ? primaryBlock : secondaryBlock;
            Rect lowerBlock = primaryUpper ? secondaryBlock : primaryBlock;
            int upperBase = baseTop(upper) - rootTop;
            int lowerBase = baseTop(lower) - rootTop;
            float scale = Math.min(1f, (root.getHeight() - gap)
                    / (float) Math.max(1, upperBlock.height() + lowerBlock.height()));
            float upperHeight = upperBlock.height() * scale;
            float lowerHeight = lowerBlock.height() * scale;
            int preferredUpper = primaryUpper ? primaryTop : mode == 1 ? secondaryTop : upperBase + upperBlock.top;
            float lowerY = Math.max(lowerBase + lowerBlock.top, upperHeight + gap);
            lowerY = Math.min(lowerY, root.getHeight() - lowerHeight);
            float upperY = Math.max(0, Math.min(preferredUpper, lowerY - upperHeight - gap));
            place(lower, lowerY - lowerBase - lowerBlock.top * scale, scale);
            place(upper, upperY - upperBase - upperBlock.top * scale, scale);
        }

        private void placeAtTop(android.view.View root, android.view.View caption, Rect bounds, int top) {
            root.getLocationInWindow(position);
            int rootTop = position[1];
            int offset = bounds != null ? bounds.top : textBounds(caption).top;
            place(caption, rootTop + top - baseTop(caption) - offset, 1f);
        }

        private static Rect textBounds(android.view.View view) {
            if (view instanceof android.widget.TextView text && text.getLayout() != null) {
                int height = text.getLayout().getHeight() + text.getCompoundPaddingTop()
                        + text.getCompoundPaddingBottom();
                int vertical = text.getGravity() & android.view.Gravity.VERTICAL_GRAVITY_MASK;
                int top = switch (vertical) {
                    case android.view.Gravity.BOTTOM -> Math.max(0, view.getHeight() - height);
                    case android.view.Gravity.CENTER_VERTICAL -> Math.max(0, (view.getHeight() - height) / 2);
                    default -> 0;
                };
                return new Rect(0, top, view.getWidth(), Math.min(view.getHeight(), top + height));
            }
            return new Rect(0, 0, view.getWidth(), view.getHeight());
        }

        private static void place(android.view.View view, float translation, float scale) {
            if (view.getPivotY() != 0) view.setPivotY(0);
            if (view.getScaleY() != scale) view.setScaleY(scale);
            if (Math.abs(view.getTranslationY() - translation) > 0.1f) view.setTranslationY(translation);
        }

        private static void reset(android.view.View view) {
            if (view == null) return;
            if (view.getTranslationY() != 0) view.setTranslationY(0);
            if (view.getScaleY() != 1) view.setScaleY(1);
        }

        private int baseTop(android.view.View view) {
            view.getLocationInWindow(position);
            return position[1] - Math.round(view.getTranslationY());
        }
    }

    private float dpF(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private int dpI(float v) {
        return Math.round(dpF(v));
    }

    private CharSequence displayText(CharSequence source) {
        if (!mAdaptive || !(source instanceof android.text.Spanned)) return source;
        android.text.SpannableString text = new android.text.SpannableString(source);
        for (android.text.style.ForegroundColorSpan span : text.getSpans(0, text.length(), android.text.style.ForegroundColorSpan.class)) {
            text.removeSpan(span);
        }
        return text;
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        mOriginalStyled = text;
        super.setText(displayText(text), type);
    }

    public void setAdaptiveColor(boolean enabled, int color) {
        if (mAdaptive == enabled && (!enabled || mAdaptiveText == color)) return;
        mAdaptive = enabled;
        mAdaptiveText = color;
        if (mOriginalStyled != null) super.setText(displayText(mOriginalStyled), BufferType.SPANNABLE);
        if (enabled) super.setTextColor(color);
        applyPaddingAndShadow();
        invalidate();
    }

    public void setOutlineState(boolean outline) {
        setOutlineLevel(outline ? (mOutlineLevel > 0 ? mOutlineLevel : 2) : 0);
    }

    public void setOutlineLevel(int level) {
        int clamped = Math.max(0, Math.min(3, level));
        if (mOutlineLevel == clamped) return;
        mOutlineLevel = clamped;
        applyPaddingAndShadow();
        invalidate();
    }

    public int getOutlineLevel() {
        return mOutlineLevel;
    }

    public void setOutlineColor(int color) {
        int norm = UnifiedSubtitleConfig.normalizeOutlineColor(color);
        if (mOutlineColor == norm) return;
        mOutlineColor = norm;
        invalidate();
    }

    public int getOutlineColor() {
        return mOutlineColor;
    }

    @Override
    public void setTextColor(int color) {
        if (!mFieldsReady) {
            super.setTextColor(color);
            return;
        }
        mBaseTextColor = color;
        super.setTextColor(resolveEffectiveTextColor());
    }

    public void setTextColorAndOpacity(int color, int opacityPercent, boolean hdrDimActive) {
        mBaseTextColor = color | 0xFF000000;
        mTextOpacity = UnifiedSubtitleConfig.normalizeOpacity(opacityPercent);
        mHdrDimActive = hdrDimActive;
        int resolved = resolveEffectiveTextColor();
        if (getCurrentTextColor() != resolved) {
            super.setTextColor(resolved);
        }
        applyPaddingAndShadow();
        invalidate();
    }

    private int resolveEffectiveTextColor() {
        if (mAdaptive) return mAdaptiveText;
        int dimmed = UnifiedSubtitleConfig.applyHdrDimmer(mBaseTextColor | 0xFF000000, mHdrDimActive);
        return UnifiedSubtitleConfig.applyColorOpacity(dimmed, mTextOpacity);
    }

    public void setBoldStyle(boolean bold) {
        if (mBoldText == bold && getPaint().isFakeBoldText() == bold) return;
        mBoldText = bold;
        getPaint().setFakeBoldText(bold);
        requestLayout();
        invalidate();
    }

    public void applyUnifiedAppearance(UnifiedSubtitleConfig.Appearance style, boolean hdrDimActive) {
        if (style == null) return;
        setTextSize(style.size());
        setRemoveSdh(style.removeSdh());
        setBoldStyle(style.boldText());
        setTextColorAndOpacity(style.color(), style.textOpacity(), style.hdrDimmer() && hdrDimActive);
        setSubtitleBackground(style.opaqueBg(), style.bgColor(), style.bgOpacity());
        setOutline(style.outline(), style.outlineColor(), style.outlineOpacity());
    }

    public void setOutline(int level, int color) {
        setOutline(level, color, mOutlineOpacity);
    }

    public void setOutline(int level, int color, int opacityPercent) {
        int clamped = Math.max(0, Math.min(3, level));
        int normColor = UnifiedSubtitleConfig.normalizeOutlineColor(color);
        int normOpacity = UnifiedSubtitleConfig.normalizeOpacity(opacityPercent);
        if (mOutlineLevel == clamped && mOutlineColor == normColor && mOutlineOpacity == normOpacity) return;
        mOutlineLevel = clamped;
        mOutlineColor = normColor;
        mOutlineOpacity = normOpacity;
        applyPaddingAndShadow();
        invalidate();
    }

    public void setSubtitleBackground(boolean enabled, int opacityPercent) {
        setSubtitleBackground(enabled, mBgColor, opacityPercent);
    }

    public void setSubtitleBackground(boolean enabled, int bgColor, int opacityPercent) {
        int normColor = UnifiedSubtitleConfig.normalizeBgColor(bgColor);
        int norm = UnifiedSubtitleConfig.normalizeBgOpacity(opacityPercent);
        if (mBgEnabled == enabled && mBgColor == normColor && mBgOpacity == norm) return;
        mBgEnabled = enabled;
        mBgColor = normColor;
        mBgOpacity = norm;
        setBackgroundColor(Color.TRANSPARENT);
        applyPaddingAndShadow();
        invalidate();
    }

    public boolean isSubtitleBackgroundEnabled() {
        return mBgEnabled;
    }

    public int getSubtitleBackgroundColor() {
        return mBgColor;
    }

    public int getSubtitleBackgroundOpacity() {
        return mBgOpacity;
    }

    private void applyPaddingAndShadow() {
        int padH = dpI((mBgEnabled && mBgOpacity > 0) ? 14f : 8f);
        int padV = dpI((mBgEnabled && mBgOpacity > 0) ? 7f : 5f);
        if (getPaddingLeft() != padH || getPaddingTop() != padV
                || getPaddingRight() != padH || getPaddingBottom() != padV) {
            setPadding(padH, padV, padH, padV);
        }
        int effOutline = mAdaptive ? Math.max(2, mOutlineLevel) : mOutlineLevel;
        if (effOutline > 0 || mTextOpacity == 0) {
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
        } else {
            int shadowAlpha = Math.round(((mBgEnabled && mBgOpacity > 0) ? 0xAA : 0xF0) * (mTextOpacity / 100f));
            int shadowCol = Color.argb(Math.max(0, Math.min(255, shadowAlpha)), 0, 0, 0);
            if (mBgEnabled && mBgOpacity > 0) {
                setShadowLayer(dpF(1.5f), 0f, dpF(1f), shadowCol);
            } else {
                setShadowLayer(dpF(3.5f), 0f, dpF(1.5f), shadowCol);
            }
        }
    }

    /**
     * Measures the exact visual top and bottom inside this View's coordinate space [0..getHeight()],
     * accounting for actual laid-out text height, rounded line pill padding, outline stroke/shadow,
     * and deep Arabic/Latin glyph descender bounds (e.g. م, ي, ق, و) so bottom-edge clamping never clips.
     */
    public boolean measureVisualVerticalBounds(Rect out) {
        if (out == null) return false;
        CharSequence txt = getText();
        Layout layout = getLayout();
        int viewH = getHeight();
        int viewW = getWidth();
        android.graphics.drawable.Drawable topDrawable = getCompoundDrawables()[1];
        if (viewH <= 0 || ((txt == null || txt.toString().trim().isEmpty()) && topDrawable == null)) {
            out.set(0, 0, viewW, viewH);
            return false;
        }
        if (layout == null || layout.getLineCount() == 0 || txt == null || txt.toString().trim().isEmpty()) {
            out.set(0, 0, viewW, viewH);
            return true;
        }
        int firstNonEmpty = -1;
        int lastNonEmpty = -1;
        for (int i = 0; i < layout.getLineCount(); i++) {
            int s = layout.getLineStart(i);
            int e = layout.getLineVisibleEnd(i);
            while (s < e && Character.isWhitespace(txt.charAt(s))) s++;
            if (s < e) {
                if (firstNonEmpty < 0) firstNonEmpty = i;
                lastNonEmpty = i;
            }
        }
        if (firstNonEmpty < 0) {
            out.set(0, 0, viewW, viewH);
            return false;
        }

        int padTop = getCompoundPaddingTop();
        int vSpace = viewH - padTop - getCompoundPaddingBottom();
        int vOffset = 0;
        int vGrav = getGravity() & Gravity.VERTICAL_GRAVITY_MASK;
        if (vGrav == Gravity.BOTTOM) {
            vOffset = Math.max(0, vSpace - layout.getHeight());
        } else if (vGrav == Gravity.CENTER_VERTICAL) {
            vOffset = Math.max(0, (vSpace - layout.getHeight()) / 2);
        }
        float yBase = padTop + vOffset;

        TextPaint paint = getPaint();
        paint.getTextBounds(DESCENDER_PROBE, 0, DESCENDER_PROBE.length(), mProbeBounds);
        int probeDescender = Math.max(0, mProbeBounds.bottom);
        int probeAscender = Math.min(0, mProbeBounds.top);

        int firstStart = layout.getLineStart(firstNonEmpty);
        int firstEnd = layout.getLineVisibleEnd(firstNonEmpty);
        String firstStr = txt.subSequence(firstStart, firstEnd).toString();
        paint.getTextBounds(firstStr, 0, firstStr.length(), mLineBounds);
        int ascenderTop = Math.min(probeAscender, mLineBounds.top);

        int lastStart = layout.getLineStart(lastNonEmpty);
        int lastEnd = layout.getLineVisibleEnd(lastNonEmpty);
        String lastStr = txt.subSequence(lastStart, lastEnd).toString();
        paint.getTextBounds(lastStr, 0, lastStr.length(), mLineBounds);
        int descenderBottom = Math.max(probeDescender, mLineBounds.bottom);

        int effOutline = mAdaptive ? Math.max(2, mOutlineLevel) : mOutlineLevel;
        float strokeOrShadowBottom = (effOutline > 0 && mOutlineOpacity > 0)
                ? (dpF(UnifiedSubtitleConfig.outlineStrokeDp(effOutline)) * 0.5f + dpF(1f))
                : dpF(2.5f);
        float strokeTop = (effOutline > 0 && mOutlineOpacity > 0)
                ? (dpF(UnifiedSubtitleConfig.outlineStrokeDp(effOutline)) * 0.5f + dpF(1f))
                : dpF(1.5f);

        float firstBaseline = yBase + layout.getLineBaseline(firstNonEmpty);
        float lastBaseline = yBase + layout.getLineBaseline(lastNonEmpty);
        float visualTop = firstBaseline + ascenderTop - strokeTop;
        float visualBottom = lastBaseline + descenderBottom + strokeOrShadowBottom;

        if (mBgEnabled && mBgOpacity > 0) {
            RectF firstPill = computeLinePillRect(layout, firstNonEmpty, yBase, getCompoundPaddingLeft(), dpF(10));
            RectF lastPill = computeLinePillRect(layout, lastNonEmpty, yBase, getCompoundPaddingLeft(), dpF(10));
            visualTop = Math.min(visualTop, firstPill.top);
            visualBottom = Math.max(visualBottom, lastPill.bottom);
        }
        if (topDrawable != null) {
            visualTop = Math.min(visualTop, getPaddingTop());
        }
        int clampedTop = Math.max(0, (int) Math.floor(visualTop));
        int clampedBottom = Math.min(viewH, Math.max(clampedTop + 1, (int) Math.ceil(visualBottom)));
        out.set(0, clampedTop, viewW, clampedBottom);
        return true;
    }

    private RectF computeLinePillRect(Layout layout, int lineIdx, float yBase, int padLeft, float hPad) {
        float left = layout.getLineLeft(lineIdx);
        float right = layout.getLineRight(lineIdx);
        float lineTop = yBase + layout.getLineTop(lineIdx);
        float lineBottom = yBase + layout.getLineBottom(lineIdx);
        float baseline = yBase + layout.getLineBaseline(lineIdx);
        CharSequence txt = getText();
        int s = layout.getLineStart(lineIdx);
        int e = layout.getLineVisibleEnd(lineIdx);
        if (txt != null && e > s) {
            String str = txt.subSequence(s, e).toString();
            getPaint().getTextBounds(str, 0, str.length(), mLineBounds);
            getPaint().getTextBounds(DESCENDER_PROBE, 0, DESCENDER_PROBE.length(), mProbeBounds);
            float minSafeBottom = baseline + Math.max(Math.max(0, mProbeBounds.bottom), mLineBounds.bottom) + dpF(3f);
            float maxSafeTop = baseline + Math.min(Math.min(0, mProbeBounds.top), mLineBounds.top) - dpF(3f);
            float inset = Math.min(dpF(1.5f), (lineBottom - lineTop) / 8f);
            float top = Math.max(0f, Math.min(lineTop + inset, maxSafeTop));
            float bottom = Math.min(getHeight(), Math.max(lineBottom - inset, minSafeBottom));
            return new RectF(Math.max(0, padLeft + left - hPad), top,
                    Math.min(getWidth(), padLeft + right + hPad), bottom);
        }
        float inset = Math.min(dpF(1.5f), (lineBottom - lineTop) / 8f);
        return new RectF(Math.max(0, padLeft + left - hPad), lineTop + inset,
                Math.min(getWidth(), padLeft + right + hPad), lineBottom - inset);
    }

    @Override
    public void setVisibility(int visibility) {
        super.setVisibility(visibility);
        if (mExternalSurface != null) {
            try {
                Canvas c = mExternalSurface.lockCanvas(null);
                c.save();
                c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
                c.restore();
                mExternalSurface.unlockCanvasAndPost(c);
            } catch (Exception ignored) {
            }
        }
    }

    public void setRenderingSurface(Surface s) {
        mExternalSurface = s;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Canvas c = canvas;
        if (mExternalSurface != null) {
            try {
                canvas.getClipBounds(r);
                getLocationOnScreen(location);
                r.offsetTo(location[0], location[1]);
                c = mExternalSurface.lockCanvas(null);
                c.save();
                c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
                c.clipRect(r);
                c.translate(location[0], location[1]);
            } catch (Exception ignored) {
            }
        }

        CharSequence txt = getText();
        boolean hasVisibleText = txt != null && txt.length() > 0 && !txt.toString().trim().isEmpty();
        Layout layout = getLayout();

        if (hasVisibleText && layout != null && layout.getLineCount() > 0) {
            int padLeft = getCompoundPaddingLeft();
            int padTop = getCompoundPaddingTop();
            int vSpace = getHeight() - padTop - getCompoundPaddingBottom();
            int vOffset = 0;
            int vGrav = getGravity() & Gravity.VERTICAL_GRAVITY_MASK;
            if (vGrav == Gravity.BOTTOM) {
                vOffset = Math.max(0, vSpace - layout.getHeight());
            } else if (vGrav == Gravity.CENTER_VERTICAL) {
                vOffset = Math.max(0, (vSpace - layout.getHeight()) / 2);
            }

            // 1. Word-bounded rounded background box (tightly wraps actual measured lines & descenders)
            if (mBgEnabled && mBgOpacity > 0) {
                float pad = dpF(10);
                float radius = dpF(8);
                float y = padTop + vOffset;
                mBgPaint.setColor(UnifiedSubtitleConfig.bgColorWithOpacity(true, mBgColor, mBgOpacity));
                for (int i = 0; i < layout.getLineCount(); i++) {
                    int start = layout.getLineStart(i);
                    int end = layout.getLineVisibleEnd(i);
                    while (start < end && Character.isWhitespace(txt.charAt(start))) start++;
                    if (start == end) continue;
                    mBgRect.set(computeLinePillRect(layout, i, y, padLeft, pad));
                    c.drawRoundRect(mBgRect, radius, radius, mBgPaint);
                }
            }

            // 2. Smooth ROUND-join outline drawn directly from HarfBuzz-shaped Layout (Arabic-safe, zero ligature breaks)
            int effOutline = mAdaptive ? Math.max(2, mOutlineLevel) : mOutlineLevel;
            if (effOutline > 0 && (mAdaptive || mOutlineOpacity > 0)) {
                TextPaint paint = getPaint();
                Paint.Style oldStyle = paint.getStyle();
                float oldStrokeW = paint.getStrokeWidth();
                Paint.Join oldJoin = paint.getStrokeJoin();
                Paint.Cap oldCap = paint.getStrokeCap();
                int oldColor = paint.getColor();

                int baseStrokeColor = mAdaptive
                        ? (androidx.core.graphics.ColorUtils.calculateLuminance(mAdaptiveText) < 0.5 ? Color.WHITE : Color.BLACK)
                        : UnifiedSubtitleConfig.applyHdrDimmer(mOutlineColor, mHdrDimActive);
                int strokeColor = mAdaptive ? baseStrokeColor
                        : UnifiedSubtitleConfig.applyColorOpacity(baseStrokeColor, mOutlineOpacity);
                float strokePx = dpF(UnifiedSubtitleConfig.outlineStrokeDp(effOutline));

                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(strokePx);
                paint.setColor(strokeColor);
                paint.clearShadowLayer();

                c.save();
                c.translate(padLeft, padTop + vOffset);
                layout.draw(c);
                c.restore();

                paint.setStyle(oldStyle);
                paint.setStrokeWidth(oldStrokeW);
                paint.setStrokeJoin(oldJoin);
                paint.setStrokeCap(oldCap);
                paint.setColor(oldColor);
            }
        }

        // 3. Solid crisp foreground fill pass
        super.onDraw(c);

        if (c != canvas) {
            c.restore();
            mExternalSurface.unlockCanvasAndPost(c);
        }
    }
}
