package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.archos.mediacenter.video.R;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.*;

final class TvAdbSetupDialog {
    private TvAdbSetupDialog() {}

    static void show(Activity a) {
        if (a.isFinishing() || a.isDestroyed()) return;
        Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(arabic(a) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        int padding = dp(a, 16);
        panel.setPadding(padding, padding, padding, padding);
        panel.setBackground(TvSettingsRow.shape(a, CinemaSettingsStyle.CANVAS, CinemaSettingsStyle.EDGE, 1, 14));
        TextView title = text(a, 22, true);
        title.setTextColor(CinemaSettingsStyle.GLOW);
        title.setText(label(a, "تفعيل ADB المحلي", "Local ADB setup"));
        panel.addView(title);
        ScrollView scroll = new ScrollView(a);
        LinearLayout steps = new LinearLayout(a);
        steps.setOrientation(LinearLayout.VERTICAL);
        steps.setPadding(dp(a, 10), dp(a, 10), dp(a, 10), dp(a, 10));
        steps.setClipChildren(false);
        scroll.addView(steps);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(padding, dp(a, 10), padding, dp(a, 10));
        card.setBackground(TvSettingsRow.shape(a, CinemaSettingsStyle.CARD, CinemaSettingsStyle.EDGE, 1, 14));
        steps.addView(card);
        TextView chip = new TextView(a);
        card.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        TextView address = text(a, 16, false);
        address.setTextColor(CinemaSettingsStyle.BODY);
        card.addView(address);
        TextView feedback = text(a, 14, false);
        feedback.setTextColor(CinemaSettingsStyle.MUTED);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(feedback);
        TvSettingsRow.add(a, steps, R.drawable.ic_ui_settings_2,
                label(a, "١ · افتح خيارات المطوّرين", "1 · Open Developer options"),
                label(a, "إذا كانت مخفية، اضغط سبع مرات على رقم الإصدار في «حول التلفاز».",
                        "If hidden, select Build seven times under About on the TV."), null, null, null);
        TvSettingsRow.add(a, steps, R.drawable.ic_ui_usb,
                label(a, "٢ · فعّل تصحيح الأخطاء", "2 · Enable debugging"),
                label(a, "فعّل تصحيح USB، وتصحيح الشبكة إن وُجد. يتطلب الاتصال المحلي إتاحة المنفذ 5555.",
                        "Enable USB debugging and network debugging if offered. This local connection requires port 5555."), null, null, null);
        TvSettingsRow.add(a, steps, R.drawable.ic_ui_key_round,
                label(a, "٣ · وافق على جهازك", "3 · Authorize this device"),
                label(a, "اختر إعادة الفحص ثم وافق على طلب تصحيح الأخطاء على التلفاز لربط الريموت واستعادة صلاحياته.",
                        "Select Recheck and connect, then approve the debugging prompt on the TV to link the remote and restore its permissions."), null, null, null);
        LinearLayout actions = new LinearLayout(a);
        actions.setClipChildren(false);
        actions.setClipToPadding(false);
        actions.setPadding(dp(a, 10), dp(a, 10), dp(a, 10), dp(a, 10));
        panel.addView(actions);
        TextView developer = button(a, actions, label(a, "فتح خيارات المطوّرين", "Developer options"));
        developer.setOnClickListener(v -> {
            try {
                a.startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
            } catch (ActivityNotFoundException | SecurityException e) {
                try {
                    a.startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (ActivityNotFoundException | SecurityException missing) {
                    feedback.setText(label(a, "افتح إعدادات التلفاز من الريموت ثم خيارات المطوّرين.",
                            "Use the TV remote to open Settings, then Developer options."));
                }
            }
        });
        TextView retry = button(a, actions, label(a, "إعادة الفحص والاتصال", "Recheck and connect"));
        TextView close = button(a, actions, label(a, "إغلاق", "Close"));
        close.setOnClickListener(v -> dialog.dismiss());
        Handler main = new Handler(Looper.getMainLooper());
        Runnable refresh = new Runnable() {
            Boolean previous;
            @Override public void run() {
                if (!dialog.isShowing()) return;
                boolean ready = TvLocalAdbBridge.isReady();
                if (previous == null || previous != ready) {
                    chip.setTextColor(ready ? CinemaSettingsStyle.GLOW : CinemaSettingsStyle.CORAL);
                    chip.setText(ready ? label(a, "ADB متصل وجاهز", "ADB connected and ready")
                            : label(a, "ADB غير مفعّل", "ADB not connected"));
                    previous = ready;
                }
                String ip = NetworkUtils.getLocalIpv4Address(a);
                address.setText(CinemaSettingsStyle.summary(label(a, "الاتصال المحلي", "Local endpoint") + "   \u2066127.0.0.1:5555\u2069\n"
                        + label(a, "عنوان الشبكة المحلية", "LAN IP") + "   " + (ip == null || ip.isEmpty()
                        ? label(a, "غير متاح", "Unavailable") : "\u2066" + ip + "\u2069")));
                main.postDelayed(this, 2000);
            }
        };
        retry.setOnClickListener(v -> {
            retry.setEnabled(false);
            feedback.setText(label(a, "جارٍ الاتصال…", "Connecting…"));
            TvRemotePermissionKeeper.connectLocalAdb(a, () -> {
                if (!dialog.isShowing()) return;
                retry.setEnabled(true);
                feedback.setText(CinemaSettingsStyle.summary(TvLocalAdbBridge.isReady() ? "" : label(a, "تعذّر الاتصال. راجع الخطوتين ٢ و٣ ثم أعد الفحص.",
                        "Could not connect. Check steps 2 and 3 and try again.")));
                main.removeCallbacks(refresh);
                refresh.run();
            });
        });
        FocusGlowHelper.watch(panel);
        dialog.setContentView(panel);
        dialog.setOnDismissListener(d -> main.removeCallbacks(refresh));
        dialog.show();
        Window window = dialog.getWindow();
        var metrics = a.getResources().getDisplayMetrics();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setLayout(Math.min(dp(a, 820), Math.round(metrics.widthPixels * .92f)), Math.round(metrics.heightPixels * .89f));
        refresh.run();
        developer.requestFocus();
    }

    private static TextView button(Activity a, LinearLayout actions, String caption) {
        TextView view = text(a, 15, true);
        view.setTextColor(CinemaSettingsStyle.TITLE);
        view.setText(caption);
        view.setId(View.generateViewId());
        view.setGravity(Gravity.CENTER);
        view.setFocusable(true);
        view.setMinimumHeight(dp(a, 48));
        view.setPadding(dp(a, 6), dp(a, 6), dp(a, 6), dp(a, 6));
        view.setBackground(TvSettingsRow.focusBackground(a));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (actions.getChildCount() > 0) lp.setMarginStart(dp(a, 10));
        actions.addView(view, lp);
        return view;
    }
}
