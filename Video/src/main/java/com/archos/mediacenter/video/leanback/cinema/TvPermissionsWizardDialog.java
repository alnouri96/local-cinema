package com.archos.mediacenter.video.leanback.cinema;

import android.Manifest;
import com.archos.mediacenter.video.R;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.dp;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.label;

/**
 * First-launch & Settings-accessible Dark + Gold Permissions Wizard for Local Cinema TV.
 * Explains every permission clearly, displays live granted/missing status on return from system settings,
 * and allows 1-click activation, Skip, or Continue.
 */
public final class TvPermissionsWizardDialog {
    public static final String PREF_SHOWN = "tv_permissions_wizard_shown_v1";
    private static final int REQ_STORAGE = 7101;
    private static final int REQ_LOCATION = 7102;
    private static WeakReference<Dialog> activeDialog = new WeakReference<>(null);

    private TvPermissionsWizardDialog() {}

    public static void maybeShowFirstLaunch(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        if (prefs.getBoolean(PREF_SHOWN, false)) return;
        show(activity);
    }

    public static void show(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Dialog existing = activeDialog.get();
        if (existing != null && existing.isShowing()) return;

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        List<Runnable> refreshers = new ArrayList<>();

        Dialog dlg = new Dialog(activity) {
            @Override
            public void onWindowFocusChanged(boolean hasFocus) {
                super.onWindowFocusChanged(hasFocus);
                if (hasFocus) {
                    for (Runnable r : refreshers) r.run();
                }
            }
        };
        activeDialog = new WeakReference<>(dlg);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(true);

        boolean rtl = CinemaUi.arabic(activity);

        LinearLayout outer = new LinearLayout(activity);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(activity, 24), dp(activity, 20), dp(activity, 24), dp(activity, 20));
        outer.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(CinemaSettingsStyle.CANVAS);
        rootBg.setStroke(dp(activity, 1), CinemaSettingsStyle.EDGE);
        rootBg.setCornerRadius(dp(activity, 16));
        outer.setBackground(rootBg);
        FocusGlowHelper.watch(outer);

        // Header
        TextView titleTv = new TextView(activity);
        titleTv.setText(label(activity,
                "إعداد الصلاحيات والخدمات (لأفضل تجربة مشاهدة واتصال)",
                "Permissions & Services Setup"));
        titleTv.setTextColor(CinemaSettingsStyle.GLOW);
        titleTv.setTextSize(22);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        outer.addView(titleTv);

        TextView subtitleTv = new TextView(activity);
        subtitleTv.setText(label(activity,
                "فعّل الصلاحيات التالية ليتمكن التطبيق من قراءة أفلامك، منع إغلاق النظام للاتصال، وتفعيل الريموت الكامل من الهاتف.",
                "Grant the permissions below so Local Cinema can read local drives, keep Phone Link awake, and enable full phone remote control."));
        subtitleTv.setTextColor(CinemaSettingsStyle.BODY);
        subtitleTv.setTextSize(14);
        subtitleTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        subtitleTv.setPadding(0, dp(activity, 6), 0, dp(activity, 14));
        outer.addView(subtitleTv);

        ScrollView scroll = new ScrollView(activity);
        scroll.setScrollbarFadingEnabled(false);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        list.setPadding(dp(activity, 10), dp(activity, 10), dp(activity, 10), dp(activity, 10));
        scroll.addView(list, new ViewGroup.LayoutParams(-1, -2));

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        scrollLp.bottomMargin = dp(activity, 14);
        outer.addView(scroll, scrollLp);

        // 1. Storage / Media Read Access
        View firstAction = addPermissionCard(activity, list, refreshers, R.drawable.ic_ui_hard_drive,
                label(activity, "الوصول إلى الملفات والتخزين", "Storage & Media Files Access"),
                label(activity,
                        "لقراءة الأفلام والمسلسلات والترجمات المحفوظة على ذاكرة الشاشة الداخلية أو الفلاشة والهارد الخارجي.",
                        "To read movies, TV series, and subtitles stored on TV storage, USB flash drives, or external disks."),
                () -> hasStoragePermission(activity),
                () -> requestStoragePermission(activity));

