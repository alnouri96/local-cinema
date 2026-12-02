package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.net.Uri;
import android.widget.Toast;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Tracks;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executor;

/** Progressive track groups carry their source index, even when grouped by different renderers. */
final class CinemaEmbeddedAudio {
    private final CinemaHlsActivity host;
    private Uri restoredUri;
    private Uri probedUri;
    private int requested = -1;
    private int pendingManual = -1;
    private Track lastManual;

    CinemaEmbeddedAudio(CinemaHlsActivity host) {
        this.host = host;
    }

    record Track(Tracks.Group group, int index) {
        Format format() { return group.getTrackFormat(index); }
        boolean selected() { return group.isTrackSelected(index); }
    }

    void addChoices(ExoPlayer player, List<CinemaPreferredAudio.Track> choices) {
        var audio = tracks(player.getCurrentTracks(), host.embeddedFile());
        for (int i = 0; i < audio.size(); i++) {
            int ordinal = i;
            Track track = audio.get(i);
            Format format = track.format();
            String language = format.language == null || format.language.isBlank()
                    ? CinemaUi.label(host, "لغة غير معروفة", "Unknown language")
                    : CinemaPreferredAudio.displayName(host, format.language);
            String codec = format.codecs != null ? format.codecs : format.sampleMimeType;
            String label = language + (codec == null ? "" : " · " + codec)
                    + (format.channelCount > 0 ? " · " + format.channelCount + CinemaUi.label(host, " قناة", " ch") : "");
            choices.add(new CinemaPreferredAudio.Track(label, track.selected(), () -> {
                lastManual = track;
                pendingManual = ordinal;
                select(player, track, ordinal);
            }));
        }
    }

    void tracksChanged(ExoPlayer player, Tracks tracks, Executor io) {
        var media = host.getIntent().getData();
        boolean file = host.embeddedFile();
        var audio = tracks(tracks, file);
        if (pendingManual >= 0 && pendingManual < audio.size() && audio.get(pendingManual).selected()) {
            rememberSelection(pendingManual);
        }
        if (media != null && !audio.isEmpty() && !media.equals(restoredUri)) {
            lastManual = null;
            restoredUri = media;
            applyPreference(player, audio, file);
        }
        if (!file || player.getPlaybackState() == androidx.media3.common.Player.STATE_IDLE || !mayOmitTracks(tracks)) return;
        Uri source = host.audioSource();
        if (source == null || source.equals(probedUri)) return;
        probedUri = source;
        var headers = host.fileHeaders();
        io.execute(() -> {
            // A demuxer can omit an entire entry, e.g. an A_MLP track in Matroska.
            var inventory = CinemaEngineBoundary.probeStreamMetadata(host.getApplicationContext(), source, headers);
            if (inventory.getAudioTrackNb() <= audio.size()) return;
            host.runOnUiThread(() -> {
                if (host.isDestroyed() || host.isFinishing() || !source.equals(host.audioSource())) return;
                int saved = CinemaTrackChoices.audio(host, media);
                if (lastManual != null) {
                    Format format = lastManual.format();
                    saved = CinemaPreferredAudio.nativeOrdinal(inventory, requested, audio.size(),
                            format.sampleMimeType, format.language, format.channelCount);
                }
                if (!host.handOffAudio(saved, lastManual != null, List.of())) probedUri = null;
            });
        });
    }

