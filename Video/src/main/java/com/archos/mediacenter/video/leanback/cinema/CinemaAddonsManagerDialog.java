package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Handler;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;
import com.meedx.providers.StremioAddons;

import java.util.List;
import java.util.concurrent.ExecutorService;

final class CinemaAddonsManagerDialog {
    private final Activity host;
    private final ExecutorService io;
    private final Handler main;
    private final Runnable onClosed;
    private LinearLayout rows;
    private TextView count;
    private TextView installedButton;

    CinemaAddonsManagerDialog(Activity host, ExecutorService io, Handler main, Runnable onClosed) {
        this.host = host;
        this.io = io;
        this.main = main;
        this.onClosed = onClosed;
    }

    /** Opens the Global Add-ons Settings dialog (intended for Add-ons Hub & System Settings only). */
    void show() {
        rows = column();
        refreshMain();
        var dialog = sheet(R.string.addon_manage, rows).create();
        showSheet(dialog, rows);
    }

    /** Opens a dedicated settings dialog for ONE specific add-on (used inside individual add-on pages & Hub context menu). */
    void showAddon(StremioAddons.Addon addon) {
        showAddonOnly(addon, null);
    }

    void showAddonOnly(StremioAddons.Addon addon, Runnable onReloadCatalog) {
        if (addon == null) return;
        manageAddon(addon, () -> {
            if (onReloadCatalog != null) onReloadCatalog.run();
        }, onReloadCatalog);
    }

    private void refreshMain() {
        rows.removeAllViews();
        count = CinemaUi.text(host, 15, true);
        count.setTextColor(CinemaTokens.GOLD);
        count.setPaddingRelative(dp(4), 0, dp(4), dp(4));
        rows.addView(count);

        var historyRow = toggleRow(rows,
                host.getString(R.string.addon_continue_watching),
                host.getString(CinemaWatchStore.includeAddonContinue(host)
                        ? R.string.addon_enabled_label : R.string.addon_disabled_label),
                CinemaWatchStore.includeAddonContinue(host),
                (row, enabled) -> {
                    CinemaWatchStore.setIncludeAddonContinue(host, enabled);
                    row.setSubtitle(host.getString(enabled
                            ? R.string.addon_enabled_label : R.string.addon_disabled_label));
                    notifyChange();
                });
        historyRow.view.setMinimumHeight(dp(64));

        rows.addView(sectionLabel(CinemaUi.label(host, "الإضافات والمصادر", "Add-ons & Sources")));
        installedButton = card(R.drawable.ic_ui_blocks, installedSummaryTitle(),
                host.getString(R.string.addon_manage_installed_hint), this::openInstalledManager);
        rows.addView(installedButton);
        rows.addView(card(R.drawable.ic_ui_link, host.getString(R.string.addon_add_manifest), "", this::paste));
        rows.addView(card(R.drawable.ic_ui_star, host.getString(R.string.addon_recommended),
                host.getString(R.string.addon_recommended_hint), this::chooseRecommended));

        rows.addView(sectionLabel(CinemaUi.label(host, "المزامنة والفحص", "Sync & Diagnostics")));
        rows.addView(card(R.drawable.ic_ui_refresh_ccw, host.getString(R.string.addon_sync_now), "", () -> Toast.makeText(host,
                CinemaLinkServer.requestAddonSync() ? R.string.addon_sync_requested : R.string.addon_pair_phone,
                Toast.LENGTH_SHORT).show()));
        rows.addView(card(R.drawable.ic_ui_activity, host.getString(R.string.addon_connection_test), "", this::diagnose));
        updateCount();
    }

    private String installedSummaryTitle() {
        var list = installed();
        return host.getString(R.string.addon_manage_installed_count, list.size());
    }

    private List<StremioAddons.Addon> installed() {
        return StremioAddons.list(host);
    }

    private void updateCount() {
        var list = installed();
        long active = list.stream().filter(addon -> addon.enabled).count();
        if (count != null) {
            count.setText(host.getString(R.string.addon_active_count, active) + " / " + list.size());
        }
        if (installedButton != null) {
            installedButton.setText(installedSummaryTitle() + "\n" + host.getString(R.string.addon_manage_installed_hint));
        }
    }

