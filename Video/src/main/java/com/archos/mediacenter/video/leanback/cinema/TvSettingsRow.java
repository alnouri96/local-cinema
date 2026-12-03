package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.*;

final class TvSettingsRow {
    private TvSettingsRow() {}

    static GradientDrawable shape(Context c, int fill, int stroke, int width, int radius) {
        GradientDrawable bg = new CinemaSettingsStyle.Surface(fill, dp(c, radius));
        if (width > 0) bg.setStroke(dp(c, width), stroke);
        return bg;
    }

    static StateListDrawable focusBackground(Context c) {
        return focusBackground(c, 14);
    }

    static StateListDrawable focusBackground(Context c, int radius) {
        return focusBackground(c, radius, CinemaSettingsStyle.CARD, CinemaSettingsStyle.RAISED);
    }

    static StateListDrawable focusBackground(Context c, int radius, int idle, int focused) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, shape(c, focused, 0, 0, radius));
        states.addState(new int[0], shape(c, idle, CinemaSettingsStyle.EDGE, 1, radius));
        return states;
    }

    static void selected(TextView mark) {
        Context c = mark.getContext();
        mark.setText(label(c, "محدد", "Selected"));
        mark.setTextSize(14);
        mark.setTextColor(CinemaSettingsStyle.GLOW);
        mark.setPaddingRelative(dp(c, 10), 0, 0, 0);
    }

    static CinemaSwitchView toggle(LinearLayout row) {
        return (CinemaSwitchView) row.getChildAt(2);
    }

    static LinearLayout add(Context c, LinearLayout parent, int icon, String title, String detail,
                            Boolean state, Runnable focus, Runnable action) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(focusBackground(c));
        row.setMinimumHeight(dp(c, 68));
        row.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        row.setFocusable(action != null);
        if (action != null) row.setOnClickListener(v -> action.run());
        if (focus != null) row.setOnFocusChangeListener((v, focused) -> { if (focused) focus.run(); });
        ImageView glyph = new ImageView(c);
        glyph.setImageResource(icon);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        CinemaSettingsStyle.badge(glyph, CinemaSettingsStyle.accent(icon));
        LinearLayout.LayoutParams image = new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40));
        image.setMarginEnd(dp(c, 14));
        row.addView(glyph, image);
        LinearLayout copy = new LinearLayout(c);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView heading = text(c, 17, true);
        heading.setTextColor(CinemaSettingsStyle.TITLE);
        heading.setText(title);
        copy.addView(heading);
        TextView body = text(c, 14, false);
        body.setTextColor(CinemaSettingsStyle.BODY);
        body.setText(CinemaSettingsStyle.summary(detail));
        body.setVisibility(detail == null || detail.isEmpty() ? View.GONE : View.VISIBLE);
        copy.addView(body);
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        if (state != null) {
            CinemaSwitchView chip = new CinemaSwitchView(c);
            chip.snapTo(state);
            LinearLayout.LayoutParams badge = new LinearLayout.LayoutParams(-2, -2);
            badge.setMarginStart(dp(c, 12));
            row.addView(chip, badge);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(c, 8);
        parent.addView(row, lp);
        return row;
    }
}
