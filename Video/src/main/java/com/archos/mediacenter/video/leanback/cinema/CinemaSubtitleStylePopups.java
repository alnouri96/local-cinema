package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.Subtitle3DTextView;
import com.archos.mediacenter.video.player.SubtitleTextView;
import com.meedx.providers.UnifiedSubtitleConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.arabic;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.dp;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.enableMarquee;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.label;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.rounded;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.subtitleDialog;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.text;

/**
 * Obsidian-gold-silver glass D-pad slider primitives and merged popups for unified subtitle appearance:
 * 1) Text Color & Opacity (10 swatches + 0%–100% D-pad Left/Right opacity slider)
 * 2) Background Color & Opacity (5 dark swatches + 0%–100% D-pad Left/Right opacity slider)
 * 3) Outline Style, Color & Opacity (None/Thin/Medium/Bold D-pad selector + 5 swatches + 0%–100% slider)
 */
public final class CinemaSubtitleStylePopups {

    private CinemaSubtitleStylePopups() {}

    static final class SliderHandle {
        final LinearLayout root;
        final Runnable refresh;

        SliderHandle(LinearLayout root, Runnable refresh) {
            this.root = root;
            this.refresh = refresh;
        }
    }

    /** Sleek obsidian-gold progress rail with glowing gold fill and thumb. */
    private static final class GoldSliderBarView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float fraction;

        GoldSliderBarView(Context context) {
            super(context);
            trackPaint.setStyle(Paint.Style.FILL);
            trackPaint.setColor(0x5518181D);
            edgePaint.setStyle(Paint.Style.STROKE);
            edgePaint.setStrokeWidth(Math.max(1f, dp(context, 1)));
            edgePaint.setColor(CinemaSettingsStyle.EDGE);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(CinemaSettingsStyle.GLOW);
            thumbPaint.setStyle(Paint.Style.FILL);
            thumbPaint.setColor(CinemaSettingsStyle.GLINT);
        }

