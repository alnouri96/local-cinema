package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.graphics.Rect;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.Subtitle3DTextView;
import com.archos.mediacenter.video.player.SubtitleTextView;
import com.meedx.providers.UnifiedSubtitleConfig;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.arabic;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.dp;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.enableMarquee;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.label;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.rounded;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.subtitleDialog;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.text;

/**
 * Modular Unified Subtitle Appearance section shared identically by:
 * - {@link CinemaSubtitleHubDialog.Center} (in-player Subtitle Center & details screens)
 * - {@link SubsourceSettingsActivity} (TV Main Subtitle Settings)
 * - {@link CinemaSubtitleAppearancePanel} (standalone appearance dialogs)
 *
 * <p>Applies all appearance and visual-enhancement settings uniformly across both Primary and
 * Secondary subtitle tracks as a single source of truth.
 */
final class CinemaSubtitleAppearanceSection {

    interface FontLauncher {
        void open(View anchor, Runnable onFontApplied);
    }

    private final Activity activity;
    private final Consumer<Boolean> dialogOpenHook;
    private final Runnable onAppearanceMutated;
    private final Runnable onFontMutated;
    private final SubtitleTextView preview;
    private final FrameLayout previewFrame;
    private final CinemaSubtitleStylePopups.SliderHandle sizeSlider;
    private final CinemaSubtitleStylePopups.SliderHandle vposSlider;
    private final RowRefs fontRow;
    private final SwatchRowRefs textColorRow;
    private final SwatchRowRefs bgColorRow;
    private final SwatchRowRefs outlineRow;
    private final ToggleRowRefs boldRow;
    private final ToggleRowRefs sdhRow;
    private final ToggleRowRefs hdrRow;
    final View previewContainer;
    final View firstControl;

