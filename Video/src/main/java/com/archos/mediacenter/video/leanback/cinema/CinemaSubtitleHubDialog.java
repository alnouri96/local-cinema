package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.Subtitle3DTextView;
import com.archos.mediacenter.video.player.SubtitleTextView;
import com.meedx.providers.UnifiedSubtitleConfig;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.*;

/**
 * Single Unified TV Subtitle Hub used consistently across:
 * - Native Video Player (PlayerActivity)
 * - VOD HLS / Torrent / Cast Player (CinemaHlsActivity — never Live TV)
 * - Movie Details (CinemaDetailsActivity)
 * - Series & Episode Details (CinemaSeriesActivity)
 * - Add-on Series Episodes (CinemaAddonsActivity)
 *
 * Shares the download actions and mode-specific controls with the full-screen settings.
 */
public final class CinemaSubtitleHubDialog {

    public static final int MODE_CUSTOM_TRACK = -1;
    public static final int MODE_AUTO = 0;
    public static final int MODE_MOVIE_SOURCE = 1;
    public static final int MODE_ONLINE_NOW = 2;
    public static final int MODE_OFF = 3;
    public static final int MODE_EMBEDDED = 4;

    private record FontPreview(Object owner, boolean secondary, Typeface typeface) {}

    private static final WeakHashMap<Activity, FontPreview> FONT_PREVIEWS = new WeakHashMap<>();

    static Typeface previewTypeface(Context context, boolean secondary) {
        synchronized (FONT_PREVIEWS) {
            FontPreview preview = FONT_PREVIEWS.get(context);
            return preview != null && preview.secondary() == secondary ? preview.typeface() : null;
        }
    }

    public enum ActiveSourceKind { NONE, EMBEDDED, EXTERNAL }

    enum SourceRow { EMBEDDED, MOVIE_FOLDER, FILE_BROWSER, SMART_SEARCH }

    public record ActiveSubtitleInfo(
            ActiveSourceKind kind,
            String switcherName,
            String titleAndLang,
            String locationPath,
            int embeddedTrackNumber,
            SourceRow sourceRow) {
        public static final ActiveSubtitleInfo NONE = new ActiveSubtitleInfo(ActiveSourceKind.NONE, "", "", "", 0);

        public ActiveSubtitleInfo(ActiveSourceKind kind, String switcherName, String titleAndLang, String locationPath) {
            this(kind, switcherName, titleAndLang, locationPath, 0);
        }

        public ActiveSubtitleInfo(ActiveSourceKind kind, String switcherName, String titleAndLang,
                                  String locationPath, int embeddedTrackNumber) {
            this(kind, switcherName, titleAndLang, locationPath, embeddedTrackNumber, null);
        }

        public ActiveSubtitleInfo {
            kind = kind == null ? ActiveSourceKind.NONE : kind;
            switcherName = switcherName == null ? "" : switcherName.trim();
            titleAndLang = titleAndLang == null ? "" : titleAndLang.trim();
            locationPath = locationPath == null ? "" : locationPath.trim();
            sourceRow = switch (kind) {
                case NONE -> null;
                case EMBEDDED -> SourceRow.EMBEDDED;
                case EXTERNAL -> sourceRow == null ? SourceRow.FILE_BROWSER : sourceRow;
            };
        }

        public boolean isActive() {
            return kind != ActiveSourceKind.NONE;
        }

        public boolean isEmbedded() {
            return kind == ActiveSourceKind.EMBEDDED;
        }

        public boolean isExternal() {
            return kind == ActiveSourceKind.EXTERNAL;
        }
    }

    public record TrackChoice(String label, String locationPath, boolean selected, Runnable onSelect) {
        public TrackChoice(String label, boolean selected, Runnable onSelect) {
            this(label, "", selected, onSelect);
        }
    }

    public record EmbeddedTrackChoice(String label, String langCanon, int trackNumber, boolean selected,
                                      boolean secondary, Runnable onSelect) {
        public EmbeddedTrackChoice(String label, String langCanon, boolean selected, boolean secondary,
                                   Runnable onSelect) {
            this(label, langCanon, 0, selected, secondary, onSelect);
        }

        public EmbeddedTrackChoice(String label, String langCanon, boolean selected, Runnable onSelect) {
            this(label, langCanon, 0, selected, false, onSelect);
        }
    }

    public interface StyleCallback {
        void onAction(String action, int value);
    }

    public static final class Builder {
        final Activity activity;
        String headerTitle;
        final List<TrackChoice> tracks = new ArrayList<>();
        final List<EmbeddedTrackChoice> embeddedTracks = new ArrayList<>();
        String activeSecondaryLabel;
        boolean secondaryPlaying;
        int activeSubtitleMode = MODE_CUSTOM_TRACK;
        Runnable onModeAuto;
        Runnable onModeMovieSource;
        Runnable onModeEmbedded;
        Runnable onDisableSubtitles;
        Runnable onTurnOffPrimary;
        Runnable onSearchOnline;
        Runnable onPickMovieSource;
        Runnable onPickFromPhone;
        Runnable onPickSecondaryFile;
        Runnable onPickSecondarySource;
        final List<EmbeddedTrackChoice> secondaryEmbeddedTracks = new ArrayList<>();
        Runnable onDualToggled;
        Runnable onDualPositionCycled;
        Runnable onOpenLiveTimingOverlay;
        LongConsumer onSetLiveDelay;
        BooleanSupplier timingOverlayVisible;
        LongSupplier timingDelay;
        BooleanSupplier primaryEnabled;
        Consumer<Boolean> onSetPrimaryEnabled;
        Supplier<String> primarySelectionLabel;
        Supplier<String> primaryEmbeddedLabel;
        Supplier<String> secondaryEmbeddedLabel;
        Supplier<ActiveSubtitleInfo> primaryActiveInfo;
        Supplier<ActiveSubtitleInfo> secondaryActiveInfo;
        FontDocumentPicker fontDocuments;
        Runnable onFontChanged;
        boolean appearanceDialogOpen;
        Runnable refreshTrackRows;
        Supplier<String> secondarySelectionLabel;
        long currentDelayMs;
        UnifiedSubtitleConfig.Appearance livePrimaryAppearance;
        StyleCallback styleCallback;

        public Builder(Activity activity) {
            this.activity = activity;
        }

        public Builder title(String title) { this.headerTitle = title; return this; }

        /** Adds a top-level external or stream subtitle track choice. */
        public Builder addTrack(String label, boolean selected, Runnable onSelect) {
            return addTrack(label, "", selected, onSelect);
        }

        public Builder addTrack(String label, String locationPath, boolean selected, Runnable onSelect) {
            tracks.add(new TrackChoice(label, locationPath == null ? "" : locationPath, selected, onSelect));
            return this;
        }

        /** Adds an internal/embedded subtitle track to be grouped into the clean dropdown submenu. */
        public Builder addEmbeddedTrack(String cleanLabel, String langCanon, boolean selected, Runnable onSelect) {
            return addEmbeddedTrack(cleanLabel, langCanon, 0, selected, false, onSelect);
        }

        public Builder addEmbeddedTrack(String cleanLabel, String langCanon, boolean primary, boolean secondary,
                                        Runnable onSelect) {
            return addEmbeddedTrack(cleanLabel, langCanon, 0, primary, secondary, onSelect);
        }

        public Builder addEmbeddedTrack(String cleanLabel, String langCanon, int trackNumber, boolean primary,
                                        boolean secondary, Runnable onSelect) {
            embeddedTracks.add(new EmbeddedTrackChoice(cleanLabel, langCanon, trackNumber, primary, secondary, onSelect));
            return this;
        }

        /** Configures the smart Subtitle Mode dropdown (Auto-Select, Movie Source, Embedded, Auto-Download Now, Turn Off). */
        public Builder subtitleMode(int activeMode, Runnable onAuto, Runnable onMovieSource,
                                    Runnable onAutoDownloadNow, Runnable onTurnOff) {
            return subtitleMode(activeMode, false, onAuto, onMovieSource, null, onAutoDownloadNow, onTurnOff);
        }

        public Builder subtitleMode(int activeMode, Runnable onAuto, Runnable onMovieSource,
                                    Runnable onEmbedded, Runnable onAutoDownloadNow, Runnable onTurnOff) {
            return subtitleMode(activeMode, false, onAuto, onMovieSource, onEmbedded, onAutoDownloadNow, onTurnOff);
        }

        /** Configures the smart Subtitle Mode dropdown with optional no-match-yet hint for Auto-Select. */
        public Builder subtitleMode(int activeMode, boolean noMatchYet, Runnable onAuto, Runnable onMovieSource,
                                    Runnable onAutoDownloadNow, Runnable onTurnOff) {
            return subtitleMode(activeMode, noMatchYet, onAuto, onMovieSource, null, onAutoDownloadNow, onTurnOff);
        }

        public Builder subtitleMode(int activeMode, boolean noMatchYet, Runnable onAuto, Runnable onMovieSource,
                                    Runnable onEmbedded, Runnable onAutoDownloadNow, Runnable onTurnOff) {
            this.activeSubtitleMode = activeMode;
            this.onModeAuto = onAuto;
            this.onModeMovieSource = onMovieSource;
            this.onModeEmbedded = onEmbedded;
            this.onDisableSubtitles = onTurnOff;
            return this;
        }

        public Builder secondarySelection(String label, boolean playing) {
            this.activeSecondaryLabel = label;
            this.secondaryPlaying = playing;
            return this;
        }

        public Builder liveSecondarySelection(Supplier<String> label, boolean playing) {
            secondarySelectionLabel = label;
            return secondarySelection(label.get(), playing);
        }

        public Builder onTurnOffPrimary(Runnable action) {
            onTurnOffPrimary = action;
            return this;
        }

        public Builder primaryToggle(BooleanSupplier enabled, Consumer<Boolean> onToggle, Supplier<String> selection) {
            primaryEnabled = enabled;
            onSetPrimaryEnabled = onToggle;
            primarySelectionLabel = selection;
            return this;
        }

        public Builder embeddedLabels(Supplier<String> primary, Supplier<String> secondary) {
            primaryEmbeddedLabel = primary;
            secondaryEmbeddedLabel = secondary;
            return this;
        }

        public Builder activeSubtitleInfo(Supplier<ActiveSubtitleInfo> primary, Supplier<ActiveSubtitleInfo> secondary) {
            this.primaryActiveInfo = primary;
            this.secondaryActiveInfo = secondary;
            return this;
        }

        public Builder fontDocuments(FontDocumentPicker picker) {
            fontDocuments = picker;
            return this;
        }

        public Builder liveFontRefresh(Runnable onFontChanged) {
            this.onFontChanged = onFontChanged;
            return this;
        }

        public void refreshTrackRows() {
            if (refreshTrackRows != null) refreshTrackRows.run();
        }

        public Builder activeSecondaryTrack(String label, Runnable ignoredClearAction) {
            return secondarySelection(label, true);
        }

        /** Wires the Live Timing Overlay Bar shortcut during playback. */
        public Builder liveTimingShortcut(long delayMs, Runnable onOpenLiveTimingOverlay) {
            this.currentDelayMs = delayMs;
            this.onOpenLiveTimingOverlay = onOpenLiveTimingOverlay;
            return this;
        }

        public Builder liveTimingShortcut(long delayMs, Runnable onOpenLiveTimingOverlay, LongConsumer onSetLiveDelay) {
            this.onSetLiveDelay = onSetLiveDelay;
            return liveTimingShortcut(delayMs, onOpenLiveTimingOverlay);
        }

        public Builder liveTimingShortcut(long delayMs, Runnable open, LongConsumer setDelay, BooleanSupplier visible,
                                          LongSupplier readDelay) {
            timingOverlayVisible = visible;
            timingDelay = readDelay;
            return liveTimingShortcut(delayMs, open, setDelay);
        }

        public Builder onSearchOnline(Runnable r) { this.onSearchOnline = r; return this; }
        public Builder onPickMovieSource(Runnable r) { this.onPickMovieSource = r; return this; }
        public Builder onPickFromPhone(Runnable r) { this.onPickFromPhone = r; return this; }

        public Builder dualControls(boolean show, Runnable onToggle, Runnable onCyclePosition, Runnable onPickSecondary) {
            this.onDualToggled = show ? onToggle : null;
            this.onDualPositionCycled = show ? onCyclePosition : null;
            this.onPickSecondaryFile = show ? onPickSecondary : null;
            return this;
        }

        public Builder dualControls(boolean show, boolean hasSecondary, Runnable onToggle, Runnable onCyclePosition,
                                    Runnable onPickSecondary, Runnable ignoredClearAction) {
            secondaryPlaying |= hasSecondary;
            return dualControls(show, onToggle, onCyclePosition, onPickSecondary);
        }

        public Builder secondaryPicker(Runnable source) {
            onPickSecondarySource = source;
            return this;
        }

        public Builder secondaryPickers(Runnable source, Runnable ignoredOnlineAction) {
            return secondaryPicker(source);
        }

        public Builder addSecondaryEmbeddedTrack(String label, String language, boolean selected, Runnable action) {
            return addSecondaryEmbeddedTrack(label, language, 0, selected, action);
        }

        public Builder addSecondaryEmbeddedTrack(String label, String language, int trackNumber, boolean selected,
                                                 Runnable action) {
            secondaryEmbeddedTracks.add(new EmbeddedTrackChoice(label, language, trackNumber, selected, true, action));
            return this;
        }

        public Builder liveAppearance(long delayMs, int size, int color, boolean opaqueBg,
                                      boolean visible, StyleCallback callback) {
            return liveAppearance(delayMs, size, color, opaqueBg,
                    UnifiedSubtitleConfig.bgOpacity(activity),
                    UnifiedSubtitleConfig.outlineLevel(activity),
                    UnifiedSubtitleConfig.outlineColor(activity),
                    visible, callback);
        }

        public Builder liveAppearance(long delayMs, int size, int color, boolean opaqueBg,
                                      int bgOpacity, int outlineLevel,
                                      boolean visible, StyleCallback callback) {
            return liveAppearance(delayMs, size, color, opaqueBg, bgOpacity, outlineLevel,
                    UnifiedSubtitleConfig.outlineColor(activity), visible, callback);
        }

