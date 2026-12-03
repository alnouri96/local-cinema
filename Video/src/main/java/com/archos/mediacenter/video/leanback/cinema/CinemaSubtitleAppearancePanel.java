package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.SubtitleTextView;
import com.meedx.providers.UnifiedSubtitleConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.arabic;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.subtitleDialog;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.dp;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.label;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.rounded;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.text;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.widenSubtitleDialog;

/**
 * Single Unified Subtitle Appearance & Timing Panel shared identically across:
 * - Main Settings / Unified Subtitle Settings (SubsourceSettingsActivity / CinemaSettingsActivity)
 * - Movie Details, Series Details & Add-on Episodes (via CinemaSubtitleHubDialog)
 * - Live Playback in Native Player (PlayerActivity) & Adaptive HLS/Torrent Player (CinemaHlsActivity)
 *
 * Features:
 * - WYSIWYG Live Bilingual Preview (Arabic + English) powered by SubtitleTextView
 * - Compact Color Picker button opening CinemaSubtitleColorPickerDialog (9 colors)
 * - Word-bounded Dark Background toggle + 0%..100% Opacity stepper (10% steps)
 * - Unified Outline / Stroke card combining Size (None/Thin/Medium/Thick) + Color (5 colors)
 * - Dedicated Subtitle Timing row with automatic translucent menu mode during live playback
 *   so video & live captions remain clearly visible behind the controls until Back restores full opacity.
 */
public final class CinemaSubtitleAppearancePanel {

    public static final class Config {
        public boolean insideHub;
        public boolean appearanceOnly;
        public boolean livePlayback;
        public boolean hasExplicitState;
        public long initialDelayMs;
        public int initialSize = 36;
        public int initialVpos = 64;
        public int initialColor = UnifiedSubtitleConfig.DEFAULT_TEXT_COLOR;
        public boolean initialOpaqueBg = false;
        public int initialBgOpacity = 70;
        public int initialOutlineLevel = 0;
        public int initialOutlineColor = Color.BLACK;
        public boolean initialVisible = true;
        public CinemaSubtitleHubDialog.StyleCallback styleCallback;
        public Runnable onOpenLiveTimingOverlay;
    }

    public static final class Handle {
        public final View firstFocusable;
        private AlertDialog hostDialog;
        private Drawable originalWindowBg;
        private float originalDimAmount = 0.6f;
        private boolean translucentTimingActive;
        private final List<View> nonTimingViews = new ArrayList<>();
        private Runnable restoreUiCallback;

        Handle(View firstFocusable) {
            this.firstFocusable = firstFocusable;
        }

        /** Binds the hosting AlertDialog so Live Timing adjustments can make menus translucent over video. */
        public void attachHostDialog(AlertDialog dlg, List<View> externalSiblingViews) {
            this.hostDialog = dlg;
            if (externalSiblingViews != null) {
                for (View v : externalSiblingViews) {
                    if (v != null && !nonTimingViews.contains(v)) {
                        nonTimingViews.add(v);
                    }
                }
            }
            if (dlg == null) return;
            dlg.setOnKeyListener((d, keyCode, event) -> {
                if (translucentTimingActive
                        && (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE || keyCode == KeyEvent.KEYCODE_BUTTON_B)) {
                    if (event.getAction() == KeyEvent.ACTION_UP) {
                        setTranslucentTimingMode(false);
                    }
                    return true;
                }
                return false;
            });
        }

        void setTranslucentTimingMode(boolean active) {
            if (hostDialog == null || translucentTimingActive == active) return;
            translucentTimingActive = active;
            Window win = hostDialog.getWindow();
            if (win != null) {
                if (active) {
                    if (originalWindowBg == null && win.getDecorView() != null) {
                        originalWindowBg = win.getDecorView().getBackground();
                    }
                    WindowManager.LayoutParams lp = win.getAttributes();
                    originalDimAmount = lp.dimAmount;
                    lp.dimAmount = 0.04f;
                    win.setAttributes(lp);
                    win.setBackgroundDrawable(rounded(0x300a0a0b, dp(hostDialog.getContext(), 16), CinemaSettingsStyle.EDGE));
                } else {
                    WindowManager.LayoutParams lp = win.getAttributes();
                    lp.dimAmount = originalDimAmount;
                    win.setAttributes(lp);
                    if (originalWindowBg != null) {
                        win.setBackgroundDrawable(originalWindowBg);
                    } else {
                        win.setBackgroundDrawableResource(R.drawable.cinema_subtitle_hub_glass);
                    }
                }
            }
            float targetAlpha = active ? 0.10f : 1.0f;
            for (View v : nonTimingViews) {
                if (v != null) v.animate().alpha(targetAlpha).setDuration(140).start();
            }
            if (restoreUiCallback != null) restoreUiCallback.run();
        }
    }

    private CinemaSubtitleAppearancePanel() {}

