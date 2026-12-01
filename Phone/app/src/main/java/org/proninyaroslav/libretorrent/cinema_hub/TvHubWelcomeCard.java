package org.proninyaroslav.libretorrent.cinema_hub;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.meedx.updates.ProjectLinks;

import org.proninyaroslav.libretorrent.R;

final class TvHubWelcomeCard {
    private static final int GOLD = 0xffe5a93b;
    private static final String PREF_EVER_CONNECTED = "ever_connected_to_tv";

    private TvHubWelcomeCard() {}

    static View addIfNeeded(TvHubActivity host, LinearLayout page) {
        SharedPreferences prefs = linkPrefs(host);
        String savedPairing = prefs.getString("pairing", "");
        if (prefs.getBoolean(PREF_EVER_CONNECTED, false)) return null;
        if (host.connected || (savedPairing != null && !savedPairing.isBlank())) {
            recordConnection(host);
            return null;
        }

        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        int padding = host.dp(16);
        card.setPadding(padding, padding, padding, padding);
        var surface = new GradientDrawable();
        surface.setColor(0xff171717);
        surface.setCornerRadius(host.dp(16));
        surface.setStroke(host.dp(1), GOLD);
        card.setBackground(surface);
        var position = new LinearLayout.LayoutParams(-1, -2);
        position.bottomMargin = host.dp(12);
        page.addView(card, position);

        ImageView logo = new ImageView(host);
        logo.setImageResource(R.drawable.cinema_original_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        var logoPosition = new LinearLayout.LayoutParams(host.dp(72), host.dp(72));
        logoPosition.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(logo, logoPosition);

        var title = host.label(host.l("مرحباً بك في Local Cinema", "Welcome to Local Cinema"), 20);
        title.setTextColor(GOLD);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, host.dp(10), 0, host.dp(8));
        card.addView(title);

        var description = host.label(host.l(
                "هاتفك هو رفيق التحكم والإدارة. استخدمه كجهاز ريموت، وابثّ الوسائط، واضبط الترجمات وإعدادات الشاشة. لاستخدام هذه الميزات، نزّل Local Cinema TV وثبّته على التلفاز، ثم وصّل الجهازين بالشبكة نفسها وامسح رمز QR من شاشة ربط الهاتف.",
                "Your phone is the control and management companion. Use it as a remote, cast media, and manage subtitles and TV settings. To use these features, install Local Cinema TV, connect both devices to the same network, then scan the QR code on the TV’s Link Phone screen."), 14);
        description.setTextColor(Color.WHITE);
        description.setGravity(Gravity.START);
        card.addView(description);

        addLink(host, card, host.l("تنزيل تطبيق الشاشة · رمز Downloader ", "Download the TV app · Downloader code ")
                + ProjectLinks.TV_DOWNLOADER_CODE, ProjectLinks.TV_DOWNLOADS, true);
        addLink(host, card, host.l("موقع مشروع MEEDX", "MEEDX project website") + " · meedx.pages.dev",
                ProjectLinks.WEBSITE, false);
        addLink(host, card, "GitHub · alnouri96/local-cinema", ProjectLinks.SOURCE, false);
        return card;
    }

    static void recordConnection(Context context) {
        SharedPreferences prefs = linkPrefs(context);
        if (!prefs.getBoolean(PREF_EVER_CONNECTED, false)) {
            prefs.edit().putBoolean(PREF_EVER_CONNECTED, true).apply();
        }
    }

    private static SharedPreferences linkPrefs(Context context) {
        return context.getSharedPreferences("cinema_link", Context.MODE_PRIVATE);
    }

    private static void addLink(TvHubActivity host, LinearLayout card, String label, String url, boolean primary) {
        var button = host.button(label, () -> ProjectLinks.open(host, url, R.string.cinema_project_link_unavailable), primary);
        if (primary) button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));
        else button.setTextColor(GOLD);
        var position = new LinearLayout.LayoutParams(-1, -2);
        position.topMargin = host.dp(primary ? 12 : 6);
        card.addView(button, position);
    }
}