        // 2. Manage & Delete Files (All Files Access / MANAGE_EXTERNAL_STORAGE)
        addPermissionCard(activity, list, refreshers, R.drawable.ic_ui_files,
                label(activity, "صلاحية إدارة وحذف الملفات", "Manage & Delete Files (All Files Access)"),
                label(activity,
                        "لمنح مستعرض الملفات صلاحية حذف ونقل ونسخ الملفات والمجلدات على ذاكرة الشاشة والتخزين الخارجي.",
                        "Allows File Browser to delete, move, and copy files and folders on TV storage and external drives."),
                () -> hasManageAllFilesPermission(activity),
                () -> requestManageAllFilesPermission(activity, () -> {
                    for (Runnable r : refreshers) r.run();
                }));

        LinearLayout smb = TvSettingsRow.add(activity, list, R.drawable.ic_ui_folder_lock,
                activity.getString(R.string.cinema_smb_access), SmbSubtitleAccess.label(activity), null, null,
                () -> SmbSubtitleAccess.choose(activity, () -> refreshers.forEach(Runnable::run)));
        TextView smbMode = (TextView) ((LinearLayout) smb.getChildAt(1)).getChildAt(1);
        refreshers.add(() -> smbMode.setText(CinemaSettingsStyle.summary(SmbSubtitleAccess.label(activity))));
        TvSettingsRow.add(activity, list, R.drawable.ic_ui_refresh_cw, activity.getString(R.string.cinema_smb_reset),
                label(activity, "إعادة محاولة الكتابة عند حفظ الترجمة التالية", "Retry share access on the next subtitle save"),
                null, null, () -> {
                    SmbSubtitleAccess.reset(activity);
                    android.widget.Toast.makeText(activity, label(activity, "ستُفحص الكتابة عند الحفظ التالي.",
                            "Write access will be checked on the next save."), android.widget.Toast.LENGTH_SHORT).show();
                });

        // 2. Battery Optimization Exemption
        addPermissionCard(activity, list, refreshers, R.drawable.ic_ui_battery_charging,
                label(activity, "استثناء توفير الطاقة ومنع السكون", "Battery Optimization Exemption"),
                label(activity,
                        "لمنع نظام التلفاز من إغلاق الاتصال في الخلفية والحفاظ على سرعة اتصال الهاتف والمزامنة التلقائية.",
                        "Prevents the TV OS from killing background processes so Phone Link and automatic sync stay fast."),
                () -> isIgnoringBatteryOptimizations(activity),
                () -> requestBatteryExemption(activity));

        // 3. Location Permission for Live Weather
        addPermissionCard(activity, list, refreshers, R.drawable.ic_ui_map_pin,
                label(activity, "صلاحية الموقع للطقس الحي", "Location Permission for Live Weather"),
                label(activity,
                        "لجلب درجة الحرارة وحالة الطقس الحقيقية لموقعك الحالي بدقة في الساعة التفاعلية بالصفحة الرئيسية.",
                        "Lets the interactive Home clock display real local temperature and weather conditions for your current location."),
                () -> hasLocationPermission(activity),
                () -> requestLocationPermission(activity));

        // 4. Accessibility Service for Phone Remote
        addPermissionCard(activity, list, refreshers, R.drawable.ic_ui_accessibility,
                label(activity, "خدمة إمكانية الوصول لريموت الهاتف", "Phone Remote Accessibility Service"),
                label(activity,
                        "لتمكين التحكم الكامل بالريموت والماوس الهوائي ولوحة المفاتيح من هاتفك داخل جميع تطبيقات الشاشة.",
                        "Enables full remote navigation, air mouse, and keyboard input from your phone across all TV apps."),
                TvRemoteAccessibilityService::available,
                () -> safeStartActivity(activity, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));

        addPermissionCard(activity, list, refreshers, R.drawable.ic_ui_keyboard,
                activity.getString(R.string.cinema_enable_remote_keyboard_bridge),
                label(activity, "السماح بخدمة لوحة المفاتيح لإدخال النص من الهاتف.",
                        "Allow the TV input method to receive text from the phone."),
                () -> {
                    var manager = activity.getSystemService(android.view.inputmethod.InputMethodManager.class);
                    return manager != null && manager.getEnabledInputMethodList().stream()
                            .anyMatch(ime -> activity.getPackageName().equals(ime.getPackageName()));
                },
                () -> safeStartActivity(activity, new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));

        // 5. Local ADB Bridge (Hybrid Engine & Post-Update Persistence)
        addPermissionCard(activity, list, refreshers, R.drawable.ic_ui_square_terminal,
                label(activity, "تفعيل ADB المحلي (127.0.0.1:5555)", "Local ADB Bridge (127.0.0.1:5555)"),
                label(activity,
                        "للتحكم الكامل بالنظام والتطبيقات الخارجية مثل SmartTube واللانشر، وضمان بقاء الصلاحيات مفعّلة تلقائياً بعد تثبيت التحديثات.",
                        "Enables full control in external apps like SmartTube and custom launchers, and keeps remote permissions active across updates."),
                TvLocalAdbBridge::isReady,
                () -> TvAdbSetupDialog.show(activity));

