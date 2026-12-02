package org.proninyaroslav.libretorrent.cinema_hub;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/** The browser's request context stays on-device for both downloads and local casting. */
final class CinemaMediaHttpSession implements PhoneModuleBridges.MediaHttpSession {
    private static final String DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Android 14; Mobile; rv:128.0) Gecko/128.0 Firefox/128.0";

    private final String root;
    private final PhoneModuleBridges.MediaHeaders headers;
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER);
    private volatile boolean omitInitialCredentials;

    CinemaMediaHttpSession(String root, PhoneModuleBridges.MediaHeaders headers) {
        this.root = root;
        this.headers = headers != null ? headers : new PhoneModuleBridges.MediaHeaders("", "", "", "", "", "");
    }

    @Override
    public HttpURLConnection open(String url, String method, String range, String ifRange,
                                  int readTimeoutMs, Predicate<String> allowed) throws IOException {
        boolean hasCreds = !omitInitialCredentials
                && (!headers.cookie().isBlank() || !headers.authorization().isBlank());
        HttpURLConnection conn = openOnce(url, method, range, ifRange, readTimeoutMs, allowed, omitInitialCredentials);
        if (hasCreds) {
            int status = conn.getResponseCode();
            if (status == 401 || status == 403) {
                conn.disconnect();
                synchronized (cookies) {
                    cookies.getCookieStore().removeAll();
                }
                omitInitialCredentials = true;
                return openOnce(url, method, range, ifRange, readTimeoutMs, allowed, true);
            }
        }
        return conn;
    }

    private HttpURLConnection openOnce(String url, String method, String range, String ifRange,
                                       int readTimeoutMs, Predicate<String> allowed,
                                       boolean stripCredentials) throws IOException {
        String current = url;
        for (int hop = 0; hop <= 8; hop++) {
            URL target = new URL(current);
            if ((!target.getProtocol().equalsIgnoreCase("https") && !target.getProtocol().equalsIgnoreCase("http"))
                    || target.getUserInfo() != null || !allowed.test(current)) {
                throw new IOException("Blocked media destination");
            }
            HttpURLConnection connection = (HttpURLConnection) target.openConnection();
            try {
                connection.setConnectTimeout(15_000);
                connection.setReadTimeout(readTimeoutMs);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestMethod(method);
                connection.setRequestProperty("Accept", "*/*");
                connection.setRequestProperty("Accept-Encoding", "identity");
                String userAgent = headers.userAgent();
                set(connection, "User-Agent", userAgent == null || userAgent.isBlank() ? DEFAULT_USER_AGENT : userAgent);
                set(connection, "Referer", headers.referer());
                set(connection, "Origin", headers.origin());
                set(connection, "Range", range);
                set(connection, "If-Range", ifRange);
                URI uri;
                try {
                    uri = target.toURI();
                } catch (java.net.URISyntaxException syntaxErr) {
                    uri = URI.create(target.getProtocol() + "://" + target.getAuthority());
                }
                boolean initialOrigin = sameOrigin(root, current);
                // googlevideo.com answers with redirects between its own hosts; the session identity must follow them.
                boolean trusted = initialOrigin || sameGoogleVideoFamily(root, current);
                String cookie = cookieHeader(uri, trusted && !stripCredentials);
                set(connection, "Cookie", cookie);
                if (initialOrigin && !stripCredentials) set(connection, "Authorization", headers.authorization());
                if (trusted) set(connection, "X-Goog-Visitor-Id", headers.visitorId());

                int status = connection.getResponseCode();
                synchronized (cookies) {
                    cookies.put(uri, connection.getHeaderFields());
                }
                if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308) {
                    return connection;
                }
                String location = connection.getHeaderField("Location");
                if (location == null || location.isBlank()) throw new IOException("Missing redirect location");
                current = new URL(target, location.strip()).toExternalForm();
                if (status == 303 && !"HEAD".equals(method)) method = "GET";
                connection.disconnect();
            } catch (IOException error) {
                connection.disconnect();
                throw error;
            } catch (IllegalArgumentException error) {
                connection.disconnect();
                throw new IOException("Invalid media request", error);
            }
        }
        throw new IOException("Too many media redirects");
    }

    private String cookieHeader(URI uri, boolean initialOrigin) throws IOException {
        var values = new java.util.LinkedHashMap<String, String>();
        if (initialOrigin) addCookiePairs(values, headers.cookie());
        synchronized (cookies) {
            for (var entry : cookies.get(uri, Map.of()).entrySet()) {
                if ("Cookie".equalsIgnoreCase(entry.getKey())) {
                    for (String value : entry.getValue()) addCookiePairs(values, value);
                }
            }
        }
        var pairs = new StringBuilder();
        for (var pair : values.entrySet()) {
            if (pairs.length() > 0) pairs.append("; ");
            pairs.append(pair.getKey()).append('=').append(pair.getValue());
        }
        return pairs.toString();
    }

    private static void addCookiePairs(Map<String, String> values, String header) {
        for (String part : header.split(";")) {
            int equals = part.indexOf('=');
            if (equals <= 0) continue;
            String name = part.substring(0, equals).trim();
            if (!name.isEmpty() && !name.startsWith("$")) values.put(name, part.substring(equals + 1).trim());
        }
    }

    private static void set(HttpURLConnection conn, String name, String value) {
        if (value != null && !value.isBlank()) conn.setRequestProperty(name, value);
    }

    static boolean sameGoogleVideoFamily(String first, String second) {
        return isGoogleVideoHttps(first) && isGoogleVideoHttps(second);
    }

    static boolean isGoogleVideoPlaybackUrl(String raw) {
        if (!isGoogleVideoHttps(raw)) return false;
        try {
            return "/videoplayback".equals(new URL(raw).getPath());
        } catch (IOException | IllegalArgumentException malformed) {
            return false;
        }
    }

    static long extractGoogleVideoClen(String raw) {
        if (raw == null || raw.isBlank()) return -1L;
        int q = raw.indexOf('?');
        if (q < 0) return -1L;
        int hash = raw.indexOf('#', q);
        String query = raw.substring(q + 1, hash < 0 ? raw.length() : hash);
        for (String part : query.split("&")) {
            if (part.startsWith("clen=")) {
                try {
                    long v = Long.parseLong(part.substring(5).trim());
                    if (v > 0L) return v;
                } catch (NumberFormatException ignored) {}
            }
        }
        return -1L;
    }

    private static boolean isGoogleVideoHttps(String raw) {
        if (raw == null || raw.isBlank()) return false;
        try {
            URL url = new URL(raw);
            String host = url.getHost() == null ? "" : url.getHost().toLowerCase(Locale.ROOT);
            return "https".equalsIgnoreCase(url.getProtocol())
                    && (host.equals("googlevideo.com") || host.endsWith(".googlevideo.com"));
        } catch (IOException | IllegalArgumentException malformed) {
            return false;
        }
    }

    /**
     * Sends one YouTube extraction request (InnerTube player call or sw.js_data) with the exact client headers the
     * caller chose. Only https youtube.com hosts are allowed and redirects are never followed.
     */
    static String requestText(String url, String method, Map<String, String> requestHeaders, String body,
                              int timeoutMs) throws IOException {
        URL target = new URL(url);
        String host = target.getHost() == null ? "" : target.getHost().toLowerCase(Locale.ROOT);
        if (!target.getProtocol().equalsIgnoreCase("https") || target.getUserInfo() != null
                || !(host.equals("youtube.com") || host.endsWith(".youtube.com"))) {
            throw new IOException("Blocked extraction destination");
        }
        HttpURLConnection connection = (HttpURLConnection) target.openConnection();
        try {
            connection.setConnectTimeout(15_000);
            connection.setReadTimeout(timeoutMs);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept", "*/*");
            connection.setRequestProperty("Accept-Encoding", "identity");
            for (Map.Entry<String, String> header : requestHeaders.entrySet()) {
                set(connection, header.getKey(), header.getValue());
            }
            if (body != null) {
                byte[] payload = body.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(payload.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(payload);
                }
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new IOException("HTTP " + status);
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[16 * 1024];
                int read;
                while ((read = in.read(chunk)) != -1) {
                    if (buffer.size() + read > 6 * 1024 * 1024) throw new IOException("Response too large");
                    buffer.write(chunk, 0, read);
                }
                return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    static boolean sameOrigin(String first, String second) {
        if (first == null || second == null || first.isBlank() || second.isBlank()) return false;
        try {
            URL a = new URL(first);
            URL b = new URL(second);
            return a.getProtocol().equalsIgnoreCase(b.getProtocol())
                    && a.getHost().toLowerCase(Locale.ROOT).equals(b.getHost().toLowerCase(Locale.ROOT))
                    && effectivePort(a) == effectivePort(b);
        } catch (IOException | IllegalArgumentException malformed) {
            return false;
        }
    }

    private static int effectivePort(URL url) {
        return url.getPort() < 0 ? url.getDefaultPort() : url.getPort();
    }
}
