package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import com.meedx.providers.LiveTvPreferences;
import com.meedx.providers.LiveChannelFavorites;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class CinemaLivePlaylists {
    private static final String IPTV_ORG = "https://iptv-org.github.io/iptv/";
    private static final String NEXONIC_BASE = "https://nexonic-technologies.github.io/nexonic-iptv/playlists/countries/";
    private static final String ARABIC_URL = IPTV_ORG + "languages/ara.m3u";
    static final String PROVIDER_IPTV_ORG = "provider://iptv-org";
    static final String PROVIDER_NEXONIC = "provider://nexonic-iptv";
    static final String PROVIDER_ARABIC = ARABIC_URL;
    static final String CHANNEL_PREFERENCES = LiveTvPreferences.STORE;
    private static final String KEY = "playlists";
    private static final int MAX_LINES = 100_000;
    private static final int MAX_CHARS = 12 * 1024 * 1024;
    private static final Pattern ATTRIBUTE = Pattern.compile("([\\w-]+)=\"([^\"]*)\"");

    record Source(String name, String url, boolean enabled, String countryCode) {
        Source(String name, String url, boolean enabled) {
            this(name, url, enabled, "");
        }
    }

    record Channel(String title, String group, String country, String logo, String url, boolean hls,
                   String userAgent, String referer, String favoriteKey, java.util.Map<String, String> headers) {
        Channel(String title, String group, String country, String logo, String url, boolean hls,
                String userAgent, String referer, String favoriteKey) {
            this(title, group, country, logo, url, hls, userAgent, referer, favoriteKey, java.util.Map.of());
        }
    }

    static final long IRAQ_REFRESH_INTERVAL = java.util.concurrent.TimeUnit.MINUTES.toMillis(30);
    static final String IRAQ_SOURCE_URL = NEXONIC_BASE + "iq.m3u";
    private static final String IRAQ_ENABLED = "nexonic_iraq_enabled";
    private static final String IRAQ_AUTO_REFRESH = "nexonic_iraq_auto_refresh";
    private static final String LIVE_ARABIC_ENABLED = "live_arabic_enabled";

    record IraqSnapshot(List<Channel> channels, long updatedAt, long attemptedAt, boolean failed) {}

    static boolean iptvOrgEnabled(Context context) {
        return LiveTvPreferences.store(context).getBoolean("country_enabled",
                preferences(context).getBoolean("public_enabled", true));
    }

    static void setIptvOrgEnabled(Context context, boolean enabled) {
        LiveTvPreferences.store(context).edit().putBoolean("country_enabled", enabled).apply();
    }

    static boolean iraqEnabled(Context context) {
        return LiveTvPreferences.store(context).getBoolean(IRAQ_ENABLED, true);
    }

    static void setIraqEnabled(Context context, boolean enabled) {
        LiveTvPreferences.store(context).edit().putBoolean(IRAQ_ENABLED, enabled).apply();
    }

    static boolean liveArabicEnabled(Context context) {
        return LiveTvPreferences.store(context).getBoolean(LIVE_ARABIC_ENABLED, false);
    }

    static void setLiveArabicEnabled(Context context, boolean enabled) {
        LiveTvPreferences.store(context).edit().putBoolean(LIVE_ARABIC_ENABLED, enabled).apply();
    }

    static boolean iraqAutoRefresh(Context context) {
        return LiveTvPreferences.store(context).getBoolean(IRAQ_AUTO_REFRESH, true);
    }

    static void setIraqAutoRefresh(Context context, boolean enabled) {
        LiveTvPreferences.store(context).edit().putBoolean(IRAQ_AUTO_REFRESH, enabled).apply();
    }

    private static SharedPreferences iraqCache(Context context) {
        return context.getSharedPreferences("cinema_nexonic_iraq_cache", Context.MODE_PRIVATE);
    }

    static IraqSnapshot cachedIraq(Context context) {
        var cache = iraqCache(context);
        var channels = new ArrayList<Channel>();
        boolean legacyCache = false;
        try {
            var entries = new JSONArray(cache.getString("channels", "[]"));
            for (int i = 0; i < entries.length(); i++) {
                var row = entries.getJSONArray(i);
                legacyCache |= row.length() < 9;
                var country = row.optString(8, "");
                if (!LiveTvPreferences.parseCountryCodes(country).contains("IQ")) continue;
                channels.add(new Channel(row.getString(0), row.getString(1), country,
                        row.getString(2), row.getString(3), row.getBoolean(4), row.getString(5),
                        row.getString(6), row.getString(7)));
            }
        } catch (org.json.JSONException ignored) {
            channels.clear();
        }
        return new IraqSnapshot(List.copyOf(channels), channels.isEmpty() ? 0 : cache.getLong("updated", 0),
                legacyCache && channels.isEmpty() ? 0 : cache.getLong("attempted", 0), cache.getBoolean("failed", false));
    }

    static IraqSnapshot refreshIraq(Context context, boolean forceRefresh) {
        var cache = iraqCache(context);
        long attempted = System.currentTimeMillis();
        try {
            var loaded = load(new Source(context.getString(
                    com.archos.mediacenter.video.R.string.addon_live_iraq_source), IRAQ_SOURCE_URL, true, "IQ"), forceRefresh);
            loaded = loaded.stream().filter(channel -> LiveTvPreferences.parseCountryCodes(channel.country()).contains("IQ")).toList();
            if (!loaded.isEmpty() && loaded.stream().noneMatch(channel -> IRAQ_SOURCE_URL.equals(channel.url()))) {
                var entries = new JSONArray();
                for (var channel : loaded) {
                    entries.put(new JSONArray(List.of(channel.title(), channel.group(), channel.logo(), channel.url(),
                            channel.hls(), channel.userAgent(), channel.referer(), channel.favoriteKey(),
                            channel.country())));
                }
                cache.edit().putString("channels", entries.toString()).putLong("updated", System.currentTimeMillis())
                        .putLong("attempted", attempted).putBoolean("failed", false).apply();
                return cachedIraq(context);
            }
        } catch (java.io.InterruptedIOException failure) {
            if (Thread.currentThread().isInterrupted()) return cachedIraq(context);
        } catch (IOException | IllegalArgumentException ignored) {}
        cache.edit().putLong("attempted", attempted).putBoolean("failed", true).apply();
        return cachedIraq(context);
    }

    private CinemaLivePlaylists() {}

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("cinema_tv_playlists", Context.MODE_PRIVATE);
    }

    /** Returns the toggleable provider entries displayed in the Live TV / IPTV Sources dialog. */
    static List<Source> sources(Context context, boolean custom) {
        if (!custom) {
            var providers = new ArrayList<Source>();
            providers.add(new Source("iptv-org (Public)", PROVIDER_IPTV_ORG, iptvOrgEnabled(context)));
            providers.add(new Source("Nexonic IPTV (Global)", PROVIDER_NEXONIC, iraqEnabled(context)));
            providers.add(new Source(context.getString(com.archos.mediacenter.video.R.string.addon_live_arabic_playlist),
                    PROVIDER_ARABIC, liveArabicEnabled(context)));
            return providers;
        }
        String country = LiveTvPreferences.country(context);
        var publicSettings = LiveTvPreferences.store(context);
        String countryLabel = LiveTvPreferences.countryName(context, country);
        String selectedUrl = countryUrl(country);
        var sources = new ArrayList<Source>();
        sources.add(new Source(context.getString(com.archos.mediacenter.video.R.string.addon_live_country_source, countryLabel),
                selectedUrl, publicSettings.getBoolean("iptv_country_enabled", false), country));
        sources.add(new Source(context.getString(com.archos.mediacenter.video.R.string.addon_live_arabic_playlist),
                ARABIC_URL, publicSettings.getBoolean("iptv_arabic_enabled", false)));
        try {
            JSONArray entries = new JSONArray(preferences(context).getString(KEY, "[]"));
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.getJSONObject(i);
                String url = entry.getString("url");
                if (!builtIn(context, url)) sources.add(new Source(entry.getString("name"), url, entry.optBoolean("enabled", true)));
            }
        } catch (org.json.JSONException ignored) {}
        return sources;
    }

    /** Builds concrete HTTP playlist fetch jobs for Live TV across one or more target country codes. */
    static List<Source> fetchSourcesForCountries(Context context, Collection<String> countryCodes) {
        var jobs = new ArrayList<Source>();
        boolean useIptvOrg = iptvOrgEnabled(context);
        boolean useNexonic = iraqEnabled(context);
        for (String rawCode : countryCodes) {
            if (rawCode == null || rawCode.isBlank()) continue;
            String code = rawCode.trim().toUpperCase(Locale.ROOT);
            String label = LiveTvPreferences.countryName(context, code);
            if (useIptvOrg) {
                jobs.add(new Source(label + " · iptv-org", countryUrl(code), true, code));
            }
            if (useNexonic && !"IQ".equals(code)) {
                // IQ uses cached/auto-refreshed Nexonic snapshot via CinemaLiveActivity to avoid duplicate fetch.
                jobs.add(new Source(label + " · Nexonic IPTV", nexonicCountryUrl(code), true, code));
            }
        }
        if (liveArabicEnabled(context)) {
            jobs.add(new Source(context.getString(com.archos.mediacenter.video.R.string.addon_live_arabic_playlist),
                    ARABIC_URL, true, ""));
        }
        return jobs;
    }

    static void save(Context context, boolean custom, List<Source> sources) {
        var publicSettings = LiveTvPreferences.store(context).edit();
        if (!custom) {
            for (Source source : sources) {
                if (PROVIDER_IPTV_ORG.equals(source.url())) {
                    publicSettings.putBoolean("country_enabled", source.enabled());
                } else if (PROVIDER_NEXONIC.equals(source.url())) {
                    publicSettings.putBoolean(IRAQ_ENABLED, source.enabled());
                } else if (PROVIDER_ARABIC.equals(source.url())) {
                    publicSettings.putBoolean(LIVE_ARABIC_ENABLED, source.enabled());
                }
            }
            publicSettings.apply();
            return;
        }
        JSONArray entries = new JSONArray();
        for (Source source : sources) {
            if (builtIn(context, source.url())) {
                publicSettings.putBoolean(ARABIC_URL.equals(source.url()) ? "iptv_arabic_enabled" : "iptv_country_enabled",
                        source.enabled());
                continue;
            }
            try {
                entries.put(new JSONObject().put("name", source.name()).put("url", source.url())
                        .put("enabled", source.enabled()));
            } catch (org.json.JSONException ignored) {}
        }
        publicSettings.apply();
        preferences(context).edit().putString(KEY, entries.toString()).apply();
    }

    private static String countryUrl(String code) {
        return IPTV_ORG + "countries/" + countryPlaylistSlug(code) + ".m3u";
    }

    private static String nexonicCountryUrl(String code) {
        return NEXONIC_BASE + countryPlaylistSlug(code) + ".m3u";
    }

    private static String countryPlaylistSlug(String code) {
        return "GB".equalsIgnoreCase(code) ? "uk" : code.toLowerCase(Locale.ROOT);
    }

    static boolean builtIn(Context context, String url) {
        return ARABIC_URL.equals(url) || PROVIDER_IPTV_ORG.equals(url) || PROVIDER_NEXONIC.equals(url)
                || countryUrl(LiveTvPreferences.country(context)).equals(url);
    }

    static String playlistUrl(String input) {
        try {
            URI uri = URI.create(input.trim());
            if (uri.getHost() != null && uri.getUserInfo() == null
                    && ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
                return uri.toASCIIString();
            }
        } catch (IllegalArgumentException ignored) {}
        return "";
    }

    static String xtreamUrl(String address, String username, String password) {
        String host = playlistUrl(address.contains("://") ? address : "https://" + address);
        if (host.isBlank() || username.isBlank() || password.isBlank()) return "";
        return Uri.parse(host).buildUpon().clearQuery().fragment(null).encodedPath("/get.php")
                .appendQueryParameter("username", username).appendQueryParameter("password", password)
                .appendQueryParameter("type", "m3u_plus").appendQueryParameter("output", "m3u8")
                .build().toString();
    }

    private static HttpURLConnection openPlaylistConnection(String initialUrl, boolean forceRefresh) throws IOException {
        String current = initialUrl;
        for (int hop = 0; hop < 6; hop++) {
            var url = new java.net.URL(current);
            if (!"https".equalsIgnoreCase(url.getProtocol()) && !"http".equalsIgnoreCase(url.getProtocol())) {
                throw new IOException("Unsupported playlist redirect");
            }
            var conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setInstanceFollowRedirects(false);
            if (forceRefresh) {
                conn.setUseCaches(false);
                conn.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0");
                conn.setRequestProperty("Pragma", "no-cache");
            }
            conn.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
            conn.setRequestProperty("Accept", "application/vnd.apple.mpegurl, audio/x-mpegurl, */*");
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isBlank()) throw new IOException("Empty redirect location");
                current = new java.net.URL(new java.net.URL(current), loc.trim()).toString();
                continue;
            }
            return conn;
        }
        throw new IOException("Too many playlist redirects");
    }

    static List<Channel> load(Source source) throws IOException {
        return load(source, false);
    }

    static List<Channel> load(Source source, boolean forceRefresh) throws IOException {
        var connection = openPlaylistConnection(source.url(), forceRefresh);
        long deadline = android.os.SystemClock.elapsedRealtime() + 18_000;
        try (var reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (header == null || !header.replace("\uFEFF", "").strip().startsWith("#EXTM3U")) return List.of();
            var channels = new LinkedHashMap<String, Channel>();
            String line;
            String metadata = "";
            String userAgent = "";
            String referer = "";
            var extraHeaders = new LinkedHashMap<String, String>();
            int lines = 0;
            int chars = 0;
            URI base = URI.create(connection.getURL().toString());
            while ((line = reader.readLine()) != null) {
                chars += line.length();
                if (++lines > MAX_LINES || chars > MAX_CHARS) break;
                if (Thread.currentThread().isInterrupted() || android.os.SystemClock.elapsedRealtime() > deadline) {
                    throw new java.io.InterruptedIOException();
                }
                line = line.replace("\uFEFF", "").trim();
                if (line.startsWith("#EXT-X-")) {
                    return List.of(new Channel(source.name(), "", source.countryCode(), "", source.url(), true, "", "",
                            LiveChannelFavorites.key("", source.url())));
                }
                if (line.startsWith("#EXTINF:")) {
                    metadata = line;
                    userAgent = "";
                    referer = "";
                    extraHeaders = new LinkedHashMap<>();
                } else if (line.regionMatches(true, 0, "#EXTVLCOPT:http-user-agent=", 0, 27)) {
                    userAgent = line.substring(27).trim();
                } else if (line.regionMatches(true, 0, "#EXTVLCOPT:http-referrer=", 0, 25)) {
                    referer = line.substring(25).trim();
                } else if (line.regionMatches(true, 0, "#EXTVLCOPT:http-referer=", 0, 24)) {
                    referer = line.substring(24).trim();
                } else if (line.regionMatches(true, 0, "#EXTVLCOPT:http-origin=", 0, 23)) {
                    String orig = headerValue(line.substring(23).trim());
                    if (!orig.isEmpty()) extraHeaders.put("Origin", orig);
                } else if (line.regionMatches(true, 0, "#EXTVLCOPT:http-cookie=", 0, 23)) {
                    String ck = headerValue(line.substring(23).trim());
                    if (!ck.isEmpty()) extraHeaders.put("Cookie", ck);
                } else if (line.regionMatches(true, 0, "#KODIPROP:inputstream.adaptive.stream_headers=", 0, 46)) {
                    parsePipeHeaderParams(line.substring(46).trim(), extraHeaders);
                } else if (!line.startsWith("#") && !line.isBlank()) {
                    String rawUrlPart = line;
                    if (rawUrlPart.contains("|")) {
                        int pipe = rawUrlPart.indexOf('|');
                        parsePipeHeaderParams(rawUrlPart.substring(pipe + 1).trim(), extraHeaders);
                        rawUrlPart = rawUrlPart.substring(0, pipe).trim();
                    }
                    String url = resolve(base, rawUrlPart);
                    if (!url.isBlank()) {
                        for (var e : extraHeaders.entrySet()) {
                            if ("user-agent".equalsIgnoreCase(e.getKey()) && userAgent.isBlank()) userAgent = e.getValue();
                            else if (("referer".equalsIgnoreCase(e.getKey()) || "referrer".equalsIgnoreCase(e.getKey()))
                                    && referer.isBlank()) referer = e.getValue();
                        }
                        Channel channel = channel(source.name(), source.countryCode(), base, metadata, url,
                                userAgent, referer, extraHeaders);
                        channels.putIfAbsent(channel.url(), channel);
                    }
                    metadata = "";
                    userAgent = "";
                    referer = "";
                    extraHeaders = new LinkedHashMap<>();
                }
            }
            return List.copyOf(channels.values());
        } finally {
            connection.disconnect();
        }
    }

    private static void parsePipeHeaderParams(String params, java.util.Map<String, String> out) {
        if (params == null || params.isBlank()) return;
        for (String pair : params.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = Uri.decode(pair.substring(0, eq).trim());
            String v = headerValue(Uri.decode(pair.substring(eq + 1).trim()));
            if (!k.isEmpty() && !v.isEmpty() && !k.contains("\r") && !k.contains("\n")) {
                out.put(k, v);
            }
        }
    }

    private static Channel channel(String fallbackTitle, String fallbackCountry, URI base, String metadata, String url,
                                   String userAgent, String referer, java.util.Map<String, String> extraHeaders) {
        String title = fallbackTitle;
        String group = "";
        String country = "";
        String id = "";
        String logo = "";
        Matcher fields = ATTRIBUTE.matcher(metadata);
        int nameStart = 0;
        while (fields.find()) {
            nameStart = fields.end();
            String value = fields.group(2);
            switch (fields.group(1).toLowerCase(Locale.ROOT)) {
                case "tvg-id" -> id = value;
                case "tvg-name" -> title = value;
                case "group-title" -> group = value;
                case "tvg-country" -> country = value;
                case "tvg-logo" -> logo = resolve(base, value);
                case "http-user-agent" -> userAgent = value;
                case "http-referrer", "http-referer" -> referer = value;
                case "http-origin" -> {
                    String orig = headerValue(value);
                    if (!orig.isEmpty()) extraHeaders.put("Origin", orig);
                }
                default -> {}
            }
        }
        int comma = metadata.indexOf(',', nameStart);
        if (comma >= 0 && !metadata.substring(comma + 1).isBlank()) title = metadata.substring(comma + 1).trim();
        country = channelCountryCodes(country, id, fallbackCountry);
        boolean hls = Uri.parse(url).getPath() != null
                && Uri.parse(url).getPath().toLowerCase(Locale.ROOT).endsWith(".m3u8");
        String cleanUa = headerValue(userAgent);
        String cleanRef = headerValue(referer);
        return new Channel(title, group, country, logo, url, hls, cleanUa, cleanRef,
                LiveChannelFavorites.key(id, url),
                extraHeaders.isEmpty() ? java.util.Map.of() : java.util.Map.copyOf(extraHeaders));
    }

    static String channelCountryCodes(String explicitCodes, String id, String sourceCountry) {
        if (explicitCodes != null && !explicitCodes.isBlank()) {
            return String.join(",", LiveTvPreferences.parseCountryCodes(
                    explicitCodes.toUpperCase(Locale.ROOT).replaceAll("\\bUK\\b", "GB")));
        }
        String channelId = id == null ? "" : id.split("@", 2)[0];
        int dot = channelId.lastIndexOf('.');
        String suffix = dot < 0 ? "" : channelId.substring(dot + 1);
        var idCodes = LiveTvPreferences.parseCountryCodes("UK".equalsIgnoreCase(suffix) ? "GB" : suffix);
        return String.join(",", idCodes.isEmpty() ? LiveTvPreferences.parseCountryCodes(sourceCountry) : idCodes);
    }

    private static String headerValue(String value) {
        return value.length() <= 512 && !value.contains("\r") && !value.contains("\n") ? value : "";
    }

    private static String resolve(URI base, String value) {
        if (value.isBlank()) return "";
        try {
            return playlistUrl(base.resolve(value).toString());
        } catch (IllegalArgumentException ignored) {
            return "";
        }
    }
}