    void priorityChanged(ExoPlayer player) {
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setPreferredAudioLanguages(CinemaPreferredAudio.languages(host)).build());
        if (host.embeddedFile()) applyPreference(player, tracks(player.getCurrentTracks(), true), true);
    }

    private void applyPreference(ExoPlayer player, List<Track> audio, boolean file) {
        int index = CinemaTrackChoices.audio(host, host.getIntent().getData());
        if ((index < 0 || index >= audio.size()) && file) index = preferred(host, audio);
        if (index >= 0 && index < audio.size()) select(player, audio.get(index), index);
    }

    private void select(ExoPlayer player, Track track, int ordinal) {
        requested = ordinal;
        if (!track.group().isTrackSupported(track.index(), true)) {
            if (!host.handOffAudio(ordinal, pendingManual == ordinal, tracks(player.getCurrentTracks(), true))) {
                pendingManual = -1;
                Toast.makeText(host, CinemaUi.label(host, "تعذّر تشغيل المسار الصوتي", "Could not play this audio track"),
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setOverrideForType(new TrackSelectionOverride(track.group().getMediaTrackGroup(), track.index())).build());
        if (track.selected() && pendingManual == ordinal) rememberSelection(ordinal);
    }

    private void rememberSelection(int ordinal) {
        CinemaTrackChoices.audio(host, host.getIntent().getData(), ordinal);
        pendingManual = -1;
    }

    boolean recover(ExoPlayer player, PlaybackException error) {
        return audioFailure(error) && host.handOffAudio(requested, pendingManual >= 0 && pendingManual == requested,
                tracks(player.getCurrentTracks(), true));
    }

    static void describeTrack(android.content.Intent intent, List<Track> audio, int ordinal) {
        if (ordinal < 0 || ordinal >= audio.size()) return;
        var format = audio.get(ordinal).format();
        intent.putExtra("cinema_audio_mime", format.sampleMimeType);
        intent.putExtra("cinema_audio_language", format.language);
        intent.putExtra("cinema_audio_channels", format.channelCount);
        intent.putExtra("cinema_exposed_audio_count", audio.size());
    }

    static List<Track> tracks(Tracks tracks, boolean progressive) {
        List<Track> audio = new ArrayList<>();
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) audio.add(new Track(group, i));
        }
        if (progressive) audio.sort(Comparator.comparingInt(track -> sourceIndex(track.group())));
        return audio;
    }

    private static int sourceIndex(Tracks.Group group) {
        String id = group.getMediaTrackGroup().id;
        // MergingMediaSource prefixes the source number when a side-loaded subtitle is present.
        try { return Integer.parseInt(id.substring(id.lastIndexOf(':') + 1)); }
        catch (NumberFormatException ignored) { return Integer.MAX_VALUE; }
    }

    static int preferred(Context context, List<Track> audio) {
        List<String> languages = CinemaPreferredAudio.priorityList(context);
        int best = -1;
        int bestLanguage = Integer.MAX_VALUE;
        int bestRole = -1;
        int bestChannels = -1;
        int bestDefault = -1;
        for (int i = 0; i < audio.size(); i++) {
            Format f = audio.get(i).format();
            int language = CinemaPreferredAudio.languageRank(languages, f.language, f.label);
            int role = (f.roleFlags & (C.ROLE_FLAG_COMMENTARY | C.ROLE_FLAG_DESCRIBES_VIDEO)) == 0 ? 1 : 0;
            int preferred = (f.selectionFlags & C.SELECTION_FLAG_DEFAULT) != 0 ? 1 : 0;
            if (best < 0 || language < bestLanguage || language == bestLanguage && (role > bestRole
                    || role == bestRole && (f.channelCount > bestChannels
                    || f.channelCount == bestChannels && preferred > bestDefault))) {
                best = i;
                bestLanguage = language;
                bestRole = role;
                bestChannels = f.channelCount;
                bestDefault = preferred;
            }
        }
        return best;
    }

    static boolean audioFailure(PlaybackException error) {
        return error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
                || error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
                || error instanceof ExoPlaybackException ex && ex.type == ExoPlaybackException.TYPE_RENDERER
                && ex.rendererFormat != null && MimeTypes.isAudio(ex.rendererFormat.sampleMimeType);
    }

    static boolean mayOmitTracks(Tracks tracks) {
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_VIDEO) continue;
            String container = group.getTrackFormat(0).containerMimeType;
            if (MimeTypes.VIDEO_MATROSKA.equals(container) || MimeTypes.VIDEO_MP4.equals(container)) return true;
        }
        return false;
    }
}
