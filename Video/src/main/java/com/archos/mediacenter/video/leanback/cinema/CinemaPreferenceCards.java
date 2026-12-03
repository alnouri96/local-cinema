package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.preference.CheckBoxPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceGroupAdapter;
import androidx.preference.PreferenceViewHolder;
import androidx.recyclerview.widget.RecyclerView;
import com.archos.mediacenter.video.R;

/** Bind the classic and Leanback AVOS rows through AndroidX, including dependency and expert-mode refreshes. */
public final class CinemaPreferenceCards extends PreferenceGroupAdapter {
    public CinemaPreferenceCards(PreferenceGroup root) {
        super(prepare(root));
    }

    private static PreferenceGroup prepare(PreferenceGroup group) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference pref = group.getPreference(i);
            if (pref instanceof CheckBoxPreference) pref.setWidgetLayoutResource(R.layout.cinema_preference_switch);
            if (pref instanceof PreferenceGroup child) prepare(child);
        }
        return group;
    }

    @Override public void onBindViewHolder(PreferenceViewHolder holder, int position) {
        Preference pref = getItem(position);
        View row = holder.itemView;
        if (pref instanceof CheckBoxPreference check) {
            CinemaSwitchView thumb = row.findViewById(android.R.id.checkbox);
            if (thumb != null && thumb.getTag() != pref) {
                thumb.snapTo(check.isChecked());
                thumb.setTag(pref);
            }
        }
        super.onBindViewHolder(holder, position);
        TextView title = row.findViewById(android.R.id.title);
        Context c = row.getContext();
        boolean category = pref instanceof PreferenceCategory;
        if (title != null) {
            title.setSingleLine(false);
            title.setTextColor(category ? CinemaSettingsStyle.GOLD : CinemaSettingsStyle.TITLE);
        }
        if (category) return;
        row.setBackground(TvSettingsRow.focusBackground(c));
        row.setMinimumHeight(CinemaUi.dp(c, 68));
        int pad = CinemaUi.dp(c, 12);
        row.setPaddingRelative(pad, pad, pad, pad);
        TextView body = row.findViewById(android.R.id.summary);
        if (body != null) {
            body.setTextColor(CinemaSettingsStyle.BODY);
            body.setText(CinemaSettingsStyle.summary(body.getText()));
        }
        ImageView icon = row.findViewById(android.R.id.icon);
        if (icon != null && icon.getDrawable() != null) {
            ViewGroup.LayoutParams lp = icon.getLayoutParams();
            lp.width = lp.height = CinemaUi.dp(c, 40);
            icon.setLayoutParams(lp);
            CinemaSettingsStyle.badge(icon, accent(pref));
        }
    }

    private static int accent(Preference pref) {
        String key = pref.getKey();
        if (key == null) return CinemaSettingsStyle.BRIGHT_SILVER;
        return switch (key) {
            case "cinema_advanced_controls", "disable_dolby_vision", "subtitles_hide_default",
                 "favSubLang", "languages_list", "codepage", "show_by_rating" -> CinemaSettingsStyle.GOLD;
            default -> CinemaSettingsStyle.BRIGHT_SILVER;
        };
    }

    public static void watchFocus(View settingsPane) {
        FocusGlowHelper.watch(settingsPane);
    }

    public static void styleScreen(View root, RecyclerView list) {
        styleScreen(root, list, false);
    }

    public static void styleScreen(View root, RecyclerView list, boolean playback) {
        Context c = root.getContext();
        int background = playback ? android.graphics.Color.TRANSPARENT : CinemaSettingsStyle.CANVAS;
        if (playback) root.setBackgroundResource(R.drawable.cinema_subtitle_hub_glass);
        else root.setBackgroundColor(background);
        int gutter = CinemaUi.dp(c, 12);
        list.setPadding(0, gutter, 0, gutter);
        list.setClipChildren(true);
        list.setClipToPadding(true);
        list.setBackgroundColor(background);
        list.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(Rect out, View child, RecyclerView parent, RecyclerView.State state) {
                out.left = out.right = gutter;
                out.top = CinemaUi.dp(c, 3);
                out.bottom = CinemaUi.dp(c, 5);
            }
        });
        // The Leanback title lives above the list. Let Arabic diacritics and wrapped text take their full height.
        TextView heading = root.findViewById(androidx.leanback.preference.R.id.decor_title);
        if (heading != null) {
            heading.setSingleLine(false);
            heading.setIncludeFontPadding(true);
            heading.setTextSize(playback ? 18 : 20);
            heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            heading.setTextColor(CinemaSettingsStyle.TITLE);
            heading.setPaddingRelative(gutter, playback ? CinemaUi.dp(c, 10) : gutter, gutter,
                    playback ? CinemaUi.dp(c, 8) : gutter);
            ((View) heading.getParent()).setBackgroundColor(background);
        }
    }
}