        // 4. TCL Safety Guard (auto-shown on TCL TVs)
        if (hasPackage(activity, "com.tcl.guard")) {
            TvSettingsRow.add(activity, list, R.drawable.ic_ui_shield,
                    label(activity, "حماية التشغيل لشاشات TCL (com.tcl.guard)", "TCL TV Background Guard (com.tcl.guard)"),
                    label(activity,
                            "لإيقاف الإدارة التلقائية وتفعيل البدء التلقائي والترابطي في حارس الأمان حتى لا ينقطع الاتصال عند السكون.",
                            "Disable auto-management and allow Auto Launch & Associated Startup in TCL Guard so connection never drops on sleep."),
                    null, null,
                    () -> {
                        openTclGuard(activity);
                        for (Runnable r : refreshers) r.run();
                    });
        }

        TvSettingsRow.add(activity, list, R.drawable.ic_ui_power,
                label(activity, "إعدادات التشغيل التلقائي الخاصة بالتلفاز", "TV-specific autostart settings"),
                label(activity, "راجع حماية التشغيل في إعدادات التطبيق على جهازك.", "Review background protection in the TV’s app settings."),
                null, null, () -> openAppDetails(activity));

        // Bottom actions: Skip & Continue
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setClipChildren(false);
        actions.setClipToPadding(false);
        actions.setPadding(dp(activity, 10), dp(activity, 10), dp(activity, 10), dp(activity, 10));

        TextView skipBtn = buildDialogButton(activity, label(activity, "تخطي", "Skip"), false, () -> {
            prefs.edit().putBoolean(PREF_SHOWN, true).apply();
            dlg.dismiss();
        });
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(-2, -2);
        skLp.setMarginEnd(dp(activity, 10));
        actions.addView(skipBtn, skLp);

        TextView doneBtn = buildDialogButton(activity, label(activity, "متابعة / تم", "Continue"), true, () -> {
            prefs.edit().putBoolean(PREF_SHOWN, true).apply();
            dlg.dismiss();
        });
        actions.addView(doneBtn, new LinearLayout.LayoutParams(-2, -2));

        outer.addView(actions);