    private void openInstalledManager() {
        var list = installed();
        if (list.isEmpty()) {
            toast(R.string.addon_empty);
            return;
        }
        boolean rtl = CinemaUi.arabic(host);
        var content = column();
        var hint = CinemaUi.text(host, 13, false);
        hint.setTextColor(0xffb8b8c2);
        hint.setPaddingRelative(dp(4), 0, dp(4), dp(6));
        hint.setText(CinemaUi.label(host,
                "اضغط OK لتفعيل أو تعطيل الإضافة فوراً · انتقل إلى ⚙ (أو اضغط مطوّلاً) لتعديل الرابط أو الفحص أو الحذف",
                "Press OK to toggle immediately · Move to ⚙ (or long-press) to edit Manifest, test, or remove"));
        content.addView(hint);

        Runnable[] populate = new Runnable[1];
        populate[0] = () -> {
            while (content.getChildCount() > 1) content.removeViewAt(1);
            var current = installed();
            for (var addon : current) {
                content.addView(createUnifiedAddonRow(addon, rtl, () -> {
                    populate[0].run();
                    updateCount();
                }), cardSize());
            }
        };
        populate[0].run();
        var dialog = sheet(R.string.addon_installed_settings, content)
                .create();
        showSheet(dialog, content);
    }

    private LinearLayout createUnifiedAddonRow(StremioAddons.Addon addon, boolean rtl, Runnable onStructureChanged) {
        var wrapper = new LinearLayout(host);
        wrapper.setOrientation(LinearLayout.HORIZONTAL);
        wrapper.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        wrapper.setGravity(Gravity.CENTER_VERTICAL);
        wrapper.setClipChildren(false);
        wrapper.setClipToPadding(false);

        final boolean[] enabledState = {addon.enabled};
        String typeLabel = addonCapabilityLabel(addon);
        boolean offline = StremioAddons.connectionIssue(addon);

        var mainCard = new LinearLayout(host);
        mainCard.setId(View.generateViewId());
        mainCard.setOrientation(LinearLayout.HORIZONTAL);
        mainCard.setGravity(Gravity.CENTER_VERTICAL);
        mainCard.setMinimumHeight(dp(68));
        mainCard.setPaddingRelative(dp(12), dp(10), dp(14), dp(10));
        mainCard.setFocusable(true);
        mainCard.setClickable(true);
        mainCard.setLongClickable(true);
        mainCard.setClipChildren(false);
        mainCard.setClipToPadding(false);

        mainCard.setBackground(TvSettingsRow.focusBackground(host));

        var logoBadge = CinemaAddonTilePresenter.createLogoBadge(
                host, addon, R.drawable.ic_ui_puzzle, 46, io, main);
        var logoLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        logoLp.setMarginEnd(dp(14));
        mainCard.addView(logoBadge, logoLp);

        var textCol = new LinearLayout(host);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(Gravity.CENTER_VERTICAL);

        var titleView = CinemaUi.text(host, 16, true);
        titleView.setText(addon.name);
        titleView.setTextColor(Color.WHITE);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleView, new LinearLayout.LayoutParams(-1, -2));

        var subView = CinemaUi.text(host, 13, false);
        subView.setTextColor(offline ? 0xfff59e0b : 0xffb8b8c2);
        subView.setSingleLine(true);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        String subBase = offline ? (host.getString(R.string.addon_unavailable) + " · " + typeLabel) : typeLabel;
        subView.setText(CinemaSettingsStyle.summary(subBase));
        var subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(2);
        textCol.addView(subView, subLp);
        mainCard.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        var statusPill = new CinemaSwitchView(host);
        var pillLp = new LinearLayout.LayoutParams(-2, -2);
        pillLp.setMarginStart(dp(10));
        mainCard.addView(statusPill, pillLp);

        Runnable updateStatusVisuals = () -> {
            boolean on = enabledState[0];
            statusPill.setChecked(on);
            logoBadge.setAlpha(on ? 1f : 0.55f);
            titleView.setTextColor(mainCard.hasFocus() ? 0xffffe394 : (on ? Color.WHITE : 0xffb8b8c2));
        };
        updateStatusVisuals.run();

