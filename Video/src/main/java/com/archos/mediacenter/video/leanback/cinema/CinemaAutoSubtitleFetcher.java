package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.net.Uri;
import android.widget.Toast;

import com.archos.mediacenter.video.R;
import com.meedx.providers.SubtitleMatch;
import com.meedx.providers.UnifiedSubtitleConfig;
import com.meedx.providers.UnifiedSubtitleEngine;

import java.util.List;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Shared DRY one-click "Auto-Download from Internet Now" runner used by all
 * CinemaSubtitleHubDialog callers (PlayerActivity, CinemaHlsActivity, Details, Series).
 * Resolves metadata accurately, picks the highest-scoring subtitle in the preferred language,
 * saves it cleanly via SubtitleStorage, and delivers the saved URI (or triggers fallback search).
 */
public final class CinemaAutoSubtitleFetcher {
    private CinemaAutoSubtitleFetcher() {}

    public static void fetchNow(
            Activity activity,
            Uri targetVideoUri,
            String rawTitle,
            String englishTitleHint,
            String knownImdb,
            int knownYear,
            boolean isSeries,
            int season,
            int episode,
            Consumer<Uri> onSavedUri,
            Runnable onNoMatchFallback) {
        fetchNow(activity, targetVideoUri, rawTitle, englishTitleHint, null, knownImdb, 0L, knownYear,
                isSeries, season, episode, null, 0L, null, null, false, onSavedUri, onNoMatchFallback);
    }

    public static void fetchNow(
            Activity activity,
            Uri targetVideoUri,
            String rawTitle,
            String englishTitleHint,
            String knownImdb,
            int knownYear,
            boolean isSeries,
            int season,
            int episode,
            String videoFilename,
            long videoSize,
            String videoHash,
            String addonItemId,
            Consumer<Uri> onSavedUri,
            Runnable onNoMatchFallback) {
        fetchNow(activity, targetVideoUri, rawTitle, englishTitleHint, null, knownImdb, 0L, knownYear,
                isSeries, season, episode, videoFilename, videoSize, videoHash, addonItemId, false,
                onSavedUri, onNoMatchFallback);
    }

