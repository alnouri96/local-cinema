package com.archos.mediacenter.video.leanback.cinema;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.content.Context;
import android.widget.TextView;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.widget.ImageView;

import com.archos.mediacenter.video.R;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class CinemaSettingsStyle {
    static final int GLASS = 0xb80e0e12;
    static final int CANVAS = GLASS, CARD = GLASS, RAISED = GLASS, EDGE = 0x44d8c9a8;
    static final int SILVER = 0xffa1a1aa, BRIGHT_SILVER = 0xffe4e4e7, POLISHED = 0xfff4f4f5;
    static final int GOLD = 0xfff59e0b, GLOW = 0xfffbbf24, GLINT = 0xfffde68a, GOLD_FILL = 0x1af59e0b;
    static final int TITLE = 0xfffafafa, BODY = 0xffd4d4d8, MUTED = 0xff8e8e93;
    static final int SWITCH_ON = 0xffd97706, SWITCH_OFF = 0xff222226, SWITCH_EDGE = 0xff3f3f46;
    static final int EMERALD = 0xff34d399, CORAL = 0xfff87171;
    // Compatibility names used by the other TV settings screens.
    static final int SKY = BRIGHT_SILVER, AMBER = GOLD;
    private static final Pattern HIGHLIGHTS = Pattern.compile(
            "(قد تتقطع الصورة|(?:خيار )?تجريبي(?:ة)?|قد لا يعمل على بعض الأجهزة|غير (?:ممنوح[ة]?|موصى به[ا]?)|تفعيل الآن|تعذّر الاتصال|بدون مفتاح|غير متاح|فشل الاتصال"
            + "|\\b(?:not (?:granted|connected|recommended)|enable now|experimental|denied|could not connect|no key|unavailable|may (?:stutter|not work)(?: on some devices)?)\\b)"
            + "|(موصى به[ا]?|ممنوح[ة]?|\\b(?:recommended|granted)\\b)"
            + "|(\\b(?:Media3|AVOS|SMB[J23]?|Dolby Vision|S/PDIF|AudioTrack|ADB|USB|HDMI|HDR10\\+?|WebSocket|FFmpeg|IPTV|OMDb|TMDb|IMDb|QR|Trakt|M3U|Xtream)\\b(?!://))"
            + "|((?:[a-z][a-z0-9+.-]*://|/)[^\\s،·]*|\\p{Nd}+(?:[.:٫]\\p{Nd}+)*(?:\\s?(?:ms|MiB|MB|GiB|Hz|fps|sp|ثانية))?)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    static final int SUBTITLE_CARD = GLASS, SUBTITLE_FOCUSED = GLASS;
    private CinemaSettingsStyle() {}

    static Drawable subtitleCard(Context c, int radius) {
        return TvSettingsRow.focusBackground(c, radius, SUBTITLE_CARD, SUBTITLE_FOCUSED);
    }

    // Android 6 has no public GradientDrawable corner-radius getter.
    static final class Surface extends GradientDrawable {
        final int radius;

        Surface(int fill, int radius) {
            this.radius = radius;
            setColor(fill);
            setCornerRadius(radius);
        }
    }

    static CharSequence summary(CharSequence text) {
        if (text == null || text.length() == 0) return text;
        Matcher match = HIGHLIGHTS.matcher(text);
        if (!match.find()) return text;
        SpannableString styled = new SpannableString(text);
        do {
            int color = match.start(1) >= 0 ? CORAL : match.start(2) >= 0 ? EMERALD
                    : match.start(3) >= 0 ? GLOW : BRIGHT_SILVER;
            styled.setSpan(new ForegroundColorSpan(color), match.start(), match.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } while (match.find());
        return styled;
    }

    static void highlight(TextView view) {
        if (view == null) return;
        CharSequence original = view.getText();
        if (original instanceof Spanned spans
                && spans.getSpans(0, spans.length(), ForegroundColorSpan.class).length > 0) return;
        CharSequence styled = summary(original);
        if (styled != original) view.setText(styled);
    }

    static int accent(int icon) {
        if (icon == R.drawable.ic_ui_subtitles || icon == R.drawable.ic_ui_captions_off
                || icon == R.drawable.ic_ui_palette || icon == R.drawable.ic_ui_activity
                || icon == R.drawable.ic_ui_picture_in_picture_2 || icon == R.drawable.ic_ui_star
                || icon == R.drawable.ic_ui_radar || icon == R.drawable.ic_ui_list_filter
                || icon == R.drawable.ic_ui_square_terminal || icon == R.drawable.ic_ui_gauge) return GOLD;
        return BRIGHT_SILVER;
    }

    private static GradientDrawable tile(Context c, int color) {
        GradientDrawable tile = new GradientDrawable();
        tile.setColor(color == GOLD ? 0x26f59e0b : color == BRIGHT_SILVER ? 0x22e4e4e7 : (color & 0x00ffffff) | 0x1a000000);
        tile.setCornerRadius(CinemaUi.dp(c, 12));
        return tile;
    }

    static void badge(TextView button, int resource, int color) {
        Context c = button.getContext();
        Drawable glyph = c.getDrawable(resource).mutate();
        glyph.setTint(color);
        LayerDrawable badge = new LayerDrawable(new Drawable[]{tile(c, color), glyph});
        int inset = CinemaUi.dp(c, 8);
        badge.setLayerInset(1, inset, inset, inset, inset);
        int size = CinemaUi.dp(c, 40);
        badge.setBounds(0, 0, size, size);
        button.setCompoundDrawableTintList(null);
        button.setCompoundDrawablesRelative(badge, null, null, null);
        button.setCompoundDrawablePadding(CinemaUi.dp(c, 12));
    }

    static void badge(ImageView icon, int color) {
        icon.setBackground(tile(icon.getContext(), color));
        icon.setColorFilter(color == GOLD ? GLOW : color == BRIGHT_SILVER ? POLISHED : color);
        int pad = CinemaUi.dp(icon.getContext(), 8);
        icon.setPadding(pad, pad, pad, pad);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
    }
}
