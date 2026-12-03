package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter;
import androidx.media3.common.util.Util;
import androidx.media3.exoplayer.upstream.BandwidthMeter;
import androidx.media3.exoplayer.source.LoadEventInfo;
import androidx.media3.exoplayer.source.MediaLoadData;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.PlayerPerformanceHudView;

import static com.archos.mediacenter.video.player.PlayerPerformanceHudView.UNKNOWN;

final class Media3PerformanceStats implements PlayerPerformanceHudView.Source, AnalyticsListener {
    static final class Renderers extends CinemaSubtitleRenderersFactory {
        Renderers(Context context, java.util.function.LongSupplier offset) {
            super(context, offset);
        }

        // Keep the negotiated configuration available when the HUD opens mid-film.
        volatile Boolean hardwareVideo;
        volatile Boolean pcmOutput;

        @Override protected MediaCodecAdapter.Factory getCodecAdapterFactory() {
            var delegate = super.getCodecAdapterFactory();
            return config -> {
                var adapter = delegate.createAdapter(config);
                if (MimeTypes.isVideo(config.format.sampleMimeType)) hardwareVideo = config.codecInfo.hardwareAccelerated;
                return adapter;
            };
        }

        @Override protected AudioSink buildAudioSink(Context context, boolean floatOutput, boolean playbackParameters) {
            AudioSink sink = super.buildAudioSink(context, floatOutput, playbackParameters);
            return new ForwardingAudioSink(sink) {
                @Override public void configure(AudioSinkConfig config) throws ConfigurationException {
                    super.configure(config);
                    pcmOutput = MimeTypes.AUDIO_RAW.equals(config.format.sampleMimeType);
                }
            };
        }
    }

    private final ExoPlayer player;
    private final Renderers renderers;
    private DecoderCounters previousCounters;
    private long previousTime;
    private int previousRendered;
    private int previousDropped;
    private long finishedRendered;
    private long finishedDropped;
    private final BandwidthMeter bandwidthMeter;
    private double loadedBits;
    private long loadTimeMs;
    private AudioSink.AudioTrackConfig audioOutput;

    Media3PerformanceStats(ExoPlayer player, Renderers renderers, BandwidthMeter bandwidthMeter) {
        this.bandwidthMeter = bandwidthMeter;
        this.player = player;
        this.renderers = renderers;
    }

    @Override public void start() {
        player.addAnalyticsListener(this);
    }

    @Override public void stop() {
        player.removeAnalyticsListener(this);
        previousCounters = null;
        finishedRendered = finishedDropped = 0;
        audioOutput = null;
        loadedBits = 0;
        loadTimeMs = 0;
    }

    @Override public void onLoadCompleted(EventTime time, LoadEventInfo info, MediaLoadData media) {
        if (media.dataType != C.DATA_TYPE_MEDIA || info.bytesLoaded <= 0 || info.loadDurationMs <= 0) return;
        if (media.trackType != C.TRACK_TYPE_VIDEO && media.trackType != C.TRACK_TYPE_DEFAULT
                && media.trackType != C.TRACK_TYPE_UNKNOWN) return;
        loadedBits += info.bytesLoaded * 8.0;
        loadTimeMs += info.loadDurationMs;
    }

    @Override public void onMediaItemTransition(EventTime time, androidx.media3.common.MediaItem item, int reason) {
        loadedBits = 0;
        loadTimeMs = 0;
    }

    @Override public void onAudioTrackInitialized(EventTime time, AudioSink.AudioTrackConfig config) {
        audioOutput = config;
    }

    @Override public void onAudioTrackReleased(EventTime time, AudioSink.AudioTrackConfig config) {
        if (audioOutput == config) audioOutput = null;
    }

    @Override public void onVideoDisabled(EventTime time, DecoderCounters counters) {
        counters.ensureUpdated();
        finishedRendered += counters.renderedOutputBufferCount;
        finishedDropped += counters.droppedBufferCount;
        previousCounters = null;
    }