    public static void fetchNow(
            Activity activity,
            Uri targetVideoUri,
            String rawTitle,
            String englishTitleHint,
            String alternateDbTitle,
            String knownImdb,
            long knownTmdbId,
            int knownYear,
            boolean isSeries,
            int season,
            int episode,
            String videoFilename,
            long videoSize,
            String videoHash,
            String addonItemId,
            boolean authoritativePosterTitle,
            Consumer<Uri> onSavedUri,
            Runnable onNoMatchFallback) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Toast.makeText(activity, R.string.cinema_sub_auto_fetching_now, Toast.LENGTH_SHORT).show();
        String leaf = videoFilename != null && !videoFilename.isBlank() ? videoFilename
                : targetVideoUri == null ? "" : targetVideoUri.getLastPathSegment();
        var params = new UnifiedSubtitleEngine.VideoParams(leaf, Math.max(0L, videoSize),
                videoHash == null ? "" : videoHash, addonItemId == null ? "" : addonItemId);
        runFetch(activity, targetVideoUri, UnifiedSubtitleConfig.primaryLanguage(activity), false, true, () -> true,
                () -> UnifiedSubtitleEngine.resolveQuery(activity.getApplicationContext(),
                        rawTitle, englishTitleHint, alternateDbTitle, knownImdb, knownTmdbId,
                        knownYear, isSeries, season, episode, authoritativePosterTitle),
                params, onSavedUri, onNoMatchFallback);
    }

    public static void fetchForPlayback(Activity activity, Uri video, long videoId, String showOrMovieTitle,
                                        int season, int episode, boolean startup, BooleanSupplier current,
                                        Consumer<Uri> onSavedUri, Runnable onNoMatch) {
        fetchForPlayback(activity, video, videoId, showOrMovieTitle, season, episode,
                UnifiedSubtitleConfig.primaryLanguage(activity), startup, false, current, onSavedUri, onNoMatch);
    }

    public static void fetchForPlayback(Activity activity, Uri video, long videoId, String showOrMovieTitle,
                                        int season, int episode, String language, boolean startup, boolean explicit,
                                        BooleanSupplier current, Consumer<Uri> onSavedUri, Runnable onNoMatch) {
        BooleanSupplier active = () -> current.getAsBoolean() && (explicit
                || canFetchAutomatically(activity, video, language));
        if (!active.getAsBoolean()) return;
        if (!startup) {
            Toast.makeText(activity, R.string.cinema_sub_auto_fetching_now, Toast.LENGTH_SHORT).show();
        }
        runFetch(activity, video, language, startup, explicit, active, () -> {
            var app = activity.getApplicationContext();
            var intent = activity.getIntent();
            var indexed = SubtitleSources.indexedVideo(app, videoId);
            var seed = SubtitleSources.resolveSeed(app, indexed, indexed == null ? showOrMovieTitle : null,
                    intent.getStringExtra("english_title"), intent.getStringExtra("imdb_id"),
                    intent.getLongExtra("tmdb_id", 0L), intent.getIntExtra("release_year", -1));
            String title = seed.primaryPosterTitle();
            if (title.isBlank()) title = showOrMovieTitle;
            if ((title.isBlank() || "video".equalsIgnoreCase(title)) && video != null) {
                title = UnifiedSubtitleEngine.cleanRawTitle(video.getLastPathSegment());
            }
            int targetSeason = seed.season() >= 0 ? seed.season() : season;
            int targetEpisode = seed.episode() > 0 ? seed.episode() : episode;
            if ((targetSeason < 0 || targetEpisode <= 0) && video != null) {
                var number = SubtitleMatch.episodeNumber(video.getPath(), targetSeason);
                if (number != null) {
                    if (targetSeason < 0) targetSeason = number.season();
                    if (targetEpisode <= 0) targetEpisode = number.episode();
                }
            }
            return UnifiedSubtitleEngine.resolveQuery(app, title, seed.englishTitleHint(), seed.alternateDbTitle(),
                    seed.imdbId(), seed.tmdbId(), seed.year(), seed.isSeries() || targetEpisode > 0,
                    targetSeason, targetEpisode, seed.hasIndexedRecord());
        }, new UnifiedSubtitleEngine.VideoParams(video == null ? "" : video.getLastPathSegment(), 0L, "", ""),
                onSavedUri, onNoMatch);
    }

    private static boolean canFetchAutomatically(Activity activity, Uri video, String language) {
        var selection = UnifiedSubtitleConfig.primarySelection(activity, CinemaTrackChoices.primaryMode(activity, video));
        return selection.language().equals(language) && selection.sources().contains(UnifiedSubtitleConfig.PRIO_ONLINE)
                && !CinemaTrackChoices.hasManualPrimary(activity, video);
    }

    private static void runFetch(Activity activity, Uri video, String language, boolean startup,
                                 boolean manualBinding, BooleanSupplier current,
                                 Supplier<UnifiedSubtitleEngine.ResolvedQuery> query,
                                 UnifiedSubtitleEngine.VideoParams params, Consumer<Uri> onSavedUri, Runnable onNoMatch) {
        BooleanSupplier active = () -> !activity.isFinishing() && !activity.isDestroyed() && current.getAsBoolean();
        new Thread(() -> {
            if (!active.getAsBoolean()) return;
            Match found = null;
            try {
                if (video != null && !language.isBlank()) {
                    found = downloadBest(activity, video, query.get(), params, language, manualBinding, active);
                }
            } catch (RuntimeException unavailable) {
                // Resolving metadata can fail before there is a runnable provider.
            }
            Match match = found;
            activity.runOnUiThread(() -> {
                if (!active.getAsBoolean()) return;
                if (match != null) {
                    if (onSavedUri != null) onSavedUri.accept(match.download().current().uri());
                    showInstalled(activity, video, match.download(), language, match.source(), startup);
                } else {
                    if (!startup) Toast.makeText(activity, R.string.cinema_sub_auto_fetch_none, Toast.LENGTH_SHORT).show();
                    if (onNoMatch != null) onNoMatch.run();
                }
            });
        }, "cinema-auto-sub-now").start();
    }

    record Match(SubtitleStorage.Download download, String source) {}

    static Match downloadBest(Activity activity, Uri video, UnifiedSubtitleEngine.ResolvedQuery query,
                              UnifiedSubtitleEngine.VideoParams params, String language, boolean manual,
                              BooleanSupplier current) {
        if (!current.getAsBoolean()) return null;
        var app = activity.getApplicationContext();
        var candidates = UnifiedSubtitleEngine.search(app, query, List.of(language),
                UnifiedSubtitleConfig.selectedSearchSources(app), params);
        int attempts = 0;
        for (var candidate : candidates) {
            if (!current.getAsBoolean() || attempts >= 3) break;
            if (!language.equals(candidate.languageCanon) || candidate.score < 0) continue;
            attempts++;
            try {
                var files = UnifiedSubtitleEngine.downloadPack(app, candidate);
                var selected = SubtitleStorage.bestEpisodeFile(files, params.filename(), candidate.releaseName,
                        query.season, query.episode);
                if (selected == null) continue;
                try (SubtitleStorage storage = new SubtitleStorage(app)) {
                    var download = storage.installDownload(video, selected, files, candidate.releaseName,
                            language, candidate.sourceBadge, query.season, query.episode, manual, current);
                    return new Match(download, candidate.sourceBadge);
                }
            } catch (java.util.concurrent.CancellationException cancelled) {
                return null;
            } catch (Exception unavailable) {
                // Try the next ranked candidate if the release cannot be downloaded or opened.
            }
        }
        return null;
    }

    static void showInstalled(Activity activity, Uri video, SubtitleStorage.Download download, String language,
                              String source, boolean automatic) {
        boolean ar = CinemaUi.arabic(activity);
        boolean smb = SubtitleStorage.isSmb(video);
        String languageName = UnifiedSubtitleConfig.languageDisplay(language, ar);
        String message = download.current() == null
                ? (ar ? "لا توجد ترجمة مطابقة للحلقة الحالية." : "No subtitle matches the current episode.")
                : automatic
                ? (ar ? "تم تحميل وتفعيل الترجمة " + languageName + " تلقائياً" : languageName + " subtitles downloaded and enabled automatically")
                : (ar ? "تم تحميل وتفعيل الترجمة من " : "Subtitle applied from ") + source;
        if (smb && download.current() != null) {
            switch (download.current().location()) {
                case TV_STORAGE -> message = activity.getString(R.string.cinema_sub_smb_tv_fallback);
                case CACHE -> message = activity.getString(R.string.cinema_sub_smb_cache_fallback);
            }
        }
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
        if (download.pack()) {
            var locations = new java.util.ArrayList<String>();
            if (download.installed() > 0) locations.add(activity.getString(smb
                    ? R.string.cinema_sub_pack_smb : R.string.cinema_sub_pack_beside_video, download.installed()));
            if (download.onTv() > 0) locations.add(activity.getString(R.string.cinema_sub_pack_tv, download.onTv()));
            if (download.cached() > 0) locations.add(activity.getString(R.string.cinema_sub_pack_cache, download.cached()));
            if (!locations.isEmpty()) {
                Toast.makeText(activity, activity.getString(R.string.cinema_sub_pack_saved,
                        String.join(" · ", locations)), Toast.LENGTH_LONG).show();
            }
            if (download.skipped() > 0) {
                Toast.makeText(activity, R.string.cinema_sub_pack_incomplete, Toast.LENGTH_LONG).show();
            }
        }
    }
}
