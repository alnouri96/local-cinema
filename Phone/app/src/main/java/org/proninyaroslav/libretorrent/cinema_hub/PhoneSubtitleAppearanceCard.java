package org.proninyaroslav.libretorrent.cinema_hub;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.meedx.providers.UnifiedSubtitleConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

/**
 * Modular Phone Unified Subtitle Appearance & Sync card mirroring TV's redesigned Subtitle Center:
 * - Applies uniformly across both Primary and Secondary subtitles (single source of truth).
 * - Full-width Font Size & Vertical Position (bottom-edge default = 0) sliders.
 * - Unified 11-bundled-font selector.
 * - Merged Text Color & Opacity, Background Color & Opacity, and Outline Style, Color & Opacity dialogs.
 * - Direct switches for Bold Text, Remove SDH Cues, and HDR / Dolby Vision Brightness Dimmer.
 * - Presets & Reset to Default, bidirectionally synced over WebSocket (8765) & Google Drive Cloud Backup.
 *
 * <p>Strictly adheres to {@code Phone/AGENTS.md}: zero LibreTorrent or CinemaBrowser imports.
 */
final class PhoneSubtitleAppearanceCard {

    private static final int GOLD = 0xFFFBBF24;
    private static final int GOLD_MUTED = 0xFFE5A93B;
    private static final int SURFACE = 0xFF1A1B20;
    private static final int EDGE = 0x55D8C9A8;
    private static final int TITLE = 0xFFFAFAFA;
    private static final int BODY = 0xFFD4D4D8;

    private record BundledFont(String id, String ar, String en) {}

    private static final List<BundledFont> BUNDLED_FONTS = List.of(
            new BundledFont("cairo_bold.ttf", "كايرو", "Cairo"),
            new BundledFont("tajawal_bold.ttf", "تجوّل", "Tajawal"),
            new BundledFont("almarai_bold.ttf", "المراعي", "Almarai"),
            new BundledFont("noto_sans_arabic_bold.ttf", "نوتو سانس عربي", "Noto Sans Arabic"),
            new BundledFont("ibm_plex_sans_arabic_semibold.ttf", "آي بي إم بلكس عربي", "IBM Plex Sans Arabic"),
            new BundledFont("noto_naskh_arabic_bold.ttf", "خط النسخ العربي", "Arabic Naskh"),
            new BundledFont("roboto_bold.ttf", "Roboto", "Roboto"),
            new BundledFont("open_sans_semibold.ttf", "Open Sans", "Open Sans"),
            new BundledFont("inter_semibold.ttf", "Inter", "Inter"),
            new BundledFont("montserrat_semibold.ttf", "Montserrat", "Montserrat"),
            new BundledFont("noto_sans_bold.ttf", "Noto Sans", "Noto Sans")
    );

    private PhoneSubtitleAppearanceCard() {}