    /** Builds a default StyleCallback that reads/writes directly to UnifiedSubtitleConfig + TV prefs + Phone sync. */
    public static CinemaSubtitleHubDialog.StyleCallback defaultConfigStyleCallback(Activity activity) {
        return (action, value) -> {
            if (activity == null || action == null) return;
            int sz = UnifiedSubtitleConfig.textSize(activity);
            int vp = UnifiedSubtitleConfig.vpos(activity);
            int col = UnifiedSubtitleConfig.textColor(activity);
            boolean bg = UnifiedSubtitleConfig.opaqueBg(activity);
            int bgOp = UnifiedSubtitleConfig.bgOpacity(activity);
            int outLvl = UnifiedSubtitleConfig.outlineLevel(activity);
            int outCol = UnifiedSubtitleConfig.outlineColor(activity);
            long del = UnifiedSubtitleConfig.defaultDelayMs(activity);
            switch (action) {
                case "size" -> sz = Math.max(18, Math.min(80, sz + value));
                case "position" -> vp = Math.max(16, Math.min(200, vp + value));
                case "color" -> col = value;
                case "background" -> bg = !bg;
                case "bg_opacity" -> {
                    bgOp = value >= 0
                            ? UnifiedSubtitleConfig.normalizeBgOpacity(value)
                            : UnifiedSubtitleConfig.nextBgOpacity(bgOp);
                    bg = bgOp > 0;
                }
                case "outline" -> outLvl = value >= 0
                        ? Math.max(0, Math.min(3, value))
                        : UnifiedSubtitleConfig.nextOutlineLevel(outLvl);
                case "outline_color" -> {
                    outCol = UnifiedSubtitleConfig.normalizeOutlineColor(value);
                    if (outLvl == 0) outLvl = 2;
                }
                case "delay" -> del = Math.max(-30000L, Math.min(30000L, del + value));
                case "delay_reset" -> del = 0L;
                case "reset" -> {
                    sz = 36;
                    vp = 64;
                    col = UnifiedSubtitleConfig.DEFAULT_TEXT_COLOR;
                    bg = false;
                    bgOp = 70;
                    outLvl = 0;
                    outCol = Color.BLACK;
                    del = 0L;
                }
                default -> { return; }
            }
            UnifiedSubtitleConfig.saveAppearance(activity, sz, vp, col, bg, bgOp, outLvl, outCol, del);
            CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(activity);
        };
    }

    /** Opens the standalone Unified Subtitle Appearance & Timing dialog (used in Settings). */
    public static AlertDialog showStandaloneDialog(Activity a, Runnable onDismissed) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return null;
        CinemaSubtitleSyncBridge.ensureBootstrapped(a);
        boolean ar = arabic(a);

        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.setPadding(dp(a, 18), dp(a, 10), dp(a, 18), dp(a, 14));
        scroll.addView(body);

        Config cfg = new Config();
        cfg.livePlayback = false;
        cfg.styleCallback = defaultConfigStyleCallback(a);

        final AlertDialog[] dlgRef = {null};
        Handle handle = attach(a, body, cfg, () -> dlgRef[0]);