        public Builder liveAppearance(long delayMs, int size, int color, boolean opaqueBg,
                                      int bgOpacity, int outlineLevel, int outlineColor,
                                      boolean visible, StyleCallback callback) {
            this.currentDelayMs = delayMs;
            int textSize = size > 0 ? size : UnifiedSubtitleConfig.textSize(activity);
            this.livePrimaryAppearance = new UnifiedSubtitleConfig.Appearance(textSize, UnifiedSubtitleConfig.vpos(activity),
                    color, opaqueBg, bgOpacity, outlineLevel, outlineColor);
            this.styleCallback = callback;
            return this;
        }

        public AlertDialog show() {
            AlertDialog dialog = prepare();
            dialog.show();
            return dialog;
        }

        AlertDialog prepare() {
            return CinemaSubtitleHubDialog.prepare(this);
        }
    }

    private CinemaSubtitleHubDialog() {}

    public static Builder create(Activity activity) {
        return new Builder(activity);
    }

    /** Maps the central {@link UnifiedSubtitleConfig#preferredSubtitleMode} to a Hub dropdown mode. */
    public static int hubModeFromCentral(android.content.Context context) {
        return hubModeFromPreference(UnifiedSubtitleConfig.preferredSubtitleMode(context));
    }

    public static int hubModeForMedia(android.content.Context context, android.net.Uri media) {
        String choice = CinemaTrackChoices.primaryChoice(context, media);
        if (CinemaTrackChoices.subtitleFile(choice) != null
                || CinemaTrackChoices.embeddedOrdinal(context, media, choice) >= 0) return MODE_CUSTOM_TRACK;
        return hubModeFromPreference(CinemaTrackChoices.primaryMode(context, media));
    }

    private static int hubModeFromPreference(int mode) {
        return switch (mode) {
            case UnifiedSubtitleConfig.SUB_MODE_MOVIE_SOURCE -> MODE_MOVIE_SOURCE;
            case UnifiedSubtitleConfig.SUB_MODE_EMBEDDED -> MODE_EMBEDDED;
            case UnifiedSubtitleConfig.SUB_MODE_OFF -> MODE_OFF;
            default -> MODE_AUTO;
        };
    }

    /** Saves the central preferred subtitle mode and broadcasts it across TV prefs & Phone sync. */
    public static void saveCentralMode(android.content.Context context, int subMode) {
        if (UnifiedSubtitleConfig.preferredSubtitleMode(context) != subMode) {
            UnifiedSubtitleConfig.setPreferredSubtitleMode(context, subMode);
            CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(context);
        }
    }

    /**
     * Formats the concise grouped Embedded Video Subtitles header:
     * - When active: "الترجمات الداخلية · English" / "Embedded · English"
     * - When inactive: "الترجمات الداخلية (3)" / "Embedded (3)"
     */
    public static String formatEmbeddedGroupLabel(Activity a, int embeddedCount, String activeEmbeddedLabel) {
        if (activeEmbeddedLabel != null && !activeEmbeddedLabel.isBlank()) {
            String baseLang = extractBaseLanguage(activeEmbeddedLabel);
            if (!baseLang.isEmpty()) {
                return a.getString(R.string.cinema_sub_embedded_group_active, baseLang);
            }
        }
        return a.getString(R.string.cinema_sub_embedded_group_title, embeddedCount);
    }

    private static String extractBaseLanguage(String label) {
        if (label == null) return "";
        String trimmed = label.trim();
        int sep = trimmed.indexOf('·');
        if (sep > 0) trimmed = trimmed.substring(0, sep).trim();
        int paren = trimmed.indexOf('(');
        if (paren > 0) trimmed = trimmed.substring(0, paren).trim();
        return trimmed;
    }

    private record ModeOption(int mode, int icon, String title, String description, Runnable choose) {}

    private static String autoModeTitle(Activity a) {
        return label(a, "اختيار تلقائي (أولوية الاختيار التلقائي)", "Auto select (Auto-selection priority)");
    }

    private static void showSubtitleModeDialog(Activity a, Builder b, View anchor, Runnable refresh) {
        boolean ar = arabic(a);
        List<ModeOption> options = List.of(
                new ModeOption(MODE_AUTO, R.drawable.cinema_addons, autoModeTitle(a),
                        UnifiedSubtitleConfig.autoPriorityOrderLabel(a, ar),
                        () -> showAutoPriorityOrderDialog(a,
                                () -> applyMode(a, b, UnifiedSubtitleConfig.SUB_MODE_AUTO, b.onModeAuto, refresh),
                                anchor, true, false)),
                new ModeOption(MODE_EMBEDDED, R.drawable.cinema_subtitles,
                        label(a, "الترجمة المدمجة فقط", "Embedded Subtitles Only"), null,
                        () -> applyMode(a, b, UnifiedSubtitleConfig.SUB_MODE_EMBEDDED, b.onModeEmbedded, refresh)),
                new ModeOption(MODE_MOVIE_SOURCE, R.drawable.cinema_folder,
                        label(a, "مجلد الفيلم والمدمجة", "Movie Folder and Embedded"), null,
                        () -> applyMode(a, b, UnifiedSubtitleConfig.SUB_MODE_MOVIE_SOURCE, b.onModeMovieSource, refresh)),
                new ModeOption(MODE_OFF, R.drawable.cinema_ic_system,
                        label(a, "إيقاف الترجمة افتراضياً", "Subtitles Off by Default"), null,
                        () -> applyMode(a, b, UnifiedSubtitleConfig.SUB_MODE_OFF, b.onDisableSubtitles, refresh)));
        showModeOptions(a, defaultModeTitle(a, false), options, hubModeFromCentral(a), anchor, false);
    }

    private static void applyMode(Activity a, Builder b, int mode, Runnable liveAction, Runnable refresh) {
        saveCentralMode(a, mode);
        if (b != null) b.activeSubtitleMode = hubModeFromPreference(mode);
        if (liveAction != null) liveAction.run();
        refresh.run();
    }