        dlg.setContentView(outer);
        dlg.setOnDismissListener(d -> prefs.edit().putBoolean(PREF_SHOWN, true).apply());
        for (Runnable r : refreshers) r.run();
        dlg.show();
        Window window = dlg.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            var metrics = activity.getResources().getDisplayMetrics();
            window.setLayout(Math.round(metrics.widthPixels * .78f), Math.round(metrics.heightPixels * .84f));
        }
        scroll.scrollTo(0, 0);
        firstAction.requestFocus();
        scroll.post(() -> {
            if (firstAction.hasFocus()) scroll.scrollTo(0, 0);
        });
    }

    private static View addPermissionCard(Activity a, LinearLayout list, List<Runnable> refreshers, int icon,
                                          String title, String detail, java.util.function.BooleanSupplier granted,
                                          Runnable action) {
        LinearLayout row = TvSettingsRow.add(a, list, icon, title, detail, false, null, action);
        CinemaSwitchView indicator = TvSettingsRow.toggle(row);
        TextView summary = (TextView) ((LinearLayout) row.getChildAt(1)).getChildAt(1);
        refreshers.add(() -> {
            boolean ok = granted.getAsBoolean();
            boolean service = icon == R.drawable.ic_ui_square_terminal || icon == R.drawable.ic_ui_accessibility || icon == R.drawable.ic_ui_keyboard;
            String caption = ok ? (service ? label(a, "مفعّل", "Enabled") : label(a, "ممنوحة", "Granted"))
                    : label(a, "تفعيل الآن", "Enable now");
            indicator.setChecked(ok);
            int statusColor = ok ? CinemaSettingsStyle.EMERALD : CinemaSettingsStyle.CORAL;
            summary.setText(new SpannableStringBuilder(CinemaSettingsStyle.summary(detail)).append(" · ")
                    .append(caption, new ForegroundColorSpan(statusColor), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE));
            CinemaSettingsStyle.badge((android.widget.ImageView) row.getChildAt(0), statusColor);
        });
        return row;
    }

    private static TextView buildDialogButton(Activity a, String text, boolean primary, Runnable click) {
        TextView button = CinemaUi.text(a, 16, primary);
        button.setTextColor(primary ? CinemaSettingsStyle.GLOW : CinemaSettingsStyle.TITLE);
        button.setText(text);
        button.setFocusable(true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(a, 18), dp(a, 10), dp(a, 18), dp(a, 10));
        button.setBackground(TvSettingsRow.focusBackground(a));
        button.setOnClickListener(v -> click.run());
        return button;
    }

    public static boolean hasManageAllFilesPermission(Context c) {
        if (c == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return ContextCompat.checkSelfPermission(c, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static void requestManageAllFilesPermission(Activity activity, Runnable onRefreshed) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!hasManageAllFilesPermission(activity)
                    && (TvLocalAdbBridge.isReady() || TvLocalAdbBridge.isEnabled(activity))) {
                TvLocalAdbBridge.grantManageExternalStorageAsync(activity, granted -> activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (Boolean.TRUE.equals(granted) || hasManageAllFilesPermission(activity)) {
                        android.widget.Toast.makeText(activity,
                                label(activity, "تم تفعيل صلاحية إدارة وحذف الملفات بنجاح ✓",
                                        "All Files Access enabled ✓"),
                                android.widget.Toast.LENGTH_SHORT).show();
                        if (onRefreshed != null) onRefreshed.run();
                    } else {
                        openAllFilesAccessSettings(activity);
                    }
                }));
                return;
            }
            openAllFilesAccessSettings(activity);
            return;
        }
        try {
            if (!hasManageAllFilesPermission(activity)) {
                ActivityCompat.requestPermissions(activity,
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE},
                        REQ_STORAGE);
                return;
            }
        } catch (Exception ignored) {}
        openAppDetails(activity);
    }

    private static void openAllFilesAccessSettings(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent appSpecific = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + activity.getPackageName()));
            if (safeStartActivity(activity, appSpecific)) return;

            Intent allApps = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
            if (safeStartActivity(activity, allApps)) return;
        }
        android.widget.Toast.makeText(activity,
                label(activity,
                        "افتح الأذونات ثم الملفات والوسائط واختر السماح بالإدارة طوال الوقت.",
                        "Open Permissions -> Files and media -> Allow management of all files."),
                android.widget.Toast.LENGTH_LONG).show();
        openAppDetails(activity);
    }

    private static boolean hasStoragePermission(Context c) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            return true;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(c, Manifest.permission.READ_MEDIA_VIDEO)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return ContextCompat.checkSelfPermission(c, Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static void requestStoragePermission(Activity activity) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActivityCompat.requestPermissions(activity,
                        new String[]{Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES},
                        REQ_STORAGE);
                return;
            }
            if (!hasStoragePermission(activity)) {
                ActivityCompat.requestPermissions(activity,
                        new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE},
                        REQ_STORAGE);
                return;
            }
        } catch (Exception ignored) {}
        openAppDetails(activity);
    }

    private static boolean hasLocationPermission(Context c) {
        return ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static void requestLocationPermission(Activity activity) {
        try {
            if (!hasLocationPermission(activity)) {
                ActivityCompat.requestPermissions(activity,
                        new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION},
                        REQ_LOCATION);
                return;
            }
        } catch (Exception ignored) {}
        openAppDetails(activity);
    }

    private static boolean isIgnoringBatteryOptimizations(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    private static void requestBatteryExemption(Activity activity) {
        try {
            Intent direct = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + activity.getPackageName()));
            if (direct.resolveActivity(activity.getPackageManager()) != null) {
                activity.startActivity(direct);
                return;
            }
        } catch (Exception ignored) {}
        if (!safeStartActivity(activity, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
            openAppDetails(activity);
        }
    }

    private static void openTclGuard(Activity activity) {
        try {
            var pm = activity.getPackageManager();
            Intent intent = pm.getLeanbackLaunchIntentForPackage("com.tcl.guard");
            if (intent == null) intent = pm.getLaunchIntentForPackage("com.tcl.guard");
            if (intent != null) {
                activity.startActivity(intent);
                return;
            }
        } catch (Exception ignored) {}
        safeStartActivity(activity, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:com.tcl.guard")));
    }

    private static void openAppDetails(Activity activity) {
        safeStartActivity(activity, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + activity.getPackageName())));
    }

    private static boolean safeStartActivity(Activity activity, Intent intent) {
        try {
            activity.startActivity(intent);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean hasPackage(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException ignored) {
            return false;
        }
    }
}
