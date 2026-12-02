package com.archos.mediacenter.video.player;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

/** A standard-launch native player so an in-process torrent or SMB proxy can outlive Media3. */
public final class CinemaNativeAudioActivity extends PlayerActivity {
    static final String TRACK = "cinema_native_audio_track";
    static final String PLAY = "cinema_native_audio_play";
    static final String REMEMBER = "cinema_native_audio_remember";
    static final String STEREO = "cinema_native_audio_stereo";

    public static Intent playbackIntent(Activity owner, Uri stream, int track, int position, boolean play,
                                        boolean remember, boolean stereo) {
        Intent intent = new Intent(owner, CinemaNativeAudioActivity.class).setAction(Intent.ACTION_VIEW)
                .setData(owner.getIntent().getData()).putExtras(owner.getIntent())
                .addFlags(owner.getIntent().getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(owner.getIntent().getClipData());
        intent.putExtra(KEY_STREAMING_URI, stream);
        intent.putExtra("no_adaptive_handoff", true);
        intent.putExtra(RESUME, RESUME_NO);
        intent.putExtra("position", position);
        intent.putExtra(TRACK, track);
        intent.putExtra(PLAY, play);
        intent.putExtra(REMEMBER, remember);
        intent.putExtra(STEREO, stereo);
        if (intent.hasExtra("cinema_binge")) PlayerService.requestBingePlayMode(intent.getBooleanExtra("cinema_binge", false));
        return intent;
    }
}
