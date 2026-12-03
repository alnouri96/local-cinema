package com.archos.mediacenter.video.player;

import android.view.View;
import android.widget.RelativeLayout;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.leanback.cinema.CinemaPlayerControls;
import com.archos.mediacenter.video.leanback.cinema.CinemaUi;
import com.archos.mediacenter.video.leanback.cinema.PlayerActionButton;

/** AVOS quick actions above the existing transport timeline. */
final class NativePlayerToolbar extends CinemaPlayerControls {
    private final PlayerActivity activity;
    private final PlayerActionButton playback;
    private final PlayerActionButton speed;

    NativePlayerToolbar(PlayerActivity activity, RelativeLayout parent, Runnable toggle, Runnable rotate,
                        Runnable interacted) {
        super(activity);
        this.activity = activity;
        playback = add(R.drawable.ic_ui_play, R.string.cinema_osd_play, toggle, interacted);
        add(R.drawable.ic_ui_subtitles, R.string.menu_subtitles, activity::openUnifiedSubtitleHub, interacted);
        add(R.drawable.ic_ui_volume_2, R.string.menu_audio, activity::openCinemaAudioTracks, interacted);
        add(R.drawable.ic_ui_rotate_cw, R.string.cinema_toolbar_rotate, rotate, interacted);
        speed = add(R.drawable.ic_ui_gauge, R.string.player_pref_audio_speed_title, activity::openQuickSpeed, interacted);
        add(R.drawable.ic_ui_sliders_horizontal, R.string.preferences, activity::openPlayerPreferences, interacted);
        var lp = new RelativeLayout.LayoutParams(-2, -2);
        lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.bottomMargin = com.archos.mediacenter.video.leanback.cinema.CinemaPauseHud.toolbarBottomMargin(activity);
        setVisibility(GONE);
        parent.addView(this, lp);
    }

    private PlayerActionButton add(int icon, int title, Runnable action, Runnable interacted) {
        var button = new PlayerActionButton(activity, icon, activity.getString(title), () -> {
            interacted.run();
            action.run();
        });
        button.setOnFocusChangeListener((v, focused) -> { if (focused) interacted.run(); });
        addView(button);
        return button;
    }

    void show(boolean visible) {
        setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            speed.setAvailable(activity.quickSpeedAvailable());
        }
    }

    void playing(boolean playing) {
        playback.setIcon(playing ? R.drawable.ic_ui_pause : R.drawable.ic_ui_play);
        playback.setText(activity.getString(playing ? R.string.cinema_osd_pause : R.string.cinema_osd_play));
    }
}
