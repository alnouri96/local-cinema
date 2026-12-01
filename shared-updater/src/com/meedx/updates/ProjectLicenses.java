package com.meedx.updates;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class ProjectLicenses {
    private static final int BACKGROUND = 0xff171717;
    private static final int GOLD = 0xffe5a93b;
    private static final String APACHE = "Apache-2.0";
    private static final String GPL = "GPL-3.0-or-later";
    private static final String OFL = "SIL Open Font License 1.1 (OFL-1.1)";
    private record Component(String name, String license, String url, String asset) {}
    private static final List<Component> TV = List.of(
            library("Local Cinema TV · NOVA / Archos AVP", APACHE, ProjectLinks.SOURCE + "/blob/main/Video/LICENSE.txt"),
            library("AndroidX Media3 / ExoPlayer", APACHE, "https://github.com/androidx/media"),
            library("SMBJ", APACHE, "https://github.com/hierynomus/smbj"),
            library("jcifs-ng", "LGPL", "https://github.com/AgNO3/jcifs-ng"),
            library("NewPipe Extractor", GPL, "https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.27.1#license"),
            library("Picasso", APACHE, "https://github.com/square/picasso"),
            library("SSHJ", APACHE, "https://github.com/hierynomus/sshj"));
    private static final List<Component> PHONE = List.of(
            library("Local Cinema Manager · LibreTorrent", GPL, ProjectLinks.SOURCE + "/blob/main/Phone/LICENSE.md"),
            library("GeckoView / Mozilla", "MPL-2.0", "https://www.mozilla.org/MPL/2.0/"),
            library("Material Components for Android", APACHE, "https://github.com/material-components/material-components-android"));
    private static final List<Component> COMMON = List.of(
            library("AndroidX Jetpack", APACHE, "https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt"),
            library("Java-WebSocket", "MIT", "https://github.com/TooTallNate/Java-WebSocket"),
            library("libtorrent4j", "MIT", "https://github.com/aldenml/libtorrent4j/blob/master/LICENSE.md"),
            library("libtorrent", "BSD-3-Clause", "https://www.libtorrent.org/license.html"),
            library("Glide", "BSD and Apache-2.0 notices", "https://github.com/bumptech/glide/blob/master/LICENSE"),
            library("ZXing", APACHE, "https://github.com/zxing/zxing/blob/master/COPYING"));
    private static final List<Component> FONTS = List.of(
            font("Almarai", "almarai_bold"), font("Cairo", "cairo_bold"),
            font("IBM Plex Sans Arabic", "ibm_plex_sans_arabic_semibold"),
            font("Inter", "inter_semibold"), font("Montserrat", "montserrat_semibold"),
            font("Noto Naskh Arabic", "noto_naskh_arabic_bold"),
            font("Noto Sans", "noto_sans_bold"), font("Noto Sans Arabic", "noto_sans_arabic_bold"),
            font("Open Sans", "open_sans_semibold"), font("Roboto", "roboto_bold"),
            font("Tajawal", "tajawal_bold"));

    private ProjectLicenses() {}

    public static void show(Activity activity, boolean television, boolean arabic, int unavailableMessage) {
        LinearLayout content = column(activity, arabic);
        TextView first = null;
        for (var group : List.of(television ? TV : PHONE, COMMON)) {
            for (Component component : group) {
                TextView item = addComponent(activity, content, component, television, arabic, unavailableMessage);
                if (first == null) first = item;
            }
        }
        if (television) {
            TextView heading = text(activity, arabic ? "الخطوط المدمجة" : "Bundled fonts", 18, GOLD);
            heading.setPadding(0, dp(activity, 16), 0, dp(activity, 6));
            content.addView(heading);
            for (Component font : FONTS) addComponent(activity, content, font, true, arabic, unavailableMessage);
        }
        addButton(activity, content, arabic ? "إشعارات المشروع والمصادر" : "Project notices and sources",
                () -> ProjectLinks.open(activity, ProjectLinks.LICENSES, unavailableMessage));
        showDialog(activity, arabic ? "تراخيص المكوّنات" : "Component licenses",
                content, first, television, arabic);
    }

    private static TextView addComponent(Activity activity, LinearLayout content, Component component,
                                         boolean television, boolean arabic, int unavailableMessage) {
        return addButton(activity, content, component.name() + "\n" + component.license(), () -> {
            LinearLayout details = column(activity, arabic);
            details.addView(text(activity, component.license(), 17, GOLD));
            TextView first;
            if (component.asset() == null) {
                first = addButton(activity, details, arabic ? "عرض الترخيص أو المصدر" : "View license or source",
                        () -> ProjectLinks.open(activity, component.url(), unavailableMessage));
            } else {
                TextView notice = text(activity, loadNotice(activity, component.asset(), arabic), 14, Color.WHITE);
                notice.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                notice.setTextDirection(View.TEXT_DIRECTION_LTR);
                notice.setPadding(0, dp(activity, 12), 0, 0);
                details.addView(notice);
                first = null;
            }
            showDialog(activity, component.name(), details, first, television, arabic);
        });
    }

    private static void showDialog(Activity activity, String title, LinearLayout content, View first,
                                   boolean television, boolean arabic) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = column(activity, arabic);
        root.setBackground(background(activity, BACKGROUND, GOLD));
        int padding = dp(activity, 16);
        root.setPadding(padding, padding, padding, padding);
        TextView heading = text(activity, title, 21, GOLD);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(0, 0, 0, dp(activity, 8));
        root.addView(heading);
        ScrollView scroll = new ScrollView(activity);
        scroll.setClipToPadding(true);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        addButton(activity, root, arabic ? "إغلاق" : "Close", dialog::dismiss);
        dialog.setContentView(root);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            var metrics = activity.getResources().getDisplayMetrics();
            int width = (int) (metrics.widthPixels * (television ? .72f : .94f));
            int height = (int) (metrics.heightPixels * .82f);
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(Math.min(width, dp(activity, 680)), height);
        }
        if (television && first != null) first.requestFocus();
        else if (television) {
            scroll.setFocusable(true);
            scroll.requestFocus();
        }
    }

    private static TextView addButton(Context context, LinearLayout parent, String title, Runnable click) {
        TextView button = text(context, title, 15, Color.WHITE);
        int padding = dp(context, 12);
        button.setPaddingRelative(padding, padding, padding, padding);
        button.setMinHeight(dp(context, 48));
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setFocusable(true);
        button.setOnClickListener(view -> click.run());
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, background(context, 0xff383026, GOLD));
        states.addState(new int[]{android.R.attr.state_pressed}, background(context, 0xff383026, GOLD));
        states.addState(new int[]{}, background(context, 0xff242424, 0xff515151));
        button.setBackground(states);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(context, 6);
        parent.addView(button, params);
        return button;
    }

    private static GradientDrawable background(Context context, int color, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, 10));
        drawable.setStroke(dp(context, 1), stroke);
        return drawable;
    }

    private static TextView text(Context context, String value, int size, int color) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setGravity(Gravity.START);
        return text;
    }

    private static LinearLayout column(Context context, boolean arabic) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutDirection(arabic ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        return layout;
    }

    private static String loadNotice(Context context, String asset, boolean arabic) {
        try (var notice = new BufferedReader(new InputStreamReader(context.getAssets().open(asset),
                StandardCharsets.UTF_8))) {
            StringBuilder text = new StringBuilder();
            String line;
            while ((line = notice.readLine()) != null) text.append(line).append('\n');
            return text.toString();
        } catch (IOException unavailable) {
            return arabic ? "تعذّر فتح إشعار الترخيص." : "Could not open the license notice.";
        }
    }

    private static Component library(String name, String license, String url) {
        return new Component(name, license, url, null);
    }

    private static Component font(String name, String assetName) {
        return new Component(name, OFL, null, "fonts/" + assetName + "_OFL.txt");
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
