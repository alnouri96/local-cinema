package com.archos.mediacenter.video.leanback.cinema;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper;
import com.archos.mediacenter.video.browser.adapters.object.Base;
import com.archos.mediacenter.video.browser.adapters.object.Episode;
import com.archos.mediacenter.video.browser.adapters.object.Movie;
import com.archos.mediacenter.video.browser.adapters.object.Tvshow;
import com.archos.mediacenter.video.browser.adapters.object.Video;
import com.archos.mediacenter.video.browser.loader.VideoLoader;
import com.archos.mediaprovider.video.VideoStore;
import com.meedx.providers.TraktSyncClient;
import com.meedx.providers.UnifiedSubtitleEngine;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Official media identities, local collection edits and poster state. */
final class CinemaCollections {
    static final String FAVORITES = "favorites";
    static final String WATCHLIST = "watchlist";
    static final String WATCHED = "watched";
    private static final String EDITS = "cinema_collection_edits";
    private static final Map<Base, Media> IDENTITIES = new WeakHashMap<>();
    private static long badgesEpoch = -1L;
    private static Snapshot badges;

    private CinemaCollections() {}

    record Media(String type, String title, int year, String imdb, long tmdb, long trakt, int season, int episode) {
        Media {
            type = "episode".equals(type) || episode > 0 ? "episode"
                    : "show".equals(type) || "series".equals(type) ? "show" : "movie";
            title = title == null ? "" : title.trim();
            imdb = imdb == null ? "" : imdb.trim().toLowerCase(Locale.ROOT);
            if (!imdb.matches("tt[0-9]+")) imdb = "";
        }

        boolean show() { return !"movie".equals(type); }
        boolean hasId() { return trakt > 0 || tmdb > 0 || !imdb.isEmpty(); }
        String key() {
            String value = !imdb.isEmpty() ? imdb : tmdb > 0 ? "tmdb:" + tmdb : trakt > 0 ? "trakt:" + trakt
                    : "title:" + CinemaWatchStore.normalizeTitle(title) + ":" + year;
            return !hasId() && title.isBlank() ? "" : type + ":" + value
                    + ("episode".equals(type) ? ":S" + season + "E" + episode : "");
        }

        Media work() {
            return "episode".equals(type) ? new Media("show", title, year, imdb, tmdb, trakt, 0, 0) : this;
        }
    }

    static boolean same(Media a, Media b) {
        if (a == null || b == null || !a.type.equals(b.type) || a.season != b.season || a.episode != b.episode) return false;
        boolean imdbComparable = !a.imdb.isEmpty() && !b.imdb.isEmpty();
        boolean tmdbComparable = a.tmdb > 0 && b.tmdb > 0;
        boolean traktComparable = a.trakt > 0 && b.trakt > 0;
        if (sameOfficialId(a, b)) return true;
        if (imdbComparable || tmdbComparable || traktComparable || (a.year > 0 && b.year > 0 && a.year != b.year)) return false;
        String normalized = CinemaWatchStore.normalizeTitle(a.title);
        return !normalized.isEmpty() && normalized.equals(CinemaWatchStore.normalizeTitle(b.title));
    }

    private static boolean sameOfficialId(Media a, Media b) {
        return (!a.imdb.isEmpty() && a.imdb.equals(b.imdb)) || (a.tmdb > 0 && a.tmdb == b.tmdb)
                || (a.trakt > 0 && a.trakt == b.trakt);
    }

    static Media from(CinemaWatchStore.TraktItem item) {
        return new Media(item.mediaType(), item.title(), item.year(), item.imdbId(), item.tmdbId(), item.traktId(),
                item.season(), item.episode());
    }

    private static Media from(JSONObject item) {
        return new Media(item.optString("media_type"), item.optString("title"), item.optInt("year"),
                item.optString("imdb_id"), item.optLong("tmdb_id"), item.optLong("trakt_id"),
                item.optInt("season"), item.optInt("episode"));
    }

    static Media from(CinemaWatchStore.StreamEntry stream) {
        return new Media(stream.mediaType(), cleanTitle(stream.title()), 0, stream.imdbId(), stream.tmdbId(), 0,
                stream.season(), stream.episode());
    }

    static synchronized Media from(Context context, Base item) {
        Media cached = IDENTITIES.get(item);
        if (cached != null) return cached;
        Media media = readMedia(context, item);
        IDENTITIES.put(item, media);
        return media;
    }

