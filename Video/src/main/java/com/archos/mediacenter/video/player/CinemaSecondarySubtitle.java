package com.archos.mediacenter.video.player;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.archos.filecorelibrary.FileEditorFactory;
import com.archos.mediacenter.video.leanback.cinema.CinemaSubtitleCodec;
import com.archos.mediacenter.video.leanback.cinema.CinemaUi;
import com.archos.mediacenter.video.leanback.cinema.SubtitleStorage;
import com.archos.mediacenter.video.leanback.cinema.CinemaTrackChoices;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.IntSupplier;
import java.util.regex.Pattern;

/** Independent pure-Java cue overlay supporting SRT, WebVTT, and ASS/SSA for Phone casts and dual subtitles. */
final class CinemaSecondarySubtitle implements AutoCloseable {
    private static final Pattern TIMING = Pattern.compile(
            "(?:(\\d{1,2}):)?(\\d{2}):(\\d{2})[.,](\\d{3})\\s*-->\\s*(?:(\\d{1,2}):)?(\\d{2}):(\\d{2})[.,](\\d{3})");
    private static final Pattern ASS_TIME = Pattern.compile("(\\d{1,2}):(\\d{2}):(\\d{2})[.,](\\d{2,3})");
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private record Cue(long start, long end, String text) {}
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService io = Executors.newSingleThreadExecutor();
    private final Context context;
    private final SubtitleTextView overlay;
    private final IntSupplier position;
    private final boolean primaryMode;
    private final Runnable update = this::updateCue;
    private List<Cue> cues = List.of();
    private int generation;
    private boolean active;
    private String shown = "";
    private Uri video;

    private float sizeSp;
    private int bottomMarginDp;
    private int textColor;
    private boolean opaqueBg = false;
    private int bgOpacity = 70;
    private int outlineLevel = 0;
    private int outlineColor = Color.BLACK;
    private boolean visible = true;
    private long delayMs = 0L;
    private String trackLabel = "";
    private String trackPath = "";
    private String trackLangCanon = "";
    private Runnable onStateChanged;
    private int embeddedOrdinal = -1;
    private com.archos.mediacenter.video.leanback.cinema.CinemaSubtitleRenderersFactory.SecondaryTrack embedded;
    private com.archos.filecorelibrary.StreamOverHttp embeddedProxy;
    private java.util.List<androidx.media3.common.text.Cue> embeddedCues = List.of();

    CinemaSecondarySubtitle(RelativeLayout root, IntSupplier position) {
        this(root, position, false);
    }

    CinemaSecondarySubtitle(RelativeLayout root, IntSupplier position, boolean primaryMode) {
        this.context = root.getContext();
        this.position = position;
        this.primaryMode = primaryMode;
        overlay = new SubtitleTextView(context);
        overlay.setId(View.generateViewId());
        overlay.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        overlay.setVisibility(View.GONE);
        root.addView(overlay);
        refreshLayout();
    }

    void refreshLayout() {
        var style = com.meedx.providers.UnifiedSubtitleConfig.appearance(context, !primaryMode);
        sizeSp = style.size();
        bottomMarginDp = style.vpos() / 2;
        textColor = style.color();
        opaqueBg = style.opaqueBg();
        bgOpacity = style.bgOpacity();
        outlineLevel = style.outline();
        outlineColor = style.outlineColor();
        applyAppearance();
    }

    boolean hasCues() {
        return embedded != null || !cues.isEmpty();
    }

    boolean hasVisibleTrack() {
        return visible && hasCues();
    }

    int getEmbeddedOrdinal() {
        return embeddedOrdinal;
    }

    SubtitleTextView view() {
        return overlay;
    }

