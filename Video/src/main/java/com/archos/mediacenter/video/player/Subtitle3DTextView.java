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
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.meedx.providers.UnifiedSubtitleConfig;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Subtitle3DTextView extends LinearLayout {
    private static final Logger log = LoggerFactory.getLogger(Subtitle3DTextView.class);
    private final AttributeSet mAttrs;
    private final FrameLayout mPrimaryFrameLayout;
    private final FrameLayout mSecondaryFrameLayout;
    private SubtitleTextView mPrimaryTV = null;
    private SubtitleTextView mSecondaryTV = null;
    private Surface mExternalSurface = null;
    private boolean mNeed3d;

    public Subtitle3DTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setPadding(0,0,0,0);
        setBackgroundColor(Color.TRANSPARENT);
        mAttrs = attrs;
        mPrimaryTV = new SubtitleTextView(context, attrs);
        mPrimaryTV.setVisibility(VISIBLE); //no matter what was in attrs (visibility is taken into account in parent layout, not in textview)
        mPrimaryFrameLayout = new FrameLayout(context);
        mPrimaryFrameLayout.setBackgroundColor(Color.TRANSPARENT);
        mSecondaryFrameLayout = new FrameLayout(context);
        mSecondaryFrameLayout.setBackgroundColor(Color.TRANSPARENT);
        mSecondaryTV = new SubtitleTextView(context, attrs);
        mSecondaryTV.setVisibility(VISIBLE); //no matter what was in attrs (visibility is taken into account in parent layout, not in textview)
        addView(mPrimaryFrameLayout);
        mSecondaryFrameLayout.addView(mSecondaryTV);
        mPrimaryFrameLayout.addView(mPrimaryTV);
        addView(mSecondaryFrameLayout);
        mPrimaryFrameLayout.getLayoutParams().height =  ViewGroup.LayoutParams.MATCH_PARENT;
        mSecondaryFrameLayout.getLayoutParams().height =  ViewGroup.LayoutParams.MATCH_PARENT;
        ((LayoutParams)mPrimaryFrameLayout.getLayoutParams()).weight = 1;
        ((LayoutParams)mSecondaryFrameLayout.getLayoutParams()).weight = 1;
        ((FrameLayout.LayoutParams)mSecondaryTV.getLayoutParams()).gravity = Gravity.NO_GRAVITY;
        ((FrameLayout.LayoutParams)mPrimaryTV.getLayoutParams()).gravity = Gravity.NO_GRAVITY;
        ((FrameLayout.LayoutParams)mSecondaryTV.getLayoutParams()).height = ViewGroup.LayoutParams.WRAP_CONTENT;
        ((FrameLayout.LayoutParams)mPrimaryTV.getLayoutParams()).height = ViewGroup.LayoutParams.WRAP_CONTENT;
        ((FrameLayout.LayoutParams)mSecondaryTV.getLayoutParams()).width = ViewGroup.LayoutParams.WRAP_CONTENT;
        ((FrameLayout.LayoutParams)mPrimaryTV.getLayoutParams()).width = ViewGroup.LayoutParams.WRAP_CONTENT;
    }

    public void setGravity3D(int gravity) {
        setGravity3D(gravity, gravity & Gravity.HORIZONTAL_GRAVITY_MASK);
    }

    public void setGravity3D(int positionGravity, int textJustification) {
        if (log.isDebugEnabled()) log.debug("setGravity3D: positionGravity={}, textJustification={}", positionGravity, textJustification);

        // Get FrameLayout.LayoutParams since the parent is a FrameLayout
        FrameLayout.LayoutParams primaryParams = (FrameLayout.LayoutParams) mPrimaryTV.getLayoutParams();
        FrameLayout.LayoutParams secondaryParams = (FrameLayout.LayoutParams) mSecondaryTV.getLayoutParams();

        // Set positioning gravity for the TextView within its parent container
        primaryParams.gravity = positionGravity;
        secondaryParams.gravity = positionGravity;
        mPrimaryTV.setLayoutParams(primaryParams);
        mSecondaryTV.setLayoutParams(secondaryParams);

        // Set text justification within the TextView for proper multi-line alignment
        // Combine vertical positioning from positionGravity with horizontal justification
        int textGravity = (positionGravity & Gravity.VERTICAL_GRAVITY_MASK) | textJustification;
        mPrimaryTV.setGravity(textGravity);
        mSecondaryTV.setGravity(textGravity);

        if (log.isDebugEnabled()) log.debug("setGravity3D: final textGravity={}", textGravity);

        // Request layout updates
        mPrimaryTV.requestLayout();
        mSecondaryTV.requestLayout();
    }
    
    @Override
    public void setVisibility(int visibility) {
        if (log.isDebugEnabled()) log.debug("setVisibility: visibility={}", visibility);
        super.setVisibility(visibility);
        if (mExternalSurface != null)  {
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
        mPrimaryTV.setRenderingSurface(s);
        mSecondaryTV.setRenderingSurface(s);
    }


    public void setText(String s) {
        if (log.isDebugEnabled()) log.debug("setText: text={}", s);
        mPrimaryTV.setText(s);
        if(mNeed3d)
            mSecondaryTV.setText(s);
    }

    public boolean textBounds(android.graphics.Rect bounds){return mPrimaryTV.isShown()&&mPrimaryTV.getText().length()>0&&mPrimaryTV.getGlobalVisibleRect(bounds);}
    public void setAdaptiveColor(boolean enabled,int color){mPrimaryTV.setAdaptiveColor(enabled,color);mSecondaryTV.setAdaptiveColor(enabled,color);}
    public void setTextColor(int color) {
        mPrimaryTV.setTextColor(color);
        mSecondaryTV.setTextColor(color);
    }

    public void setOutlineState(boolean outline) {
        mPrimaryTV.setOutlineState(outline);
        mSecondaryTV.setOutlineState(outline);
    }

    public void setOutlineLevel(int level) {
        mPrimaryTV.setOutlineLevel(level);
        mSecondaryTV.setOutlineLevel(level);
    }

    public void setOutlineColor(int color) {
        mPrimaryTV.setOutlineColor(color);
        mSecondaryTV.setOutlineColor(color);
    }

    public void setSubtitleBackground(boolean enabled, int opacityPercent) {
        // Never paint the full-screen container; draw word-bounded box on the text views only.
        setBackgroundColor(Color.TRANSPARENT);
        mPrimaryFrameLayout.setBackgroundColor(Color.TRANSPARENT);
        mSecondaryFrameLayout.setBackgroundColor(Color.TRANSPARENT);
        mPrimaryTV.setSubtitleBackground(enabled, opacityPercent);
        mSecondaryTV.setSubtitleBackground(enabled, opacityPercent);
    }

    public void setTextSize(float v) {
        mPrimaryTV.setTextSize(v);
        mSecondaryTV.setTextSize(v);
    }

    public static void applyCaptionTypeface(View view, Typeface typeface) {
        if (view instanceof Subtitle3DTextView stereo) {
            boolean primaryChanged = updateTextTypeface(stereo.mPrimaryTV, typeface);
            boolean secondaryChanged = updateTextTypeface(stereo.mSecondaryTV, typeface);
            if (primaryChanged || secondaryChanged) {
                stereo.requestLayout();
                stereo.invalidate();
            }
        } else if (view instanceof TextView text) {
            updateTextTypeface(text, typeface);
        }
    }

    private static boolean updateTextTypeface(TextView text, Typeface typeface) {
        var paint = text.getPaint();
        if (text.getTypeface() == typeface && paint.getTypeface() == typeface) return false;
        text.setTypeface(typeface);
        paint.setTypeface(typeface);
        text.requestLayout();
        text.invalidate();
        return true;
    }

    /** Positions two independent measured caption views, including the native renderer's stereo view. */
    public static final class CaptionPlacement {
        private final int[] rootLocation = new int[2];
        private final int[] captionLocation = new int[2];
        private View previousPrimary;
        private View previousSecondary;

        public void update(View root, View primary, Rect primaryBounds, View secondary, boolean dual, int order,
                           int primaryInset, int secondaryInset, int reserved) {
            if (primary != previousPrimary) translate(previousPrimary, 0);
            if (secondary != previousSecondary) translate(previousSecondary, 0);
            previousPrimary = primary;
            previousSecondary = secondary;

            root.getLocationOnScreen(rootLocation);
            int screenHeight = root.getHeight();
            int available = Math.max(0, screenHeight - reserved);
            if (!dual || screenHeight == 0) {
                clearBottom(primary, primaryBounds, available, reserved);
                clearBottom(secondary, null, available, reserved);
                return;
            }

            int primaryHeight = height(primary, primaryBounds);
            int secondaryHeight = height(secondary, null);
            if (order == UnifiedSubtitleConfig.SPLIT_PRIMARY_TOP || order == UnifiedSubtitleConfig.SPLIT_SECONDARY_TOP) {
                boolean primaryTop = order == UnifiedSubtitleConfig.SPLIT_PRIMARY_TOP;
                place(primary, primaryBounds, primaryTop ? topInset(root, primaryInset)
                        : screenHeight - Math.max(primaryInset, reserved) - primaryHeight, available);
                place(secondary, null, primaryTop ? screenHeight - Math.max(secondaryInset, reserved) - secondaryHeight
                        : topInset(root, secondaryInset), available);
                return;
            }

            boolean primaryAbove = order == UnifiedSubtitleConfig.STACK_PRIMARY_ABOVE;
            int primaryTop = screenHeight - Math.max(primaryInset, reserved) - primaryHeight;
            int secondaryTop = screenHeight - Math.max(secondaryInset, reserved) - secondaryHeight;
            int gap = Math.round(12 * root.getResources().getDisplayMetrics().density);
            if (primaryHeight > 0 && secondaryHeight > 0) {
                if (primaryAbove) {
                    secondaryTop = Math.max(Math.min(available - secondaryHeight, primaryHeight + gap), secondaryTop);
                    primaryTop = Math.min(primaryTop, secondaryTop - primaryHeight - gap);
                } else {
                    primaryTop = Math.max(Math.min(available - primaryHeight, secondaryHeight + gap), primaryTop);
                    secondaryTop = Math.min(secondaryTop, primaryTop - secondaryHeight - gap);
                }
            }
            place(primary, primaryBounds, primaryTop, available);
            place(secondary, null, secondaryTop, available);
        }

        private static int topInset(View root, int bottomInset) {
            float density = root.getResources().getDisplayMetrics().density;
            return Math.max(Math.round(12 * density), Math.round(56 * density) - bottomInset);
        }

        private static View content(View caption) {
            return caption instanceof Subtitle3DTextView stereo ? stereo.mPrimaryTV : caption;
        }

        private int baseTop(View view, Rect bounds) {
            content(view).getLocationOnScreen(captionLocation);
            return captionLocation[1] - rootLocation[1] - Math.round(view.getTranslationY())
                    + (bounds == null ? 0 : bounds.top);
        }

        private void clearBottom(View view, Rect bounds, int available, int reserved) {
            int height = height(view, bounds);
            int offset = height == 0 || reserved == 0 ? 0 : Math.min(0, available - baseTop(view, bounds) - height);
            translate(view, offset);
        }

        private static int height(View view, Rect bounds) {
            if (!SubtitleTextView.captionVisible(view)) return 0;
            if (bounds != null && !bounds.isEmpty()) return bounds.height();
            return content(view).getHeight();
        }

        private void place(View view, Rect bounds, int desiredTop, int screenHeight) {
            int height = height(view, bounds);
            if (height <= 0) {
                translate(view, 0);
                return;
            }
            translate(view, Math.max(0, Math.min(screenHeight - height, desiredTop)) - baseTop(view, bounds));
        }

        private static void translate(View view, int translation) {
            if (view == null || view.getTranslationY() == translation) return;
            view.setTranslationY(translation);
            // External AVOS surfaces paint in screen coordinates inside the subtitle draw pass.
            if (view instanceof Subtitle3DTextView stereo && stereo.mExternalSurface != null) {
                stereo.mPrimaryTV.invalidate();
                if (stereo.mNeed3d) stereo.mSecondaryTV.invalidate();
            } else if (view instanceof SubtitleGfxView) {
                view.invalidate();
            }
        }
    }

    public void setText(SpannableStringBuilder spannableStringBuilder) {
        mPrimaryTV.setText(spannableStringBuilder);
        if(mNeed3d)
            mSecondaryTV.setText(spannableStringBuilder);
    }

    public void setUIMode(int uiMode) {
        if (log.isDebugEnabled()) log.debug("setUIMode: uiMode={}", uiMode);
        getLayoutParams().width = ViewGroup.LayoutParams.MATCH_PARENT;
        if(uiMode== VideoEffect.SBS_MODE||uiMode==VideoEffect.TB_MODE){
            mNeed3d = true;
            mSecondaryFrameLayout.setVisibility(VISIBLE);
            if(uiMode==VideoEffect.SBS_MODE){
                setOrientation(HORIZONTAL);
                mPrimaryFrameLayout.getLayoutParams().width = 0;
                mSecondaryFrameLayout.getLayoutParams().width = 0;
            }
            else if(uiMode==VideoEffect.TB_MODE){
                setOrientation(VERTICAL);
                mPrimaryFrameLayout.getLayoutParams().width = ViewGroup.LayoutParams.WRAP_CONTENT;
                mSecondaryFrameLayout.getLayoutParams().width =ViewGroup.LayoutParams.WRAP_CONTENT;
            }
        }
        else {
            mNeed3d = false;
            mSecondaryFrameLayout.setVisibility(GONE);
        }

    }

    public void setScreenSize(int displayWidth, int displayHeight) {
        if (log.isDebugEnabled()) log.debug("setScreenSize: displayWidth={}, displayHeight={}", displayWidth, displayHeight);
        getLayoutParams().height = displayHeight;
    }
}