    static Runnable attach(
            TvHubSubtitlesController controller,
            LinearLayout parent,
            boolean includeLiveTimingAndVisibility) {
        TvHubActivity host = controller.host;
        boolean ar = controller.isArabicUi();
        LinearLayout card = host.card(parent, includeLiveTimingAndVisibility
                ? host.l("مظهر وتزامن الترجمة الموحّد", "Unified Subtitle Appearance & Sync")
                : host.l("مظهر الترجمة الموحّد", "Unified Subtitle Appearance"));

        TextView unifiedHint = host.label(host.l(
                "يُطبَّق بشكل موحّد على الترجمتين الرئيسية والثانوية ويتزامن مع الشاشة ونسخة Google Drive",
                "Applied uniformly to Primary and Secondary subtitles, synced with TV & Google Drive"), 11);
        unifiedHint.setTextColor(0xFFA1A1AA);
        card.addView(unifiedHint);

        TextView summaryLbl = host.label("", 12);
        summaryLbl.setTextColor(GOLD_MUTED);
        summaryLbl.setPadding(0, host.dp(4), 0, host.dp(6));
        card.addView(summaryLbl);

        if (includeLiveTimingAndVisibility) {
            controller.styleControl(host.row(card),
                    host.l("إظهار / إخفاء على الشاشة", "Show / Hide on TV"), "visible", 0);
        }

        final Runnable[] refreshAll = {null};

        // 1. Font Size (حجم الخط) — 18..80 sp, step 2
        Runnable refreshSize = addPhoneSliderRow(
                host, card,
                host.l("حجم الخط", "Font Size"),
                UnifiedSubtitleConfig.MIN_TEXT_SIZE,
                UnifiedSubtitleConfig.MAX_TEXT_SIZE,
                2,
                () -> UnifiedSubtitleConfig.textSize(host),
                val -> val + " sp",
                next -> {
                    controller.sendSubtitleStyle("size_set", next);
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        // 2. Vertical Position (الإزاحة الرأسية) — 0..200, step 4, default 0 (bottom edge)
        Runnable refreshVpos = addPhoneSliderRow(
                host, card,
                host.l("الإزاحة الرأسية", "Vertical Position"),
                UnifiedSubtitleConfig.MIN_VPOS,
                UnifiedSubtitleConfig.MAX_VPOS,
                4,
                () -> UnifiedSubtitleConfig.vpos(host),
                val -> val <= 0
                        ? host.l("الحافة السفلية (الافتراضي)", "Bottom Edge (Default)")
                        : ("+" + val),
                next -> {
                    controller.sendSubtitleStyle("position_set", next);
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        // 3. Subtitle Font (خط الترجمة) — System Default + 11 bundled fonts
        MaterialButton fontBtn = fullRowButton(host, card, () -> showFontPickerDialog(controller, refreshAll));

        // 4. Text Color & Opacity (لون النص والشفافية) — Merged dialog
        MaterialButton textColorBtn = fullRowButton(host, card,
                () -> showTextColorOpacityDialog(controller, refreshAll));

        // 5. Background Color & Opacity (لون الخلفية والشفافية) — Merged dialog
        MaterialButton bgColorBtn = fullRowButton(host, card,
                () -> showBgColorOpacityDialog(controller, refreshAll));

        // 6. Outline Style, Color & Opacity (الإطار الخارجي) — Merged dialog
        MaterialButton outlineBtn = fullRowButton(host, card,
                () -> showOutlineStyleDialog(controller, refreshAll));

        // 7. Visual Enhancement Switches (Bold Text, Remove SDH Cues, HDR / Dolby Vision Brightness Dimmer)
        Runnable refreshBold = addEnhancementSwitchRow(
                host, card,
                host.l("خط عريض", "Bold Text"),
                host.l("عرض أحرف الترجمة بسماكة أوضح للقراءة", "Render subtitle glyphs with heavier stroke weight"),
                () -> UnifiedSubtitleConfig.boldText(host),
                checked -> {
                    controller.sendSubtitleStyle("bold_text", checked ? 1 : 0);
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        Runnable refreshSdh = addEnhancementSwitchRow(
                host, card,
                host.l("إزالة ترجمات SDH", "Remove SDH Cues"),
                host.l("إزالة المؤثرات الصوتية مثل [موسيقى] و(تنهد) وأسماء المتحدثين",
                        "Strip hearing-impaired cues like [music], (sighs), and speaker tags"),
                () -> UnifiedSubtitleConfig.removeSdh(host),
                checked -> {
                    controller.sendSubtitleStyle("remove_sdh", checked ? 1 : 0);
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        Runnable refreshHdr = addEnhancementSwitchRow(
                host, card,
                host.l("تخفيف سطوع الترجمة في HDR / Dolby Vision", "HDR / Dolby Vision Brightness Dimmer"),
                host.l("تخفيف سطوع الترجمة تلقائياً أثناء تشغيل HDR10 وHLG وDolby Vision",
                        "Automatically dim bright subtitle luminance during HDR10/HLG/Dolby Vision"),
                () -> UnifiedSubtitleConfig.hdrDimmer(host),
                checked -> {
                    controller.sendSubtitleStyle("hdr_dimmer", checked ? 1 : 0);
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        // 8. Dual Subtitles Toggle + On-Screen Order
        LinearLayout dualRow = host.row(card);
        MaterialButton dualToggleBtn = host.button("", () -> {
            boolean next = !UnifiedSubtitleConfig.dualSubtitlesEnabled(host);
            TvHubSubtitlesController.setDualEnabled(host, next);
            UnifiedSubtitleConfig.setDualSubtitlesEnabled(host, next);
            syncPhoneMutation(controller);
            if (!next && !includeLiveTimingAndVisibility) controller.sendSubtitleStyle("sub_clear_secondary", 0);
            controller.refreshActiveStreamSubCard();
            if (refreshAll[0] != null) refreshAll[0].run();
        }, false);
        compactRowButton(host, dualToggleBtn);
        dualRow.addView(dualToggleBtn, new LinearLayout.LayoutParams(0, host.dp(46), 1f));

        MaterialButton dualPosBtn = host.button("", () -> {
            int nextPos = (UnifiedSubtitleConfig.dualSubPosition(host) + 1) % 3;
            UnifiedSubtitleConfig.setDualSubPosition(host, nextPos);
            host.getSharedPreferences("cinema_subtitles", Context.MODE_PRIVATE)
                    .edit().putInt("dual_sub_position", nextPos).apply();
            syncPhoneMutation(controller);
            controller.sendSubtitleStyle("dual_position", nextPos);
            if (refreshAll[0] != null) refreshAll[0].run();
        }, false);
        compactRowButton(host, dualPosBtn);
        dualRow.addView(dualPosBtn, new LinearLayout.LayoutParams(0, host.dp(46), 1f));

        final MaterialButton[] secondaryLangBtn = {null};
        final MaterialButton[] secondarySrcBtn = {null};
        if (includeLiveTimingAndVisibility) {
            secondaryLangBtn[0] = fullRowButton(host, card, () -> {
                var languages = new ArrayList<>(UnifiedSubtitleConfig.SUPPORTED_LANGUAGES);
                languages.add(0, "");
                String[] names = languages.stream().map(lang -> lang.isEmpty()
                        ? host.l("بلا لغة ثانوية", "No Secondary Language")
                        : UnifiedSubtitleConfig.languageDisplay(lang, ar)).toArray(String[]::new);
                new MaterialAlertDialogBuilder(host)
                        .setTitle(host.l("اللغة الثانوية", "Secondary Language"))
                        .setSingleChoiceItems(names, Math.max(0, languages.indexOf(UnifiedSubtitleConfig.secondaryLanguage(host))),
                                (dialog, index) -> {
                                    dialog.dismiss();
                                    UnifiedSubtitleConfig.setSecondaryLanguage(host, languages.get(index));
                                    syncPhoneMutation(controller);
                                    if (refreshAll[0] != null) refreshAll[0].run();
                                })
                        .setNegativeButton(host.l("إلغاء", "Cancel"), null)
                        .show();
            });
            secondarySrcBtn[0] = fullRowButton(host, card, () -> controller.chooseSecondarySource(refreshAll[0]));
        }

        // 9. Presets & Reset to Default (+ Live Timing when applicable)
        LinearLayout presetResetRow = host.row(card);
        MaterialButton presetsBtn = host.button(host.l("أنماط المظهر الجاهزة", "Presets"), () -> {
            new MaterialAlertDialogBuilder(host)
                    .setTitle(host.l("أنماط المظهر الجاهزة", "Appearance Presets"))
                    .setItems(UnifiedSubtitleConfig.appearancePresetLabels(ar), (d, index) -> {
                        UnifiedSubtitleConfig.saveAppearance(host, UnifiedSubtitleConfig.appearancePreset(index));
                        syncPhoneMutation(controller);
                        controller.sendSubtitleStyle("appearance_refresh", 0);
                        if (refreshAll[0] != null) refreshAll[0].run();
                    })
                    .setNegativeButton(host.l("إلغاء", "Cancel"), null)
                    .show();
        }, false);
        compactRowButton(host, presetsBtn);
        presetResetRow.addView(presetsBtn, new LinearLayout.LayoutParams(0, host.dp(46), 1f));

        MaterialButton resetBtn = host.button(host.l("استعادة الإعدادات الافتراضية", "Reset to Default"), () -> {
            new MaterialAlertDialogBuilder(host)
                    .setTitle(host.l("استعادة الإعدادات الافتراضية", "Reset to Default"))
                    .setMessage(host.l(
                            "هل تريد استعادة الموضع السفلي الافتراضي وحجم الخط والألوان والشفافية والتحسينات البصرية للترجمتين الرئيسية والثانوية؟",
                            "Reset bottom-edge position, font size, colors, opacity, and enhancements to defaults for both subtitles?"))
                    .setNegativeButton(host.l("إلغاء", "Cancel"), null)
                    .setPositiveButton(host.l("تأكيد", "Reset"), (d, w) -> {
                        controller.sendSubtitleStyle("reset", 0);
                        if (refreshAll[0] != null) refreshAll[0].run();
                    })
                    .show();
        }, false);
        compactRowButton(host, resetBtn);
        presetResetRow.addView(resetBtn, new LinearLayout.LayoutParams(0, host.dp(46), 1f));

        if (includeLiveTimingAndVisibility) {
            LinearLayout sync = host.row(card);
            controller.styleControl(sync, "−0.5s", "delay", -500);
            controller.styleControl(sync, "−0.1s", "delay", -100);
            controller.styleControl(sync, "+0.1s", "delay", 100);
            controller.styleControl(sync, "+0.5s", "delay", 500);

            MaterialButton resetSyncBtn = fullRowButton(host, card, () -> {
                controller.sendSubtitleStyle("delay_reset", 0);
                if (refreshAll[0] != null) refreshAll[0].run();
            });
            resetSyncBtn.setText(host.l("تصفير التوقيت (0.0s)", "Reset Timing Offset (0.0s)"));
        }

        refreshAll[0] = () -> {
            if (!card.isAttachedToWindow() && summaryLbl.getText().length() > 0) {
                // Still update text so initial mount and live callbacks stay current
            }
            boolean arabicNow = controller.isArabicUi();
            var st = UnifiedSubtitleConfig.appearance(host);
            summaryLbl.setText(UnifiedSubtitleConfig.appearanceSummary(host, arabicNow));

            refreshSize.run();
            refreshVpos.run();

            var font = UnifiedSubtitleConfig.subtitleFont(host);
            fontBtn.setText(host.l("خط الترجمة: ", "Subtitle Font: ") + fontDisplayName(host, font, arabicNow) + " ▾");

            applyButtonSwatch(host, textColorBtn, st.color(), st.textOpacity());
            textColorBtn.setText(host.l("لون النص والشفافية: ", "Text Color & Opacity: ")
                    + UnifiedSubtitleConfig.textColorLabel(st.color(), arabicNow)
                    + " · " + st.textOpacity() + "% ▾");

            int effBg = st.effectiveBgOpacity();
            applyButtonSwatch(host, bgColorBtn, st.bgColor(), effBg);
            String bgSummary = effBg > 0
                    ? (UnifiedSubtitleConfig.bgColorLabel(st.bgColor(), arabicNow) + " · " + effBg + "%")
                    : (host.l("شفافة", "Transparent") + " · 0%");
            bgColorBtn.setText(host.l("لون الخلفية والشفافية: ", "Background & Opacity: ") + bgSummary + " ▾");

            applyButtonSwatch(host, outlineBtn, st.outlineColor(), st.outline() > 0 ? st.outlineOpacity() : 0);
            String outLevel = UnifiedSubtitleConfig.outlineLevelLabel(st.outline(), arabicNow);
            String outSummary = st.outline() > 0
                    ? (outLevel + " · " + UnifiedSubtitleConfig.outlineColorLabel(st.outlineColor(), arabicNow)
                        + " · " + st.outlineOpacity() + "%")
                    : outLevel;
            outlineBtn.setText(host.l("الإطار الخارجي: ", "Outline: ") + outSummary + " ▾");

            refreshBold.run();
            refreshSdh.run();
            refreshHdr.run();

            boolean dualOn = UnifiedSubtitleConfig.dualSubtitlesEnabled(host);
            int dualPos = UnifiedSubtitleConfig.dualSubPosition(host);
            dualToggleBtn.setText(dualOn ? host.l("المزدوجة: ✓ مفعّلة", "Dual: ✓ ON")
                    : host.l("المزدوجة: ✕ متوقفة", "Dual: ✕ OFF"));
            controller.styleActionBtn(dualToggleBtn, dualOn);

            String posShort = switch (dualPos) {
                case 0 -> host.l("الموضع: أسفل معاً", "Pos: Both Bottom");
                case 2 -> host.l("الموضع: أساسية أعلى", "Pos: Primary Top");
                default -> host.l("الموضع: أساسية أسفل", "Pos: Split Default");
            };
            dualPosBtn.setText(posShort);

            if (secondaryLangBtn[0] != null) {
                String secLang = UnifiedSubtitleConfig.secondaryLanguage(host);
                String secDisp = secLang.isEmpty()
                        ? host.l("بلا لغة ثانوية", "None")
                        : UnifiedSubtitleConfig.languageDisplay(secLang, arabicNow);
                secondaryLangBtn[0].setText(host.l("اللغة الثانوية · ", "Secondary Language · ") + secDisp + " ▾");
            }
            if (secondarySrcBtn[0] != null) {
                secondarySrcBtn[0].setText(controller.secondarySourceSummaryText());
            }
        };
        refreshAll[0].run();
        return refreshAll[0];
    }

    private static void syncPhoneMutation(TvHubSubtitlesController controller) {
        LocalCinemaBackupManager.notifyPhoneSettingsMutated(controller.host);
        if (controller.host.connection != null) {
            controller.host.connection.sendSubtitleConfigToTv();
        }
    }

    private static String fontDisplayName(TvHubActivity host, UnifiedSubtitleConfig.SubtitleFont font, boolean ar) {
        if (font == null || UnifiedSubtitleConfig.SYSTEM_SUBTITLE_FONT.equals(font.id())) {
            return host.l("الخط الافتراضي للنظام", "System Default Font");
        }
        for (BundledFont bf : BUNDLED_FONTS) {
            if (bf.id().equals(font.id())) return ar ? bf.ar() : bf.en();
        }
        if (font.id().startsWith("custom:") && !font.name().isBlank()) return font.name();
        return host.l("الخط الافتراضي للنظام", "System Default Font");
    }

    private static void showFontPickerDialog(TvHubSubtitlesController controller, Runnable[] refreshAll) {
        TvHubActivity host = controller.host;
        boolean ar = controller.isArabicUi();
        var current = UnifiedSubtitleConfig.subtitleFont(host);
        List<UnifiedSubtitleConfig.SubtitleFont> options = new ArrayList<>();
        List<String> labels = new ArrayList<>();

        options.add(new UnifiedSubtitleConfig.SubtitleFont(UnifiedSubtitleConfig.SYSTEM_SUBTITLE_FONT, ""));
        labels.add(host.l("الخط الافتراضي للنظام", "System Default Font"));
        for (BundledFont bf : BUNDLED_FONTS) {
            String name = ar ? bf.ar() : bf.en();
            options.add(new UnifiedSubtitleConfig.SubtitleFont(bf.id(), name));
            labels.add(name);
        }
        if (current.id().startsWith("custom:")) {
            options.add(current);
            labels.add(current.name().isBlank()
                    ? host.l("خط مخصّص على الشاشة", "Custom TV Font")
                    : current.name());
        }

        int checked = 0;
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).id().equals(current.id())) {
                checked = i;
                break;
            }
        }
        new MaterialAlertDialogBuilder(host)
                .setTitle(host.l("خط الترجمة", "Subtitle Font"))
                .setSingleChoiceItems(labels.toArray(new String[0]), checked, (d, which) -> {
                    d.dismiss();
                    UnifiedSubtitleConfig.setSubtitleFont(host, options.get(which));
                    syncPhoneMutation(controller);
                    controller.sendSubtitleStyle("appearance_refresh", 0);
                    if (refreshAll[0] != null) refreshAll[0].run();
                })
                .setNegativeButton(host.l("إلغاء", "Cancel"), null)
                .show();
    }

    /** 1. Merged Text Color & Opacity popup (10 swatches + 0%–100% slider). */
    private static void showTextColorOpacityDialog(TvHubSubtitlesController controller, Runnable[] refreshAll) {
        TvHubActivity host = controller.host;
        boolean ar = controller.isArabicUi();
        LinearLayout body = popupBody(host);

        int[] colors = UnifiedSubtitleConfig.TEXT_COLORS;
        String[] names = new String[colors.length];
        for (int i = 0; i < colors.length; i++) {
            names[i] = UnifiedSubtitleConfig.textColorLabel(colors[i], ar);
        }

        final Runnable[] refreshDialog = {null};
        Runnable refreshGrid = addSwatchGrid(host, body, colors, names, 2,
                () -> {
                    int cur = UnifiedSubtitleConfig.textColor(host);
                    for (int i = 0; i < colors.length; i++) {
                        if (UnifiedSubtitleConfig.isSameSubtitleColor(cur, colors[i])) return i;
                    }
                    return 0;
                },
                picked -> {
                    controller.sendSubtitleStyle("color", picked);
                    if (refreshDialog[0] != null) refreshDialog[0].run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        Runnable refreshSlider = addPhoneSliderRow(
                host, body,
                host.l("شفافية النص", "Text Opacity"),
                0, 100, 10,
                () -> UnifiedSubtitleConfig.textOpacity(host),
                val -> val + "%",
                next -> {
                    controller.sendSubtitleStyle("text_opacity", next);
                    if (refreshDialog[0] != null) refreshDialog[0].run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        refreshDialog[0] = () -> {
            refreshGrid.run();
            refreshSlider.run();
        };
        showPopupDialog(host, host.l("لون النص والشفافية", "Text Color & Opacity"), body);
    }

    /** 2. Merged Background Color & Opacity popup (5 dark swatches + 0%–100% slider). */
    private static void showBgColorOpacityDialog(TvHubSubtitlesController controller, Runnable[] refreshAll) {
        TvHubActivity host = controller.host;
        boolean ar = controller.isArabicUi();
        LinearLayout body = popupBody(host);

        int[] colors = UnifiedSubtitleConfig.BG_COLORS;
        String[] names = new String[colors.length];
        for (int i = 0; i < colors.length; i++) {
            names[i] = UnifiedSubtitleConfig.bgColorLabel(colors[i], ar);
        }

        final Runnable[] refreshDialog = {null};
        Runnable refreshGrid = addSwatchGrid(host, body, colors, names, 2,
                () -> {
                    int cur = UnifiedSubtitleConfig.bgColor(host);
                    for (int i = 0; i < colors.length; i++) {
                        if (UnifiedSubtitleConfig.isSameBgColor(cur, colors[i])) return i;
                    }
                    return 0;
                },
                picked -> {
                    controller.sendSubtitleStyle("bg_color", picked);
                    if (UnifiedSubtitleConfig.effectiveBgOpacity(host) == 0) {
                        controller.sendSubtitleStyle("bg_opacity", 70);
                    }
                    if (refreshDialog[0] != null) refreshDialog[0].run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        Runnable refreshSlider = addPhoneSliderRow(
                host, body,
                host.l("شفافية الخلفية", "Background Opacity"),
                0, 100, 10,
                () -> UnifiedSubtitleConfig.effectiveBgOpacity(host),
                val -> val + "%",
                next -> {
                    controller.sendSubtitleStyle("bg_opacity", next);
                    if (refreshDialog[0] != null) refreshDialog[0].run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        refreshDialog[0] = () -> {
            refreshGrid.run();
            refreshSlider.run();
        };
        showPopupDialog(host, host.l("لون الخلفية والشفافية", "Background Color & Opacity"), body);
    }

    /** 3. Merged Outline Style, Color & Opacity popup (Thickness selector + 5 swatches + 0%–100% slider). */
    private static void showOutlineStyleDialog(TvHubSubtitlesController controller, Runnable[] refreshAll) {
        TvHubActivity host = controller.host;
        boolean ar = controller.isArabicUi();
        LinearLayout body = popupBody(host);

        TextView thickTitle = host.label(host.l("سُمك الإطار", "Outline Thickness"), 13);
        thickTitle.setTextColor(GOLD);
        thickTitle.setTypeface(Typeface.DEFAULT_BOLD);
        thickTitle.setPadding(0, 0, 0, host.dp(6));
        body.addView(thickTitle);

        LinearLayout segRow = new LinearLayout(host);
        segRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(-1, -2);
        srLp.bottomMargin = host.dp(10);
        body.addView(segRow, srLp);

        List<MaterialButton> segBtns = new ArrayList<>(4);
        final Runnable[] refreshDialog = {null};
        for (int i = 0; i < 4; i++) {
            final int level = i;
            MaterialButton btn = host.button(UnifiedSubtitleConfig.outlineLevelLabel(i, ar), () -> {
                controller.sendSubtitleStyle("outline", level);
                if (refreshDialog[0] != null) refreshDialog[0].run();
                if (refreshAll[0] != null) refreshAll[0].run();
            }, false);
            btn.setSingleLine(true);
            btn.setTextSize(11.5f);
            btn.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, host.dp(42), 1f);
            if (i < 3) bLp.setMarginEnd(host.dp(5));
            segRow.addView(btn, bLp);
            segBtns.add(btn);
        }

        TextView colorTitle = host.label(host.l("لون الإطار", "Outline Color"), 13);
        colorTitle.setTextColor(GOLD);
        colorTitle.setTypeface(Typeface.DEFAULT_BOLD);
        colorTitle.setPadding(0, host.dp(2), 0, host.dp(6));
        body.addView(colorTitle);

        int[] colors = UnifiedSubtitleConfig.OUTLINE_COLORS;
        String[] names = new String[colors.length];
        for (int i = 0; i < colors.length; i++) {
            names[i] = UnifiedSubtitleConfig.outlineColorLabel(colors[i], ar);
        }

        Runnable refreshGrid = addSwatchGrid(host, body, colors, names, 2,
                () -> {
                    int cur = UnifiedSubtitleConfig.outlineColor(host);
                    for (int i = 0; i < colors.length; i++) {
                        if (UnifiedSubtitleConfig.isSameOutlineColor(cur, colors[i])) return i;
                    }
                    return 0;
                },
                picked -> {
                    controller.sendSubtitleStyle("outline_color", picked);
                    if (refreshDialog[0] != null) refreshDialog[0].run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        Runnable refreshSlider = addPhoneSliderRow(
                host, body,
                host.l("شفافية الإطار", "Outline Opacity"),
                0, 100, 10,
                () -> UnifiedSubtitleConfig.outlineOpacity(host),
                val -> val + "%",
                next -> {
                    controller.sendSubtitleStyle("outline_opacity", next);
                    if (next > 0 && UnifiedSubtitleConfig.outlineLevel(host) == 0) {
                        controller.sendSubtitleStyle("outline", 2);
                    }
                    if (refreshDialog[0] != null) refreshDialog[0].run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        refreshDialog[0] = () -> {
            int activeLvl = UnifiedSubtitleConfig.outlineLevel(host);
            for (int i = 0; i < segBtns.size(); i++) {
                controller.styleActionBtn(segBtns.get(i), i == activeLvl);
            }
            refreshGrid.run();
            refreshSlider.run();
        };
        refreshDialog[0].run();
        showPopupDialog(host, host.l("الإطار الخارجي", "Outline Style, Color & Opacity"), body);
    }

    private static LinearLayout popupBody(TvHubActivity host) {
        LinearLayout body = host.column();
        body.setPadding(host.dp(18), host.dp(12), host.dp(18), host.dp(8));
        return body;
    }

    private static void showPopupDialog(TvHubActivity host, String title, LinearLayout body) {
        ScrollView scroll = new ScrollView(host);
        scroll.addView(body);
        AlertDialog dlg = new MaterialAlertDialogBuilder(host)
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton(host.l("تم", "Done"), null)
                .create();
        dlg.show();
    }

    private static Runnable addSwatchGrid(
            TvHubActivity host,
            LinearLayout parent,
            int[] colors,
            String[] names,
            int columns,
            IntSupplier activeIndexSupplier,
            IntConsumer onPicked) {
        List<LinearLayout> cells = new ArrayList<>(colors.length);
        List<TextView> nameViews = new ArrayList<>(colors.length);
        List<TextView> checkViews = new ArrayList<>(colors.length);

        LinearLayout currentRow = null;
        for (int i = 0; i < colors.length; i++) {
            if (i % columns == 0) {
                currentRow = new LinearLayout(host);
                currentRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                rLp.bottomMargin = host.dp(8);
                parent.addView(currentRow, rLp);
            }
            final int swatchColor = colors[i];
            LinearLayout cell = new LinearLayout(host);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setClickable(true);
            cell.setFocusable(true);
            cell.setPadding(host.dp(11), host.dp(10), host.dp(11), host.dp(10));

            View dot = new View(host);
            dot.setBackground(createSwatchDot(host, swatchColor, 100));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(host.dp(16), host.dp(16));
            dLp.setMarginEnd(host.dp(8));
            cell.addView(dot, dLp);

            TextView tv = host.label(names[i], 13);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            cell.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView check = host.label("✓", 13);
            check.setTextColor(GOLD);
            check.setTypeface(Typeface.DEFAULT_BOLD);
            cell.addView(check, new LinearLayout.LayoutParams(-2, -2));

            cell.setOnClickListener(v -> onPicked.accept(swatchColor));

            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
            if ((i % columns) < columns - 1) cLp.setMarginEnd(host.dp(8));
            currentRow.addView(cell, cLp);

            cells.add(cell);
            nameViews.add(tv);
            checkViews.add(check);
        }

        int rem = colors.length % columns;
        if (rem != 0 && currentRow != null) {
            for (int p = rem; p < columns; p++) {
                View sp = new View(host);
                sp.setVisibility(View.INVISIBLE);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, host.dp(1), 1f);
                if (p < columns - 1) sLp.setMarginEnd(host.dp(8));
                currentRow.addView(sp, sLp);
            }
        }

        Runnable refresh = () -> {
            int active = activeIndexSupplier.getAsInt();
            for (int i = 0; i < cells.size(); i++) {
                boolean sel = (i == active);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(host.dp(10));
                bg.setColor(sel ? 0x2AF59E0B : SURFACE);
                bg.setStroke(host.dp(1), sel ? GOLD : EDGE);
                cells.get(i).setBackground(bg);
                nameViews.get(i).setTextColor(sel ? 0xFFFDE68A : TITLE);
                nameViews.get(i).setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                checkViews.get(i).setVisibility(sel ? View.VISIBLE : View.GONE);
            }
        };
        refresh.run();
        return refresh;
    }

    private static Runnable addPhoneSliderRow(
            TvHubActivity host,
            LinearLayout parent,
            String title,
            int min,
            int max,
            int step,
            IntSupplier valueSupplier,
            IntFunction<String> formatter,
            IntConsumer onChanged) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(host.dp(12), host.dp(9), host.dp(12), host.dp(9));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(host.dp(12));
        bg.setColor(SURFACE);
        bg.setStroke(host.dp(1), EDGE);
        box.setBackground(bg);

        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleTv = host.label(title, 13);
        titleTv.setTextColor(TITLE);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(titleTv, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView valTv = host.label("", 12);
        valTv.setTextColor(GOLD);
        valTv.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(valTv);
        box.addView(head, new LinearLayout.LayoutParams(-1, -2));

        int stepsCount = Math.max(1, (max - min) / Math.max(1, step));
        SeekBar seek = new SeekBar(host);
        seek.setMax(stepsCount);
        seek.setProgressTintList(ColorStateList.valueOf(GOLD));
        seek.setThumbTintList(ColorStateList.valueOf(GOLD));
        box.addView(seek, new LinearLayout.LayoutParams(-1, -2));

        final boolean[] updating = {false};
        Runnable refresh = () -> {
            updating[0] = true;
            int raw = Math.max(min, Math.min(max, valueSupplier.getAsInt()));
            int idx = Math.max(0, Math.min(stepsCount, Math.round((raw - min) / (float) Math.max(1, step))));
            if (seek.getProgress() != idx) seek.setProgress(idx);
            valTv.setText(formatter.apply(raw));
            updating[0] = false;
        };
        refresh.run();

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int val = Math.max(min, Math.min(max, min + progress * step));
                valTv.setText(formatter.apply(val));
                if (fromUser && !updating[0]) {
                    onChanged.accept(val);
                }
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = host.dp(6);
        parent.addView(box, lp);
        return refresh;
    }

    private static Runnable addEnhancementSwitchRow(
            TvHubActivity host,
            LinearLayout parent,
            String title,
            String subtitle,
            BooleanSupplier stateSupplier,
            java.util.function.Consumer<Boolean> onToggled) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setFocusable(true);
        row.setPadding(host.dp(12), host.dp(10), host.dp(12), host.dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(host.dp(12));
        bg.setColor(SURFACE);
        bg.setStroke(host.dp(1), EDGE);
        row.setBackground(bg);

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = host.label(title, 13);
        t1.setTextColor(TITLE);
        t1.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(t1);

        TextView t2 = host.label(subtitle, 11);
        t2.setTextColor(BODY);
        t2.setPadding(0, host.dp(2), 0, 0);
        col.addView(t2);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

        SwitchCompat sw = new SwitchCompat(host);
        sw.setThumbTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{GOLD, 0xFFA1A1AA}));
        sw.setTrackTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{0x66FBBF24, 0xFF3F3F46}));
        sw.setClickable(false);
        sw.setFocusable(false);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-2, -2);
        sLp.setMarginStart(host.dp(10));
        row.addView(sw, sLp);

        Runnable refresh = () -> sw.setChecked(stateSupplier.getAsBoolean());
        refresh.run();

        row.setOnClickListener(v -> {
            boolean next = !stateSupplier.getAsBoolean();
            sw.setChecked(next);
            onToggled.accept(next);
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = host.dp(6);
        parent.addView(row, lp);
        return refresh;
    }

    private static MaterialButton fullRowButton(TvHubActivity host, LinearLayout parent, Runnable action) {
        MaterialButton btn = host.button("", action, false);
        btn.setAllCaps(false);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = host.dp(6);
        parent.addView(btn, lp);
        return btn;
    }

    private static void compactRowButton(TvHubActivity host, MaterialButton btn) {
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setTextSize(12);
        btn.setPadding(host.dp(6), 0, host.dp(6), 0);
    }

    private static GradientDrawable createSwatchDot(TvHubActivity host, int color, int opacityPercent) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        int effective = opacityPercent <= 0
                ? 0x22FFFFFF
                : UnifiedSubtitleConfig.applyColorOpacity(color | 0xFF000000, Math.max(25, opacityPercent));
        dot.setColor(effective);
        int rgb = color | 0xFF000000;
        boolean dark = (Color.red(rgb) * 299 + Color.green(rgb) * 587 + Color.blue(rgb) * 114) / 1000 < 75;
        dot.setStroke(host.dp(1), dark ? 0xCCEDE4D3 : 0x88000000);
        dot.setSize(host.dp(14), host.dp(14));
        return dot;
    }

    private static void applyButtonSwatch(TvHubActivity host, MaterialButton btn, int color, int opacityPercent) {
        btn.setIcon(createSwatchDot(host, color, opacityPercent));
        btn.setIconTint(null);
    }
}
