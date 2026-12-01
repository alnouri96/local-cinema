package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.os.Looper;

import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ForwardingRenderer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.RendererConfiguration;
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId;
import androidx.media3.exoplayer.source.SampleStream;
import androidx.media3.exoplayer.text.TextOutput;

import java.util.ArrayList;
import java.util.function.LongSupplier;

@UnstableApi
public final class CinemaSubtitleRenderersFactory extends DefaultRenderersFactory {
    static final String SIDE_LOADED_TRACK_ID = "cinema-side-loaded-subtitle";
    private static final long EMBEDDED_DELAY_US = 100_000L;
    private final LongSupplier delayMs;

    CinemaSubtitleRenderersFactory(Context context, LongSupplier delayMs) {
        super(context);
        this.delayMs = delayMs;
    }

    @Override
    protected void buildTextRenderers(Context context, TextOutput output, Looper outputLooper,
                                      int extensionRendererMode, ArrayList<Renderer> renderers) {
        int first = renderers.size();
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, renderers);
        for (int index = first; index < renderers.size(); index++) {
            renderers.set(index, new ForwardingRenderer(renderers.get(index)) {
                private long embeddedDelayUs;

                @Override
                public void enable(RendererConfiguration configuration, Format[] formats,
                                   SampleStream stream, long positionUs, boolean joining,
                                   boolean mayRenderStartOfStream, long startPositionUs,
                                   long offsetUs, MediaPeriodId mediaPeriodId) throws ExoPlaybackException {
                    updateEmbeddedDelay(formats);
                    super.enable(configuration, formats, stream, positionUs, joining,
                            mayRenderStartOfStream, startPositionUs, offsetUs, mediaPeriodId);
                }

                @Override
                public void replaceStream(Format[] formats, SampleStream stream, long startPositionUs,
                                          long offsetUs, MediaPeriodId mediaPeriodId) throws ExoPlaybackException {
                    updateEmbeddedDelay(formats);
                    super.replaceStream(formats, stream, startPositionUs, offsetUs, mediaPeriodId);
                }

                private void updateEmbeddedDelay(Format[] formats) {
                    embeddedDelayUs = formats.length > 0 && !SIDE_LOADED_TRACK_ID.equals(formats[0].id)
                            ? EMBEDDED_DELAY_US : 0L;
                }

                private long subtitlePositionUs(long positionUs) {
                    return positionUs - embeddedDelayUs + delayMs.getAsLong() * 1000L;
                }

                @Override
                public void render(long positionUs, long elapsedRealtimeUs) throws ExoPlaybackException {
                    // Media3 supplies the synchronized, offset-adjusted renderer position.
                    super.render(subtitlePositionUs(positionUs), elapsedRealtimeUs);
                }

                @Override
                public long getDurationToProgressUs(long positionUs, long elapsedRealtimeUs) {
                    return super.getDurationToProgressUs(subtitlePositionUs(positionUs), elapsedRealtimeUs);
                }
            });
        }
    }

    /** Plays one embedded caption track against the main player's clock without decoding A/V. */
    public static final class SecondaryTrack implements AutoCloseable {
        private final androidx.media3.exoplayer.ExoPlayer player;
        private final android.os.Handler handler = new android.os.Handler(Looper.getMainLooper());
        private final LongSupplier position;
        private final java.util.function.BooleanSupplier playing;
        private final java.util.function.DoubleSupplier speed;
        private final java.util.function.Consumer<java.util.List<androidx.media3.common.text.Cue>> output;
        private final int ordinal;
        private boolean requested;
        private boolean selected;
        private boolean closed;
        private long lastSeek;
        private final Runnable sync = this::syncClock;

        public SecondaryTrack(Context context, androidx.media3.exoplayer.source.MediaSource source, int ordinal,
                              LongSupplier position, java.util.function.BooleanSupplier playing,
                              java.util.function.DoubleSupplier speed, LongSupplier delay,
                              java.util.function.Consumer<java.util.List<androidx.media3.common.text.Cue>> output,
                              Runnable failed) {
            this.position = position;
            this.playing = playing;
            this.speed = speed;
            this.ordinal = ordinal;
            this.output = output;
            player = new androidx.media3.exoplayer.ExoPlayer.Builder(context, new CinemaSubtitleRenderersFactory(context, delay))
                    .setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                            .setBufferDurationsMs(2_000, 8_000, 200, 500)
                            .setTargetBufferBytes(4 * 1024 * 1024).build()).build();
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, true)
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, true).build());
            player.addListener(new androidx.media3.common.Player.Listener() {
                @Override public void onTracksChanged(androidx.media3.common.Tracks tracks) {
                    if (tracks.getGroups().isEmpty()) return;
                    int index = SecondaryTrack.this.ordinal;
                    for (var group : tracks.getGroups()) {
                        if (group.getType() != androidx.media3.common.C.TRACK_TYPE_TEXT) continue;
                        if (index >= group.length) {
                            index -= group.length;
                            continue;
                        }
                        if (!group.isTrackSupported(index)) break;
                        selected = group.isTrackSelected(index);
                        if (!requested) {
                            requested = true;
                            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                    .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(
                                            group.getMediaTrackGroup(), index)).build());
                        }
                        return;
                    }
                    fail(failed);
                }

                @Override public void onCues(androidx.media3.common.text.CueGroup group) {
                    if (selected && !closed) output.accept(group.cues);
                }

                @Override public void onPlayerError(androidx.media3.common.PlaybackException error) {
                    fail(failed);
                }
            });
            player.setMediaSource(source, Math.max(0, position.getAsLong()));
            player.prepare();
            handler.post(sync);
        }

        private void fail(Runnable failed) {
            handler.post(() -> {
                if (closed) return;
                close();
                failed.run();
            });
        }

        private void syncClock() {
            if (closed) return;
            long target = position.getAsLong();
            boolean run = target >= 0 && playing.getAsBoolean();
            player.setPlayWhenReady(run);
            float rate = (float) speed.getAsDouble();
            if (rate > 0f && rate != player.getPlaybackParameters().speed) player.setPlaybackSpeed(rate);
            long now = android.os.SystemClock.uptimeMillis();
            if (target >= 0 && player.isCurrentMediaItemSeekable()
                    && Math.abs(player.getCurrentPosition() - target) > (run ? 250 : 80)
                    && now - lastSeek > 1000) {
                output.accept(java.util.List.of());
                player.seekTo(target);
                lastSeek = now;
            }
            handler.postDelayed(sync, 150);
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            handler.removeCallbacksAndMessages(null);
            player.release();
            output.accept(java.util.List.of());
        }
    }

}