        AlertDialog dlg = subtitleDialog(a)
                .setTitle(label(a, "مظهر وموضع وتوقيت الترجمة", "Subtitle Appearance, Position & Timing"))
                .setView(scroll)
                .setPositiveButton(label(a, "تم", "Done"), null)
                .create();
        dlgRef[0] = dlg;
        handle.attachHostDialog(dlg, null);
        dlg.setOnShowListener(d -> {
            widenSubtitleDialog(dlg.getWindow());
            if (handle.firstFocusable != null) handle.firstFocusable.requestFocus();
        });
        dlg.setOnDismissListener(d -> {
            CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
            if (onDismissed != null) onDismissed.run();
        });
        dlg.show();
        return dlg;
    }

    /** Attaches the complete Unified Appearance & Timing section to {@code parent}. */
    public static Handle attach(
            Activity a,
            LinearLayout parent,
            Config cfg,
            java.util.function.Supplier<AlertDialog> hostDialogSupplier) {
        boolean ar = arabic(a);
        boolean compact = cfg.insideHub;
        CinemaSubtitleHubDialog.StyleCallback hostCallback = cfg.styleCallback != null
                ? cfg.styleCallback : defaultConfigStyleCallback(a);

        final boolean[] editingSecondary = {false};
        CinemaSubtitleHubDialog.StyleCallback cb = (action, value) -> {
            if (editingSecondary[0] && !action.equals("visible") && !action.startsWith("delay")) {
                UnifiedSubtitleConfig.changeSecondaryAppearance(a, action, value);
                CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                hostCallback.onAction("appearance_refresh", 0);
            } else {
                hostCallback.onAction(action, value);
            }
        };

        TextView headingTv = text(a, compact ? 12 : 13, true);
        headingTv.setText(cfg.appearanceOnly ? label(a, "مظهر الترجمة", "Subtitle Appearance")
                : label(a, "المظهر الفوري والتوقيت", "Live Appearance & Timing"));
        headingTv.setTextColor(CinemaSettingsStyle.GOLD);
        headingTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        headingTv.setPaddingRelative(dp(a, compact ? 3 : 4), dp(a, compact ? 6 : 8),
                dp(a, compact ? 3 : 4), dp(a, compact ? 4 : 6));
        parent.addView(headingTv);

        final int[] sizeState = {cfg.hasExplicitState && cfg.initialSize > 0
                ? cfg.initialSize : UnifiedSubtitleConfig.textSize(a)};
        final int[] vposState = {cfg.hasExplicitState && cfg.initialVpos > 0
                ? cfg.initialVpos : UnifiedSubtitleConfig.vpos(a)};
        final int[] colorState = {cfg.hasExplicitState
                ? cfg.initialColor : UnifiedSubtitleConfig.textColor(a)};
        final boolean[] bgState = {cfg.hasExplicitState
                ? cfg.initialOpaqueBg : UnifiedSubtitleConfig.opaqueBg(a)};
        final int[] bgOpacityState = {cfg.hasExplicitState
                ? UnifiedSubtitleConfig.normalizeBgOpacity(cfg.initialBgOpacity)
                : UnifiedSubtitleConfig.bgOpacity(a)};
        final int[] outlineLevelState = {cfg.hasExplicitState
                ? Math.max(0, Math.min(3, cfg.initialOutlineLevel))
                : UnifiedSubtitleConfig.outlineLevel(a)};
        final int[] outlineColorState = {cfg.hasExplicitState
                ? UnifiedSubtitleConfig.normalizeOutlineColor(cfg.initialOutlineColor)
                : UnifiedSubtitleConfig.outlineColor(a)};
        final boolean[] visibleState = {cfg.hasExplicitState ? cfg.initialVisible : true};
        final long[] delayState = {cfg.hasExplicitState
                ? cfg.initialDelayMs : UnifiedSubtitleConfig.defaultDelayMs(a)};

        // 1. Live Bilingual WYSIWYG Preview Box
        LinearLayout previewFrame = new LinearLayout(a);
        previewFrame.setOrientation(LinearLayout.VERTICAL);
        previewFrame.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        previewFrame.setBackground(rounded(CinemaSettingsStyle.CANVAS, dp(a, 10), CinemaSettingsStyle.EDGE));
        previewFrame.setPadding(dp(a, compact ? 11 : 14), dp(a, compact ? 7 : 10),
                dp(a, compact ? 11 : 14), 0);
        int previewHeight = dp(a, compact ? 102 : 116);
        LinearLayout.LayoutParams frameLp = new LinearLayout.LayoutParams(-1, previewHeight);
        frameLp.bottomMargin = dp(a, compact ? 7 : 10);

        LinearLayout previewPill = new LinearLayout(a);
        previewPill.setOrientation(LinearLayout.VERTICAL);
        previewPill.setGravity(Gravity.CENTER);
        previewPill.setBackgroundColor(Color.TRANSPARENT);

        SubtitleTextView previewAr = new SubtitleTextView(a);
        previewAr.setText(a.getString(R.string.cinema_sub_preview_ar));
        previewAr.setTypeface(Typeface.DEFAULT_BOLD);
        previewAr.setGravity(Gravity.CENTER);
        previewAr.setMaxLines(2);
        previewPill.addView(previewAr, new LinearLayout.LayoutParams(-2, -2));

        SubtitleTextView previewEn = new SubtitleTextView(a);
        previewEn.setText(a.getString(R.string.cinema_sub_preview_en));
        previewEn.setTypeface(Typeface.DEFAULT_BOLD);
        previewEn.setGravity(Gravity.CENTER);
        previewEn.setMaxLines(2);
        LinearLayout.LayoutParams enLp = new LinearLayout.LayoutParams(-2, -2);
        enLp.topMargin = dp(a, 2);
        previewPill.addView(previewEn, enLp);

        TextView previewHiddenTv = text(a, 13, true);
        previewHiddenTv.setText(a.getString(R.string.cinema_sub_preview_hidden));
        previewHiddenTv.setTextColor(CinemaSettingsStyle.MUTED);
        previewHiddenTv.setGravity(Gravity.CENTER);
        previewHiddenTv.setVisibility(View.GONE);

        previewFrame.addView(previewPill, new LinearLayout.LayoutParams(-2, -2));
        previewFrame.addView(previewHiddenTv, new LinearLayout.LayoutParams(-2, -2));
        parent.addView(previewFrame, frameLp);

        final Runnable[] refreshUi = {null};
        final Handle[] handleHolder = {null};
        final UnifiedSubtitleConfig.Appearance[] primaryState = {null};
        final TextView[] trackButton = {null};
        java.util.function.Supplier<UnifiedSubtitleConfig.Appearance> current = () ->
                new UnifiedSubtitleConfig.Appearance(sizeState[0], vposState[0], colorState[0],
                        bgState[0], bgOpacityState[0], outlineLevelState[0], outlineColorState[0]);
        java.util.function.Consumer<UnifiedSubtitleConfig.Appearance> loadStyle = style -> {
            sizeState[0] = style.size();
            vposState[0] = style.vpos();
            colorState[0] = style.color();
            bgState[0] = style.opaqueBg();
            bgOpacityState[0] = style.bgOpacity();
            outlineLevelState[0] = style.outline();
            outlineColorState[0] = style.outlineColor();
        };

        Runnable exitTranslucentIfActive = () -> {
            if (handleHolder[0] != null && handleHolder[0].translucentTimingActive) {
                handleHolder[0].setTranslucentTimingMode(false);
            }
        };

        LinearLayout trackRow = chipRow(a, parent);
        trackButton[0] = addActionChip(a, trackRow, "", 1f, () -> {
            if (!editingSecondary[0]) primaryState[0] = current.get();
            editingSecondary[0] = !editingSecondary[0];
            loadStyle.accept(editingSecondary[0] ? UnifiedSubtitleConfig.appearance(a, true) : primaryState[0]);
            refreshUi[0].run();
        }, exitTranslucentIfActive);
        trackButton[0].setOnFocusChangeListener((view, focused) -> {
            if (focused) exitTranslucentIfActive.run();
            styleTrackTarget(a, trackButton[0], editingSecondary[0]);
        });
        addActionChip(a, trackRow, label(a, "الأنماط", "Presets"), 1f, () -> subtitleDialog(a)
                .setTitle(label(a, "أنماط الترجمة", "Subtitle Presets"))
                .setItems(UnifiedSubtitleConfig.appearancePresetLabels(ar), (d, index) -> {
                    var style = UnifiedSubtitleConfig.appearancePreset(index, editingSecondary[0]);
                    UnifiedSubtitleConfig.saveAppearance(a, editingSecondary[0], style);
                    loadStyle.accept(style);
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    hostCallback.onAction("appearance_refresh", 0);
                    refreshUi[0].run();
                }).show(), exitTranslucentIfActive);

        // 2. Row 1: Visibility (if live playback) + Compact Color Picker Button + Font Size + Vertical Position
        LinearLayout row1 = chipRow(a, parent);
        View firstFocus;

        TextView visibleChip = null;
        if (cfg.livePlayback) {
            visibleChip = addStatefulChip(a, row1, "", 1.1f,
                    () -> visibleState[0],
                    () -> {
                        exitTranslucentIfActive.run();
                        visibleState[0] = !visibleState[0];
                        cb.onAction("visible", 0);
                        if (refreshUi[0] != null) refreshUi[0].run();
                    }, exitTranslucentIfActive);
        }

        ColorPickerButtonRef textColorBtn = addColorPickerButton(a, row1, 1.45f, () -> {
            exitTranslucentIfActive.run();
        });
        textColorBtn.root.setOnClickListener(v -> {
            exitTranslucentIfActive.run();
            CinemaSubtitleColorPickerDialog.showTextColorPicker(a, colorState[0], picked -> {
                colorState[0] = picked;
                cb.onAction("color", picked);
                if (refreshUi[0] != null) refreshUi[0].run();
            }, textColorBtn.root);
        });

        firstFocus = visibleChip != null ? visibleChip : textColorBtn.root;

        TextView sizeMinusChip = addActionChip(a, row1, "A−", 0.7f, () -> {
            exitTranslucentIfActive.run();
            sizeState[0] = Math.max(18, sizeState[0] - 2);
            cb.onAction("size", -2);
            if (refreshUi[0] != null) refreshUi[0].run();
        }, exitTranslucentIfActive);
        TextView sizePlusChip = addActionChip(a, row1, "A+", 0.7f, () -> {
            exitTranslucentIfActive.run();
            sizeState[0] = Math.min(80, sizeState[0] + 2);
            cb.onAction("size", 2);
            if (refreshUi[0] != null) refreshUi[0].run();
        }, exitTranslucentIfActive);
        TextView moveUp = addActionChip(a, row1, "↑", 0.65f, () -> {
            exitTranslucentIfActive.run();
            vposState[0] = Math.min(200, vposState[0] + 5);
            cb.onAction("position", 5);
            if (refreshUi[0] != null) refreshUi[0].run();
        }, exitTranslucentIfActive);
        TextView moveDown = addActionChip(a, row1, "↓", 0.65f, () -> {
            exitTranslucentIfActive.run();
            vposState[0] = Math.max(16, vposState[0] - 5);
            cb.onAction("position", -5);
            if (refreshUi[0] != null) refreshUi[0].run();
        }, exitTranslucentIfActive);

        // 3. Row 2: Dark Background Card + 0%..100% Opacity Stepper (10% steps)
        LinearLayout bgRow = chipRow(a, parent);
        TextView bgToggleChip = addStatefulChip(a, bgRow, "", 1.5f,
                () -> bgState[0],
                () -> {
                    exitTranslucentIfActive.run();
                    bgState[0] = !bgState[0];
                    if (bgState[0] && bgOpacityState[0] == 0) {
                        bgOpacityState[0] = 70;
                        cb.onAction("bg_opacity", 70);
                    } else {
                        cb.onAction("background", 0);
                    }
                    if (refreshUi[0] != null) refreshUi[0].run();
                }, exitTranslucentIfActive);
        addActionChip(a, bgRow, "\u202A−10%\u202C", 0.75f, () -> {
            exitTranslucentIfActive.run();
            int next = UnifiedSubtitleConfig.stepBgOpacity(bgOpacityState[0], -10);
            bgOpacityState[0] = next;
            bgState[0] = next > 0;
            cb.onAction("bg_opacity", next);
            if (refreshUi[0] != null) refreshUi[0].run();
        }, exitTranslucentIfActive);
        TextView opacityValueChip = addStatefulChip(a, bgRow, "", 1.25f,
                () -> bgState[0] && bgOpacityState[0] > 0,
                () -> {
                    exitTranslucentIfActive.run();
                    int next = UnifiedSubtitleConfig.nextBgOpacity(bgOpacityState[0]);
                    bgOpacityState[0] = next;
                    bgState[0] = next > 0;
                    cb.onAction("bg_opacity", next);
                    if (refreshUi[0] != null) refreshUi[0].run();
                }, exitTranslucentIfActive);
        addActionChip(a, bgRow, "\u202A+10%\u202C", 0.75f, () -> {
            exitTranslucentIfActive.run();
            int next = UnifiedSubtitleConfig.stepBgOpacity(bgOpacityState[0], 10);
            if (next == 0) next = 10;
            bgOpacityState[0] = next;
            bgState[0] = true;
            cb.onAction("bg_opacity", next);
            if (refreshUi[0] != null) refreshUi[0].run();
        }, exitTranslucentIfActive);

        // 4. Row 3: Unified Outline / Stroke Section (Outline Size + Outline Color together)
        LinearLayout outlineRow = chipRow(a, parent);
        TextView outlineSizeChip = addStatefulChip(a, outlineRow, "", 1.35f,
                () -> outlineLevelState[0] > 0,
                () -> {
                    exitTranslucentIfActive.run();
                    int nextOut = UnifiedSubtitleConfig.nextOutlineLevel(outlineLevelState[0]);
                    outlineLevelState[0] = nextOut;
                    cb.onAction("outline", nextOut);
                    if (refreshUi[0] != null) refreshUi[0].run();
                }, exitTranslucentIfActive);

        ColorPickerButtonRef outlineColorBtn = addColorPickerButton(a, outlineRow, 1.35f, exitTranslucentIfActive);
        outlineColorBtn.root.setOnClickListener(v -> {
            exitTranslucentIfActive.run();
            CinemaSubtitleColorPickerDialog.showOutlineColorPicker(a, outlineColorState[0], picked -> {
                outlineColorState[0] = picked;
                if (outlineLevelState[0] == 0) outlineLevelState[0] = 2;
                cb.onAction("outline_color", picked);
                if (refreshUi[0] != null) refreshUi[0].run();
            }, outlineColorBtn.root);
        });

        // 5. Row 4: Timing Controls
        // Inside Unified Subtitle Hub: omit inline -0.1s/+0.1s/Reset row & header; keep ONLY the compact Live Timing Bar button.
        final TextView[] timingHeaderTvRef = {null};
        final TextView[] liveTimingBadgeRef = {null};
        if (compact) {
            if (cfg.onOpenLiveTimingOverlay != null) {
                LinearLayout liveBarBtn = new LinearLayout(a);
                liveBarBtn.setOrientation(LinearLayout.HORIZONTAL);
                liveBarBtn.setGravity(Gravity.CENTER_VERTICAL);
                liveBarBtn.setFocusable(true);
                liveBarBtn.setClickable(true);
                liveBarBtn.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));

                ImageView timerIcon = new ImageView(a);
                timerIcon.setImageResource(R.drawable.cinema_ic_timer);
                timerIcon.setColorFilter(CinemaSettingsStyle.GOLD);
                LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(a, 17), dp(a, 17));
                icLp.setMarginEnd(dp(a, 9));
                liveBarBtn.addView(timerIcon, icLp);

                TextView barTitleTv = text(a, 13, true);
                barTitleTv.setText(label(a, "إزاحة الترجمة", "Subtitle offset"));
                barTitleTv.setSingleLine(true);
                barTitleTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                liveBarBtn.addView(barTitleTv, new LinearLayout.LayoutParams(0, -2, 1f));

                TextView barBadgeTv = text(a, 12, true);
                barBadgeTv.setSingleLine(true);
                barBadgeTv.setPadding(dp(a, 8), dp(a, 3), dp(a, 8), dp(a, 3));
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
                bLp.setMarginStart(dp(a, 8));
                liveBarBtn.addView(barBadgeTv, bLp);
                liveTimingBadgeRef[0] = barBadgeTv;

                Runnable styleLiveBarRest = () -> {
                    liveBarBtn.setBackground(rounded(CinemaSettingsStyle.CARD, dp(a, 9), CinemaSettingsStyle.GOLD));
                    barTitleTv.setTextColor(CinemaSettingsStyle.GLINT);
                    timerIcon.setColorFilter(CinemaSettingsStyle.GOLD);
                    barBadgeTv.setTextColor(CinemaSettingsStyle.GOLD);
                    barBadgeTv.setBackground(rounded(CinemaSettingsStyle.GOLD_FILL, dp(a, 7), CinemaSettingsStyle.EDGE));
                };
                styleLiveBarRest.run();

                liveBarBtn.setOnFocusChangeListener((v, has) -> {
                    if (has) {
                        exitTranslucentIfActive.run();
                        liveBarBtn.setBackground(rounded(CinemaSettingsStyle.GLOW, dp(a, 9), 0));
                        barTitleTv.setTextColor(CinemaSettingsStyle.CANVAS);
                        timerIcon.setColorFilter(CinemaSettingsStyle.CANVAS);
                        barBadgeTv.setTextColor(CinemaSettingsStyle.CANVAS);
                        barBadgeTv.setBackground(rounded(0x330a0a0b, dp(a, 7), 0));
                    } else {
                        styleLiveBarRest.run();
                    }
                });
                liveBarBtn.setOnClickListener(v -> {
                    AlertDialog hostDlg = hostDialogSupplier != null ? hostDialogSupplier.get() : null;
                    if (hostDlg != null) hostDlg.dismiss();
                    cfg.onOpenLiveTimingOverlay.run();
                });

                LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(-1, -2);
                lbLp.bottomMargin = dp(a, 6);
                parent.addView(liveBarBtn, lbLp);
            }
        } else if (!cfg.appearanceOnly) {
            LinearLayout timingBox = new LinearLayout(a);
            timingBox.setOrientation(LinearLayout.VERTICAL);
            timingBox.setClipChildren(false);
            timingBox.setClipToPadding(false);
            timingBox.setBackground(rounded(CinemaSettingsStyle.CARD, dp(a, 10), CinemaSettingsStyle.EDGE));
            timingBox.setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
            LinearLayout.LayoutParams tBoxLp = new LinearLayout.LayoutParams(-1, -2);
            tBoxLp.bottomMargin = dp(a, 8);
            parent.addView(timingBox, tBoxLp);

            TextView timingHeaderTv = text(a, 12, true);
            timingHeaderTv.setTextColor(CinemaSettingsStyle.GOLD);
            timingHeaderTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            timingHeaderTv.setPaddingRelative(dp(a, 4), 0, dp(a, 4), dp(a, 6));
            timingBox.addView(timingHeaderTv);
            timingHeaderTvRef[0] = timingHeaderTv;

            LinearLayout timingRow = new LinearLayout(a);
            timingRow.setOrientation(LinearLayout.HORIZONTAL);
            timingRow.setClipChildren(false);
            timingRow.setClipToPadding(false);
            timingBox.addView(timingRow, new LinearLayout.LayoutParams(-1, -2));

            Runnable activateLiveTranslucent = () -> {
                if (cfg.livePlayback && handleHolder[0] != null) {
                    handleHolder[0].setTranslucentTimingMode(true);
                }
            };

            addActionChip(a, timingRow, ar ? "\u202A−0.1\u202C ث" : "\u202A−0.1s\u202C", 0.9f, () -> {
                delayState[0] -= 100L;
                cb.onAction("delay", -100);
                activateLiveTranslucent.run();
                if (refreshUi[0] != null) refreshUi[0].run();
            }, null);

            addActionChip(a, timingRow, ar ? "\u202A+0.1\u202C ث" : "\u202A+0.1s\u202C", 0.9f, () -> {
                delayState[0] += 100L;
                cb.onAction("delay", 100);
                activateLiveTranslucent.run();
                if (refreshUi[0] != null) refreshUi[0].run();
            }, null);

            addActionChip(a, timingRow, ar ? "تصفير التوقيت" : "Reset Timing", 1.15f, () -> {
                delayState[0] = 0L;
                cb.onAction("delay_reset", 0);
                activateLiveTranslucent.run();
                if (refreshUi[0] != null) refreshUi[0].run();
            }, null);

            if (cfg.livePlayback && cfg.onOpenLiveTimingOverlay != null) {
                addActionChip(a, timingRow, ar ? "شريط التوقيت الشفاف" : "Live Timing Bar", 1.25f, () -> {
                    AlertDialog hostDlg = hostDialogSupplier != null ? hostDialogSupplier.get() : null;
                    if (hostDlg != null) hostDlg.dismiss();
                    cfg.onOpenLiveTimingOverlay.run();
                }, null);
            }
        }

        // Row 5: Reset All Appearance & Timing
        LinearLayout resetRow = chipRow(a, parent);
        String resetLabel = cfg.appearanceOnly ? label(a, "استعادة مظهر الترجمة الافتراضي", "Reset Subtitle Appearance")
                : label(a, "تصفير المظهر والتوقيت للافتراضي", "Reset All Appearance & Timing");
        addActionChip(a, resetRow, resetLabel, 1f, () -> {
            exitTranslucentIfActive.run();
            UnifiedSubtitleConfig.saveAppearance(a, true, UnifiedSubtitleConfig.appearancePreset(-1, true));
            loadStyle.accept(UnifiedSubtitleConfig.appearancePreset(-1, editingSecondary[0]));
            if (editingSecondary[0]) primaryState[0] = UnifiedSubtitleConfig.appearancePreset(-1, false);
            visibleState[0] = true;
            if (cfg.appearanceOnly) {
                UnifiedSubtitleConfig.saveAppearance(a, false, UnifiedSubtitleConfig.appearancePreset(-1, false));
            } else {
                delayState[0] = 0L;
                hostCallback.onAction("reset", 0);
            }
            CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
            hostCallback.onAction("appearance_refresh", 0);
            if (refreshUi[0] != null) refreshUi[0].run();
        }, exitTranslucentIfActive);

        Handle handle = new Handle(firstFocus);
        handle.nonTimingViews.add(headingTv);
        handle.nonTimingViews.add(previewFrame);
        handle.nonTimingViews.add(trackRow);
        handle.nonTimingViews.add(row1);
        handle.nonTimingViews.add(bgRow);
        handle.nonTimingViews.add(outlineRow);
        handle.nonTimingViews.add(resetRow);
        handleHolder[0] = handle;

        final TextView finalVisibleChip = visibleChip;
        refreshUi[0] = () -> {
            var primary = editingSecondary[0] ? primaryState[0] : current.get();
            var secondary = editingSecondary[0] ? current.get() : UnifiedSubtitleConfig.appearance(a, true);
            renderPreview(a, previewAr, primary, previewHeight);
            renderPreview(a, previewEn, secondary, previewHeight);
            int primaryIndex = UnifiedSubtitleConfig.dualSubPosition(a) == 2 ? 0 : 1;
            if (previewPill.indexOfChild(previewAr) != primaryIndex) {
                previewPill.removeView(previewAr);
                previewPill.addView(previewAr, primaryIndex);
            }
            String trackLabel = editingSecondary[0]
                    ? label(a, "الترجمة الثانوية", "Secondary subtitle")
                    : label(a, "الترجمة الرئيسية", "Primary subtitle");
            trackButton[0].setText(trackLabel + " ▾");
            styleTrackTarget(a, trackButton[0], editingSecondary[0]);
            moveUp.setContentDescription(label(a, "رفع", "Raise") + " " + trackLabel);
            moveDown.setContentDescription(label(a, "خفض", "Lower") + " " + trackLabel);

            if (visibleState[0]) {
                previewPill.setVisibility(View.VISIBLE);
                previewHiddenTv.setVisibility(View.GONE);
            } else {
                previewPill.setVisibility(View.GONE);
                previewHiddenTv.setVisibility(View.VISIBLE);
            }

            if (finalVisibleChip != null) {
                finalVisibleChip.setText(visibleState[0]
                        ? a.getString(R.string.cinema_sub_visible_on)
                        : a.getString(R.string.cinema_sub_visible_off));
                styleStatefulChip(a, finalVisibleChip, visibleState[0], finalVisibleChip.hasFocus());
            }

            sizeMinusChip.setText("A−");
            sizePlusChip.setText("A+ (" + sizeState[0] + ")");

            String colName = UnifiedSubtitleConfig.textColorLabel(colorState[0], ar);
            textColorBtn.dot.setBackground(CinemaSubtitleColorPickerDialog.createColorDot(a, colorState[0]));
            textColorBtn.label.setText((ar ? "اللون: " : "Color: ") + colName + " ▾");
            styleColorPickerButton(a, textColorBtn, textColorBtn.root.hasFocus());

            bgToggleChip.setText(bgState[0]
                    ? a.getString(R.string.cinema_sub_bg_dark_on)
                    : a.getString(R.string.cinema_sub_bg_trans_on));
            styleStatefulChip(a, bgToggleChip, bgState[0], bgToggleChip.hasFocus());

            int shownOp = bgState[0] ? bgOpacityState[0] : 0;
            opacityValueChip.setText((ar ? "الشفافية: " : "Opacity: ") + shownOp + "%");
            styleStatefulChip(a, opacityValueChip, bgState[0] && bgOpacityState[0] > 0, opacityValueChip.hasFocus());

            String outLvlName = UnifiedSubtitleConfig.outlineLevelLabel(outlineLevelState[0], ar);
            outlineSizeChip.setText((ar ? "الإطار: " : "Outline: ") + outLvlName);
            styleStatefulChip(a, outlineSizeChip, outlineLevelState[0] > 0, outlineSizeChip.hasFocus());

            String outColName = UnifiedSubtitleConfig.outlineColorLabel(outlineColorState[0], ar);
            outlineColorBtn.dot.setBackground(CinemaSubtitleColorPickerDialog.createColorDot(a, outlineColorState[0]));
            outlineColorBtn.label.setText((ar ? "لون الإطار: " : "Stroke: ") + outColName + " ▾");
            outlineColorBtn.root.setAlpha(outlineLevelState[0] > 0 ? 1f : 0.78f);
            styleColorPickerButton(a, outlineColorBtn, outlineColorBtn.root.hasFocus());

            String formattedDelay = CinemaSubtitleTimingOverlay.formatDelaySeconds(a, delayState[0]);
            if (liveTimingBadgeRef[0] != null) {
                liveTimingBadgeRef[0].setText(CinemaSubtitleTimingOverlay.formatOffsetStatus(a, -delayState[0]));
            }
            if (timingHeaderTvRef[0] != null) {
                if (handle.translucentTimingActive) {
                    timingHeaderTvRef[0].setText(ar
                            ? ("توقيت الترجمة الحيّ: " + formattedDelay + "  ·  اضغط رجوع لاستعادة القائمة")
                            : ("Live Subtitle Timing: " + formattedDelay + "  ·  Press Back to restore menu"));
                } else {
                    timingHeaderTvRef[0].setText(ar
                            ? ("توقيت الترجمة: " + formattedDelay + "  ·  (+ تسريع · − تأخير)")
                            : ("Subtitle Timing: " + formattedDelay + "  ·  (+ Advance · − Delay)"));
                }
            }
        };
        handle.restoreUiCallback = refreshUi[0];
        refreshUi[0].run();
        return handle;
    }

    private static void styleTrackTarget(Activity a, TextView target, boolean secondary) {
        int accent = secondary ? CinemaSettingsStyle.BRIGHT_SILVER : CinemaSettingsStyle.GLOW;
        var background = rounded(secondary ? CinemaSettingsStyle.RAISED : CinemaSettingsStyle.GOLD_FILL, dp(a, 9), 0);
        if (!target.hasFocus()) background.setStroke(dp(a, 1), CinemaSettingsStyle.EDGE);
        target.setBackground(background);
        target.setTextColor(accent);
    }

    private static void renderPreview(Activity a, SubtitleTextView view,
                                      UnifiedSubtitleConfig.Appearance style, int previewHeight) {
        view.setTextSize(Math.max(12f, Math.min(24f, 12f + (style.size() - 18) * 0.21f)));
        view.setTextColor(style.color());
        view.setSubtitleBackground(style.opaqueBg(), style.bgOpacity());
        view.setOutline(style.outline(), style.outlineColor());
        var lp = (LinearLayout.LayoutParams) view.getLayoutParams();
        lp.bottomMargin = SubtitleTextView.bottomInsetPx(a, previewHeight, style.vpos());
        view.setLayoutParams(lp);
    }

    private static LinearLayout chipRow(Activity a, LinearLayout parent) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 6);
        parent.addView(row, lp);
        return row;
    }

    private static TextView addActionChip(
            Activity a,
            LinearLayout row,
            String labelText,
            float weight,
            Runnable click,
            Runnable onFocusedCallback) {
        TextView btn = text(a, 12.5f, true);
        btn.setText(labelText);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setPadding(dp(a, 6), dp(a, 8), dp(a, 6), dp(a, 8));
        btn.setBackground(rounded(CinemaSettingsStyle.CARD, dp(a, 9), CinemaSettingsStyle.EDGE));
        btn.setTextColor(CinemaSettingsStyle.TITLE);
        btn.setOnFocusChangeListener((v, has) -> {
            if (has && onFocusedCallback != null) onFocusedCallback.run();
            btn.setBackground(rounded(has ? CinemaSettingsStyle.GLOW : CinemaSettingsStyle.CARD, dp(a, 9),
                    has ? 0 : CinemaSettingsStyle.EDGE));
            btn.setTextColor(has ? CinemaSettingsStyle.CANVAS : CinemaSettingsStyle.TITLE);
        });
        btn.setOnClickListener(v -> {
            if (click != null) click.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, weight);
        lp.setMarginEnd(dp(a, 5));
        row.addView(btn, lp);
        return btn;
    }

    private static TextView addStatefulChip(
            Activity a,
            LinearLayout row,
            String initialText,
            float weight,
            BooleanSupplier isActive,
            Runnable click,
            Runnable onFocusedCallback) {
        TextView btn = text(a, 12.5f, true);
        btn.setText(initialText);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setPadding(dp(a, 6), dp(a, 8), dp(a, 6), dp(a, 8));
        styleStatefulChip(a, btn, isActive.getAsBoolean(), false);
        btn.setOnFocusChangeListener((v, has) -> {
            if (has && onFocusedCallback != null) onFocusedCallback.run();
            styleStatefulChip(a, btn, isActive.getAsBoolean(), has);
        });
        btn.setOnClickListener(v -> {
            if (click != null) click.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, weight);
        lp.setMarginEnd(dp(a, 5));
        row.addView(btn, lp);
        return btn;
    }

    private static void styleStatefulChip(Activity a, TextView btn, boolean active, boolean focused) {
        if (focused) {
            btn.setBackground(rounded(CinemaSettingsStyle.GLOW, dp(a, 9), 0));
            btn.setTextColor(CinemaSettingsStyle.CANVAS);
        } else if (active) {
            btn.setBackground(rounded(CinemaSettingsStyle.GOLD_FILL, dp(a, 9), CinemaSettingsStyle.GOLD));
            btn.setTextColor(CinemaSettingsStyle.GLINT);
        } else {
            btn.setBackground(rounded(CinemaSettingsStyle.CARD, dp(a, 9), CinemaSettingsStyle.EDGE));
            btn.setTextColor(CinemaSettingsStyle.TITLE);
        }
    }

    private record ColorPickerButtonRef(LinearLayout root, View dot, TextView label) {}

    private static ColorPickerButtonRef addColorPickerButton(
            Activity a,
            LinearLayout row,
            float weight,
            Runnable onFocusedCallback) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER);
        root.setFocusable(true);
        root.setClickable(true);
        root.setPadding(dp(a, 8), dp(a, 8), dp(a, 8), dp(a, 8));

        View dot = new View(a);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(a, 12), dp(a, 12));
        dotLp.setMarginEnd(dp(a, 5));
        root.addView(dot, dotLp);

        TextView tv = text(a, 12.5f, true);
        tv.setSingleLine(true);
        root.addView(tv);

        ColorPickerButtonRef ref = new ColorPickerButtonRef(root, dot, tv);
        styleColorPickerButton(a, ref, false);
        root.setOnFocusChangeListener((v, has) -> {
            if (has && onFocusedCallback != null) onFocusedCallback.run();
            styleColorPickerButton(a, ref, has);
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, weight);
        lp.setMarginEnd(dp(a, 5));
        row.addView(root, lp);
        return ref;
    }

    private static void styleColorPickerButton(Activity a, ColorPickerButtonRef ref, boolean focused) {
        if (focused) {
            ref.root.setBackground(rounded(CinemaSettingsStyle.GLOW, dp(a, 10), 0));
            ref.label.setTextColor(CinemaSettingsStyle.CANVAS);
        } else {
            ref.root.setBackground(rounded(CinemaSettingsStyle.RAISED, dp(a, 10), CinemaSettingsStyle.GOLD));
            ref.label.setTextColor(CinemaSettingsStyle.GLINT);
        }
    }
}
