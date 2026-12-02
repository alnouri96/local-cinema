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

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.utils.MiscUtils;
import com.archos.medialib.Subtitle;
import com.archos.mediacenter.video.player.tvmenu.TVUtils;
import com.archos.medialib.Subtitle.SubtitleAlignment;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.ViewGroup.LayoutParams;
import androidx.preference.PreferenceManager;
import android.content.SharedPreferences;

import androidx.core.content.ContextCompat;
import androidx.core.text.HtmlCompat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SubtitleManager {

    private static final Logger log = LoggerFactory.getLogger(SubtitleManager.class);

    private Context             mContext;
    private ViewGroup           mPlayerView;
    private View                mRootView;
    private WindowManager       mWindow;
    private Resources           mRes;
    private View                mSubtitleLayout = null;
    SubtitleGfxView             mSubtitleGfxView = null;
    Subtitle3DTextView          mSubtitleTxtView = null;
    private SubtitleSpacerView  mSubtitleSpacer = null;
    private LayoutParams        mSubtitleSpacerParams = null;
    private Drawable            mSubtitlePosHintDrawable;
    private int                 mScreenWidth;
    private int                 mScreenHeight;
    private int                 mSubtitleSize = 50;
    private int                 mSubtitleVPos = 10;
    private int                 mSubtitleEvadedVPos;
    SpannableStringBuilder      mSpannableStringBuilder = null;
    TextShadowSpan              mTextShadowSpan = null;
    private boolean mIsSubtitleGfx = false;
    private boolean isFirstTime = true;
    private Subtitle currentSubtitle = null;

    private boolean mNavigationBarShowing, mSystemBarShowing, mActionBarShowing, mIsNavBarOnBottom, mIsGestureAreaShowing;
    private int mGestureAreaHeight, mControlBarHeight;

    Surface                     mUiSurface;
    private boolean mForbidWindow ;
    private static int mRoundCornerRadius = 0;
    private static boolean mFullScreenWithCutout = true;

    public static final int SUBTITLE_TYPE_NONE = 0;
    public static final int SUBTITLE_TYPE_TEXT = 1;
    public static final int SUBTITLE_TYPE_GFX = 2;

    private static final int MSG_DISPLAY_SUBTITLE = 1;

    // Range for TextView.setTextSize() (txt Subtitle)
    private static final int TXT_SIZE_MIN = 16;
    private static final int TXT_SIZE_MAX = 64;
    private static final float TXT_SIZE_RANGE = TXT_SIZE_MAX - TXT_SIZE_MIN;

    // some ssa syntax https://sweetkaraoke.pagesperso-orange.fr/Tutoriels/Tutoriel4_1b.html#Chapitre_1_:_les_styles_ASS_et_SSA_:
    // matches a single "{\ ... }"
    private static final Pattern SSA_ANY_TAG = Pattern.compile("(?:\\\\)?\\{(?:\\{\\})?\\\\.*?\\}"); // capture any ssa tag {\tag} but also this format \{{}\an8}
    // matches "{\c&Hcolor&}text" until end of input or next color tag, matches also "\<1/2/3/4>c&H<hex code>&" and "*c&H<hex code>&"
    private static final Pattern SSA_COLOR_TAG = Pattern.compile("\\{\\\\?[1-4\\*]?\\\\c&[h,H]([0-9A-Fa-f]+)&\\}(.*?)(?=\\{\\\\c|$)");
    // replacement for SSA_COLOR_TAG $1=color and $2=text
    private static final String HTML_COLOR_TAG = "<font color=\"#$1\">$2</font>";
    // bold, italic, underline, slanted ssa tags
    private static final Pattern SSA_BOLD_TAG = Pattern.compile("\\{\\\\b1\\}(.*?)(?=\\{\\\\b0|$)");
    private static final String HTML_BOLD_TAG = "<b>$1</b>";
    private static final Pattern SSA_ITALIC_TAG = Pattern.compile("\\{\\\\i1\\}(.*?)(?=\\{\\\\i0|$)");
    private static final String HTML_ITALIC_TAG = "<i>$1</i>";
    private static final Pattern SSA_UNDERLINE_TAG = Pattern.compile("\\{\\\\u1\\}(.*?)(?=\\{\\\\u0|$)");
    private static final String HTML_UNDERLINE_TAG = "<u>$1</u>";
    private static final Pattern SSA_STRIKETHROUGH_TAG = Pattern.compile("\\{\\\\s1\\}(.*?)(?=\\{\\\\s0|$)");
    private static final String HTML_STRIKETHROUGH_TAG = "<s>$1</s>";

    // WebVTT voice tag <v Voice Name>
    private static final Pattern VTT_VOICE_TAG_OPEN = Pattern.compile("<v\\s+([^>]+)>");
    private static final String HTML_VTT_VOICE_TAG_OPEN = "<b>$1:</b> ";
    private static final Pattern VTT_VOICE_TAG_CLOSE = Pattern.compile("</v>");

    // alignment tag can contain a Word Joiner (WJ) \u2060 unicode character and be of the form \{{}\\u2060an8} or simply {\an8} or \{\\an8\}
    // 1 is BOTTOM_LEFT, 2 is BOTTOM_MID, 3 is BOTTOM_RIGHT, 4 is MID_LEFT, 5 is MID_MID, 6 is MID_RIGHT, 7 is TOP_LEFT, 8 is TOP_MID, 9 is TOP_RIGHT
    private static final Pattern SUBRIP_ALIGNMENT_TAG = Pattern.compile("\\\\?\\{(?:\\{\\})?\\\\?\\\\(?:\\u2060)?an([1-9])\\\\?\\}");

    private static class SubtitleHandler extends Handler {
        private final WeakReference<SubtitleManager> mSubtitleManager;

        SubtitleHandler(SubtitleManager subtitleManager) {
            super(Looper.getMainLooper());
            mSubtitleManager = new WeakReference<>(subtitleManager);
        }

        @Override
        public void handleMessage(Message msg) {
            SubtitleManager subtitleManager = mSubtitleManager.get();
            if (subtitleManager != null) {
                subtitleManager.handleMessage(msg);
            }
        }
    }

    private final Handler mHandler = new SubtitleHandler(this);

    private void handleMessage(Message msg) {
        if (log.isDebugEnabled()) log.debug("handleMessage: {}", msg.what);
        if (msg.what == MSG_DISPLAY_SUBTITLE && msg.obj == currentSubtitle && currentSubtitle != null
                && mSubtitleLayout != null) {
            displayView(currentSubtitle);
        }
    }

    private void removeView(Subtitle subtitle) {
        if (log.isDebugEnabled()) log.debug("removeView");
        if (subtitle.isText()) {
            mSubtitleTxtView.setText("");
            mSubtitleTxtView.setVisibility(View.GONE);
            // need to Invalidate View to force an update!
            mSubtitleTxtView.postInvalidate();
        } else if (subtitle.isBitmap()) {
            mSubtitleGfxView.remove();
        }
    }

    private void displayView(Subtitle subtitle) {
        if (log.isDebugEnabled()) log.debug("displayView sub duration={}", subtitle.getDuration());

        if (subtitle.isText()) {
            if (mIsSubtitleGfx || isFirstTime) { // transition or first time we need to adjustView
                setScreenSize(mScreenWidth, mScreenHeight);
                mIsSubtitleGfx = false;
                isFirstTime = false;
                if (log.isDebugEnabled()) log.debug("displayView: Text, mIsSubtitleGfx=false adjustView");
                // reset the layout params to get full screen text subs since before it was gfx subs with different layout
                setScreenSize(mScreenWidth, mScreenHeight);
                adjustView(); // we need to adjust the view to reflect the change
            }

            subtitle.setAlignment(getAlignment(subtitle.getText()));

            if (log.isDebugEnabled()) log.debug("displayView: Text, mIsSubtitleGfx=false, alignment={} for text={}", subtitle.getAlignment(), subtitle.getText());

            mSubtitleTxtView.setVisibility(View.VISIBLE);

            // Adjust the position based on the alignment
            adjustSubtitlePosition(subtitle.getAlignment());

            if (mSpannableStringBuilder == null) {
                mSpannableStringBuilder = new SpannableStringBuilder();
                float shadowRadius = mRes.getDimension(R.dimen.subtitles_shadow_radius);
                float shadowDx = mRes.getDimension(R.dimen.subtitles_shadow_dx);
                float shadowDy = mRes.getDimension(R.dimen.subtitles_shadow_dy);
                int shadowColor = ContextCompat.getColor(mContext, R.color.subtitles_shadow_color);
                mTextShadowSpan = new TextShadowSpan(shadowRadius, shadowDx, shadowDy, shadowColor);
            }
            mSpannableStringBuilder.clear();
            mSpannableStringBuilder.append(HtmlCompat.fromHtml(cleanText(subtitle.getText()), HtmlCompat.FROM_HTML_MODE_LEGACY));
            if (mSpannableStringBuilder.length() > 0) {
                // HtmlCompat.fromHtml override shadow style, so add a shadowSpan for whole text.
                mSpannableStringBuilder.setSpan(mTextShadowSpan, 0, mSpannableStringBuilder.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
            }
            mSubtitleTxtView.setText(mSpannableStringBuilder);
            if (log.isDebugEnabled()) log.debug("displayView: text={}", mSpannableStringBuilder.toString());
            // need to Invalidate View to force an update!
            mSubtitleTxtView.postInvalidate();
        } else if (subtitle.isBitmap()) {
            if (! mIsSubtitleGfx || isFirstTime) { // transition or first time we need to adjustView
                isFirstTime = false;
                mIsSubtitleGfx = true;
                if (log.isDebugEnabled()) log.debug("displayView: Bitmap, mIsSubtitleGfx=true adjustView");
                adjustView(); // we need to adjust the view because it was initialized with mIsSubtitleGfx=true
            }
            if (log.isDebugEnabled()) log.debug("displayView: Bitmap bounds={}, mIsSubtitleGfx=true", subtitle.getBounds());
            Rect bounds = subtitle.getBounds();
            mSubtitleGfxView.setSubtitle(subtitle.getBitmap(), bounds, subtitle.getFrameWidth(), subtitle.getFrameHeight());
        }
    }

    View visibleCaption() {
        if (mSubtitleLayout == null || !mSubtitleLayout.isShown() || currentSubtitle == null) return null;
        return currentSubtitle.isBitmap() ? mSubtitleGfxView : mSubtitleTxtView;
    }

    Rect captionBounds(View view) {
        if (view == null || view != mSubtitleGfxView || currentSubtitle == null
                || currentSubtitle.getFrameHeight() <= 0) return null;
        Rect bounds = currentSubtitle.getBounds();
        if (bounds == null) return null;
        float scale = view.getHeight() / (float) currentSubtitle.getFrameHeight();
        return new Rect(0, Math.round(bounds.top * scale), view.getWidth(), Math.round(bounds.bottom * scale));
    }

    private void adjustSubtitlePosition(SubtitleAlignment alignment) {
        // Set the gravity based on the alignment for positioning
        int gravity = switch (alignment) {
            case BOTTOM_LEFT -> Gravity.BOTTOM | Gravity.START;
            case BOTTOM_MID -> Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            case BOTTOM_RIGHT -> Gravity.BOTTOM | Gravity.END;
            case MID_LEFT -> Gravity.CENTER_VERTICAL | Gravity.START;
            case MID_MID -> Gravity.CENTER;
            case MID_RIGHT -> Gravity.CENTER_VERTICAL | Gravity.END;
            case TOP_LEFT -> Gravity.TOP | Gravity.START;
            case TOP_MID -> Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            case TOP_RIGHT -> Gravity.TOP | Gravity.END;
        }; // Default to bottom center

        // Get text justification based on horizontal alignment
        int textJustification = getTextJustification(alignment);

        // Set both positioning gravity and text justification
        mSubtitleTxtView.setGravity3D(gravity, textJustification);
    }

    /**
     * Get text justification based on subtitle alignment according to SRT standards
     * @param alignment The subtitle alignment
     * @return Gravity constant for text justification
     */
    private int getTextJustification(SubtitleAlignment alignment) {
        return switch (alignment) {
            // Left positions (1, 4, 7) - left justify
            case BOTTOM_LEFT, MID_LEFT, TOP_LEFT -> Gravity.START;
            // Right positions (3, 6, 9) - right justify
            case BOTTOM_RIGHT, MID_RIGHT, TOP_RIGHT -> Gravity.END;
            // Center positions (2, 5, 8) - center justify
            case BOTTOM_MID, MID_MID, TOP_MID -> Gravity.CENTER_HORIZONTAL;
        };
    }

    private int mColor;
    private boolean mAdaptiveColor;
    private boolean mOutline;
    private int mUiMode;

    private void displaySubtitle(Subtitle subtitle) {
        mHandler.removeMessages(MSG_DISPLAY_SUBTITLE);
        mHandler.sendMessage(mHandler.obtainMessage(MSG_DISPLAY_SUBTITLE, subtitle));
    }

    private static SubtitleAlignment getAlignment(final String input) {
        SubtitleAlignment alignment = SubtitleAlignment.BOTTOM_MID;
        Matcher subripAlignmentMatch = SUBRIP_ALIGNMENT_TAG.matcher(input);
        if (subripAlignmentMatch.find()) {
            int alignmentInt = Integer.parseInt(subripAlignmentMatch.group(1));
            if (log.isDebugEnabled()) log.debug("getAlignment: input={} -> alignmentInt={}", input, alignmentInt);
            alignment = switch (alignmentInt) {
                case 1 -> SubtitleAlignment.BOTTOM_LEFT;
                case 2 -> SubtitleAlignment.BOTTOM_MID;
                case 3 -> SubtitleAlignment.BOTTOM_RIGHT;
                case 4 -> SubtitleAlignment.MID_LEFT;
                case 5 -> SubtitleAlignment.MID_MID;
                case 6 -> SubtitleAlignment.MID_RIGHT;
                case 7 -> SubtitleAlignment.TOP_LEFT;
                case 8 -> SubtitleAlignment.TOP_MID;
                case 9 -> SubtitleAlignment.TOP_RIGHT;
                default -> alignment;
            };
        }
        return alignment;
    }

    private static String cleanText(final String input) {
        if (input == null || CinemaSubtitleText.isStoryboardOrImageLine(input)) {
            return "";
        }
        // remove space/new lines at end and beginning
        String displayText = CinemaSubtitleText.displayText(input).trim();
        if (displayText.isEmpty()) {
            return "";
        }

        // HtmlCompat collapses raw newlines. Keep each cue line as a separate HTML line.
        displayText = displayText.replace("\n", "<br />");

        // check for .SSA subtitle tags {\ ... }
        // check for WebVTT voice tags <v ...> and </v>
        // Must be done before removing SSA_ANY_TAG, because { } could be inside <v> </v>
        StringBuffer sb = new StringBuffer(displayText.length());
        displayText = replaceAll(displayText, VTT_VOICE_TAG_OPEN, HTML_VTT_VOICE_TAG_OPEN, sb);
        displayText = replaceAll(displayText, VTT_VOICE_TAG_CLOSE, "", sb);
        Matcher ssaTagMatch = SSA_ANY_TAG.matcher(displayText);
        if (ssaTagMatch.find()) {
            // convert color Tag = {\c&H0F0F0F&} ......{\ to html tag
            sb.setLength(0);
            displayText = replaceAll(displayText, SSA_COLOR_TAG, HTML_COLOR_TAG, sb);
            displayText = replaceAll(displayText, SSA_ITALIC_TAG, HTML_ITALIC_TAG, sb);
            displayText = replaceAll(displayText, SSA_BOLD_TAG, HTML_BOLD_TAG, sb);
            displayText = replaceAll(displayText, SSA_UNDERLINE_TAG, HTML_UNDERLINE_TAG, sb);
            displayText = replaceAll(displayText, SSA_STRIKETHROUGH_TAG, HTML_STRIKETHROUGH_TAG, sb);
            displayText = replaceAll(displayText, SSA_ANY_TAG, "", sb);
        }
        return displayText;
    }

    /**
     * Behaves like String.replaceAll() but takes Pattern and a StringBuffer rather than recreating them all the time
     * @param input String that needs replacements
     * @param pattern RegEx to find in input
     * @param replacement String (may contain $1, $2, ...) that replaces the match
     * @param buffer a StringBuffer this method may use
     * @return the resulting String
     */
    private static String replaceAll(String input, Pattern pattern, String replacement, StringBuffer buffer) {
        buffer.setLength(0);
        Matcher match = pattern.matcher(input);
        while (match.find()) {
            match.appendReplacement(buffer, replacement);
        }
        match.appendTail(buffer);
        return buffer.toString();
    }

    public int getColor() {
        return mColor;
    }

    public boolean getOutlineState() { return mOutlineLevel > 0 || mOutline; }

    private int mOutlineLevel = 0;
    private int mOutlineColor = android.graphics.Color.BLACK;

    public int getOutlineLevel() { return mOutlineLevel; }
    public int getOutlineColor() { return mOutlineColor; }

    public void setOutlineState(boolean outline) {
        setOutlineLevel(outline ? (mOutlineLevel > 0 ? mOutlineLevel : 2) : 0);
    }

    public void setOutlineLevel(int level) {
        mOutlineLevel = Math.max(0, Math.min(3, level));
        mOutline = mOutlineLevel > 0;
        if (mSubtitleTxtView != null) {
            mSubtitleTxtView.setOutlineLevel(mOutlineLevel);
        }
    }

    public void setOutlineColor(int color) {
        mOutlineColor = com.meedx.providers.UnifiedSubtitleConfig.normalizeOutlineColor(color);
        if (mSubtitleTxtView != null) {
            mSubtitleTxtView.setOutlineColor(mOutlineColor);
        }
    }

    public void setUIMode(int uiMode) {
        mUiMode = uiMode;
        if(mSubtitleTxtView!=null)
            mSubtitleTxtView.setUIMode(uiMode);
    }

    private static final long MIN_CUE_CHECK_MS = 4;
    private static final long MAX_CUE_CHECK_MS = 12;

    private record TimedCue(Subtitle subtitle, long startMs, long endMs) {}

    // Preserve event order, including empty cues that clear the display at their timestamp.
    private final ArrayDeque<TimedCue> pendingCues = new ArrayDeque<>();
    private final Runnable subtitleTick = this::updateTimedSubtitle;
    private Player subtitlePlayer;
    private TimedCue activeCue;
    private boolean seeking;
    private boolean paused;
    private boolean embeddedCueTrack;
    private long displayFrameMs;

    private void updateTimedSubtitle() {
        updateTimedSubtitle(false);
    }

    private void updateTimedSubtitle(boolean force) {
        mHandler.removeCallbacks(subtitleTick);
        if (mSubtitleLayout == null || seeking || (!force && paused) || subtitlePlayer == null
                || (activeCue == null && pendingCues.isEmpty())) return;
        if (!force && !subtitlePlayer.isPlaying()) {
            mHandler.postDelayed(subtitleTick, MAX_CUE_CHECK_MS);
            return;
        }
        long positionMs = cueClockMs(subtitlePlayer.getCurrentPosition(),
                embeddedCueTrack && !paused ? displayFrameMs : 0);
        TimedCue next;
        while ((next = pendingCues.peekFirst()) != null && positionMs >= next.startMs()) {
            pendingCues.removeFirst();
            activeCue = next.endMs() > positionMs ? next : null;
        }
        if (activeCue != null && positionMs >= activeCue.endMs()) activeCue = null;
        setDisplayedSubtitle(activeCue != null ? activeCue.subtitle() : null);

        long boundaryMs = activeCue != null ? activeCue.endMs() : Long.MAX_VALUE;
        if (next != null) boundaryMs = Math.min(boundaryMs, next.startMs());
        if (!paused && boundaryMs != Long.MAX_VALUE) {
            mHandler.postDelayed(subtitleTick, cueCheckDelayMs(boundaryMs, positionMs));
        }
    }

    static long cueClockMs(long playbackMs, long displayLeadMs) {
        return playbackMs + displayLeadMs;
    }

    static long cueCheckDelayMs(long boundaryMs, long positionMs) {
        return Math.max(MIN_CUE_CHECK_MS, Math.min(MAX_CUE_CHECK_MS, boundaryMs - positionMs));
    }

    private void setDisplayedSubtitle(Subtitle subtitle) {
        if (currentSubtitle == subtitle) return;
        mHandler.removeMessages(MSG_DISPLAY_SUBTITLE);
        if (currentSubtitle != null) removeView(currentSubtitle);
        currentSubtitle = subtitle;
        if (subtitle != null) displayView(subtitle);
    }

    public SubtitleManager(Context context, ViewGroup playerView, WindowManager window, boolean forbidWindow) {
        mContext = context;
        mPlayerView = playerView;
        mWindow = window;
        mRes = context.getResources();
        mForbidWindow = forbidWindow;
        mSubtitlePosHintDrawable = ContextCompat.getDrawable(context, com.archos.mediacenter.video.R.drawable.subtitle_baseline);
    }

    public void setScreenSize(int displayWidth, int displayHeight) {
        if (log.isDebugEnabled()) log.debug("setScreenSize: {}x{} mIsSubtitleGfx={}, mSubtitleLayout={}", displayWidth, displayHeight, mIsSubtitleGfx, (mSubtitleLayout == null ? "null" : "not null"));
        mScreenWidth = displayWidth;
        mScreenHeight = displayHeight;
        float refreshRate = mWindow == null ? 0 : mWindow.getDefaultDisplay().getRefreshRate();
        displayFrameMs = refreshRate > 0 ? Math.min(20, Math.round(1000f / refreshRate)) : 0;
        if (mSubtitleLayout != null) {
            // reset layout params to get full screen text subs since before it could have been gfx subs with different layout
            ViewGroup.LayoutParams lp = mSubtitleLayout.getLayoutParams();
            lp.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
            mPlayerView.updateViewLayout(mSubtitleLayout, lp);
        }
        if (currentSubtitle != null) displaySubtitle(currentSubtitle); // redisplay when changing screen size or video surface format
        if(mSubtitleTxtView!=null) mSubtitleTxtView.setScreenSize(displayWidth, displayHeight);
        setSize(mSubtitleSize);
        updateSubtitleLayout();
    }

    public void updateSubtitleLayout() {
        if (log.isDebugEnabled()) log.debug("updateSubtitleLayout");
        // surface change redisplay sub to adjust surface size
        if (! isFirstTime) adjustView();
        if (currentSubtitle != null) {
            displaySubtitle(currentSubtitle);
        }
    }
    
    public void setUIExternalSurface(Surface uiSurface) {
        if (log.isDebugEnabled()) log.debug("setUIExternalSurface {}", uiSurface);
        mUiSurface = uiSurface;
        if (mSubtitleGfxView != null) {
            mSubtitleGfxView.setRenderingSurface(uiSurface);
            if (log.isDebugEnabled()) log.debug("setUIExternalSurface setRenderingSurface for mSubtitleGfxView");
        }
        if (mSubtitleTxtView != null)
            mSubtitleTxtView.setRenderingSurface(uiSurface);
        if (mSubtitleSpacer != null)
            mSubtitleSpacer.setRenderingSurface(uiSurface);
    }

    private void attachWindow() {
        SharedPreferences mPreferences = PreferenceManager.getDefaultSharedPreferences(mContext);
        if (mPreferences != null) mFullScreenWithCutout = mPreferences.getBoolean("enable_cutout_mode_short_edges", true);
        if (mSubtitleLayout != null) return;
        LayoutInflater inflater = (LayoutInflater) mContext.getSystemService(Context.LAYOUT_INFLATER_SERVICE);
        mSubtitleLayout = inflater.inflate(R.layout.subtitle_layout, mPlayerView, false);
        mSubtitleSpacer = (SubtitleSpacerView) mSubtitleLayout.findViewById(R.id.subtitle_spacer);
        mSubtitleGfxView = (SubtitleGfxView) mSubtitleLayout.findViewById(R.id.subtitle_gfx_view);
        mSubtitleTxtView = (Subtitle3DTextView) mSubtitleLayout.findViewById(R.id.subtitle_txt_view);
        mSubtitleTxtView.setScreenSize(mScreenWidth, mScreenHeight);
        mSubtitleTxtView.setUIMode(mUiMode);
        mSubtitleSpacerParams = mSubtitleSpacer.getLayoutParams();
        if (log.isDebugEnabled()) log.debug("attachWindow: mSubtitleSpacerParams.height={}", mSubtitleSpacerParams.height);
        mSubtitleSpacerParams.height = mSubtitleEvadedVPos;
        setUIExternalSurface(mUiSurface);

        if (mSubtitleLayout != null) {
            mRootView = mSubtitleLayout.getRootView();
            // note OnApplyWindowInsetsListener does not update when navigation bar fades away, OnGlobalLayoutListener or addOnPreDrawListener are constantly triggering -> only setOnSystemUiVisibilityChangeListener works
            // however setOnSystemUiVisibilityChangeListener is unreliable on Android 6.0 thus use addOnLayoutChangeListener
            // in reality we need to do combination of setOnApplyWindowInsetsListener to get insets but not updated when UI mode changes and thus combine with setOnSystemUiVisibilityChangeListener

            // insets observer is needed for rotation
            mSubtitleLayout.setOnApplyWindowInsetsListener((v, insets) -> {
                if (log.isDebugEnabled()) log.debug("attachWindow, onApplyWindowInsetsListener, mIsSubtitleGfx={}", mIsSubtitleGfx);
                if (! isFirstTime) adjustView();
                return insets;
            });

            // ui visibility listener is needed for UI mode changes
            mRootView.setOnSystemUiVisibilityChangeListener(visibility -> {
                mNavigationBarShowing = (visibility & View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) == 0;
                mSystemBarShowing = (visibility & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0;
                mActionBarShowing = (visibility & View.SYSTEM_UI_FLAG_LOW_PROFILE) == 0;
                mIsNavBarOnBottom = MiscUtils.isNavigationBarOnBottom(mRootView, mContext);
                mIsGestureAreaShowing = MiscUtils.isGestureAreaDisplayed(mContext);
                mGestureAreaHeight = MiscUtils.getGestureAreaHeight(mContext);
                if (log.isDebugEnabled()) log.debug("attachWindow, setOnSystemUiVisibilityChangeListener: mNavigationBarShowing={}, mSystemBarShowing={}, mActionBarShowing={}, mControlBarShowing={}, mIsNavBarOnBottom={}, mIsGestureAreaShowing={}",
                        mNavigationBarShowing, mSystemBarShowing, mActionBarShowing, PlayerController.isControlBarShowing(), mIsNavBarOnBottom, mIsGestureAreaShowing);
                // extra parameters injected for subtitles handling that need to be shifted up above controlBar of playerController if the mSubtitleEvadedVPos is not shifting them already above
                if (! isFirstTime) adjustView();
            });

        }

        mPlayerView.addView(mSubtitleLayout, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        mSubtitleLayout.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (b - t != oldB - oldT) updateVerticalSpacer();
        });
        updateVerticalSpacer();
    }

    private void adjustView() {
        if (!mIsSubtitleGfx && TVUtils.isTV(mContext)) {
            ViewGroup.LayoutParams params = mSubtitleLayout.getLayoutParams();
            if (params instanceof ViewGroup.MarginLayoutParams margins
                    && (margins.bottomMargin != 0 || margins.topMargin != 0
                        || params.height != LayoutParams.MATCH_PARENT)) {
                margins.topMargin = 0;
                margins.bottomMargin = 0;
                params.height = LayoutParams.MATCH_PARENT;
                mSubtitleLayout.setLayoutParams(params);
            }
            updateVerticalSpacer();
            return;
        }
        // strategy is videoView avoids cutout if not in fullscreen
        // adjust subtitle text height (bottom/top) to avoid system bars and playerController bar only if text subtitle but not left/right
        boolean avoidCutout = ! mFullScreenWithCutout;
        boolean isFloatingPlayer = Player.sPlayer != null && Player.sPlayer.isFloatingPlayer();
        // Player.sPlayer.getSurfaceControllerWidth(), Player.sPlayer.getSurfaceControllerHeight() is for the videoView but virtualScreen is larger
        // do not apply globalShift if in floating player mode
        if (log.isDebugEnabled()) log.debug("adjustView: mIsSubtitleGfx={}", mIsSubtitleGfx);
        MiscUtils.adjustViewLayoutForInsets(mContext, mRootView, mSubtitleLayout, "mSubtitleLayout",
                mNavigationBarShowing, mSystemBarShowing, mActionBarShowing, PlayerController.isControlBarShowing(), mIsNavBarOnBottom, mIsGestureAreaShowing,
                (! mIsSubtitleGfx && PlayerController.isControlBarShowing() ? PlayerController.getControlBarCurrentHeight() : 0), (mIsSubtitleGfx ? 0 :mSubtitleEvadedVPos),
                false, ! mIsSubtitleGfx, false, ! mIsSubtitleGfx,
                avoidCutout, avoidCutout, avoidCutout, avoidCutout, ! mIsSubtitleGfx, mIsSubtitleGfx && ! isFloatingPlayer);
    }

    private void detachWindow() {
        if (mSubtitleLayout == null)
            return;
        if (log.isDebugEnabled()) log.debug("detachWindow");
        mPlayerView.removeView(mSubtitleLayout);
        mSubtitleLayout = null;
    }

    public void start() {
        attachWindow();
    }

    public void stop() {
        clear();
        seeking = false;
        paused = false;
        detachWindow();
    }

    public void clear() {
        mHandler.removeCallbacks(subtitleTick);
        mHandler.removeMessages(MSG_DISPLAY_SUBTITLE);
        pendingCues.clear();
        activeCue = null;
        subtitlePlayer = null;
        if (mSubtitleLayout != null) setDisplayedSubtitle(null);
    }

    private boolean phoneBackground;
    private int phoneBgOpacity = 75;

    public void setPhoneBackground(boolean enabled) {
        setPhoneBackground(enabled, phoneBgOpacity);
    }

    public void setPhoneBackground(boolean enabled, int opacityPercent) {
        phoneBackground = enabled;
        phoneBgOpacity = com.meedx.providers.UnifiedSubtitleConfig.normalizeBgOpacity(opacityPercent);
        if (mSubtitleLayout != null) {
            mSubtitleLayout.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        }
        if (mSubtitleTxtView != null) {
            mSubtitleTxtView.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            mSubtitleTxtView.setSubtitleBackground(phoneBackground, phoneBgOpacity);
        }
    }

    public int getPhoneBgOpacity() {
        return phoneBgOpacity;
    }

    public boolean isPhoneBackground() {
        return phoneBackground;
    }

    public void togglePhoneBackground() {
        setPhoneBackground(!phoneBackground, phoneBgOpacity);
    }

    public boolean isPhoneVisible() {
        return mSubtitleLayout == null || mSubtitleLayout.getVisibility() == View.VISIBLE;
    }

    public void setPhoneVisibility(boolean visible) {
        if (mSubtitleLayout != null) {
            mSubtitleLayout.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        }
    }

    public void togglePhoneVisibility() {
        setPhoneVisibility(!isPhoneVisible());
    }

    public int getSize() {
        return mSubtitleSize;
    }

    public int getVerticalPosition() {
        return mSubtitleVPos;
    }
    
    /**
     * Translates size to a usable size for TextView.SetTextSize()
     * 
     * @param size 0..100 so we can use default slidebar values
     * @return float between TXT_SIZE_MIN and TXT_SIZE_MAX
     */
    public static float calcTextSize(int size) {
        int tmp = size;
        if (tmp > 100)
            tmp = 100;
        if (tmp < 0)
            tmp = 0;
        return (tmp / 100f) * TXT_SIZE_RANGE + TXT_SIZE_MIN;
    }

    /**
     * @param size expects Number 0..100
     */
    public void setSize(int size) {
        if (log.isDebugEnabled()) log.debug("setSize: {}", size);
        mSubtitleSize = size;
        if (mSubtitleGfxView != null) {
            mSubtitleGfxView.setSize(size, mScreenWidth, mScreenHeight);
        }
        if (mSubtitleTxtView != null) {
            mSubtitleTxtView.setTextSize(calcTextSize(size));
        }
    }

    public boolean isGraphicSubtitle(){return mIsSubtitleGfx;}
    public boolean textBounds(android.graphics.Rect bounds){return mSubtitleTxtView!=null&&mSubtitleTxtView.textBounds(bounds);}
    public void setAdaptiveColor(boolean enabled,int color){boolean wasAdaptive=mAdaptiveColor;mAdaptiveColor=enabled;if(mSubtitleTxtView!=null){mSubtitleTxtView.setAdaptiveColor(enabled,color);if(!enabled&&wasAdaptive)mSubtitleTxtView.setTextColor(mColor);}}
    public void setColor(int color){
        if (log.isDebugEnabled()) log.debug("setColor: {}", color);
        mColor = color;
        if (mSubtitleTxtView != null && !mAdaptiveColor) {
            mSubtitleTxtView.setTextColor(color);
        }
    }

    /**
     * Animates the Alpha
     * @param fadeIn true to fade in, false to fade out
     */
    public void fadeSubtitlePositionHint (boolean fadeIn) {
        if (log.isDebugEnabled()) log.debug("fadeSubtitlePositionHint: {}", fadeIn);
        if (mSubtitleSpacer == null)
            return;
        if (fadeIn) {
            mSubtitleSpacer.animate().alpha(1).setDuration(100);
        } else {
            mSubtitleSpacer.animate().alpha(0).setDuration(500);
        }
    }

    /**
     * after you enable this you need to call fadeSubtitlePositionHint(true)
     * otherwise the Alpha of the Drawable stays at 0
     * @param show 
     */
    public void setShowSubtitlePositionHint (boolean show) {
        if (log.isDebugEnabled()) log.debug("setShowSubtitlePositionHint: {}", show);
        if (mSubtitleSpacer == null)
            return;
        mSubtitleSpacer.setAlpha(0);
        if (show) {
            mSubtitleSpacer.setBackground(mSubtitlePosHintDrawable);
        } else {
            mSubtitleSpacer.setBackground(null);
        }
    }

    public void setVerticalPosition(int position) {
        mSubtitleVPos = position;
        updateVerticalSpacer();
    }

    private void updateVerticalSpacer() {
        if (mIsSubtitleGfx && SubtitleGfxView.RECT_COORDINATES) {
            mSubtitleEvadedVPos = 0;
        } else {
            int height = mSubtitleLayout != null && mSubtitleLayout.getHeight() > 0
                    ? mSubtitleLayout.getHeight() : mScreenHeight;
            mSubtitleEvadedVPos = SubtitleTextView.bottomInsetPx(mContext, height, mSubtitleVPos);
            if (TVUtils.isTV(mContext)
                    && PlayerController.isControlBarShowing()) {
                mSubtitleEvadedVPos = Math.max(mSubtitleEvadedVPos, PlayerController.getControlBarCurrentHeight());
            }
        }
        if (mSubtitleSpacer == null || mSubtitleSpacerParams.height == mSubtitleEvadedVPos) return;
        mSubtitleSpacerParams.height = mSubtitleEvadedVPos;
        mSubtitleSpacer.setLayoutParams(mSubtitleSpacerParams);
    }

    public void onOffsetChanged(long offsetChangeMs) {
        if (activeCue != null) {
            pendingCues.addFirst(activeCue);
            activeCue = null;
        }
        int cueCount = pendingCues.size();
        for (int i = 0; i < cueCount; i++) {
            TimedCue cue = pendingCues.removeFirst();
            pendingCues.addLast(new TimedCue(cue.subtitle(),
                    cue.startMs() + offsetChangeMs, cue.endMs() + offsetChangeMs));
        }
        setDisplayedSubtitle(null);
        updateTimedSubtitle(true);
    }

    public void addSubtitle(Subtitle subtitle) {
        addSubtitle(subtitle, Player.sPlayer);
    }

    public void addSubtitle(Subtitle subtitle, Player player) {
        addSubtitle(subtitle, player, false);
    }

    void addSubtitle(Subtitle subtitle, Player player, boolean embedded) {
        if (Looper.myLooper() != mHandler.getLooper()) {
            mHandler.post(() -> addSubtitle(subtitle, player, embedded));
            return;
        }
        if (mSubtitleLayout == null || subtitle == null) return;
        if (!subtitle.isTimed()) {
            clear();
            if (subtitle.getText() != null) setDisplayedSubtitle(subtitle);
            return;
        }
        if (player == null) return;
        subtitlePlayer = player;
        embeddedCueTrack = embedded;
        // AVOS has already accounted for the user offset in this timestamp.
        long startMs = player.getSubtitleCueStartMs(subtitle, player.getCurrentPosition());
        long endMs = startMs + player.getSubtitleCueDurationMs(subtitle);
        pendingCues.addLast(new TimedCue(subtitle, startMs, endMs));
        updateTimedSubtitle();
    }

    public void onPlay() {
        paused = false;
        updateTimedSubtitle();
    }

    public void onPause() {
        paused = true;
        mHandler.removeCallbacks(subtitleTick);
    }

    public void onSeekStart(int pos) {
        seeking = true;
        clear();
    }

    public void onSeekComplete() {
        seeking = false;
        updateTimedSubtitle();
    }
}
