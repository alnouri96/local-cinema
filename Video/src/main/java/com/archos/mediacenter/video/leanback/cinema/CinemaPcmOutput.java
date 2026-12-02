package com.archos.mediacenter.video.leanback.cinema;

import android.media.AudioAttributes;
import android.media.AudioTrack;
import android.os.Build;

import androidx.media3.common.audio.AudioMixingUtil;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.util.Util;

import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.utils.VideoMetadata;
import com.archos.medialib.LibAvos;

import java.nio.ByteBuffer;

/** Mix decoded interleaved PCM before the sink chooses its AudioTrack channel mask. */
public final class CinemaPcmOutput extends BaseAudioProcessor {
    private ChannelMixingMatrix pendingMatrix;
    private ChannelMixingMatrix matrix;

    public static int outputChannels(int channels, int rate) {
        if (channels <= 2) return channels;
        if (channels >= 8 && supports(android.media.AudioFormat.CHANNEL_OUT_7POINT1_SURROUND, rate)) return 8;
        if (channels >= 6 && supports(android.media.AudioFormat.CHANNEL_OUT_5POINT1, rate)) return 6;
        return 2;
    }

    private static boolean supports(int mask, int rate) {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                android.media.AudioFormat format = new android.media.AudioFormat.Builder()
                        .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(mask).setSampleRate(rate).build();
                var movie = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build();
                return AudioTrack.isDirectPlaybackSupported(format, movie);
            } catch (IllegalArgumentException unavailable) {
                return false;
            }
        }
        int[] masks = CustomApplication.getHdmiChannelMasks();
        if (CustomApplication.isHdmiConnected() && masks != null) {
            for (int advertised : masks) if (advertised == mask) return true;
        }
        return false;
    }

    /** The shipped AVOS decoder has native 7-to-6 and multichannel-to-stereo mixing. */
    private static int nativeChannels(VideoMetadata.AudioTrack track) {
        int channels = track == null ? 0 : CinemaPreferredAudio.channelCount(track.channels);
        int rate = track != null && track.sampleRate > 0 ? track.sampleRate : 48000;
        int cap = outputChannels(8, rate);
        return cap == 6 && (channels == 0 || channels > 7) ? 2 : cap;
    }

    public static void prepareNativeSource(android.content.Context context, android.net.Uri source,
                                           java.util.Map<String, String> headers) {
        int cap = outputChannels(8, 48000);
        if (cap == 6) {
            // AVOS opens its initial stream before sending the Java track metadata callback.
            String scheme = source.getScheme();
            String path = source.getLastPathSegment();
            boolean file = scheme == null || "file".equals(scheme) || "content".equals(scheme)
                    || "smb".equals(scheme) || "smbj".equals(scheme)
                    || path != null && FILE_EXTENSION.matcher(path).find();
            cap = 2;
            if (file) {
                VideoMetadata inventory = CinemaEngineBoundary.probeStreamMetadata(context, source, headers);
                if (inventory.getAudioTrackNb() > 0) cap = 6;
                for (int i = 0; i < inventory.getAudioTrackNb(); i++) {
                    cap = Math.min(cap, nativeChannels(inventory.getAudioTrack(i)));
                }
            }
        }
        LibAvos.setMaxPcmChannels(cap);
    }

    private static final java.util.regex.Pattern FILE_EXTENSION =
            java.util.regex.Pattern.compile("(?i)\\.(mkv|mka|webm|mp4|m4v|mov|avi|m2ts|vob|flac)$");

    public static void prepareNativeTrack(VideoMetadata.AudioTrack track) {
        LibAvos.setMaxPcmChannels(nativeChannels(track));
    }

    @Override protected AudioFormat onConfigure(AudioFormat input) {
        int outputs = outputChannels(input.channelCount, input.sampleRate);
        pendingMatrix = outputs == input.channelCount ? null : mixingMatrix(input.channelCount, outputs);
        return pendingMatrix == null ? AudioFormat.NOT_SET : new AudioFormat(input.sampleRate, outputs, input.encoding);
    }

    @Override protected void onFlush() {
        matrix = pendingMatrix;
    }

    @Override public void queueInput(ByteBuffer input) {
        int frames = input.remaining() / inputAudioFormat.bytesPerFrame;
        ByteBuffer output = replaceOutputBuffer(frames * outputAudioFormat.bytesPerFrame);
        AudioMixingUtil.mix(input, inputAudioFormat, output, outputAudioFormat, matrix, frames, false, true);
        output.flip();
    }

    static ChannelMixingMatrix mixingMatrix(int inputs, int outputs) {
        int inputMask = Util.getAudioTrackChannelConfig(inputs);
        int outputMask = Util.getAudioTrackChannelConfig(outputs);
        float[] gains = new float[inputs * outputs];
        float[] totals = new float[outputs];
        for (int i = 0; i < inputs; i++) {
            int speaker = Integer.lowestOneBit(inputMask);
            inputMask &= ~speaker;
            int offset = i * outputs;
            if ((speaker & outputMask) != 0) {
                gains[offset + Integer.bitCount(outputMask & (speaker - 1))] = 1f;
            } else {
                // Fold rear/side channels into the corresponding surround pair (5.1) or front pair.
                int left = outputs >= 6 ? 4 : 0;
                int right = left + 1;
                switch (speaker) {
                    case android.media.AudioFormat.CHANNEL_OUT_BACK_LEFT,
                            android.media.AudioFormat.CHANNEL_OUT_SIDE_LEFT -> gains[offset + left] = 0.7071f;
                    case android.media.AudioFormat.CHANNEL_OUT_BACK_RIGHT,
                            android.media.AudioFormat.CHANNEL_OUT_SIDE_RIGHT -> gains[offset + right] = 0.7071f;
                    case android.media.AudioFormat.CHANNEL_OUT_BACK_CENTER -> {
                        gains[offset + left] = 0.5f;
                        gains[offset + right] = 0.5f;
                    }
                    default -> {
                        float gain = speaker == android.media.AudioFormat.CHANNEL_OUT_FRONT_CENTER ? 0.7071f : 0.5f;
                        gains[offset] = gain;
                        gains[offset + 1] = gain;
                    }
                }
            }
            for (int j = 0; j < outputs; j++) totals[j] += gains[offset + j];
        }
        float peak = 1f;
        for (float total : totals) peak = Math.max(peak, total);
        return new ChannelMixingMatrix(inputs, outputs, gains).scaleBy(1f / peak);
    }
}
