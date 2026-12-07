package com.archos.mediacenter.video.leanback.cinema;

import android.content.Intent;
import android.os.Handler;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.utils.PlayUtils;
import com.meedx.providers.StremioAddons;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;

/** Supplies same-season episode actions from the library queue or Stremio catalog. */
final class CinemaEpisodeNavigation {
    private final CinemaHlsActivity player;
    private final Intent playback;
    private final int season, episode;
    private List<StremioAddons.EpisodeChoice> seasonEpisodes = List.of();
    private int episodeIndex = -1;
    private String addonSeriesId;
    private StremioAddons.Addon addon;

    CinemaEpisodeNavigation(CinemaHlsActivity player) {
        this.player = player;
        playback = player.getIntent();
        season = playback.getIntExtra("season", -1);
        episode = playback.getIntExtra("episode", 0);
    }

    boolean isSeriesEpisode() {
        var queue = playback.getStringArrayListExtra(PlayUtils.EXTRA_EPISODE_URIS);
        if (queue != null && !queue.isEmpty()) return true;
        if (season < 0 || episode <= 0) return false;
        if (playback.getLongExtra("show_id", 0L) > 0) return true;
        String type = playback.getStringExtra("media_type");
        return "series".equalsIgnoreCase(type) || "anime".equalsIgnoreCase(type)
                || "episode".equalsIgnoreCase(type) && (playback.getStringExtra("addon_item_id") != null
                        || playback.getLongExtra("tmdb_id", 0L) > 0 || !string("imdb_id").isBlank());
    }

    void load(ExecutorService executor, Handler main, Runnable updated) {
        String streamId = string("addon_item_id");
        if (streamId.isBlank() || !isSeriesEpisode()) return;
        String manifest = string("addon_base_url");
        String expectedId = string(CinemaPlaybackRouter.EXTRA_ADDON_SERIES_ID);
        String seriesId = expectedId.isBlank() ? stripEpisodeSuffix(streamId) : expectedId;
        String imdb = string("imdb_id");
        executor.execute(() -> {
            var provider = StremioAddons.list(player).stream()
                    .filter(candidate -> candidate.enabled && manifest.equals(candidate.manifestUrl))
                    .findFirst().orElse(null);
            var episodes = StremioAddons.episodes(provider, addonType(), seriesId);
            if (episodes.isEmpty() && !imdb.isBlank() && !imdb.equals(seriesId)) {
                episodes = StremioAddons.episodes(null, imdb);
            }
            var sameSeason = episodes.stream().filter(row -> row.season() == season).collect(Collectors.toList());
            main.post(() -> {
                if (player.isFinishing() || player.isDestroyed()) return;
                addon = provider;
                addonSeriesId = seriesId;
                seasonEpisodes = sameSeason;
                for (int i = 0; i < sameSeason.size(); i++) {
                    if (sameSeason.get(i).episode() == episode) {
                        episodeIndex = i;
                        break;
                    }
                }
                updated.run();
            });
        });
    }

    boolean hasNeighbor(int direction) {
        int neighbor = episodeIndex + direction;
        return CinemaLibraryPlayback.hasNeighbor(playback, direction)
                || episodeIndex >= 0 && neighbor >= 0 && neighbor < seasonEpisodes.size();
    }

    void advance(int direction, ExecutorService executor, Handler main) {
        if (player.isFinishing() || !hasNeighbor(direction)) return;
        if (CinemaLibraryPlayback.hasNeighbor(playback, direction)) {
            CinemaLibraryPlayback.advance(player, direction);
            return;
        }
        var next = seasonEpisodes.get(episodeIndex + direction);
        String title = CinemaHomeFragment.stripGenericEpisodeTokens(next.title());
        if (title.isBlank()) title = player.getString(R.string.addon_episode_numbered, next.season(), next.episode());
        var selection = new CinemaAddonPicker.Selection(title,
                next.streamId().isBlank() ? addonSeriesId : next.streamId(), string("imdb_id"),
                playback.getLongExtra("tmdb_id", 0L), addonType(), next.season(), next.episode(),
                addon, string("addon_poster"), string("addon_heading"), addonSeriesId);
        CinemaAddonPicker.request(player, executor, main, () -> selection,
                () -> !player.isFinishing() && !player.isDestroyed(), player::finish);
    }

    private String addonType() {
        return "anime".equalsIgnoreCase(string(CinemaPlaybackRouter.EXTRA_ADDON_TYPE)) ? "anime" : "series";
    }

    private String string(String key) {
        String value = playback.getStringExtra(key);
        return value == null ? "" : value;
    }

    private static String stripEpisodeSuffix(String id) {
        return id.replaceFirst("(?i)^((?:tt|tmdb:)[0-9]+):[0-9]+:[0-9]+$", "$1")
                .replaceFirst("(?i)^(kitsu:[0-9]+):[0-9]+$", "$1");
    }
}