    void loadEmbedded(Uri source, int ordinal, java.util.function.BooleanSupplier playing,
                      java.util.function.DoubleSupplier speed) {
        if (source == null) return;
        int request = ++generation;
        String scheme = source.getScheme();
        if (scheme == null || List.of("file", "content", "http", "https").contains(scheme)) {
            startEmbedded(source, ordinal, playing, speed, request);
            return;
        }
        io.execute(() -> {
            com.archos.filecorelibrary.StreamOverHttp proxy = null;
            try {
                proxy = new com.archos.filecorelibrary.StreamOverHttp(source, null, true);
                String leaf = source.getLastPathSegment();
                Uri url = proxy.getUri(null).buildUpon().appendPath(leaf == null ? "video" : leaf).build();
                var ready = proxy;
                handler.post(() -> {
                    if (request != generation) {
                        ready.close();
                        return;
                    }
                    embeddedProxy = ready;
                    startEmbedded(url, ordinal, playing, speed, request);
                });
            } catch (Exception failure) {
                if (proxy != null) proxy.close();
                handler.post(() -> { if (request == generation) embeddedFailed(); });
            }
        });
    }

    private void startEmbedded(Uri source, int ordinal, java.util.function.BooleanSupplier playing,
                               java.util.function.DoubleSupplier speed, int request) {
        try {
            var mediaSource = new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(context)
                    .createMediaSource(androidx.media3.common.MediaItem.fromUri(source));
            visible = true;
            refreshLayout();
            embedded = new com.archos.mediacenter.video.leanback.cinema.CinemaSubtitleRenderersFactory.SecondaryTrack(
                    context, mediaSource, ordinal, () -> position.getAsInt(), () -> active && playing.getAsBoolean(),
                    speed, () -> delayMs, cues -> {
                        if (request != generation) return;
                        embeddedCues = cues;
                        overlay.setMedia3Cues(active && visible ? cues : List.of());
                    }, () -> {
                        if (request == generation) embeddedFailed();
                    });
            embeddedOrdinal = ordinal;
            notifyStateChanged();
        } catch (RuntimeException failed) {
            embeddedFailed();
        }
    }

    private void embeddedFailed() {
        closeEmbedded();
        notifyStateChanged();
        Toast.makeText(context, CinemaUi.label(context, "تعذّر تشغيل الترجمة الثانوية المدمجة",
                "Could not play the embedded secondary subtitle"), Toast.LENGTH_SHORT).show();
    }

    private void closeEmbedded() {
        if (embedded != null) {
            embedded.close();
            embedded = null;
        }
        if (embeddedProxy != null) {
            embeddedProxy.close();
            embeddedProxy = null;
        }
        embeddedOrdinal = -1;
        embeddedCues = List.of();
    }

    void loadOnline(Uri source, String title, String imdbId, int year, boolean series, int season, int episode) {
        String language = com.meedx.providers.UnifiedSubtitleConfig.secondaryLanguage(context);
        if (language.isBlank()) return;
        int request = ++generation;
        io.execute(() -> {
            if (SubtitleStorage.isSmb(source)) {
                var result = com.archos.mediacenter.video.leanback.cinema.CinemaSubtitleSyncBridge
                        .fetchNativeSecondarySubtitle(context, source, title, imdbId, year, season, episode,
                                language, () -> request != generation);
                if (result != null) handler.post(() -> {
                    if (request == generation) loadDecoded(result.decoded(), null, result.name(), language, null);
                });
                return;
            }
            try {
                var query = com.meedx.providers.UnifiedSubtitleEngine.resolveQuery(context, title, null, null,
                        imdbId, 0L, year, series, season, episode, false);
                String leaf = source == null ? title : source.getLastPathSegment();
                var candidates = com.meedx.providers.UnifiedSubtitleEngine.search(context, query, List.of(language),
                        com.meedx.providers.UnifiedSubtitleConfig.selectedSearchSources(context),
                        new com.meedx.providers.UnifiedSubtitleEngine.VideoParams(leaf, 0L, "", ""));
                for (var candidate : candidates.subList(0, Math.min(3, candidates.size()))) {
                    try {
                        for (var file : com.meedx.providers.UnifiedSubtitleEngine.download(context, candidate, season, episode)) {
                            var decoded = CinemaSubtitleCodec.decodeAndCache(context, file.utf8Bytes, file.name);
                            List<Cue> parsed = parseCues(decoded.ext(), decoded.utf8Bytes());
                            if (parsed.isEmpty()) continue;
                            String cachedPath = decoded.cachedFile() != null ? decoded.cachedFile().getAbsolutePath() : "";
                            String displayName = file.name != null && !file.name.isBlank() ? file.name : candidate.releaseName;
                            handler.post(() -> {
                                if (request != generation) return;
                                selectFile(parsed, displayName, cachedPath, language);
                            });
                            return;
                        }
                    } catch (Exception ignored) {}
                }
            } catch (Exception ignored) {}
        });
    }