    private static Media readMedia(Context context, Base item) {
        if (item == null) return new Media("movie", "", 0, "", 0, 0, 0, 0);
        boolean episode = item instanceof Episode;
        boolean show = episode || item instanceof Tvshow;
        String title = item instanceof Episode ep ? ep.getShowName() : item.getName();
        int year = item instanceof Movie movie ? movie.getYear() : item instanceof Tvshow series ? series.getYear() : 0;
        long tmdb = item instanceof Movie movie ? movie.getOnlineId() : 0L;
        String imdb = "";
        int season = item instanceof Episode ep ? ep.getSeasonNumber() : 0;
        int number = item instanceof Episode ep ? ep.getEpisodeNumber() : 0;
        if (item instanceof Video video) {
            CinemaWatchStore.Identity identity = CinemaWatchStore.getIdentity(context, "v:" + video.getId());
            if (identity != null) {
                imdb = identity.imdbId();
                if (tmdb <= 0) tmdb = identity.tmdbId();
                if (year <= 0) year = identity.year();
                if (identity.title() != null && !identity.title().isBlank()) title = identity.title();
            }
        }
        var parsed = CinemaPosters.query(item, show);
        if (year <= 0) year = parsed.year();
        if (item instanceof Video || item instanceof Tvshow) {
            String selection = item instanceof Video ? "_id=?"
                    : VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID + "=?";
            long id = item instanceof Video video ? video.getId() : ((Tvshow) item).getTvshowId();
            String[] projection = show
                    ? new String[]{VideoStore.Video.VideoColumns.SCRAPER_S_IMDB_ID, VideoStore.Video.VideoColumns.SCRAPER_S_ONLINE_ID,
                        VideoStore.Video.VideoColumns.SCRAPER_S_NAME}
                    : new String[]{VideoStore.Video.VideoColumns.SCRAPER_M_IMDB_ID, VideoStore.Video.VideoColumns.SCRAPER_M_ONLINE_ID,
                        VideoStore.Video.VideoColumns.SCRAPER_TITLE};
            if (id > 0 && id < 900_000_000L) {
                try (Cursor cursor = context.getContentResolver().query(VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
                        projection, selection, new String[]{Long.toString(id)}, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        if (cursor.getString(0) != null && !cursor.getString(0).isBlank()) imdb = cursor.getString(0);
                        if (cursor.getLong(1) > 0) tmdb = cursor.getLong(1);
                        if (cursor.getString(2) != null && !cursor.getString(2).isBlank()) {
                            return new Media(episode ? "episode" : show ? "show" : "movie", cursor.getString(2),
                                    year, imdb, tmdb, 0, season, number);
                        }
                    }
                } catch (RuntimeException ignored) {}
            }
        }
        String fallback = cleanTitle(title);
        if (fallback.isBlank()) fallback = parsed.title();
        return new Media(episode ? "episode" : show ? "show" : "movie", fallback, year, imdb, tmdb, 0, season, number);
    }

    private static String cleanTitle(String title) {
        return title == null ? "" : UnifiedSubtitleEngine.cleanRawTitle(title);
    }