    private static void showModeOptions(Activity a, String title, List<ModeOption> options, int selected,
                                        View anchor, boolean secondary) {
        int direction = arabic(a) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(direction);
        scroll.setBackgroundColor(0xff171717);

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(direction);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 10));
        scroll.addView(body);

        AlertDialog modeDialog = dialog(a).setTitle(title).setView(scroll)
                .setNegativeButton(R.string.addon_back, null).create();
        View initialFocus = null;
        for (ModeOption option : options) {
            boolean active = option.mode() == selected;
            Runnable action = option.choose() == null ? null : () -> {
                modeDialog.dismiss();
                option.choose().run();
            };
            LinearLayout row = modeOptionRow(a, body, option.icon(), option.title(), option.description(), active, secondary, action);
            if (action != null && (active || initialFocus == null)) initialFocus = row;
        }
        View target = initialFocus;
        modeDialog.setOnShowListener(d -> {
            styleCompactHubDialogWindow(a, modeDialog);
            if (modeDialog.getWindow() != null) {
                int border = secondary ? UnifiedSubtitleConfig.SECONDARY_BORDER : 0x4DE5A93B;
                modeDialog.getWindow().setBackgroundDrawable(rounded(0xff171717, dp(a, 14), border));
            }
            TextView header = modeDialog.findViewById(androidx.appcompat.R.id.alertTitle);
            if (header != null) header.setTextColor(secondary
                    ? UnifiedSubtitleConfig.SECONDARY_ACCENT : UnifiedSubtitleConfig.PRIMARY_ACCENT);
            if (target != null) target.requestFocus();
        });
        modeDialog.setOnDismissListener(d -> {
            if (anchor != null && anchor.isShown()) anchor.post(anchor::requestFocus);
        });
        modeDialog.show();
    }

    /**
     * Interactive 3-tier Auto-Select Priority Order dialog (1 -> 2 -> 3) between:
     * Movie Source Files, Embedded Subtitles, and Internet.
     */
    public static AlertDialog showAutoPriorityOrderDialog(
            Activity a,
            Runnable onSaved,
            View returnFocusView) {
        return showAutoPriorityOrderDialog(a, onSaved, returnFocusView, false, false);
    }

    private static AlertDialog showAutoPriorityOrderDialog(Activity a, Runnable onSaved, View returnFocusView,
                                                           boolean applyOnDismiss, boolean secondary) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return null;
        boolean ar = arabic(a);
        List<String> order = new ArrayList<>(secondary ? UnifiedSubtitleConfig.secondaryAutoPriorityOrder(a)
                : UnifiedSubtitleConfig.autoPriorityOrder(a));
        int accent = secondary ? UnifiedSubtitleConfig.SECONDARY_ACCENT : UnifiedSubtitleConfig.PRIMARY_ACCENT;
        Runnable saveOrder = () -> {
            if (secondary) {
                CinemaSubtitleSyncBridge.setSecondaryAutoPriorityOrder(a, order);
            } else {
                UnifiedSubtitleConfig.setAutoPriorityOrder(a, order);
                CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
            }
        };

        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);

        LinearLayout container = new LinearLayout(a);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        container.setClipChildren(false);
        container.setClipToPadding(false);
        container.setPadding(dp(a, 14), dp(a, 8), dp(a, 14), dp(a, 12));
        scroll.addView(container);

        TextView hint = text(a, 12, false);
        hint.setText(label(a,
                "اضغط موافق (OK) أو ◀ / ▶ لتحريك المصدر وتغيير ترتيبه (1 ← 2 ← 3):",
                "Press OK or ◀ / ▶ on any source to reorder priority (1 → 2 → 3):"));
        hint.setTextColor(0xffc8c8d0);
        hint.setPaddingRelative(dp(a, 2), 0, dp(a, 2), dp(a, 8));
        container.addView(hint);

        LinearLayout rowsHost = new LinearLayout(a);
        rowsHost.setOrientation(LinearLayout.VERTICAL);
        rowsHost.setClipChildren(false);
        rowsHost.setClipToPadding(false);
        container.addView(rowsHost, new LinearLayout.LayoutParams(-1, -2));

        TextView summaryTv = text(a, 12, true);
        summaryTv.setTextColor(accent);
        summaryTv.setPaddingRelative(dp(a, 2), dp(a, 6), dp(a, 2), 0);
        container.addView(summaryTv);

        final boolean[] modified = {false};
        final Runnable[] rebuildRows = {null};
        final int[] targetFocusIdx = {0};

        java.util.function.BiConsumer<Integer, Integer> swapPositions = (from, to) -> {
            if (from < 0 || from >= order.size() || to < 0 || to >= order.size() || from == to) return;
            java.util.Collections.swap(order, from, to);
            saveOrder.run();
            modified[0] = true;
            targetFocusIdx[0] = to;
            if (rebuildRows[0] != null) rebuildRows[0].run();
        };

        rebuildRows[0] = () -> {
            rowsHost.removeAllViews();
            summaryTv.setText(secondary ? UnifiedSubtitleConfig.secondaryPriorityOrderLabel(a, ar)
                    : UnifiedSubtitleConfig.autoPriorityOrderLabel(a, ar));
            for (int i = 0; i < order.size(); i++) {
                final int idx = i;
                String itemKey = order.get(i);
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setFocusable(true);
                row.setClickable(true);
                row.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));

                TextView rankBadge = text(a, 14, true);
                rankBadge.setText(String.valueOf(i + 1));
                rankBadge.setGravity(Gravity.CENTER);
                rankBadge.setMinWidth(dp(a, 28));
                rankBadge.setPadding(dp(a, 8), dp(a, 4), dp(a, 8), dp(a, 4));
                LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(-2, -2);
                rbLp.setMarginEnd(dp(a, 12));
                row.addView(rankBadge, rbLp);

                TextView titleTv = text(a, 14, true);
                titleTv.setText(UnifiedSubtitleConfig.priorityItemLabel(itemKey, ar));
                titleTv.setSingleLine(true);
                titleTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                row.addView(titleTv, new LinearLayout.LayoutParams(0, -2, 1f));

                TextView moveHint = text(a, 12, true);
                moveHint.setText(idx == 0 ? "▼" : (idx == order.size() - 1 ? "▲" : "▲ ▼"));
                moveHint.setPadding(dp(a, 8), dp(a, 3), dp(a, 8), dp(a, 3));
                row.addView(moveHint);

                Runnable styleRest = () -> {
                    row.setBackground(rounded(secondary ? 0xff182630 : 0xff201e18, dp(a, 10),
                            secondary ? UnifiedSubtitleConfig.SECONDARY_BORDER : 0x88E5A93B));
                    rankBadge.setBackground(rounded(secondary ? UnifiedSubtitleConfig.SECONDARY_BADGE_BACKGROUND : 0xff332b19, dp(a, 8), accent));
                    rankBadge.setTextColor(accent);
                    titleTv.setTextColor(Color.WHITE);
                    moveHint.setTextColor(accent);
                };
                styleRest.run();

                row.setOnFocusChangeListener((v, has) -> {
                    if (has) {
                        row.setBackground(rounded(accent, dp(a, 10), accent));
                        rankBadge.setBackground(rounded(0x33141517, dp(a, 8), 0));
                        rankBadge.setTextColor(0xff141517);
                        titleTv.setTextColor(0xff141517);
                        moveHint.setTextColor(0xff141517);
                    } else {
                        styleRest.run();
                    }
                });

                row.setOnClickListener(v -> {
                    int dest = idx > 0 ? (idx - 1) : 1;
                    swapPositions.accept(idx, dest);
                });

                row.setOnKeyListener((v, keyCode, event) -> {
                    if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        int delta = ar ? 1 : -1;
                        int dest = idx + delta;
                        if (dest >= 0 && dest < order.size()) {
                            swapPositions.accept(idx, dest);
                            return true;
                        }
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        int delta = ar ? -1 : 1;
                        int dest = idx + delta;
                        if (dest >= 0 && dest < order.size()) {
                            swapPositions.accept(idx, dest);
                            return true;
                        }
                    }
                    return false;
                });

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.bottomMargin = dp(a, 7);
                rowsHost.addView(row, lp);
            }
            int fIdx = Math.max(0, Math.min(rowsHost.getChildCount() - 1, targetFocusIdx[0]));
            if (rowsHost.getChildCount() > 0) {
                View targetView = rowsHost.getChildAt(fIdx);
                targetView.post(targetView::requestFocus);
            }
        };
        rebuildRows[0].run();

        AlertDialog dlg = dialog(a)
                .setTitle(secondary ? label(a, "أولوية الاختيار التلقائي للثانوية", "Secondary auto-selection priority")
                        : a.getString(R.string.cinema_sub_auto_priority_title))
                .setView(scroll)
                .setPositiveButton(label(a, "حفظ وتطبيق", "Save & Apply"), (d, w) -> {
                    if (!modified[0]) saveOrder.run();
                    modified[0] = true;
                })
                .setNegativeButton(R.string.addon_back, null)
                .create();
        dlg.setOnShowListener(d -> styleCompactHubDialogWindow(a, dlg));
        dlg.setOnDismissListener(d -> {
            if ((modified[0] || applyOnDismiss) && onSaved != null) onSaved.run();
            if (returnFocusView != null && returnFocusView.isShown()) {
                returnFocusView.post(returnFocusView::requestFocus);
            }
        });
        dlg.show();
        return dlg;
    }

    /**
     * Opens the clean, sorted Embedded Video Subtitles dropdown dialog containing ONLY
     * internal video subtitles with native Endonym language names.
     */
    public static AlertDialog showEmbeddedTracksDialog(
            Activity a,
            List<EmbeddedTrackChoice> rawTracks,
            Runnable onTrackPicked,
            View returnFocusView) {
        if (a == null || rawTracks == null) return null;
        return showTrackChoices(a, rawTracks, onTrackPicked, returnFocusView,
                a.getString(R.string.cinema_sub_embedded_group_title, rawTracks.size()));
    }

    private static AlertDialog showTrackChoices(Activity a, List<EmbeddedTrackChoice> rawTracks, Runnable onTrackPicked,
                                                View returnFocusView, String title) {
        if (a.isFinishing() || a.isDestroyed() || rawTracks.isEmpty()) {
            return null;
        }
        boolean ar = arabic(a);

        List<EmbeddedTrackChoice> sorted = CinemaSubtitleLabels.sortEmbeddedTracks(
                a, rawTracks, EmbeddedTrackChoice::langCanon, EmbeddedTrackChoice::label);
        List<String> rawLabels = new ArrayList<>(sorted.size());
        for (EmbeddedTrackChoice tc : sorted) rawLabels.add(tc.label());
        List<String> cleanLabels = CinemaSubtitleLabels.disambiguateLabels(rawLabels);

        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);

        LinearLayout listBody = new LinearLayout(a);
        listBody.setOrientation(LinearLayout.VERTICAL);
        listBody.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        listBody.setClipChildren(false);
        listBody.setClipToPadding(false);
        listBody.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 14));
        scroll.addView(listBody);

        final AlertDialog[] subDlgRef = {null};
        final View[] initialFocus = {null};

        for (int i = 0; i < sorted.size(); i++) {
            final EmbeddedTrackChoice tc = sorted.get(i);
            final String baseLabel = cleanLabels.get(i);
            final String displayLabel = tc.trackNumber() > 0
                    ? ("#" + tc.trackNumber() + " · " + baseLabel)
                    : baseLabel;
            Runnable select = tc.onSelect() == null ? null : () -> {
                if (subDlgRef[0] != null) subDlgRef[0].dismiss();
                tc.onSelect().run();
                if (onTrackPicked != null) onTrackPicked.run();
            };
            LinearLayout row = trackChoiceCard(a, listBody, displayLabel, tc.selected(),
                    tc.trackNumber() < 0, tc.secondary(), select);
            if (select != null && (tc.selected() || initialFocus[0] == null)) {
                initialFocus[0] = row;
            }
        }

        AlertDialog subDlg = dialog(a)
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton(R.string.addon_back, null)
                .create();
        subDlgRef[0] = subDlg;
        subDlg.setOnShowListener(d -> {
            if (subDlg.getWindow() != null) {
                int w = Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.68f);
                subDlg.getWindow().setLayout(w, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            if (initialFocus[0] != null) {
                initialFocus[0].requestFocus();
                scroll.post(() -> {
                    int y = Math.max(0, initialFocus[0].getTop() - dp(a, 48));
                    scroll.scrollTo(0, y);
                });
            }
        });
        subDlg.setOnDismissListener(d -> {
            if (returnFocusView != null && returnFocusView.isShown()) {
                returnFocusView.post(returnFocusView::requestFocus);
            }
        });
        subDlg.show();
        return subDlg;
    }

    private static AlertDialog prepare(Builder b) {
        Activity a = b.activity;
        CinemaSubtitleSyncBridge.ensureBootstrapped(a);
        int direction = arabic(a) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(direction);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(direction);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.setPadding(dp(a, 14), dp(a, 8), dp(a, 14), dp(a, 12));
        scroll.addView(body);

        String titleText = b.onOpenLiveTimingOverlay == null && b.headerTitle != null && !b.headerTitle.isBlank()
                ? b.headerTitle : centerTitle(a);
        AlertDialog dlg = dialog(a).setTitle(titleText).setView(scroll)
                .setNegativeButton(label(a, "إغلاق", "Close"), null).create();
        dlg.setCanceledOnTouchOutside(false);
        new Center(b, body, dlg, false, null, null);
        dlg.setOnShowListener(d -> {
            styleCompactHubDialogWindow(a, dlg);
            b.refreshTrackRows();
            View title = dlg.findViewById(androidx.appcompat.R.id.alertTitle);
            if (title != null) title.setLayoutDirection(direction);
            var focusable = body.getFocusables(View.FOCUS_FORWARD);
            if (!focusable.isEmpty()) focusable.get(0).requestFocus();
        });
        return dlg;
    }

    static String centerTitle(Activity a) {
        return label(a, "مركز التحميل والتفضيلات", "Download & Preferences Center");
    }

    static final class Center {
        private final Builder builder;
        private final Activity activity;
        private final LinearLayout body;
        private final LinearLayout panel;
        private final LinearLayout switcher;
        private final TextView title;
        private final TextView badge;
        private final AlertDialog host;
        private final Consumer<View> manageSources;
        private final List<Runnable> refreshers = new ArrayList<>();
        private boolean secondary;
        private ActiveSubtitleInfo activeInfo = ActiveSubtitleInfo.NONE;

        Center(Builder builder, LinearLayout body, AlertDialog host, boolean secondary,
               Consumer<View> manageSources, Runnable afterSync) {
            this.builder = builder;
            activity = builder.activity;
            this.body = body;
            this.host = host;
            this.manageSources = manageSources;
            this.secondary = secondary;
            builder.refreshTrackRows = () -> {
                activeInfo = resolveActiveInfo(builder, this.secondary);
                refreshers.forEach(Runnable::run);
            };
            body.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
                if (focused && !isAppearanceDialogOpen()) builder.refreshTrackRows();
            });

            TextView hint = text(activity, CinemaTokens.CAPTION, false);
            hint.setText(label(activity, "اضغط للتبديل بين إعدادات الترجمة الرئيسية / الثانوية",
                    "Press to switch Primary / Secondary subtitle settings"));
            hint.setTextColor(Color.WHITE);
            hint.setPaddingRelative(dp(activity, 10), 0, dp(activity, 10), dp(activity, 6));
            body.addView(hint);

            switcher = new LinearLayout(activity);
            switcher.setGravity(Gravity.CENTER_VERTICAL);
            switcher.setFocusable(true);
            switcher.setMinimumHeight(dp(activity, 56));
            switcher.setPaddingRelative(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
            title = text(activity, CinemaTokens.BODY, true);
            title.setTextColor(Color.WHITE);
            title.setSingleLine(true);
            title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1f);
            titleParams.setMarginEnd(dp(activity, 10));
            switcher.addView(title, titleParams);

            badge = text(activity, CinemaTokens.CAPTION, true);
            badge.setText("⇄");
            badge.setPaddingRelative(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4));
            switcher.addView(badge);
            LinearLayout.LayoutParams switcherParams = new LinearLayout.LayoutParams(-1, -2);
            switcherParams.bottomMargin = dp(activity, 10);
            body.addView(switcher, switcherParams);

            panel = new LinearLayout(activity);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setClipChildren(false);
            panel.setClipToPadding(false);
            body.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            switcher.setOnFocusChangeListener((view, focused) -> styleSwitcher());
            switcher.setOnClickListener(view -> {
                this.secondary = !this.secondary;
                showPanel();
                switcher.requestFocus();
            });
            showPanel();
            attachSyncControl(activity, body, afterSync);
        }

        boolean isSecondary() {
            return secondary;
        }

        boolean isAppearanceDialogOpen() {
            return builder.appearanceDialogOpen;
        }

        private void styleSwitcher() {
            int accent = trackAccent(secondary);
            int tint = 0x24000000 | (accent & 0x00FFFFFF);
            GradientDrawable outline = new GradientDrawable();
            outline.setColor(tint);
            outline.setCornerRadius(dp(activity, 12));
            outline.setStroke(dp(activity, switcher.hasFocus() ? 3 : 2), accent);
            switcher.setBackground(outline);
            badge.setTextColor(accent);
            badge.setBackground(rounded(tint, dp(activity, 8), accent));
        }

        private void showPanel() {
            title.setText(secondary ? label(activity, "الترجمة الثانوية", "Secondary Subtitle")
                    : label(activity, "الترجمة الرئيسية", "Primary Subtitle"));
            styleSwitcher();
            panel.removeAllViews();
            refreshers.clear();
            activeInfo = resolveActiveInfo(builder, secondary);
            LinearLayout source = section(activity, panel,
                    label(activity, "المصدر والمسار", "Source & Track"), secondary);
            attachTrackToggle(builder, source, secondary, refreshers);
            attachTrackControls(builder, source, secondary, () -> activeInfo, refreshers);
            attachSearchControls(builder, source, secondary, () -> activeInfo, manageSources, refreshers);
            if (secondary) attachDisplayOrder(builder, source);
            if (builder.onOpenLiveTimingOverlay != null) {
                attachTimingControls(builder, panel, secondary, this::openTimingOverlay, refreshers);
            }
            AppearanceControls appearance = new AppearanceControls(builder, panel, secondary, host, body);
            refreshers.add(appearance::refresh);
            attachPreferenceControls(builder, panel, secondary);
        }

        private void openTimingOverlay(View anchor) {
            if (host == null || builder.timingOverlayVisible == null) {
                builder.onOpenLiveTimingOverlay.run();
                return;
            }
            host.hide();
            builder.onOpenLiveTimingOverlay.run();
            Handler handler = new Handler(Looper.getMainLooper());
            handler.post(new Runnable() {
                @Override public void run() {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (builder.timingOverlayVisible.getAsBoolean()) {
                        handler.postDelayed(this, 100);
                    } else {
                        host.show();
                        anchor.post(anchor::requestFocus);
                        builder.refreshTrackRows();
                    }
                }
            });
        }
    }

    private static void attachSearchControls(Builder b, LinearLayout body, boolean secondary,
                                             Supplier<ActiveSubtitleInfo> activeInfo, Consumer<View> manageSources,
                                             List<Runnable> refreshers) {
        Activity a = b.activity;
        String noVideo = label(a, "اختر فيديو لبدء البحث", "Choose a video to start searching");
        SourceOptionRef search = sourceOptionRow(a, body, R.drawable.cinema_globe,
                label(a, "بحث ذكي عن الترجمة", "Smart Subtitle Search"),
                SourceRow.SMART_SEARCH, activeInfo,
                () -> b.onSearchOnline == null ? noVideo : downloadSourceSummary(a), secondary, b.onSearchOnline);
        refreshers.add(search.refresh());

        LinearLayout[] source = {null};
        source[0] = dropdownCard(a, body, R.drawable.cinema_addons,
                label(a, "مصادر البحث الذكي وإضافات الترجمة", "Smart Search Sources & Subtitle Add-ons"),
                downloadSourceSummary(a), false, () -> {
                    if (manageSources != null) {
                        manageSources.accept(source[0]);
                    } else {
                        showHubSourcesPickerDialog(a, () -> {
                            updateSettingsCardSubtitle(source[0], downloadSourceSummary(a));
                            search.refresh().run();
                        }, source[0]);
                    }
                });
    }

    private static String downloadSourceSummary(Activity a) {
        String summary = UnifiedSubtitleConfig.searchSelectionSummary(a, arabic(a));
        List<String> addons = UnifiedSubtitleConfig.activeAddonSourceNames(a);
        return addons.isEmpty() ? summary : summary + " · " + String.join(" · ", addons);
    }

    private static ActiveSubtitleInfo resolveActiveInfo(Builder b, boolean secondary) {
        if (secondary && !UnifiedSubtitleConfig.dualSubtitlesEnabled(b.activity)) {
            return ActiveSubtitleInfo.NONE;
        }
        if (!secondary && b.primaryEnabled != null && !b.primaryEnabled.getAsBoolean()) {
            return ActiveSubtitleInfo.NONE;
        }
        Supplier<ActiveSubtitleInfo> explicit = secondary ? b.secondaryActiveInfo : b.primaryActiveInfo;
        if (explicit != null) {
            ActiveSubtitleInfo supplied = explicit.get();
            return supplied != null ? supplied : ActiveSubtitleInfo.NONE;
        }
        if (!secondary && b.primaryEnabled == null && b.activeSubtitleMode == MODE_OFF) return ActiveSubtitleInfo.NONE;
        List<EmbeddedTrackChoice> embList = secondary ? b.secondaryEmbeddedTracks : b.embeddedTracks;
        Supplier<String> embSup = secondary ? b.secondaryEmbeddedLabel : b.primaryEmbeddedLabel;
        String emb = embSup != null ? embSup.get()
                : embList.stream().filter(EmbeddedTrackChoice::selected).map(EmbeddedTrackChoice::label).findFirst().orElse("");
        if (emb != null && !emb.isBlank()) {
            EmbeddedTrackChoice matched = embList.stream()
                    .filter(t -> emb.equals(t.label())).findFirst().orElse(null);
            int num = matched != null ? matched.trackNumber() : 0;
            String loc = CinemaSubtitleLabels.embeddedLocationPath(b.activity, num);
            return new ActiveSubtitleInfo(ActiveSourceKind.EMBEDDED, emb, emb, loc, num);
        }
        Supplier<String> selSup = secondary ? b.secondarySelectionLabel : b.primarySelectionLabel;
        String sel = selSup != null ? selSup.get()
                : (secondary ? b.activeSecondaryLabel
                : b.tracks.stream().filter(TrackChoice::selected).map(TrackChoice::label).findFirst().orElse(""));
        if (sel != null && !sel.isBlank()) {
            String path = !secondary ? b.tracks.stream()
                    .filter(t -> sel.equals(t.label()))
                    .map(TrackChoice::locationPath)
                    .filter(p -> p != null && !p.isBlank())
                    .findFirst().orElse("") : "";
            return new ActiveSubtitleInfo(ActiveSourceKind.EXTERNAL, sel, sel,
                    CinemaSubtitleLabels.formatCleanSubtitleLocation(path));
        }
        return ActiveSubtitleInfo.NONE;
    }

    private static void attachTrackControls(Builder b, LinearLayout body, boolean secondary,
                                            Supplier<ActiveSubtitleInfo> activeInfo, List<Runnable> refreshers) {
        Activity a = b.activity;
        List<EmbeddedTrackChoice> tracks = secondary ? b.secondaryEmbeddedTracks : b.embeddedTracks;
        Runnable turnOff = b.onTurnOffPrimary != null ? b.onTurnOffPrimary : b.onDisableSubtitles;
        String embeddedTitle = secondary
                ? label(a, "اختيار ترجمة مدمجة (ثانوية)", "Choose Embedded Subtitle (Secondary)")
                : label(a, "اختيار ترجمة مدمجة (رئيسية)", "Choose Embedded Subtitle (Primary)");
        String noTrack = label(a, "لا يوجد مسار مدمج نشط", "No active embedded track");
        String noVideo = label(a, "متاح عند فتح فيديو", "Available when a video is open");
        boolean hasVideoContext = b.onOpenLiveTimingOverlay != null || b.onSearchOnline != null
                || b.onPickMovieSource != null || !tracks.isEmpty();
        boolean canPick = !tracks.isEmpty() || (!secondary && turnOff != null);
        LinearLayout[] embedded = {null};
        SourceOptionRef embeddedRef = sourceOptionRow(a, body, R.drawable.cinema_subtitles, embeddedTitle,
                SourceRow.EMBEDDED, activeInfo, () -> !canPick && !hasVideoContext ? noVideo : noTrack,
                secondary, canPick ? () -> {
                    ActiveSubtitleInfo curInfo = activeInfo.get();
                    ActiveSubtitleInfo primInfo = secondary ? resolveActiveInfo(b, false) : ActiveSubtitleInfo.NONE;
                    String selectedLbl = curInfo.isEmbedded() ? curInfo.titleAndLang() : "";
                    int selectedNum = curInfo.isEmbedded() ? curInfo.embeddedTrackNumber() : 0;
                    int primNum = primInfo.isEmbedded() ? primInfo.embeddedTrackNumber() : 0;
                    String usedByPrimary = secondary && primInfo.isEmbedded() ? primInfo.titleAndLang() : "";
                    boolean knownPrimaryByLabel = primNum <= 0 && !usedByPrimary.isBlank()
                            && tracks.stream().filter(item -> usedByPrimary.equals(item.label())).limit(2).count() == 1;
                    boolean uniqueSelectedLabel = !selectedLbl.isBlank()
                            && tracks.stream().filter(item -> selectedLbl.equals(item.label())).limit(2).count() == 1;
                    List<EmbeddedTrackChoice> choices = new ArrayList<>();
                    for (EmbeddedTrackChoice track : tracks) {
                        boolean sameAsPrimary = secondary && ((primNum > 0 && track.trackNumber() == primNum)
                                || (knownPrimaryByLabel && usedByPrimary.equals(track.label())));
                        Runnable action = sameAsPrimary || track.onSelect() == null ? null : () -> {
                            track.onSelect().run();
                            b.refreshTrackRows();
                        };
                        boolean isSelected = curInfo.isEmbedded() && (selectedNum > 0 && track.trackNumber() > 0
                                ? track.trackNumber() == selectedNum
                                : track.label().equals(selectedLbl) && (track.selected() || uniqueSelectedLabel));
                        choices.add(new EmbeddedTrackChoice(track.label(), track.langCanon(), track.trackNumber(),
                                isSelected, secondary, action));
                    }
                    if (!secondary && turnOff != null) {
                        boolean off = !curInfo.isActive() && (b.primaryEnabled != null
                                ? !b.primaryEnabled.getAsBoolean()
                                : b.activeSubtitleMode == MODE_OFF);
                        choices.add(new EmbeddedTrackChoice(label(a, "إيقاف الترجمة الرئيسية", "Turn Off Primary Subtitle"),
                                "", -1, off, false, () -> {
                                    b.activeSubtitleMode = MODE_OFF;
                                    turnOff.run();
                                    b.refreshTrackRows();
                                }));
                    }
                    showTrackChoices(a, choices, () -> body.post(b::refreshTrackRows), embedded[0], embeddedTitle);
                } : null);
        embedded[0] = embeddedRef.root();
        refreshers.add(embeddedRef.refresh());

        String movieTitle = secondary
                ? label(a, "اختيار ملف من مصدر الفيلم (ثانوية)", "Choose Movie Source File (Secondary)")
                : label(a, "اختيار ملف من مصدر الفيلم (رئيسية)", "Choose Movie Source File (Primary)");
        Runnable movieFolder = secondary ? b.onPickSecondarySource : b.onPickMovieSource;
        String formatHint = "SRT / ASS / VTT";
        SourceOptionRef movie = sourceOptionRow(a, body, R.drawable.cinema_folder, movieTitle, SourceRow.MOVIE_FOLDER,
                activeInfo, () -> movieFolder == null && !hasVideoContext ? noVideo : formatHint, secondary, movieFolder);
        refreshers.add(movie.refresh());

        String browseTitle = label(a, "تصفّح ملف ترجمة", "Browse Subtitle File");
        Runnable browseFile = secondary ? b.onPickSecondaryFile : b.onPickMovieSource;
        boolean canBrowse = browseFile != null
                || (!secondary && (b.onPickFromPhone != null || b.tracks.stream().anyMatch(track -> track.onSelect() != null)));
        LinearLayout[] browser = {null};
        SourceOptionRef browse = sourceOptionRow(a, body, R.drawable.cinema_folder, browseTitle,
                SourceRow.FILE_BROWSER, activeInfo, () -> !canBrowse && !hasVideoContext ? noVideo : formatHint,
                secondary, canBrowse ? () -> {
                    ActiveSubtitleInfo curInfo = activeInfo.get();
                    String curCleanPath = curInfo.isExternal() ? curInfo.locationPath() : "";
                    List<ModeOption> options = new ArrayList<>();
                    int selectedOptionMode = -1;
                    if (browseFile != null) options.add(new ModeOption(0, R.drawable.cinema_folder,
                            label(a, "تصفّح الملفات", "Browse Files"), null, browseFile));
                    if (!secondary) {
                        for (TrackChoice track : b.tracks) {
                            int optionMode = options.size() + 2;
                            String cleanTrackPath = CinemaSubtitleLabels.formatCleanSubtitleLocation(track.locationPath());
                            boolean activeTrack = curInfo.isExternal() && (!curCleanPath.isEmpty()
                                    ? curCleanPath.equals(cleanTrackPath)
                                    : track.selected() && track.label().equals(curInfo.switcherName()));
                            if (activeTrack) selectedOptionMode = optionMode;
                            String desc = !activeTrack && !cleanTrackPath.isEmpty() ? cleanTrackPath : null;
                            options.add(new ModeOption(optionMode, R.drawable.cinema_subtitles, track.label(),
                                    desc, track.onSelect()));
                        }
                        if (b.onPickFromPhone != null) options.add(new ModeOption(-2, R.drawable.cinema_ic_addons,
                                label(a, "اختيار أو إرسال ترجمة من الهاتف", "Select Subtitle from Phone"), null, b.onPickFromPhone));
                    }
                    if (options.size() == 1 && options.get(0).choose() != null) {
                        options.get(0).choose().run();
                        body.post(b::refreshTrackRows);
                    } else {
                        List<ModeOption> actions = new ArrayList<>();
                        for (ModeOption option : options) actions.add(new ModeOption(option.mode(), option.icon(),
                                option.title(), option.description(), option.choose() == null ? null : () -> {
                                    option.choose().run();
                                    b.refreshTrackRows();
                                    body.post(b::refreshTrackRows);
                                }));
                        showModeOptions(a, browseTitle, actions, selectedOptionMode, browser[0], secondary);
                    }
                } : null);
        browser[0] = browse.root();
        refreshers.add(browse.refresh());
    }

    private static void attachTrackToggle(Builder b, LinearLayout body, boolean secondary, List<Runnable> refreshers) {
        Activity a = b.activity;
        if (!secondary && b.primaryEnabled == null) return;
        BooleanSupplier enabled = secondary ? () -> UnifiedSubtitleConfig.dualSubtitlesEnabled(a) : b.primaryEnabled;
        InPlaceToggleRef toggle = inPlaceToggleCard(a, body, R.drawable.cinema_subtitles, secondary
                        ? label(a, "تفعيل الترجمة الثانوية (المزدوجة)", "Enable Secondary Subtitle (Dual)")
                        : label(a, "تفعيل الترجمة الرئيسية", "Enable Primary Subtitle"),
                label(a, "إظهار أو إخفاء الترجمة على الشاشة", "Show or hide subtitles on screen"), enabled, secondary);
        refreshers.add(toggle.refresh());
        toggle.root.setOnClickListener(v -> {
            if (secondary) {
                UnifiedSubtitleConfig.setDualSubtitlesEnabled(a, !enabled.getAsBoolean());
                CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                if (b.onDualToggled != null) b.onDualToggled.run();
            } else {
                b.onSetPrimaryEnabled.accept(!enabled.getAsBoolean());
            }
            b.refreshTrackRows();
        });
    }

    private static String displayOrderLabel(Activity a, int order) {
        return switch (order) {
            case UnifiedSubtitleConfig.STACK_PRIMARY_ABOVE -> label(a,
                    "متراصتان أسفل الشاشة (الرئيسية فوق الثانوية)", "Stacked at Bottom (Primary Above Secondary)");
            case UnifiedSubtitleConfig.SPLIT_PRIMARY_TOP -> label(a,
                    "متباعدتان (الرئيسية أعلى الشاشة • الثانوية أسفلها)", "Split (Primary Top • Secondary Bottom)");
            case UnifiedSubtitleConfig.SPLIT_SECONDARY_TOP -> label(a,
                    "متباعدتان (الرئيسية أسفل الشاشة • الثانوية أعلاها)", "Split (Primary Bottom • Secondary Top)");
            default -> label(a, "متراصتان أسفل الشاشة (الثانوية فوق الرئيسية)", "Stacked at Bottom (Secondary Above Primary)");
        };
    }

    private static void attachDisplayOrder(Builder b, LinearLayout body) {
        Activity a = b.activity;
        String title = label(a, "ترتيب العرض على الشاشة", "On-screen Subtitle Order");
        LinearLayout[] card = {null};
        card[0] = modeOptionRow(a, body, R.drawable.cinema_ic_appearance, title,
                displayOrderLabel(a, UnifiedSubtitleConfig.dualSubtitleOrder(a)), false, true, () -> {
                    List<ModeOption> options = new ArrayList<>();
                    for (int order : new int[]{UnifiedSubtitleConfig.STACK_SECONDARY_ABOVE,
                            UnifiedSubtitleConfig.STACK_PRIMARY_ABOVE, UnifiedSubtitleConfig.SPLIT_PRIMARY_TOP,
                            UnifiedSubtitleConfig.SPLIT_SECONDARY_TOP}) {
                        options.add(new ModeOption(order, R.drawable.cinema_ic_appearance, displayOrderLabel(a, order), null, () -> {
                            UnifiedSubtitleConfig.setDualSubtitleOrder(a, order);
                            CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                            updateModeSubtitle(card[0], displayOrderLabel(a, order));
                            if (b.onDualPositionCycled != null) b.onDualPositionCycled.run();
                            b.refreshTrackRows();
                        }));
                    }
                    showModeOptions(a, title, options, UnifiedSubtitleConfig.dualSubtitleOrder(a), card[0], true);
                });
    }


    private static void attachTimingControls(Builder b, LinearLayout body, boolean secondary,
                                             Consumer<View> openOverlay, List<Runnable> refreshers) {
        Activity a = b.activity;
        LinearLayout timing = section(a, body, label(a, "التوقيت وإزاحة الترجمة", "Timing & Subtitle Offset"), secondary);
        if (b.onSetLiveDelay != null || b.styleCallback != null) {
            TextView status = text(a, CinemaTokens.CAPTION, true);
            status.setTextColor(trackAccent(secondary));
            Runnable refresh = () -> {
                if (b.timingDelay != null) b.currentDelayMs = b.timingDelay.getAsLong();
                status.setText(CinemaSubtitleTimingOverlay.formatOffsetStatus(a, -b.currentDelayMs));
            };
            refresh.run();
            refreshers.add(refresh);
            timing.addView(status);
            LinearLayout steps = buttonRow(a, timing);
            steps.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            int[] changes = {-100, 0, 100};
            String[] labels = {label(a, "−0.1 ث", "−0.1s"), label(a, "تصفير", "Reset"), label(a, "+0.1 ث", "+0.1s")};
            for (int i = 0; i < changes.length; i++) {
                int change = changes[i];
                chip(a, steps, labels[i], secondary, () -> {
                    long delay = b.currentDelayMs;
                    long next = change == 0 ? 0L : Math.max(CinemaSubtitleTimingOverlay.MIN_DELAY_MS,
                            Math.min(CinemaSubtitleTimingOverlay.MAX_DELAY_MS, delay - change));
                    if (next != delay) {
                        if (b.onSetLiveDelay != null) b.onSetLiveDelay.accept(next);
                        else b.styleCallback.onAction("delay", (int) (next - delay));
                    }
                    b.currentDelayMs = next;
                    refresh.run();
                });
            }
        }
        LinearLayout[] shortcut = {null};
        shortcut[0] = modeOptionRow(a, timing, R.drawable.cinema_ic_timer,
                label(a, "فتح شريط إزاحة الترجمة", "Open Subtitle Offset Bar"), null,
                false, secondary, () -> openOverlay.accept(shortcut[0]));
    }

    private static LinearLayout buttonRow(Activity a, LinearLayout body) {
        LinearLayout row = new LinearLayout(a);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private static TextView chip(Activity a, LinearLayout row, String title, boolean secondary, Runnable action) {
        TextView chip = text(a, CinemaTokens.BODY, true);
        chip.setText(title);
        chip.setGravity(Gravity.CENTER);
        chip.setMinimumHeight(dp(a, 44));
        chip.setTextColor(Color.WHITE);
        chip.setFocusable(true);
        frameCard(a, chip, secondary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMargins(dp(a, 3), dp(a, 4), dp(a, 3), dp(a, 6));
        row.addView(chip, lp);
        chip.setOnClickListener(v -> action.run());
        return chip;
    }

    private static int trackAccent(boolean secondary) {
        return secondary ? UnifiedSubtitleConfig.SECONDARY_ACCENT : UnifiedSubtitleConfig.PRIMARY_ACCENT;
    }

    private record BundledFont(String id, String ar, String en) {
        UnifiedSubtitleConfig.SubtitleFont choice(Activity activity) {
            return new UnifiedSubtitleConfig.SubtitleFont(id, label(activity, ar, en));
        }
    }

    private static final List<BundledFont> PRIMARY_FONTS = List.of(
            new BundledFont("cairo_bold.ttf", "كايرو", "Cairo"),
            new BundledFont("tajawal_bold.ttf", "تجوّل", "Tajawal"),
            new BundledFont("almarai_bold.ttf", "المراعي", "Almarai"),
            new BundledFont("noto_sans_arabic_bold.ttf", "نوتو سانس عربي", "Noto Sans Arabic"),
            new BundledFont("ibm_plex_sans_arabic_semibold.ttf", "آي بي إم بلكس عربي", "IBM Plex Sans Arabic"),
            new BundledFont("noto_naskh_arabic_bold.ttf", "خط النسخ العربي", "Arabic Naskh"));
    private static final List<BundledFont> SECONDARY_FONTS = List.of(
            new BundledFont("roboto_bold.ttf", "Roboto", "Roboto"),
            new BundledFont("open_sans_semibold.ttf", "Open Sans", "Open Sans"),
            new BundledFont("inter_semibold.ttf", "Inter", "Inter"),
            new BundledFont("montserrat_semibold.ttf", "Montserrat", "Montserrat"),
            new BundledFont("noto_sans_bold.ttf", "Noto Sans", "Noto Sans"));

    private static String fontName(Activity a, UnifiedSubtitleConfig.SubtitleFont selected) {
        for (List<BundledFont> fonts : List.of(PRIMARY_FONTS, SECONDARY_FONTS)) {
            for (BundledFont font : fonts) {
                if (font.id().equals(selected.id())) return label(a, font.ar(), font.en());
            }
        }
        if (selected.id().startsWith("custom:") && !selected.name().isBlank()) return selected.name();
        return label(a, "الخط الافتراضي للنظام", "System Default Font");
    }

    private static String fontSample(Activity activity, boolean secondary, UnifiedSubtitleConfig.SubtitleFont font) {
        for (var bundled : PRIMARY_FONTS) {
            if (bundled.id().equals(font.id())) return "هذا مثال على شكل الترجمة";
        }
        for (var bundled : SECONDARY_FONTS) {
            if (bundled.id().equals(font.id())) return "This is a subtitle sample";
        }
        String language = secondary ? UnifiedSubtitleConfig.secondaryLanguage(activity)
                : UnifiedSubtitleConfig.primaryLanguage(activity);
        return "arabic".equalsIgnoreCase(language) || "ar".equalsIgnoreCase(language)
                ? "هذا مثال على شكل الترجمة" : "This is a subtitle sample";
    }

    private static final class FontPicker {
        private record FontRow(String id, LinearLayout view, TextView mark) {}

        private final Builder builder;
        private final Activity activity;
        private final boolean secondary;
        private final AlertDialog parent;
        private final AlertDialog dialog;
        private final View centerContent;
        private final View anchor;
        private final Runnable refresh;
        private final TextView sample;
        private final LinearLayout rows;
        private final List<FontRow> fontRows = new ArrayList<>();
        private final Object previewOwner = new Object();
        private int centerVisibility;
        private boolean previewOnFocus;
        private String displayedFontId;

        FontPicker(Builder builder, boolean secondary, AlertDialog parent, View centerContent, View anchor,
                   Runnable refresh) {
            this.builder = builder;
            activity = builder.activity;
            this.secondary = secondary;
            this.parent = parent;
            this.centerContent = centerContent;
            this.anchor = anchor;
            this.refresh = refresh;

            LinearLayout panel = new LinearLayout(activity);
            panel.setLayoutDirection(arabic(activity) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            panel.setOrientation(LinearLayout.VERTICAL);
            sample = text(activity, 19, true);
            sample.setGravity(Gravity.CENTER);
            sample.setTextColor(Color.WHITE);
            sample.setMaxLines(1);
            sample.setEllipsize(android.text.TextUtils.TruncateAt.END);
            sample.setText(secondary ? "This is a subtitle sample" : "هذا مثال على شكل الترجمة");
            sample.setPadding(dp(activity, 14), dp(activity, 4), dp(activity, 14), dp(activity, 8));
            panel.addView(sample, new LinearLayout.LayoutParams(-1, dp(activity, 56)));

            ScrollView scroll = new ScrollView(activity);
            scroll.setBackgroundColor(Color.TRANSPARENT);
            scroll.setClipChildren(true);
            scroll.setClipToPadding(true);
            panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            rows = new LinearLayout(activity);
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.setClipChildren(false);
            rows.setClipToPadding(false);
            rows.setPadding(dp(activity, 12), dp(activity, 4), dp(activity, 12), dp(activity, 8));
            scroll.addView(rows);

            dialog = dialog(activity).setTitle(label(activity, "خط الترجمة", "Subtitle Font"))
                    .setView(panel).setNegativeButton(R.string.addon_back, null).create();
            dialog.setCanceledOnTouchOutside(false);
            dialog.setOnShowListener(ignored -> {
                styleWindow();
                focusSelected();
            });
            dialog.setOnDismissListener(ignored -> {
                builder.appearanceDialogOpen = false;
                previewOnFocus = false;
                boolean hadPreview = clearPreviewFont();
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (hadPreview) builder.onFontChanged.run();
                centerContent.setVisibility(centerVisibility);
                if (parent != null) parent.show();
                if (anchor.isShown() && !anchor.requestFocus()) anchor.post(anchor::requestFocus);
            });
        }

        void show() {
            rebuildRows();
            builder.appearanceDialogOpen = true;
            centerVisibility = centerContent.getVisibility();
            centerContent.setVisibility(View.INVISIBLE);
            if (parent != null) parent.hide();
            dialog.show();
        }

        private void styleWindow() {
            styleCompactHubDialogWindow(activity, dialog);
            Window window = dialog.getWindow();
            if (window == null) return;
            window.getDecorView().setLayoutDirection(
                    arabic(activity) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            window.setBackgroundDrawable(rounded(0xA6171717, dp(activity, 14),
                    secondary ? UnifiedSubtitleConfig.SECONDARY_BORDER : 0x80E5A93B));
            window.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            WindowManager.LayoutParams params = window.getAttributes();
            params.y = dp(activity, 14);
            params.dimAmount = 0.12f;
            params.height = Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.60f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setAttributes(params);
        }

        private void rebuildRows() {
            previewOnFocus = false;
            rows.removeAllViews();
            fontRows.clear();
            var current = UnifiedSubtitleConfig.subtitleFont(activity, secondary);
            addFontRow(new UnifiedSubtitleConfig.SubtitleFont(UnifiedSubtitleConfig.SYSTEM_SUBTITLE_FONT, ""));
            for (BundledFont bundled : secondary ? SECONDARY_FONTS : PRIMARY_FONTS) addFontRow(bundled.choice(activity));
            if (current.id().startsWith("custom:")) addFontRow(current);
            if (builder.fontDocuments != null) {
                LinearLayout custom = modeOptionRow(activity, rows, R.drawable.cinema_folder,
                        label(activity, "اختيار خط من ذاكرة الشاشة (.ttf / .otf)", "Choose Font from Device (.ttf / .otf)"),
                        null, false, secondary, null);
                custom.setFocusable(true);
                custom.setOnClickListener(view -> builder.fontDocuments.launch(secondary, view, () -> {
                    clearPreviewFont();
                    refresh.run();
                    if (dialog.isShowing()) {
                        rebuildRows();
                        focusSelected();
                    }
                }));
                custom.setOnFocusChangeListener(null);
                styleRow(custom);
            }
            updateSample(current.id(), CinemaSubtitleSyncBridge.subtitleTypeface(activity, current));
        }

        private void addFontRow(UnifiedSubtitleConfig.SubtitleFont option) {
            Typeface typeface = CinemaSubtitleSyncBridge.subtitleTypeface(activity, option);
            LinearLayout row = modeOptionRow(activity, rows, R.drawable.cinema_subtitles, fontName(activity, option),
                    fontSample(activity, secondary, option), false, secondary, () -> select(option, typeface));
            LinearLayout column = (LinearLayout) row.getChildAt(1);
            TextView itemText = (TextView) column.getChildAt(0);
            itemText.setTypeface(typeface);
            ((TextView) column.getChildAt(1)).setTypeface(typeface);

            TextView mark = text(activity, CinemaTokens.CAPTION, true);
            mark.setText("✓");
            mark.setTextColor(trackAccent(secondary));
            mark.setGravity(Gravity.CENTER);
            row.addView(mark, new LinearLayout.LayoutParams(dp(activity, 26), -2));
            fontRows.add(new FontRow(option.id(), row, mark));

            styleRow(row);
            row.setOnFocusChangeListener((view, focused) -> {
                if (focused && previewOnFocus) applyPreviewFont(option.id(), typeface);
            });
        }

        private void styleRow(View row) {
            StateListDrawable background = new StateListDrawable();
            GradientDrawable focused = rounded(0x99171717, dp(activity, 10), 0);
            focused.setStroke(dp(activity, 2), trackAccent(secondary));
            GradientDrawable idle = rounded(0x33171717, dp(activity, 10), 0);
            idle.setStroke(dp(activity, 1), 0x66FFFFFF);
            background.addState(new int[]{android.R.attr.state_focused}, focused);
            background.addState(new int[0], idle);
            row.setBackground(background);
        }

        private void applyPreviewFont(String fontId, Typeface typeface) {
            if (fontId.equals(displayedFontId)) return;
            updateSample(fontId, typeface);
            if (builder.onFontChanged == null) return;
            synchronized (FONT_PREVIEWS) {
                FONT_PREVIEWS.put(activity, new FontPreview(previewOwner, secondary, typeface));
            }
            builder.onFontChanged.run();
        }

        private boolean clearPreviewFont() {
            synchronized (FONT_PREVIEWS) {
                FontPreview preview = FONT_PREVIEWS.get(activity);
                if (preview == null || preview.owner() != previewOwner) return false;
                FONT_PREVIEWS.remove(activity);
                return true;
            }
        }

        private void select(UnifiedSubtitleConfig.SubtitleFont font, Typeface typeface) {
            boolean changed = !font.id().equals(UnifiedSubtitleConfig.subtitleFont(activity, secondary).id());
            if (changed) CinemaSubtitleSyncBridge.setSubtitleFont(activity, secondary, font);
            if (clearPreviewFont() || changed) refresh.run();
            if (!font.id().equals(displayedFontId)) updateSample(font.id(), typeface);
        }

        private void updateSample(String fontId, Typeface typeface) {
            displayedFontId = fontId;
            sample.setTypeface(typeface);
            for (FontRow row : fontRows) {
                row.mark().setVisibility(row.id().equals(fontId) ? View.VISIBLE : View.INVISIBLE);
            }
        }

        private void focusSelected() {
            View target = fontRows.get(0).view();
            for (FontRow row : fontRows) {
                if (row.id().equals(displayedFontId)) {
                    target = row.view();
                    break;
                }
            }
            target.requestFocus();
            previewOnFocus = true;
        }
    }


    public static final class FontDocumentPicker {
        private static final int REQUEST_FONT = 0x46C1;
        private static final int MAX_FONT_BYTES = 64 * 1024 * 1024;
        private final Activity activity;
        private FontRequest request;

        private record FontRequest(boolean secondary, View anchor, Runnable refresh) {}

        public FontDocumentPicker(Activity activity) {
            this.activity = activity;
        }

        private void launch(boolean secondary, View anchor, Runnable refresh) {
            if (request != null) return;
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"font/ttf", "font/otf", "application/font-sfnt",
                            "application/x-font-ttf", "application/x-font-otf", "application/x-font-opentype",
                            "application/octet-stream"});
            request = new FontRequest(secondary, anchor, refresh);
            try {
                activity.startActivityForResult(picker, REQUEST_FONT);
            } catch (android.content.ActivityNotFoundException unavailable) {
                request = null;
                fontError(activity);
            }
        }

        public boolean onActivityResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQUEST_FONT) return false;
            FontRequest pending = request;
            if (pending == null) return true;
            if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                request = null;
                restoreFocus(pending.anchor());
                return true;
            }
            Uri document = data.getData();
            new Thread(() -> {
                UnifiedSubtitleConfig.SubtitleFont imported = null;
                try {
                    imported = copyFont(activity.getApplicationContext(), document);
                } catch (Exception invalidFont) {
                    // Keep the previous selection if the document could not be installed.
                }
                UnifiedSubtitleConfig.SubtitleFont installed = imported;
                activity.runOnUiThread(() -> {
                    request = null;
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (installed == null) {
                        fontError(activity);
                    } else {
                        CinemaSubtitleSyncBridge.setSubtitleFont(activity, pending.secondary(), installed);
                        pending.refresh().run();
                    }
                    restoreFocus(pending.anchor());
                });
            }, "CinemaFontImport").start();
            return true;
        }

        private static void restoreFocus(View anchor) {
            if (anchor.isShown()) anchor.post(anchor::requestFocus);
        }

        private static void fontError(Activity a) {
            Toast.makeText(a, label(a, "تعذّر فتح ملف الخط", "Could not open the font file"), Toast.LENGTH_SHORT).show();
        }

        private static UnifiedSubtitleConfig.SubtitleFont copyFont(android.content.Context context, Uri uri) throws Exception {
            String name = uri.getLastPathSegment();
            var resolver = context.getContentResolver();
            try (var cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
            }
            String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")) throw new IOException("Unsupported font extension");
            String extension = lower.substring(lower.length() - 4);
            File directory = CinemaSubtitleSyncBridge.customFontDirectory(context);
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Font directory unavailable");
            File temporary = File.createTempFile("import-", extension, directory);
            try {
                MessageDigest hash = MessageDigest.getInstance("SHA-256");
                try (var raw = resolver.openInputStream(uri)) {
                    if (raw == null) throw new IOException("Empty font document");
                    try (var in = new DataInputStream(raw);
                         var out = new DataOutputStream(new DigestOutputStream(new FileOutputStream(temporary), hash))) {
                        int signature = in.readInt();
                        if (signature != 0x00010000 && signature != 0x4F54544F && signature != 0x74727565) {
                            throw new IOException("Invalid font header");
                        }
                        out.writeInt(signature);
                        byte[] buffer = new byte[8192];
                        int total = 4;
                        for (int count; (count = in.read(buffer)) != -1;) {
                            total += count;
                            if (total > MAX_FONT_BYTES) throw new IOException("Font is too large");
                            out.write(buffer, 0, count);
                        }
                    }
                }
                Typeface.createFromFile(temporary);
                StringBuilder filename = new StringBuilder(68);
                for (byte value : hash.digest()) {
                    filename.append(Character.forDigit((value & 0xFF) >>> 4, 16));
                    filename.append(Character.forDigit(value & 0x0F, 16));
                }
                filename.append(extension);
                File installed = new File(directory, filename.toString());
                if (!installed.isFile() && !temporary.renameTo(installed) && !installed.isFile()) {
                    throw new IOException("Could not install font");
                }
                String displayName = name.substring(0, name.length() - 4);
                return new UnifiedSubtitleConfig.SubtitleFont("custom:" + filename, displayName);
            } finally {
                if (temporary.isFile()) temporary.delete();
            }
        }
    }


    private static final class AppearanceControls {
        private final Builder builder;
        private final Activity activity;
        private final boolean secondary;
        private final SubtitleTextView preview;
        private final TextView metrics;
        private final LinearLayout color;
        private final LinearLayout background;
        private final LinearLayout outline;
        private final LinearLayout outlineColor;
        private final LinearLayout font;

        AppearanceControls(Builder builder, LinearLayout parent, boolean secondary, AlertDialog host, View centerContent) {
            this.builder = builder;
            activity = builder.activity;
            this.secondary = secondary;
            Activity a = activity;
            String previewTitle = secondary
                    ? label(a, "المعاينة الحية للترجمة الثانوية", "Live Secondary Subtitle Preview")
                    : label(a, "المعاينة الحية للترجمة الرئيسية", "Live Primary Subtitle Preview");
            LinearLayout previewSection = section(a, parent, previewTitle, secondary);
            FrameLayout previewFrame = new FrameLayout(a);
            previewFrame.setBackground(rounded(0xE0171717, dp(a, 10), secondary
                    ? UnifiedSubtitleConfig.SECONDARY_BORDER : 0x4DE5A93B));
            previewSection.addView(previewFrame, new LinearLayout.LayoutParams(-1, dp(a, 112)));
            preview = new SubtitleTextView(a);
            preview.setGravity(Gravity.CENTER);
            previewFrame.addView(preview, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

            LinearLayout body = section(a, parent, secondary
                    ? label(a, "مظهر الترجمة الثانوية", "Secondary Subtitle Appearance")
                    : label(a, "مظهر الترجمة الرئيسية", "Primary Subtitle Appearance"), secondary);
            metrics = text(a, CinemaTokens.CAPTION, true);
            metrics.setTextColor(trackAccent(secondary));
            body.addView(metrics);
            LinearLayout steps = buttonRow(a, body);
            chip(a, steps, "−A", secondary, () -> change("size", -2))
                    .setContentDescription(label(a, "تصغير الخط", "Decrease text size"));
            chip(a, steps, "A+", secondary, () -> change("size", 2))
                    .setContentDescription(label(a, "تكبير الخط", "Increase text size"));
            chip(a, steps, "↑", secondary, () -> change("position", 4))
                    .setContentDescription(label(a, "رفع الترجمة", "Move subtitle up"));
            chip(a, steps, "↓", secondary, () -> change("position", -4))
                    .setContentDescription(label(a, "خفض الترجمة", "Move subtitle down"));

            font = colorCard(body, label(a, "خط الترجمة", "Subtitle Font"));
            font.setOnClickListener(view ->
                    new FontPicker(builder, secondary, host, centerContent, view, this::applyFontChange).show());
            color = colorCard(body, label(a, "لون النص", "Text Color"));
            color.setOnClickListener(view -> CinemaSubtitleColorPickerDialog.showTextColorPicker(a, style().color(),
                    picked -> change("color", picked), view));
            background = card(body, label(a, "شفافية الخلفية", "Background Opacity"),
                    () -> change("bg_opacity", UnifiedSubtitleConfig.nextBgOpacity(style().opaqueBg() ? style().bgOpacity() : 0)));
            outline = card(body, label(a, "سُمك الإطار", "Outline Thickness"),
                    () -> change("outline", UnifiedSubtitleConfig.nextOutlineLevel(style().outline())));
            outlineColor = colorCard(body, label(a, "لون الإطار", "Outline Color"));
            outlineColor.setOnClickListener(view -> CinemaSubtitleColorPickerDialog.showOutlineColorPicker(a,
                    style().outlineColor(), picked -> change("outline_color", picked), view));
            String presets = label(a, "أنماط المظهر الجاهزة", "Appearance Presets");
            card(body, presets, () -> dialog(a).setTitle(presets)
                    .setItems(UnifiedSubtitleConfig.appearancePresetLabels(arabic(a)), (dialog, index) -> savePreset(index))
                    .show());
            LinearLayout reset = modeOptionRow(a, body, R.drawable.cinema_ic_appearance,
                    label(a, "استعادة الإعدادات الافتراضية للمظهر", "Reset Appearance to Default"),
                    label(a, "إعادة حجم الخط والألوان ونوع الخط والموضع الرأسي إلى الوضع القياسي",
                            "Restore the standard font size, colors, typeface, and vertical position."),
                    false, secondary, null);
            reset.setFocusable(true);
            reset.setOnClickListener(this::confirmAppearanceReset);
            refresh();
        }

        private void confirmAppearanceReset(View anchor) {
            Activity a = activity;
            AlertDialog confirmation = dialog(a)
                    .setTitle(label(a, "استعادة الإعدادات الافتراضية للمظهر", "Reset Appearance to Default"))
                    .setMessage(label(a,
                            "هل تريد إعادة ضبط حجم الخط والألوان ونوع الخط والموضع الرأسي لهذه الترجمة إلى الإعدادات الافتراضية؟",
                            "Reset this subtitle’s font size, colors, typeface, and vertical position to their defaults?"))
                    .setNegativeButton(label(a, "إلغاء", "Cancel"), null)
                    .setPositiveButton(label(a, "تأكيد الاستعادة", "Confirm Reset"), (dialog, which) -> resetAppearance())
                    .create();
            confirmation.setCanceledOnTouchOutside(false);
            confirmation.setOnShowListener(ignored -> {
                styleCompactHubDialogWindow(a, confirmation);
                Window window = confirmation.getWindow();
                if (window != null) {
                    window.setBackgroundDrawable(rounded(0xFF171717, dp(a, 14), secondary
                            ? UnifiedSubtitleConfig.SECONDARY_BORDER : 0x80E5A93B));
                    window.setLayout(Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.55f), -2);
                    window.getDecorView().setLayoutDirection(arabic(a) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                }
                confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(trackAccent(secondary));
                var cancel = confirmation.getButton(AlertDialog.BUTTON_NEGATIVE);
                cancel.setTextColor(Color.WHITE);
                cancel.requestFocus();
            });
            confirmation.setOnDismissListener(ignored -> {
                builder.appearanceDialogOpen = false;
                if (anchor.isShown() && !anchor.requestFocus()) anchor.post(anchor::requestFocus);
            });
            builder.appearanceDialogOpen = true;
            confirmation.show();
        }

        private LinearLayout card(LinearLayout body, String title, Runnable action) {
            return modeOptionRow(activity, body, R.drawable.cinema_ic_appearance, title, null, false, secondary, action);
        }

        private LinearLayout colorCard(LinearLayout body, String title) {
            LinearLayout row = card(body, title, null);
            row.setFocusable(true);
            return row;
        }

        private UnifiedSubtitleConfig.Appearance style() {
            if (!secondary && builder.livePrimaryAppearance != null) return builder.livePrimaryAppearance;
            return UnifiedSubtitleConfig.appearance(activity, secondary);
        }

        private void change(String action, int value) {
            UnifiedSubtitleConfig.changeAppearance(activity, secondary, action, value);
            applyAppearance();
        }

        private void savePreset(int index) {
            UnifiedSubtitleConfig.saveAppearance(activity, secondary, UnifiedSubtitleConfig.appearancePreset(index, secondary));
            applyAppearance();
        }

        private void resetAppearance() {
            if (secondary) CinemaSubtitleSyncBridge.resetSecondaryAppearanceDefaults(activity);
            else CinemaSubtitleSyncBridge.resetPrimaryAppearanceDefaults(activity);
            if (builder.onFontChanged != null) builder.onFontChanged.run();
            refreshAppearance();
        }

        private void applyAppearance() {
            CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(activity);
            refreshAppearance();
        }

        private void refreshAppearance() {
            if (!secondary) builder.livePrimaryAppearance = null;
            if (builder.styleCallback != null) builder.styleCallback.onAction("appearance_refresh", 0);
            refresh();
        }

        private void applyFontChange() {
            if (builder.onFontChanged != null) builder.onFontChanged.run();
            else if (builder.styleCallback != null) builder.styleCallback.onAction("appearance_refresh", 0);
            refresh();
        }

        private void refresh() {
            var style = style();
            var selectedFont = UnifiedSubtitleConfig.subtitleFont(activity, secondary);
            String specimen = fontSample(activity, secondary, selectedFont);
            if (!android.text.TextUtils.equals(specimen, preview.getText())) preview.setText(specimen);
            Subtitle3DTextView.applyCaptionTypeface(preview,
                    CinemaSubtitleSyncBridge.subtitleTypeface(activity, selectedFont));
            preview.invalidate();
            preview.setTextSize(12f + (style.size() - 18) * 0.31f);
            preview.setTextColor(style.color());
            preview.setSubtitleBackground(style.opaqueBg(), style.bgOpacity());
            preview.setOutline(style.outline(), style.outlineColor());
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) preview.getLayoutParams();
            int order = UnifiedSubtitleConfig.dualSubtitleOrder(activity);
            boolean dual = UnifiedSubtitleConfig.dualSubtitlesEnabled(activity);
            boolean top = dual && (secondary ? order == UnifiedSubtitleConfig.SPLIT_SECONDARY_TOP
                    : order == UnifiedSubtitleConfig.SPLIT_PRIMARY_TOP);
            boolean stackedAbove = dual && (secondary ? order == UnifiedSubtitleConfig.STACK_SECONDARY_ABOVE
                    : order == UnifiedSubtitleConfig.STACK_PRIMARY_ABOVE);
            int inset = SubtitleTextView.bottomInsetPx(activity, dp(activity, 112), style.vpos());
            lp.gravity = (top ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
            lp.topMargin = top ? inset : 0;
            lp.bottomMargin = top ? 0 : inset + (stackedAbove ? dp(activity, 24) : 0);
            preview.setLayoutParams(lp);
            int verticalOffset = style.vpos() - UnifiedSubtitleConfig.appearancePreset(-1, secondary).vpos();
            metrics.setText(String.format(java.util.Locale.getDefault(),
                    label(activity, "الحجم %1$d · الإزاحة الرأسية %2$d", "Size %1$d · Vertical Offset %2$d"),
                    style.size(), verticalOffset));
            updateModeSubtitle(color, UnifiedSubtitleConfig.textColorLabel(style.color(), arabic(activity)));
            updateModeSubtitle(background, (style.opaqueBg() ? style.bgOpacity() : 0) + "%");
            updateModeSubtitle(outline, UnifiedSubtitleConfig.outlineLevelLabel(style.outline(), arabic(activity)));
            updateModeSubtitle(outlineColor, UnifiedSubtitleConfig.outlineColorLabel(style.outlineColor(), arabic(activity)));
            updateModeSubtitle(font, fontName(activity, selectedFont));
        }
    }


    private static LinearLayout section(Activity a, LinearLayout parent, String title, boolean secondary) {
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        body.setBackground(rounded(0x33171717, dp(a, 12),
                secondary ? UnifiedSubtitleConfig.SECONDARY_BORDER : 0x4DE5A93B));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 9);
        parent.addView(body, lp);
        TextView heading = text(a, CinemaTokens.BODY, true);
        heading.setText(title);
        heading.setTextColor(secondary ? UnifiedSubtitleConfig.SECONDARY_ACCENT : UnifiedSubtitleConfig.PRIMARY_ACCENT);
        heading.setPaddingRelative(dp(a, 3), dp(a, 3), dp(a, 3), dp(a, 8));
        body.addView(heading);
        return body;
    }

    private static void frameCard(Activity a, View row, boolean secondary) {
        View.OnFocusChangeListener frame = (view, focused) -> {
            int stroke = secondary
                    ? focused ? UnifiedSubtitleConfig.SECONDARY_ACCENT : UnifiedSubtitleConfig.SECONDARY_BORDER
                    : focused ? UnifiedSubtitleConfig.PRIMARY_ACCENT : 0x4DE5A93B;
            view.setBackground(rounded(0xff222222, dp(a, 10), stroke));
        };
        row.setOnFocusChangeListener(frame);
        frame.onFocusChange(row, row.hasFocus());
    }

    private static void attachPreferenceControls(Builder b, LinearLayout parent, boolean secondary) {
        Activity a = b.activity;
        LinearLayout body = section(a, parent,
                label(a, "اللغة والتشغيل التلقائي", "Language & Automatic Selection"), secondary);
        String title = secondary ? label(a, "لغة الترجمة الثانوية المفضلة", "Preferred Secondary Subtitle Language")
                : label(a, "اللغة المفضلة للترجمة الرئيسية", "Preferred Primary Subtitle Language");
        Supplier<String> language = () -> CinemaLanguagePreferences.localizedSubtitleLabel(a,
                secondary ? UnifiedSubtitleConfig.secondaryLanguage(a) : CinemaLanguagePreferences.primarySubtitleLanguage(a));
        LinearLayout[] card = {null};
        card[0] = modeOptionRow(a, body, R.drawable.cinema_globe, title, language.get(), false, secondary, () -> {
            Runnable refresh = () -> updateModeSubtitle(card[0], language.get());
            if (secondary) {
                CinemaLanguagePreferences.chooseSecondaryLanguage(a, chosen -> {
                    CinemaLanguagePreferences.setSecondarySubtitleLanguage(a, chosen);
                    if (b.onDualToggled != null) b.onDualToggled.run();
                    refresh.run();
                });
            } else {
                CinemaLanguagePreferences.choosePreferredSubtitleLanguage(a, refresh);
            }
        });

        String modeTitle = defaultModeTitle(a, secondary);
        Supplier<String> summary = () -> secondary ? secondarySourceSummary(a) : defaultModeSummary(a);
        LinearLayout[] mode = {null};
        mode[0] = modeOptionRow(a, body, R.drawable.cinema_subtitles, modeTitle, summary.get(), false, secondary, () -> {
            Runnable refresh = () -> {
                updateModeSubtitle(mode[0], summary.get());
                b.refreshTrackRows();
            };
            if (secondary) {
                showSecondarySourceOptions(b, mode[0], () -> {
                    refresh.run();
                    if (b.onDualToggled != null) b.onDualToggled.run();
                });
            } else {
                showSubtitleModeDialog(a, b, mode[0], refresh);
            }
        });
    }

    private static String defaultModeTitle(Activity a, boolean secondary) {
        return secondary ? label(a, "مصدر الترجمة الثانوية الافتراضي", "Default Secondary Subtitle Source")
                : label(a, "وضع الترجمة الافتراضي", "Default Subtitle Mode");
    }

    private static String defaultModeSummary(Activity a) {
        return switch (hubModeFromCentral(a)) {
            case MODE_EMBEDDED -> label(a, "الترجمة المدمجة فقط", "Embedded Subtitles Only");
            case MODE_MOVIE_SOURCE -> label(a, "مجلد الفيلم والمدمجة", "Movie Folder and Embedded");
            case MODE_OFF -> label(a, "إيقاف الترجمة افتراضياً", "Subtitles Off by Default");
            default -> autoModeTitle(a) + " · " + UnifiedSubtitleConfig.autoPriorityOrderLabel(a, arabic(a));
        };
    }

    private static String secondarySourceLabel(Activity a, UnifiedSubtitleConfig.SecondaryDefaultSource source) {
        return switch (source) {
            case AUTO -> autoModeTitle(a);
            case EMBEDDED -> label(a, "المدمجة فقط", "Embedded Only");
            case MOVIE_FOLDER_AND_EMBEDDED -> label(a, "مجلد الفيلم والمدمجة", "Movie Folder and Embedded");
            case OFF -> label(a, "إيقاف افتراضياً", "Off by Default");
            case MOVIE_FOLDER -> label(a, "مجلد الفيلم", "Movie Folder");
            case ONLINE -> label(a, "البحث عبر الإنترنت", "Online Search");
        };
    }

    private static void showSecondarySourceOptions(Builder b, View anchor, Runnable refresh) {
        Activity a = b.activity;
        var current = UnifiedSubtitleConfig.secondaryDefaultSource(a);
        List<ModeOption> options = new ArrayList<>();
        for (var source : UnifiedSubtitleConfig.SecondaryDefaultSource.values()) {
            if ((source == UnifiedSubtitleConfig.SecondaryDefaultSource.MOVIE_FOLDER
                    || source == UnifiedSubtitleConfig.SecondaryDefaultSource.ONLINE) && source != current) continue;
            boolean auto = source == UnifiedSubtitleConfig.SecondaryDefaultSource.AUTO;
            int icon = switch (source) {
                case AUTO -> R.drawable.cinema_addons;
                case EMBEDDED -> R.drawable.cinema_subtitles;
                case MOVIE_FOLDER, MOVIE_FOLDER_AND_EMBEDDED -> R.drawable.cinema_folder;
                case ONLINE -> R.drawable.cinema_globe;
                case OFF -> R.drawable.cinema_ic_system;
            };
            Runnable choose = () -> {
                CinemaSubtitleSyncBridge.setSecondaryDefaultSource(a, source);
                refresh.run();
            };
            options.add(new ModeOption(source.ordinal(), icon, secondarySourceLabel(a, source),
                    auto ? UnifiedSubtitleConfig.secondaryPriorityOrderLabel(a, arabic(a)) : null,
                    auto ? () -> showAutoPriorityOrderDialog(a, choose, anchor, true, true) : choose));
        }
        showModeOptions(a, defaultModeTitle(a, true), options, current.ordinal(), anchor, true);
    }

    private static String secondarySourceSummary(Activity a) {
        var source = UnifiedSubtitleConfig.secondaryDefaultSource(a);
        String name = secondarySourceLabel(a, source);
        return source == UnifiedSubtitleConfig.SecondaryDefaultSource.AUTO
                ? name + " · " + UnifiedSubtitleConfig.secondaryPriorityOrderLabel(a, arabic(a)) : name;
    }

    private static void updateModeSubtitle(LinearLayout card, String text) {
        updateSettingsCardSubtitle(card, text);
        LinearLayout column = (LinearLayout) card.getChildAt(1);
        ((TextView) column.getChildAt(1)).setTextColor(Color.WHITE);
    }


    static void attachSyncControl(Activity a, LinearLayout body, Runnable afterSync) {
        boolean connected = CinemaLinkServer.hasConnectedPhone();
        hubSettingsCard(a, body, R.drawable.cinema_ic_shield,
                label(a, "مزامنة إعدادات الترجمة مع الهاتف الآن", "Sync Subtitle Settings with Phone Now"),
                connected ? label(a, "الهاتف متصل", "Phone connected") : label(a, "الهاتف غير متصل", "Phone offline"),
                () -> {
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    boolean pulled = CinemaLinkServer.requestPhoneFullSync();
                    android.widget.Toast.makeText(a, pulled
                            ? label(a, "طُلبت المزامنة من الهاتف", "Sync requested from phone")
                            : label(a, "حُفظت الإعدادات محلياً", "Settings saved locally"),
                            android.widget.Toast.LENGTH_SHORT).show();
                    if (pulled && afterSync != null) body.postDelayed(afterSync, 1200);
                });
    }

    /**
     * Applies 25%-narrower width & paddings + 10% more transparent background to Unified Subtitle Hub windows.
     */
    private static void styleCompactHubDialogWindow(Activity a, AlertDialog dlg) {
        if (dlg == null) return;
        Window win = dlg.getWindow();
        if (win != null) {
            int width = Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.645f);
            win.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.dimAmount = 0.35f;
            win.setAttributes(lp);
            // 0xD6 alpha (~84% opacity) vs #F0202020 (~94% opacity) = +10% background transparency
            android.graphics.drawable.GradientDrawable bg = rounded(0xD6171717, dp(a, 14), 0x66E5A93B);
            int padH = dp(a, 12);
            int padV = dp(a, 9);
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                bg.setPadding(padH, padV, padH, padV);
            }
            win.setBackgroundDrawable(bg);
        }
        View titleView = dlg.findViewById(androidx.appcompat.R.id.alertTitle);
        if (titleView == null) titleView = dlg.findViewById(android.R.id.title);
        if (titleView != null) {
            titleView.setPaddingRelative(dp(a, 15), dp(a, 6), dp(a, 15), dp(a, 7));
        }
        View topPanel = dlg.findViewById(androidx.appcompat.R.id.topPanel);
        if (topPanel != null) {
            topPanel.setPaddingRelative(
                    topPanel.getPaddingStart(),
                    topPanel.getPaddingTop(),
                    topPanel.getPaddingEnd(),
                    dp(a, 4));
        }
    }

    private static LinearLayout hubSettingsCard(
            Activity a,
            LinearLayout container,
            int iconRes,
            String title,
            String subtitle,
            Runnable action) {
        LinearLayout card = settingsCard(a, container, iconRes, title, subtitle, null, null, action);
        card.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));
        if (card.getLayoutParams() instanceof LinearLayout.LayoutParams lp) {
            lp.bottomMargin = dp(a, 7);
            card.setLayoutParams(lp);
        }
        if (card.getChildCount() > 0 && card.getChildAt(0) instanceof ImageView ic
                && ic.getLayoutParams() instanceof LinearLayout.LayoutParams icLp) {
            icLp.width = dp(a, 20);
            icLp.height = dp(a, 20);
            icLp.setMarginEnd(dp(a, 11));
            ic.setLayoutParams(icLp);
        }
        return card;
    }

    private record InPlaceToggleRef(LinearLayout root, Runnable refresh) {}

    /** Builds a D-pad card whose ✓ ON / ✕ OFF badge updates in-place without dismissing or losing focus. */
    private static InPlaceToggleRef inPlaceToggleCard(Activity a, LinearLayout container, int iconRes,
            String title, String subtitle, BooleanSupplier stateSupplier, boolean secondary) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));

        ImageView icon = new ImageView(a);
        icon.setImageResource(iconRes);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(a, 20), dp(a, 20));
        iconLp.setMarginEnd(dp(a, 11));
        row.addView(icon, iconLp);

        LinearLayout textCol = new LinearLayout(a);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = text(a, CinemaTokens.BODY, true);
        titleTv.setText(title);
        enableMarquee(titleTv);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        textCol.addView(titleTv);

        TextView subTv = text(a, CinemaTokens.CAPTION, false);
        subTv.setText(subtitle);
        subTv.setMaxLines(2);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        subTv.setPadding(0, dp(a, 3), 0, 0);
        textCol.addView(subTv);
        row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView badgeTv = text(a, CinemaTokens.CAPTION, true);
        badgeTv.setPadding(dp(a, 10), dp(a, 4), dp(a, 10), dp(a, 4));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
        bLp.setMarginStart(dp(a, 10));
        row.addView(badgeTv, bLp);

        Runnable applyVisuals = () -> {
            boolean on = stateSupplier.getAsBoolean();
            boolean focused = row.hasFocus();
            int accent = trackAccent(secondary);
            int tint = 0x24000000 | (accent & 0x00FFFFFF);
            badgeTv.setText(on ? label(a, "✓ مفعّل", "✓ Enabled") : label(a, "معطّلة", "Disabled"));
            GradientDrawable frame = rounded(focused ? tint : 0xff222222, dp(a, 10), 0);
            frame.setStroke(dp(a, focused ? 2 : 1), focused ? accent
                    : secondary ? UnifiedSubtitleConfig.SECONDARY_BORDER : 0x80E5A93B);
            row.setBackground(frame);
            titleTv.setTextColor(Color.WHITE);
            subTv.setTextColor(0xCCFFFFFF);
            icon.setColorFilter(accent);
            badgeTv.setTextColor(accent);
            badgeTv.setBackground(rounded(tint, dp(a, 8), 0));
        };
        applyVisuals.run();

        row.setOnFocusChangeListener((v, hasFocus) -> applyVisuals.run());

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 7);
        container.addView(row, lp);
        return new InPlaceToggleRef(row, applyVisuals);
    }

    /** Direct multi-source & Stremio subtitle add-on picker inside Unified Subtitle Hub. */
    static void showHubSourcesPickerDialog(Activity a, Runnable onSaved, View returnFocusView) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        boolean rtl = arabic(a);
        List<UnifiedSubtitleConfig.ProviderInfo> providers = UnifiedSubtitleConfig.allProviders(a);
        boolean allMode = UnifiedSubtitleConfig.MODE_ALL.equals(UnifiedSubtitleConfig.searchSelectionMode(a));
        java.util.Set<String> selected = new java.util.LinkedHashSet<>(UnifiedSubtitleConfig.selectedSearchSources(a));

        boolean[] allFlag = {allMode};
        boolean[] checks = new boolean[providers.size()];
        for (int i = 0; i < providers.size(); i++) {
            checks[i] = !allMode && selected.contains(providers.get(i).id);
        }

        android.widget.ListView list = new android.widget.ListView(a);
        list.setDivider(null);
        list.setDividerHeight(dp(a, 4));
        list.setPadding(dp(a, 14), dp(a, 8), dp(a, 14), dp(a, 8));
        list.setSelector(rounded(0xff35281b, dp(a, 12), CinemaTokens.GOLD));

        var adapter = new android.widget.BaseAdapter() {
            @Override public int getCount() { return providers.size() + 1; }
            @Override public Object getItem(int pos) { return pos == 0 ? "ALL" : providers.get(pos - 1); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View recycled, android.view.ViewGroup parent) {
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(a, 50));
                row.setPaddingRelative(dp(a, 14), dp(a, 8), dp(a, 14), dp(a, 8));

                ImageView box = new ImageView(a);
                boolean isChecked = pos == 0 ? allFlag[0] : checks[pos - 1];
                box.setImageDrawable(createCinemaCheckDrawable(a, isChecked));
                int sz = dp(a, 22);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(sz, sz);
                bLp.setMarginEnd(dp(a, 12));
                row.addView(box, bLp);

                LinearLayout col = new LinearLayout(a);
                col.setOrientation(LinearLayout.VERTICAL);
                TextView t1 = text(a, 15, true);
                TextView t2 = text(a, 12, false);
                if (pos == 0) {
                    t1.setText(label(a, "الكل (جميع المصادر وإضافات الترجمة المفعّلة معاً)",
                            "All Enabled Sources & Subtitle Add-ons"));
                    t2.setText(label(a, "يبحث بالتوازي في جميع المصادر المفتوحة وإضافات Stremio المفعّلة",
                            "Parallel search across all open sources & enabled Stremio add-ons"));
                    t1.setTextColor(isChecked ? CinemaTokens.GOLD : Color.WHITE);
                } else {
                    UnifiedSubtitleConfig.ProviderInfo p = providers.get(pos - 1);
                    boolean ready = p.keyless || UnifiedSubtitleConfig.hasKey(a, p);
                    t1.setText(p.name + (ready ? "" : label(a, " (يحتاج مفتاح API)", " (API key needed)")));
                    t2.setText(rtl ? p.arType : p.enType);
                    t1.setTextColor(isChecked ? CinemaTokens.GOLD : (ready ? Color.WHITE : 0xff8a8a94));
                }
                t2.setTextColor(0xffa1a1aa);
                col.addView(t1);
                col.addView(t2);
                row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            if (pos == 0) {
                allFlag[0] = true;
                for (int i = 0; i < checks.length; i++) checks[i] = false;
            } else {
                allFlag[0] = false;
                checks[pos - 1] = !checks[pos - 1];
                boolean any = false;
                for (boolean c : checks) if (c) { any = true; break; }
                if (!any) allFlag[0] = true;
            }
            adapter.notifyDataSetChanged();
        });

        AlertDialog picker = dialog(a)
                .setTitle(label(a, "مصادر البحث الذكي وإضافات الترجمة", "Smart Search Sources & Subtitle Add-ons"))
                .setView(list)
                .setPositiveButton(label(a, "حفظ ومزامنة", "Save & Sync"), (d, w) -> {
                    if (allFlag[0]) {
                        UnifiedSubtitleConfig.setSearchSelectionAll(a);
                    } else {
                        java.util.Set<String> picked = new java.util.LinkedHashSet<>();
                        for (int i = 0; i < providers.size(); i++) {
                            if (checks[i]) {
                                picked.add(providers.get(i).id);
                                UnifiedSubtitleConfig.setSourceEnabled(a, providers.get(i).id, true);
                            }
                        }
                        UnifiedSubtitleConfig.setSearchSelectionCustom(a, picked);
                    }
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(a);
                    if (onSaved != null) onSaved.run();
                })
                .setNeutralButton(label(a, "إدارة المصادر", "Manage Sources"), (d, w) ->
                        SubsourceSettingsActivity.openProviderManagement(a))
                .setNegativeButton(R.string.addon_back, null)
                .create();
        picker.setOnDismissListener(d -> {
            if (returnFocusView != null && returnFocusView.isShown()) {
                returnFocusView.post(returnFocusView::requestFocus);
            }
        });
        picker.show();
        styleCompactHubDialogWindow(a, picker);
        list.requestFocus();
    }

    private static LinearLayout modeOptionRow(
            Activity a,
            LinearLayout container,
            int iconResource,
            String title,
            String subtitle,
            boolean selected,
            boolean secondary,
            Runnable action) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(action != null);
        row.setClickable(action != null);
        row.setPadding(dp(a, 16), dp(a, 11), dp(a, 16), dp(a, 11));

        int accent = secondary ? UnifiedSubtitleConfig.SECONDARY_ACCENT : UnifiedSubtitleConfig.PRIMARY_ACCENT;
        int border = secondary ? UnifiedSubtitleConfig.SECONDARY_BORDER : 0x80E5A93B;
        row.setMinimumHeight(dp(a, 58));
        ImageView icon = new ImageView(a);
        icon.setImageResource(iconResource);
        icon.setColorFilter(accent);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(a, 22), dp(a, 22));
        iconParams.setMarginEnd(dp(a, 12));
        row.addView(icon, iconParams);

        LinearLayout textCol = new LinearLayout(a);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = text(a, CinemaTokens.BODY, true);
        titleTv.setText(title);
        titleTv.setMaxLines(2);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        textCol.addView(titleTv);

        TextView subTv = text(a, CinemaTokens.CAPTION, false);
        subTv.setText(subtitle);
        subTv.setMaxLines(2);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        subTv.setPadding(0, dp(a, 3), 0, 0);
        textCol.addView(subTv);
        if (subtitle == null) subTv.setVisibility(View.GONE);
        row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView checkBadge = null;
        if (selected) {
            checkBadge = text(a, CinemaTokens.CAPTION, true);
            checkBadge.setText("✓");
            checkBadge.setPadding(dp(a, 9), dp(a, 3), dp(a, 9), dp(a, 3));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
            cLp.setMarginStart(dp(a, 8));
            row.addView(checkBadge, cLp);
        }

        titleTv.setTextColor(Color.WHITE);
        subTv.setTextColor(0xccFFFFFF);
        if (checkBadge != null) {
            checkBadge.setTextColor(accent);
            checkBadge.setBackground(rounded(secondary ? UnifiedSubtitleConfig.SECONDARY_BADGE_BACKGROUND : 0xff322813,
                    dp(a, 8), 0));
        }
        View.OnFocusChangeListener style = (view, focused) -> {
            GradientDrawable background = new GradientDrawable();
            background.setColor(selected && secondary ? 0xff18293b : selected ? 0xff242017 : 0xff222222);
            background.setCornerRadius(dp(a, 12));
            background.setStroke(dp(a, focused ? 2 : 1), focused ? accent : border);
            view.setBackground(background);
            float scale = focused ? 1.015f : 1f;
            view.animate().scaleX(scale).scaleY(scale).setDuration(100L).start();
        };
        row.setOnFocusChangeListener(style);
        style.onFocusChange(row, false);
        if (action != null) row.setOnClickListener(v -> action.run());

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 8);
        container.addView(row, lp);
        return row;
    }

    private record SourceOptionRef(LinearLayout root, Runnable refresh) {}

    private static boolean looksLikePathOrUri(String text) {
        if (text == null || text.isBlank()) return false;
        String t = text.trim();
        return t.startsWith("/") || t.contains("://") || t.startsWith("content:");
    }

    private static SourceOptionRef sourceOptionRow(
            Activity a,
            LinearLayout container,
            int iconResource,
            String title,
            SourceRow source,
            Supplier<ActiveSubtitleInfo> activeInfo,
            Supplier<String> inactiveSubtitle,
            boolean secondary,
            Runnable action) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(action != null);
        row.setClickable(action != null);
        row.setPadding(dp(a, 16), dp(a, 11), dp(a, 16), dp(a, 11));
        row.setMinimumHeight(dp(a, 58));

        int accent = secondary ? UnifiedSubtitleConfig.SECONDARY_ACCENT : UnifiedSubtitleConfig.PRIMARY_ACCENT;
        int border = secondary ? UnifiedSubtitleConfig.SECONDARY_BORDER : 0x80E5A93B;

        ImageView icon = new ImageView(a);
        icon.setImageResource(iconResource);
        icon.setColorFilter(accent);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(a, 22), dp(a, 22));
        iconParams.setMarginEnd(dp(a, 12));
        row.addView(icon, iconParams);

        LinearLayout textCol = new LinearLayout(a);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = text(a, CinemaTokens.BODY, true);
        titleTv.setText(title);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setMaxLines(2);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        textCol.addView(titleTv);

        TextView subTv = text(a, CinemaTokens.CAPTION, false);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        subTv.setPadding(0, dp(a, 3), 0, 0);
        textCol.addView(subTv, new LinearLayout.LayoutParams(-1, -2));

        TextView pathTv = text(a, 12, false);
        pathTv.setSingleLine(true);
        pathTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        pathTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        pathTv.setPadding(0, dp(a, 2), 0, 0);
        pathTv.setTextColor(0xFFD9F2E4);
        textCol.addView(pathTv, new LinearLayout.LayoutParams(-1, -2));

        row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView activeBadge = text(a, CinemaTokens.CAPTION, true);
        activeBadge.setText(label(a, "شغّال", "Active"));
        activeBadge.setSingleLine(true);
        activeBadge.setTextColor(Color.WHITE);
        activeBadge.setBackground(rounded(0xFF166534, dp(a, 999), 0xFF4ADE80));
        activeBadge.setPadding(dp(a, 11), dp(a, 4), dp(a, 11), dp(a, 4));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(-2, -2);
        badgeLp.setMarginStart(dp(a, 10));
        row.addView(activeBadge, badgeLp);

        Runnable applyVisuals = () -> {
            ActiveSubtitleInfo info = activeInfo.get();
            boolean isActive = source == info.sourceRow();
            boolean focused = row.hasFocus();
            String sub = isActive
                    ? (info.titleAndLang().isBlank() ? info.switcherName() : info.titleAndLang())
                    : inactiveSubtitle.get();
            String loc = isActive ? info.locationPath() : "";

            if (sub == null || sub.isBlank()) {
                subTv.setVisibility(View.GONE);
            } else {
                subTv.setText(sub);
                subTv.setTypeface(null, isActive ? Typeface.BOLD : Typeface.NORMAL);
                subTv.setTextColor(isActive ? 0xFF86EFAC : 0xCCFFFFFF);
                subTv.setVisibility(View.VISIBLE);
            }

            if (!loc.isBlank()) {
                pathTv.setTextDirection(looksLikePathOrUri(loc)
                        ? View.TEXT_DIRECTION_LTR : View.TEXT_DIRECTION_LOCALE);
                pathTv.setText(loc);
                pathTv.setVisibility(View.VISIBLE);
            } else {
                pathTv.setText(null);
                pathTv.setVisibility(View.GONE);
            }

            activeBadge.setVisibility(isActive ? View.VISIBLE : View.GONE);

            GradientDrawable background = new GradientDrawable();
            background.setColor(isActive ? 0xFF1A2820 : 0xFF222222);
            background.setCornerRadius(dp(a, 12));
            background.setStroke(dp(a, focused ? 2 : 1),
                    focused ? accent : (isActive ? 0xB34ADE80 : border));
            row.setBackground(background);
        };
        applyVisuals.run();

        row.setOnFocusChangeListener((view, focused) -> {
            applyVisuals.run();
            float scale = focused ? 1.015f : 1f;
            view.animate().scaleX(scale).scaleY(scale).setDuration(100L).start();
        });
        if (action != null) row.setOnClickListener(v -> action.run());

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 8);
        container.addView(row, lp);
        return new SourceOptionRef(row, applyVisuals);
    }

    private static LinearLayout trackChoiceCard(Activity a, LinearLayout parent, String title, boolean selected,
                                                boolean isOffRow, boolean secondary, Runnable action) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(action != null);
        row.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));
        frameCard(a, row, secondary);
        TextView name = text(a, CinemaTokens.BODY, selected);
        name.setText(title);
        name.setTextColor(Color.WHITE);
        name.setMaxLines(2);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        if (selected) {
            TextView badge = text(a, CinemaTokens.CAPTION, true);
            badge.setText(isOffRow ? label(a, "متوقفة", "Off") : "✓");
            badge.setTextColor(trackAccent(secondary));
            badge.setBackground(rounded(secondary ? UnifiedSubtitleConfig.SECONDARY_BADGE_BACKGROUND : 0xFF392B15,
                    dp(a, 7), 0));
            badge.setPadding(dp(a, 8), dp(a, 4), dp(a, 8), dp(a, 4));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.setMarginStart(dp(a, 8));
            row.addView(badge, params);
        }
        if (action != null) row.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 7);
        parent.addView(row, lp);
        return row;
    }

    private static LinearLayout dropdownCard(
            Activity a,
            LinearLayout container,
            int iconRes,
            String title,
            String subtitle,
            boolean active,
            Runnable action) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));

        ImageView icon = new ImageView(a);
        if (iconRes != 0) icon.setImageResource(iconRes);
        icon.setColorFilter(CinemaTokens.GOLD);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(a, 20), dp(a, 20));
        iconLp.setMarginEnd(dp(a, 11));
        row.addView(icon, iconLp);

        LinearLayout textCol = new LinearLayout(a);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = text(a, CinemaTokens.BODY, true);
        titleTv.setText(title);
        enableMarquee(titleTv);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        textCol.addView(titleTv);

        TextView subTv = text(a, CinemaTokens.CAPTION, false);
        subTv.setText(subtitle);
        subTv.setMaxLines(2);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        subTv.setPadding(0, dp(a, 3), 0, 0);
        textCol.addView(subTv);
        row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView arrowBadge = text(a, 16, true);
        arrowBadge.setText("▾");
        arrowBadge.setGravity(Gravity.CENTER);
        arrowBadge.setPadding(dp(a, 10), dp(a, 4), dp(a, 10), dp(a, 4));
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(-2, -2);
        arrowLp.setMarginStart(dp(a, 10));
        row.addView(arrowBadge, arrowLp);

        Runnable styleRest = () -> {
            row.setBackground(rounded(active ? 0xff222019 : 0xff1d1e21, dp(a, 10),
                    active ? 0xaaE5A93B : 0xff34322c));
            titleTv.setTextColor(active ? 0xfff8e2a6 : CinemaTokens.TEXT);
            subTv.setTextColor(active ? 0xff9de0b8 : 0xffd4b55b);
            icon.setColorFilter(CinemaTokens.GOLD);
            arrowBadge.setTextColor(CinemaTokens.GOLD);
            arrowBadge.setBackground(rounded(0xff29261d, dp(a, 8), 0x66E5A93B));
        };
        styleRest.run();

        row.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                row.setBackground(rounded(CinemaTokens.FOCUS, dp(a, 10), CinemaTokens.FOCUS));
                titleTv.setTextColor(0xff141517);
                subTv.setTextColor(0xff2c240d);
                icon.setColorFilter(0xff141517);
                arrowBadge.setTextColor(0xff141517);
                arrowBadge.setBackground(rounded(0x33141517, dp(a, 8), 0));
            } else {
                styleRest.run();
            }
        });
        row.setOnClickListener(v -> { if (action != null) action.run(); });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 7);
        container.addView(row, lp);
        return row;
    }

}