    CinemaSubtitleAppearanceSection(
            Activity activity,
            LinearLayout parent,
            boolean showInlinePreview,
            FontLauncher fontLauncher,
            Consumer<Boolean> dialogOpenHook,
            Runnable onAppearanceMutated,
            Runnable onFontMutated) {
        this.activity = activity;
        this.dialogOpenHook = dialogOpenHook != null ? dialogOpenHook : open -> {};
        this.onAppearanceMutated = onAppearanceMutated != null ? onAppearanceMutated : () -> {};
        this.onFontMutated = onFontMutated != null ? onFontMutated : this.onAppearanceMutated;

        Activity a = activity;
        if (showInlinePreview) {
            LinearLayout previewSection = createSectionCard(a, parent,
                    label(a, "المعاينة الحية لمظهر الترجمة", "Live Subtitle Appearance Preview"),
                    a.getString(R.string.cinema_sub_unified_appearance_hint));
            previewContainer = previewSection;
            previewFrame = new FrameLayout(a);
            previewFrame.setBackground(rounded(0xCC0A0A0D, dp(a, 10), CinemaSettingsStyle.EDGE));
            previewFrame.setPadding(dp(a, 10), dp(a, 6), dp(a, 10), dp(a, 2));
            previewSection.addView(previewFrame, new LinearLayout.LayoutParams(-1, dp(a, 114)));
            preview = new SubtitleTextView(a);
            preview.setGravity(Gravity.CENTER);
            preview.setMaxLines(2);
            previewFrame.addView(preview, new FrameLayout.LayoutParams(
                    -2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        } else {
            previewContainer = null;
            previewFrame = null;
            preview = null;
        }

        LinearLayout body = createSectionCard(a, parent,
                a.getString(R.string.cinema_sub_unified_appearance),
                a.getString(R.string.cinema_sub_unified_appearance_hint));

        // 1. Font Size (حجم الخط) — Direct D-Pad Left / Right adjustment
        sizeSlider = CinemaSubtitleStylePopups.addDpadSliderRow(
                a, body, R.drawable.ic_ui_scaling,
                a.getString(R.string.cinema_sub_font_size),
                UnifiedSubtitleConfig.MIN_TEXT_SIZE,
                UnifiedSubtitleConfig.MAX_TEXT_SIZE,
                2,
                UnifiedSubtitleConfig.DEFAULT_TEXT_SIZE,
                () -> UnifiedSubtitleConfig.textSize(a),
                val -> val + " sp",
                nextSize -> mutate("size_set", nextSize));
        firstControl = sizeSlider.root;

        // 2. Vertical Position (الإزاحة الرأسية) — Direct D-Pad Left / Right, defaulting to bottom edge (0)
        vposSlider = CinemaSubtitleStylePopups.addDpadSliderRow(
                a, body, R.drawable.ic_ui_gallery_vertical_end,
                a.getString(R.string.cinema_sub_vertical_position),
                UnifiedSubtitleConfig.MIN_VPOS,
                UnifiedSubtitleConfig.MAX_VPOS,
                4,
                UnifiedSubtitleConfig.DEFAULT_VPOS,
                () -> UnifiedSubtitleConfig.vpos(a),
                val -> val <= 0
                        ? a.getString(R.string.cinema_sub_bottom_edge_default)
                        : ("+" + val),
                nextVpos -> mutate("position_set", nextVpos));

        // 3. Subtitle Font (خط الترجمة) — 11 bundled fonts + imported .ttf/.otf
        if (fontLauncher != null) {
            fontRow = addActionRow(a, body, R.drawable.ic_ui_case_sensitive,
                    a.getString(R.string.cinema_sub_font_family), "", null);
            fontRow.root.setOnClickListener(v -> fontLauncher.open(fontRow.root, () -> {
                this.onFontMutated.run();
                refresh();
            }));
        } else {
            fontRow = null;
        }

        // 4. Text Color & Opacity (لون النص والشفافية) — Merged glass popup
        textColorRow = addSwatchRow(a, body, R.drawable.ic_ui_palette,
                a.getString(R.string.cinema_sub_text_color_opacity));
        textColorRow.root.setOnClickListener(v -> CinemaSubtitleStylePopups.showTextColorOpacityPopup(
                a, this.dialogOpenHook, () -> {
                    this.onAppearanceMutated.run();
                    refresh();
                }, textColorRow.root));

        // 5. Background Color & Opacity (لون الخلفية والشفافية) — Merged glass popup
        bgColorRow = addSwatchRow(a, body, R.drawable.ic_ui_blend,
                a.getString(R.string.cinema_sub_bg_color_opacity));
        bgColorRow.root.setOnClickListener(v -> CinemaSubtitleStylePopups.showBackgroundColorOpacityPopup(
                a, this.dialogOpenHook, () -> {
                    this.onAppearanceMutated.run();
                    refresh();
                }, bgColorRow.root));

        // 6. Outline Style, Color & Opacity (الإطار الخارجي) — Merged glass popup
        outlineRow = addSwatchRow(a, body, R.drawable.ic_ui_frame,
                a.getString(R.string.cinema_sub_outline_style));
        outlineRow.root.setOnClickListener(v -> CinemaSubtitleStylePopups.showOutlineStylePopup(
                a, this.dialogOpenHook, () -> {
                    this.onAppearanceMutated.run();
                    refresh();
                }, outlineRow.root));

        // 7. Direct Visual Enhancement Toggle Rows (48x26dp RTL-aware gold CinemaSwitchView)
        boldRow = addToggleRow(a, body, R.drawable.ic_ui_text_cursor_input,
                a.getString(R.string.cinema_sub_bold_text),
                a.getString(R.string.cinema_sub_bold_text_desc),
                () -> UnifiedSubtitleConfig.boldText(a),
                () -> {
                    boolean next = !UnifiedSubtitleConfig.boldText(a);
                    UnifiedSubtitleConfig.setBoldText(a, next);
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    this.onFontMutated.run();
                    this.onAppearanceMutated.run();
                    refresh();
                });

        sdhRow = addToggleRow(a, body, R.drawable.ic_ui_speech,
                a.getString(R.string.cinema_sub_remove_sdh),
                a.getString(R.string.cinema_sub_remove_sdh_desc),
                () -> UnifiedSubtitleConfig.removeSdh(a),
                () -> mutate("remove_sdh", UnifiedSubtitleConfig.removeSdh(a) ? 0 : 1));

        hdrRow = addToggleRow(a, body, R.drawable.ic_ui_sun,
                a.getString(R.string.cinema_sub_hdr_dimmer),
                a.getString(R.string.cinema_sub_hdr_dimmer_desc),
                () -> UnifiedSubtitleConfig.hdrDimmer(a),
                () -> mutate("hdr_dimmer", UnifiedSubtitleConfig.hdrDimmer(a) ? 0 : 1));

        // 8. Presets & Reset to Default
        RowRefs presetsRow = addActionRow(a, body, R.drawable.ic_ui_star,
                a.getString(R.string.cinema_sub_presets),
                a.getString(R.string.cinema_sub_presets_desc),
                null);
        presetsRow.root.setOnClickListener(v -> showPresetsDialog(presetsRow.root));

        RowRefs resetRow = addActionRow(a, body, R.drawable.ic_ui_refresh_ccw,
                a.getString(R.string.cinema_sub_reset_default),
                a.getString(R.string.cinema_sub_reset_default_desc),
                null);
        resetRow.root.setOnClickListener(v -> confirmAppearanceReset(resetRow.root));

        refresh();
    }

    private void mutate(String action, int value) {
        UnifiedSubtitleConfig.changeAppearance(activity, false, action, value);
        CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(activity);
        onAppearanceMutated.run();
        refresh();
    }

    private void showPresetsDialog(View anchor) {
        String title = activity.getString(R.string.cinema_sub_presets);
        AlertDialog dlg = subtitleDialog(activity)
                .setTitle(title)
                .setItems(UnifiedSubtitleConfig.appearancePresetLabels(arabic(activity)), (d, index) -> {
                    UnifiedSubtitleConfig.saveAppearance(activity, UnifiedSubtitleConfig.appearancePreset(index));
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(activity);
                    onFontMutated.run();
                    onAppearanceMutated.run();
                    refresh();
                })
                .create();
        dialogOpenHook.accept(true);
        dlg.setOnDismissListener(d -> {
            dialogOpenHook.accept(false);
            if (anchor != null && anchor.isShown() && !anchor.requestFocus()) {
                anchor.post(anchor::requestFocus);
            }
        });
        dlg.show();
    }

    private void confirmAppearanceReset(View anchor) {
        Activity a = activity;
        AlertDialog confirmation = subtitleDialog(a)
                .setTitle(a.getString(R.string.cinema_sub_reset_default))
                .setMessage(label(a,
                        "هل تريد استعادة الموضع السفلي الافتراضي وحجم الخط والألوان والشفافية ونوع الخط والتحسينات البصرية للترجمتين الرئيسية والثانوية؟",
                        "Reset font size, bottom-edge position, colors, opacity, font, and visual enhancements to their defaults for both subtitles?"))
                .setNegativeButton(R.string.cinema_sub_cancel, null)
                .setPositiveButton(label(a, "تأكيد الاستعادة", "Confirm Reset"), (dialog, which) -> {
                    CinemaSubtitleSyncBridge.resetAppearanceDefaults(a);
                    onFontMutated.run();
                    onAppearanceMutated.run();
                    refresh();
                })
                .create();
        confirmation.setCanceledOnTouchOutside(false);
        dialogOpenHook.accept(true);
        confirmation.setOnShowListener(ignored -> {
            Window window = confirmation.getWindow();
            if (window != null) {
                window.setLayout(Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.56f), -2);
                window.getDecorView().setLayoutDirection(arabic(a) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            }
            var confirm = confirmation.getButton(AlertDialog.BUTTON_POSITIVE);
            if (confirm != null) {
                confirm.setAllCaps(false);
                confirm.setTextColor(CinemaSettingsStyle.GLOW);
                confirm.setBackground(TvSettingsRow.focusBackground(a));
            }
            var cancel = confirmation.getButton(AlertDialog.BUTTON_NEGATIVE);
            if (cancel != null) {
                cancel.setAllCaps(false);
                cancel.setTextColor(CinemaSettingsStyle.TITLE);
                cancel.setBackground(TvSettingsRow.focusBackground(a));
                cancel.requestFocus();
            }
        });
        confirmation.setOnDismissListener(ignored -> {
            dialogOpenHook.accept(false);
            if (anchor != null && anchor.isShown() && !anchor.requestFocus()) {
                anchor.post(anchor::requestFocus);
            }
        });
        confirmation.show();
    }

    void refresh() {
        boolean ar = arabic(activity);
        var style = UnifiedSubtitleConfig.appearance(activity);
        var selectedFont = UnifiedSubtitleConfig.subtitleFont(activity);

        if (preview != null && previewFrame != null) {
            String rawSpecimen = CinemaSubtitleHubDialog.fontSample(activity, false, selectedFont);
            if (style.removeSdh()) {
                rawSpecimen = com.archos.mediacenter.video.player.CinemaSubtitleText.displayText(
                        "[موسيقى] " + rawSpecimen, true);
            }
            if (!TextUtils.equals(rawSpecimen, preview.getText())) {
                preview.setText(rawSpecimen);
            }
            Subtitle3DTextView.applyCaptionTypeface(preview,
                    CinemaSubtitleSyncBridge.subtitleTypeface(activity, selectedFont, style.boldText()));
            preview.applyUnifiedAppearance(style, style.hdrDimmer());
            preview.setTextSize(12.5f + (style.size() - 18) * 0.29f);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) preview.getLayoutParams();
            int inset = SubtitleTextView.bottomInsetPx(activity, dp(activity, 110), style.vpos());
            Rect probe = new Rect();
            if (style.vpos() == 0 && preview.measureVisualVerticalBounds(probe)) {
                inset = 0;
            }
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.bottomMargin = inset;
            preview.setLayoutParams(lp);
            preview.invalidate();
        }

        sizeSlider.refresh.run();
        vposSlider.refresh.run();

        if (fontRow != null) {
            fontRow.subtitle.setText(CinemaSubtitleHubDialog.fontName(activity, selectedFont));
        }

        String textColDesc = UnifiedSubtitleConfig.textColorLabel(style.color(), ar)
                + " · " + style.textOpacity() + "%";
        textColorRow.subtitle.setText(textColDesc);
        textColorRow.swatch.setBackground(
                CinemaSubtitleStylePopups.createColorSwatchDot(activity, style.color(), style.textOpacity()));
        textColorRow.badge.setText(style.textOpacity() + "%");

        int effBgOp = style.effectiveBgOpacity();
        String bgDesc = effBgOp > 0
                ? (UnifiedSubtitleConfig.bgColorLabel(style.bgColor(), ar) + " · " + effBgOp + "%")
                : (label(activity, "شفافة", "Transparent") + " · 0%");
        bgColorRow.subtitle.setText(bgDesc);
        bgColorRow.swatch.setBackground(
                CinemaSubtitleStylePopups.createColorSwatchDot(activity, style.bgColor(), effBgOp));
        bgColorRow.badge.setText(effBgOp + "%");

        String outLevel = UnifiedSubtitleConfig.outlineLevelLabel(style.outline(), ar);
        String outDesc = style.outline() > 0
                ? (outLevel + " · " + UnifiedSubtitleConfig.outlineColorLabel(style.outlineColor(), ar)
                    + " · " + style.outlineOpacity() + "%")
                : outLevel;
        outlineRow.subtitle.setText(outDesc);
        outlineRow.swatch.setBackground(CinemaSubtitleStylePopups.createColorSwatchDot(
                activity, style.outlineColor(), style.outline() > 0 ? style.outlineOpacity() : 0));
        outlineRow.badge.setText(outLevel);

        boldRow.refresh.run();
        sdhRow.refresh.run();
        hdrRow.refresh.run();
    }

    private record RowRefs(LinearLayout root, TextView subtitle) {}

    private record SwatchRowRefs(LinearLayout root, TextView subtitle, View swatch, TextView badge) {}

    private record ToggleRowRefs(LinearLayout root, Runnable refresh) {}

    private static LinearLayout createSectionCard(Activity a, LinearLayout parent, String title, String caption) {
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        body.setBackground(rounded(0x33131315, dp(a, 12), CinemaSettingsStyle.EDGE));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 9);
        parent.addView(body, lp);

        TextView heading = text(a, CinemaTokens.BODY, true);
        heading.setText(title);
        heading.setTextColor(CinemaSettingsStyle.GLOW);
        heading.setPaddingRelative(dp(a, 3), dp(a, 3), dp(a, 3), caption == null ? dp(a, 8) : dp(a, 2));
        body.addView(heading);

        if (caption != null && !caption.isBlank()) {
            TextView sub = text(a, 12, false);
            sub.setText(caption);
            sub.setTextColor(CinemaSettingsStyle.SILVER);
            sub.setPaddingRelative(dp(a, 3), 0, dp(a, 3), dp(a, 8));
            body.addView(sub);
        }
        return body;
    }