    static void createTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + EDITS + " (list_type TEXT NOT NULL, item_key TEXT NOT NULL,"
                + "media_type TEXT, title TEXT, year INTEGER, imdb_id TEXT, tmdb_id INTEGER, trakt_id INTEGER,"
                + "added INTEGER, updated_at INTEGER, PRIMARY KEY(list_type,item_key))");
    }

    private record Edit(String key, Media media, boolean added, long timestamp) {}

    private static List<Edit> edits(SQLiteDatabase db, String list) {
        List<Edit> out = new ArrayList<>();
        try (Cursor rows = db.query(EDITS,
                new String[]{"item_key","media_type","title","year","imdb_id","tmdb_id","trakt_id","added","updated_at"},
                "list_type=?", new String[]{list}, null, null, "updated_at ASC")) {
            while (rows.moveToNext()) {
                Media media = new Media(rows.getString(1), rows.getString(2), rows.getInt(3), rows.getString(4),
                        rows.getLong(5), rows.getLong(6), 0, 0);
                out.add(new Edit(rows.getString(0), media, rows.getInt(7) == 1, rows.getLong(8)));
            }
        }
        return out;
    }

    private static ContentValues values(String list, Media media, long timestamp) {
        ContentValues row = new ContentValues();
        row.put("list_type", list);
        row.put("item_key", media.key());
        row.put("media_type", media.type);
        row.put("title", media.title);
        row.put("year", media.year);
        row.put("imdb_id", media.imdb);
        row.put("tmdb_id", media.tmdb);
        row.put("trakt_id", media.trakt);
        row.put("updated_at", timestamp);
        return row;
    }

    static boolean contains(Context context, String list, Media media) {
        return rows(context, list).stream().anyMatch(item -> same(from(item).work(), media.work()));
    }

    static boolean toggle(Context context, String list, Media media) {
        boolean add = !contains(context, list, media);
        set(context, list, media, add);
        return add;
    }

    static void bindFavoriteChip(TextView view, boolean active) {
        if (view == null) return;
        Context context = view.getContext();
        CinemaActionChip.setLabel(view, active ? CinemaUi.label(context, "في المفضلة", "In Favorites")
                : CinemaUi.label(context, "المفضلة", "Favorites"));
        CinemaActionChip.setActive(view, active);
    }

    static void set(Context context, String list, Media source, boolean added) {
        Media media = source.work();
        if (media.key().isBlank()) return;
        SQLiteDatabase db = CinemaWatchStore.get(context).getWritableDatabase();
        db.beginTransaction();
        try {
            long timestamp = System.currentTimeMillis();
            for (Edit previous : edits(db, list)) {
                if (same(media, previous.media)) {
                    timestamp = Math.max(timestamp, previous.timestamp + 1);
                    db.delete(EDITS, "list_type=? AND item_key=?", new String[]{list, previous.key});
                }
            }
            ContentValues edit = values(list, media, timestamp);
            edit.put("added", added ? 1 : 0);
            db.insertWithOnConflict(EDITS, null, edit, SQLiteDatabase.CONFLICT_REPLACE);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (!added && WATCHLIST.equals(list)) removeLegacyAliases(context, media);
        invalidate(context);
        CinemaWatchStore.syncCollectionAsync(context, list);
    }

    static List<CinemaWatchStore.TraktItem> rows(Context context, String list) {
        var rows = new ArrayList<>(CinemaWatchStore.listTraktItems(context, list));
        if (WATCHED.equals(list)) return rows;
        for (Edit edit : edits(CinemaWatchStore.get(context).getReadableDatabase(), list)) {
            CinemaWatchStore.TraktItem matched = null;
            for (var row : rows) if (same(from(row).work(), edit.media)) { matched = row; break; }
            rows.removeIf(item -> same(from(item).work(), edit.media));
            if (edit.added) rows.add(0, item(list, matched == null ? edit.media : combine(from(matched), edit.media), edit.timestamp));
        }
        return rows;
    }

    static boolean removed(Context context, String list, Media media) {
        for (Edit edit : edits(CinemaWatchStore.get(context).getReadableDatabase(), list)) {
            if (same(edit.media, media.work())) return !edit.added;
        }
        return false;
    }

    static Media combine(Media preferred, Media other) {
        return new Media(preferred.type, preferred.title.isBlank() ? other.title : preferred.title,
                preferred.year > 0 ? preferred.year : other.year, preferred.imdb.isEmpty() ? other.imdb : preferred.imdb,
                preferred.tmdb > 0 ? preferred.tmdb : other.tmdb, preferred.trakt > 0 ? preferred.trakt : other.trakt,
                preferred.season, preferred.episode);
    }

    private static CinemaWatchStore.TraktItem item(String list, Media media, long timestamp) {
        return new CinemaWatchStore.TraktItem(list, media.key(), media.type, media.title, media.imdb, media.tmdb,
                media.season, media.episode, media.year, 0.0, 0L, 0L, timestamp, media.trakt);
    }

    static int sync(Context context, String list) throws Exception {
        long session = TraktSyncClient.sessionRevision();
        SQLiteDatabase db = CinemaWatchStore.get(context).getWritableDatabase();
        List<Edit> sent = new ArrayList<>();
        var cached = CinemaWatchStore.listTraktItems(context, list);
        boolean favorite = FAVORITES.equals(list);
        boolean uploadFailed = false;
        for (Edit edit : edits(db, list)) {
            Media media = edit.media;
            for (var row : cached) {
                Media previous = from(row);
                if (same(previous, media)) {
                    media = combine(previous, media);
                    break;
                }
            }
            if (!media.hasId()) {
                Video local = findLocal(context, media);
                if (local != null) media = combine(media, readMedia(context, local).work());
            }
            if (session != TraktSyncClient.sessionRevision()) throw new java.io.IOException("Trakt session changed");
            if (media.hasId()) {
                if (TraktSyncClient.syncCollectionItem(context, favorite, media.show(),
                        media.imdb, media.tmdb, media.trakt, edit.added)) {
                    sent.add(new Edit(edit.key, media, edit.added, edit.timestamp));
                } else {
                    uploadFailed = true;
                }
            }
        }
        JSONArray remote = favorite ? TraktSyncClient.pullFavorites(context) : TraktSyncClient.pullWatchlist(context);
        if (session != TraktSyncClient.sessionRevision()) throw new java.io.IOException("Trakt session changed");
        db.beginTransaction();
        try {
            db.delete("trakt_items", "list_type=?", new String[]{list});
            if (!favorite) db.delete("trakt_watchlist", null, null);
            for (int i = 0; i < remote.length(); i++) {
                JSONObject row = remote.optJSONObject(i);
                if (row == null) continue;
                Media media = from(row);
                if (media.key().isBlank()) continue;
                ContentValues values = values(list, media, row.optLong("updated_at"));
                db.insertWithOnConflict("trakt_items", null, values, SQLiteDatabase.CONFLICT_REPLACE);
                if (!favorite) {
                    values.remove("list_type");
                    values.remove("trakt_id");
                    db.insertWithOnConflict("trakt_watchlist", null, values, SQLiteDatabase.CONFLICT_REPLACE);
                }
            }
            for (Edit edit : sent) {
                boolean present = false;
                for (int i = 0; i < remote.length(); i++) {
                    JSONObject row = remote.optJSONObject(i);
                    if (row != null && same(edit.media, from(row))) { present = true; break; }
                }
                if (present == edit.added) {
                    db.delete(EDITS, "list_type=? AND item_key=? AND updated_at=?",
                            new String[]{list, edit.key, Long.toString(edit.timestamp)});
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (uploadFailed) throw new java.io.IOException("Some Trakt changes are still pending");
        return remote.length();
    }

    static void invalidate(Context context) {
        synchronized (CinemaCollections.class) {
            badgesEpoch = -1L;
            IDENTITIES.clear();
        }
        context.sendBroadcast(new Intent(CinemaLinkServer.ACTION_WATCH_SYNC_UPDATED).setPackage(context.getPackageName()));
    }

    record Snapshot(List<Media> watched, List<Media> favorites) {
        boolean watched(Media media) {
            return watched.stream().anyMatch(other -> "show".equals(media.type) ? same(other.work(), media) : same(other, media));
        }
        boolean favorite(Media media) {
            return favorites.stream().anyMatch(other -> same(other.work(), media.work()));
        }
    }

    static synchronized Snapshot snapshot(Context context) {
        long epoch = CinemaWatchStore.stateEpoch();
        if (badges == null || badgesEpoch != epoch) {
            badges = new Snapshot(rows(context, WATCHED).stream().map(CinemaCollections::from)
                    .collect(java.util.stream.Collectors.toList()), rows(context, FAVORITES).stream().map(CinemaCollections::from)
                    .collect(java.util.stream.Collectors.toList()));
            badgesEpoch = epoch;
        }
        return badges;
    }

    static Video findLocal(Context context, Media media) {
        List<Video> matches = findLocalMatches(context, media, false);
        return matches.isEmpty() ? null : matches.get(0);
    }

    private static List<Video> findLocalMatches(Context context, Media media, boolean all) {
        String imdb = media.show() ? VideoStore.Video.VideoColumns.SCRAPER_S_IMDB_ID : VideoStore.Video.VideoColumns.SCRAPER_M_IMDB_ID;
        String tmdb = media.show() ? VideoStore.Video.VideoColumns.SCRAPER_S_ONLINE_ID : VideoStore.Video.VideoColumns.SCRAPER_M_ONLINE_ID;
        List<String> selectors = new ArrayList<>();
        List<String> args = new ArrayList<>();
        if (!media.imdb.isEmpty()) {
            selectors.add(imdb + "=?");
            args.add(media.imdb);
        }
        if (media.tmdb > 0) {
            selectors.add(tmdb + "=?");
            args.add(Long.toString(media.tmdb));
        }
        if (!media.title.isBlank()) {
            String title = media.show() ? VideoStore.Video.VideoColumns.SCRAPER_S_NAME : VideoStore.Video.VideoColumns.SCRAPER_TITLE;
            selectors.add(title + "=? COLLATE NOCASE");
            args.add(media.title);
        }
        if (selectors.isEmpty()) return List.of();
        String selection = "(" + String.join(" OR ", selectors) + ") AND "
                + VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER + "=0";
        if ("episode".equals(media.type)) {
            selection += " AND " + VideoStore.Video.VideoColumns.SCRAPER_E_SEASON + "=? AND "
                    + VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE + "=?";
            args.add(Integer.toString(media.season));
            args.add(Integer.toString(media.episode));
        }
        List<Video> exact = new ArrayList<>();
        List<Video> byTitle = new ArrayList<>();
        try (Cursor cursor = context.getContentResolver().query(VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
                VideoLoader.mProjection, selection, args.toArray(new String[0]), "_id DESC")) {
            if (cursor != null) {
                VideoCursorMapper mapper = new VideoCursorMapper();
                mapper.bindColumns(cursor);
                while (cursor.moveToNext()) {
                    Video candidate = (Video) mapper.bind(cursor);
                    Media found = from(context, candidate);
                    Media comparable = "show".equals(media.type) ? found.work() : found;
                    if (!same(media, comparable)) continue;
                    if (sameOfficialId(media, comparable)) {
                        if (!all) return List.of(candidate);
                        exact.add(candidate);
                    } else {
                        byTitle.add(candidate);
                    }
                }
            }
        } catch (RuntimeException ignored) {}
        exact.addAll(byTitle);
        return exact;
    }

    private static void removeLegacyAliases(Context context, Media media) {
        var prefs = PreferenceManager.getDefaultSharedPreferences(context);
        Set<String> paths = new HashSet<>(prefs.getStringSet(CinemaWatchlistActivity.KEY, Set.of()));
        if (paths.isEmpty()) return;
        boolean changed = false;
        for (Video match : findLocalMatches(context, media, true)) changed |= paths.remove(match.getFilePath());
        if (changed) prefs.edit().putStringSet(CinemaWatchlistActivity.KEY, paths).apply();
    }

    static void removeLegacyPath(Context context, Video video) {
        if (video == null || video.getFilePath() == null) return;
        var prefs = PreferenceManager.getDefaultSharedPreferences(context);
        Set<String> paths = new HashSet<>(prefs.getStringSet(CinemaWatchlistActivity.KEY, Set.of()));
        if (paths.remove(video.getFilePath())) prefs.edit().putStringSet(CinemaWatchlistActivity.KEY, paths).apply();
    }

    record Badges(TextView watched, TextView favorite) {
        void bind(boolean seen, boolean liked) {
            watched.setVisibility(seen ? View.VISIBLE : View.GONE);
            favorite.setVisibility(liked ? View.VISIBLE : View.GONE);
        }
    }

    static Badges attachBadges(Context context, FrameLayout poster) {
        LinearLayout strip = new LinearLayout(context);
        strip.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        FrameLayout.LayoutParams placement = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
        placement.leftMargin = CinemaUi.dp(context, 9);
        placement.topMargin = CinemaUi.dp(context, 9);
        poster.addView(strip, placement);
        TextView watched = badge(context, strip, "✓", CinemaUi.label(context, "تمت المشاهدة", "Watched"));
        TextView favorite = badge(context, strip, "♥", CinemaUi.label(context, "المفضلة", "Favorite"));
        return new Badges(watched, favorite);
    }

    private static TextView badge(Context context, LinearLayout strip, String glyph, String description) {
        TextView badge = CinemaUi.text(context, 13, true);
        badge.setText(glyph);
        badge.setContentDescription(description);
        badge.setGravity(Gravity.CENTER);
        badge.setTextColor(CinemaTokens.GOLD);
        badge.setBackground(posterBadgeBackground(context));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(CinemaUi.dp(context, 23), CinemaUi.dp(context, 23));
        size.rightMargin = CinemaUi.dp(context, 5);
        strip.addView(badge, size);
        badge.setVisibility(View.GONE);
        return badge;
    }

    static TextView attachPosterLabel(Context context, FrameLayout poster, String label) {
        TextView badge = CinemaUi.text(context, 11, true);
        badge.setText(label);
        badge.setSingleLine(true);
        badge.setGravity(Gravity.CENTER);
        badge.setTextColor(0xFFF5D47A);
        badge.setPadding(CinemaUi.dp(context, 7), CinemaUi.dp(context, 3),
                CinemaUi.dp(context, 7), CinemaUi.dp(context, 3));
        badge.setBackground(posterBadgeBackground(context));
        FrameLayout.LayoutParams placement = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        placement.rightMargin = CinemaUi.dp(context, 9);
        placement.topMargin = CinemaUi.dp(context, 9);
        poster.addView(badge, placement);
        return badge;
    }

    private static android.graphics.drawable.GradientDrawable posterBadgeBackground(Context context) {
        var background = CinemaUi.rounded(0xE6171717, CinemaUi.dp(context, 12), 0);
        background.setStroke(CinemaUi.dp(context, 1), 0xB3E5A93B);
        return background;
    }
}
