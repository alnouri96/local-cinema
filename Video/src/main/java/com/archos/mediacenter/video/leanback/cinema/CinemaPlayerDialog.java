package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.archos.mediacenter.video.R;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public final class CinemaPlayerDialog extends Dialog {
    private final Activity activity;
    private final boolean media3;
    private final LinearLayout panel;
    private final LinearLayout rows;
    private final LinearLayout hud;
    private final CinemaSwitchView hudStatus;
    private final TextView hudDetail;
    private final TextView position;
    private final TextView smbMode;
    private TextView audioPriorityDetail;
    private TextView rotationDetail, speedDetail;
    private IntSupplier rotation;
    private Supplier<String> speed;
    private final java.util.EnumMap<CinemaPlaybackOption, LinearLayout> filters =
            new java.util.EnumMap<>(CinemaPlaybackOption.class);
    private boolean exiting;
    private Runnable afterClose;

    public CinemaPlayerDialog(Activity activity) {
        super(activity, R.style.CinemaSubtitleHubTheme);
        this.activity = activity;
        media3 = activity instanceof CinemaHlsActivity;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setTitle(R.string.preferences);
        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(CinemaUi.arabic(activity) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        panel.setBackgroundResource(R.drawable.cinema_subtitle_hub_glass);
        panel.setPadding(dp(8), 0, dp(8), dp(6));
        TextView title = CinemaUi.text(activity, 18, true);
        title.setTextColor(CinemaSettingsStyle.TITLE);
        title.setText(R.string.preferences);
        title.setPaddingRelative(dp(12), dp(10), dp(12), dp(8));
        panel.addView(title);
        ScrollView scroll = new ScrollView(activity);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(10), dp(10), dp(10), dp(10));
        scroll.addView(rows);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        boolean hudOn = PlayerPerformanceHudSettings.enabled(activity);
        hud = TvSettingsRow.add(activity, rows, R.drawable.ic_ui_activity, activity.getString(R.string.perf_title),
                hudSummary(hudOn), hudOn, null, this::toggleHud);
        hudStatus = TvSettingsRow.toggle(hud);
        hudDetail = rowSummary(hud);

        LinearLayout corner = TvSettingsRow.add(activity, rows, R.drawable.ic_ui_picture_in_picture_2,
                activity.getString(R.string.perf_position), PlayerPerformanceHudSettings.positionLabel(activity), null, null,
                () -> PlayerPerformanceHudSettings.choosePosition(activity, this::refreshLabels));
        position = rowSummary(corner);

        smbMode = media3 ? null : addSmbRows();

        refreshLabels();
        FocusGlowHelper.watch(panel);
        setContentView(panel);
        setCanceledOnTouchOutside(true);
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setWindowAnimations(0);
        CinemaPlayerGlass.track(activity, window);
    }

    private TextView addSmbRows() {
        LinearLayout smb = TvSettingsRow.add(activity, rows, R.drawable.ic_ui_folder_lock,
                activity.getString(R.string.cinema_smb_access), SmbSubtitleAccess.label(activity), null, null,
                () -> SmbSubtitleAccess.choose(activity, this::refreshLabels));

        TvSettingsRow.add(activity, rows, R.drawable.ic_ui_refresh_cw,
                activity.getString(R.string.cinema_smb_reset),
                CinemaUi.label(activity, "إعادة محاولة الكتابة على SMB عند حفظ الترجمة التالية",
                        "Retry SMB share write access on the next subtitle save"),
                null, null, () -> {
                    SmbSubtitleAccess.reset(activity);
                    Toast.makeText(activity, CinemaUi.label(activity, "ستُفحص الكتابة على SMB عند الحفظ التالي.",
                            "SMB write access will be checked on the next save."), Toast.LENGTH_SHORT).show();
                });

        return rowSummary(smb);
    }

    private static TextView rowSummary(LinearLayout row) {
        return (TextView) ((LinearLayout) row.getChildAt(1)).getChildAt(1);
    }

    private int dp(int n) { return CinemaUi.dp(activity, n); }

    private String hudSummary(boolean enabled) {
        return enabled
                ? CinemaUi.label(activity, "مفعّل · يعرض الإطارات والبفر والمعالج", "Enabled · Live FPS, buffer & decoder stats")
                : CinemaUi.label(activity, "غير مفعّل", "Not enabled");
    }

    private String filterSummary(CinemaPlaybackOption option, boolean enabled) {
        String state = enabled ? CinemaUi.label(activity, "مفعّل", "Enabled")
                : CinemaUi.label(activity, "غير مفعّل", "Not enabled");
        String desc = option == CinemaPlaybackOption.FAMILY_WATCH
                ? CinemaUi.label(activity, "تخطّي المشاهد المحددة تلقائياً", "Auto-skip marked scenes")
                : CinemaUi.label(activity, "تخطّي المقدمات والفواصل الإعلانية", "Auto-skip intros & ad breaks");
        return state + " · " + desc;
    }

    private void toggleHud() {
        PlayerPerformanceHudSettings.toggle(activity);
        boolean enabled = PlayerPerformanceHudSettings.enabled(activity);
        hudStatus.setChecked(enabled);
        refreshLabels();
    }

    private void refreshLabels() {
        boolean hudOn = PlayerPerformanceHudSettings.enabled(activity);
        hudDetail.setText(CinemaSettingsStyle.summary(hudSummary(hudOn)));
        hudDetail.setVisibility(View.VISIBLE);
        position.setText(CinemaSettingsStyle.summary(PlayerPerformanceHudSettings.positionLabel(activity)));
        if (smbMode != null) smbMode.setText(CinemaSettingsStyle.summary(SmbSubtitleAccess.label(activity)));
        if (audioPriorityDetail != null) {
            audioPriorityDetail.setText(CinemaSettingsStyle.summary(CinemaPreferredAudio.label(activity)));
        }
    }

    public void preferredAudio(Runnable onChanged) {
        LinearLayout row = TvSettingsRow.add(activity, rows, R.drawable.ic_ui_speech,
                activity.getString(R.string.addon_preferred_audio), CinemaPreferredAudio.label(activity), null, null,
                () -> CinemaPreferredAudio.choose(activity, () -> {
                    refreshLabels();
                    CinemaLinkServer.notifyTvSettingsMutated(activity);
                    if (onChanged != null) onChanged.run();
                }));
        audioPriorityDetail = rowSummary(row);
    }

    public void timers(java.util.function.Consumer<CinemaHudTimeout> changed) {
        for (CinemaHudTimeout timeout : CinemaHudTimeout.values()) timeout.addRow(activity, rows, media3, changed);
    }

    void rotation(IntSupplier angle, IntConsumer changed) {
        rotation = angle;
        var row = TvSettingsRow.add(activity, rows, R.drawable.ic_ui_rotate_cw,
                activity.getString(R.string.cinema_rotate_screen), angle.getAsInt() + "°", null, null,
                () -> changed.accept((angle.getAsInt() + 90) % 360));
        rotationDetail = rowSummary(row);
    }

    void playbackSpeed(Supplier<String> value, Runnable choose) {
        speed = value;
        var row = TvSettingsRow.add(activity, rows, R.drawable.ic_ui_gauge,
                activity.getString(R.string.cinema_playback_speed), value.get(), null, null, choose);
        speedDetail = rowSummary(row);
    }

    void refreshPlaybackValues() {
        if (rotationDetail != null) rotationDetail.setText(CinemaSettingsStyle.summary(rotation.getAsInt() + "°"));
        if (speedDetail != null) speedDetail.setText(CinemaSettingsStyle.summary(speed.get()));
    }

    public void refreshFilters() {
        for (var entry : filters.entrySet()) {
            boolean enabled = entry.getKey().enabled(activity);
            TvSettingsRow.toggle(entry.getValue()).setChecked(enabled);
            rowSummary(entry.getValue()).setText(CinemaSettingsStyle.summary(filterSummary(entry.getKey(), enabled)));
        }
    }

    public void playbackFilters(Runnable onChanged) {
        for (CinemaPlaybackOption option : CinemaPlaybackOption.values()) {
            if (!option.available()) continue;
            boolean initial = option.enabled(activity);
            int title = media3 ? switch (option) {
                case FAMILY_WATCH -> R.string.cinema_family_viewing_experimental;
                case SKIP_ADS -> R.string.cinema_skip_ads_experimental;
            } : option.title;
            LinearLayout row = TvSettingsRow.add(activity, rows, option.icon, activity.getString(title),
                    filterSummary(option, initial), initial, null, () -> {
                        option.toggle(activity);
                        refreshFilters();
                        CinemaLinkServer.notifyTvSettingsMutated(activity);
                        if (onChanged != null) onChanged.run();
                    });
            filters.put(option, row);
        }
    }

    public void action(int icon, String label, Runnable action) {
        action(icon, label, null, action);
    }

    public void action(int icon, String label, String detail, Runnable action) {
        TvSettingsRow.add(activity, rows, icon, label, detail, null, null, () -> {
            afterClose = action;
            dismiss();
        });
    }

    @Override protected void onStart() {
        super.onStart();
        View decor = activity.getWindow().getDecorView();
        getWindow().setLayout(Math.min(dp(456), Math.max(1, decor.getWidth() - dp(24))), -2);
        getWindow().setGravity(Gravity.CENTER);
        hud.requestFocus();
        if (PlayerActionButton.motion(activity)) {
            panel.setAlpha(0);
            panel.setScaleX(.96f);
            panel.setScaleY(.96f);
            panel.animate().alpha(1).scaleX(1).scaleY(1).setDuration(180).setInterpolator(PlayerActionButton.EASE).start();
        }
    }

    @Override public void dismiss() {
        if (exiting) return;
        exiting = true;
        if (isShowing() && panel.isAttachedToWindow() && PlayerActionButton.motion(activity)
                && !activity.isFinishing() && !activity.isDestroyed()) {
            panel.animate().alpha(0).scaleX(.96f).scaleY(.96f).setDuration(180)
                    .setInterpolator(PlayerActionButton.EASE).withEndAction(this::finishClose).start();
        } else finishClose();
    }

    private void finishClose() {
        super.dismiss();
        if (afterClose != null && !activity.isFinishing() && !activity.isDestroyed()) afterClose.run();
    }
}