        mainCard.setOnFocusChangeListener((v, focused) -> {
            titleView.setTextColor(focused ? 0xffffe394 : (enabledState[0] ? Color.WHITE : 0xffb8b8c2));
        });

        Runnable openActions = () -> manageAddon(addon, onStructureChanged, null);

        mainCard.setOnClickListener(v -> {
            enabledState[0] = !enabledState[0];
            StremioAddons.setEnabled(host, addon.manifestUrl, enabledState[0]);
            CinemaLinkServer.sendAddonEnabled(addon.manifestUrl, enabledState[0]);
            updateStatusVisuals.run();
            notifyChange();
        });
        mainCard.setOnLongClickListener(v -> {
            openActions.run();
            return true;
        });

        var gearBtn = new ImageView(host);
        gearBtn.setId(View.generateViewId());
        gearBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        gearBtn.setPadding(dp(13), dp(13), dp(13), dp(13));
        gearBtn.setFocusable(true);
        gearBtn.setClickable(true);
        gearBtn.setContentDescription(CinemaUi.label(host, "إعدادات الإضافة: ", "Add-on options: ") + addon.name);
        var gearIcon = androidx.core.content.ContextCompat.getDrawable(host, R.drawable.ic_ui_settings);
        if (gearIcon != null) {
            gearIcon = gearIcon.mutate();
            gearIcon.setTint(0xffe5a93b);
            gearBtn.setImageDrawable(gearIcon);
        }
        gearBtn.setBackground(TvSettingsRow.focusBackground(host, 12));
        gearBtn.setOnFocusChangeListener((v, focused) -> {
            if (gearBtn.getDrawable() != null) {
                gearBtn.getDrawable().setTint(focused ? CinemaSettingsStyle.GLINT : CinemaSettingsStyle.GLOW);
            }
        });
        gearBtn.setOnClickListener(v -> openActions.run());