    @Override public void sample(PlayerPerformanceHudView view, long now) {
        Format video = player.getVideoFormat();
        Format audio = player.getAudioFormat();
        var size = player.getVideoSize();
        int width = size.width;
        int height = size.height;
        if ((width <= 0 || height <= 0) && video != null) {
            width = video.width;
            height = video.height;
        }

        DecoderCounters counters = player.getVideoDecoderCounters();
        double fps = -1;
        int drops = -1;
        String renderedTotal = UNKNOWN;
        String dropTotal = UNKNOWN;
        if (counters != null) {
            counters.ensureUpdated();
            int rendered = counters.renderedOutputBufferCount;
            int dropped = counters.droppedBufferCount;
            if (counters == previousCounters && now > previousTime
                    && rendered >= previousRendered && dropped >= previousDropped) {
                fps = (rendered - previousRendered) * 1000.0 / (now - previousTime);
                drops = dropped - previousDropped;
            }
            renderedTotal = Long.toString(finishedRendered + rendered);
            dropTotal = Long.toString(finishedDropped + dropped);
            previousRendered = rendered;
            previousDropped = dropped;
        }
        previousCounters = counters;
        previousTime = now;

        Boolean hardware = renderers.hardwareVideo;
        Boolean pcm = renderers.pcmOutput;
        if (audioOutput != null) pcm = Util.isEncodingLinearPcm(audioOutput.encoding);
        String sourceFps = video == null ? UNKNOWN : video.frameRate > 0
                ? view.number(video.frameRate) : view.line(R.string.ui_mode_auto);
        String text = "Media3 · " + (video == null || hardware == null ? UNKNOWN : hardware ? "HW" : "SW")
                + "\n" + view.line(R.string.perf_video, PlayerPerformanceHudView.dimensions(width, height),
                        codec(video), sourceFps)
                + "\n" + dynamicRange(video) + " · " + bitrate(view, video)
                + "\n" + view.line(R.string.perf_fps, view.number(fps)) + " · " + view.line(R.string.perf_rendered, renderedTotal)
                + "\n" + view.line(R.string.perf_audio, codec(audio),
                        audio != null && audio.channelCount > 0 ? Integer.toString(audio.channelCount) : UNKNOWN)
                + " · " + (audio == null || pcm == null ? UNKNOWN : pcm ? "PCM" : "Passthrough")
                + "\n" + view.line(R.string.perf_buffer, view.number(player.getTotalBufferedDuration() / 1000.0));
        view.showSample(text, view.line(R.string.perf_dropped, drops < 0 ? UNKNOWN : Integer.toString(drops), dropTotal), drops);
    }

    private static String codec(Format format) {
        if (format == null) return UNKNOWN;
        if (format.codecs != null && !format.codecs.isEmpty()) return format.codecs;
        return format.sampleMimeType == null ? UNKNOWN : format.sampleMimeType;
    }

    private String bitrate(PlayerPerformanceHudView view, Format video) {
        if (video == null) return UNKNOWN;
        if (video.bitrate > 0) return view.line(R.string.perf_bitrate, view.number(video.bitrate / 1_000_000.0));
        double bps = loadTimeMs > 0 ? loadedBits * 1000.0 / loadTimeMs : bandwidthMeter.getBitrateEstimate();
        return view.line(R.string.perf_transfer_estimate, view.number(bps > 0 ? bps / 1_000_000.0 : -1));
    }

    private static String dynamicRange(Format video) {
        if (video == null) return UNKNOWN;
        if (MimeTypes.VIDEO_DOLBY_VISION.equals(video.sampleMimeType)) return "Dolby Vision";
        if (video.colorInfo == null) return "SDR";
        return switch (video.colorInfo.colorTransfer) {
            case C.COLOR_TRANSFER_ST2084 -> "HDR10";
            case C.COLOR_TRANSFER_HLG -> "HLG";
            default -> "SDR";
        };
    }
}
