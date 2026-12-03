package com.archos.mediacenter.video.player;

import android.net.Uri;

import com.archos.medialib.IMediaPlayer;
import com.archos.mediacenter.video.R;

import java.util.Locale;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static com.archos.mediacenter.video.player.PlayerPerformanceHudView.UNKNOWN;

final class NativePerformanceStats implements PlayerPerformanceHudView.Source {
    private final Supplier<Player> currentPlayer;
    private final Supplier<Uri> sourceUri;
    private final IntSupplier audioTrack;
    private Player attached;
    private long frames;
    private long previousFrames;
    private long previousTime;
    private int previousPosition;
    private boolean previousTexture;
    private Uri previousUri;

    NativePerformanceStats(Supplier<Player> currentPlayer, Supplier<Uri> sourceUri, IntSupplier audioTrack) {
        this.currentPlayer = currentPlayer;
        this.sourceUri = sourceUri;
        this.audioTrack = audioTrack;
    }

    void textureUpdated() { frames++; }
    void resetInterval() { previousTime = 0; }

    @Override public void stop() {
        if (attached != null && attached.performanceStats == this) attached.performanceStats = null;
        attached = null;
        resetInterval();
    }

    @Override public void sample(PlayerPerformanceHudView view, long now) {
        Player player = currentPlayer.get();
        if (player != attached) {
            stop();
            attached = player;
            if (player != null) player.performanceStats = this;
        }
        if (player == null || !player.isInPlaybackState()) {
            resetInterval();
            view.showSample(view.line(R.string.perf_waiting), null, -1);
            return;
        }
        var metadata = player.getVideoMetadata();
        var video = metadata.getVideoTrack();
        int index = audioTrack.getAsInt();
        var audio = index >= 0 ? metadata.getAudioTrack(index) : null;
        double rate = video == null ? -1 : video.fpsRate > 0 && video.fpsScale > 0
                ? (double) video.fpsRate / video.fpsScale : video.fps;
        boolean texture = player.hasPerformanceTexture();
        Uri uri = sourceUri.get();
        if (!java.util.Objects.equals(uri, previousUri) || previousTexture != texture) resetInterval();
        previousUri = uri;
        previousTexture = texture;

        int pos = player.performancePosition();
        long elapsed = now - previousTime;
        double fps = -1;
        if (previousTime > 0 && elapsed > 0) {
            if (texture) fps = (frames - previousFrames) * 1000.0 / elapsed;
            else if (rate > 0 && pos >= 0 && previousPosition >= 0 && pos >= previousPosition) {
                fps = rate * (pos - previousPosition) / elapsed;
            }
        }
        previousFrames = frames;
        previousTime = now;
        previousPosition = pos;

        int buffer = player.getBufferPosition(); // Native callback stores percent in thousandths.
        String engine = player.getType() == IMediaPlayer.TYPE_AVOS ? "AVOS · FFmpeg" : "Android · MediaPlayer";
        String text = engine + "\n" + view.line(R.string.perf_video,
                PlayerPerformanceHudView.dimensions(player.getVideoWidth(), player.getVideoHeight()),
                video == null || video.format == null ? UNKNOWN : video.format, view.number(rate > 0 ? rate : -1))
                + "\n" + view.line(texture ? R.string.perf_fps : R.string.perf_estimated_fps, view.number(fps))
                + "\n" + view.line(R.string.perf_audio, audio == null || audio.format == null ? UNKNOWN : audio.format,
                        audio == null || audio.channels == null ? UNKNOWN : audio.channels)
                + "\n" + view.line(R.string.perf_native_buffer, sourceName(view, uri),
                        buffer < 0 ? UNKNOWN : (buffer / 10) + "%");
        view.showSample(text, null, -1);
    }

    private static String sourceName(PlayerPerformanceHudView view, Uri uri) {
        if (uri == null) return UNKNOWN;
        String scheme = uri.getScheme();
        if (scheme == null) return view.line(R.string.perf_local);
        return switch (scheme.toLowerCase(Locale.ROOT)) {
            case "file", "content" -> view.line(R.string.perf_local);
            case "smb", "smb2", "smb3" -> "SMB";
            case "http", "https" -> "HTTP";
            default -> scheme.toUpperCase(Locale.ROOT);
        };
    }
}
