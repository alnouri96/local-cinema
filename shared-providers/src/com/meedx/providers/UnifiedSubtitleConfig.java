package com.meedx.providers;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Single source of truth for Unified Subtitle Settings shared between TV (Video) and Phone (Phone),
 * supporting full bidirectional TV <-> Phone JSON synchronization.
 */
public final class UnifiedSubtitleConfig {
    private static final String PREFS = "meedx_unified_subtitles";
    private static final String BACKUP_REVISION = "backup_revision";
    private static boolean backupLoaded;

    public static final String SRC_OPENSUBTITLES_V3 = "opensubtitles_v3";
    public static final String SRC_OPENSUBTITLES_FREE = "opensubtitles_free";
    public static final String SRC_YIFY = "yify";
    public static final String SRC_GESTDOWN = "gestdown";
    public static final String SRC_STREMIO_ADDONS = "stremio_addons";
    public static final String PREFIX_STREMIO_SUB = "stremio_sub:";
    public static final String SRC_SUBSOURCE = "subsource";
    public static final String SRC_SUBDL = "subdl";
    public static final String SRC_OPENSUBTITLES_API = "opensubtitles_api";

    public static final String MODE_ALL = "all";
    public static final String MODE_CUSTOM = "custom";

    public static final class ProviderInfo {
        public final String id;
        public final String name;
        public final String arType;
        public final String enType;
        public final boolean keyless;
        public final String apiKeyName; // null when keyless
        public final boolean supportsMovies;
        public final boolean supportsSeries;
        public final String keyUrl;
        public final boolean isStremioAddon;
        public final String addonManifestUrl;
        public final String addonBaseUrl;

        public ProviderInfo(String id, String name, String arType, String enType,
                            boolean keyless, String apiKeyName,
                            boolean supportsMovies, boolean supportsSeries, String keyUrl) {
            this(id, name, arType, enType, keyless, apiKeyName, supportsMovies, supportsSeries, keyUrl, false, "", "");
        }

        public ProviderInfo(String id, String name, String arType, String enType,
                            boolean keyless, String apiKeyName,
                            boolean supportsMovies, boolean supportsSeries, String keyUrl,
                            boolean isStremioAddon, String addonManifestUrl, String addonBaseUrl) {
            this.id = id;
            this.name = name;
            this.arType = arType;
            this.enType = enType;
            this.keyless = keyless;
            this.apiKeyName = apiKeyName;
            this.supportsMovies = supportsMovies;
            this.supportsSeries = supportsSeries;
            this.keyUrl = keyUrl;
            this.isStremioAddon = isStremioAddon;
            this.addonManifestUrl = addonManifestUrl == null ? "" : addonManifestUrl;
            this.addonBaseUrl = addonBaseUrl == null ? "" : addonBaseUrl;
        }
    }

    private static final List<ProviderInfo> CORE_KEYLESS_PROVIDERS = List.of(
            new ProviderInfo(SRC_OPENSUBTITLES_V3, "OpenSubtitles v3",
                    "مدمج · مفتوح المصدر (Stremio) · بدون مفتاح",
                    "Built-in · Open Source (Stremio) · No API Key",
                    true, null, true, true, ""),
            new ProviderInfo(SRC_OPENSUBTITLES_FREE, "OpenSubtitles Free",
                    "مدمج · مفتوح المصدر (REST) · أفلام ومسلسلات",
                    "Built-in · Open Catalog (REST) · Movies & Series",
                    true, null, true, true, ""),
            new ProviderInfo(SRC_YIFY, "YIFY Subtitles",
                    "مدمج · مفتوح المصدر · للأفلام (عربي + عالمي)",
                    "Built-in · Open Source · Movies (Arabic + Global)",
                    true, null, true, false, ""),
            new ProviderInfo(SRC_GESTDOWN, "Gestdown (Addic7ed)",
                    "مدمج · API مفتوح المصدر · للمسلسلات والحلقات",
                    "Built-in · Open API · TV Series & Episodes",
                    true, null, false, true, "")
    );

    private static final List<ProviderInfo> CORE_API_PROVIDERS = List.of(
            new ProviderInfo(SRC_SUBSOURCE, "Subsource API",
                    "مصدر احترافي · يتطلب مفتاح API اختياري",
                    "Pro source · Optional API key",
                    false, ProviderKeys.SUBSOURCE, true, true, "https://subsource.net/"),
            new ProviderInfo(SRC_SUBDL, "SubDL API",
                    "مصدر احترافي · يتطلب مفتاح API اختياري",
                    "Pro source · Optional API key",
                    false, ProviderKeys.SUBDL, true, true, "https://subdl.com/panel/api"),
            new ProviderInfo(SRC_OPENSUBTITLES_API, "OpenSubtitles.com API",
                    "مصدر رسمي · يتطلب مفتاح API اختياري",
                    "Official REST API · Optional API key",
                    false, ProviderKeys.OPEN_SUBTITLES, true, true, "https://www.opensubtitles.com/en/consumers")
    );

    private static final List<ProviderInfo> PROVIDERS;
    static {
        List<ProviderInfo> base = new ArrayList<>(CORE_KEYLESS_PROVIDERS.size() + CORE_API_PROVIDERS.size());
        base.addAll(CORE_KEYLESS_PROVIDERS);
        base.addAll(CORE_API_PROVIDERS);
        PROVIDERS = Collections.unmodifiableList(base);
    }

    public static final List<String> SUPPORTED_LANGUAGES = List.of(
            "arabic", "english", "french", "spanish", "german",
            "turkish", "persian", "kurdish", "chinese", "japanese", "korean", "italian", "portuguese", "russian"
    );

    private UnifiedSubtitleConfig() {}

    public static boolean isStremioSubProviderId(String id) {
        return id != null && id.startsWith(PREFIX_STREMIO_SUB) && id.length() > PREFIX_STREMIO_SUB.length();
    }

    public static String addonProviderId(String addonId, String manifestUrl, String name) {
        String hay = ((addonId == null ? "" : addonId) + " "
                + (manifestUrl == null ? "" : manifestUrl) + " "
                + (name == null ? "" : name)).toLowerCase(Locale.ROOT);
        if (hay.contains("opensubtitles-v3.strem.io") || "org.stremio.opensubtitlesv3".equals(addonId)) {
            return SRC_OPENSUBTITLES_V3;
        }
        if (hay.contains("uss.ezerche.com") || hay.contains("turkcealtyazi")
                || hay.contains("ultimate-smart-subs") || hay.contains("ultimate smart subs")
                || hay.contains("smartsubs")) {
            return PREFIX_STREMIO_SUB + "uss";
        }
        if (hay.contains("subsense")) {
            return PREFIX_STREMIO_SUB + "subsense";
        }
        String rawKey = (addonId != null && !addonId.isBlank() && !addonId.startsWith("http")) ? addonId.trim() : "";
        if (rawKey.isEmpty() && manifestUrl != null && !manifestUrl.isBlank()) {
            try {
                String h = android.net.Uri.parse(manifestUrl).getHost();
                if (h != null) rawKey = h;
            } catch (Exception ignored) {}
        }
        if (rawKey.isEmpty() && name != null) rawKey = name.trim();
        String sanitized = rawKey.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_").replaceAll("^_+|_+$", "");
        if (sanitized.isEmpty()) sanitized = "addon";
        return PREFIX_STREMIO_SUB + sanitized;
    }

    private static ProviderInfo buildAddonProviderInfo(String providerId, String name, String manifestUrl, String baseUrl) {
        String cleanName = (name == null || name.isBlank()) ? "Stremio Subtitle Add-on" : name.trim();
        String arDesc;
        String enDesc;
        if ((PREFIX_STREMIO_SUB + "uss").equals(providerId)) {
            arDesc = "إضافة ترجمة ذكية (Stremio) · متعددة المصادر والعربية";
            enDesc = "Stremio Smart Subtitle Add-on · Multi-source & Arabic";
        } else if ((PREFIX_STREMIO_SUB + "subsense").equals(providerId)) {
            arDesc = "إضافة ترجمة (Stremio) · أفلام ومسلسلات وأنمي";
            enDesc = "Stremio Subtitle Add-on · Movies, Series & Anime";
        } else {
            arDesc = "إضافة ترجمة Stremio مفعّلة · بدون مفتاح";
            enDesc = "Installed Stremio Subtitle Add-on · Active";
        }
        String resolvedBase = (baseUrl != null && !baseUrl.isBlank())
                ? baseUrl
                : (manifestUrl != null && !manifestUrl.isBlank() ? StremioAddons.baseUrlFromManifest(manifestUrl) : "");
        return new ProviderInfo(providerId, cleanName, arDesc, enDesc,
                true, null, true, true, "", true,
                manifestUrl == null ? "" : manifestUrl, resolvedBase);
    }

