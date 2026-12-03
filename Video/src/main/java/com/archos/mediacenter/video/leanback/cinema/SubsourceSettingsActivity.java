package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.leanback.LeanbackActivity;
import com.meedx.providers.ApiKeyStore;
import com.meedx.providers.ProviderKeys;
import com.meedx.providers.UnifiedSubtitleConfig;
import com.meedx.providers.UnifiedSubtitleEngine;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.*;

/** Full-screen Download & Preferences Center and provider management. */
public class SubsourceSettingsActivity extends LeanbackActivity {
    private static final String EXTRA_MANAGE_PROVIDERS = "cinema_manage_subtitle_providers";
    private static final String EXTRA_OPEN_APPEARANCE = "cinema_open_subtitle_appearance";
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout content;
    private ScrollView scrollView;
    private CinemaSubtitleHubDialog.Center center;
    private boolean openProvidersOnResume;
    private boolean openAppearanceOnResume;
    private final CinemaSubtitleHubDialog.FontDocumentPicker subtitleFontPicker =
            new CinemaSubtitleHubDialog.FontDocumentPicker(this);
    private final Map<String, String> liveTestResults = new HashMap<>();
    private final ActivityResultLauncher<String[]> searchVideo =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::openSmartSearch);

    static void openProviderManagement(Activity activity) {
        activity.startActivity(new Intent(activity, SubsourceSettingsActivity.class)
                .putExtra(EXTRA_MANAGE_PROVIDERS, true));
    }

    static void openAppearance(Context context) {
        context.startActivity(new Intent(context, SubsourceSettingsActivity.class)
                .putExtra(EXTRA_OPEN_APPEARANCE, true));
    }

    private final BroadcastReceiver syncReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context ctx, Intent intent) {
            if (!isFinishing() && !isDestroyed()) render();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UnifiedSubtitleConfig.restoreSettings(this);
        ContextCompat.registerReceiver(this, syncReceiver,
                new IntentFilter(CinemaLinkServer.ACTION_API_SYNC_UPDATED),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        openProvidersOnResume = savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_MANAGE_PROVIDERS, false);
        openAppearanceOnResume = savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_OPEN_APPEARANCE, false);
    }

    @Override
    public void onResume() {
        super.onResume();
        render();
        if (openProvidersOnResume) {
            openProvidersOnResume = false;
            content.post(() -> openAllSourcesDropdownDialog(0));
        } else if (openAppearanceOnResume) {
            openAppearanceOnResume = false;
            content.post(() -> {
                if (center != null && scrollView != null) center.focusAppearance(scrollView);
            });
        }
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(syncReceiver); } catch (Exception ignored) {}
        io.shutdownNow();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        subtitleFontPicker.onActivityResult(requestCode, resultCode, data);
    }

    private String l(String ar, String en) { return label(this, ar, en); }

    private void render() {
        if (center != null && center.isAppearanceDialogOpen()) return;
        boolean secondary = center != null && center.isSecondary();
        var focusPath = new ArrayList<Integer>();
        View focused = getCurrentFocus();
        while (focused != null && focused != content && focused.getParent() instanceof android.view.ViewGroup group) {
            focusPath.add(0, group.indexOfChild(focused));
            focused = group;
        }
        if (focused != content) focusPath.clear();
        int scrollY = scrollView != null ? scrollView.getScrollY() : 0;
        boolean rtl = arabic(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(CinemaSettingsStyle.CANVAS);
        FocusGlowHelper.watch(scroll);
        scroll.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        scrollView = scroll;

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        content.setPadding(dp(this, CinemaTokens.UTILITY_GUTTER), dp(this, CinemaTokens.SAFE),
                dp(this, CinemaTokens.UTILITY_GUTTER), dp(this, CinemaTokens.SAFE));
        scroll.addView(content);
        setContentView(scroll);

        TextView header = text(this, CinemaTokens.PAGE_TITLE, true);
        header.setText(CinemaSubtitleHubDialog.centerTitle(this));
        header.setTextColor(Color.WHITE);
        header.setPadding(0, 0, 0, dp(this, 12));
        content.addView(header);

        var controls = CinemaSubtitleHubDialog.create(this).onSearchOnline(this::chooseVideoForSearch)
                .fontDocuments(subtitleFontPicker);
        center = new CinemaSubtitleHubDialog.Center(controls, content, null, secondary,
                anchor -> openAllSourcesDropdownDialog(0), () -> {
                    if (!isFinishing() && !isDestroyed()) render();
                });


        content.post(() -> {
            if (isFinishing() || content == null) return;
            View target = content;
            for (int index : focusPath) {
                if (!(target instanceof android.view.ViewGroup group) || index < 0 || index >= group.getChildCount()) break;
                target = group.getChildAt(index);
            }
            if (target.isFocusable()) target.requestFocus();
            else {
                var focusable = content.getFocusables(View.FOCUS_FORWARD);
                if (!focusable.isEmpty()) focusable.get(0).requestFocus();
            }
            if (scrollY > 0) scroll.scrollTo(0, scrollY);
        });
    }

    private void chooseVideoForSearch() {
        try {
            searchVideo.launch(new String[]{"video/*"});
        } catch (android.content.ActivityNotFoundException ignored) {
            Toast.makeText(this, l("منتقي الفيديو غير متاح على هذا الجهاز", "Video picker unavailable on this device"),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void openSmartSearch(Uri media) {
        if (media == null) return;
        String fileName = media.getLastPathSegment();
        try (var cursor = getContentResolver().query(media, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) fileName = cursor.getString(0);
        } catch (RuntimeException ignored) {
            // Some providers expose the name only in the URI.
        }
        Intent search = new Intent(this, SubsourceSearchActivity.class).setData(searchTarget(media));
        if (fileName != null && !fileName.isBlank()) {
            search.putExtra("video_filename", fileName);
            search.putExtra("title", UnifiedSubtitleEngine.cleanRawTitle(fileName));
        }
        startActivity(search);
    }

    private Uri searchTarget(Uri document) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                Uri media = MediaStore.getMediaUri(this, document);
                if (media != null) {
                    try (var cursor = getContentResolver().query(media,
                            new String[]{MediaStore.MediaColumns.DATA}, null, null, null)) {
                        if (cursor != null && cursor.moveToFirst()) {
                            String path = cursor.getString(0);
                            if (path != null) {
                                File video = new File(path);
                                if (video.isFile()) return Uri.fromFile(video);
                            }
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // The existing search storage can bind results to the original document URI.
            }
        }
        return document;
    }


    /** Clean scrollable dropdown dialog listing all built-in, API-key, and Stremio subtitle sources. */
    private void openAllSourcesDropdownDialog(int focusProviderIdx) {
        if (isFinishing() || isDestroyed()) return;
        boolean rtl = arabic(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);

        LinearLayout listBody = new LinearLayout(this);
        listBody.setOrientation(LinearLayout.VERTICAL);
        listBody.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        listBody.setClipChildren(false);
        listBody.setClipToPadding(false);
        listBody.setPadding(dp(this, 16), dp(this, 10), dp(this, 16), dp(this, 14));
        scroll.addView(listBody);

        final AlertDialog[] dlgRef = {null};
        final List<UnifiedSubtitleConfig.ProviderInfo> providers = UnifiedSubtitleConfig.allProviders(this);
        final View[] initialFocus = {null};

        boolean online = UnifiedSubtitleConfig.autoSubtitlesEnabled(this);
        LinearLayout fallback = TvSettingsRow.add(this, listBody, R.drawable.ic_ui_subtitles,
                getString(R.string.cinema_sub_auto_online_fallback_title), null, online, null, () -> {});
        fallback.setOnClickListener(v -> {
            boolean on = !UnifiedSubtitleConfig.autoSubtitlesEnabled(this);
            UnifiedSubtitleConfig.setAutoSubtitlesEnabled(this, on);
            TvSettingsRow.toggle(fallback).setChecked(on);
            int active = UnifiedSubtitleConfig.runnableSources(this, UnifiedSubtitleConfig.enabledSources(this)).size();
            dlgRef[0].setTitle(getString(R.string.cinema_sub_sources_dropdown_title, active));
            CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(this);
        });
        if (focusProviderIdx < 0) initialFocus[0] = fallback;

        for (int i = 0; i < providers.size(); i++) {
            final int idx = i;
            final UnifiedSubtitleConfig.ProviderInfo info = providers.get(i);
            boolean enabled = UnifiedSubtitleConfig.isSourceEnabled(this, info.id);
            boolean hasKey = UnifiedSubtitleConfig.hasKey(this, info);
            StringBuilder sub = new StringBuilder(rtl ? info.arType : info.enType);
            if (!info.keyless) {
                sub.append(hasKey
                        ? l(" · المفتاح محفوظ ✓", " · API Key Saved ✓")
                        : l(" · بدون مفتاح (اضغط للإضافة)", " · No Key (Tap to Add)"));
            }
            String testNote = liveTestResults.get(info.id);
            if (testNote != null && !testNote.isBlank()) {
                sub.append(" · ").append(testNote);
            }
            int iconRes = info.isStremioAddon ? R.drawable.ic_ui_puzzle
                    : (info.name.toLowerCase(java.util.Locale.ROOT).contains("opensubtitles") ? R.drawable.ic_ui_subtitles
                            : info.keyless ? R.drawable.ic_ui_earth : R.drawable.ic_ui_file_key);
            LinearLayout card = TvSettingsRow.add(this, listBody, iconRes, info.name, sub.toString(),
                    enabled && hasKey, null, () -> {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        openProviderMenu(info, () -> openAllSourcesDropdownDialog(idx));
                    });
            if (i == focusProviderIdx || initialFocus[0] == null) {
                initialFocus[0] = card;
            }
        }

        int activeCount = UnifiedSubtitleConfig.runnableSources(this, UnifiedSubtitleConfig.enabledSources(this)).size();
        AlertDialog dlg = settingsDialog(this)
                .setTitle(getString(R.string.cinema_sub_sources_dropdown_title, activeCount))
                .setView(scroll)
                .setNegativeButton(l("إغلاق", "Close"), null)
                .create();
        dlgRef[0] = dlg;
        dlg.setOnShowListener(d -> {
            widenSubtitleDialog(dlg.getWindow());
            if (initialFocus[0] != null) {
                initialFocus[0].requestFocus();
                scroll.post(() -> {
                    int y = Math.max(0, initialFocus[0].getTop() - dp(this, 48));
                    scroll.scrollTo(0, y);
                });
            }
        });
        dlg.show();
    }

    private void openProviderMenu(UnifiedSubtitleConfig.ProviderInfo info, Runnable reopenDropdown) {
        boolean enabled = UnifiedSubtitleConfig.isSourceEnabled(this, info.id);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        labels.add(enabled ? l("إيقاف هذا المصدر", "Disable this source") : l("تفعيل هذا المصدر", "Enable this source"));
        actions.add(() -> {
            UnifiedSubtitleConfig.setSourceEnabled(this, info.id, !enabled);
            CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(this);
            render();
            if (reopenDropdown != null) reopenDropdown.run();
        });

        labels.add(l("اختبار اتصال المصدر حياً الآن", "Test Live Connection Now"));
        actions.add(() -> runSingleProviderTest(info, reopenDropdown));

        if (!info.keyless && info.apiKeyName != null) {
            boolean hasKey = UnifiedSubtitleConfig.hasKey(this, info);
            labels.add(hasKey ? l("تعديل أو مسح مفتاح API", "Edit or Clear API Key")
                    : l("إضافة مفتاح API", "Add API Key"));
            actions.add(() -> promptApiKeyDialog(info, reopenDropdown));
        }

        if (info.isStremioAddon || UnifiedSubtitleConfig.SRC_STREMIO_ADDONS.equals(info.id)) {
            labels.add(l("فتح إدارة إضافات Stremio", "Manage Stremio Add-ons"));
            actions.add(() -> new CinemaAddonsManagerDialog(this, io, main, () -> {
                CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(this);
                render();
                if (reopenDropdown != null) reopenDropdown.run();
            }).show());
        }

        settingsDialog(this)
                .setTitle(info.name)
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    if (which >= 0 && which < actions.size()) actions.get(which).run();
                })
                .setNegativeButton(R.string.addon_back, (d, w) -> {
                    if (reopenDropdown != null) reopenDropdown.run();
                })
                .show();
    }

    private void runSingleProviderTest(UnifiedSubtitleConfig.ProviderInfo info, Runnable reopenDropdown) {
        Toast.makeText(this, l("جارٍ اختبار ", "Testing ") + info.name + "…", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            UnifiedSubtitleEngine.ProviderTestResult res = UnifiedSubtitleEngine.testProvider(getApplicationContext(), info.id);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                String msg = arabic(this) ? res.arMessage : res.enMessage;
                liveTestResults.put(info.id, msg);
                render();
                Toast.makeText(this, info.name + ": " + msg, Toast.LENGTH_LONG).show();
                if (reopenDropdown != null) reopenDropdown.run();
            });
        });
    }

    private void promptApiKeyDialog(UnifiedSubtitleConfig.ProviderInfo info, Runnable reopenDropdown) {
        EditText input = new EditText(this);
        boolean subsource = UnifiedSubtitleConfig.SRC_SUBSOURCE.equals(info.id);
        input.setHint(l("ألصق مفتاح API هنا (اتركه فارغاً للمسح)", "Paste API Key here (leave blank to clear)"));
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0xff99a3ad);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        String existing = subsource ? UnifiedSubtitleConfig.resolveSubsourceKey(this)
                : ProviderKeys.get(this, info.apiKeyName);
        if (!existing.isBlank()) input.setText(existing);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(this, 18), dp(this, 10), dp(this, 18), dp(this, 6));
        box.addView(CinemaPhoneLink.pasteBadge(this));
        box.addView(input);

        settingsDialog(this)
                .setTitle(info.name + " · " + l("مفتاح API", "API Key"))
                .setView(box)
                .setPositiveButton(l("حفظ ومزامنة", "Save & Sync"), (d, w) -> {
                    String val = input.getText().toString().trim();
                    ProviderKeys.save(this, info.apiKeyName, val);
                    if (subsource) {
                        try {
                            ApiKeyStore store = new ApiKeyStore(this, "subsource");
                            store.save(val.isEmpty() ? Collections.emptyList() : List.of(val));
                        } catch (Exception ignored) {}
                    }
                    if (!val.isEmpty()) UnifiedSubtitleConfig.setSourceEnabled(this, info.id, true);
                    CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(this);
                    CinemaLinkServer.broadcastApiKeys(this);
                    render();
                    if (reopenDropdown != null) reopenDropdown.run();
                })
                .setNegativeButton(R.string.addon_back, (d, w) -> {
                    if (reopenDropdown != null) reopenDropdown.run();
                })
                .show();
    }



}