    String getTrackLabel() {
        return trackLabel == null ? "" : trackLabel;
    }

    String getTrackPath() {
        return trackPath == null ? "" : trackPath;
    }

    String getTrackLangCanon() {
        return trackLangCanon == null ? "" : trackLangCanon;
    }

    void setTrackMeta(String label, String path, String langCanon) {
        this.trackLabel = label == null ? "" : label;
        this.trackPath = path == null ? "" : path;
        this.trackLangCanon = langCanon == null ? "" : langCanon;
    }

    void setOnStateChanged(Runnable listener) {
        this.onStateChanged = listener;
    }

    private void notifyStateChanged() {
        if (onStateChanged == null) return;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onStateChanged.run();
        } else {
            handler.post(onStateChanged);
        }
    }

    long getDelayMs() {
        return delayMs;
    }

    void setDelayMs(long newDelayMs) {
        delayMs = newDelayMs;
        shown = "";
        schedule();
    }

    void setVideo(Uri uri) {
        if (java.util.Objects.equals(video, uri)) return;
        video = uri;
        clear();
    }

    void load(Uri uri) {
        load(uri, null);
    }

    void load(Uri uri, Uri pickedForMedia) {
        int request = ++generation;
        io.execute(() -> {
            try {
                byte[] raw = readUriBytes(uri);
                var decoded = CinemaSubtitleCodec.decodeAndCache(context, raw, uri.toString());
                List<Cue> parsed = parseCues(decoded.ext(), decoded.utf8Bytes());
                boolean retain = SubtitleStorage.isSmb(pickedForMedia) && !parsed.isEmpty();
                Uri saved = retain ? SubtitleStorage.retainSecondary(context, pickedForMedia, decoded,
                        com.meedx.providers.UnifiedSubtitleConfig.secondaryLanguage(context), true,
                        () -> request == generation) : uri;
                handler.post(() -> {
                    if (request != generation) return;
                    if (retain) CinemaTrackChoices.saveSecondary(context, pickedForMedia, "file:" + saved);
                    selectFile(parsed, uri.getLastPathSegment(), saved.toString(), trackLangCanon);
                });
            } catch (Exception failure) {
                handler.post(() -> {
                    if (request == generation && pickedForMedia != null && !primaryMode) {
                        Toast.makeText(context,
                                CinemaUi.label(context, "تعذّر قراءة ملف الترجمة الثانية", "Could not read the secondary subtitle"),
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    void loadDecoded(CinemaSubtitleCodec.DecodedSubtitle decoded, Uri source, String label,
                     String language, Runnable onFailure) {
        int request = ++generation;
        io.execute(() -> {
            try {
                List<Cue> parsed = parseCues(decoded.ext(), decoded.utf8Bytes());
                String path = source != null ? source.toString()
                        : decoded.cachedFile() == null ? "" : decoded.cachedFile().getAbsolutePath();
                handler.post(() -> {
                    if (request != generation) return;
                    selectFile(parsed, label, path, language);
                });
            } catch (IOException | RuntimeException invalid) {
                if (onFailure != null) handler.post(() -> {
                    if (request == generation) onFailure.run();
                });
            }
        });
    }

    private void selectFile(List<Cue> parsed, String label, String path, String language) {
        closeEmbedded();
        setTrackMeta(label, path, language);
        cues = parsed;
        visible = true;
        shown = "";
        overlay.setText(null);
        overlay.setVisibility(View.GONE);
        refreshLayout();
        schedule();
        notifyStateChanged();
    }

    private byte[] readUriBytes(Uri uri) throws Exception {
        var editor = FileEditorFactory.getFileEditorForUrl(uri, context);
        try (InputStream in = "content".equals(uri.getScheme()) ? context.getContentResolver().openInputStream(uri)
                : ("file".equals(uri.getScheme()) && uri.getPath() != null) ? new java.io.FileInputStream(uri.getPath())
                : editor == null ? null : editor.getInputStream();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (in == null) throw new IOException("Missing subtitle stream");
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) != -1; ) {
                if (Thread.currentThread().isInterrupted() || out.size() + n > MAX_BYTES) {
                    throw new IOException("Subtitle too large");
                }
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static List<Cue> parseCues(String ext, byte[] rawUtf8) throws IOException {
        if (rawUtf8 == null || rawUtf8.length == 0) throw new IOException("Empty subtitle");
        String text = new String(rawUtf8, StandardCharsets.UTF_8)
                .replace("\r\n", "\n").replace('\r', '\n').replace("\ufeff", "");
        if (CinemaSubtitleText.isEntirelyStoryboardVtt(text)) {
            throw new IOException("Storyboard VTT ignored");
        }
        List<Cue> parsed = new ArrayList<>();
        if ("ass".equalsIgnoreCase(ext) || "ssa".equalsIgnoreCase(ext) || text.contains("Dialogue:")) {
            for (String line : text.split("\n")) {
                if (!line.startsWith("Dialogue:")) continue;
                String[] parts = line.substring(9).split(",", 10);
                if (parts.length < 10) continue;
                long start = parseAssTimeMs(parts[1].trim());
                long end = parseAssTimeMs(parts[2].trim());
                String body = CinemaSubtitleText.displayText(parts[9]).trim();
                if (start >= 0 && end > start && !body.isEmpty()) {
                    parsed.add(new Cue(start, end, body));
                }
            }
        } else {
            String[] lines = text.split("\n");
            int i = 0;
            while (i < lines.length) {
                String line = lines[i].trim();
                var match = TIMING.matcher(line);
                if (!match.find()) {
                    i++;
                    continue;
                }
                long start = parseGroupMs(match.group(1), match.group(2), match.group(3), match.group(4));
                long end = parseGroupMs(match.group(5), match.group(6), match.group(7), match.group(8));
                i++;
                StringBuilder body = new StringBuilder();
                while (i < lines.length) {
                    String content = lines[i].trim();
                    if (content.isEmpty() || TIMING.matcher(content).find()) break;
                    String cleaned = CinemaSubtitleText.displayText(CinemaSubtitleText.displayText(content).replaceAll("<[^>]+>", ""))
                            .replace("&amp;", "&").replace("&lt;", "<")
                            .replace("&gt;", ">").replace("&nbsp;", " ")
                            .trim();
                    if (!cleaned.isEmpty()) {
                        if (body.length() > 0) body.append('\n');
                        body.append(cleaned);
                    }
                    i++;
                }
                if (start >= 0 && end > start && body.length() > 0) {
                    parsed.add(new Cue(start, end, body.toString()));
                }
            }
        }
        if (parsed.isEmpty()) throw new IOException("No text cues");
        parsed.sort(Comparator.comparingLong(Cue::start));
        return parsed;
    }

    private static long parseGroupMs(String hrsStr, String minsStr, String secsStr, String msStr) {
        long h = hrsStr != null ? Long.parseLong(hrsStr) : 0L;
        long m = Long.parseLong(minsStr);
        long s = Long.parseLong(secsStr);
        long ms = Long.parseLong(msStr);
        return ((h * 3600L + m * 60L + s) * 1000L) + ms;
    }

    private static long parseAssTimeMs(String raw) {
        var m = ASS_TIME.matcher(raw);
        if (!m.find()) return -1L;
        long h = Long.parseLong(m.group(1));
        long mins = Long.parseLong(m.group(2));
        long s = Long.parseLong(m.group(3));
        String frac = m.group(4);
        long ms = frac.length() == 2 ? Long.parseLong(frac) * 10L : Long.parseLong(frac);
        return ((h * 3600L + mins * 60L + s) * 1000L) + ms;
    }

    private void updateCue() {
        if (!active || cues.isEmpty() || !visible) {
            if (!visible) overlay.setVisibility(View.GONE);
            return;
        }
        long now = position.getAsInt() + delayMs;
        if (now < 0) {
            overlay.setText(null);
            overlay.setVisibility(View.GONE);
            handler.postDelayed(update, 100);
            return;
        }
        StringBuilder current = new StringBuilder();
        for (Cue cue : cues) {
            if (cue.start() > now) break;
            if (cue.end() > now) {
                if (current.length() > 0) current.append('\n');
                current.append(cue.text());
            }
        }
        String value = current.toString();
        if (!value.equals(shown)) {
            shown = value;
            overlay.setText(value.isEmpty() ? null : value);
            overlay.setVisibility(value.isEmpty() ? View.GONE : View.VISIBLE);
        }
        handler.postDelayed(update, 100);
    }

    void setActive(boolean value) {
        active = value;
        schedule();
    }

    private void schedule() {
        handler.removeCallbacks(update);
        if (embedded != null) overlay.setMedia3Cues(active && visible ? embeddedCues : List.of());
        if (active && !cues.isEmpty() && visible) handler.post(update);
    }

    void clear() {
        boolean hadActive = hasCues();
        generation++;
        closeEmbedded();
        cues = List.of();
        shown = "";
        delayMs = 0L;
        trackLabel = "";
        trackPath = "";
        trackLangCanon = "";
        overlay.setText(null);
        overlay.setVisibility(View.GONE);
        handler.removeCallbacks(update);
        if (hadActive) notifyStateChanged();
    }

    boolean applyStyle(String action, int value) {
        if (action == null) return false;
        boolean wasVisible = visible;
        switch (action) {
            case "visible" -> visible = !visible;
            case "delay" -> delayMs += value;
            case "delay_reset" -> delayMs = 0L;
            case "reset" -> {
                delayMs = 0L;
                visible = true;
            }
            default -> { return false; }
        }
        applyAppearance();
        shown = "";
        schedule();
        if (wasVisible != visible && hasCues()) notifyStateChanged();
        return true;
    }

    private void applyAppearance() {
        overlay.setTextSize(sizeSp);
        overlay.setTextColor(textColor);
        overlay.setTypeface(Typeface.DEFAULT_BOLD);
        overlay.setMaxWidth(Math.max(CinemaUi.dp(context, 240),
                context.getResources().getDisplayMetrics().widthPixels - CinemaUi.dp(context, 48)));
        overlay.setSubtitleBackground(opaqueBg, bgOpacity);
        overlay.setOutline(outlineLevel, outlineColor);
        int inset = CinemaUi.dp(context, 24);
        int bottom = CinemaUi.dp(context, bottomMarginDp);
        if (!(overlay.getLayoutParams() instanceof RelativeLayout.LayoutParams existing)
                || existing.bottomMargin != bottom || existing.width != -2) {
            var layout = new RelativeLayout.LayoutParams(-2, -2);
            layout.addRule(RelativeLayout.CENTER_HORIZONTAL);
            layout.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            layout.setMargins(inset, 0, inset, bottom);
            overlay.setLayoutParams(layout);
        }
        if (!visible) overlay.setVisibility(View.GONE);
    }

    @Override public void close() {
        onStateChanged = null;
        clear();
        io.shutdownNow();
    }
}