    /** Discovers all active Stremio subtitle add-on providers (local + synced from TV). */
    public static List<ProviderInfo> installedStremioSubtitleProviders(Context context) {
        if (context == null) return Collections.emptyList();
        Map<String, ProviderInfo> found = new LinkedHashMap<>();
        Set<String> locallyDisabledIds = new LinkedHashSet<>();
        try {
            for (StremioAddons.Addon a : StremioAddons.list(context)) {
                if (a == null || !StremioAddons.isDedicatedSubtitleAddon(a)) continue;
                String pid = addonProviderId(a.id, a.manifestUrl, a.name);
                if (SRC_OPENSUBTITLES_V3.equals(pid)) continue;
                if (!a.enabled) {
                    locallyDisabledIds.add(pid);
                    continue;
                }
                found.put(pid, buildAddonProviderInfo(pid, a.name, a.manifestUrl, a.baseUrl));
            }
        } catch (Exception ignored) {}

        // Merge synced TV dedicated subtitle add-on descriptors (so Phone displays USS, SubSense, etc. installed on TV)
        try {
            String rawSynced = sp(context).getString("synced_stremio_sub_addons", null);
            if (rawSynced != null && !rawSynced.isBlank()) {
                JSONArray arr = new JSONArray(rawSynced);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null || !o.optBoolean("addon_enabled", true)) continue;
                    String mUrl = o.optString("manifest_url", "").trim();
                    String bUrl = o.optString("base_url", "").trim();
                    String aId = o.optString("addon_id", "").trim();
                    String nm = o.optString("name", "").trim();
                    int mask = o.optInt("resources_mask", -1);
                    if (!StremioAddons.isDedicatedSubtitleDescriptor(aId, mUrl, nm, mask, true)) continue;
                    String pid = o.optString("provider_id", "").trim();
                    if (!isStremioSubProviderId(pid)) pid = addonProviderId(aId, mUrl, nm);
                    if (SRC_OPENSUBTITLES_V3.equals(pid) || locallyDisabledIds.contains(pid)) continue;
                    if (!found.containsKey(pid) && (!mUrl.isEmpty() || !bUrl.isEmpty())) {
                        found.put(pid, buildAddonProviderInfo(pid, nm, mUrl, bUrl));
                    }
                }
            }
        } catch (Exception ignored) {}
        return new ArrayList<>(found.values());
    }

    /** Updates cached TV dedicated subtitle add-on descriptors when Phone receives TV_ADDONS_LIST / ADDONS_SYNC. */
    public static void syncFromTvAddonsJson(Context context, JSONArray tvAddons) {
        if (context == null || tvAddons == null) return;
        try {
            JSONArray synced = new JSONArray();
            for (int i = 0; i < tvAddons.length(); i++) {
                JSONObject o = tvAddons.optJSONObject(i);
                if (o == null || !o.optBoolean("enabled", true)) continue;
                String mUrl = o.optString("manifestUrl", o.optString("manifest_url", "")).trim();
                String id = o.optString("id", "").trim();
                String name = o.optString("name", "").trim();
                int mask = o.optInt("resources_mask", -1);
                boolean providesSub = o.optBoolean("provides_subtitles", false);
                if (!StremioAddons.isDedicatedSubtitleDescriptor(id, mUrl, name, mask, providesSub)) continue;
                String pid = addonProviderId(id, mUrl, name);
                if (SRC_OPENSUBTITLES_V3.equals(pid)) continue;
                synced.put(new JSONObject()
                        .put("provider_id", pid)
                        .put("addon_id", id)
                        .put("name", name)
                        .put("manifest_url", mUrl)
                        .put("base_url", o.optString("baseUrl", StremioAddons.baseUrlFromManifest(mUrl)))
                        .put("resources_mask", mask)
                        .put("addon_enabled", true));
            }
            persist(context, sp(context).edit().putString("synced_stremio_sub_addons", synced.toString()));
        } catch (Exception ignored) {}
    }

    public static List<ProviderInfo> allProviders() {
        return PROVIDERS;
    }

    /** Returns the complete list of built-in keyless sources, installed Stremio subtitle add-ons (USS, SubSense, etc.), and optional API sources. */
    public static List<ProviderInfo> allProviders(Context context) {
        if (context == null) return PROVIDERS;
        List<ProviderInfo> addons = installedStremioSubtitleProviders(context);
        if (addons.isEmpty()) return PROVIDERS;
        List<ProviderInfo> combined = new ArrayList<>(CORE_KEYLESS_PROVIDERS.size() + addons.size() + CORE_API_PROVIDERS.size());
        combined.addAll(CORE_KEYLESS_PROVIDERS);
        combined.addAll(addons);
        combined.addAll(CORE_API_PROVIDERS);
        return Collections.unmodifiableList(combined);
    }

    public static ProviderInfo providerById(String id) {
        return providerById(null, id);
    }

    public static ProviderInfo providerById(Context context, String id) {
        if (id == null || id.isBlank()) return null;
        for (ProviderInfo p : PROVIDERS) {
            if (p.id.equals(id)) return p;
        }
        if (context != null) {
            for (ProviderInfo p : installedStremioSubtitleProviders(context)) {
                if (p.id.equals(id)) return p;
            }
        }
        if (isStremioSubProviderId(id)) {
            String fallbackName = switch (id) {
                case PREFIX_STREMIO_SUB + "uss" -> "Ultimate Smart Subs (USS)";
                case PREFIX_STREMIO_SUB + "subsense" -> "SubSense";
                case PREFIX_STREMIO_SUB + "persian_stremio" -> "Persian Stremio";
                default -> id.substring(PREFIX_STREMIO_SUB.length());
            };
            return buildAddonProviderInfo(id, fallbackName, "", "");
        }
        return null;
    }

    public static List<String> activeAddonSourceNames(Context context) {
        if (context == null) return Collections.emptyList();
        Set<String> active = runnableSources(context, selectedSearchSources(context));
        List<String> names = new ArrayList<>();
        for (ProviderInfo p : installedStremioSubtitleProviders(context)) {
            if (active.contains(p.id)) names.add(p.name);
        }
        return names;
    }

    private static synchronized SharedPreferences sp(Context context) {
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (backupLoaded) return prefs;
        backupLoaded = true;
        AtomicFile backup = backupFile(context);
        try {
            JSONObject snapshot = new JSONObject(new String(backup.readFully(), StandardCharsets.UTF_8));
            long revision = snapshot.getLong(BACKUP_REVISION);
            if (revision <= prefs.getLong(BACKUP_REVISION, 0L)) return prefs;
            SharedPreferences.Editor editor = prefs.edit().clear();
            var keys = snapshot.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = snapshot.get(key);
                if (value instanceof Boolean flag) {
                    editor.putBoolean(key, flag);
                } else if (value instanceof String string) {
                    editor.putString(key, string);
                } else if (value instanceof Number number) {
                    if (BACKUP_REVISION.equals(key) || "updated_at".equals(key) || "default_delay_ms".equals(key)) {
                        editor.putLong(key, number.longValue());
                    } else {
                        editor.putInt(key, number.intValue());
                    }
                }
            }
            if (!editor.commit()) Log.w(PREFS, "Could not restore subtitle preferences to disk");
        } catch (java.io.FileNotFoundException absent) {
            // A new install has no backup yet.
        } catch (IOException | org.json.JSONException error) {
            Log.w(PREFS, "Could not read subtitle settings backup", error);
        }
        migrateBottomEdgeDefaultIfNeeded(prefs);
        return prefs;
    }

    private static void migrateBottomEdgeDefaultIfNeeded(SharedPreferences prefs) {
        if (prefs.getBoolean("vpos_edge_default_v25", false)) return;
        SharedPreferences.Editor ed = prefs.edit().putBoolean("vpos_edge_default_v25", true);
        int curVpos = prefs.getInt("vpos", DEFAULT_VPOS);
        if (!prefs.contains("vpos") || curVpos == 64 || curVpos <= 16) {
            ed.putInt("vpos", DEFAULT_VPOS);
        }
        int secVpos = prefs.getInt("secondary_vpos", DEFAULT_VPOS);
        if (!prefs.contains("secondary_vpos") || secVpos == 64 || secVpos <= 16) {
            ed.putInt("secondary_vpos", prefs.contains("vpos") && curVpos > 16 && curVpos != 64 ? curVpos : DEFAULT_VPOS);
        }
        ed.commit();
    }

    private static AtomicFile backupFile(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), PREFS + ".json"));
    }

    private static synchronized void persist(Context context, SharedPreferences.Editor editor) {
        SharedPreferences prefs = sp(context);
        long revision = prefs.getLong(BACKUP_REVISION, 0L) + 1;
        if (!editor.putLong(BACKUP_REVISION, revision).commit()) {
            Log.w(PREFS, "Could not commit subtitle preferences");
        }
        AtomicFile backup = backupFile(context);
        FileOutputStream stream = null;
        try {
            stream = backup.startWrite();
            stream.write(new JSONObject(prefs.getAll()).toString().getBytes(StandardCharsets.UTF_8));
            backup.finishWrite(stream);
        } catch (IOException error) {
            if (stream != null) backup.failWrite(stream);
            Log.w(PREFS, "Could not write subtitle settings backup", error);
        }
    }

    public static void restoreSettings(Context context) {
        sp(context);
    }

    public static boolean hasKey(Context context, ProviderInfo info) {
        if (info == null) return false;
        if (info.keyless || info.apiKeyName == null) return true;
        if (SRC_SUBSOURCE.equals(info.id)) return !resolveSubsourceKey(context).isEmpty();
        return !ProviderKeys.get(context, info.apiKeyName).isBlank();
    }

    public static String resolveSubsourceKey(Context context) {
        String key = ProviderKeys.get(context, ProviderKeys.SUBSOURCE).trim();
        if (!key.isEmpty()) return key;
        try {
            List<String> legacy = new ApiKeyStore(context, "subsource").read();
            if (!legacy.isEmpty()) return legacy.get(0).trim();
        } catch (Exception ignored) {}
        return "";
    }

    private static Set<String> readDisabledSources(SharedPreferences prefs) {
        Set<String> disabled = new LinkedHashSet<>();
        String raw = prefs.getString("disabled_sources", null);
        if (raw != null) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String id = arr.optString(i, "").trim();
                    if (!id.isEmpty()) disabled.add(id);
                }
            } catch (Exception ignored) {}
        }
        return disabled;
    }

    public static Set<String> enabledSources(Context context) {
        SharedPreferences prefs = sp(context);
        String raw = prefs.getString("enabled_sources", null);
        Set<String> disabled = readDisabledSources(prefs);
        List<ProviderInfo> all = allProviders(context);
        Set<String> out = new LinkedHashSet<>();
        if (raw == null) {
            for (ProviderInfo p : all) {
                if (!disabled.contains(p.id) && (p.keyless || hasKey(context, p))) out.add(p.id);
            }
            return out;
        }
        Set<String> explicitSaved = new LinkedHashSet<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String id = arr.optString(i, "").trim();
                if (!id.isEmpty()) explicitSaved.add(id);
            }
        } catch (Exception ignored) {}

        for (ProviderInfo p : all) {
            if (disabled.contains(p.id)) continue;
            if (p.isStremioAddon) {
                // Installed & enabled Stremio subtitle add-ons (e.g. USS, SubSense) are enabled by default unless explicitly disabled
                out.add(p.id);
            } else if (explicitSaved.contains(p.id) || (SRC_SUBSOURCE.equals(p.id) && hasKey(context, p))) {
                out.add(p.id);
            }
        }
        if (out.isEmpty()) {
            out.add(SRC_OPENSUBTITLES_V3);
            out.add(SRC_OPENSUBTITLES_FREE);
        }
        return out;
    }

    public static boolean isSourceEnabled(Context context, String sourceId) {
        return enabledSources(context).contains(sourceId);
    }

    public static synchronized void setSourceEnabled(Context context, String sourceId, boolean enabled) {
        if (providerById(context, sourceId) == null) return;
        SharedPreferences prefs = sp(context);
        Set<String> disabled = readDisabledSources(prefs);
        Set<String> current = new LinkedHashSet<>(enabledSources(context));
        if (enabled) {
            current.add(sourceId);
            disabled.remove(sourceId);
        } else {
            current.remove(sourceId);
            disabled.add(sourceId);
        }
        if (current.isEmpty()) {
            current.add(SRC_OPENSUBTITLES_V3);
            disabled.remove(SRC_OPENSUBTITLES_V3);
        }
        saveEnabledAndDisabledSources(context, current, disabled);
    }

    public static synchronized void saveEnabledSources(Context context, Set<String> sources) {
        Set<String> safe = sources == null ? Collections.emptySet() : sources;
        Set<String> disabled = readDisabledSources(sp(context));
        for (ProviderInfo p : allProviders(context)) {
            if (safe.contains(p.id)) disabled.remove(p.id);
            else disabled.add(p.id);
        }
        saveEnabledAndDisabledSources(context, safe, disabled);
    }

    private static void saveEnabledAndDisabledSources(Context context, Set<String> sources, Set<String> disabled) {
        JSONArray arr = new JSONArray();
        if (sources != null) {
            for (String s : sources) {
                if (providerById(context, s) != null) arr.put(s);
            }
        }
        if (arr.length() == 0) arr.put(SRC_OPENSUBTITLES_V3);
        JSONArray disArr = new JSONArray();
        if (disabled != null) {
            for (String d : disabled) {
                if (d != null && !d.isBlank()) disArr.put(d);
            }
        }
        persist(context, sp(context).edit()
                .putString("enabled_sources", arr.toString())
                .putString("disabled_sources", disArr.toString())
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static String searchSelectionMode(Context context) {
        String mode = sp(context).getString("search_mode", MODE_ALL);
        return MODE_CUSTOM.equals(mode) ? MODE_CUSTOM : MODE_ALL;
    }

    public static Set<String> selectedSearchSources(Context context) {
        Set<String> enabled = enabledSources(context);
        if (!MODE_CUSTOM.equals(searchSelectionMode(context))) {
            return enabled;
        }
        String raw = sp(context).getString("selected_search_sources", null);
        Set<String> selected = new LinkedHashSet<>();
        if (raw != null) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String id = arr.optString(i, "").trim();
                    if (SRC_STREMIO_ADDONS.equals(id)) {
                        for (ProviderInfo p : installedStremioSubtitleProviders(context)) {
                            selected.add(p.id);
                        }
                    } else if (providerById(context, id) != null) {
                        selected.add(id);
                    }
                }
            } catch (Exception ignored) {}
        }
        return selected.isEmpty() ? enabled : selected;
    }

    public static void setSearchSelectionAll(Context context) {
        persist(context, sp(context).edit()
                .putString("search_mode", MODE_ALL)
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static void setSearchSelectionCustom(Context context, Set<String> sources) {
        if (sources == null || sources.isEmpty()) {
            setSearchSelectionAll(context);
            return;
        }
        JSONArray arr = new JSONArray();
        for (String s : sources) {
            if (providerById(context, s) != null) arr.put(s);
        }
        if (arr.length() == 0) {
            setSearchSelectionAll(context);
            return;
        }
        persist(context, sp(context).edit()
                .putString("search_mode", MODE_CUSTOM)
                .putString("selected_search_sources", arr.toString())
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static String searchSelectionSummary(Context context, boolean arabic) {
        if (!MODE_CUSTOM.equals(searchSelectionMode(context))) {
            int count = runnableSources(context, enabledSources(context)).size();
            return arabic
                    ? ("الكل (" + count + " مصادر مفعّلة)")
                    : ("All Enabled (" + count + " sources)");
        }
        Set<String> sel = selectedSearchSources(context);
        if (sel.size() == 1) {
            String first = sel.iterator().next();
            ProviderInfo p = providerById(context, first);
            return p != null ? p.name : first;
        }
        List<String> names = new ArrayList<>();
        for (String id : sel) {
            ProviderInfo p = providerById(context, id);
            if (p != null) names.add(p.name);
        }
        if (names.size() <= 2) return String.join(" + ", names);
        return arabic
                ? (names.size() + " مصادر محددة")
                : (names.size() + " selected sources");
    }

    public static Set<String> runnableSources(Context context, Set<String> requested) {
        Set<String> out = new LinkedHashSet<>();
        if (requested == null) return out;
        List<ProviderInfo> availableAddons = installedStremioSubtitleProviders(context);
        Set<String> activeAddonIds = new LinkedHashSet<>();
        for (ProviderInfo ap : availableAddons) activeAddonIds.add(ap.id);
        for (String id : requested) {
            if (SRC_STREMIO_ADDONS.equals(id)) {
                out.addAll(activeAddonIds);
                continue;
            }
            if (isStremioSubProviderId(id)) {
                if (activeAddonIds.contains(id)) out.add(id);
                continue;
            }
            ProviderInfo p = providerById(context, id);
            if (p != null && (p.keyless || hasKey(context, p))) {
                out.add(id);
            }
        }
        return out;
    }

    public static List<String> languagePriorities(Context context) {
        String raw = sp(context).getString("language_priorities", null);
        List<String> out = new ArrayList<>();
        if (raw != null) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String canon = canonicalLangName(arr.optString(i, ""));
                    if (!canon.isEmpty() && !out.contains(canon)) out.add(canon);
                }
            } catch (Exception ignored) {}
        }
        if (out.isEmpty()) {
            out.add("arabic");
            out.add("english");
        }
        return out;
    }

    public static void setLanguagePriorities(Context context, List<String> langs) {
        JSONArray arr = new JSONArray();
        Set<String> seen = new LinkedHashSet<>();
        if (langs != null) {
            for (String l : langs) {
                String c = canonicalLangName(l);
                if (!c.isEmpty() && seen.add(c)) arr.put(c);
            }
        }
        if (arr.length() == 0) {
            arr.put("arabic");
            arr.put("english");
        }
        persist(context, sp(context).edit()
                .putString("language_priorities", arr.toString())
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static String primaryLanguage(Context context) {
        List<String> list = languagePriorities(context);
        return list.isEmpty() ? "arabic" : list.get(0);
    }

    public static String secondaryLanguage(Context context) {
        SharedPreferences prefs = sp(context);
        if (prefs.contains("secondary_subtitle_language")) {
            return canonicalLangName(prefs.getString("secondary_subtitle_language", ""));
        }
        List<String> list = languagePriorities(context);
        return list.size() >= 2 ? list.get(1) : "";
    }

    public static synchronized void setPrimaryLanguage(Context context, String lang) {
        String canon = canonicalLangName(lang);
        if (canon.isEmpty()) canon = "arabic";
        List<String> list = new ArrayList<>(languagePriorities(context));
        list.remove(canon);
        list.add(0, canon);
        setLanguagePriorities(context, list);
    }

    public static void setSecondaryLanguage(Context context, String lang) {
        String canon = canonicalLangName(lang);
        persist(context, sp(context).edit()
                .putString("secondary_subtitle_language", canon)
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static final int SUB_MODE_AUTO = 0;
    public static final int SUB_MODE_MOVIE_SOURCE = 1;
    public static final int SUB_MODE_OFF = 2;
    public static final int SUB_MODE_EMBEDDED = 3;

    public static final int AUTO_PRIORITY_SOURCE_FIRST = 0;
    public static final int AUTO_PRIORITY_EMBEDDED_FIRST = 1;
    public static final int AUTO_PRIORITY_ONLINE_DIRECT = 2;

    public static final String PRIO_SOURCE = "source";
    public static final String PRIO_EMBEDDED = "embedded";
    public static final String PRIO_ONLINE = "online";

    public static int preferredSubtitleMode(Context context) {
        return Math.max(0, Math.min(3, sp(context).getInt("preferred_subtitle_mode", SUB_MODE_AUTO)));
    }

    public static void setPreferredSubtitleMode(Context context, int mode) {
        persist(context, sp(context).edit()
                .putInt("preferred_subtitle_mode", Math.max(0, Math.min(3, mode)))
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static String preferredSubtitleModeLabel(int mode, boolean arabic) {
        return switch (mode) {
            case SUB_MODE_MOVIE_SOURCE -> arabic ? "مجلد الفيلم والمدمجة" : "Movie Folder and Embedded";
            case SUB_MODE_EMBEDDED -> arabic ? "الترجمة المدمجة (داخل الفيديو)" : "Embedded Subtitles (Inside Video)";
            case SUB_MODE_OFF -> arabic ? "إيقاف الترجمة" : "Turn Off Subtitles";
            default -> arabic ? "اختيار تلقائي" : "Auto-Select";
        };
    }

    public record PrimarySelection(int mode, String language, List<String> sources) {}

    public static synchronized PrimarySelection primarySelection(Context context, int mode) {
        return new PrimarySelection(mode, primaryLanguage(context),
                primarySourceOrder(mode, autoPriorityOrder(context), autoSubtitlesEnabled(context)));
    }

    static List<String> primarySourceOrder(int mode, List<String> order, boolean onlineEnabled) {
        return switch (mode) {
            case SUB_MODE_OFF -> List.of();
            case SUB_MODE_EMBEDDED -> List.of(PRIO_EMBEDDED);
            case SUB_MODE_MOVIE_SOURCE -> withoutOnlineSource(order);
            default -> onlineEnabled ? Collections.unmodifiableList(new ArrayList<>(order))
                    : withoutOnlineSource(order);
        };
    }

    public static List<String> automaticSecondarySources(int primaryMode, List<String> order, boolean onlineEnabled) {
        return switch (primaryMode) {
            case SUB_MODE_OFF -> List.of();
            case SUB_MODE_EMBEDDED -> order.contains(PRIO_EMBEDDED) ? List.of(PRIO_EMBEDDED) : List.of();
            case SUB_MODE_MOVIE_SOURCE -> withoutOnlineSource(order);
            default -> onlineEnabled ? Collections.unmodifiableList(new ArrayList<>(order)) : withoutOnlineSource(order);
        };
    }

    private static List<String> withoutOnlineSource(List<String> order) {
        List<String> offline = new ArrayList<>(order);
        offline.remove(PRIO_ONLINE);
        return Collections.unmodifiableList(offline);
    }

    private static List<String> normalizePriorityOrder(List<String> rawOrder, int fallbackLegacyPrio) {
        List<String> valid = List.of(PRIO_SOURCE, PRIO_EMBEDDED, PRIO_ONLINE);
        List<String> out = new ArrayList<>(3);
        if (rawOrder != null) {
            for (String item : rawOrder) {
                if (item == null) continue;
                String clean = item.trim().toLowerCase(Locale.ROOT);
                if (valid.contains(clean) && !out.contains(clean)) {
                    out.add(clean);
                }
            }
        }
        if (out.isEmpty()) {
            return switch (fallbackLegacyPrio) {
                case AUTO_PRIORITY_EMBEDDED_FIRST -> List.of(PRIO_EMBEDDED, PRIO_SOURCE, PRIO_ONLINE);
                case AUTO_PRIORITY_ONLINE_DIRECT -> List.of(PRIO_ONLINE, PRIO_SOURCE, PRIO_EMBEDDED);
                default -> List.of(PRIO_SOURCE, PRIO_EMBEDDED, PRIO_ONLINE);
            };
        }
        for (String v : valid) {
            if (!out.contains(v)) out.add(v);
        }
        return Collections.unmodifiableList(out);
    }

    public static List<String> autoPriorityOrder(Context context) {
        SharedPreferences prefs = sp(context);
        int legacy = Math.max(0, Math.min(2, prefs.getInt("auto_select_priority", AUTO_PRIORITY_EMBEDDED_FIRST)));
        String raw = prefs.getString("auto_priority_order", null);
        if (raw == null || raw.isBlank()) {
            return normalizePriorityOrder(null, legacy);
        }
        return normalizePriorityOrder(Arrays.asList(raw.split(",")), legacy);
    }

    public static void setAutoPriorityOrder(Context context, List<String> order) {
        int legacyFallback = autoSelectPriority(context);
        List<String> norm = normalizePriorityOrder(order, legacyFallback);
        String first = norm.get(0);
        int mappedLegacy = PRIO_EMBEDDED.equals(first) ? AUTO_PRIORITY_EMBEDDED_FIRST
                : (PRIO_ONLINE.equals(first) ? AUTO_PRIORITY_ONLINE_DIRECT : AUTO_PRIORITY_SOURCE_FIRST);
        persist(context, sp(context).edit()
                .putString("auto_priority_order", String.join(",", norm))
                .putInt("auto_select_priority", mappedLegacy)
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public enum SecondarySource {
        AUTO, EMBEDDED, MOVIE_FOLDER, ONLINE
    }

    public enum SecondaryDefaultSource {
        AUTO, EMBEDDED, MOVIE_FOLDER, ONLINE, MOVIE_FOLDER_AND_EMBEDDED, OFF
    }

    private static SecondaryDefaultSource parseSecondaryDefaultSource(String value) {
        try {
            return SecondaryDefaultSource.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return SecondaryDefaultSource.AUTO;
        }
    }

    private static SecondarySource parseSecondarySource(String value) {
        try {
            return SecondarySource.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return SecondarySource.AUTO;
        }
    }

    public static SecondarySource secondarySource(Context context) {
        return parseSecondarySource(sp(context).getString("secondary_source", SecondarySource.AUTO.name()));
    }

    public static SecondaryDefaultSource secondaryDefaultSource(Context context) {
        return parseSecondaryDefaultSource(sp(context).getString("secondary_source", SecondarySource.AUTO.name()));
    }

    public static synchronized void migrateSecondarySource(Context context, String legacySource) {
        if (legacySource != null && !sp(context).contains("secondary_source")) {
            persist(context, sp(context).edit().putString("secondary_source", parseSecondarySource(legacySource).name()));
        }
    }

    public static void setSecondarySource(Context context, SecondarySource source) {
        setSecondaryDefaultSource(context, SecondaryDefaultSource.valueOf(source.name()));
    }

    public static void setSecondaryDefaultSource(Context context, SecondaryDefaultSource source) {
        persist(context, sp(context).edit().putString("secondary_source", source.name())
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static List<String> secondaryAutoPriorityOrder(Context context) {
        return readSecondaryOrder(sp(context).getString("secondary_auto_priority_order", ""));
    }

    private static List<String> readSecondaryOrder(String raw) {
        return normalizePriorityOrder(Arrays.asList(raw.split(",")), AUTO_PRIORITY_EMBEDDED_FIRST);
    }

    public static void setSecondaryAutoPriorityOrder(Context context, List<String> order) {
        List<String> normalized = normalizePriorityOrder(order, AUTO_PRIORITY_EMBEDDED_FIRST);
        persist(context, sp(context).edit().putString("secondary_auto_priority_order", String.join(",", normalized))
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static String secondaryPriorityOrderLabel(Context context, boolean arabic) {
        return formatPriorityOrder(secondaryAutoPriorityOrder(context), arabic);
    }

    public static String priorityItemLabel(String item, boolean arabic) {
        if (PRIO_EMBEDDED.equals(item)) return arabic ? "الترجمة المدمجة" : "Embedded Subtitles";
        if (PRIO_ONLINE.equals(item)) return arabic ? "الإنترنت" : "Internet";
        return arabic ? "ملفات مصدر الفيلم" : "Movie Source Files";
    }

    private static String priorityItemShortLabel(String item, boolean arabic) {
        if (PRIO_EMBEDDED.equals(item)) return arabic ? "المدمجة" : "Embedded";
        if (PRIO_ONLINE.equals(item)) return arabic ? "الإنترنت" : "Online";
        return arabic ? "مصدر الفيلم" : "Movie Source";
    }

    public static String autoPriorityOrderLabel(Context context, boolean arabic) {
        return formatPriorityOrder(autoPriorityOrder(context), arabic);
    }

    private static String formatPriorityOrder(List<String> ord, boolean arabic) {
        String sep = arabic ? " ← " : " → ";
        return "1. " + priorityItemLabel(ord.get(0), arabic)
                + sep + "2. " + priorityItemLabel(ord.get(1), arabic)
                + sep + "3. " + priorityItemLabel(ord.get(2), arabic);
    }

    public static int autoSelectPriority(Context context) {
        List<String> ord = autoPriorityOrder(context);
        String first = ord.get(0);
        if (PRIO_EMBEDDED.equals(first)) return AUTO_PRIORITY_EMBEDDED_FIRST;
        if (PRIO_ONLINE.equals(first)) return AUTO_PRIORITY_ONLINE_DIRECT;
        return AUTO_PRIORITY_SOURCE_FIRST;
    }

    public static void setAutoSelectPriority(Context context, int priority) {
        int clamped = Math.max(0, Math.min(2, priority));
        List<String> mapped = normalizePriorityOrder(null, clamped);
        setAutoPriorityOrder(context, mapped);
    }

    public static String autoSelectPriorityLabel(int priority, boolean arabic) {
        List<String> ord = normalizePriorityOrder(null, priority);
        String sep = arabic ? " ← " : " → ";
        return "1. " + priorityItemLabel(ord.get(0), arabic)
                + sep + "2. " + priorityItemLabel(ord.get(1), arabic)
                + sep + "3. " + priorityItemLabel(ord.get(2), arabic);
    }

    public static String autoSelectPriorityShortLabel(Context context, boolean arabic) {
        List<String> ord = autoPriorityOrder(context);
        String sep = arabic ? " ← " : " → ";
        return priorityItemShortLabel(ord.get(0), arabic)
                + sep + priorityItemShortLabel(ord.get(1), arabic)
                + sep + priorityItemShortLabel(ord.get(2), arabic);
    }

    public static boolean autoSubtitlesEnabled(Context context) {
        return sp(context).getBoolean("auto_subtitles_enabled", true);
    }

    public static void setAutoSubtitlesEnabled(Context context, boolean enabled) {
        persist(context, sp(context).edit()
                .putBoolean("auto_subtitles_enabled", enabled)
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static boolean dualSubtitlesEnabled(Context context) {
        return sp(context).getBoolean("dual_subtitles_enabled", false);
    }

    public static void setDualSubtitlesEnabled(Context context, boolean enabled) {
        persist(context, sp(context).edit()
                .putBoolean("dual_subtitles_enabled", enabled)
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static final int STACK_SECONDARY_ABOVE = 0;
    public static final int SPLIT_SECONDARY_TOP = 1;
    public static final int SPLIT_PRIMARY_TOP = 2;
    public static final int STACK_PRIMARY_ABOVE = 3;

    public static int dualSubPosition(Context context) {
        return legacySubtitleOrder(dualSubtitleOrder(context));
    }

    public static int dualSubtitleOrder(Context context) {
        SharedPreferences prefs = sp(context);
        return normalizeSubtitleOrder(prefs.getInt("dual_sub_order",
                prefs.getInt("dual_sub_position", STACK_SECONDARY_ABOVE)));
    }

    private static int normalizeSubtitleOrder(int value) {
        return value >= STACK_SECONDARY_ABOVE && value <= STACK_PRIMARY_ABOVE ? value : STACK_SECONDARY_ABOVE;
    }

    private static int legacySubtitleOrder(int value) {
        return value == STACK_PRIMARY_ABOVE ? STACK_SECONDARY_ABOVE : value;
    }

    public static void setDualSubPosition(Context context, int pos) {
        setDualSubtitleOrder(context, Math.max(0, Math.min(2, pos)));
    }

    public static void setDualSubtitleOrder(Context context, int order) {
        int value = normalizeSubtitleOrder(order);
        persist(context, sp(context).edit()
                .putInt("dual_sub_order", value)
                .putInt("dual_sub_position", legacySubtitleOrder(value))
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static final int MIN_TEXT_SIZE = 18;
    public static final int MAX_TEXT_SIZE = 80;
    public static final int DEFAULT_TEXT_SIZE = 36;

    /** Physical bottom-edge vertical position range (0 = protected bottom screen edge). */
    public static final int MIN_VPOS = 0;
    public static final int MAX_VPOS = 200;
    public static final int DEFAULT_VPOS = 0;

    /** Subtitle text size in scaled pixels (sp), also used by the phone sync payload. */
    public static int textSize(Context context) {
        return Math.max(MIN_TEXT_SIZE, Math.min(MAX_TEXT_SIZE, sp(context).getInt("text_size", DEFAULT_TEXT_SIZE)));
    }

    public static int vpos(Context context) {
        return clampVpos(sp(context).getInt("vpos", DEFAULT_VPOS));
    }

    public static int clampVpos(int vpos) {
        return Math.max(MIN_VPOS, Math.min(MAX_VPOS, vpos));
    }

    public static final int PRIMARY_ACCENT = 0xFFE5A93B;
    public static final int GOLD_SWATCH = 0xFFFBBF24;
    public static final int SECONDARY_ACCENT = 0xFF38BDF8;
    public static final int SECONDARY_BADGE_BACKGROUND = 0xFF16324F;
    public static final int SECONDARY_BORDER = 0x4D38BDF8;
    public static final int DEFAULT_TEXT_COLOR = GOLD_SWATCH;
    public static final int DEFAULT_TEXT_OPACITY = 100;
    public static final int DEFAULT_BG_COLOR = 0xFF0E0E12;
    public static final int DEFAULT_BG_OPACITY = 70;
    public static final int DEFAULT_OUTLINE_OPACITY = 100;

    public static int textColor(Context context) {
        return sp(context).getInt("text_color", DEFAULT_TEXT_COLOR) | 0xFF000000;
    }

    public static int textOpacity(Context context) {
        return normalizeOpacity(sp(context).getInt("text_opacity", 100));
    }

    public static final int[] TEXT_COLORS = {
            Color.WHITE, // White
            GOLD_SWATCH, // Gold #FBBF24
            0xFFFDE68A,  // Soft Yellow
            0xFF4DD0E1,  // Cyan
            0xFF34D399,  // Emerald
            0xFFA7F3D0,  // Mint
            0xFFF472B6,  // Pink
            0xFFFF9800,  // Orange
            0xFFF87171,  // Coral
            0xFFD4D4D8   // Silver
    };

    public static final int[] BG_COLORS = {
            0xFF0E0E12,  // Obsidian #0E0E12 (Default)
            0xFF1F2026,  // Charcoal
            0xFF0D1B2A,  // Midnight Navy
            0xFF231912,  // Dark Umber
            Color.BLACK  // Pure Black
    };

    public static final int[] OUTLINE_COLORS = {
            Color.BLACK, // Black (Default)
            Color.WHITE, // White
            0xFF374151,  // Dark Grey
            GOLD_SWATCH, // Gold #FBBF24
            0xFFF87171   // Coral
    };

    public static boolean isSameSubtitleColor(int actual, int swatch) {
        int a = actual | 0xFF000000;
        int s = swatch | 0xFF000000;
        if (a == s || (a == 0xFFE6E6E6 && s == Color.WHITE)) return true;
        if (s == GOLD_SWATCH && (a == PRIMARY_ACCENT || a == 0xFFE5B94C || a == 0xFFD4AF37)) return true;
        if (s == 0xFFFDE68A && (a == 0xFFFFD54F || a == Color.YELLOW || a == 0xFFFFE082)) return true;
        if (s == 0xFF4DD0E1 && (a == Color.CYAN || a == 0xFF00E5FF || a == SECONDARY_ACCENT || a == 0xFF64B5F6)) return true;
        if (s == 0xFF34D399 && (a == 0xFF81C784 || a == Color.GREEN)) return true;
        if (s == 0xFFFF9800 && a == 0xFFFB923C) return true;
        if (s == 0xFFF87171 && a == 0xFFFF8A80) return true;
        if (s == 0xFFD4D4D8 && a == 0xFFCFD8DC) return true;
        return false;
    }

    public static String textColorLabel(int color, boolean arabic) {
        if (isSameSubtitleColor(color, GOLD_SWATCH)) return arabic ? "ذهبي" : "Gold";
        if (isSameSubtitleColor(color, 0xFFFDE68A)) return arabic ? "أصفر ناعم" : "Soft Yellow";
        if (isSameSubtitleColor(color, 0xFF4DD0E1)) return arabic ? "سماوي" : "Cyan";
        if (isSameSubtitleColor(color, 0xFF34D399)) return arabic ? "زمردي" : "Emerald";
        if (isSameSubtitleColor(color, 0xFFA7F3D0)) return arabic ? "نعناعي" : "Mint";
        if (isSameSubtitleColor(color, 0xFFF472B6)) return arabic ? "وردي" : "Pink";
        if (isSameSubtitleColor(color, 0xFFFF9800)) return arabic ? "برتقالي" : "Orange";
        if (isSameSubtitleColor(color, 0xFFF87171)) return arabic ? "مرجاني" : "Coral";
        if (isSameSubtitleColor(color, 0xFFD4D4D8)) return arabic ? "فضي" : "Silver";
        return arabic ? "أبيض" : "White";
    }

    public static int bgColor(Context context) {
        return normalizeBgColor(sp(context).getInt("bg_color", DEFAULT_BG_COLOR));
    }

    public static int normalizeBgColor(int color) {
        int opaque = color | 0xFF000000;
        for (int swatch : BG_COLORS) {
            if (isSameBgColor(opaque, swatch)) return swatch;
        }
        return DEFAULT_BG_COLOR;
    }

    public static boolean isSameBgColor(int actual, int swatch) {
        return (actual | 0xFF000000) == (swatch | 0xFF000000);
    }

    public static String bgColorLabel(int color, boolean arabic) {
        if (isSameBgColor(color, 0xFF1F2026)) return arabic ? "فحمي" : "Charcoal";
        if (isSameBgColor(color, 0xFF0D1B2A)) return arabic ? "كحلي ليلي" : "Midnight Navy";
        if (isSameBgColor(color, 0xFF231912)) return arabic ? "بني داكن" : "Dark Umber";
        if (isSameBgColor(color, Color.BLACK)) return arabic ? "أسود خالص" : "Pure Black";
        return arabic ? "أوبسيديان" : "Obsidian";
    }

    public static boolean opaqueBg(Context context) {
        return sp(context).getBoolean("opaque_bg", false);
    }

    public static int bgOpacity(Context context) {
        return normalizeBgOpacity(sp(context).getInt("bg_opacity", 70));
    }

    public static int effectiveBgOpacity(Context context) {
        return opaqueBg(context) ? bgOpacity(context) : 0;
    }

    /** Clamps opacity to 0..100 in clean 10% increments (0, 10, 20, ..., 100). */
    public static int normalizeOpacity(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        return Math.max(0, Math.min(100, Math.round(clamped / 10f) * 10));
    }

    /** Clamps background opacity to 0..100 in clean 10% increments (0, 10, 20, ..., 100). */
    public static int normalizeBgOpacity(int percent) {
        return normalizeOpacity(percent);
    }

    public static int stepBgOpacity(int currentPercent, int deltaPercent) {
        return normalizeBgOpacity(normalizeBgOpacity(currentPercent) + deltaPercent);
    }

    public static int nextBgOpacity(int currentPercent) {
        int next = normalizeBgOpacity(currentPercent) + 10;
        return next > 100 ? 0 : next;
    }

    public static int applyColorOpacity(int rgbColor, int opacityPercent) {
        int clamped = normalizeOpacity(opacityPercent);
        if (clamped <= 0) return Color.TRANSPARENT;
        int alpha = Math.round(255f * clamped / 100f);
        return (rgbColor & 0x00FFFFFF) | (alpha << 24);
    }

    /** Dims bright subtitle luminance during HDR10 / HLG / Dolby Vision playback to prevent dark-scene glare. */
    public static int applyHdrDimmer(int argbColor, boolean active) {
        if (!active) return argbColor;
        int alpha = Color.alpha(argbColor);
        if (alpha == 0) return argbColor;
        int r = Color.red(argbColor);
        int g = Color.green(argbColor);
        int b = Color.blue(argbColor);
        double lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0;
        if (lum <= 0.22) return argbColor;
        float factor = 0.68f;
        return Color.argb(alpha,
                Math.max(0, Math.min(255, Math.round(r * factor))),
                Math.max(0, Math.min(255, Math.round(g * factor))),
                Math.max(0, Math.min(255, Math.round(b * factor))));
    }

    public static int bgColorWithOpacity(boolean enabled, int opacityPercent) {
        return bgColorWithOpacity(enabled, DEFAULT_BG_COLOR, opacityPercent);
    }

    public static int bgColorWithOpacity(boolean enabled, int bgColor, int opacityPercent) {
        if (!enabled) return Color.TRANSPARENT;
        int clamped = normalizeBgOpacity(opacityPercent);
        if (clamped <= 0) return Color.TRANSPARENT;
        return applyColorOpacity(normalizeBgColor(bgColor), clamped);
    }

    public static int outlineLevel(Context context) {
        return Math.max(0, Math.min(3, sp(context).getInt("outline_level", 0)));
    }

    public static int outlineOpacity(Context context) {
        return normalizeOpacity(sp(context).getInt("outline_opacity", 100));
    }

    public static int nextOutlineLevel(int currentLevel) {
        return (Math.max(0, Math.min(3, currentLevel)) + 1) % 4;
    }

    public static float outlineStrokeDp(int level) {
        return switch (Math.max(0, Math.min(3, level))) {
            case 1 -> 2.0f;
            case 2 -> 3.6f;
            case 3 -> 5.4f;
            default -> 0f;
        };
    }

    public static String outlineLevelLabel(int level, boolean arabic) {
        return switch (Math.max(0, Math.min(3, level))) {
            case 1 -> arabic ? "رفيع" : "Thin";
            case 2 -> arabic ? "متوسط" : "Medium";
            case 3 -> arabic ? "عريض" : "Bold";
            default -> arabic ? "بدون إطار" : "None";
        };
    }

    public static int outlineColor(Context context) {
        return normalizeOutlineColor(sp(context).getInt("outline_color", Color.BLACK));
    }

    public static int normalizeOutlineColor(int color) {
        for (int c : OUTLINE_COLORS) {
            if (isSameOutlineColor(color, c)) return c;
        }
        return (color | 0xff000000);
    }

    public static boolean isSameOutlineColor(int actual, int swatch) {
        int a = actual | 0xff000000;
        int s = swatch | 0xff000000;
        if (a == s) return true;
        if (s == GOLD_SWATCH && (a == PRIMARY_ACCENT || a == 0xffe5b94c || a == 0xffd4af37)) return true;
        if (s == 0xFFF87171 && a == 0xFFFF8A80) return true;
        if (s == 0xFF374151 && a == 0xFF1E3A8A) return true;
        return false;
    }

    public static int nextOutlineColor(int currentColor) {
        for (int i = 0; i < OUTLINE_COLORS.length; i++) {
            if (isSameOutlineColor(currentColor, OUTLINE_COLORS[i])) {
                return OUTLINE_COLORS[(i + 1) % OUTLINE_COLORS.length];
            }
        }
        return OUTLINE_COLORS[0];
    }

    public static String outlineColorLabel(int color, boolean arabic) {
        if (isSameOutlineColor(color, Color.WHITE)) return arabic ? "أبيض" : "White";
        if (isSameOutlineColor(color, 0xff374151)) return arabic ? "رمادي داكن" : "Dark Grey";
        if (isSameOutlineColor(color, GOLD_SWATCH)) return arabic ? "ذهبي" : "Gold";
        if (isSameOutlineColor(color, 0xfff87171)) return arabic ? "مرجاني" : "Coral";
        return arabic ? "أسود" : "Black";
    }

    public static boolean boldText(Context context) {
        return sp(context).getBoolean("bold_text", false);
    }

    public static void setBoldText(Context context, boolean enabled) {
        persist(context, sp(context).edit()
                .putBoolean("bold_text", enabled)
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static boolean removeSdh(Context context) {
        return sp(context).getBoolean("remove_sdh", false);
    }

    public static void setRemoveSdh(Context context, boolean enabled) {
        persist(context, sp(context).edit()
                .putBoolean("remove_sdh", enabled)
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static boolean hdrDimmer(Context context) {
        return sp(context).getBoolean("hdr_dimmer", false);
    }

    public static void setHdrDimmer(Context context, boolean enabled) {
        persist(context, sp(context).edit()
                .putBoolean("hdr_dimmer", enabled)
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static String appearanceSummary(Context context, boolean arabic) {
        int sz = textSize(context);
        String col = textColorLabel(textColor(context), arabic) + " " + textOpacity(context) + "%";
        int bgOp = effectiveBgOpacity(context);
        int outLvl = outlineLevel(context);
        String outDesc = outLvl > 0
                ? (outlineLevelLabel(outLvl, arabic) + " · " + outlineColorLabel(outlineColor(context), arabic)
                    + " " + outlineOpacity(context) + "%")
                : outlineLevelLabel(0, arabic);
        String bgDesc = bgOp > 0
                ? (bgColorLabel(bgColor(context), arabic) + " " + bgOp + "%")
                : (arabic ? "شفافة 0%" : "Transparent 0%");
        return (arabic ? "اللون: " : "Color: ") + col
                + " · " + (arabic ? "الحجم: " : "Size: ") + sz
                + " · " + (arabic ? "الخلفية: " : "BG: ") + bgDesc
                + " · " + (arabic ? "الإطار: " : "Outline: ") + outDesc;
    }

    public static long defaultDelayMs(Context context) {
        return sp(context).getLong("default_delay_ms", 0L);
    }

    public static synchronized void saveAppearance(Context context, int size, int vpos, int color, boolean opaqueBg, long delayMs) {
        saveAppearance(context, size, vpos, color, opaqueBg, bgOpacity(context), outlineLevel(context), outlineColor(context), delayMs);
    }

    public static synchronized void saveAppearance(Context context, int size, int vpos, int color, boolean opaqueBg,
                                      int bgOpacityPercent, int outlineLevel, long delayMs) {
        saveAppearance(context, size, vpos, color, opaqueBg, bgOpacityPercent, outlineLevel, outlineColor(context), delayMs);
    }

    public static synchronized void saveAppearance(Context context, int size, int vpos, int color, boolean opaqueBg,
                                      int bgOpacityPercent, int outlineLevel, int outlineColor, long delayMs) {
        Appearance current = appearance(context);
        Appearance updated = new Appearance(
                size, vpos, color, current.textOpacity(),
                opaqueBg, current.bgColor(), bgOpacityPercent,
                outlineLevel, outlineColor, current.outlineOpacity(),
                current.boldText(), current.removeSdh(), current.hdrDimmer());
        saveUnifiedAppearance(context, updated, delayMs);
    }

    public static synchronized void saveUnifiedAppearance(Context context, Appearance style, long delayMs) {
        SharedPreferences.Editor ed = sp(context).edit();
        writeUnifiedAppearance(ed, style)
                .putLong("default_delay_ms", Math.max(-30000L, Math.min(30000L, delayMs)))
                .putLong("updated_at", System.currentTimeMillis());
        persist(context, ed);
    }

    public record Appearance(int size, int vpos, int color, int textOpacity,
                             boolean opaqueBg, int bgColor, int bgOpacity,
                             int outline, int outlineColor, int outlineOpacity,
                             boolean boldText, boolean removeSdh, boolean hdrDimmer) {
        public Appearance(int size, int vpos, int color, boolean opaqueBg,
                          int bgOpacity, int outline, int outlineColor) {
            this(size, vpos, color, 100, opaqueBg, DEFAULT_BG_COLOR, bgOpacity,
                    outline, outlineColor, 100, false, false, false);
        }

        public Appearance {
            size = Math.max(MIN_TEXT_SIZE, Math.min(MAX_TEXT_SIZE, size));
            vpos = clampVpos(vpos);
            color = color | 0xFF000000;
            textOpacity = normalizeOpacity(textOpacity);
            bgColor = normalizeBgColor(bgColor);
            bgOpacity = normalizeBgOpacity(bgOpacity);
            outline = Math.max(0, Math.min(3, outline));
            outlineColor = normalizeOutlineColor(outlineColor);
            outlineOpacity = normalizeOpacity(outlineOpacity);
        }

        public int effectiveBgOpacity() {
            return opaqueBg ? bgOpacity : 0;
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("text_size", size);
                obj.put("vpos", vpos);
                obj.put("text_color", color);
                obj.put("text_opacity", textOpacity);
                obj.put("opaque_bg", opaqueBg);
                obj.put("bg_color", bgColor);
                obj.put("bg_opacity", bgOpacity);
                obj.put("outline_level", outline);
                obj.put("outline_thickness", outline);
                obj.put("outline_color", outlineColor);
                obj.put("outline_opacity", outlineOpacity);
                obj.put("bold_text", boldText);
                obj.put("remove_sdh", removeSdh);
                obj.put("hdr_dimmer", hdrDimmer);
            } catch (Exception ignored) {}
            return obj;
        }

        public static Appearance fromJson(JSONObject obj, Appearance fallback) {
            Appearance base = fallback != null ? fallback : appearancePreset(-1, false);
            if (obj == null) return base;
            int sz = obj.optInt("text_size", base.size());
            int vp = obj.optInt("vpos", base.vpos());
            int col = obj.optInt("text_color", base.color());
            int tOp = obj.optInt("text_opacity", base.textOpacity());
            int bCol = obj.optInt("bg_color", base.bgColor());
            int bOp = obj.optInt("bg_opacity", base.bgOpacity());
            boolean oBg = obj.has("opaque_bg") ? obj.optBoolean("opaque_bg", base.opaqueBg())
                    : (obj.has("bg_opacity") ? bOp > 0 : base.opaqueBg());
            int outLvl = obj.has("outline_level") ? obj.optInt("outline_level", base.outline())
                    : obj.optInt("outline_thickness", base.outline());
            int outCol = obj.optInt("outline_color", base.outlineColor());
            int outOp = obj.optInt("outline_opacity", base.outlineOpacity());
            boolean bold = obj.optBoolean("bold_text", base.boldText());
            boolean sdh = obj.optBoolean("remove_sdh", base.removeSdh());
            boolean hdr = obj.optBoolean("hdr_dimmer", base.hdrDimmer());
            return new Appearance(sz, vp, col, tOp, oBg, bCol, bOp, outLvl, outCol, outOp, bold, sdh, hdr);
        }
    }

    public static Appearance appearance(Context context) {
        return new Appearance(
                textSize(context), vpos(context), textColor(context), textOpacity(context),
                opaqueBg(context), bgColor(context), bgOpacity(context),
                outlineLevel(context), outlineColor(context), outlineOpacity(context),
                boldText(context), removeSdh(context), hdrDimmer(context));
    }

    /** Unified appearance applies identically to both Primary and Secondary subtitle tracks. */
    public static Appearance appearance(Context context, boolean secondary) {
        return appearance(context);
    }

    public static synchronized void saveAppearance(Context context, Appearance style) {
        saveUnifiedAppearance(context, style, defaultDelayMs(context));
    }

    public static synchronized void saveAppearance(Context context, boolean secondary, Appearance style) {
        saveUnifiedAppearance(context, style, defaultDelayMs(context));
    }

    public static synchronized void migrateSecondarySize(Context context, int legacySize) {
        SharedPreferences prefs = sp(context);
        if (legacySize > 0 && !prefs.contains("secondary_size")) {
            persist(context, prefs.edit().putInt("secondary_size", Math.max(MIN_TEXT_SIZE, Math.min(MAX_TEXT_SIZE, legacySize))));
        }
    }

    private static SharedPreferences.Editor writeUnifiedAppearance(SharedPreferences.Editor edit, Appearance style) {
        return edit
                .putInt("text_size", style.size())
                .putInt("vpos", style.vpos())
                .putInt("text_color", style.color())
                .putInt("text_opacity", style.textOpacity())
                .putBoolean("opaque_bg", style.opaqueBg())
                .putInt("bg_color", style.bgColor())
                .putInt("bg_opacity", style.bgOpacity())
                .putInt("outline_level", style.outline())
                .putInt("outline_color", style.outlineColor())
                .putInt("outline_opacity", style.outlineOpacity())
                .putBoolean("bold_text", style.boldText())
                .putBoolean("remove_sdh", style.removeSdh())
                .putBoolean("hdr_dimmer", style.hdrDimmer())
                // Mirror secondary keys identically so any legacy reader sees the same unified source of truth
                .putInt("secondary_size", style.size())
                .putInt("secondary_vpos", style.vpos())
                .putInt("secondary_color", style.color())
                .putInt("secondary_text_opacity", style.textOpacity())
                .putBoolean("secondary_opaque_bg", style.opaqueBg())
                .putInt("secondary_bg_color", style.bgColor())
                .putInt("secondary_bg_opacity", style.bgOpacity())
                .putInt("secondary_outline", style.outline())
                .putInt("secondary_outline_color", style.outlineColor())
                .putInt("secondary_outline_opacity", style.outlineOpacity());
    }

    public static String[] appearancePresetLabels(boolean arabic) {
        return arabic ? new String[]{"ذهبي سينمائي (الافتراضي)", "أبيض سينمائي", "تباين عالٍ مع خلفية", "حدود واضحة"}
                : new String[]{"Cinema Gold (Default)", "Cinema White", "High Contrast Pill", "Clean Outline"};
    }

    public static Appearance appearancePreset(int index, boolean secondary) {
        return appearancePreset(index);
    }

    public static Appearance appearancePreset(int index) {
        return switch (index) {
            case 0 -> new Appearance(DEFAULT_TEXT_SIZE, DEFAULT_VPOS, GOLD_SWATCH, 100,
                    false, DEFAULT_BG_COLOR, 70, 0, Color.BLACK, 100, false, false, false);
            case 1 -> new Appearance(DEFAULT_TEXT_SIZE, DEFAULT_VPOS, Color.WHITE, 100,
                    false, DEFAULT_BG_COLOR, 70, 1, Color.BLACK, 100, false, false, false);
            case 2 -> new Appearance(DEFAULT_TEXT_SIZE + 4, DEFAULT_VPOS, Color.WHITE, 100,
                    true, DEFAULT_BG_COLOR, 80, 2, Color.BLACK, 100, true, false, false);
            case 3 -> new Appearance(DEFAULT_TEXT_SIZE, DEFAULT_VPOS, Color.WHITE, 100,
                    false, DEFAULT_BG_COLOR, 70, 2, Color.BLACK, 100, false, false, false);
            default -> new Appearance(DEFAULT_TEXT_SIZE, DEFAULT_VPOS, DEFAULT_TEXT_COLOR, 100,
                    false, DEFAULT_BG_COLOR, 70, 0, Color.BLACK, 100, false, false, false);
        };
    }

    public static void changeSecondaryAppearance(Context context, String action, int value) {
        changeAppearance(context, false, action, value);
    }

    public record SubtitleFont(String id, String name) {}

    public static final String SYSTEM_SUBTITLE_FONT = "system";

    private static String subtitleFontKey(boolean secondary) {
        return secondary ? "secondary_subtitle_font" : "primary_subtitle_font";
    }

    /** Unified subtitle font applied uniformly across both Primary and Secondary tracks. */
    public static SubtitleFont subtitleFont(Context context) {
        SharedPreferences prefs = sp(context);
        String key = subtitleFontKey(false);
        return normalizeSubtitleFont(prefs.getString(key, SYSTEM_SUBTITLE_FONT), prefs.getString(key + "_name", ""));
    }

    public static SubtitleFont subtitleFont(Context context, boolean secondary) {
        return subtitleFont(context);
    }

    private static SubtitleFont normalizeSubtitleFont(String id, String name) {
        if (id == null || !(id.matches("[a-z_]+\\.ttf") || id.matches("custom:[a-f0-9]{64}\\.(ttf|otf)"))) {
            return new SubtitleFont(SYSTEM_SUBTITLE_FONT, "");
        }
        String clean = name == null ? "" : name.replaceAll("[\\p{Cc}\\p{Cf}]", "").trim();
        return new SubtitleFont(id, clean.length() <= 128 ? clean : clean.substring(0, 128));
    }

    public static void setSubtitleFont(Context context, SubtitleFont font) {
        setSubtitleFont(context, false, font);
    }

    public static void setSubtitleFont(Context context, boolean secondary, SubtitleFont font) {
        SubtitleFont value = normalizeSubtitleFont(font.id(), font.name());
        String pKey = subtitleFontKey(false);
        String sKey = subtitleFontKey(true);
        persist(context, sp(context).edit()
                .putString(pKey, value.id()).putString(pKey + "_name", value.name())
                .putString(sKey, value.id()).putString(sKey + "_name", value.name())
                .putLong("updated_at", System.currentTimeMillis()));
    }

    public static void resetAppearanceDefaults(Context context) {
        Appearance defaults = appearancePreset(-1);
        String pKey = subtitleFontKey(false);
        String sKey = subtitleFontKey(true);
        SharedPreferences.Editor edit = writeUnifiedAppearance(sp(context).edit(), defaults)
                .putString(pKey, SYSTEM_SUBTITLE_FONT).remove(pKey + "_name")
                .putString(sKey, SYSTEM_SUBTITLE_FONT).remove(sKey + "_name")
                .putLong("updated_at", System.currentTimeMillis());
        persist(context, edit);
    }

    public static void resetPrimaryAppearanceDefaults(Context context) {
        resetAppearanceDefaults(context);
    }

    public static void resetSecondaryAppearanceDefaults(Context context) {
        resetAppearanceDefaults(context);
    }

    public static synchronized void changeAppearance(Context context, boolean secondary, String action, int value) {
        Appearance old = appearance(context);
        int size = old.size();
        int position = old.vpos();
        int color = old.color();
        int textOpacity = old.textOpacity();
        boolean background = old.opaqueBg();
        int bgColor = old.bgColor();
        int opacity = old.bgOpacity();
        int outline = old.outline();
        int outlineColor = old.outlineColor();
        int outlineOpacity = old.outlineOpacity();
        boolean bold = old.boldText();
        boolean sdh = old.removeSdh();
        boolean hdr = old.hdrDimmer();
        switch (action) {
            case "size" -> size += value;
            case "size_set" -> size = value;
            case "position" -> position += value;
            case "position_set" -> position = value;
            case "color" -> color = value;
            case "text_opacity" -> textOpacity = normalizeOpacity(value);
            case "background" -> {
                background = !background;
                if (background && opacity == 0) opacity = 70;
            }
            case "bg_color" -> bgColor = normalizeBgColor(value);
            case "bg_opacity" -> {
                opacity = value >= 0 ? normalizeBgOpacity(value) : nextBgOpacity(background ? opacity : 0);
                background = opacity > 0;
            }
            case "outline", "outline_thickness" -> outline = value >= 0
                    ? Math.max(0, Math.min(3, value)) : nextOutlineLevel(outline);
            case "outline_color" -> {
                outlineColor = value;
                if (outline == 0) outline = 2;
            }
            case "outline_opacity" -> outlineOpacity = normalizeOpacity(value);
            case "bold", "bold_text" -> bold = value < 0 ? !bold : (value != 0);
            case "remove_sdh" -> sdh = value < 0 ? !sdh : (value != 0);
            case "hdr_dimmer" -> hdr = value < 0 ? !hdr : (value != 0);
            case "reset" -> {
                resetAppearanceDefaults(context);
                return;
            }
            default -> { return; }
        }
        saveAppearance(context, new Appearance(
                size, position, color, textOpacity,
                background, bgColor, opacity,
                outline, outlineColor, outlineOpacity,
                bold, sdh, hdr));
    }

    private static JSONObject subtitleTrackChoices(Context context) {
        try {
            return new JSONObject(sp(context).getString("subtitle_track_choices", "{}"));
        } catch (org.json.JSONException ignored) {
            return new JSONObject();
        }
    }

    public static String subtitleTrackChoice(Context context, String mediaKey, boolean secondary) {
        JSONObject entry = subtitleTrackChoices(context).optJSONObject(mediaKey + (secondary ? ":secondary" : ":primary"));
        return entry == null ? "" : entry.optString("choice");
    }

    public static synchronized void setSubtitleTrackChoice(Context context, String mediaKey, boolean secondary, String choice) {
        long now = System.currentTimeMillis();
        JSONObject choices = subtitleTrackChoices(context);
        try {
            choices.put(mediaKey + (secondary ? ":secondary" : ":primary"),
                    new JSONObject().put("choice", choice).put("at", now));
            persist(context, sp(context).edit().putString("subtitle_track_choices", choices.toString()).putLong("updated_at", now));
        } catch (org.json.JSONException ignored) {}
    }

    public static long updatedAt(Context context) {
        return sp(context).getLong("updated_at", 0L);
    }

    /** Exports full unified subtitle preferences as JSON for TV <-> Phone sync. */
    public static JSONObject exportSyncJson(Context context) {
        JSONObject obj = new JSONObject();
        try {
            JSONArray subAddons = new JSONArray();
            for (ProviderInfo p : installedStremioSubtitleProviders(context)) {
                subAddons.put(new JSONObject()
                        .put("provider_id", p.id)
                        .put("addon_id", p.id.substring(PREFIX_STREMIO_SUB.length()))
                        .put("name", p.name)
                        .put("manifest_url", p.addonManifestUrl)
                        .put("base_url", p.addonBaseUrl)
                        .put("addon_enabled", true));
            }
            obj.put("stremio_subtitle_addons", subAddons);
            JSONArray enArr = new JSONArray();
            for (String s : enabledSources(context)) enArr.put(s);
            obj.put("enabled_sources", enArr);
            JSONArray disArr = new JSONArray();
            for (String d : readDisabledSources(sp(context))) disArr.put(d);
            obj.put("disabled_sources", disArr);
            obj.put("search_mode", searchSelectionMode(context));
            JSONArray selArr = new JSONArray();
            for (String s : selectedSearchSources(context)) selArr.put(s);
            obj.put("selected_search_sources", selArr);
            JSONArray langArr = new JSONArray();
            for (String l : languagePriorities(context)) langArr.put(l);
            obj.put("language_priorities", langArr);
            obj.put("secondary_subtitle_language", secondaryLanguage(context));
            obj.put("preferred_subtitle_mode", preferredSubtitleMode(context));
            obj.put("auto_subtitles_enabled", autoSubtitlesEnabled(context));
            obj.put("auto_select_priority", autoSelectPriority(context));
            obj.put("auto_priority_order", String.join(",", autoPriorityOrder(context)));
            obj.put("secondary_source", secondaryDefaultSource(context).name());
            obj.put("secondary_auto_priority_order", String.join(",", secondaryAutoPriorityOrder(context)));
            obj.put("dual_subtitles_enabled", dualSubtitlesEnabled(context));
            obj.put("dual_sub_position", dualSubPosition(context));
            obj.put("dual_sub_order", dualSubtitleOrder(context));
            SubtitleFont unifiedFont = subtitleFont(context);
            for (boolean secondaryFont : new boolean[]{false, true}) {
                String key = subtitleFontKey(secondaryFont);
                obj.put(key, unifiedFont.id());
                obj.put(key + "_name", unifiedFont.name());
            }
            Appearance unified = appearance(context);
            obj.put("text_size", unified.size());
            obj.put("vpos", unified.vpos());
            obj.put("text_color", unified.color());
            obj.put("text_opacity", unified.textOpacity());
            obj.put("opaque_bg", unified.opaqueBg());
            obj.put("bg_color", unified.bgColor());
            obj.put("bg_opacity", unified.bgOpacity());
            obj.put("outline_level", unified.outline());
            obj.put("outline_thickness", unified.outline());
            obj.put("outline_color", unified.outlineColor());
            obj.put("outline_opacity", unified.outlineOpacity());
            obj.put("bold_text", unified.boldText());
            obj.put("remove_sdh", unified.removeSdh());
            obj.put("hdr_dimmer", unified.hdrDimmer());
            obj.put("secondarySize", unified.size());
            obj.put("secondaryVpos", unified.vpos());
            obj.put("secondaryColor", unified.color());
            obj.put("secondaryTextOpacity", unified.textOpacity());
            obj.put("secondaryOpaqueBg", unified.opaqueBg());
            obj.put("secondaryBgColor", unified.bgColor());
            obj.put("secondaryBgOpacity", unified.bgOpacity());
            obj.put("secondaryOutline", unified.outline());
            obj.put("secondaryOutlineColor", unified.outlineColor());
            obj.put("secondaryOutlineOpacity", unified.outlineOpacity());
            JSONObject tracks = subtitleTrackChoices(context);
            if (tracks.length() > 0) obj.put("subtitle_track_choices", tracks);
            obj.put("default_delay_ms", defaultDelayMs(context));
            obj.put("updated_at", updatedAt(context));
        } catch (Exception ignored) {}
        return obj;
    }

    /** Alias for {@link #exportSyncJson(Context)} used by unified backup & settings serialization. */
    public static JSONObject toJson(Context context) {
        return exportSyncJson(context);
    }

    /** Alias for {@link #importSyncJson(Context, JSONObject, boolean)} used by unified backup & settings deserialization. */
    public static boolean fromJson(Context context, JSONObject obj, boolean force) {
        return importSyncJson(context, obj, force);
    }

    /**
     * Imports a remote TV <-> Phone subtitle config snapshot.
     * When {@code force} is false, applies only if remote {@code updated_at} is newer or local has never been modified.
     */
    public static synchronized boolean importSyncJson(Context context, JSONObject obj, boolean force) {
        if (context == null || obj == null) return false;
        // Always refresh remote dedicated Stremio subtitle add-on descriptors when provided
        JSONArray incomingSubAddons = obj.optJSONArray("stremio_subtitle_addons");
        boolean updatedAddons = false;
        if (incomingSubAddons != null) {
            JSONArray filtered = new JSONArray();
            for (int i = 0; i < incomingSubAddons.length(); i++) {
                JSONObject o = incomingSubAddons.optJSONObject(i);
                if (o == null || !o.optBoolean("addon_enabled", true)) continue;
                String aId = o.optString("addon_id", "").trim();
                String mUrl = o.optString("manifest_url", "").trim();
                String nm = o.optString("name", "").trim();
                int mask = o.optInt("resources_mask", -1);
                if (StremioAddons.isDedicatedSubtitleDescriptor(aId, mUrl, nm, mask, true)) {
                    filtered.put(o);
                }
            }
            String descriptors = filtered.toString();
            SharedPreferences prefs = sp(context);
            updatedAddons = !descriptors.equals(prefs.getString("synced_stremio_sub_addons", "[]"));
            if (updatedAddons) persist(context, prefs.edit().putString("synced_stremio_sub_addons", descriptors));
        }
        long remoteTs = obj.optLong("updated_at", 0L);
        long localTs = updatedAt(context);
        if (!force && localTs > 0L && remoteTs <= localTs) {
            return updatedAddons;
        }
        SharedPreferences.Editor ed = sp(context).edit();
        JSONArray disArr = obj.optJSONArray("disabled_sources");
        if (disArr != null) {
            JSONArray cleanDis = new JSONArray();
            for (int i = 0; i < disArr.length(); i++) {
                String id = disArr.optString(i, "").trim();
                if (!id.isEmpty()) cleanDis.put(id);
            }
            ed.putString("disabled_sources", cleanDis.toString());
        }
        JSONArray enArr = obj.optJSONArray("enabled_sources");
        if (enArr != null && enArr.length() > 0) {
            JSONArray clean = new JSONArray();
            for (int i = 0; i < enArr.length(); i++) {
                String id = enArr.optString(i, "").trim();
                if (providerById(context, id) != null) clean.put(id);
            }
            if (clean.length() > 0) ed.putString("enabled_sources", clean.toString());
        }
        if (obj.has("search_mode")) {
            String m = obj.optString("search_mode", MODE_ALL);
            ed.putString("search_mode", MODE_CUSTOM.equals(m) ? MODE_CUSTOM : MODE_ALL);
        }
        JSONArray selArr = obj.optJSONArray("selected_search_sources");
        if (selArr != null) {
            JSONArray clean = new JSONArray();
            for (int i = 0; i < selArr.length(); i++) {
                String id = selArr.optString(i, "").trim();
                if (providerById(context, id) != null) clean.put(id);
            }
            ed.putString("selected_search_sources", clean.toString());
        }
        JSONArray langArr = obj.optJSONArray("language_priorities");
        if (langArr != null && langArr.length() > 0) {
            JSONArray clean = new JSONArray();
            Set<String> seen = new LinkedHashSet<>();
            for (int i = 0; i < langArr.length(); i++) {
                String c = canonicalLangName(langArr.optString(i, ""));
                if (!c.isEmpty() && seen.add(c)) clean.put(c);
            }
            if (clean.length() > 0) ed.putString("language_priorities", clean.toString());
        }
        if (obj.has("secondary_subtitle_language")) {
            ed.putString("secondary_subtitle_language", canonicalLangName(obj.optString("secondary_subtitle_language", "")));
        }
        if (obj.has("preferred_subtitle_mode")) {
            ed.putInt("preferred_subtitle_mode", Math.max(0, Math.min(3, obj.optInt("preferred_subtitle_mode", SUB_MODE_AUTO))));
        }
        if (obj.has("auto_subtitles_enabled")) ed.putBoolean("auto_subtitles_enabled", obj.optBoolean("auto_subtitles_enabled", true));
        if (obj.has("auto_select_priority")) ed.putInt("auto_select_priority", Math.max(0, Math.min(2, obj.optInt("auto_select_priority", AUTO_PRIORITY_SOURCE_FIRST))));
        if (obj.has("auto_priority_order")) {
            String rawOrd = obj.optString("auto_priority_order", "");
            if (!rawOrd.isBlank()) {
                List<String> normOrd = normalizePriorityOrder(Arrays.asList(rawOrd.split(",")),
                        obj.optInt("auto_select_priority", AUTO_PRIORITY_SOURCE_FIRST));
                ed.putString("auto_priority_order", String.join(",", normOrd));
            }
        }
        if (obj.has("secondary_source")) {
            ed.putString("secondary_source", parseSecondaryDefaultSource(obj.optString("secondary_source")).name());
        }
        if (obj.has("secondary_auto_priority_order")) {
            ed.putString("secondary_auto_priority_order",
                    String.join(",", readSecondaryOrder(obj.optString("secondary_auto_priority_order"))));
        }
        if (obj.has("dual_subtitles_enabled")) ed.putBoolean("dual_subtitles_enabled", obj.optBoolean("dual_subtitles_enabled", false));
        if (obj.has("dual_sub_order") || obj.has("dual_sub_position")) {
            int order = dualSubtitleOrder(context);
            int legacy = Math.max(0, Math.min(2, obj.optInt("dual_sub_position", STACK_SECONDARY_ABOVE)));
            if (obj.has("dual_sub_order")) order = normalizeSubtitleOrder(obj.optInt("dual_sub_order", STACK_SECONDARY_ABOVE));
            else if (legacy != legacySubtitleOrder(order)) order = legacy;
            ed.putInt("dual_sub_order", order).putInt("dual_sub_position", legacySubtitleOrder(order));
        }
        if (obj.has("primary_subtitle_font") || obj.has("secondary_subtitle_font")) {
            String fontKey = obj.has("primary_subtitle_font") ? "primary_subtitle_font" : "secondary_subtitle_font";
            SubtitleFont font = normalizeSubtitleFont(obj.optString(fontKey), obj.optString(fontKey + "_name"));
            for (boolean secondaryFont : new boolean[]{false, true}) {
                String key = subtitleFontKey(secondaryFont);
                ed.putString(key, font.id()).putString(key + "_name", font.name());
            }
        }
        Appearance importedAppearance = Appearance.fromJson(obj, appearance(context));
        writeUnifiedAppearance(ed, importedAppearance);
        ed.putBoolean("vpos_edge_default_v25", true);
        JSONObject choices = obj.optJSONObject("subtitle_track_choices");
        if (choices != null) {
            JSONObject merged = subtitleTrackChoices(context);
            var keys = choices.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject incoming = choices.optJSONObject(key);
                JSONObject local = merged.optJSONObject(key);
                if (incoming != null && (local == null || incoming.optLong("at") >= local.optLong("at"))) {
                    try { merged.put(key, incoming); } catch (org.json.JSONException ignored) {}
                }
            }
            ed.putString("subtitle_track_choices", merged.toString());
        }
        if (obj.has("default_delay_ms")) ed.putLong("default_delay_ms", Math.max(-30000L, Math.min(30000L, obj.optLong("default_delay_ms", 0L))));
        ed.putLong("updated_at", remoteTs > 0L ? remoteTs : System.currentTimeMillis());
        persist(context, ed);
        return true;
    }

    private static final Map<String, String> ISO639_TO_BCP47 = new HashMap<>();
    private static final Map<String, String[]> LANG_DISPLAY_NAMES = new HashMap<>();

    static {
        // Complete ISO-639-2 (B & T) and common ISO-639-3 aliases -> BCP-47 / ISO-639-1
        String[][] isoMappings = {
                {"aar", "aa"}, {"abk", "ab"}, {"afr", "af"}, {"aka", "ak"},
                {"alb", "sq"}, {"sqi", "sq"}, {"amh", "am"},
                {"ara", "ar"}, {"arb", "ar"}, {"arz", "ar"}, {"apc", "ar"}, {"ary", "ar"},
                {"arg", "an"}, {"arm", "hy"}, {"hye", "hy"}, {"asm", "as"}, {"ast", "ast"},
                {"aze", "az"}, {"azb", "az"}, {"azj", "az"}, {"bak", "ba"},
                {"baq", "eu"}, {"eus", "eu"}, {"bel", "be"}, {"ben", "bn"},
                {"bos", "bs"}, {"bre", "br"}, {"bul", "bg"}, {"bur", "my"}, {"mya", "my"},
                {"cat", "ca"}, {"ces", "cs"}, {"cze", "cs"},
                {"chi", "zh"}, {"zho", "zh"}, {"cmn", "zh"}, {"zhs", "zh"}, {"zht", "zh"}, {"yue", "yue"},
                {"cos", "co"}, {"cym", "cy"}, {"wel", "cy"}, {"dan", "da"},
                {"deu", "de"}, {"ger", "de"}, {"div", "dv"}, {"dut", "nl"}, {"nld", "nl"},
                {"dzo", "dz"}, {"ell", "el"}, {"gre", "el"}, {"eng", "en"},
                {"epo", "eo"}, {"est", "et"}, {"fao", "fo"},
                {"fas", "fa"}, {"per", "fa"}, {"pes", "fa"}, {"prs", "fa"},
                {"fij", "fj"}, {"fil", "fil"}, {"fin", "fi"},
                {"fra", "fr"}, {"fre", "fr"}, {"fry", "fy"},
                {"geo", "ka"}, {"kat", "ka"}, {"gla", "gd"}, {"gle", "ga"}, {"glg", "gl"},
                {"grn", "gn"}, {"guj", "gu"}, {"hat", "ht"}, {"hau", "ha"},
                {"heb", "he"}, {"iw", "he"}, {"hin", "hi"},
                {"hrv", "hr"}, {"scr", "hr"}, {"hun", "hu"}, {"ibo", "ig"},
                {"ice", "is"}, {"isl", "is"}, {"ind", "id"}, {"in", "id"},
                {"ita", "it"}, {"jav", "jv"}, {"jpn", "ja"}, {"kan", "kn"},
                {"kas", "ks"}, {"kaz", "kk"}, {"khm", "km"}, {"kin", "rw"}, {"kir", "ky"},
                {"kor", "ko"}, {"kur", "ku"}, {"ckb", "ku"}, {"kmr", "ku"},
                {"lao", "lo"}, {"lat", "la"}, {"lav", "lv"}, {"lin", "ln"}, {"lit", "lt"},
                {"ltz", "lb"}, {"mac", "mk"}, {"mkd", "mk"}, {"mal", "ml"},
                {"mao", "mi"}, {"mri", "mi"}, {"mar", "mr"},
                {"may", "ms"}, {"msa", "ms"}, {"zsm", "ms"},
                {"mlg", "mg"}, {"mlt", "mt"}, {"mon", "mn"}, {"nep", "ne"},
                {"nno", "nn"}, {"nob", "nb"}, {"bok", "nb"}, {"nor", "no"},
                {"nya", "ny"}, {"oci", "oc"}, {"ori", "or"}, {"orm", "om"},
                {"pan", "pa"}, {"pol", "pl"},
                {"por", "pt"}, {"pob", "pt"}, {"pb", "pt"},
                {"pus", "ps"}, {"que", "qu"}, {"roh", "rm"},
                {"ron", "ro"}, {"rum", "ro"}, {"mol", "ro"}, {"mo", "ro"},
                {"run", "rn"}, {"rus", "ru"}, {"san", "sa"}, {"sin", "si"},
                {"slk", "sk"}, {"slo", "sk"}, {"slv", "sl"}, {"sme", "se"},
                {"smo", "sm"}, {"sna", "sn"}, {"snd", "sd"}, {"som", "so"}, {"sot", "st"},
                {"spa", "es"}, {"srd", "sc"}, {"srp", "sr"}, {"scc", "sr"},
                {"sun", "su"}, {"swa", "sw"}, {"swe", "sv"},
                {"tam", "ta"}, {"tat", "tt"}, {"tel", "te"}, {"tgk", "tg"},
                {"tgl", "tl"}, {"tha", "th"}, {"tib", "bo"}, {"bod", "bo"},
                {"tir", "ti"}, {"ton", "to"}, {"tur", "tr"}, {"tuk", "tk"},
                {"uig", "ug"}, {"ukr", "uk"}, {"urd", "ur"}, {"uzb", "uz"},
                {"vie", "vi"}, {"wol", "wo"}, {"xho", "xh"},
                {"yid", "yi"}, {"ji", "yi"}, {"yor", "yo"}, {"zul", "zu"}
        };
        for (String[] pair : isoMappings) {
            ISO639_TO_BCP47.put(pair[0], pair[1]);
        }

        // Native language Endonyms + Arabic/English aliases for parsing & recognition.
        // Format: {bcp47Tag, endonym, englishName, arabicName}
        String[][] names = {
                {"ar", "العربية", "Arabic", "العربية"},
                {"en", "English", "English", "الإنجليزية"},
                {"fr", "Français", "French", "الفرنسية"},
                {"es", "Español", "Spanish", "الإسبانية"},
                {"de", "Deutsch", "German", "الألمانية"},
                {"tr", "Türkçe", "Turkish", "التركية"},
                {"fa", "فارسی", "Persian", "الفارسية"},
                {"ku", "کوردی", "Kurdish", "الكردية"},
                {"zh", "中文", "Chinese", "الصينية"},
                {"yue", "粵語", "Cantonese", "الكانتونية"},
                {"ja", "日本語", "Japanese", "اليابانية"},
                {"ko", "한국어", "Korean", "الكورية"},
                {"it", "Italiano", "Italian", "الإيطالية"},
                {"pt", "Português", "Portuguese", "البرتغالية"},
                {"ru", "Русский", "Russian", "الروسية"},
                {"ca", "Català", "Catalan", "الكتالانية"},
                {"cs", "Čeština", "Czech", "التشيكية"},
                {"da", "Dansk", "Danish", "الدنماركية"},
                {"el", "Ελληνικά", "Greek", "اليونانية"},
                {"eu", "Euskara", "Basque", "الباسكية"},
                {"fi", "Suomi", "Finnish", "الفنلندية"},
                {"fil", "Filipino", "Filipino", "الفلبينية"},
                {"tl", "Tagalog", "Tagalog", "التاغالوغية"},
                {"gl", "Galego", "Galician", "الجاليكية"},
                {"he", "עברית", "Hebrew", "العبرية"},
                {"hr", "Hrvatski", "Croatian", "الكرواتية"},
                {"hu", "Magyar", "Hungarian", "المجرية"},
                {"id", "Bahasa Indonesia", "Indonesian", "الإندونيسية"},
                {"ms", "Bahasa Melayu", "Malay", "الملايوية"},
                {"nb", "Norsk", "Norwegian", "النرويجية"},
                {"no", "Norsk", "Norwegian", "النرويجية"},
                {"nn", "Norsk nynorsk", "Norwegian Nynorsk", "النرويجية النينورسك"},
                {"nl", "Nederlands", "Dutch", "الهولندية"},
                {"pl", "Polski", "Polish", "البولندية"},
                {"ro", "Română", "Romanian", "الرومانية"},
                {"sv", "Svenska", "Swedish", "السويدية"},
                {"th", "ไทย", "Thai", "التايلاندية"},
                {"uk", "Українська", "Ukrainian", "الأوكرانية"},
                {"vi", "Tiếng Việt", "Vietnamese", "الفيتنامية"},
                {"hi", "हिन्दी", "Hindi", "الهندية"},
                {"bn", "বাংলা", "Bengali", "البنغالية"},
                {"ur", "اردو", "Urdu", "الأردية"},
                {"ta", "தமிழ்", "Tamil", "التاميلية"},
                {"te", "తెలుగు", "Telugu", "التيلوغوية"},
                {"ml", "മലയാളം", "Malayalam", "المالايالامية"},
                {"mr", "मराठी", "Marathi", "الماراثية"},
                {"pa", "ਪੰਜਾਬੀ", "Punjabi", "البنجابية"},
                {"gu", "ગુજરાતી", "Gujarati", "الغوجاراتية"},
                {"kn", "ಕನ್ನಡ", "Kannada", "الكانادية"},
                {"bg", "Български", "Bulgarian", "البلغارية"},
                {"sr", "Српски", "Serbian", "الصربية"},
                {"sk", "Slovenčina", "Slovak", "السلوفاكية"},
                {"sl", "Slovenščina", "Slovenian", "السلوفينية"},
                {"bs", "Bosanski", "Bosnian", "البوسنية"},
                {"mk", "Македонски", "Macedonian", "المقدونية"},
                {"sq", "Shqip", "Albanian", "الألبانية"},
                {"lt", "Lietuvių", "Lithuanian", "الليتوانية"},
                {"lv", "Latviešu", "Latvian", "اللاتفية"},
                {"et", "Eesti", "Estonian", "الإستونية"},
                {"is", "Íslenska", "Icelandic", "الأيسلندية"},
                {"hy", "Հայերեն", "Armenian", "الأرمنية"},
                {"ka", "ქართული", "Georgian", "الجورجية"},
                {"be", "Беларуская", "Belarusian", "البيلاروسية"},
                {"az", "Azərbaycanca", "Azerbaijani", "الأذربيجانية"},
                {"kk", "Қазақша", "Kazakh", "الكازاخية"},
                {"uz", "Oʻzbekcha", "Uzbek", "الأوزبكية"},
                {"mn", "Монгол", "Mongolian", "المنغولية"},
                {"km", "ខ្មែរ", "Khmer", "الخميرية"},
                {"lo", "ລາວ", "Lao", "اللاوية"},
                {"my", "မြန်မာ", "Burmese", "البورمية"},
                {"ne", "नेपाली", "Nepali", "النيبالية"},
                {"si", "සිංහල", "Sinhala", "السنهالية"},
                {"sw", "Kiswahili", "Swahili", "السواحلية"},
                {"af", "Afrikaans", "Afrikaans", "الأفريقانية"},
                {"am", "አማርኛ", "Amharic", "الأمهرية"},
                {"ga", "Gaeilge", "Irish", "الأيرلندية"},
                {"cy", "Cymraeg", "Welsh", "الويلزية"},
                {"mt", "Malti", "Maltese", "المالطية"},
                {"ast", "Asturianu", "Asturian", "الأستورية"},
                {"so", "Soomaali", "Somali", "الصومالية"},
                {"ps", "پښتو", "Pashto", "البشتو"}
        };
        for (String[] row : names) {
            LANG_DISPLAY_NAMES.put(row[0], new String[]{row[1], row[2], row[3]});
        }
    }

    public static String canonicalLangName(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String t = raw.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        if (t.equals("und") || t.equals("unk") || t.equals("unknown") || t.equals("zxx")
                || t.equals("mis") || t.equals("mul") || t.equals("none") || t.equals("off")) {
            return "";
        }
        String rawToken = t.split("[\\s(\\[/|]+")[0];
        String base = rawToken.contains("-") ? rawToken.substring(0, rawToken.indexOf('-')) : rawToken;
        if (t.contains("عرب") || t.contains("arabic") || base.equals("ar") || base.equals("ara") || base.equals("arb") || base.equals("arabic")) return "arabic";
        if (base.equals("en") || base.equals("eng") || base.equals("english")) return "english";
        if (base.equals("fr") || base.equals("fre") || base.equals("fra") || base.equals("french") || base.equals("français")) return "french";
        if (base.equals("es") || base.equals("spa") || base.equals("spanish") || base.equals("español")) return "spanish";
        if (base.equals("de") || base.equals("ger") || base.equals("deu") || base.equals("german") || base.equals("deutsch")) return "german";
        if (base.equals("tr") || base.equals("tur") || base.equals("turkish") || base.equals("türkçe")) return "turkish";
        if (base.equals("fa") || base.equals("per") || base.equals("fas") || base.equals("persian") || base.equals("farsi") || base.equals("فارسی")) return "persian";
        if (base.equals("ku") || base.equals("kur") || base.equals("ckb") || base.equals("kmr") || base.equals("kurdish") || base.equals("کوردی")) return "kurdish";
        if (base.equals("zh") || base.equals("chi") || base.equals("zho") || base.equals("cmn") || base.equals("chinese") || base.equals("中文")) return "chinese";
        if (base.equals("ja") || base.equals("jpn") || base.equals("japanese") || base.equals("日本語")) return "japanese";
        if (base.equals("ko") || base.equals("kor") || base.equals("korean") || base.equals("한국어")) return "korean";
        if (base.equals("it") || base.equals("ita") || base.equals("italian") || base.equals("italiano")) return "italian";
        if (base.equals("pt") || base.equals("por") || base.equals("pob") || base.equals("pb") || base.equals("portuguese") || base.equals("português")) return "portuguese";
        if (base.equals("ru") || base.equals("rus") || base.equals("russian") || base.equals("русский")) return "russian";

        String mapped = ISO639_TO_BCP47.get(t);
        if (mapped == null) mapped = ISO639_TO_BCP47.get(base);
        if (mapped != null) return mapped;
        if (LANG_DISPLAY_NAMES.containsKey(base)) return base;
        for (Map.Entry<String, String[]> entry : LANG_DISPLAY_NAMES.entrySet()) {
            String[] info = entry.getValue();
            if (t.equalsIgnoreCase(info[0]) || t.equalsIgnoreCase(info[1]) || t.equals(info[2])) {
                return entry.getKey();
            }
        }
        return base;
    }

    /** Resolves any canonical name or ISO-639-1/2(B/T) code to a normalized BCP-47 language tag. */
    public static String toBcp47Tag(String lang) {
        String c = canonicalLangName(lang);
        if (c.isEmpty()) return "";
        return switch (c) {
            case "arabic" -> "ar";
            case "english" -> "en";
            case "french" -> "fr";
            case "spanish" -> "es";
            case "german" -> "de";
            case "turkish" -> "tr";
            case "persian" -> "fa";
            case "kurdish" -> "ku";
            case "chinese" -> "zh";
            case "japanese" -> "ja";
            case "korean" -> "ko";
            case "italian" -> "it";
            case "portuguese" -> "pt";
            case "russian" -> "ru";
            default -> {
                String mapped = ISO639_TO_BCP47.get(c);
                yield mapped != null ? mapped : c;
            }
        };
    }

    /** Returns the language's own native name (Endonym) for display & deduplicating track titles. */
    public static String nativeLanguageName(String lang) {
        String tag = toBcp47Tag(lang);
        if (tag.isEmpty()) return "";
        String[] known = LANG_DISPLAY_NAMES.get(tag);
        if (known != null) return known[0];
        try {
            Locale loc = Locale.forLanguageTag(tag);
            String nativeName = loc.getDisplayLanguage(loc);
            if (nativeName != null && !nativeName.isBlank() && !nativeName.equalsIgnoreCase(tag)) {
                return Character.toUpperCase(nativeName.charAt(0)) + nativeName.substring(1);
            }
        } catch (Exception ignored) {}
        return "";
    }

    /** Returns the English and Arabic exonyms for stripping redundant words in track titles. */
    public static String[] languageAliases(String lang) {
        String tag = toBcp47Tag(lang);
        if (tag.isEmpty()) return new String[0];
        String[] known = LANG_DISPLAY_NAMES.get(tag);
        if (known != null) return known;
        List<String> out = new ArrayList<>();
        try {
            Locale target = Locale.forLanguageTag(tag);
            String nat = target.getDisplayLanguage(target);
            String en = target.getDisplayLanguage(Locale.ENGLISH);
            String ar = target.getDisplayLanguage(Locale.forLanguageTag("ar"));
            if (nat != null && !nat.isBlank()) out.add(nat);
            if (en != null && !en.isBlank()) out.add(en);
            if (ar != null && !ar.isBlank()) out.add(ar);
        } catch (Exception ignored) {}
        return out.toArray(new String[0]);
    }

    public static String toIso2(String lang) {
        String tag = toBcp47Tag(lang);
        if (tag.isEmpty()) return "";
        return tag.length() >= 2 ? tag.substring(0, 2) : tag;
    }

    public static String toIso3(String lang) {
        return switch (canonicalLangName(lang)) {
            case "arabic" -> "ara";
            case "english" -> "eng";
            case "french" -> "fre";
            case "spanish" -> "spa";
            case "german" -> "ger";
            case "turkish" -> "tur";
            case "persian" -> "per";
            case "kurdish" -> "kur";
            case "chinese" -> "chi";
            case "japanese" -> "jpn";
            case "korean" -> "kor";
            case "italian" -> "ita";
            case "portuguese" -> "por";
            case "russian" -> "rus";
            default -> {
                String c = canonicalLangName(lang);
                yield c.length() >= 3 ? c.substring(0, 3) : c;
            }
        };
    }

    /**
     * Always returns the language in its own native Endonym (e.g. "العربية", "English", "Español",
     * "Deutsch", "Français", "فارسی", "Türkçe", "Русский", "Українська", "日本語") so speakers
     * of any language immediately recognize their own language regardless of UI locale.
     */
    public static String languageDisplay(String lang, boolean arabicUi) {
        if (lang == null || lang.isBlank()) {
            return arabicUi ? "الكل" : "All Languages";
        }
        String canon = canonicalLangName(lang);
        if (canon.isEmpty()) {
            return arabicUi ? "لغة غير محددة" : "Unknown Language";
        }
        String endonym = nativeLanguageName(canon);
        if (!endonym.isEmpty()) {
            return endonym;
        }
        String tag = toBcp47Tag(canon);
        try {
            Locale target = Locale.forLanguageTag(tag);
            String resolved = target.getDisplayLanguage(target);
            if (resolved == null || resolved.isBlank() || resolved.equalsIgnoreCase(tag)) {
                resolved = target.getDisplayLanguage(arabicUi ? Locale.forLanguageTag("ar") : Locale.ENGLISH);
            }
            if (resolved != null && !resolved.isBlank()
                    && !resolved.equalsIgnoreCase(tag)
                    && !resolved.equalsIgnoreCase(lang.trim())) {
                return Character.toUpperCase(resolved.charAt(0)) + resolved.substring(1);
            }
        } catch (Exception ignored) {}
        return lang.trim();
    }
}
