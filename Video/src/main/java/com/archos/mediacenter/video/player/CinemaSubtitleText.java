package com.archos.mediacenter.video.player;

import java.util.Locale;
import java.util.regex.Pattern;

public final class CinemaSubtitleText {
    private static final Pattern OVERRIDE = Pattern.compile(
            "\\{(?:[^{}\\r\\n]*\\\\[^{}\\r\\n]*|\\s*[1-4]?[ca]\\s*&H[0-9a-fA-F]+&?[^{}\\r\\n]*)\\}");
    private static final Pattern XYWH_PATTERN = Pattern.compile("(?i)#xywh=\\s*\\d+");
    private static final Pattern IMAGE_CUE_LINE = Pattern.compile(
            "(?i)^(?:https?://\\S+|/?[^\\s<>\"'{}|^`\\\\]+)\\.(?:jpe?g|png|webp|gif|bmp|avif|svg)(?:[?#]\\S*)?$");
    private static final Pattern STORYBOARD_TRACK_HINT = Pattern.compile(
            "(?i)(?:#xywh=|\\.(?:jpe?g|png|webp|gif|bmp|avif)(?:$|[?#])|(?:^|[/_.-])(?:storyboard|sprites?|thumbnails?|thumbs|trickplay|bif)(?:$|[/_.-]))");
    private static final Pattern SDH_BRACKETS = Pattern.compile(
            "\\[[^\\[\\]]{1,120}\\]|\\([^()]{1,120}\\)|【[^【】]{1,120}】");
    private static final Pattern SDH_BRACKETED_SPEAKER = Pattern.compile(
            "^(?:[-–—]\\s*)?(?:\\[[^\\]]{1,40}\\]|\\([^)]{1,40}\\))\\s*[:：]\\s*");
    private static final Pattern SDH_UPPER_SPEAKER = Pattern.compile(
            "^(?:[-–—]\\s*)?[A-Z][A-Z0-9 '#.&-]{1,26}:\\s+");
    private static final Pattern SDH_PURE_MUSIC_OR_SYMBOLS = Pattern.compile(
            "^[\\s♪♫♩♬#*~\\-–—:：]+$");
    private static final Pattern SDH_ORPHAN_DASH = Pattern.compile(
            "^[-–—]\\s*$");
    private static final Pattern MULTI_SPACE = Pattern.compile("[ \\t]{2,}");

    private CinemaSubtitleText() {}

    public static boolean isStoryboardTrackHint(String urlOrLabel) {
        if (urlOrLabel == null || urlOrLabel.isBlank()) return false;
        return STORYBOARD_TRACK_HINT.matcher(urlOrLabel.trim()).find();
    }

    public static boolean isStoryboardOrImageLine(CharSequence rawLine) {
        if (rawLine == null) return false;
        String s = rawLine.toString().trim();
        if (s.isEmpty()) return false;
        if (XYWH_PATTERN.matcher(s).find()) return true;
        String stripped = s.replaceAll("<[^>]+>", "").trim();
        if (stripped.isEmpty()) return false;
        if (XYWH_PATTERN.matcher(stripped).find()) return true;
        return IMAGE_CUE_LINE.matcher(stripped).matches();
    }

    public static boolean isEntirelyStoryboardVtt(String rawSubText) {
        if (rawSubText == null || rawSubText.isBlank()) return false;
        boolean sawCueTiming = false;
        boolean sawDialogue = false;
        boolean sawStoryboard = false;
        String[] lines = rawSubText.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        for (String raw : lines) {
            String t = raw.trim();
            if (t.isEmpty()) continue;
            String upper = t.toUpperCase(Locale.ROOT);
            if (upper.startsWith("WEBVTT") || upper.startsWith("NOTE") || upper.startsWith("STYLE")
                    || upper.startsWith("REGION") || t.matches("^\\d+$")) {
                continue;
            }
            if (t.contains("-->")) {
                sawCueTiming = true;
                continue;
            }
            if (isStoryboardOrImageLine(t)) {
                sawStoryboard = true;
            } else {
                sawDialogue = true;
                break;
            }
        }
        return sawStoryboard && (!sawDialogue || !sawCueTiming);
    }

    public static String displayText(CharSequence text) {
        return displayText(text, false);
    }

    public static String displayText(CharSequence text, boolean removeSdh) {
        if (text == null) return "";
        String normalized = OVERRIDE.matcher(text).replaceAll("")
                .replace("\r\n", "\n").replace('\r', '\n')
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replace("\\N", "\n").replace("\\n", "\n").replace("\\h", "\u00a0");
        if (isStoryboardOrImageLine(normalized)) return "";
        String outStr;
        if (normalized.indexOf('\n') < 0 && !XYWH_PATTERN.matcher(normalized).find()) {
            outStr = normalized;
        } else {
            String[] parts = normalized.split("\\r?\\n");
            StringBuilder out = new StringBuilder(normalized.length());
            for (String part : parts) {
                if (isStoryboardOrImageLine(part)) continue;
                if (out.length() > 0) out.append('\n');
                out.append(part);
            }
            outStr = out.toString();
        }
        return removeSdh ? stripSdhCues(outStr) : outStr;
    }

    /** Strips hearing-impaired annotations, sound effects ([music], (sighs)), and speaker tags during cue rendering. */
    public static String stripSdhCues(String text) {
        if (text == null || text.isEmpty()) return "";
        String cleaned = SDH_BRACKETS.matcher(text).replaceAll(" ");
        String[] lines = cleaned.split("\\r?\\n");
        StringBuilder out = new StringBuilder(cleaned.length());
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            line = SDH_BRACKETED_SPEAKER.matcher(line).replaceFirst("");
            line = SDH_UPPER_SPEAKER.matcher(line).replaceFirst("");
            // Strip bracketed/parenthesized fragments again in case nested tags remained
            line = SDH_BRACKETS.matcher(line).replaceAll(" ");
            line = MULTI_SPACE.matcher(line).replaceAll(" ").trim();
            if (line.isEmpty()
                    || SDH_ORPHAN_DASH.matcher(line).matches()
                    || SDH_PURE_MUSIC_OR_SYMBOLS.matcher(line).matches()) {
                continue;
            }
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }
}