        // Smooth horizontal D-pad pairing between main toggle row and gear options button
        if (rtl) {
            mainCard.setNextFocusLeftId(gearBtn.getId());
            gearBtn.setNextFocusRightId(mainCard.getId());
        } else {
            mainCard.setNextFocusRightId(gearBtn.getId());
            gearBtn.setNextFocusLeftId(mainCard.getId());
        }
        mainCard.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN
                    && keyCode == android.view.KeyEvent.KEYCODE_MENU) {
                openActions.run();
                return true;
            }
            return false;
        });

        wrapper.addView(mainCard, new LinearLayout.LayoutParams(0, -2, 1f));
        var gearLp = new LinearLayout.LayoutParams(dp(54), dp(54));
        gearLp.setMarginStart(dp(8));
        wrapper.addView(gearBtn, gearLp);
        return wrapper;
    }

    private void notifyChange() {
        if (!host.isDestroyed() && !host.isFinishing()) {
            updateCount();
            broadcastAddonsChanged();
            if (onClosed != null) onClosed.run();
        }
    }

    private void broadcastAddonsChanged() {
        try {
            host.sendBroadcast(new Intent(CinemaLinkServer.ACTION_ADDONS_CHANGED)
                    .setPackage(host.getPackageName()));
        } catch (Exception ignored) {}
    }

    private String addonCapabilityLabel(StremioAddons.Addon addon) {
        if (StremioAddons.isLiveChannelAddon(addon)) {
            return CinemaUi.label(host, "قنوات وبث مباشر", "Live TV & Channels");
        }
        if (StremioAddons.subtitleOnly(addon)) {
            return CinemaUi.label(host, "ترجمات", "Subtitles");
        }
        boolean cat = StremioAddons.mayCatalog(addon);
        boolean str = StremioAddons.mayStream(addon);
        if (cat && str) return CinemaUi.label(host, "كتالوج ومصادر بث", "Catalog & Streams");
        if (cat) return CinemaUi.label(host, "كتالوج محتوى", "Content Catalog");
        if (str) return CinemaUi.label(host, "مصادر بث وتورنت", "Streams & Torrents");
        return CinemaUi.label(host, "إضافة خارجية", "External Add-on");
    }

    private void manageAddon(StremioAddons.Addon addon, Runnable refresh, Runnable onReloadCatalog) {
        var latest = installed().stream()
                .filter(a -> a.manifestUrl.equals(addon.manifestUrl))
                .findFirst().orElse(addon);
        var content = column();
        var headerRow = new LinearLayout(host);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPaddingRelative(dp(4), 0, dp(4), dp(8));
        var logoBadge = CinemaAddonTilePresenter.createLogoBadge(
                host, latest, R.drawable.ic_ui_puzzle, 44, io, main);
        var logoLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        logoLp.setMarginEnd(dp(12));
        headerRow.addView(logoBadge, logoLp);

        var info = CinemaUi.text(host, 13, false);
        info.setTextColor(0xffc9beaa);
        info.setMaxLines(3);
        info.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        info.setText(addonCapabilityLabel(latest) + "\n" + latest.manifestUrl);
        headerRow.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
        content.addView(headerRow);

        var dialog = sheet(R.string.addon_single_settings_title, content).setTitle(latest.name).create();
        var needsRefresh = new boolean[1];
        dialog.setOnDismissListener(d -> {
            if (needsRefresh[0] && refresh != null) refresh.run();
        });

        toggleRow(content,
                host.getString(R.string.addon_enable_toggle_title),
                host.getString(latest.enabled ? R.string.addon_enabled_label : R.string.addon_disabled_label),
                latest.enabled,
                (row, value) -> {
                    StremioAddons.setEnabled(host, latest.manifestUrl, value);
                    CinemaLinkServer.sendAddonEnabled(latest.manifestUrl, value);
                    row.setSubtitle(host.getString(value ? R.string.addon_enabled_label : R.string.addon_disabled_label));
                    needsRefresh[0] = true;
                    notifyChange();
                });

        if (onReloadCatalog != null) {
            content.addView(card(R.drawable.ic_ui_gauge,
                    host.getString(R.string.addon_reload_this),
                    host.getString(R.string.addon_reload_this_hint),
                    () -> {
                        dialog.dismiss();
                        onReloadCatalog.run();
                    }));
        }

        content.addView(card(R.drawable.ic_ui_file_code, host.getString(R.string.addon_edit_manifest),
                host.getString(R.string.addon_edit_manifest_hint),
                () -> editManifest(addon, () -> {
                    needsRefresh[0] = true;
                    dialog.dismiss();
                })));

        content.addView(card(R.drawable.ic_ui_wifi, host.getString(R.string.addon_test_this_connection),
                host.getString(R.string.addon_test_this_connection_hint),
                () -> CinemaAddonPicker.load(host, io, main, R.string.addon_connection_testing,
                        () -> StremioAddons.probeAddons(List.of(addon)), timings -> {
                            if (timings == null || timings.isEmpty()) return;
                            var item = timings.get(0);
                            String msg = host.getString(
                                    item.ok() ? R.string.addon_connection_ok : R.string.addon_connection_failed,
                                    item.name(), item.millis());
                            CinemaUi.settingsDialog(host)
                                    .setTitle(R.string.addon_test_this_connection)
                                    .setMessage(msg).show();
                        })));

        if (StremioAddons.mayStream(addon) && !StremioAddons.isLiveChannelAddon(addon)) {
            content.addView(card(R.drawable.ic_ui_film, host.getString(R.string.addon_test_movie),
                    host.getString(R.string.addon_test_movie_hint), () -> {
                        CinemaAddonPicker.load(host, io, main, R.string.addon_connection_testing,
                                () -> StremioAddons.testMovie(addon), health -> {
                                    if (health == null) return;
                                    int message = health.unavailable()
                                            ? R.string.addon_connection_failed : R.string.addon_health_sources;
                                    String result = health.unavailable()
                                            ? host.getString(message, addon.name, health.millis())
                                            : host.getString(message, addon.name, health.results(), health.millis());
                                    CinemaUi.settingsDialog(host).setTitle(R.string.addon_test_movie)
                                            .setMessage(result).show();
                                });
                    }));
        }

        if (StremioAddons.builtIn(addon) == null) {
            content.addView(card(R.drawable.ic_ui_trash, host.getString(R.string.addon_remove), "", () ->
                    CinemaUi.showDialogWithButtonFocus(CinemaUi.settingsDialog(host).setTitle(R.string.addon_remove)
                            .setMessage(host.getString(R.string.addon_remove_confirm, addon.name))
                            .setPositiveButton(R.string.addon_remove, (d, w) -> {
                                StremioAddons.remove(host, addon.manifestUrl);
                                CinemaLinkServer.sendAddonRemoved(addon.manifestUrl);
                                needsRefresh[0] = true;
                                notifyChange();
                                dialog.dismiss();
                            }), AlertDialog.BUTTON_POSITIVE)));
        }
        showSheet(dialog, content);
    }

    private void editManifest(StremioAddons.Addon addon, Runnable onSaved) {
        var field = new EditText(host);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setSingleLine(true);
        field.setEnabled(StremioAddons.builtIn(addon) == null);
        field.setText(addon.manifestUrl);
        field.selectAll();
        var configUrl = StremioAddons.configurationPage(addon);
        decorate(field);
        var dialog = CinemaUi.settingsDialog(host).setTitle(R.string.addon_edit_manifest)
                .setView(CinemaPhoneLink.withPasteBadge(field))
                .setNeutralButton(R.string.addon_configure_on_web, (d, w) -> {
                    try {
                        host.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(configUrl)));
                    } catch (android.content.ActivityNotFoundException missing) {
                        CinemaUi.settingsDialog(host).setTitle(R.string.addon_configure_on_web)
                                .setMessage(configUrl).show();
                    }
                })
                .setPositiveButton(R.string.addon_save_apply, (d, w) -> {
                    String url = field.getText().toString();
                    CinemaAddonPicker.load(host, io, main, R.string.addon_loading, () -> {
                        String normalized = StremioAddons.normalizeManifestUrl(url);
                        if (StremioAddons.builtIn(addon) != null && !normalized.equals(addon.manifestUrl)) return false;
                        StremioAddons.replaceManifest(host.getApplicationContext(), addon, normalized);
                        if (!normalized.equals(addon.manifestUrl)) CinemaLinkServer.sendAddonRemoved(addon.manifestUrl);
                        CinemaLinkServer.broadcastAddonsSync(host.getApplicationContext());
                        return true;
                    }, saved -> {
                        if (!Boolean.TRUE.equals(saved)) {
                            toast(R.string.addon_manifest_error);
                            return;
                        }
                        notifyChange();
                        onSaved.run();
                    });
                }).show();
        CinemaUi.focusDialogControl(dialog, field);
    }

    private void chooseRecommended() {
        CinemaAddonPicker.load(host, io, main, R.string.addon_loading, () -> StremioAddons.fetchCurated(host), recommendations -> {
            if (recommendations == null || recommendations.isEmpty()) {
                toast(R.string.addon_manifest_error);
                return;
            }
            var directItems = recommendations.stream().filter(item -> !item.requiresConfigure()).toList();
            var configureItems = recommendations.stream().filter(StremioAddons.CuratedAddon::requiresConfigure).toList();
            var content = column();
            var checks = new java.util.ArrayList<ToggleRow>();
            for (var addon : directItems) {
                boolean active = installed().stream().anyMatch(item -> item.enabled && item.manifestUrl.equalsIgnoreCase(addon.manifestUrl));
                String sub = (addon.category == null || addon.category.isBlank())
                        ? addon.description : ("[" + addon.category + "] · " + addon.description);
                checks.add(toggleRow(content, addon.name, sub, active, null));
            }
            if (!configureItems.isEmpty()) {
                content.addView(sectionLabel(CinemaUi.label(host,
                        "إضافات تُضبط من متصفح الهاتف (CinemaBrowser)",
                        "Configure via Phone Browser (CinemaBrowser)")));
                for (var cfgAddon : configureItems) {
                    String sub = "[" + cfgAddon.category + "] · " + cfgAddon.description;
                    content.addView(card(R.drawable.ic_ui_puzzle, cfgAddon.name, sub, () -> Toast.makeText(host,
                            CinemaUi.label(host,
                                    "افتح قائمة الإضافات الجاهزة من تطبيق الهاتف لإعداد هذه الإضافة وإرسالها للشاشة تلقائياً.",
                                    "Open Curated Add-ons in the Phone app to configure and send this add-on to TV."),
                            Toast.LENGTH_LONG).show()));
                }
            }
            var dialog = sheet(R.string.addon_recommended, content)
                    .setPositiveButton(R.string.addon_save_apply, null).create();
            showSheet(dialog, content);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                var urls = new java.util.ArrayList<String>();
                for (int i = 0; i < checks.size(); i++) {
                    var addon = directItems.get(i);
                    if (checks.get(i).checked && !addon.manifestUrl.isBlank()
                            && installed().stream().noneMatch(item -> item.enabled
                                    && item.manifestUrl.equalsIgnoreCase(addon.manifestUrl))) {
                        urls.add(addon.manifestUrl);
                    }
                }
                dialog.dismiss();
                if (!urls.isEmpty()) {
                    install(urls);
                }
            });
        });
    }

    private void paste() {
        var field = new EditText(host);
        field.setHint(R.string.addon_manifest_hint);
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        decorate(field);
        var dialog = CinemaUi.settingsDialog(host).setTitle(R.string.addon_add_manifest).setView(CinemaPhoneLink.withPasteBadge(field)).setPositiveButton(R.string.addon_save_apply,
                        (d, w) -> {
                            if (!field.getText().toString().isBlank()) install(List.of(field.getText().toString()));
                        }).show();
        CinemaUi.focusDialogControl(dialog, field);
    }

    private void install(List<String> urls) {
        CinemaAddonPicker.load(host, io, main, R.string.addon_installing_on_tv, () -> {
            int saved = 0;
            for (String url : urls) {
                if (Thread.currentThread().isInterrupted()) break;
                try {
                    StremioAddons.fetchAndAdd(host.getApplicationContext(), url);
                    saved++;
                } catch (Exception ignored) {}
            }
            if (saved > 0) CinemaLinkServer.broadcastAddonsSync(host.getApplicationContext());
            return saved;
        }, saved -> {
            if (saved == null) return;
            if (saved > 0) notifyChange();
            Toast.makeText(host, host.getString(R.string.addon_install_summary, saved, urls.size() - saved), Toast.LENGTH_LONG).show();
        });
    }

    private void diagnose() {
        CinemaAddonPicker.load(host, io, main, R.string.addon_connection_testing,
                () -> StremioAddons.probeAddons(installed()), timings -> {
                    if (timings == null || timings.isEmpty()) {
                        toast(R.string.addon_empty);
                        return;
                    }
                    var content = column();
                    for (var item : timings) {
                        var label = CinemaUi.text(host, 16, true);
                        label.setText(host.getString(item.ok() ? R.string.addon_connection_ok : R.string.addon_connection_failed,
                                item.name(), item.millis()));
                        decorate(label);
                        content.addView(label, cardSize());
                    }
                    sheet(R.string.addon_connection_test, content).show();
                });
    }

    private void toast(int message) { Toast.makeText(host, message, Toast.LENGTH_SHORT).show(); }

    private LinearLayout column() {
        var content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(CinemaUi.arabic(host) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        content.setPaddingRelative(dp(20), dp(12), dp(20), dp(14));
        return content;
    }

    private TextView sectionLabel(String text) {
        var label = CinemaUi.text(host, 13, true);
        label.setText(text);
        label.setTextColor(0xffc9a66b);
        label.setPaddingRelative(dp(6), dp(12), dp(6), dp(2));
        return label;
    }

    private void showSheet(AlertDialog dialog, LinearLayout content) {
        dialog.show();
        if (dialog.getWindow() != null) {
            var metrics = host.getResources().getDisplayMetrics();
            dialog.getWindow().setLayout(Math.min(dp(840), (int) (metrics.widthPixels * 0.86f)),
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        for (int index = 0; index < content.getChildCount(); index++) {
            View option = content.getChildAt(index);
            if (!option.isShown()) continue;
            if (option.isFocusable() && option.isEnabled()) {
                CinemaUi.focusDialogControl(dialog, option);
                return;
            }
            if (option instanceof android.view.ViewGroup group) {
                for (int c = 0; c < group.getChildCount(); c++) {
                    View inner = group.getChildAt(c);
                    if (inner.isShown() && inner.isFocusable() && inner.isEnabled()) {
                        CinemaUi.focusDialogControl(dialog, inner);
                        return;
                    }
                }
            }
        }
    }

    private AlertDialog.Builder sheet(int heading, LinearLayout content) {
        var scroll = new ScrollView(host);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        scroll.setFillViewport(false);
        scroll.setDescendantFocusability(android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        var frame = new android.widget.FrameLayout(host);
        frame.setClipChildren(true);
        frame.setClipToPadding(true);
        frame.addView(scroll, new android.widget.FrameLayout.LayoutParams(-1,
                Math.min(dp(480), host.getResources().getDisplayMetrics().heightPixels * 64 / 100)));
        return CinemaUi.settingsDialog(host).setTitle(heading).setView(frame);
    }

    private TextView card(int icon, String title, String description, Runnable action) {
        var view = CinemaUi.text(host, 16, true);
        view.setMaxLines(3);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setText(description == null || description.isBlank() ? title
                : android.text.TextUtils.concat(title, "\n", CinemaSettingsStyle.summary(description)));
        CinemaSettingsStyle.badge(view, icon, CinemaSettingsStyle.accent(icon));
        decorate(view);
        view.setOnClickListener(v -> action.run());
        view.setLayoutParams(cardSize());
        return view;
    }

    private static final class ToggleRow {
        final LinearLayout view;
        final CinemaSwitchView box;
        final TextView subtitleView;
        boolean checked;

        ToggleRow(LinearLayout view, CinemaSwitchView box, TextView subtitleView, boolean checked) {
            this.view = view;
            this.box = box;
            this.subtitleView = subtitleView;
            this.checked = checked;
        }

        void setSubtitle(String text) {
            if (text == null || text.isBlank()) {
                subtitleView.setVisibility(View.GONE);
            } else {
                subtitleView.setText(CinemaSettingsStyle.summary(text));
                subtitleView.setVisibility(View.VISIBLE);
            }
        }
    }

    private ToggleRow toggleRow(LinearLayout parent, String title, String subtitle, boolean initial,
                                java.util.function.BiConsumer<ToggleRow, Boolean> onChange) {
        var row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(58));
        row.setPaddingRelative(dp(18), dp(10), dp(18), dp(10));
        row.setFocusable(true);
        row.setClickable(true);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setBackground(rowBackground());

        CinemaSwitchView checkIcon = new CinemaSwitchView(host);
        checkIcon.snapTo(initial);

        var textCol = new LinearLayout(host);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(Gravity.CENTER_VERTICAL);
        var titleView = CinemaUi.text(host, 16, true);
        titleView.setText(title);
        titleView.setTextColor(0xfff5efdf);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleView, new LinearLayout.LayoutParams(-1, -2));

        var subView = CinemaUi.text(host, 13, false);
        subView.setTextColor(0xffc9beaa);
        subView.setMaxLines(2);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        if (subtitle != null && !subtitle.isBlank()) {
            subView.setText(CinemaSettingsStyle.summary(subtitle));
            subView.setVisibility(View.VISIBLE);
        } else {
            subView.setVisibility(View.GONE);
        }
        var subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(2);
        textCol.addView(subView, subLp);
        row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        row.addView(checkIcon, new LinearLayout.LayoutParams(-2, -2));
        var holder = new ToggleRow(row, checkIcon, subView, initial);
        row.setOnClickListener(v -> {
            holder.checked = !holder.checked;
            holder.box.setChecked(holder.checked);
            if (onChange != null) onChange.accept(holder, holder.checked);
        });
        parent.addView(row, cardSize());
        return holder;
    }

    private android.graphics.drawable.StateListDrawable rowBackground() {
        return TvSettingsRow.focusBackground(host);
    }

    private void decorate(TextView view) {
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setMinHeight(dp(56));
        view.setPaddingRelative(dp(18), dp(10), dp(18), dp(10));
        view.setFocusable(true);
        view.setBackground(rowBackground());
    }

    private LinearLayout.LayoutParams cardSize() {
        var size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(8);
        return size;
    }

    private int dp(int n) { return CinemaUi.dp(host, n); }
}