        void setFraction(float value) {
            float clamped = Math.max(0f, Math.min(1f, value));
            if (Math.abs(fraction - clamped) < 0.001f) return;
            fraction = clamped;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float barH = dp(getContext(), 6);
            float thumbR = dp(getContext(), 6.5f);
            float padX = thumbR + dp(getContext(), 2);
            float left = padX;
            float right = Math.max(left + 1f, w - padX);
            float cy = h * 0.5f;
            float top = cy - barH * 0.5f;
            float bottom = cy + barH * 0.5f;
            float r = barH * 0.5f;

            rect.set(left, top, right, bottom);
            canvas.drawRoundRect(rect, r, r, trackPaint);
            canvas.drawRoundRect(rect, r, r, edgePaint);

            float knobX = left + (right - left) * fraction;
            if (fraction > 0f) {
                rect.set(left, top, Math.max(left + barH, knobX), bottom);
                canvas.drawRoundRect(rect, r, r, fillPaint);
            }
            canvas.drawCircle(knobX, cy, thumbR, thumbPaint);
        }
    }

    /**
     * Full-width obsidian-gold glass slider row supporting direct D-Pad Left / Right step adjustment
     * while focused, without needing to focus separate +/- buttons.
     */
    static SliderHandle addDpadSliderRow(
            Activity a,
            LinearLayout parent,
            int iconRes,
            String title,
            int min,
            int max,
            int step,
            int resetDefault,
            IntSupplier valueSupplier,
            IntFunction<String> valueFormatter,
            IntConsumer onValueChanged) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setBackground(CinemaSettingsStyle.subtitleCard(a, 14));
        row.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));

        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        if (iconRes != 0) {
            ImageView glyph = new ImageView(a);
            glyph.setImageResource(iconRes);
            glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            CinemaSettingsStyle.badge(glyph, CinemaSettingsStyle.GOLD);
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(a, 38), dp(a, 38));
            icLp.setMarginEnd(dp(a, 12));
            header.addView(glyph, icLp);
        }

        LinearLayout titleCol = new LinearLayout(a);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = text(a, CinemaTokens.BODY, true);
        titleTv.setText(title);
        titleTv.setTextColor(CinemaSettingsStyle.TITLE);
        enableMarquee(titleTv);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        titleCol.addView(titleTv);

        TextView hintTv = text(a, 12, false);
        hintTv.setText(a.getString(R.string.cinema_sub_dpad_adjust_hint));
        hintTv.setTextColor(CinemaSettingsStyle.SILVER);
        hintTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        hintTv.setPadding(0, dp(a, 2), 0, 0);
        titleCol.addView(hintTv);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView badgeTv = text(a, 13, true);
        badgeTv.setTextColor(CinemaSettingsStyle.GLOW);
        badgeTv.setBackground(rounded(CinemaSettingsStyle.GOLD_FILL, dp(a, 8), CinemaSettingsStyle.EDGE));
        badgeTv.setPadding(dp(a, 10), dp(a, 4), dp(a, 10), dp(a, 4));
        badgeTv.setSingleLine(true);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(-2, -2);
        badgeLp.setMarginStart(dp(a, 10));
        header.addView(badgeTv, badgeLp);
        row.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // Physical LTR slider rail so Left always decreases (◀ −) and Right always increases (+ ▶)
        LinearLayout railRow = new LinearLayout(a);
        railRow.setOrientation(LinearLayout.HORIZONTAL);
        railRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        railRow.setGravity(Gravity.CENTER_VERTICAL);
        railRow.setPadding(iconRes != 0 ? dp(a, 50) : 0, dp(a, 6), 0, 0);

        TextView minusHint = text(a, 13, true);
        minusHint.setText("◀ −");
        minusHint.setTextColor(CinemaSettingsStyle.BRIGHT_SILVER);
        railRow.addView(minusHint, new LinearLayout.LayoutParams(-2, -2));

        GoldSliderBarView sliderBar = new GoldSliderBarView(a);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(0, dp(a, 22), 1f);
        barLp.setMargins(dp(a, 10), 0, dp(a, 10), 0);
        railRow.addView(sliderBar, barLp);

        TextView plusHint = text(a, 13, true);
        plusHint.setText("+ ▶");
        plusHint.setTextColor(CinemaSettingsStyle.BRIGHT_SILVER);
        railRow.addView(plusHint, new LinearLayout.LayoutParams(-2, -2));
        row.addView(railRow, new LinearLayout.LayoutParams(-1, -2));

        Runnable refresh = () -> {
            int val = Math.max(min, Math.min(max, valueSupplier.getAsInt()));
            float frac = max > min ? (val - min) / (float) (max - min) : 0f;
            sliderBar.setFraction(frac);
            String formatted = valueFormatter.apply(val);
            badgeTv.setText(formatted);
            minusHint.setAlpha(val > min ? 1f : 0.35f);
            plusHint.setAlpha(val < max ? 1f : 0.35f);
            row.setContentDescription(title + ", " + formatted);
        };
        refresh.run();

        IntConsumer applyDelta = delta -> {
            int cur = Math.max(min, Math.min(max, valueSupplier.getAsInt()));
            int next = Math.max(min, Math.min(max, cur + delta));
            if (next != cur) {
                onValueChanged.accept(next);
            }
            refresh.run();
        };

        row.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_MINUS) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    applyDelta.accept(-step);
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_PLUS
                    || keyCode == KeyEvent.KEYCODE_EQUALS) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    applyDelta.accept(step);
                }
                return true;
            }
            return false;
        });

        row.setOnClickListener(v -> {
            int cur = Math.max(min, Math.min(max, valueSupplier.getAsInt()));
            int next = cur + step > max ? resetDefault : cur + step;
            if (next != cur) {
                onValueChanged.accept(next);
                refresh.run();
            }
        });

        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.SeekBar");
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 8);
        parent.addView(row, lp);
        return new SliderHandle(row, refresh);
    }

    /** Full-width D-pad Left/Right segmented selector row (used for Outline Thickness: None/Thin/Medium/Bold). */
    private static SliderHandle addDpadSegmentedRow(
            Activity a,
            LinearLayout parent,
            String title,
            String[] segmentLabels,
            IntSupplier indexSupplier,
            IntConsumer onIndexChanged) {
        boolean rtl = arabic(a);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setBackground(CinemaSettingsStyle.subtitleCard(a, 14));
        row.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));

        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleTv = text(a, CinemaTokens.BODY, true);
        titleTv.setText(title);
        titleTv.setTextColor(CinemaSettingsStyle.TITLE);
        header.addView(titleTv, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView hintTv = text(a, 12, false);
        hintTv.setText("◀ / ▶");
        hintTv.setTextColor(CinemaSettingsStyle.GLOW);
        header.addView(hintTv);
        row.addView(header, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout pillsRow = new LinearLayout(a);
        pillsRow.setOrientation(LinearLayout.HORIZONTAL);
        pillsRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(-1, -2);
        prLp.topMargin = dp(a, 8);
        row.addView(pillsRow, prLp);

        List<TextView> pills = new ArrayList<>(segmentLabels.length);
        for (int i = 0; i < segmentLabels.length; i++) {
            TextView pill = text(a, 13, true);
            pill.setText(segmentLabels[i]);
            pill.setGravity(Gravity.CENTER);
            pill.setSingleLine(true);
            pill.setEllipsize(TextUtils.TruncateAt.END);
            pill.setPadding(dp(a, 8), dp(a, 7), dp(a, 8), dp(a, 7));
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i < segmentLabels.length - 1) pLp.setMarginEnd(dp(a, 6));
            pillsRow.addView(pill, pLp);
            pills.add(pill);
        }

        Runnable refresh = () -> {
            int active = Math.max(0, Math.min(segmentLabels.length - 1, indexSupplier.getAsInt()));
            for (int i = 0; i < pills.size(); i++) {
                boolean sel = (i == active);
                TextView pill = pills.get(i);
                pill.setText(sel ? ("✓ " + segmentLabels[i]) : segmentLabels[i]);
                pill.setTextColor(sel ? CinemaSettingsStyle.GLINT : CinemaSettingsStyle.BODY);
                pill.setBackground(rounded(
                        sel ? CinemaSettingsStyle.GOLD_FILL : 0x3318181D,
                        dp(a, 9),
                        sel ? CinemaSettingsStyle.GLOW : CinemaSettingsStyle.EDGE));
            }
            row.setContentDescription(title + ", " + segmentLabels[active]);
        };
        refresh.run();

        row.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                int delta = (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) ? (rtl ? -1 : 1) : (rtl ? 1 : -1);
                int cur = Math.max(0, Math.min(segmentLabels.length - 1, indexSupplier.getAsInt()));
                int next = Math.max(0, Math.min(segmentLabels.length - 1, cur + delta));
                if (next != cur) {
                    onIndexChanged.accept(next);
                    refresh.run();
                }
            }
            return true;
        });

        row.setOnClickListener(v -> {
            int cur = Math.max(0, Math.min(segmentLabels.length - 1, indexSupplier.getAsInt()));
            int next = (cur + 1) % segmentLabels.length;
            onIndexChanged.accept(next);
            refresh.run();
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 10);
        parent.addView(row, lp);
        return new SliderHandle(row, refresh);
    }

    /** Creates a circular color swatch drawable with high-contrast fine border. */
    public static GradientDrawable createColorSwatchDot(Context c, int color, int opacityPercent) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        int effective = opacityPercent <= 0
                ? 0x22FFFFFF
                : UnifiedSubtitleConfig.applyColorOpacity(color | 0xFF000000, Math.max(25, opacityPercent));
        d.setColor(effective);
        int rgb = color | 0xFF000000;
        boolean dark = (Color.red(rgb) * 299 + Color.green(rgb) * 587 + Color.blue(rgb) * 114) / 1000 < 75;
        d.setStroke(Math.max(1, dp(c, 1.3f)), dark ? 0xCCEDE4D3 : 0x88000000);
        return d;
    }

    /** 1. Merged Text Color & Opacity glass popup (10 swatches + 0%–100% D-pad Left/Right slider). */
    public static AlertDialog showTextColorOpacityPopup(
            Activity a,
            Consumer<Boolean> dialogOpenHook,
            Runnable onLiveMutated,
            View anchor) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return null;
        boolean ar = arabic(a);
        PopupShell shell = createPopupShell(a, a.getString(R.string.cinema_sub_text_color_opacity));

        int[] colors = UnifiedSubtitleConfig.TEXT_COLORS;
        String[] names = new String[colors.length];
        for (int i = 0; i < colors.length; i++) {
            names[i] = UnifiedSubtitleConfig.textColorLabel(colors[i], ar);
        }

        final Runnable[] refreshAll = {null};
        SwatchGrid grid = addSwatchGrid(a, shell.body, colors, names, 2,
                () -> {
                    int cur = UnifiedSubtitleConfig.textColor(a);
                    for (int i = 0; i < colors.length; i++) {
                        if (UnifiedSubtitleConfig.isSameSubtitleColor(cur, colors[i])) return i;
                    }
                    return 0;
                },
                pickedColor -> {
                    UnifiedSubtitleConfig.changeAppearance(a, false, "color", pickedColor);
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    if (onLiveMutated != null) onLiveMutated.run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        SliderHandle opacitySlider = addDpadSliderRow(
                a, shell.body, 0,
                a.getString(R.string.cinema_sub_text_opacity),
                0, 100, 10, 100,
                () -> UnifiedSubtitleConfig.textOpacity(a),
                val -> val + "%",
                nextOpacity -> {
                    UnifiedSubtitleConfig.changeAppearance(a, false, "text_opacity", nextOpacity);
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    if (onLiveMutated != null) onLiveMutated.run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        refreshAll[0] = () -> {
            refreshPopupPreview(a, shell.preview);
            grid.refresh.run();
            opacitySlider.refresh.run();
        };
        refreshAll[0].run();

        return presentPopup(a, shell, grid.initialFocus != null ? grid.initialFocus : opacitySlider.root,
                dialogOpenHook, anchor);
    }

    /** 2. Merged Background Color & Opacity glass popup (5 dark swatches + 0%–100% D-pad Left/Right slider). */
    public static AlertDialog showBackgroundColorOpacityPopup(
            Activity a,
            Consumer<Boolean> dialogOpenHook,
            Runnable onLiveMutated,
            View anchor) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return null;
        boolean ar = arabic(a);
        PopupShell shell = createPopupShell(a, a.getString(R.string.cinema_sub_bg_color_opacity));

        int[] colors = UnifiedSubtitleConfig.BG_COLORS;
        String[] names = new String[colors.length];
        for (int i = 0; i < colors.length; i++) {
            names[i] = UnifiedSubtitleConfig.bgColorLabel(colors[i], ar);
        }

        final Runnable[] refreshAll = {null};
        SwatchGrid grid = addSwatchGrid(a, shell.body, colors, names, 2,
                () -> {
                    int cur = UnifiedSubtitleConfig.bgColor(a);
                    for (int i = 0; i < colors.length; i++) {
                        if (UnifiedSubtitleConfig.isSameBgColor(cur, colors[i])) return i;
                    }
                    return 0;
                },
                pickedColor -> {
                    UnifiedSubtitleConfig.changeAppearance(a, false, "bg_color", pickedColor);
                    if (UnifiedSubtitleConfig.effectiveBgOpacity(a) == 0) {
                        UnifiedSubtitleConfig.changeAppearance(a, false, "bg_opacity", 70);
                    }
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    if (onLiveMutated != null) onLiveMutated.run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        SliderHandle opacitySlider = addDpadSliderRow(
                a, shell.body, 0,
                a.getString(R.string.cinema_sub_bg_opacity),
                0, 100, 10, 70,
                () -> UnifiedSubtitleConfig.effectiveBgOpacity(a),
                val -> val + "%",
                nextOpacity -> {
                    UnifiedSubtitleConfig.changeAppearance(a, false, "bg_opacity", nextOpacity);
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    if (onLiveMutated != null) onLiveMutated.run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        refreshAll[0] = () -> {
            refreshPopupPreview(a, shell.preview);
            grid.refresh.run();
            opacitySlider.refresh.run();
        };
        refreshAll[0].run();

        return presentPopup(a, shell, opacitySlider.root, dialogOpenHook, anchor);
    }

    /** 3. Merged Outline Style, Color & Opacity glass popup (Thickness selector + 5 swatches + 0%–100% slider). */
    public static AlertDialog showOutlineStylePopup(
            Activity a,
            Consumer<Boolean> dialogOpenHook,
            Runnable onLiveMutated,
            View anchor) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return null;
        boolean ar = arabic(a);
        PopupShell shell = createPopupShell(a, a.getString(R.string.cinema_sub_outline_style));

        String[] thicknessLabels = new String[]{
                UnifiedSubtitleConfig.outlineLevelLabel(0, ar),
                UnifiedSubtitleConfig.outlineLevelLabel(1, ar),
                UnifiedSubtitleConfig.outlineLevelLabel(2, ar),
                UnifiedSubtitleConfig.outlineLevelLabel(3, ar)
        };

        final Runnable[] refreshAll = {null};
        SliderHandle thicknessRow = addDpadSegmentedRow(
                a, shell.body,
                a.getString(R.string.cinema_sub_outline_thickness),
                thicknessLabels,
                () -> UnifiedSubtitleConfig.outlineLevel(a),
                nextLevel -> {
                    UnifiedSubtitleConfig.changeAppearance(a, false, "outline", nextLevel);
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    if (onLiveMutated != null) onLiveMutated.run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        TextView colorHeader = text(a, 12.5f, true);
        colorHeader.setText(a.getString(R.string.cinema_sub_outline_color));
        colorHeader.setTextColor(CinemaSettingsStyle.GLOW);
        colorHeader.setPaddingRelative(dp(a, 4), dp(a, 2), dp(a, 4), dp(a, 6));
        shell.body.addView(colorHeader);

        int[] colors = UnifiedSubtitleConfig.OUTLINE_COLORS;
        String[] names = new String[colors.length];
        for (int i = 0; i < colors.length; i++) {
            names[i] = UnifiedSubtitleConfig.outlineColorLabel(colors[i], ar);
        }

        SwatchGrid grid = addSwatchGrid(a, shell.body, colors, names, 3,
                () -> {
                    int cur = UnifiedSubtitleConfig.outlineColor(a);
                    for (int i = 0; i < colors.length; i++) {
                        if (UnifiedSubtitleConfig.isSameOutlineColor(cur, colors[i])) return i;
                    }
                    return 0;
                },
                pickedColor -> {
                    UnifiedSubtitleConfig.changeAppearance(a, false, "outline_color", pickedColor);
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    if (onLiveMutated != null) onLiveMutated.run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        SliderHandle opacitySlider = addDpadSliderRow(
                a, shell.body, 0,
                a.getString(R.string.cinema_sub_outline_opacity),
                0, 100, 10, 100,
                () -> UnifiedSubtitleConfig.outlineOpacity(a),
                val -> val + "%",
                nextOpacity -> {
                    UnifiedSubtitleConfig.changeAppearance(a, false, "outline_opacity", nextOpacity);
                    if (nextOpacity > 0 && UnifiedSubtitleConfig.outlineLevel(a) == 0) {
                        UnifiedSubtitleConfig.changeAppearance(a, false, "outline", 2);
                    }
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    if (onLiveMutated != null) onLiveMutated.run();
                    if (refreshAll[0] != null) refreshAll[0].run();
                });

        refreshAll[0] = () -> {
            refreshPopupPreview(a, shell.preview);
            thicknessRow.refresh.run();
            grid.refresh.run();
            opacitySlider.refresh.run();
        };
        refreshAll[0].run();

        return presentPopup(a, shell, thicknessRow.root, dialogOpenHook, anchor);
    }

    private record PopupShell(String title, ScrollView scroll, LinearLayout body, SubtitleTextView preview) {}

    private record SwatchGrid(View initialFocus, Runnable refresh) {}

    private static PopupShell createPopupShell(Activity a, String title) {
        int dir = arabic(a) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(dir);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(dir);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 12));
        scroll.addView(body);

        FrameLayout previewBox = new FrameLayout(a);
        previewBox.setBackground(rounded(0xCC0A0A0D, dp(a, 12), CinemaSettingsStyle.EDGE));
        previewBox.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, dp(a, 66));
        pLp.bottomMargin = dp(a, 10);

        SubtitleTextView preview = new SubtitleTextView(a);
        preview.setGravity(Gravity.CENTER);
        preview.setMaxLines(1);
        preview.setText(label(a, "هذا مثال على شكل الترجمة", "This is a subtitle sample"));
        previewBox.addView(preview, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        body.addView(previewBox, pLp);

        return new PopupShell(title, scroll, body, preview);
    }

    private static void refreshPopupPreview(Activity a, SubtitleTextView preview) {
        var style = UnifiedSubtitleConfig.appearance(a);
        Subtitle3DTextView.applyCaptionTypeface(preview,
                CinemaSubtitleSyncBridge.subtitleTypeface(a, false, style.boldText()));
        preview.applyUnifiedAppearance(style, style.hdrDimmer());
        preview.setTextSize(17f);
    }

    private static SwatchGrid addSwatchGrid(
            Activity a,
            LinearLayout parent,
            int[] colors,
            String[] names,
            int columns,
            IntSupplier activeIndexSupplier,
            IntConsumer onPicked) {
        List<LinearLayout> cells = new ArrayList<>(colors.length);
        List<TextView> labels = new ArrayList<>(colors.length);
        List<TextView> checks = new ArrayList<>(colors.length);

        LinearLayout currentRow = null;
        for (int i = 0; i < colors.length; i++) {
            if (i % columns == 0) {
                currentRow = new LinearLayout(a);
                currentRow.setOrientation(LinearLayout.HORIZONTAL);
                currentRow.setClipChildren(false);
                currentRow.setClipToPadding(false);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                rLp.bottomMargin = dp(a, 8);
                parent.addView(currentRow, rLp);
            }
            final int swatchColor = colors[i];
            LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setFocusable(true);
            cell.setClickable(true);
            cell.setMinimumHeight(dp(a, 46));
            cell.setPadding(dp(a, 12), dp(a, 9), dp(a, 12), dp(a, 9));

            View dot = new View(a);
            dot.setBackground(createColorSwatchDot(a, swatchColor, 100));
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(a, 18), dp(a, 18));
            dotLp.setMarginEnd(dp(a, 9));
            cell.addView(dot, dotLp);

            TextView nameTv = text(a, 13.5f, true);
            nameTv.setText(names[i]);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            nameTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            cell.addView(nameTv, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView checkBadge = text(a, 13, true);
            checkBadge.setText("✓");
            checkBadge.setTextColor(CinemaSettingsStyle.GLOW);
            checkBadge.setPaddingRelative(dp(a, 6), 0, 0, 0);
            cell.addView(checkBadge, new LinearLayout.LayoutParams(-2, -2));

            cell.setOnClickListener(v -> onPicked.accept(swatchColor));

            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
            if ((i % columns) < columns - 1) cLp.setMarginEnd(dp(a, 8));
            currentRow.addView(cell, cLp);

            cells.add(cell);
            labels.add(nameTv);
            checks.add(checkBadge);
        }

        int remainder = colors.length % columns;
        if (remainder != 0 && currentRow != null) {
            for (int pad = remainder; pad < columns; pad++) {
                View spacer = new View(a);
                spacer.setVisibility(View.INVISIBLE);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, dp(a, 1), 1f);
                if (pad < columns - 1) sLp.setMarginEnd(dp(a, 8));
                currentRow.addView(spacer, sLp);
            }
        }

        Runnable refresh = () -> {
            int activeIdx = activeIndexSupplier.getAsInt();
            for (int i = 0; i < cells.size(); i++) {
                boolean selected = (i == activeIdx);
                LinearLayout cell = cells.get(i);
                TextView nameTv = labels.get(i);
                TextView check = checks.get(i);
                check.setVisibility(selected ? View.VISIBLE : View.GONE);
                nameTv.setTextColor(selected ? CinemaSettingsStyle.GLINT : CinemaSettingsStyle.TITLE);
                cell.setBackground(TvSettingsRow.focusBackground(
                        a, 10,
                        selected ? CinemaSettingsStyle.GOLD_FILL : CinemaSettingsStyle.SUBTITLE_CARD,
                        CinemaSettingsStyle.SUBTITLE_FOCUSED));
            }
        };
        refresh.run();

        int initIdx = Math.max(0, Math.min(cells.size() - 1, activeIndexSupplier.getAsInt()));
        return new SwatchGrid(cells.isEmpty() ? null : cells.get(initIdx), refresh);
    }

    private static AlertDialog presentPopup(
            Activity a,
            PopupShell shell,
            View initialFocus,
            Consumer<Boolean> dialogOpenHook,
            View anchor) {
        AlertDialog dlg = subtitleDialog(a)
                .setTitle(shell.title)
                .setView(shell.scroll)
                .setPositiveButton(R.string.cinema_sub_apply, null)
                .create();
        dlg.setCanceledOnTouchOutside(false);
        if (dialogOpenHook != null) dialogOpenHook.accept(true);
        dlg.setOnShowListener(d -> {
            Window win = dlg.getWindow();
            if (win != null) {
                int w = Math.min(dp(a, 660),
                        Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.64f));
                win.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
                win.getDecorView().setLayoutDirection(
                        arabic(a) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            }
            var applyBtn = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            if (applyBtn != null) {
                applyBtn.setAllCaps(false);
                applyBtn.setTextColor(CinemaSettingsStyle.GLOW);
                applyBtn.setBackground(TvSettingsRow.focusBackground(a));
            }
            if (initialFocus != null) initialFocus.requestFocus();
        });
        dlg.setOnDismissListener(d -> {
            if (dialogOpenHook != null) dialogOpenHook.accept(false);
            if (anchor != null && anchor.isShown() && !anchor.requestFocus()) {
                anchor.post(anchor::requestFocus);
            }
        });
        dlg.show();
        return dlg;
    }
}