    private static RowRefs addActionRow(Activity a, LinearLayout parent, int iconRes,
                                        String title, String subtitle, Runnable action) {
        LinearLayout row = TvSettingsRow.add(a, parent, iconRes, title, subtitle, null, null,
                action != null ? action : () -> {});
        row.setBackground(CinemaSettingsStyle.subtitleCard(a, 14));
        CinemaSettingsStyle.badge((ImageView) row.getChildAt(0), CinemaSettingsStyle.GOLD);
        LinearLayout copy = (LinearLayout) row.getChildAt(1);
        TextView subTv = (TextView) copy.getChildAt(1);
        subTv.setVisibility(subtitle == null || subtitle.isEmpty() ? View.VISIBLE : subTv.getVisibility());
        return new RowRefs(row, subTv);
    }

    private static SwatchRowRefs addSwatchRow(Activity a, LinearLayout parent, int iconRes, String title) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setMinimumHeight(dp(a, 66));
        row.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));
        row.setBackground(CinemaSettingsStyle.subtitleCard(a, 14));

        ImageView glyph = new ImageView(a);
        glyph.setImageResource(iconRes);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        CinemaSettingsStyle.badge(glyph, CinemaSettingsStyle.GOLD);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(a, 38), dp(a, 38));
        icLp.setMarginEnd(dp(a, 12));
        row.addView(glyph, icLp);

        LinearLayout copy = new LinearLayout(a);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView heading = text(a, CinemaTokens.BODY, true);
        heading.setText(title);
        heading.setTextColor(CinemaSettingsStyle.TITLE);
        enableMarquee(heading);
        heading.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        copy.addView(heading);

        TextView subTv = text(a, 13.5f, false);
        subTv.setTextColor(CinemaSettingsStyle.BODY);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        subTv.setPadding(0, dp(a, 2), 0, 0);
        copy.addView(subTv);
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout trail = new LinearLayout(a);
        trail.setOrientation(LinearLayout.HORIZONTAL);
        trail.setGravity(Gravity.CENTER_VERTICAL);
        trail.setBackground(rounded(CinemaSettingsStyle.GOLD_FILL, dp(a, 9), CinemaSettingsStyle.EDGE));
        trail.setPadding(dp(a, 9), dp(a, 5), dp(a, 9), dp(a, 5));

        View swatch = new View(a);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(a, 16), dp(a, 16));
        swLp.setMarginEnd(dp(a, 7));
        trail.addView(swatch, swLp);

        TextView badgeTv = text(a, 12.5f, true);
        badgeTv.setTextColor(CinemaSettingsStyle.GLOW);
        badgeTv.setSingleLine(true);
        trail.addView(badgeTv);

        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(-2, -2);
        trLp.setMarginStart(dp(a, 10));
        row.addView(trail, trLp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 8);
        parent.addView(row, lp);
        return new SwatchRowRefs(row, subTv, swatch, badgeTv);
    }

    private static ToggleRowRefs addToggleRow(Activity a, LinearLayout parent, int iconRes,
                                              String title, String subtitle,
                                              BooleanSupplier stateSupplier, Runnable onToggle) {
        LinearLayout row = TvSettingsRow.add(a, parent, iconRes, title, subtitle,
                stateSupplier.getAsBoolean(), null, onToggle);
        row.setBackground(CinemaSettingsStyle.subtitleCard(a, 14));
        CinemaSettingsStyle.badge((ImageView) row.getChildAt(0), CinemaSettingsStyle.GOLD);
        CinemaSwitchView toggle = TvSettingsRow.toggle(row);
        Runnable refresh = () -> toggle.setChecked(stateSupplier.getAsBoolean());
        return new ToggleRowRefs(row, refresh);
    }
}
