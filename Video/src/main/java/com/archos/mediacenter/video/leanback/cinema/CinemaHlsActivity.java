package com.archos.mediacenter.video.leanback.cinema;

import com.archos.mediacenter.video.player.CinemaSubtitleText;
import com.archos.mediacenter.video.player.PlayerPerformanceHudView;
import com.archos.mediacenter.video.player.CinemaDpadSeek;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Matrix;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import com.archos.mediacenter.video.ui.loading.PlayerLoadingOverlay;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;

import androidx.media3.common.MimeTypes;
import androidx.media3.exoplayer.audio.AudioOutputProvider;
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider;
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.SubtitleTextView;
import com.meedx.providers.UnifiedSubtitleConfig;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.List;

/** Uses Android's native HLS / ExoPlayer playback path with full subtitle search & phone pickup. */
public final class CinemaHlsActivity extends Activity {
    static final String LIVE_CHANNEL = "catalog_live_channel";
    static final String CHANNEL_USER_AGENT = "channel_ua";
    static final String CHANNEL_REFERER = "channel_referer";
    static final String CHANNEL_HEADERS = "channel_headers";
    static final String FALLBACK_URLS = "channel_fallback_urls";
    static final String FALLBACK_LABELS = "channel_fallback_labels";
    static final String FALLBACK_FORMATS = "channel_fallback_formats";
    static final String FALLBACK_HEADERS = "channel_fallback_headers";
    private static final String DEFAULT_HTTP_UA =
            "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private static final int LIVE_MODE_AUTO = 0;
    private static final int LIVE_MODE_PROGRESSIVE = 1;
    private static final int LIVE_MODE_HLS = 2;
    private static final int REQ_SUBSOURCE = 913;
    private static final int REQ_ONLINE_SUB = 915;
    private static final int REQ_LOCAL_SUB = 916;
    private static final int REQ_LOCAL_SECONDARY_SUB = 917;
    private static final int REQ_NATIVE_AUDIO = 918;

    private record LiveCandidate(String url, String label, String format, Bundle headers) {}
    private final java.util.List<LiveCandidate> liveCandidates = new java.util.ArrayList<>();
    private int activeLiveCandidateIndex = 0;
    private int originalDisplayModeId;
    private boolean displayModeRequestedForMedia;
    private int liveStreamMode = LIVE_MODE_AUTO;

    private VideoView video;
    private androidx.media3.ui.AspectRatioFrameLayout aspectContainer;
    private View adaptiveSurface;
    private int lastUnappliedRotation = 0;
    private float lastEffectiveWidth = 0f;
    private float lastEffectiveHeight = 0f;
    private int manualRotationDegrees = 0;
    private int rawVideoWidth = 1920;
    private int rawVideoHeight = 1080;
    private int rawVideoRotation = 0;
    private int rawUnappliedRotation = 0;
    private int intentVideoWidth = 0;
    private int intentVideoHeight = 0;
    private int intentVideoRotation = 0;
    private float rawVideoPixelRatio = 1.0f;
    private int currentSpeedPercent = 100;
    private PlayerActionButton osdPlayPauseButton;
    private PlayerActionButton osdSubtitleButton;
    private PlayerActionButton osdPreviousEpisode, osdNextEpisode;
    private CinemaEpisodeNavigation episodeNavigation;
    private final CinemaEmbeddedAudio embeddedAudio = new CinemaEmbeddedAudio(this);
    private boolean nativeAudioOpen;
    private TextView osdLiveBadge;
    private androidx.media3.exoplayer.ExoPlayer adaptivePlayer;
    private android.media.MediaPlayer player;
    private com.archos.mediacenter.video.player.SubtitleTextView videoViewSubtitles;
    private com.archos.mediacenter.video.player.SubtitleTextView exoSubtitles;
    private androidx.media3.ui.SubtitleView exoBitmapSubtitles;
    private com.archos.mediacenter.video.player.SubtitleTextView externalSubtitleView;
    private com.archos.mediacenter.video.player.SubtitleTextView secondarySubtitleView;
    private CinemaPlayerControls osdBar;
    private FrameLayout rootContainer;
    private PlayerPerformanceHudView performanceHud;
    private CinemaSubtitleTimingOverlay subtitleTimingOverlay;
    private final CinemaSubtitleTimingOverlay.CaptionsShortcut captionsShortcut =
            new CinemaSubtitleTimingOverlay.CaptionsShortcut();
    private CinemaPlaybackFilters playbackFilters;
    private int subtitleTrack = -1;
    private MediaSessionCompat mediaSession;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private final android.os.Handler progressHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService progressIo = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService subtitleIo = java.util.concurrent.Executors.newCachedThreadPool();
    private File activeCachedSubtitleFile;
    private boolean resumePlaybackOnReturn;
    private boolean pendingResumeApplied;
    private boolean userSoughtBelowThreshold;
    private boolean initialResumeSeekInFlight;
    private boolean initialLiveSeekApplied;
    private int adaptiveRetryCount = 0;
    private static final int MAX_ADAPTIVE_RETRIES = 5;
    private PlayerLoadingOverlay liveChannelStatus;
    private final Runnable channelWatchdog = () -> handleAdaptiveError(null);

    boolean isCatalogChannel() {
        return getIntent().getBooleanExtra(LIVE_CHANNEL, false);
    }

    private boolean isLiveChannelPlayback() {
        if (finiteTimelineDuration() > 0) return false;
        return (adaptivePlayer != null && adaptivePlayer.isCurrentMediaItemDynamic())
                || isCatalogChannel()
                || getIntent().getBooleanExtra(CinemaPlaybackRouter.EXTRA_IS_LIVE, false)
                || com.meedx.providers.StremioAddons.isLiveChannelType(getIntent().getStringExtra("media_type"));
    }

    private int finiteTimelineDuration() {
        return adaptivePlayer != null && adaptivePlayer.isCurrentMediaItemDynamic() ? 0 : duration();
    }
    private Runnable pendingRetryRunnable;
    private String currentFormat;
    private final CinemaRemoteSeek remoteSeek = new CinemaRemoteSeek(progressHandler, this::seek);
    private CinemaPauseHud pauseHud;
    private CinemaPlayerDialog openPreferences;
    private boolean fallbackPaused;
    private java.util.List<androidx.media3.common.text.Cue> bitmapCues = java.util.Collections.emptyList();
    private boolean playbackStarted;
    private CinemaTorrentStream localTorrent;
    private androidx.appcompat.app.AlertDialog torrentPreparation;
    private String currentAudioUrl;
    private String currentCastId = "";
    private float subtitleSizeSp = UnifiedSubtitleConfig.DEFAULT_TEXT_SIZE;
    private int subtitleColor = UnifiedSubtitleConfig.DEFAULT_TEXT_COLOR;
    private int subtitleTextOpacity = UnifiedSubtitleConfig.DEFAULT_TEXT_OPACITY;
    private int subtitleVpos = UnifiedSubtitleConfig.DEFAULT_VPOS;
    private boolean subtitleOpaqueBg = false;
    private int subtitleBgColor = UnifiedSubtitleConfig.DEFAULT_BG_COLOR;
    private int subtitleBgOpacity = UnifiedSubtitleConfig.DEFAULT_BG_OPACITY;
    private int subtitleOutlineLevel = 0;
    private int subtitleOutlineColor = android.graphics.Color.BLACK;
    private int subtitleOutlineOpacity = UnifiedSubtitleConfig.DEFAULT_OUTLINE_OPACITY;
    private boolean subtitleBoldText = false;
    private boolean subtitleRemoveSdh = false;
    private boolean subtitleHdrDimmer = false;
    private UnifiedSubtitleConfig.Appearance currentSubtitleAppearance;
    private androidx.media3.common.text.CueGroup lastAdaptiveCueGroup;
    private boolean showingAppearancePreviewCue;
    private boolean subtitleVisible = true;
    private volatile boolean primarySubtitleEnabled = true;
    private CinemaSubtitleHubDialog.ActiveSubtitleInfo primaryExternalSubtitle = CinemaSubtitleHubDialog.ActiveSubtitleInfo.NONE;
    private CinemaSubtitleHubDialog.ActiveSubtitleInfo secondaryExternalSubtitle = CinemaSubtitleHubDialog.ActiveSubtitleInfo.NONE;
    private Uri primaryRendererSubtitleUri;
    private final CinemaSubtitleHubDialog.FontDocumentPicker subtitleFontPicker =
            new CinemaSubtitleHubDialog.FontDocumentPicker(this);
    private volatile long subtitleDelayMs;
    private String subtitleTimingKey;
    private boolean playbackSuspended;
    private boolean resumeAfterSuspend;
    private boolean activityResumed;
    private boolean activityStopped;
    private long suspendedPositionMs;
    private boolean suspendedLive;
    private static final String STATE_SUSPENDED_POSITION = "cinema_suspended_position_ms";
    private static final String STATE_RESUME_PLAYBACK = "cinema_resume_playback";
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                suspendPlayback();
            } else if (Intent.ACTION_SCREEN_ON.equals(intent.getAction()) && activityResumed) {
                resumeSuspendedPlayback();
            }
        }
    };
    private byte[] lastSubtitleBytes;
    private String lastSubtitleExt;
    private boolean externalSubtitlesEnabled = false;
    private volatile int subtitleRevision;
    private java.util.List<ExternalCue> externalCues = java.util.Collections.emptyList();
    private boolean secondarySubtitlesEnabled = false;
    private CinemaSubtitleRenderersFactory.SecondaryTrack secondaryEmbeddedTrack;
    private int secondaryEmbeddedOrdinal = -1;
    private String appliedSecondaryChoice = "";
    private String appliedPrimaryChoice = "";
    private String appliedSecondaryLanguage = "";
    private java.util.List<String> appliedSecondaryOrder = java.util.List.of();
    private boolean lastDualEnabled;
    private int pendingSecondaryOnlineLoad = -1;
    private java.util.List<androidx.media3.common.text.Cue> embeddedSecondaryCues = java.util.List.of();
    private volatile int secondaryLoadRevision;
    private androidx.media3.exoplayer.source.MediaSource.Factory secondaryMediaSourceFactory;
    private java.util.List<ExternalCue> secondaryCues = java.util.Collections.emptyList();
    private static final int SUB_MODE_DUAL = 0;
    private static final int SUB_MODE_PRIMARY = 1;
    private static final int SUB_MODE_SECONDARY = 2;
    private int subDisplayMode = SUB_MODE_DUAL;
    private int dualSubtitlePosition = com.meedx.providers.UnifiedSubtitleConfig.STACK_SECONDARY_ABOVE;

    private record ExternalCue(long startMs, long endMs, String text) {}

    private final Runnable subtitleTicker = new Runnable() {
        @Override public void run() {
            if (isDestroyed() || isFinishing() || (!externalSubtitlesEnabled && !secondarySubtitlesEnabled)) return;
            updateExternalSubtitleNow();
            progressHandler.postDelayed(this, 100L);
        }
    };

    private final Runnable hideOsd = () -> {
        if (osdBar != null) osdBar.setVisibility(View.GONE);
        if (osdLiveBadge != null) osdLiveBadge.setVisibility(View.GONE);
    };

    private static final long PERIODIC_SAVE_INTERVAL_MS = 5_000L;
    private final Runnable periodicProgressSave = new Runnable() {
        @Override public void run() {
            if (isDestroyed() || isFinishing()) return;
            if (playing()) {
                playbackStarted = true;
                saveStreamProgressAtAsync(null, false, false);
            }
            progressHandler.postDelayed(this, PERIODIC_SAVE_INTERVAL_MS);
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> {
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (playing()) toggle();
        }
    };

    private boolean isWatchHistoryExcluded() {
        Intent i = getIntent();
        if (i == null) return false;
        if (i.getBooleanExtra("exclude_from_history", false)
                || "phone_local_media".equals(i.getStringExtra("source_type"))) {
            return true;
        }
        if (CinemaLibraryPlayback.FORMAT.equals(i.getStringExtra("format"))) return false;
        Uri data = i.getData();
        return CinemaWatchStore.isEphemeralLiveCast(
                data != null ? data.toString() : "",
                i.getStringExtra("title"),
                i.getStringExtra("media_type"),
                i.getStringExtra("imdb_id"),
                i.getLongExtra("tmdb_id", 0L));
    }

    private void saveStreamProgressAsync(boolean completed) {
        saveStreamProgressAtAsync(null, completed, true);
    }

    private void saveStreamProgressAtAsync(Long explicitPosMs, boolean completed) {
        saveStreamProgressAtAsync(explicitPosMs, completed, true);
    }

    private com.archos.filecorelibrary.StreamOverHttp libraryProxy;
    private Uri libraryPlaybackUri;
    private boolean appliedLibraryTracks;
    private boolean primaryRendererSelected;
    private UnifiedSubtitleConfig.PrimarySelection appliedPrimarySelection;
    private boolean addonFrameRendered;
    private boolean addonPlaybackFailed;
    private long addonPlayedMs;
    private long addonPositionMs;
    private long addonSampledAt;

    private void resetAddonPlaybackSample(long positionMs) {
        addonPositionMs = positionMs;
        addonSampledAt = android.os.SystemClock.elapsedRealtime();
    }

    private boolean hasRealAddonProgress(long currentPosition) {
        if (!addonFrameRendered || addonPlaybackFailed || currentPosition <= 0
                || !CinemaWatchStore.includeAddonContinue(this)) return false;
        long advance = currentPosition - addonPositionMs;
        long elapsed = android.os.SystemClock.elapsedRealtime() - addonSampledAt;
        if (advance > 0 && advance <= elapsed * 3 + 500) addonPlayedMs += advance;
        resetAddonPlaybackSample(currentPosition);
        return currentPosition >= 1500 && addonPlayedMs >= 1500;
    }

    private void saveStreamProgressAtAsync(Long explicitPosMs, boolean completed, boolean pushRemote) {
        if (nativeAudioOpen || !playbackStarted && !playing()) return;
        if (live() || isWatchHistoryExcluded()) return;
        Uri data = getIntent() != null ? getIntent().getData() : null;
        if (data == null) return;
        String streamKey = getIntent().getStringExtra("stream_key");
        if (streamKey == null || streamKey.isBlank()) streamKey = data.toString();
        long dur = duration();
        long rawPos = explicitPosMs != null ? Math.max(0L, explicitPosMs) : position();
        if (streamKey.startsWith("addon:") && (explicitPosMs != null || !hasRealAddonProgress(rawPos))) return;
        long pos = completed && dur > 0 ? dur : rawPos;
        if (dur <= 0 || pos < 0) return;
        String format = getIntent().getStringExtra("format");
        String title = getIntent().getStringExtra("title");
        if (title == null || title.isBlank()) {
            title = data.getLastPathSegment() != null ? data.getLastPathSegment() : "Stream";
        }
        String mediaType = getIntent().getStringExtra("media_type");
        String imdbId = getIntent().getStringExtra("imdb_id");
        long tmdbId = getIntent().getLongExtra("tmdb_id", 0L);
        int season = getIntent().getIntExtra("season", 0);
        int episode = getIntent().getIntExtra("episode", 0);
        final String keyFinal = streamKey;
        int torrentFile = getIntent().getIntExtra("torrent_file_index", CinemaTorrentStream.savedFileIndex(data.toString()));
        final String uriFinal = localTorrent != null && torrentFile >= 0
                ? CinemaTorrentStream.nativeMagnet(data.toString()) + "&lcfile=" + torrentFile : data.toString();
        final String titleFinal = title;
        final boolean soughtBelow85 = userSoughtBelowThreshold;
        final boolean reachedThreshold = completed || (dur > 0 && pos * 100L >= dur * 85L);
        final android.content.Context app = getApplicationContext();
        final long libraryId = libraryProxy != null ? getIntent().getLongExtra("cinema_filter_video_id", -1) : -1;
        final String poster = getIntent().getStringExtra("addon_poster");
        final String heading = getIntent().getStringExtra("addon_heading");
        progressIo.execute(() -> {
            if (libraryId > 0 && pos > 0) CinemaWatchStore.saveLibraryBookmark(app, libraryId, pos, reachedThreshold);
            if (keyFinal.startsWith("addon:") && !CinemaWatchStore.includeAddonContinue(app)) return;
            CinemaWatchStore.StreamEntry before = CinemaWatchStore.getStream(app, keyFinal);
            boolean wasWatched = before != null && before.watched();
            if (wasWatched && pos <= 1000 && !soughtBelow85 && !reachedThreshold) {
                return;
            }
            if (poster != null && !poster.isBlank() && CinemaWatchStore.getIdentity(app, keyFinal) == null) {
                CinemaWatchStore.saveIdentity(app, keyFinal, null, mediaType, imdbId, tmdbId, season,
                        episode, heading, 0, poster, "", "addon");
            }
            CinemaWatchStore.saveStreamProgress(
                    app, keyFinal, uriFinal, format, titleFinal, mediaType, imdbId, tmdbId, season, episode, pos, dur);
            if (pushRemote || reachedThreshold) {
                CinemaWatchStore.StreamEntry after = CinemaWatchStore.getStream(app, keyFinal);
                CinemaWatchStore.pushPlaybackScrobbleAsync(app, Math.max(0L, libraryId), uriFinal, titleFinal, mediaType, imdbId, tmdbId, season, episode, pos, dur, reachedThreshold);
                if (after != null && (after.watched() != wasWatched || reachedThreshold)) {
                    CinemaLinkServer.broadcastWatchSync(CinemaWatchStore.buildSyncRecordForStream(after));
                    if (libraryId <= 0) CinemaWatchStore.syncWithTraktAsync(app);
                }
            }
        });
    }

    private void applyInitialResumeIfNeeded() {
        if (playbackSuspended || pendingResumeApplied || live() || isWatchHistoryExcluded() || getIntent() == null) return;
        long dur = duration();
        if (dur <= 0) return;
        pendingResumeApplied = true;
        long resumeMs = getIntent().getLongExtra("resume_ms", 0L);
        if (resumeMs > 0 && resumeMs < dur - 1000L) {
            initialResumeSeekInFlight = true;
            seekInternal((int) Math.min(Integer.MAX_VALUE, resumeMs), false);
            return;
        }
        if (getIntent().getBooleanExtra("start_from_beginning", false)) return;
        Uri data = getIntent().getData();
        String streamKey = getIntent().getStringExtra("stream_key");
        if ((streamKey == null || streamKey.isBlank()) && data != null) streamKey = data.toString();
        final String keyFinal = streamKey;
        final String title = getIntent().getStringExtra("title");
        final String mediaType = getIntent().getStringExtra("media_type");
        final String imdbId = getIntent().getStringExtra("imdb_id");
        final long tmdbId = getIntent().getLongExtra("tmdb_id", 0L);
        final int season = getIntent().getIntExtra("season", 0);
        final int episode = getIntent().getIntExtra("episode", 0);
        final android.content.Context app = getApplicationContext();
        progressIo.execute(() -> {
            long saved = CinemaWatchStore.findBestStreamResumeMs(app, keyFinal, mediaType, imdbId, tmdbId, season, episode, title);
            if (saved > 0 && saved < dur - 1000L) {
                progressHandler.post(() -> {
                    if (!isDestroyed() && !isFinishing() && !playbackSuspended) {
                        initialResumeSeekInFlight = true;
                        seekInternal((int) Math.min(Integer.MAX_VALUE, saved), false);
                    }
                });
            }
        });
    }

    private void keepScreenOn(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setKeepScreenOn(on);
        if (video != null) video.setKeepScreenOn(on);
        if (adaptiveSurface != null) adaptiveSurface.setKeepScreenOn(on);
    }

    private void updatePlaybackScreen(androidx.media3.common.Player engine) {
        int state = engine.getPlaybackState();
        keepScreenOn(!isFinishing() && engine.getPlayWhenReady()
                && (state == androidx.media3.common.Player.STATE_READY
                    || state == androidx.media3.common.Player.STATE_BUFFERING));
    }

    private void initMediaSession() {
        if (mediaSession != null) return;
        mediaSession = new MediaSessionCompat(this, "CinemaHlsActivity");
        String title = getIntent() != null ? getIntent().getStringExtra("title") : null;
        if (title != null && !title.isBlank()) {
            mediaSession.setMetadata(new MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                    .build());
        }
        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { if (!playing()) toggle(); }
            @Override public void onPause() { if (playing()) toggle(); }
            @Override public void onStop() {
                if (playing()) toggle();
                keepScreenOn(false);
                updateMediaSessionState(PlaybackStateCompat.STATE_STOPPED);
            }
        });
        updateMediaSessionState(PlaybackStateCompat.STATE_NONE);
    }

    private void updateMediaSessionState(int state) {
        if (adaptivePlayer == null) {
            fallbackPaused = state == PlaybackStateCompat.STATE_PAUSED;
            updatePauseHud();
        }
        if (mediaSession == null) return;
        boolean active = state == PlaybackStateCompat.STATE_PLAYING || state == PlaybackStateCompat.STATE_PAUSED;
        if (mediaSession.isActive() != active) mediaSession.setActive(active);
        long actions = PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE
                | PlaybackStateCompat.ACTION_PLAY_PAUSE | PlaybackStateCompat.ACTION_STOP;
        mediaSession.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(state, Math.max(0, position()), state == PlaybackStateCompat.STATE_PLAYING ? 1.0f : 0.0f)
                .build());
    }

    private void requestVideoAudioFocus() {
        if (audioManager == null) audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (audioManager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (audioFocusRequest == null) {
                audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                                .build())
                        .setOnAudioFocusChangeListener(focusListener)
                        .build();
            }
            audioManager.requestAudioFocus(audioFocusRequest);
        } else {
            audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
    }

    private void abandonVideoAudioFocus() {
        if (audioManager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequest != null) {
            audioManager.abandonAudioFocusRequest(audioFocusRequest);
        } else {
            audioManager.abandonAudioFocus(focusListener);
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        nativeAudioOpen = state != null && state.getBoolean("native_audio_open");
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        var defaultPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this);
        CinemaSubtitleSyncBridge.ensureBootstrapped(this);
        readUnifiedAppearance();
        originalDisplayModeId = getWindow().getAttributes().preferredDisplayModeId;
        long libraryId = getIntent().getLongExtra("cinema_filter_video_id", -1L);
        subtitleTimingKey = SubtitleStorage.timingKey(getIntent().getData(), libraryId, getIntent());
        subtitleDelayMs = UnifiedSubtitleConfig.defaultDelayMs(this);
        try (SubtitleStorage storage = new SubtitleStorage(this)) {
            subtitleDelayMs = -CinemaSubtitleTimingOverlay.clamp(
                    storage.readOffsetMs(subtitleTimingKey, -subtitleDelayMs));
        } catch (android.database.sqlite.SQLiteException error) {
            android.util.Log.w("CinemaHls", "Could not read subtitle timing", error);
        }
        if (state != null && state.containsKey(STATE_SUSPENDED_POSITION)) {
            playbackSuspended = true;
            suspendedPositionMs = state.getLong(STATE_SUSPENDED_POSITION);
            suspendedLive = suspendedPositionMs < 0;
            resumeAfterSuspend = state.getBoolean(STATE_RESUME_PLAYBACK);
            pendingResumeApplied = true;
        }
        manualRotationDegrees = normalizeRotationDegrees(getIntent().getIntExtra("manual_rotation", 0));
        boolean rememberSpeed = defaultPrefs.getBoolean("pref_remember_video_speed", false);
        int savedSpeedPct = rememberSpeed
                ? defaultPrefs.getInt("pref_video_speed", 100)
                : Math.round(defaultPrefs.getFloat(
                        getString(com.archos.mediacenter.video.R.string.save_audio_speed_setting_pref_key), 1.0f) * 100f);
        if (savedSpeedPct >= 50 && savedSpeedPct <= 200) {
            currentSpeedPercent = savedSpeedPct;
        }
        var root = new FrameLayout(this);
        rootContainer = root;
        root.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (b - t != oldB - oldT) applyAllSubtitleStyles();
        });
        root.setBackgroundColor(android.graphics.Color.BLACK);
        currentFormat = getIntent().getStringExtra("format");
        currentAudioUrl = getIntent().getStringExtra("audio_url");
        currentCastId = getIntent().getStringExtra("cast_id");
        if (currentCastId == null) currentCastId = "";
        Uri dataUri = getIntent().getData();
        if (CinemaLibraryPlayback.FORMAT.equals(currentFormat)) {
            try {
                libraryProxy = new com.archos.filecorelibrary.StreamOverHttp(dataUri, null, true);
                libraryPlaybackUri = libraryProxy.getUri(null).buildUpon().appendPath(dataUri.getLastPathSegment()).build();
            } catch (java.io.IOException e) {
                Toast.makeText(this, e.getLocalizedMessage(), Toast.LENGTH_LONG).show();
                finish();
                return;
            }
        }
        if ("torrent".equals(currentFormat) && dataUri != null
                && com.meedx.providers.StremioAddons.isTorrentMagnet(dataUri.toString())) {
            localTorrent = CinemaTorrentStream.takePrepared(getIntent().getStringExtra(CinemaTorrentStream.PREPARED_TOKEN));
            if (localTorrent == null) {
                root.setBackgroundColor(0xff171717);
                setContentView(root);
                var torrent = new CinemaTorrentStream(this, dataUri.toString(),
                        getIntent().getIntExtra("torrent_file_index", CinemaTorrentStream.savedFileIndex(dataUri.toString())));
                torrentPreparation = CinemaAddonPicker.prepareTorrent(this, torrent, ready -> {
                    torrentPreparation = null;
                    localTorrent = ready;
                    root.setBackgroundColor(android.graphics.Color.BLACK);
                    startAdaptive(root, currentFormat, currentAudioUrl);
                    initMediaSession();
                }, this::finish);
                return;
            }
        }
        String dataPath = dataUri != null && dataUri.getPath() != null
                ? dataUri.getPath().toLowerCase(java.util.Locale.ROOT) : "";
        boolean isHttpScheme = dataUri != null
                && ("http".equalsIgnoreCase(dataUri.getScheme()) || "https".equalsIgnoreCase(dataUri.getScheme()));
        if ("torrent".equals(currentFormat) || "dash".equals(currentFormat) || "audio".equals(currentFormat)
                || "split".equals(currentFormat) || "addon".equals(currentFormat)
                || "portrait_cast".equals(currentFormat) || "phone_local_media".equals(currentFormat)
                || libraryProxy != null || "adaptive_file".equals(currentFormat)
                || dataUri != null && (dataUri.getScheme() == null || "file".equals(dataUri.getScheme()) || "content".equals(dataUri.getScheme()))
                || (currentAudioUrl != null && !currentAudioUrl.isEmpty())
                || "hls".equals(currentFormat)
                || isHttpScheme
                || dataPath.endsWith(".m3u8") || dataPath.endsWith(".mpd")) {
            startAdaptive(root, currentFormat, currentAudioUrl);
            initMediaSession();
            return;
        }
        aspectContainer = new androidx.media3.ui.AspectRatioFrameLayout(this);
        aspectContainer.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
        root.addView(aspectContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        video = new VideoView(this);
        aspectContainer.addView(video, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        int extraW = getIntent().getIntExtra("video_width", 0);
        int extraH = getIntent().getIntExtra("video_height", 0);
        int extraRot = getIntent().getIntExtra("video_rotation", 0);
        float initRatio = computeDisplayAspectRatio(extraW, extraH, extraRot, 1.0f);
        if (initRatio > 0f) aspectContainer.setAspectRatio(initRatio);
        videoViewSubtitles = new com.archos.mediacenter.video.player.SubtitleTextView(this);
        videoViewSubtitles.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        videoViewSubtitles.setMaxWidth(Math.max(CinemaUi.dp(this, 260),
                getResources().getDisplayMetrics().widthPixels - CinemaUi.dp(this, 48)));
        videoViewSubtitles.applyUnifiedAppearance(currentSubtitleAppearance, isHdrVideoActive());
        videoViewSubtitles.setVisibility(View.GONE);
        var position = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        position.bottomMargin = subtitleMarginPx();
        root.addView(videoViewSubtitles, position);
        refreshSubtitleTypefaces();
        attachExternalSubtitleOverlay(root);
        attachOsdBar(root);
        setContentView(root);
        initMediaSession();
        var loading = new PlayerLoadingOverlay(root, R.string.player_loading_video);
        video.setOnInfoListener((mp, what, extra) -> {
            if (what == android.media.MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                loading.setText(R.string.player_buffering_video);
                loading.setVisibility(View.VISIBLE);
            } else if (what == android.media.MediaPlayer.MEDIA_INFO_BUFFERING_END) loading.setVisibility(View.GONE);
            return false;
        });
        video.setOnPreparedListener(prepared -> {
            loading.setVisibility(View.GONE);
            CinemaLinkServer.playbackChanged();
            player = prepared;
            updateLiveControlsVisibility();
            updatePauseHud();
            restoreVideoViewAudio(prepared);
            subtitleTrack = -1;
            if (!appliedLibraryTracks && !isLiveChannelPlayback()) {
                appliedLibraryTracks = true;
                applyConfiguredSubtitleModeOrAuto(false);
                if (!getIntent().hasExtra("secondary_subtitle_url") && dualSubtitlesAllowed()) {
                    lastDualEnabled = true;
                    restoreSecondaryChoice(true);
                }
            }
            videoViewSubtitles.setText(null);
            prepared.setOnVideoSizeChangedListener((mp, vw, vh) -> {
                if (vw > 0 && vh > 0 && aspectContainer != null) {
                    aspectContainer.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
                    aspectContainer.setAspectRatio((float) vw / (float) vh);
                }
            });
            prepared.setOnTimedTextListener((source, cue) -> {
                String text = cue == null ? null : CinemaSubtitleText.displayText(cue.getText(), subtitleRemoveSdh);
                if (!android.text.TextUtils.isEmpty(text)) showingAppearancePreviewCue = false;
                if (playbackFilters != null) playbackFilters.observeSubtitle(
                        cue == null ? null : CinemaSubtitleText.displayText(cue.getText(), false), -1, -1);
                if (showingAppearancePreviewCue && openSubtitleHubControls != null) return;
                videoViewSubtitles.setText(text);
                videoViewSubtitles.setVisibility(subtitleVisible && !externalSubtitlesEnabled
                        && !android.text.TextUtils.isEmpty(text) ? View.VISIBLE : View.GONE);
            });
            applyInitialResumeIfNeeded();
            if (currentSpeedPercent != 100) {
                speed(currentSpeedPercent / 100f);
            }
            requestVideoAudioFocus();
            keepScreenOn(true);
            updateMediaSessionState(PlaybackStateCompat.STATE_PLAYING);
            progressHandler.removeCallbacks(periodicProgressSave);
            progressHandler.postDelayed(periodicProgressSave, 15_000L);
            String subUrl = getIntent().getStringExtra("subtitle_url");
            if (hasLaunchPrimarySubtitle()) {
                loadRemoteSubtitleAsync(subUrl, false);
            }
            String sub2Url = getIntent().getStringExtra("secondary_subtitle_url");
            if (hasLaunchPrimarySubtitle() && sub2Url != null && !sub2Url.isEmpty()) {
                loadRemoteSubtitleAsync(sub2Url, true);
            }
        });
        video.setOnCompletionListener(mp -> {
            CinemaLinkServer.playbackChanged();
            saveStreamProgressAsync(true);
            keepScreenOn(false);
            updateMediaSessionState(PlaybackStateCompat.STATE_STOPPED);
            abandonVideoAudioFocus();
        });
        video.setOnErrorListener((mp, what, extra) -> {
            android.util.Log.w("CinemaHls", "Playback failed: " + what + "/" + extra);
            keepScreenOn(false);
            updateMediaSessionState(PlaybackStateCompat.STATE_STOPPED);
            abandonVideoAudioFocus();
            finish();
            return true;
        });
        video.setVideoURI(getIntent().getData());
        if (!playbackSuspended) {
            if (isScreenInteractive()) video.start();
            else {
                suspendPlayback();
                resumeAfterSuspend = true;
            }
        }
    }

    private void attachOsdBar(FrameLayout root) {
        float d = getResources().getDisplayMetrics().density;
        osdBar = new CinemaPlayerControls(this);
        osdBar.setVisibility(View.GONE);

        boolean ar = CinemaUi.arabic(this);
        osdLiveBadge = CinemaUi.text(this, 13, true);
        osdLiveBadge.setText(ar ? "● مباشر" : "● LIVE");
        osdLiveBadge.setTextColor(0xffff6b6b);
        osdLiveBadge.setPadding(Math.round(12 * d), Math.round(6 * d), Math.round(12 * d), Math.round(6 * d));
        osdLiveBadge.setBackground(CinemaUi.rounded(0x33ef4444, Math.round(10 * d), 0x88ef4444));
        osdLiveBadge.setVisibility(View.GONE);
        var livePosition = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
        livePosition.setMargins(CinemaUi.dp(this, 12), CinemaUi.dp(this, 12), CinemaUi.dp(this, 12), 0);
        root.addView(osdLiveBadge, livePosition);

        episodeNavigation = new CinemaEpisodeNavigation(this);
        osdPreviousEpisode = osdButton(R.drawable.ic_ui_skip_back, getString(R.string.cinema_previous),
                () -> episodeNavigation.advance(-1, subtitleIo, progressHandler));
        osdBar.addView(osdPreviousEpisode);
        osdPlayPauseButton = osdButton(R.drawable.ic_ui_play, osdPlayPauseLabel(), this::toggle);
        osdBar.addView(osdPlayPauseButton);
        osdNextEpisode = osdButton(R.drawable.ic_ui_skip_forward, getString(R.string.cinema_next),
                () -> episodeNavigation.advance(1, subtitleIo, progressHandler));
        osdBar.addView(osdNextEpisode);
        osdSubtitleButton = osdButton(R.drawable.ic_ui_subtitles, ar ? "الترجمة" : "Subtitles", this::openSubtitleMenuFromRemote);
        osdBar.addView(osdSubtitleButton);
        osdBar.addView(osdButton(R.drawable.ic_ui_volume_2, ar ? "الصوت" : "Audio", this::openAudioTracks));
        osdBar.addView(osdButton(R.drawable.ic_ui_sliders_horizontal, getString(R.string.preferences), this::openPlayerPreferences));
        refreshOsdLabels();

        var lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = CinemaPauseHud.media3ToolbarBottomMargin(this);
        root.addView(osdBar, lp);
        pauseHud = new CinemaPauseHud(root, new CinemaPlaybackClockCard(root),
                () -> remoteSeek.targetOr(position()));
        updateLiveControlsVisibility();
        episodeNavigation.load(subtitleIo, progressHandler, this::updateEpisodeButtons);
    }

    private void openAudioTracks() {
        var choices = new java.util.ArrayList<CinemaPreferredAudio.Track>();
        if (adaptivePlayer != null) {
            embeddedAudio.addChoices(adaptivePlayer, choices);
        } else if (player != null) {
            var tracks = player.getTrackInfo();
            for (int i = 0, ordinal = 0; i < tracks.length; i++) {
                var track = tracks[i];
                if (track.getTrackType() != android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) continue;
                final int index = i;
                final int trackNumber = ordinal++;
                String label = CinemaPreferredAudio.displayName(this, track.getLanguage());
                var format = track.getFormat();
                if (format != null && format.containsKey(android.media.MediaFormat.KEY_MIME)) {
                    label += " · " + format.getString(android.media.MediaFormat.KEY_MIME);
                }
                if (format != null && format.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT)) {
                    label += " · " + format.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
                            + CinemaUi.label(this, " قناة", " ch");
                }
                choices.add(new CinemaPreferredAudio.Track(label,
                        player.getSelectedTrack(android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) == i, () -> {
                            if (player == null) return;
                            try {
                                player.selectTrack(index);
                                CinemaTrackChoices.audio(this, getIntent().getData(), trackNumber);
                            } catch (RuntimeException unsupported) {
                                handOffAudio(trackNumber, true, List.of());
                            }
                        }));
            }
        }
        CinemaPreferredAudio.showTracks(this, choices, () -> {
            if (adaptivePlayer != null) embeddedAudio.priorityChanged(adaptivePlayer);
        });
    }

    private void restoreVideoViewAudio(android.media.MediaPlayer media) {
        int saved = CinemaTrackChoices.audio(this, getIntent().getData());
        if (saved < 0) return;
        var tracks = media.getTrackInfo();
        for (int index = 0; index < tracks.length; index++) {
            if (tracks[index].getTrackType() != android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) continue;
            if (saved-- == 0) {
                try { media.selectTrack(index); } catch (RuntimeException rejected) {
                    handOffAudio(CinemaTrackChoices.audio(this, getIntent().getData()), false, List.of());
                }
                return;
            }
        }
    }

    boolean embeddedFile() {
        if (isLiveChannelPlayback() || live() || currentAudioUrl != null && !currentAudioUrl.isBlank()
                || "hls".equals(currentFormat) || "dash".equals(currentFormat)) return false;
        Uri uri = getIntent().getData();
        return uri != null && androidx.media3.common.util.Util.inferContentType(uri) == androidx.media3.common.C.CONTENT_TYPE_OTHER
                && (adaptivePlayer == null || adaptivePlayer.getCurrentManifest() == null);
    }

    Uri audioSource() {
        if (libraryPlaybackUri != null) return libraryPlaybackUri;
        return localTorrent == null ? getIntent().getData() : localTorrent.playbackUri();
    }

    java.util.Map<String, String> fileHeaders() {
        if (localTorrent != null || libraryPlaybackUri != null) return java.util.Collections.emptyMap();
        return playbackHeaders(getIntent().getStringExtra(CHANNEL_USER_AGENT),
                getIntent().getStringExtra(CHANNEL_REFERER), getIntent().getBundleExtra(CHANNEL_HEADERS));
    }

    boolean handOffAudio(int ordinal, boolean remember, List<CinemaEmbeddedAudio.Track> exposed) {
        if (nativeAudioOpen) return true;
        if (!embeddedFile() || isFinishing() || isDestroyed() || playbackSuspended) return false;
        com.archos.medialib.LibAvos.init(this);
        if (!com.archos.medialib.LibAvos.isAvailable()) return false;
        int resume = position();
        if (resume <= 0 && !pendingResumeApplied) {
            resume = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, getIntent().getLongExtra("resume_ms", 0)));
        }
        boolean play = adaptivePlayer != null ? adaptivePlayer.getPlayWhenReady() : playing();
        var error = adaptivePlayer != null ? adaptivePlayer.getPlayerError() : null;
        boolean stereo = error != null && (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
                || error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED);
        Intent next = com.archos.mediacenter.video.player.CinemaNativeAudioActivity.playbackIntent(
                this, audioSource(), ordinal, resume, play, remember, stereo);
        CinemaEmbeddedAudio.describeTrack(next, exposed, ordinal);
        next.putExtra(CHANNEL_HEADERS, CinemaPlaybackRouter.mapToHeadersBundle(fileHeaders()));
        saveStreamProgressAsync(false);
        nativeAudioOpen = true;
        if (adaptivePlayer != null) {
            adaptivePlayer.pause();
            adaptivePlayer.stop();
        } else if (video != null) video.pause();
        startActivityForResult(next, REQ_NATIVE_AUDIO);
        return true;
    }

    private void updateLiveControlsVisibility() {
        boolean isLive = isLiveChannelPlayback();
        updateEpisodeButtons();
        if (osdSubtitleButton != null) osdSubtitleButton.setAvailable(!isLive);
        if (osdLiveBadge != null) {
            osdLiveBadge.setVisibility(isLive && osdBar.isShown() ? View.VISIBLE : View.GONE);
        }
        if (isLive) {
            remoteSeek.cancel();
            if (pauseHud != null) pauseHud.dismissSeek();
            if (externalSubtitleView != null) externalSubtitleView.setVisibility(View.GONE);
            if (secondarySubtitleView != null) secondarySubtitleView.setVisibility(View.GONE);
            if (exoSubtitles != null) exoSubtitles.setVisibility(View.GONE);
            if (exoBitmapSubtitles != null) exoBitmapSubtitles.setVisibility(View.GONE);
            if (videoViewSubtitles != null) videoViewSubtitles.setVisibility(View.GONE);
        }
    }

    private void updateEpisodeButtons() {
        if (episodeNavigation == null) return;
        boolean visible = !isLiveChannelPlayback() && episodeNavigation.isSeriesEpisode();
        setEpisodeButton(osdPreviousEpisode, visible, episodeNavigation.hasNeighbor(-1));
        setEpisodeButton(osdNextEpisode, visible, episodeNavigation.hasNeighbor(1));
    }

    private static void setEpisodeButton(PlayerActionButton button, boolean visible, boolean available) {
        button.setVisibility(visible ? View.VISIBLE : View.GONE);
        button.setAvailable(visible && available);
        button.setAlpha(available ? 1f : 0.4f);
    }

    private boolean seekFromRemote(KeyEvent event) {
        if (pauseHud == null || isLiveChannelPlayback() || isSubtitleHubOpen()) return false;
        if (CinemaDpadSeek.isHorizontal(event.getKeyCode()) && osdBar != null
                && osdBar.getVisibility() == View.VISIBLE && osdBar.hasFocus()) return false;
        int duration = duration();
        if (duration <= 0 || (adaptivePlayer != null && !adaptivePlayer.isCurrentMediaItemSeekable())) return false;
        if (event.getAction() == KeyEvent.ACTION_UP) return true;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;

        int digit = CinemaRemoteSeek.digit(event.getKeyCode());
        int position = position();
        hudDismissedByBack = false;
        updatePauseHud();
        if (digit >= 0) {
            if (event.getRepeatCount() > 0) return true;
            remoteSeek.cancel();
            int target = (int) ((long) duration * digit / 10);
            seek(target);
            pauseHud.showSeek(target, target - position);
        } else {
            int delta = remoteSeek.step(event, position, duration);
            pauseHud.showSeek(remoteSeek.targetOr(position), delta);
        }
        return true;
    }

    private String osdLiveSourceLabel(boolean ar) {
        if (liveCandidates.size() <= 1) return ar ? "📡 المصدر" : "📡 Source";
        return (ar ? "📡 المصدر " : "📡 Source ") + (activeLiveCandidateIndex + 1) + "/" + liveCandidates.size();
    }

    private void openLiveSourceMenuFromOsd() {
        if (liveCandidates.size() <= 1 || isFinishing() || isDestroyed()) return;
        boolean ar = CinemaUi.arabic(this);
        String[] items = new String[liveCandidates.size()];
        for (int i = 0; i < liveCandidates.size(); i++) {
            var c = liveCandidates.get(i);
            String label = (c.label() != null && !c.label().isBlank())
                    ? c.label() : (ar ? "المصدر " : "Source ") + (i + 1);
            items[i] = (i == activeLiveCandidateIndex ? "✓  " : "    ") + label;
        }
        CinemaUi.settingsDialog(this)
                .setTitle(ar ? "مصادر القناة" : "Channel Sources")
                .setItems(items, (d, which) -> {
                    if (which >= 0 && which < liveCandidates.size() && which != activeLiveCandidateIndex) {
                        switchLiveCandidate(which, LIVE_MODE_AUTO);
                    }
                })
                .setNegativeButton(R.string.addon_back, null)
                .show();
    }

    private String playbackSpeedLabel() {
        return ((currentSpeedPercent % 10 == 0)
                ? String.format(java.util.Locale.US, "%.1f×", currentSpeedPercent / 100f)
                : String.format(java.util.Locale.US, "%.2f×", currentSpeedPercent / 100f));
    }

    private boolean isEffectivelyPlaying() {
        if (adaptivePlayer != null) {
            return adaptivePlayer.getPlayWhenReady()
                    && adaptivePlayer.getPlaybackState() != androidx.media3.common.Player.STATE_ENDED;
        }
        return video != null && video.isPlaying();
    }

    private String osdPlayPauseLabel() {
        return getString(isEffectivelyPlaying() ? R.string.cinema_osd_pause : R.string.cinema_osd_play);
    }

    private boolean pausedForHud() {
        if (!activityResumed || playbackSuspended || pauseHud == null
                || isSubtitleHubOpen() || hudDismissedByBack) return false;
        if (adaptivePlayer == null) return fallbackPaused;
        int state = adaptivePlayer.getPlaybackState();
        return !adaptivePlayer.getPlayWhenReady() && (state == androidx.media3.common.Player.STATE_READY
                || state == androidx.media3.common.Player.STATE_BUFFERING);
    }

    private void updatePauseHud() {
        if (pauseHud == null) return;
        if (isSubtitleHubOpen()) {
            pauseHud.state(false, null, 0, 0, isLiveChannelPlayback(), 1f);
            pauseHud.hide();
            return;
        }
        float speed = adaptivePlayer != null ? adaptivePlayer.getPlaybackParameters().speed : currentSpeedPercent / 100f;
        pauseHud.state(pausedForHud(), getIntent().getStringExtra("title"), remoteSeek.targetOr(position()),
                finiteTimelineDuration(), isLiveChannelPlayback(), speed);
    }

    void refreshOsdLabels() {
        updatePauseHud();
        if (osdBar != null) osdBar.syncLocaleDirection();
        if (openPreferences != null) {
            openPreferences.refreshFilters();
            openPreferences.refreshPlaybackValues();
        }
        if (osdPlayPauseButton != null) {
            osdPlayPauseButton.setIcon(isEffectivelyPlaying() ? R.drawable.ic_ui_pause : R.drawable.ic_ui_play);
            osdPlayPauseButton.setText(osdPlayPauseLabel());
        }
    }

    private void openPlaybackSpeed() {
        if (isFinishing() || isDestroyed()) return;
        boolean ar = CinemaUi.arabic(this);
        var sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this);
        boolean remember = sp.getBoolean("pref_remember_video_speed", false);
        int[] speeds = {50, 75, 100, 110, 125, 150, 175, 200};
        String[] baseLabels = {"0.5×", "0.75×", "1.0×", "1.1×", "1.25×", "1.5×", "1.75×", "2.0×"};
        String[] items = new String[speeds.length + 1];
        for (int i = 0; i < speeds.length; i++) {
            items[i] = (speeds[i] == currentSpeedPercent ? "✓  " : "    ") + baseLabels[i];
        }
        items[speeds.length] = (remember ? "✓  " : "○  ")
                + (ar ? "حفظ كسرعة مفضلة دائماً" : "Save as Preferred Speed");
        CinemaUi.settingsDialog(this)
                .setTitle(ar ? "سرعة التشغيل (0.5× – 2.0×)" : "Playback Speed (0.5× – 2.0×)")
                .setItems(items, (d, which) -> {
                    if (which == speeds.length) {
                        boolean nextRem = !remember;
                        CinemaLinkServer.savePreferredPlaybackSpeed(this, currentSpeedPercent, nextRem);
                        Toast.makeText(this, nextRem
                                ? (ar ? "تم حفظ السرعة المفضلة ✓" : "Preferred playback speed saved ✓")
                                : (ar ? "تم إلغاء تثبيت السرعة المفضلة" : "Preferred speed cleared"),
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    int chosen = speeds[which];
                    speed(chosen / 100f);
                    if (sp.getBoolean("pref_remember_video_speed", false)) {
                        CinemaLinkServer.savePreferredPlaybackSpeed(this, chosen, true);
                    }
                })
                .show();
    }

    void openPlayerPreferences() {
        if (openPreferences != null || isFinishing() || isDestroyed()) return;
        CinemaPlayerDialog prefs = new CinemaPlayerDialog(this);
        openPreferences = prefs;
        prefs.setOnDismissListener(ignored -> openPreferences = null);
        prefs.timers(option -> {
            if (option == CinemaHudTimeout.PAUSE && !isSubtitleHubOpen()) pauseHud.rearm();
            else if (osdBar.isShown()) scheduleHideOsd();
        });
        prefs.rotation(() -> manualRotationDegrees, this::setManualRotation);
        boolean ar = CinemaUi.arabic(this);
        boolean isLive = isLiveChannelPlayback();
        prefs.preferredAudio(() -> {
            if (adaptivePlayer != null) embeddedAudio.priorityChanged(adaptivePlayer);
        });
        prefs.action(R.drawable.ic_ui_volume_2, getString(R.string.menu_audio),
                CinemaUi.label(this, "اختيار مسار الصوت الحالي", "Select active audio track"),
                this::openAudioTracks);
        if (!isLive) {
            if (!"audio".equals(getIntent().getStringExtra("media_type"))) {
                prefs.playbackFilters(this::refreshOsdLabels);
            }
            prefs.playbackSpeed(this::playbackSpeedLabel, this::openPlaybackSpeed);
        }
        if (liveCandidates.size() > 1) {
            String srcTitle = (ar ? "مصدر القناة " : "Channel Source ") + (activeLiveCandidateIndex + 1) + "/" + liveCandidates.size();
            prefs.action(R.drawable.ic_ui_radio, srcTitle,
                    CinemaUi.label(this, "التبديل بين مصادر البث المباشر", "Switch alternate live stream source"),
                    this::openLiveSourceMenuFromOsd);
        }
        prefs.show();
    }

    private PlayerActionButton osdButton(int icon, String label, Runnable action) {
        var button = new PlayerActionButton(this, icon, label, () -> {
            scheduleHideOsd();
            action.run();
        });
        button.setOnFocusChangeListener((v, focused) -> { if (focused) scheduleHideOsd(); });
        return button;
    }

    private void showOsdAndFocus(View preferred) {
        if (osdBar == null) return;
        if (isSubtitleHubOpen()) {
            restoreOsdAfterSubtitleHub = true;
            return;
        }
        hudDismissedByBack = false;
        osdBar.syncLocaleDirection();
        osdBar.setVisibility(View.VISIBLE);
        if (pausedForHud() && pauseHud != null) pauseHud.rearm();
        updateLiveControlsVisibility();
        refreshOsdLabels();
        osdBar.bringToFront();
        if (preferred != null && preferred.getVisibility() == View.VISIBLE && preferred.isFocusable()) {
            preferred.requestFocus();
        } else {
            for (int i = 0; i < osdBar.getChildCount(); i++) {
                View child = osdBar.getChildAt(i);
                if (child.getVisibility() == View.VISIBLE && child.isFocusable()) {
                    child.requestFocus();
                    break;
                }
            }
        }
        scheduleHideOsd();
    }

    private void scheduleHideOsd() {
        progressHandler.removeCallbacks(hideOsd);
        if (activityResumed && osdBar != null && osdBar.isShown() && !CinemaPlayerGlass.hasOpenWindows(this)) {
            progressHandler.postDelayed(hideOsd, CinemaHudTimeout.MAIN.milliseconds(this));
        }
    }

    void playerDialogsChanged() {
        if (isSubtitleHubOpen()) {
            if (osdBar != null && osdBar.getVisibility() == View.VISIBLE) {
                progressHandler.removeCallbacks(hideOsd);
                hideOsd.run();
            }
            if (pauseHud != null && pauseHud.isVisible()) {
                pauseHud.state(false, null, 0, 0, isLiveChannelPlayback(), 1f);
                pauseHud.hide();
            }
            return;
        }
        scheduleHideOsd();
    }

    private boolean dismissPlaybackOverlay() {
        boolean dismissed = false;
        if ((osdBar != null && osdBar.getVisibility() == View.VISIBLE)
                || (osdLiveBadge != null && osdLiveBadge.getVisibility() == View.VISIBLE)) {
            progressHandler.removeCallbacks(hideOsd);
            hideOsd.run();
            dismissed = true;
        }
        if (pauseHud != null && pauseHud.isVisible()) {
            remoteSeek.cancel();
            pauseHud.hide();
            dismissed = true;
        }
        return dismissed;
    }

    @Override public void onBackPressed() {
        if (subtitleTimingOverlay != null && subtitleTimingOverlay.isShowing()) {
            subtitleTimingOverlay.dismiss();
            return;
        }
        if (dismissPlaybackOverlay()) {
            hudDismissedByBack = true;
            restoreOsdAfterSubtitleHub = false;
            return;
        }
        finish();
    }

    private boolean consumedOverlayBack;

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (CinemaDpadSeek.isVolumeKey(event.getKeyCode())) return super.dispatchKeyEvent(event);
        if (subtitleTimingOverlay != null && subtitleTimingOverlay.handleKeyEvent(event)) {
            return true;
        }
        if (!isLiveChannelPlayback() && captionsShortcut.handle(event,
                this::openSubtitleMenuFromRemote, this::showLiveSubtitleTimingOverlay)) return true;
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                consumedOverlayBack = dismissPlaybackOverlay();
                if (consumedOverlayBack) {
                    hudDismissedByBack = true;
                    restoreOsdAfterSubtitleHub = false;
                }
            }
            if (consumedOverlayBack) {
                if (event.getAction() == KeyEvent.ACTION_UP || event.isCanceled()) {
                    consumedOverlayBack = false;
                }
                return true;
            }
        }
        if (osdBar != null && osdBar.getVisibility() == View.VISIBLE && event.getAction() == KeyEvent.ACTION_DOWN) {
            scheduleHideOsd();
            if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (osdBar.moveDown()) return true;
                hideOsd.run();
                return true;
            }
        }
        if (isLiveChannelPlayback() && (event.getKeyCode() == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                || event.getKeyCode() == KeyEvent.KEYCODE_MEDIA_REWIND
                || event.getKeyCode() == KeyEvent.KEYCODE_MEDIA_STEP_FORWARD
                || event.getKeyCode() == KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD)) {
            return true;
        }
        if (!(getCurrentFocus() instanceof android.widget.EditText) && (CinemaDpadSeek.isHorizontal(event.getKeyCode())
                || CinemaRemoteSeek.digit(event.getKeyCode()) >= 0) && seekFromRemote(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (CinemaDpadSeek.isVolumeKey(keyCode)) return super.onKeyDown(keyCode, event);
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            toggle();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY) {
            if (!playing()) toggle();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE) {
            if (playing()) toggle();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_CAPTIONS) {
            if (isLiveChannelPlayback()) {
                if (keyCode == KeyEvent.KEYCODE_MENU && event.getRepeatCount() == 0) {
                    openPlayerPreferences();
                }
                return true;
            }
            openSubtitleMenuFromRemote();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && osdBar != null && osdBar.getVisibility() == View.VISIBLE) {
            hideOsd.run();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            if (osdBar != null && osdBar.getVisibility() != View.VISIBLE) {
                showOsdAndFocus(isLiveChannelPlayback() ? osdPlayPauseButton : osdSubtitleButton);
                return true;
            }
        }
        if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
                && (osdBar == null || osdBar.getVisibility() != View.VISIBLE)) {
            if (event.getRepeatCount() == 0) {
                toggle();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    public void openSubtitleMenuFromRemote() {
        if (isFinishing() || isDestroyed() || isLiveChannelPlayback()) return;
        runOnUiThread(this::showSubtitleMenuDialog);
    }

    private void showLiveSubtitleTimingOverlay() {
        if (isFinishing() || isDestroyed() || isLiveChannelPlayback() || rootContainer == null) return;
        dismissPlaybackOverlay();
        if (subtitleTimingOverlay == null) {
            subtitleTimingOverlay = new CinemaSubtitleTimingOverlay(this, rootContainer);
        }
        // The playback clock uses positive values to advance captions.
        subtitleTimingOverlay.show(-subtitleDelayMs, offsetMs -> setSubtitleDelayMs(-offsetMs));
    }

    private void setSubtitleDelayMs(long delayMs) {
        invalidateSubtitleHub();
        subtitleDelayMs = CinemaSubtitleTimingOverlay.clamp(delayMs);
        try (SubtitleStorage storage = new SubtitleStorage(this)) {
            storage.saveOffsetMs(subtitleTimingKey, -subtitleDelayMs);
        } catch (android.database.sqlite.SQLiteException error) {
            android.util.Log.w("CinemaHls", "Could not save subtitle timing", error);
            Toast.makeText(this, CinemaUi.label(this, "تعذّر حفظ توقيت الترجمة",
                    "Could not save subtitle timing"), Toast.LENGTH_SHORT).show();
        }
        if (externalSubtitlesEnabled || secondarySubtitlesEnabled) updateExternalSubtitleNow();
        if (adaptivePlayer != null && !adaptivePlayer.getPlayWhenReady()) {
            progressHandler.removeCallbacks(refreshPausedSubtitleTiming);
            progressHandler.postDelayed(refreshPausedSubtitleTiming, 120L);
        }
    }

    private final Runnable refreshPausedSubtitleTiming = () -> {
        if (playbackSuspended || adaptivePlayer == null || adaptivePlayer.getPlayWhenReady()) return;
        if (!externalSubtitlesEnabled && adaptivePlayer.isCurrentMediaItemSeekable()) {
            seekAdaptiveExactly(adaptivePlayer.getCurrentPosition());
        }
        if (secondaryEmbeddedTrack != null) secondaryEmbeddedTrack.refreshTiming();
    };

    private CinemaSubtitleHubDialog.Builder openSubtitleHubControls;
    private boolean restoreOsdAfterSubtitleHub;
    private boolean hudDismissedByBack;

    private boolean isSubtitleHubOpen() {
        return openSubtitleHubControls != null;
    }

    private void invalidateSubtitleHub() {
        if (openSubtitleHubControls != null) {
            progressHandler.post(() -> {
                if (openSubtitleHubControls != null) openSubtitleHubControls.refreshTrackRows();
            });
        }
    }

    private void showSubtitleMenuDialog() {
        if (openSubtitleHubControls != null || isLiveChannelPlayback()) return;
        boolean wasOsdVisible = osdBar != null && osdBar.getVisibility() == View.VISIBLE;
        restoreOsdAfterSubtitleHub = wasOsdVisible && !hudDismissedByBack;
        var hub = CinemaSubtitleHubDialog.create(this);
        openSubtitleHubControls = hub;
        if (wasOsdVisible) {
            progressHandler.removeCallbacks(hideOsd);
            hideOsd.run();
        }
        remoteSeek.cancel();
        updatePauseHud();
        if (rootContainer != null) rootContainer.invalidate();
        final androidx.appcompat.app.AlertDialog dialog;
        try {
            dialog = hub.show(this::populateSubtitleMenu);
        } catch (RuntimeException error) {
            openSubtitleHubControls = null;
            if (!isFinishing() && !isDestroyed()) {
                if (restoreOsdAfterSubtitleHub) {
                    restoreOsdAfterSubtitleHub = false;
                    showOsdAndFocus(osdSubtitleButton);
                } else {
                    updatePauseHud();
                }
            }
            throw error;
        }
        dialog.setOnDismissListener(ignored -> {
            openSubtitleHubControls = null;
            clearTemporaryAppearancePreviewCue();
            boolean shouldRestoreOsd = restoreOsdAfterSubtitleHub && !hudDismissedByBack;
            restoreOsdAfterSubtitleHub = false;
            if (activityResumed && !isFinishing() && !isDestroyed()) {
                if (shouldRestoreOsd) {
                    showOsdAndFocus(osdSubtitleButton);
                } else {
                    updatePauseHud();
                    if (rootContainer != null) rootContainer.invalidate();
                }
            } else if (rootContainer != null) {
                rootContainer.invalidate();
            }
        });
    }

    private void populateSubtitleMenu(CinemaSubtitleHubDialog.Builder hub) {
        boolean ar = CinemaUi.arabic(this);
        String streamTitle = getIntent() != null ? getIntent().getStringExtra("title") : null;
        if (streamTitle == null || streamTitle.isBlank()) streamTitle = "Video";
        final String titleFinal = streamTitle;

        Uri data = getIntent() != null ? getIntent().getData() : null;
        String headingExtra = getIntent() != null ? getIntent().getStringExtra("addon_heading") : null;
        String imdbExtra = getIntent() != null ? getIntent().getStringExtra("imdb_id") : null;
        String englishTitleExtra = getIntent() != null ? getIntent().getStringExtra("english_title") : null;
        int releaseYearExtra = getIntent() != null ? getIntent().getIntExtra("release_year", -1) : -1;
        int seasonExtra = getIntent() != null ? getIntent().getIntExtra("season", -1) : -1;
        int episodeExtra = getIntent() != null ? getIntent().getIntExtra("episode", -1) : -1;
        String videoFilenameExtra = getIntent() != null ? getIntent().getStringExtra("video_filename") : null;
        long videoSizeExtra = getIntent() != null ? getIntent().getLongExtra("video_size", 0L) : 0L;
        String videoHashExtra = getIntent() != null ? getIntent().getStringExtra("video_hash") : null;
        String addonItemIdExtra = getIntent() != null ? getIntent().getStringExtra("addon_item_id") : null;

        hub.liveTimingShortcut(this::showLiveSubtitleTimingOverlay,
                        () -> subtitleTimingOverlay != null && subtitleTimingOverlay.isShowing())
                .primaryToggle(() -> primarySubtitleEnabled, this::setPrimarySubtitleEnabled, null)
                .activeSubtitleInfo(() -> activeSubtitleInfo(false), () -> activeSubtitleInfo(true))
                .fontDocuments(subtitleFontPicker)
                .liveFontRefresh(this::refreshSubtitleTypefaces)
                .onTurnOffPrimary(() -> setPrimarySubtitleEnabled(false));

        boolean anyTrackActive = false;
        // External / Stream active tracks remain directly visible at top level with crisp compact labels
        if (!externalCues.isEmpty()) {
            boolean primActive = subtitleVisible && externalSubtitlesEnabled && subDisplayMode != SUB_MODE_SECONDARY;
            if (primActive) anyTrackActive = true;
            hub.addTrack(primaryExternalSubtitle.switcherName(), primaryExternalSubtitle.locationPath(),
                    primActive,
                    () -> {
                        setPrimarySubtitleEnabled(true);
                        setDualSubtitleMode(dualSubtitlesAllowed() ? SUB_MODE_DUAL : SUB_MODE_PRIMARY);
                    });
        }
        // Embedded stream tracks grouped cleanly into the Embedded Video Subtitles dropdown
        if (adaptivePlayer != null || player != null) {
            var exoTracks = getSubtitleTracksJson();
            for (int i = 0; i < exoTracks.length(); i++) {
                var obj = exoTracks.optJSONObject(i);
                if (obj == null) continue;
                int idx = obj.optInt("index", i);
                String lbl = obj.optString("label", "");
                String lng = obj.optString("language", "");
                boolean sel = obj.optBoolean("selected", false) && externalCues.isEmpty();
                if (sel) anyTrackActive = true;
                String cleanLabel = CinemaSubtitleLabels.formatEmbeddedLabel(this, lng, lbl);
                String langCanon = CinemaSubtitleLabels.resolveEmbeddedLanguageCanonical(lng, lbl);
                boolean secondaryActive = dualSubtitlesAllowed() && idx == secondaryEmbeddedOrdinal;
                hub.addEmbeddedTrack(cleanLabel, langCanon, idx + 1, sel, secondaryActive, () -> {
                    setPrimarySubtitleEnabled(true);
                    selectEmbeddedSubtitleTrack(idx);
                });
                hub.addSecondaryEmbeddedTrack(cleanLabel, langCanon, idx + 1, secondaryActive, () -> {
                    var current = getSubtitleTracksJson();
                    for (int trackIndex = 0; trackIndex < current.length(); trackIndex++) {
                        var track = current.optJSONObject(trackIndex);
                        if (track != null && !externalSubtitlesEnabled && track.optInt("index", -1) == idx
                                && track.optBoolean("selected")) return;
                    }
                    selectSecondaryEmbeddedSubtitleTrack(idx);
                });
            }
        }

        Runnable launchSmartSearch = () -> {
            resumePlaybackOnReturn = isEffectivelyPlaying();
            Intent search = new Intent(this, SubsourceSearchActivity.class);
            search.putExtra("title", titleFinal);
            if (englishTitleExtra != null && !englishTitleExtra.isBlank()) search.putExtra("english_title", englishTitleExtra);
            if (releaseYearExtra > 0) search.putExtra("release_year", releaseYearExtra);
            if (headingExtra != null && !headingExtra.isBlank()) search.putExtra("addon_heading", headingExtra);
            if (imdbExtra != null && !imdbExtra.isBlank()) search.putExtra("imdb_id", imdbExtra);
            if (seasonExtra > 0) search.putExtra("season", seasonExtra);
            if (episodeExtra > 0) search.putExtra("episode", episodeExtra);
            if (videoFilenameExtra != null && !videoFilenameExtra.isBlank()) search.putExtra("video_filename", videoFilenameExtra);
            if (videoSizeExtra > 0L) search.putExtra("video_size", videoSizeExtra);
            if (videoHashExtra != null && !videoHashExtra.isBlank()) search.putExtra("video_hash", videoHashExtra);
            if (addonItemIdExtra != null && !addonItemIdExtra.isBlank()) search.putExtra("addon_item_id", addonItemIdExtra);
            search.putExtra("both_providers", true);
            search.putExtra("video_id", getIntent().getLongExtra("cinema_filter_video_id", -1L));
            if (data != null) search.setData(data);
            startActivityForResult(search, REQ_SUBSOURCE);
        };

        Runnable launchMovieSourcePicker = () -> {
            resumePlaybackOnReturn = isEffectivelyPlaying();
            startActivityForResult(
                    CinemaFileBrowserActivity.subtitlePickerIntent(this, data, false), REQ_LOCAL_SUB);
        };

        Runnable launchSecondarySourcePicker = () -> {
            resumePlaybackOnReturn = isEffectivelyPlaying();
            startActivityForResult(
                    CinemaFileBrowserActivity.subtitlePickerIntent(this, null, true), REQ_LOCAL_SECONDARY_SUB);
        };

        Runnable fetchOnlineNow = () -> {
            long videoId = getIntent() != null ? getIntent().getLongExtra("cinema_filter_video_id", -1L) : -1L;
            subtitleIo.execute(() -> {
                String seedTitle = titleFinal;
                String seedEn = englishTitleExtra;
                String seedAlt = null;
                String seedImdb = imdbExtra;
                long seedTmdb = getIntent() != null ? getIntent().getLongExtra("tmdb_id", 0L) : 0L;
                int seedYear = releaseYearExtra;
                boolean seedSeries = seasonExtra > 0 || episodeExtra > 0;
                int seedSeason = seasonExtra;
                int seedEpisode = episodeExtra;
                String seedFile = videoFilenameExtra;
                long seedSize = videoSizeExtra;
                boolean hasIndexed = false;
                if (videoId > 0) {
                    var indexed = queryIndexedVideo(videoId);
                    if (indexed != null) {
                        var seed = SubtitleSources.resolveSeed(getApplicationContext(), indexed,
                                headingExtra, englishTitleExtra, imdbExtra, seedTmdb, releaseYearExtra);
                        seedTitle = seed.primaryPosterTitle();
                        seedEn = seed.englishTitleHint();
                        seedAlt = seed.alternateDbTitle();
                        seedImdb = seed.imdbId();
                        seedTmdb = seed.tmdbId();
                        seedYear = seed.year();
                        seedSeries = seed.isSeries();
                        seedSeason = seed.season();
                        seedEpisode = seed.episode();
                        hasIndexed = seed.hasIndexedRecord();
                        if ((seedFile == null || seedFile.isBlank()) && indexed.getFileNameWithExtension() != null) {
                            seedFile = indexed.getFileNameWithExtension();
                        }
                        if (seedSize <= 0L && indexed.getSize() > 0L) seedSize = indexed.getSize();
                    }
                }
                if (!hasIndexed) {
                    String rawCandidate = (seedFile != null && !seedFile.isBlank()) ? seedFile
                            : ((data != null && data.getLastPathSegment() != null) ? data.getLastPathSegment() : seedTitle);
                    String cleanedName = com.meedx.providers.UnifiedSubtitleEngine.cleanRawTitle(rawCandidate);
                    if (!cleanedName.isBlank()) seedTitle = cleanedName;
                }
                final String fTitle = seedTitle;
                final String fEn = seedEn;
                final String fAlt = seedAlt;
                final String fImdb = seedImdb;
                final long fTmdb = seedTmdb;
                final int fYear = seedYear;
                final boolean fSeries = seedSeries;
                final int fSeason = seedSeason;
                final int fEpisode = seedEpisode;
                final String fFile = seedFile;
                final long fSize = seedSize;
                final boolean fAuth = hasIndexed;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    CinemaAutoSubtitleFetcher.fetchNow(
                            this, data, fTitle, fEn, fAlt, fImdb, fTmdb, fYear,
                            fSeries, fSeason, fEpisode,
                            fFile, fSize, videoHashExtra, addonItemIdExtra, fAuth,
                            savedUri -> {
                                if (savedUri != null) {
                                    loadSelectedSubtitle(savedUri, false, false);
                                }
                            },
                            launchSmartSearch);
                });
            });
        };

        int activeMode = CinemaSubtitleHubDialog.hubModeForMedia(this, data);
        boolean noMatchYet = !anyTrackActive && activeMode != CinemaSubtitleHubDialog.MODE_OFF;
        int currentSizeVal = Math.round(subtitleSizeSp);

        hub.subtitleMode(activeMode, noMatchYet,
                        () -> {
                            CinemaSubtitleHubDialog.saveCentralMode(this,
                                    com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_AUTO);
                            if (data != null) CinemaTrackChoices.embedded(this, data, -2);
                            applyConfiguredSubtitleModeOrAuto(true);
                            if (dualSubtitlesAllowed()) restoreSecondaryChoice(false);
                        },
                        () -> {
                            CinemaSubtitleHubDialog.saveCentralMode(this,
                                    com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_MOVIE_SOURCE);
                            if (data != null) CinemaTrackChoices.embedded(this, data, -3);
                            applyConfiguredSubtitleModeOrAuto(true);
                            if (dualSubtitlesAllowed()) restoreSecondaryChoice(false);
                        },
                        () -> {
                            CinemaSubtitleHubDialog.saveCentralMode(this,
                                    com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_EMBEDDED);
                            if (data != null) CinemaTrackChoices.embedded(this, data, -4);
                            applyConfiguredSubtitleModeOrAuto(true);
                            if (dualSubtitlesAllowed()) restoreSecondaryChoice(false);
                        },
                        fetchOnlineNow,
                        () -> {
                            CinemaSubtitleHubDialog.saveCentralMode(this,
                                    com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_OFF);
                            turnOffPrimarySubtitle(data);
                        })
                .onSearchOnline(launchSmartSearch)
                .onPickMovieSource(launchMovieSourcePicker)
                .onPickFromPhone(() -> {
                    boolean sent = CinemaLinkServer.requestPhoneSubtitle(titleFinal);
                    Toast.makeText(this, sent
                            ? (ar ? "افتح هاتفك لاختيار ملف الترجمة (.srt/.vtt/.ass)" : "Check your Phone to select a subtitle file")
                            : (ar ? "الهاتف غير متصل الآن" : "Phone controller not connected"),
                            Toast.LENGTH_LONG).show();
                })
                .secondaryPicker(data == null ? null : () -> {
                    resumePlaybackOnReturn = isEffectivelyPlaying();
                    startActivityForResult(CinemaFileBrowserActivity.subtitlePickerIntent(this, data, true),
                            REQ_LOCAL_SECONDARY_SUB);
                })
                .dualControls(true,
                        () -> {
                            boolean nowOn = com.meedx.providers.UnifiedSubtitleConfig.dualSubtitlesEnabled(this);
                            lastDualEnabled = nowOn;
                            setDualSubtitleMode(nowOn ? SUB_MODE_DUAL : SUB_MODE_PRIMARY);
                            if (nowOn) {
                                restoreSecondaryChoice(true);
                            } else {
                                closeEmbeddedSecondaryTrack();
                            }
                        },
                        () -> {
                            dualSubtitlePosition = com.meedx.providers.UnifiedSubtitleConfig.dualSubtitleOrder(this);
                            updateCaptionAnchors();
                            applyAllSubtitleStyles();
                            updateExternalSubtitleNow();
                        },
                        launchSecondarySourcePicker)
                .liveAppearance(currentSizeVal, subtitleColor, subtitleOpaqueBg,
                        subtitleBgOpacity, subtitleOutlineLevel, subtitleOutlineColor, subtitleVisible,
                        this::applyPhoneSubtitleStyle);
    }

    private CinemaSubtitleHubDialog.ActiveSubtitleInfo activeSubtitleInfo(boolean secondary) {
        var off = CinemaSubtitleHubDialog.ActiveSubtitleInfo.NONE;
        if (!subtitleVisible) return off;
        if (secondary) {
            if (!dualSubtitlesAllowed() || subDisplayMode == SUB_MODE_PRIMARY) return off;
            if (secondarySubtitlesEnabled && !secondaryCues.isEmpty()) return secondaryExternalSubtitle;
            if (secondaryEmbeddedTrack == null) return off;
        } else {
            if (!primarySubtitleEnabled || subDisplayMode == SUB_MODE_SECONDARY) return off;
            if (externalSubtitlesEnabled && !externalCues.isEmpty()) return primaryExternalSubtitle;
            if (adaptivePlayer != null && !primaryRendererSelected) return off;
        }
        var tracks = getSubtitleTracksJson();
        for (int i = 0; i < tracks.length(); i++) {
            var track = tracks.optJSONObject(i);
            if (track == null) continue;
            int ordinal = track.optInt("index", -1);
            if (secondary ? ordinal == secondaryEmbeddedOrdinal : track.optBoolean("selected")) {
                if (!secondary && primaryRendererSubtitleUri != null) {
                    return CinemaSubtitleLabels.buildExternalActiveInfo(this, primaryRendererSubtitleUri.toString(),
                            String.valueOf(getIntent().getData()), track.optString("language"), track.optString("label"));
                }
                return CinemaSubtitleLabels.buildEmbeddedActiveInfo(this, ordinal + 1,
                        track.optString("language"), track.optString("label"));
            }
        }
        return off;
    }

    private void setPrimarySubtitleEnabled(boolean enabled) {
        primarySubtitleEnabled = enabled;
        applyPrimarySubtitleVisibility();
        if (rootContainer != null) rootContainer.invalidate();
    }

    private void applyPrimarySubtitleVisibility() {
        float alpha = primarySubtitleEnabled ? 1f : 0f;
        if (externalSubtitleView != null) externalSubtitleView.setAlpha(alpha);
        if (exoSubtitles != null) exoSubtitles.setAlpha(alpha);
        if (exoBitmapSubtitles != null) exoBitmapSubtitles.setAlpha(alpha);
        if (videoViewSubtitles != null) videoViewSubtitles.setAlpha(alpha);
    }

    private boolean dualSubtitlesAllowed() {
        return com.meedx.providers.UnifiedSubtitleConfig.dualSubtitlesEnabled(this);
    }

    private void setDualSubtitleMode(int mode) {
        subDisplayMode = mode;
        subtitleVisible = true;
        externalSubtitlesEnabled = !externalCues.isEmpty() && mode != SUB_MODE_SECONDARY;
        secondarySubtitlesEnabled = !secondaryCues.isEmpty() && mode != SUB_MODE_PRIMARY;
        if (secondaryEmbeddedTrack != null) refreshEmbeddedSecondaryCue();
        if (adaptivePlayer != null && externalCues.isEmpty()) {
            // In case primary is an ExoPlayer HLS subtitle track
            boolean primaryOff = !primaryRendererSelected;
            adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters()
                    .buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, mode == SUB_MODE_SECONDARY || primaryOff)
                    .build());
        }
        applyAllSubtitleStyles();
        updateExternalSubtitleNow();
        if (externalSubtitlesEnabled || secondarySubtitlesEnabled) {
            progressHandler.removeCallbacks(subtitleTicker);
            progressHandler.post(subtitleTicker);
        }
        invalidateSubtitleHub();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_NATIVE_AUDIO) {
            setResult(resultCode, data);
            super.finish();
            return;
        }
        if (subtitleFontPicker.onActivityResult(requestCode, resultCode, data)) return;
        if (resultCode != Activity.RESULT_OK || data == null) return;
        if (requestCode != REQ_SUBSOURCE && requestCode != REQ_ONLINE_SUB
                && requestCode != REQ_LOCAL_SUB && requestCode != REQ_LOCAL_SECONDARY_SUB) {
            return;
        }
        boolean isSecondary = requestCode == REQ_LOCAL_SECONDARY_SUB
                || data.getBooleanExtra("secondary_subtitle", false);
        String cachedPath = data.getStringExtra(CinemaSubtitleCodec.EXTRA_CACHED_SUB_PATH);
        Uri targetUri = null;
        if (cachedPath != null && !cachedPath.isBlank()) {
            File f = new File(cachedPath);
            if (f.isFile() && f.length() > 0) targetUri = Uri.fromFile(f);
        }
        if (targetUri == null) targetUri = data.getData();
        if (targetUri == null) return;
        if (!isSecondary) {
            setPrimarySubtitleEnabled(true);
            if ((requestCode == REQ_SUBSOURCE || requestCode == REQ_ONLINE_SUB) && data.getData() != null) {
                appliedPrimaryChoice = "file:" + data.getData();
                CinemaTrackChoices.saveSubtitle(this, getIntent().getData(), false, appliedPrimaryChoice);
            }
        }
        boolean persistBinding = (requestCode == REQ_LOCAL_SUB) && !isSecondary;
        loadSelectedSubtitle(targetUri, isSecondary, persistBinding, isSecondary,
                data.getData() != null ? data.getData() : targetUri);
    }

    private void loadSelectedSubtitle(Uri subUri, boolean isSecondary, boolean persistForVideo) {
        loadSelectedSubtitle(subUri, isSecondary, persistForVideo, isSecondary);
    }

    private void loadSelectedSubtitle(Uri subUri, boolean isSecondary, boolean persistForVideo, boolean rememberSecondary) {
        loadSelectedSubtitle(subUri, isSecondary, persistForVideo, rememberSecondary, subUri);
    }

    private void loadSelectedSubtitle(Uri subUri, boolean isSecondary, boolean persistForVideo,
                                      boolean rememberSecondary, Uri origin) {
        if (subUri == null) return;
        final int primaryRevision = isSecondary ? subtitleRevision : ++subtitleRevision;
        final int secondaryRevision = isSecondary ? ++secondaryLoadRevision : secondaryLoadRevision;
        final Uri videoUri = getIntent() != null ? getIntent().getData() : null;
        subtitleIo.execute(() -> {
            try {
                // 1. Always copy/decode into a local temp file inside cacheDir FIRST so SMB high-bitrate never stalls
                CinemaSubtitleCodec.DecodedSubtitle decoded = CinemaSubtitleCodec.cacheFromUri(this, subUri);
                Uri savedUri = subUri;
                if (persistForVideo && videoUri != null && primarySelectionCurrent(primaryRevision)
                        && !parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) {
                    try (SubtitleStorage storage = new SubtitleStorage(this)) {
                        String leaf = subUri.getLastPathSegment() != null ? subUri.getLastPathSegment() : ("subtitle." + decoded.ext());
                        savedUri = storage.savePicked(videoUri, new SubtitleStorage.Entry(leaf, decoded.utf8Bytes()),
                                UnifiedSubtitleConfig.primaryLanguage(this), "Movie Source",
                                () -> primarySelectionCurrent(primaryRevision)).uri();
                    } catch (Exception ignored) {}
                }
                if (isSecondary && rememberSecondary && SubtitleStorage.isSmb(videoUri)
                        && !parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) {
                    savedUri = SubtitleStorage.retainSecondary(this, videoUri, decoded,
                            UnifiedSubtitleConfig.secondaryLanguage(this), true,
                            () -> secondaryRevision == secondaryLoadRevision && !isDestroyed() && !isFinishing());
                }
                Uri persisted = savedUri;
                // 2. Immediately bind local cacheDir subtitle to Media3 subtitle layer on UI thread
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()
                            && (isSecondary ? secondaryRevision == secondaryLoadRevision : primaryRevision == subtitleRevision)) {
                        if (isSecondary && rememberSecondary
                                && !parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) {
                            appliedSecondaryChoice = "file:" + (SubtitleStorage.isSmb(videoUri) ? persisted : origin);
                            CinemaTrackChoices.saveSecondary(this, videoUri, appliedSecondaryChoice);
                        }
                        if (!isSecondary && persistForVideo) {
                            appliedPrimaryChoice = "file:" + persisted;
                            appliedPrimarySelection = UnifiedSubtitleConfig.primarySelection(this, effectiveSubtitleMode());
                            CinemaTrackChoices.saveSubtitle(this, videoUri, false, appliedPrimaryChoice);
                        }
                        bindCachedSubtitleToMedia3(decoded, isSecondary, origin, "", "");
                    }
                });
            } catch (Exception error) {
                android.util.Log.w("CinemaHls", "Could not cache and bind selected subtitle", error);
                runOnUiThread(() -> {
                    if ((persistForVideo || rememberSecondary) && !isFinishing() && !isDestroyed()) {
                        Toast.makeText(this, CinemaUi.label(this,
                                "تعذّر قراءة ملف الترجمة المحدد", "Could not load selected subtitle"),
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void bindCachedSubtitleToMedia3(CinemaSubtitleCodec.DecodedSubtitle decoded, boolean isSecondary,
                                           Uri origin, String name, String language) {
        if (decoded == null || decoded.utf8Bytes() == null || decoded.utf8Bytes().length == 0) return;
        if (!isSecondary) {
            activeCachedSubtitleFile = decoded.cachedFile();
        }
        String path = origin != null ? origin.toString()
                : decoded.cachedFile() == null ? "" : decoded.cachedFile().getAbsolutePath();
        setSubtitle(decoded.ext(), decoded.utf8Bytes(), isSecondary, path, name, language);
    }

    void applyRemoteDecodedSubtitle(CinemaSubtitleCodec.DecodedSubtitle decoded, boolean secondary, Uri origin) {
        bindCachedSubtitleToMedia3(decoded, secondary, origin,
                getString(com.archos.mediacenter.video.R.string.cinema_sub_loc_from_phone), "");
    }

    private com.archos.mediacenter.video.browser.adapters.object.Video queryIndexedVideo(long videoId) {
        return SubtitleSources.indexedVideo(this, videoId);
    }

    private record MovieSourceSubtitle(CinemaSubtitleCodec.DecodedSubtitle decoded, Uri origin) {}

    private MovieSourceSubtitle findMovieSourceSubtitle(Uri videoUri, String language) {
        try {
            Uri found = SubtitleStorage.findPreferredBesideVideo(videoUri, language,
                    getIntent().getIntExtra("season", -1), getIntent().getIntExtra("episode", -1));
            if (found != null) {
                var decoded = CinemaSubtitleCodec.cacheFromUri(this, found);
                if (!parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) {
                    return new MovieSourceSubtitle(decoded, found);
                }
            }
        } catch (Exception unavailable) {
            android.util.Log.d("CinemaHls", "Could not read a preferred subtitle beside the video", unavailable);
        }
        return null;
    }

    private boolean selectPreferredEmbeddedSubtitleTrack(String language) {
        var tracks = getSubtitleTracksJson();
        for (int i = 0; i < tracks.length(); i++) {
            var track = tracks.optJSONObject(i);
            if (track == null) continue;
            String canon = CinemaSubtitleLabels.resolveEmbeddedLanguageCanonical(
                    track.optString("language", ""), track.optString("label", ""));
            if (language.equals(canon) && applyEmbeddedSubtitleTrack(track.optInt("index", i))) return true;
        }
        return false;
    }

    private boolean hasLaunchPrimarySubtitle() {
        String url = getIntent().getStringExtra("subtitle_url");
        return url != null && !url.isBlank() && !CinemaSubtitleText.isStoryboardTrackHint(url)
                && (isLiveChannelPlayback() || getIntent().getBooleanExtra("suppress_auto_subtitles", false))
                && effectiveSubtitleMode() != UnifiedSubtitleConfig.SUB_MODE_OFF
                && !CinemaTrackChoices.hasManualPrimary(this, getIntent().getData());
    }

    private void applyConfiguredSubtitleModeOrAuto(boolean explicitUserTrigger) {
        if (isLiveChannelPlayback() || isFinishing() || isDestroyed()) return;
        Uri media = getIntent().getData();
        String choice = CinemaTrackChoices.primaryChoice(this, media);
        var selection = UnifiedSubtitleConfig.primarySelection(this, effectiveSubtitleMode());
        if (!explicitUserTrigger && choice.equals(appliedPrimaryChoice)
                && selection.equals(appliedPrimarySelection)) return;
        appliedPrimaryChoice = choice;
        appliedPrimarySelection = selection;
        if (choice.startsWith("file:")) {
            clearPrimarySubtitles();
            loadSelectedSubtitle(CinemaTrackChoices.subtitleFile(choice), false, false);
            return;
        }
        int ordinal = CinemaTrackChoices.embeddedOrdinal(this, media, choice);
        if (ordinal >= 0) {
            clearPrimarySubtitles();
            applyEmbeddedSubtitleTrack(ordinal);
            return;
        }
        if (!explicitUserTrigger && selection.mode() != UnifiedSubtitleConfig.SUB_MODE_OFF
                && getIntent().getBooleanExtra("suppress_auto_subtitles", false)) return;
        clearPrimarySubtitles();
        if (selection.mode() == UnifiedSubtitleConfig.SUB_MODE_OFF) {
            clearSecondaryTrack();
            return;
        }
        Uri saved = SubtitleStorage.localSmbSubtitle(this, media, selection.language());
        if (saved != null && (selection.sources().contains(UnifiedSubtitleConfig.PRIO_SOURCE)
                || selection.sources().contains(UnifiedSubtitleConfig.PRIO_ONLINE))) {
            loadSelectedSubtitle(saved, false, false);
            return;
        }
        runAutoPriorityPipeline(selection, 0, subtitleRevision);
    }

    private int effectiveSubtitleMode() {
        return CinemaTrackChoices.primaryMode(this, getIntent().getData());
    }

    private boolean primarySelectionCurrent(int revision) {
        return !isDestroyed() && !isFinishing() && revision == subtitleRevision;
    }

    private void runAutoPriorityPipeline(UnifiedSubtitleConfig.PrimarySelection selection, int index, int revision) {
        if (!primarySelectionCurrent(revision)) return;
        var sources = selection.sources();
        for (int i = index; i < sources.size(); i++) {
            int next = i + 1;
            switch (sources.get(i)) {
                case UnifiedSubtitleConfig.PRIO_EMBEDDED -> {
                    if (selectPreferredEmbeddedSubtitleTrack(selection.language())) return;
                }
                case UnifiedSubtitleConfig.PRIO_SOURCE -> {
                    Uri media = getIntent().getData();
                    subtitleIo.execute(() -> {
                        var found = findMovieSourceSubtitle(media, selection.language());
                        runOnUiThread(() -> {
                            if (!primarySelectionCurrent(revision)) return;
                            if (found != null) bindCachedSubtitleToMedia3(found.decoded(), false,
                                    found.origin(), "", selection.language());
                            else runAutoPriorityPipeline(selection, next, revision);
                        });
                    });
                    return;
                }
                case UnifiedSubtitleConfig.PRIO_ONLINE -> {
                    subtitleIo.execute(() -> {
                        boolean matched = fetchBestOnlineSubtitleIntoCacheSync(revision, false, selection.language());
                        runOnUiThread(() -> {
                            if (!matched && primarySelectionCurrent(revision)) {
                                runAutoPriorityPipeline(selection, next, revision);
                            }
                        });
                    });
                    return;
                }
            }
        }
    }

    private void fetchSecondaryOnlineSubtitleAsync(int revision) {
        fetchSecondaryOnlineSubtitleAsync(revision, null);
    }

    private void fetchSecondaryOnlineSubtitleAsync(int revision, Runnable onMiss) {
        if (!dualSubtitlesAllowed() || pendingSecondaryOnlineLoad == secondaryLoadRevision) return;
        int load = secondaryLoadRevision;
        pendingSecondaryOnlineLoad = load;
        subtitleIo.execute(() -> {
            if (load != secondaryLoadRevision) return;
            boolean found = fetchBestOnlineSubtitleIntoCacheSync(revision, true, UnifiedSubtitleConfig.primaryLanguage(this));
            runOnUiThread(() -> {
                if (pendingSecondaryOnlineLoad == load) pendingSecondaryOnlineLoad = -1;
                if (found || load != secondaryLoadRevision || isFinishing() || isDestroyed()) return;
                if (onMiss != null) onMiss.run();
            });
        });
    }

    /**
     * Cleans the movie filename/title, resolves metadata (MediaDB/TMDb/IMDb/Cinemeta), searches both
     * Stremio subtitle add-ons (if applicable) and UnifiedSubtitleEngine sources, writes the best match
     * into local cacheDir FIRST, and immediately binds it to Media3 on the UI thread.
     */
    private boolean fetchBestOnlineSubtitleIntoCacheSync(int revision, boolean secondary, String primaryCanon) {
        int secondaryRevision = secondaryLoadRevision;
        if (isDestroyed() || isFinishing() || (!secondary && revision != subtitleRevision)) return false;
        Intent intent = getIntent();
        if (intent == null) return false;
        Uri targetVideoUri = intent.getData();
        String targetCanon = secondary
                ? CinemaLanguagePreferences.secondarySubtitleLanguage(this)
                : primaryCanon;
        if (targetCanon == null || targetCanon.isBlank()) return false;
        if (secondary && targetCanon.equalsIgnoreCase(primaryCanon)) return false;
        if (secondary && SubtitleStorage.isSmb(targetVideoUri)) {
            Uri saved = SubtitleStorage.secondaryBinding(this, targetVideoUri, targetCanon);
            if (saved != null) try {
                var decoded = CinemaSubtitleCodec.cacheFromUri(this, saved);
                if (!parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) {
                    runOnUiThread(() -> {
                        if (!isDestroyed() && !isFinishing() && secondaryRevision == secondaryLoadRevision && dualSubtitlesAllowed()) {
                            bindCachedSubtitleToMedia3(decoded, true, saved, "", targetCanon);
                        }
                    });
                    return true;
                }
            } catch (Exception unavailable) {
                // A moved sidecar can be downloaded again.
            }
        }
        String targetIso = CinemaLanguagePreferences.toIso2(targetCanon);
        if (targetIso.isEmpty()) targetIso = "ar";

        long videoId = intent.getLongExtra("cinema_filter_video_id", -1L);
        String rawTitle = intent.getStringExtra("title");
        String englishTitle = intent.getStringExtra("english_title");
        String altDbTitle = null;
        String heading = intent.getStringExtra("addon_heading");
        String imdb = intent.getStringExtra("imdb_id");
        long tmdbId = intent.getLongExtra("tmdb_id", 0L);
        int releaseYear = intent.getIntExtra("release_year", -1);
        int season = intent.getIntExtra("season", 0);
        int episode = intent.getIntExtra("episode", 0);
        String mediaType = intent.getStringExtra("media_type");
        String addonItemId = intent.getStringExtra("addon_item_id");
        String addonBaseUrl = intent.getStringExtra("addon_base_url");
        String videoFilename = intent.getStringExtra("video_filename");
        long videoSize = intent.getLongExtra("video_size", 0L);
        String videoHash = intent.getStringExtra("video_hash");
        boolean hasIndexed = false;

        if (videoId > 0) {
            var indexed = queryIndexedVideo(videoId);
            if (indexed != null) {
                var seed = SubtitleSources.resolveSeed(getApplicationContext(), indexed,
                        heading, englishTitle, imdb, tmdbId, releaseYear);
                rawTitle = seed.primaryPosterTitle();
                englishTitle = seed.englishTitleHint();
                altDbTitle = seed.alternateDbTitle();
                if (!seed.imdbId().isEmpty()) imdb = seed.imdbId();
                if (seed.tmdbId() > 0L) tmdbId = seed.tmdbId();
                if (seed.year() > 0) releaseYear = seed.year();
                if (seed.isSeries() && season <= 0) season = seed.season();
                if (seed.isSeries() && episode <= 0) episode = seed.episode();
                hasIndexed = seed.hasIndexedRecord();
                if ((videoFilename == null || videoFilename.isBlank()) && indexed.getFileNameWithExtension() != null) {
                    videoFilename = indexed.getFileNameWithExtension();
                }
                if (videoSize <= 0L && indexed.getSize() > 0L) videoSize = indexed.getSize();
            }
        }
        String fileLeaf = (videoFilename != null && !videoFilename.isBlank()) ? videoFilename
                : ((targetVideoUri != null && targetVideoUri.getLastPathSegment() != null)
                        ? targetVideoUri.getLastPathSegment() : (rawTitle != null ? rawTitle : ""));
        if (!hasIndexed && heading != null && !heading.isBlank()) {
            rawTitle = heading;
        } else if (!hasIndexed && (rawTitle == null || rawTitle.isBlank()
                || ((season > 0 || episode > 0) && (englishTitle == null || englishTitle.isBlank())))) {
            String cleanedFileTitle = com.meedx.providers.UnifiedSubtitleEngine.cleanRawTitle(fileLeaf);
            if (!cleanedFileTitle.isBlank()) rawTitle = cleanedFileTitle;
        }

        if (episode <= 0) {
            String episodePath = targetVideoUri != null && targetVideoUri.getPath() != null
                    ? targetVideoUri.getPath() : fileLeaf;
            var numbered = com.meedx.providers.SubtitleMatch.episodeNumber(episodePath, season > 0 ? season : -1);
            if (numbered != null && numbered.season() >= 0) {
                season = numbered.season();
                episode = numbered.episode();
            }
        }
        boolean isSeries = "episode".equalsIgnoreCase(mediaType) || "series".equalsIgnoreCase(mediaType)
                || season > 0 || episode > 0;
        var rq = com.meedx.providers.UnifiedSubtitleEngine.resolveQuery(
                getApplicationContext(), rawTitle, englishTitle, altDbTitle,
                imdb, tmdbId, releaseYear, isSeries, season, episode, hasIndexed);
        String resolvedImdb = (rq.imdbId != null && rq.imdbId.matches("tt[0-9]+")) ? rq.imdbId
                : ((imdb != null && imdb.matches("tt[0-9]+")) ? imdb : "");

        // 1. Check inline Stremio / add-on subtitle URLs first if present
        java.util.LinkedHashSet<String> directUrls = new java.util.LinkedHashSet<>();
        if (!secondary) {
            var inlineSubUrls = intent.getStringArrayListExtra("stream_subtitle_urls");
            var inlineSubLangs = intent.getStringArrayListExtra("stream_subtitle_langs");
            if (inlineSubUrls != null) {
                for (int i = 0; i < inlineSubUrls.size(); i++) {
                    String u = inlineSubUrls.get(i);
                    String l = (inlineSubLangs != null && i < inlineSubLangs.size()) ? inlineSubLangs.get(i) : "";
                    if (u != null && !u.isBlank()
                            && targetCanon.equals(com.meedx.providers.UnifiedSubtitleConfig.canonicalLangName(l))) {
                        directUrls.add(u);
                    }
                }
            }
            if (directUrls.isEmpty() && addonBaseUrl != null && !addonBaseUrl.isBlank()
                    && addonItemId != null && !addonItemId.isBlank()) {
                for (var sub : com.meedx.providers.StremioAddons.fetchAddonSubtitles(
                        addonBaseUrl, mediaType, addonItemId, fileLeaf, videoSize, videoHash)) {
                    if (targetCanon.equals(com.meedx.providers.UnifiedSubtitleConfig.canonicalLangName(sub.lang()))) {
                        directUrls.add(sub.url());
                    }
                }
            }
        }
        String subLookupId = !resolvedImdb.isEmpty() ? resolvedImdb
                : (addonItemId != null && addonItemId.startsWith("kitsu:") ? addonItemId : "");
        if (intent.getBooleanExtra("addon_subtitles", false) && !subLookupId.isEmpty()) {
            directUrls.addAll(com.meedx.providers.StremioAddons.subtitleUrls(
                    getApplicationContext(), subLookupId, Math.max(0, rq.season), Math.max(0, rq.episode),
                    targetIso, fileLeaf, videoSize, videoHash));
        }
        for (String url : directUrls) {
            if (isDestroyed() || isFinishing() || (secondary ? secondaryRevision != secondaryLoadRevision : revision != subtitleRevision)) return false;
            if (com.archos.mediacenter.video.player.CinemaSubtitleText.isStoryboardTrackHint(url)) continue;
            try {
                if (!secondary && targetVideoUri != null) {
                    String leaf = Uri.parse(url).getLastPathSegment();
                    var candidate = new com.meedx.providers.UnifiedSubtitleEngine.Candidate(
                            "", "Stremio", targetCanon, leaf, "SRT", url, "", "plain", "", 0, null);
                    var files = com.meedx.providers.UnifiedSubtitleEngine.downloadPack(getApplicationContext(), candidate);
                    var selected = SubtitleStorage.bestEpisodeFile(files, fileLeaf, candidate.releaseName, rq.season, rq.episode);
                    if (selected == null) continue;
                    try (SubtitleStorage storage = new SubtitleStorage(this)) {
                        var download = storage.installDownload(targetVideoUri, selected, files, candidate.releaseName,
                                targetCanon, candidate.sourceBadge, rq.season, rq.episode, false,
                                () -> primarySelectionCurrent(revision));
                        return applyAutomaticPrimaryDownload(targetCanon, revision, download);
                    }
                }
                var decoded = CinemaSubtitleCodec.downloadUnpackAndCache(this, url);
                if (parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) continue;
                Uri origin = secondary && SubtitleStorage.isSmb(targetVideoUri)
                        ? SubtitleStorage.retainSecondary(this, targetVideoUri, decoded, targetCanon, false,
                                () -> secondaryRevision == secondaryLoadRevision && !isDestroyed() && !isFinishing())
                        : Uri.parse(url);
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing() && (secondary ? secondaryRevision == secondaryLoadRevision && dualSubtitlesAllowed() : revision == subtitleRevision)) {
                        bindCachedSubtitleToMedia3(decoded, secondary, origin, "", targetCanon);
                    }
                });
                return true;
            } catch (Exception ignored) {}
        }

        // 2. Unified Multi-Source Subtitle Engine search (works for all SMB 50+ GB movies, local files & streams)
        try {
            var videoParams = new com.meedx.providers.UnifiedSubtitleEngine.VideoParams(
                    fileLeaf, Math.max(0L, videoSize), videoHash == null ? "" : videoHash,
                    addonItemId == null ? "" : addonItemId);
            if (!secondary && targetVideoUri != null) {
                var match = CinemaAutoSubtitleFetcher.downloadBest(this, targetVideoUri, rq, videoParams, targetCanon, false,
                        () -> primarySelectionCurrent(revision));
                return match != null && applyAutomaticPrimaryDownload(targetCanon, revision, match.download());
            }
            var sources = UnifiedSubtitleConfig.selectedSearchSources(getApplicationContext());
            var candidates = com.meedx.providers.UnifiedSubtitleEngine.search(
                    getApplicationContext(), rq, java.util.List.of(targetCanon), sources, videoParams);
            for (int cIdx = 0; cIdx < Math.min(3, candidates.size()); cIdx++) {
                if (isDestroyed() || isFinishing() || (secondary ? secondaryRevision != secondaryLoadRevision : revision != subtitleRevision)) return false;
                var cand = candidates.get(cIdx);
                try {
                    var dlFiles = com.meedx.providers.UnifiedSubtitleEngine.download(
                            getApplicationContext(), cand, rq.season, rq.episode);
                    if (dlFiles.isEmpty()) continue;
                    var chosen = dlFiles.get(0);
                    // Save into local cacheDir FIRST!
                    var decoded = CinemaSubtitleCodec.decodeAndCache(
                            getApplicationContext(), chosen.utf8Bytes, chosen.name);
                    if (parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) continue;
                    Uri origin = secondary && SubtitleStorage.isSmb(targetVideoUri)
                            ? SubtitleStorage.retainSecondary(this, targetVideoUri, decoded, targetCanon, false,
                                    () -> secondaryRevision == secondaryLoadRevision && !isDestroyed() && !isFinishing())
                            : null;
                    runOnUiThread(() -> {
                        if (!isDestroyed() && !isFinishing() && (secondary ? secondaryRevision == secondaryLoadRevision && dualSubtitlesAllowed() : revision == subtitleRevision)) {
                            bindCachedSubtitleToMedia3(decoded, secondary, origin, chosen.name, targetCanon);
                        }
                    });
                    return true;
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return false;
    }

    private boolean applyAutomaticPrimaryDownload(String language, int revision,
                                                   SubtitleStorage.Download download) {
        var decoded = download.decoded();
        if (parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) return false;
        runOnUiThread(() -> {
            if (!primarySelectionCurrent(revision)) return;
            bindCachedSubtitleToMedia3(decoded, false,
                    download.current() == null ? null : download.current().uri(), "", language);
        });
        return true;
    }

    private void loadRemoteSubtitleAsync(String subtitleUrl, boolean isSecondary) {
        if (subtitleUrl == null || subtitleUrl.isBlank()) return;
        int revision = isSecondary ? secondaryLoadRevision : subtitleRevision;
        subtitleIo.execute(() -> {
            try {
                var decoded = CinemaSubtitleCodec.downloadUnpackAndCache(this, subtitleUrl);
                runOnUiThread(() -> {
                    boolean current = isSecondary ? revision == secondaryLoadRevision : revision == subtitleRevision;
                    if (current && !isDestroyed() && !isFinishing()) {
                        bindCachedSubtitleToMedia3(decoded, isSecondary, Uri.parse(subtitleUrl), "", "");
                    }
                });
            } catch (Exception e) {
                android.util.Log.w("CinemaHls", "Could not load remote subtitle", e);
            }
        });
    }

    int getManualRotationDegrees() {
        return manualRotationDegrees;
    }

    int getCurrentSpeedPercent() {
        return currentSpeedPercent;
    }

    void setManualRotation(int degrees) {
        int norm = normalizeRotationDegrees(degrees);
        manualRotationDegrees = (norm == 90 || norm == 180 || norm == 270) ? norm : 0;
        refreshOsdLabels();
        if (manualRotationDegrees != 0) ensureTexturePresentation();
        updateAdaptivePresentation();
    }

    private static boolean needsTexturePresentation(int width, int height, int rotation) {
        return rotation != 0 || width > 0 && height > width;
    }

    private TextureView newVideoTexture() {
        var texture = new TextureView(this);
        texture.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                applyTextureViewTransform(texture, lastUnappliedRotation, lastEffectiveWidth, lastEffectiveHeight);
            }
        });
        return texture;
    }

    private void ensureTexturePresentation() {
        if (!(adaptiveSurface instanceof SurfaceView surface) || aspectContainer == null) return;
        var texture = newVideoTexture();
        adaptiveSurface = texture;
        if (adaptivePlayer != null && !playbackSuspended) {
            adaptivePlayer.clearVideoSurfaceView(surface);
            adaptivePlayer.setVideoTextureView(texture);
        }
        aspectContainer.removeView(surface);
        aspectContainer.addView(texture, 0, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        texture.setKeepScreenOn(getWindow().getDecorView().getKeepScreenOn());
    }

    private void updateAdaptivePresentation() {
        int w = rawVideoWidth > 0 ? rawVideoWidth : (intentVideoWidth > 0 ? intentVideoWidth : 1920);
        int h = rawVideoHeight > 0 ? rawVideoHeight : (intentVideoHeight > 0 ? intentVideoHeight : 1080);
        float par = rawVideoPixelRatio > 0f ? rawVideoPixelRatio : 1.0f;
        int containerRot = rawVideoRotation != 0 ? rawVideoRotation : intentVideoRotation;

        float baseW;
        float baseH;
        if (rawUnappliedRotation == 90 || rawUnappliedRotation == 270) {
            baseW = h;
            baseH = w * par;
        } else if ((containerRot == 90 || containerRot == 270) && w > h) {
            // Buffer dimensions stayed landscape while MediaCodec/SurfaceFlinger rotates output to portrait.
            baseW = h;
            baseH = w * par;
        } else {
            baseW = w * par;
            baseH = h;
        }

        float dispW = (manualRotationDegrees == 90 || manualRotationDegrees == 270) ? baseH : baseW;
        float dispH = (manualRotationDegrees == 90 || manualRotationDegrees == 270) ? baseW : baseH;
        if (dispW <= 0f || dispH <= 0f) return;

        int transformRot = normalizeRotationDegrees(rawUnappliedRotation + manualRotationDegrees);
        lastUnappliedRotation = transformRot;
        lastEffectiveWidth = dispW;
        lastEffectiveHeight = dispH;
        applyVideoSurfacePresentation(dispW / dispH, transformRot, dispW, dispH);
    }
    private static int normalizeRotationDegrees(int degrees) {
        int normalized = degrees % 360;
        return normalized < 0 ? normalized + 360 : normalized;
    }

    private float computeDisplayAspectRatio(int width, int height, int rawRotation, float rawPixelRatio) {
        if (width <= 0 || height <= 0) return 0f;
        int rotation = normalizeRotationDegrees(rawRotation);
        float pixelRatio = rawPixelRatio > 0f ? rawPixelRatio : 1.0f;
        float parWidth = width * pixelRatio;
        float effectiveWidth = (rotation == 90 || rotation == 270) ? height : parWidth;
        float effectiveHeight = (rotation == 90 || rotation == 270) ? parWidth : height;
        if (effectiveHeight <= 0f) return 0f;
        lastUnappliedRotation = rotation;
        lastEffectiveWidth = effectiveWidth;
        lastEffectiveHeight = effectiveHeight;
        return effectiveWidth / effectiveHeight;
    }

    private void applyVideoSurfacePresentation(float aspectRatio, int rotation, float effectiveWidth, float effectiveHeight) {
        if (aspectContainer != null) {
            aspectContainer.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
            if (aspectRatio > 0f && Float.isFinite(aspectRatio)) {
                aspectContainer.setAspectRatio(aspectRatio);
            }
        }
        if (adaptiveSurface instanceof TextureView textureView) {
            applyTextureViewTransform(textureView, rotation, effectiveWidth, effectiveHeight);
        } else if (adaptiveSurface instanceof SurfaceView surfaceView) {
            // MediaCodec + SurfaceFlinger handle buffer rotation on SurfaceView natively;
            // keep View rotation at 0 so the SurfaceView bounds match RESIZE_MODE_FIT cleanly.
            if (surfaceView.getRotation() != 0f) surfaceView.setRotation(0f);
        }
    }

    private void applyTextureViewTransform(TextureView textureView, int rotation, float effectiveWidth, float effectiveHeight) {
        if (textureView == null || effectiveWidth <= 0f || effectiveHeight <= 0f) return;
        int vw = textureView.getWidth();
        int vh = textureView.getHeight();
        if (vw <= 0 || vh <= 0) return;
        int normRot = normalizeRotationDegrees(rotation);
        float cx = vw * 0.5f;
        float cy = vh * 0.5f;
        float targetAspect = effectiveWidth / effectiveHeight;
        float viewAspect = (float) vw / (float) vh;
        float targetW = viewAspect > targetAspect ? (vh * targetAspect) : vw;
        float targetH = viewAspect > targetAspect ? vh : (vw / targetAspect);
        Matrix matrix = new Matrix();
        if (normRot != 0) {
            matrix.postRotate(normRot, cx, cy);
        }
        float rotatedBaseW = (normRot == 90 || normRot == 270) ? vh : vw;
        float rotatedBaseH = (normRot == 90 || normRot == 270) ? vw : vh;
        float scaleX = rotatedBaseW > 0f ? (targetW / rotatedBaseW) : 1.0f;
        float scaleY = rotatedBaseH > 0f ? (targetH / rotatedBaseH) : 1.0f;
        matrix.postScale(scaleX, scaleY, cx, cy);
        textureView.setTransform(matrix);
    }

    private void attachExternalSubtitleOverlay(FrameLayout root) {
        int maxSubW = Math.max(CinemaUi.dp(this, 260),
                getResources().getDisplayMetrics().widthPixels - CinemaUi.dp(this, 48));
        boolean hdr = isHdrVideoActive();
        externalSubtitleView = new com.archos.mediacenter.video.player.SubtitleTextView(this);
        externalSubtitleView.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        externalSubtitleView.setMaxWidth(maxSubW);
        externalSubtitleView.applyUnifiedAppearance(currentSubtitleAppearance, hdr);
        externalSubtitleView.setVisibility(View.GONE);

        secondarySubtitleView = new com.archos.mediacenter.video.player.SubtitleTextView(this);
        secondarySubtitleView.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        secondarySubtitleView.setMaxWidth(maxSubW);
        secondarySubtitleView.applyUnifiedAppearance(UnifiedSubtitleConfig.appearance(this, true), hdr);
        secondarySubtitleView.setVisibility(View.GONE);

        root.addView(externalSubtitleView, new FrameLayout.LayoutParams(-2, -2));
        root.addView(secondarySubtitleView, new FrameLayout.LayoutParams(-2, -2));
        updateCaptionAnchors();
        var placement = new CinemaMedia3CaptionPlacement();
        var controls = new CinemaToolbarPlacement(root);
        root.getViewTreeObserver().addOnPreDrawListener(() -> {
            View primary = externalSubtitlesEnabled ? externalSubtitleView
                    : exoSubtitles != null ? exoSubtitles : videoViewSubtitles;
            boolean subtitleHubOpen = isSubtitleHubOpen();
            int reserved = subtitleHubOpen
                    ? controls.bottomInset(null, null, true)
                    : controls.bottomInset(osdBar, pauseHud == null ? null : pauseHud.timeline(), false);
            placement.update(root, primary, secondarySubtitleView,
                    primarySubtitleEnabled && hasSecondaryTrack() && dualSubtitlesAllowed(), dualSubtitlePosition,
                    subtitleMarginPx(), secondarySubtitleMarginPx(), reserved);
            if (exoBitmapSubtitles != null && exoBitmapSubtitles.isShown()) {
                // Media3 bitmap cues are anchored at the bottom of this padded viewport.
                exoBitmapSubtitles.setTranslationY(-Math.max(0, reserved - exoBitmapSubtitles.getPaddingBottom()));
            }
            return true;
        });
    }

    private void updateCaptionAnchors() {
        if (externalSubtitleView != null && externalSubtitleView.getParent() != null)
            setCaptionAnchor(externalSubtitleView, subtitleMarginPx());
        if (secondarySubtitleView != null && secondarySubtitleView.getParent() != null)
            setCaptionAnchor(secondarySubtitleView, secondarySubtitleMarginPx());
    }

    private void setCaptionAnchor(View stack, int margin) {
        var lp = (FrameLayout.LayoutParams) stack.getLayoutParams();
        int gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        if (lp.gravity == gravity && lp.bottomMargin == margin) return;
        lp.gravity = gravity;
        lp.topMargin = 0;
        lp.bottomMargin = margin;
        stack.setLayoutParams(lp);
    }

    boolean matchesCastId(String castId) {
        return currentCastId == null || currentCastId.isEmpty() || currentCastId.equals(castId);
    }

    void clearSubtitlesFromRemote() {
        clearSubtitles();
    }

    private androidx.media3.common.MediaItem buildAdaptiveMediaItem(String subtitleUriString) {
        var item = new androidx.media3.common.MediaItem.Builder().setUri(libraryPlaybackUri != null ? libraryPlaybackUri : localTorrent == null ? getIntent().getData() : localTorrent.playbackUri());
        if ("dash".equals(currentFormat)) item.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_MPD);
        if ("hls".equals(currentFormat)) item.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8);
        if (subtitleUriString != null && !subtitleUriString.isEmpty()) {
            String explicitMime = getIntent().getStringExtra("subtitle_mime");
            String explicitLang = getIntent().getStringExtra("subtitle_language");
            String lowerSub = subtitleUriString.toLowerCase(java.util.Locale.ROOT);
            String subMime;
            if (explicitMime != null && !explicitMime.isBlank()) {
                String m = explicitMime.split(";")[0].trim().toLowerCase(java.util.Locale.ROOT);
                subMime = switch (m) {
                    case "application/x-subrip", "text/srt" -> androidx.media3.common.MimeTypes.APPLICATION_SUBRIP;
                    case "text/x-ssa", "text/x-ass" -> androidx.media3.common.MimeTypes.TEXT_SSA;
                    case "application/vnd.apple.mpegurl", "application/x-mpegurl" -> androidx.media3.common.MimeTypes.APPLICATION_M3U8;
                    default -> m;
                };
            } else {
                subMime = lowerSub.contains(".srt") ? androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
                        : (lowerSub.contains(".ass") || lowerSub.contains(".ssa")) ? androidx.media3.common.MimeTypes.TEXT_SSA
                        : androidx.media3.common.MimeTypes.TEXT_VTT;
            }
            String subLang = (explicitLang != null && !explicitLang.isBlank()) ? explicitLang.trim() : "ar";
            var subCfg = new androidx.media3.common.MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitleUriString))
                    .setId(CinemaSubtitleRenderersFactory.SIDE_LOADED_TRACK_ID)
                    .setMimeType(subMime)
                    .setLanguage(subLang)
                    .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
                    .build();
            item.setSubtitleConfigurations(List.of(subCfg));
        }
        return item.build();
    }


    private void initLiveCandidates() {
        liveCandidates.clear();
        activeLiveCandidateIndex = 0;
        liveStreamMode = LIVE_MODE_AUTO;
        if (!isCatalogChannel() || getIntent() == null) return;
        var urls = getIntent().getStringArrayListExtra(FALLBACK_URLS);
        var labels = getIntent().getStringArrayListExtra(FALLBACK_LABELS);
        var formats = getIntent().getStringArrayListExtra(FALLBACK_FORMATS);
        var headersList = getIntent().getParcelableArrayListExtra(FALLBACK_HEADERS);
        if (urls != null && !urls.isEmpty()) {
            for (int i = 0; i < urls.size(); i++) {
                String u = urls.get(i);
                if (u == null || u.isBlank()) continue;
                String lbl = labels != null && i < labels.size() ? labels.get(i) : "";
                String fmt = formats != null && i < formats.size() ? formats.get(i) : "addon";
                Bundle hdr = headersList != null && i < headersList.size() && headersList.get(i) instanceof Bundle b ? b : null;
                liveCandidates.add(new LiveCandidate(u, lbl, fmt, hdr));
            }
        }
        if (liveCandidates.isEmpty() && getIntent().getData() != null) {
            liveCandidates.add(new LiveCandidate(
                    getIntent().getData().toString(),
                    getIntent().getStringExtra("title"),
                    currentFormat == null ? "addon" : currentFormat,
                    getIntent().getBundleExtra(CHANNEL_HEADERS)));
        }
    }

    private androidx.media3.datasource.DefaultHttpDataSource.Factory buildHttpDataSourceFactory(
            String uaOverride, String refererOverride, Bundle extraHeaders, boolean liveChannel) {
        var factory = new androidx.media3.datasource.DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(liveChannel ? 7500 : 8500)
                .setReadTimeoutMs(liveChannel ? 11_000 : 12_500);
        var props = playbackHeaders(uaOverride, refererOverride, extraHeaders);
        factory.setUserAgent(props.remove("User-Agent"));
        return factory.setDefaultRequestProperties(props);
    }

    private static java.util.Map<String, String> playbackHeaders(String uaOverride, String refererOverride,
                                                                  Bundle extraHeaders) {
        String ua = uaOverride;
        var props = new java.util.LinkedHashMap<String, String>();
        if (extraHeaders != null) {
            for (String key : extraHeaders.keySet()) {
                String val = extraHeaders.getString(key);
                if (key == null || val == null || key.isBlank() || val.isBlank()) continue;
                if ("user-agent".equalsIgnoreCase(key)) {
                    if (ua == null || ua.isBlank()) ua = val;
                } else {
                    props.put(key, val);
                }
            }
        }
        if (refererOverride != null && !refererOverride.isBlank()
                && props.keySet().stream().noneMatch(k -> "referer".equalsIgnoreCase(k) || "referrer".equalsIgnoreCase(k))) {
            props.put("Referer", refererOverride);
        }
        props.put("User-Agent", ua != null && !ua.isBlank() ? ua : DEFAULT_HTTP_UA);
        return props;
    }

    private androidx.media3.exoplayer.source.MediaSource buildLiveMediaSource(LiveCandidate candidate, int mode) {
        Bundle hdrs = candidate.headers();
        String ua = hdrs != null ? hdrs.getString("User-Agent", getIntent().getStringExtra(CHANNEL_USER_AGENT))
                : getIntent().getStringExtra(CHANNEL_USER_AGENT);
        String ref = hdrs != null ? hdrs.getString("Referer", getIntent().getStringExtra(CHANNEL_REFERER))
                : getIntent().getStringExtra(CHANNEL_REFERER);
        var httpFactory = buildHttpDataSourceFactory(ua, ref, hdrs, true);
        var errorPolicy = new androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(1);
        Uri uri = Uri.parse(candidate.url());
        var itemBuilder = new androidx.media3.common.MediaItem.Builder().setUri(uri);
        if (mode == LIVE_MODE_PROGRESSIVE) {
            return new androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(
                    httpFactory, new androidx.media3.extractor.DefaultExtractorsFactory())
                    .setLoadErrorHandlingPolicy(errorPolicy)
                    .createMediaSource(itemBuilder.build());
        }
        if (mode == LIVE_MODE_HLS) {
            itemBuilder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8);
            return new androidx.media3.exoplayer.hls.HlsMediaSource.Factory(httpFactory)
                    .setAllowChunklessPreparation(true)
                    .setLoadErrorHandlingPolicy(errorPolicy)
                    .createMediaSource(itemBuilder.build());
        }
        String fmt = candidate.format();
        if ("dash".equals(fmt)) itemBuilder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_MPD);
        else if ("hls".equals(fmt)) itemBuilder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8);
        return new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(this)
                .setDataSourceFactory(httpFactory)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(itemBuilder.build());
    }

    private boolean currentLiveCandidateLooksHls() {
        if (activeLiveCandidateIndex < 0 || activeLiveCandidateIndex >= liveCandidates.size()) {
            return "hls".equals(currentFormat);
        }
        var c = liveCandidates.get(activeLiveCandidateIndex);
        if ("hls".equals(c.format())) return true;
        String lower = c.url().toLowerCase(java.util.Locale.ROOT);
        return lower.contains(".m3u8");
    }

    private void switchLiveCandidate(int index, int mode) {
        if (adaptivePlayer == null || index < 0 || index >= liveCandidates.size()) return;
        if (!liveCandidates.get(activeLiveCandidateIndex).url().equals(liveCandidates.get(index).url())) {
            displayModeRequestedForMedia = false;
        }
        activeLiveCandidateIndex = index;
        liveStreamMode = mode;
        adaptiveRetryCount = 0;
        addonFrameRendered = false;
        if (pendingRetryRunnable != null) {
            progressHandler.removeCallbacks(pendingRetryRunnable);
            pendingRetryRunnable = null;
        }
        progressHandler.removeCallbacks(channelWatchdog);
        if (liveChannelStatus != null) {
            liveChannelStatus.setText(R.string.addon_live_connecting);
            liveChannelStatus.setVisibility(View.VISIBLE);
        }
        refreshOsdLabels();
        adaptivePlayer.stop();
        adaptivePlayer.setMediaSource(buildLiveMediaSource(liveCandidates.get(index), mode));
        adaptivePlayer.prepare();
        adaptivePlayer.play();
    }

    private static boolean isFormatMismatchError(androidx.media3.common.PlaybackException error) {
        if (error == null) return false;
        if (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
                || error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED) {
            return true;
        }
        Throwable cause = error.getCause();
        while (cause != null) {
            if (cause instanceof androidx.media3.common.ParserException) return true;
            String msg = cause.getMessage();
            if (msg != null && (msg.contains("#EXTM3U") || msg.contains("UnrecognizedInputFormat"))) return true;
            cause = cause.getCause();
        }
        return false;
    }

    private void startAdaptive(FrameLayout root, String format, String audio) {
        initLiveCandidates();
        aspectContainer = new androidx.media3.ui.AspectRatioFrameLayout(this);
        aspectContainer.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
        root.addView(aspectContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        boolean useTextureView = manualRotationDegrees != 0
                || getIntent().getBooleanExtra("use_texture_view", false)
                || needsTexturePresentation(getIntent().getIntExtra("video_width", 0),
                    getIntent().getIntExtra("video_height", 0), normalizeRotationDegrees(getIntent().getIntExtra("video_rotation", 0)));
        adaptiveSurface = useTextureView ? newVideoTexture() : new SurfaceView(this);
        aspectContainer.addView(adaptiveSurface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        exoBitmapSubtitles = new androidx.media3.ui.SubtitleView(this);
        bitmapCaptionStyle = null;
        exoBitmapSubtitles.setBottomPaddingFraction(0f);
        exoBitmapSubtitles.setPadding(0, 0, 0, bitmapBottomPaddingPx());
        exoBitmapSubtitles.setApplyEmbeddedStyles(false);
        exoBitmapSubtitles.setApplyEmbeddedFontSizes(false);
        exoBitmapSubtitles.setVisibility(View.GONE);
        root.addView(exoBitmapSubtitles, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        exoSubtitles = new com.archos.mediacenter.video.player.SubtitleTextView(this);
        exoSubtitles.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        exoSubtitles.setMaxWidth(Math.max(CinemaUi.dp(this, 260),
                getResources().getDisplayMetrics().widthPixels - CinemaUi.dp(this, 48)));
        exoSubtitles.applyUnifiedAppearance(currentSubtitleAppearance, isHdrVideoActive());
        exoSubtitles.setVisibility(View.GONE);
        var subLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        subLp.bottomMargin = subtitleMarginPx();
        root.addView(exoSubtitles, subLp);
        refreshSubtitleTypefaces();
        attachExternalSubtitleOverlay(root);
        attachOsdBar(root);
        var loading = new PlayerLoadingOverlay(root, isCatalogChannel() ? R.string.addon_live_connecting
                : localTorrent == null ? R.string.player_loading_video : R.string.addon_torrent_prepare);
        if (isCatalogChannel()) liveChannelStatus = loading;
        setContentView(root);
        intentVideoWidth = getIntent().getIntExtra("video_width", 0);
        intentVideoHeight = getIntent().getIntExtra("video_height", 0);
        intentVideoRotation = normalizeRotationDegrees(getIntent().getIntExtra("video_rotation", 0));
        if (intentVideoWidth > 0 && intentVideoHeight > 0) {
            rawVideoWidth = intentVideoWidth;
            rawVideoHeight = intentVideoHeight;
            rawVideoRotation = intentVideoRotation;
            rawUnappliedRotation = 0;
            updateAdaptivePresentation();
        }
        var mediaSourceFactory = new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(this)
                .setLoadErrorHandlingPolicy(new androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(localTorrent == null ? 5 : 1));
        if (localTorrent != null) {
            mediaSourceFactory.setDataSourceFactory(
                    new androidx.media3.datasource.DefaultHttpDataSource.Factory()
                            .setAllowCrossProtocolRedirects(true)
                            .setReadTimeoutMs(65_000));
        } else if (isCatalogChannel()) {
            var factory = buildHttpDataSourceFactory(
                    getIntent().getStringExtra(CHANNEL_USER_AGENT),
                    getIntent().getStringExtra(CHANNEL_REFERER),
                    getIntent().getBundleExtra(CHANNEL_HEADERS),
                    true);
            mediaSourceFactory.setDataSourceFactory(factory).setLoadErrorHandlingPolicy(
                    new androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(1));
        } else {
            var httpFactory = buildHttpDataSourceFactory(
                    getIntent().getStringExtra(CHANNEL_USER_AGENT),
                    getIntent().getStringExtra(CHANNEL_REFERER),
                    getIntent().getBundleExtra(CHANNEL_HEADERS),
                    false);
            mediaSourceFactory.setDataSourceFactory(
                    new androidx.media3.datasource.DefaultDataSource.Factory(this, httpFactory));
        }
        secondaryMediaSourceFactory = mediaSourceFactory;
        String scheme = getIntent().getData() == null ? null : getIntent().getData().getScheme();
        boolean networkFile = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)
                || "smb".equalsIgnoreCase(scheme) || "smbj".equalsIgnoreCase(scheme);
        // Local MKVs can reach the player before the library has identified their resolution.
        boolean unsizedFile = intentVideoHeight <= 0 && localTorrent == null
                && (scheme == null || "file".equalsIgnoreCase(scheme) || "content".equalsIgnoreCase(scheme));
        var loadControl = new androidx.media3.exoplayer.DefaultLoadControl.Builder();
        if (isCatalogChannel()) {
            loadControl.setBufferDurationsMs(4500, 20_000, 1000, 2000);
        } else if (!isLiveChannelPlayback() && (networkFile || intentVideoHeight >= 2160 || unsizedFile)) {
            loadControl.setBufferDurationsMs(15_000, 45_000, 2_000, 4_000)
                    .setTargetBufferBytes(192 * 1024 * 1024)
                    .setPrioritizeTimeOverSizeThresholds(true);
        } else if (localTorrent == null) {
            loadControl.setBufferDurationsMs(15_000, 50_000, 2500, 5000)
                    .setPrioritizeTimeOverSizeThresholds(true);
        } else {
            loadControl.setBufferDurationsMs(6000, 20_000, 700, 1500)
                    .setTargetBufferBytes(8 * 1024 * 1024);
        }
        var selector = new androidx.media3.exoplayer.trackselection.DefaultTrackSelector(this);
        selector.setParameters(selector.buildUponParameters().setConstrainAudioChannelCountToDeviceCapabilities(false));
        var bandwidthMeter = androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.getSingletonInstance(this);
        var renderers = new Media3PerformanceStats.Renderers(this, () -> -subtitleDelayMs);
        var builder = new androidx.media3.exoplayer.ExoPlayer.Builder(this, renderers)
                .setTrackSelector(selector)
                .setBandwidthMeter(bandwidthMeter)
                .setMediaSourceFactory(mediaSourceFactory)
                .setLoadControl(loadControl.build());
        var prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this);
        String passthrough = prefs.getString("force_audio_passthrough_multiple",
                prefs.getBoolean("force_audio_passthrough", false) ? "1" : "0");
        if ("0".equals(passthrough) || "-1".equals(passthrough) || ("G08".equalsIgnoreCase(android.os.Build.DEVICE)
                && "mt5896".equalsIgnoreCase(android.os.Build.HARDWARE))) {
            // This TV advertises direct E-AC-3 output on its speakers, but that route stalls.
            var output = new AudioTrackAudioOutputProvider.Builder(this).build();
            builder.setAudioOutputProvider(new ForwardingAudioOutputProvider(output) {
                @Override public FormatSupport getFormatSupport(FormatConfig config) {
                    if (!MimeTypes.AUDIO_RAW.equals(config.format.sampleMimeType)) {
                        return AudioOutputProvider.FormatSupport.UNSUPPORTED;
                    }
                    return super.getFormatSupport(config);
                }
            });
        }
        adaptivePlayer = builder.build();
        performanceHud = new PlayerPerformanceHudView(root, new Media3PerformanceStats(adaptivePlayer, renderers, bandwidthMeter));
        performanceHud.setResumed(activityResumed);
        if (libraryProxy != null) adaptivePlayer.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC);
        boolean applyPreferredAudio = embeddedFile() || localTorrent != null || getIntent().getBooleanExtra("addon_subtitles", false);
        String[] preferredAudio = applyPreferredAudio ? CinemaPreferredAudio.languages(this) : new String[0];
        if (preferredAudio.length > 0) {
            adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters()
                    .buildUpon().setPreferredAudioLanguages(preferredAudio).build());
        }
        adaptivePlayer.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        adaptivePlayer.setHandleAudioBecomingNoisy(true);
        adaptivePlayer.setVideoScalingMode(androidx.media3.common.C.VIDEO_SCALING_MODE_SCALE_TO_FIT);
        int height = getIntent().getIntExtra("height", 0);
        if (height > 0) adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters()
                .buildUpon().setMaxVideoSize(Integer.MAX_VALUE, height).build());
        if (!playbackSuspended) setAdaptiveSurfaceAttached(true);

        String subUrl = getIntent().getStringExtra("subtitle_url");
        String sub2Url = getIntent().getStringExtra("secondary_subtitle_url");
        if (com.archos.mediacenter.video.player.CinemaSubtitleText.isStoryboardTrackHint(subUrl)) {
            subUrl = null;
        }
        if (com.archos.mediacenter.video.player.CinemaSubtitleText.isStoryboardTrackHint(sub2Url)) {
            sub2Url = null;
        }
        if (!hasLaunchPrimarySubtitle()) subUrl = null;
        boolean subIsHlsPlaylist = subUrl != null && subUrl.toLowerCase(java.util.Locale.ROOT).contains(".m3u8");
        primaryRendererSubtitleUri = subIsHlsPlaylist ? Uri.parse(subUrl) : null;
        primaryRendererSelected = subIsHlsPlaylist || isLiveChannelPlayback();
        adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, !primaryRendererSelected)
                .build());
        if (isCatalogChannel() && !liveCandidates.isEmpty() && (audio == null || audio.isEmpty())) {
            adaptivePlayer.setMediaSource(buildLiveMediaSource(liveCandidates.get(activeLiveCandidateIndex), liveStreamMode));
        } else {
            var mediaItem = buildAdaptiveMediaItem(subIsHlsPlaylist ? subUrl : null);
            if (audio == null || audio.isEmpty()) {
                adaptivePlayer.setMediaItem(mediaItem);
            } else {
                adaptivePlayer.setMediaSource(new androidx.media3.exoplayer.source.MergingMediaSource(true,
                        mediaSourceFactory.createMediaSource(mediaItem),
                        mediaSourceFactory.createMediaSource(androidx.media3.common.MediaItem.fromUri(audio))));
            }
        }
        if (subUrl != null && !subUrl.isBlank() && !subIsHlsPlaylist) {
            loadRemoteSubtitleAsync(subUrl, false);
        }
        final boolean hasIntentSecondary = hasLaunchPrimarySubtitle() && sub2Url != null && !sub2Url.isBlank();
        if (hasIntentSecondary) loadRemoteSubtitleAsync(sub2Url, true);
        adaptivePlayer.addListener(new androidx.media3.common.Player.Listener() {
            @Override public void onCues(androidx.media3.common.text.CueGroup cueGroup) {
                lastAdaptiveCueGroup = cueGroup;
                renderAdaptiveCueGroup(cueGroup, true);
            }

            @Override public void onMetadata(androidx.media3.common.Metadata metadata) {
                if (playbackFilters != null) playbackFilters.addChapterMetadata(metadata);
            }

            @Override public void onRenderedFirstFrame() {
                if (liveChannelStatus != null) {
                    liveChannelStatus.setVisibility(View.GONE);
                    adaptiveRetryCount = 0;
                    progressHandler.removeCallbacks(channelWatchdog);
                }
                if (!addonFrameRendered || addonPlaybackFailed) {
                    addonFrameRendered = true;
                    addonPlaybackFailed = false;
                    resetAddonPlaybackSample(position());
                }
                if (adaptivePlayer.getPlaybackState() != androidx.media3.common.Player.STATE_BUFFERING) loading.setVisibility(View.GONE);
            }

            @Override public void onTracksChanged(androidx.media3.common.Tracks tracks) {
                if (nativeAudioOpen || isFinishing() || isDestroyed()) return;
                embeddedAudio.tracksChanged(adaptivePlayer, tracks, subtitleIo);
                if (nativeAudioOpen) return;
                invalidateSubtitleHub();
                readUnifiedAppearance();
                applyAllSubtitleStyles();
                loadChapterMetadata(tracks);
                if (!appliedLibraryTracks && !tracks.getGroups().isEmpty() && !isLiveChannelPlayback()) {
                    appliedLibraryTracks = true;
                    applyConfiguredSubtitleModeOrAuto(false);
                    if (dualSubtitlesAllowed() && !hasIntentSecondary) {
                        lastDualEnabled = true;
                        restoreSecondaryChoice(true);
                    }
                }
            }

            @Override public void onVideoSizeChanged(androidx.media3.common.VideoSize videoSize) {
                if (videoSize == null || videoSize.width <= 0 || videoSize.height <= 0) return;
                rawVideoWidth = videoSize.width;
                rawVideoHeight = videoSize.height;
                rawUnappliedRotation = normalizeRotationDegrees(videoSize.unappliedRotationDegrees);
                rawVideoPixelRatio = videoSize.pixelWidthHeightRatio > 0f ? videoSize.pixelWidthHeightRatio : 1.0f;
                androidx.media3.common.Format fmt = adaptivePlayer != null ? adaptivePlayer.getVideoFormat() : null;
                applyAdaptiveDisplayMode();
                int containerRot = fmt != null ? normalizeRotationDegrees(fmt.rotationDegrees) : 0;
                rawVideoRotation = containerRot != 0 ? containerRot : intentVideoRotation;
                if (needsTexturePresentation(videoSize.width, videoSize.height, rawVideoRotation)) {
                    ensureTexturePresentation();
                }
                updateAdaptivePresentation();
                applyAllSubtitleStyles();
            }

            @Override public void onPositionDiscontinuity(
                    androidx.media3.common.Player.PositionInfo oldPosition,
                    androidx.media3.common.Player.PositionInfo newPosition,
                    int reason) {
                readUnifiedAppearance();
                applyAllSubtitleStyles();
                CinemaLinkServer.playbackChanged();
                resetAddonPlaybackSample(newPosition.positionMs);
                if (reason == androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK) {
                    updatePauseHud();
                    if (initialResumeSeekInFlight) {
                        initialResumeSeekInFlight = false;
                        return;
                    }
                    long dur = duration();
                    if (dur > 0 && newPosition.positionMs >= 0 && newPosition.positionMs * 100L < dur * 85L) {
                        userSoughtBelowThreshold = true;
                    }
                    saveStreamProgressAtAsync(newPosition.positionMs, false);
                }
            }

            @Override public void onEvents(androidx.media3.common.Player player, androidx.media3.common.Player.Events events) {
                updatePlaybackScreen(player);
            }

            @Override public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
                hudDismissedByBack = false;
                refreshOsdLabels();
            }

            @Override public void onTimelineChanged(androidx.media3.common.Timeline timeline, int reason) {
                updateLiveControlsVisibility();
                updatePauseHud();
                CinemaLinkServer.playbackChanged();
            }

            @Override public void onPlaybackParametersChanged(androidx.media3.common.PlaybackParameters parameters) {
                updatePauseHud();
            }

            @Override public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying) hudDismissedByBack = false;
                refreshOsdLabels();
                if (isPlaying) {
                    playbackStarted = true;
                    if (liveChannelStatus == null || addonFrameRendered) loading.setVisibility(View.GONE);
                }
                CinemaLinkServer.playbackChanged();
                int state = isPlaying ? PlaybackStateCompat.STATE_PLAYING
                        : (adaptivePlayer.getPlaybackState() == androidx.media3.common.Player.STATE_ENDED
                                ? PlaybackStateCompat.STATE_STOPPED
                                : (adaptivePlayer.getPlaybackState() == androidx.media3.common.Player.STATE_IDLE
                                        ? PlaybackStateCompat.STATE_NONE : PlaybackStateCompat.STATE_PAUSED));
                updateMediaSessionState(state);
                if (isPlaying) {
                    applyInitialResumeIfNeeded();
                    progressHandler.removeCallbacks(periodicProgressSave);
                    progressHandler.postDelayed(periodicProgressSave, PERIODIC_SAVE_INTERVAL_MS);
                    if (externalSubtitlesEnabled || secondarySubtitlesEnabled) {
                        progressHandler.removeCallbacks(subtitleTicker);
                        progressHandler.post(subtitleTicker);
                    }
                } else {
                    progressHandler.removeCallbacks(periodicProgressSave);
                    saveStreamProgressAsync(adaptivePlayer.getPlaybackState() == androidx.media3.common.Player.STATE_ENDED);
                }
            }

            @Override public void onPlaybackStateChanged(int playbackState) {
                updatePauseHud();
                CinemaLinkServer.playbackChanged();
                if (liveChannelStatus == null) {
                    loading.setVisibility(playbackState == androidx.media3.common.Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                    if (playbackStarted) loading.setText(R.string.player_buffering_video);
                }
                if (liveChannelStatus != null && (isCatalogChannel() || !playbackStarted)
                        && playbackState == androidx.media3.common.Player.STATE_BUFFERING) {
                    liveChannelStatus.setVisibility(View.VISIBLE);
                    liveChannelStatus.setText(addonFrameRendered ? R.string.addon_live_reconnecting : R.string.addon_live_connecting);
                    progressHandler.removeCallbacks(channelWatchdog);
                    progressHandler.postDelayed(channelWatchdog, 18_000L);
                }
                if (playbackState == androidx.media3.common.Player.STATE_READY) {
                    updateLiveControlsVisibility();
                    if (liveChannelStatus != null && addonFrameRendered) {
                        progressHandler.removeCallbacks(channelWatchdog);
                        liveChannelStatus.setVisibility(View.GONE);
                    }
                    if (liveChannelStatus == null || addonFrameRendered) adaptiveRetryCount = 0;
                    if (pendingRetryRunnable != null) {
                        progressHandler.removeCallbacks(pendingRetryRunnable);
                        pendingRetryRunnable = null;
                    }
                    if (!initialLiveSeekApplied && isLiveChannelPlayback()) {
                        initialLiveSeekApplied = true;
                        if (adaptivePlayer.isCurrentMediaItemLive()) {
                            adaptivePlayer.seekToDefaultPosition();
                        }
                    } else {
                        applyInitialResumeIfNeeded();
                    }
                } else if (playbackState == androidx.media3.common.Player.STATE_ENDED
                        || playbackState == androidx.media3.common.Player.STATE_IDLE) {
                    keepScreenOn(false);
                    updateMediaSessionState(playbackState == androidx.media3.common.Player.STATE_IDLE
                            ? PlaybackStateCompat.STATE_NONE : PlaybackStateCompat.STATE_STOPPED);
                    if (playbackState == androidx.media3.common.Player.STATE_ENDED) {
                        saveStreamProgressAsync(true);
                        if (getIntent().getBooleanExtra("cinema_binge", false)) CinemaLibraryPlayback.advance(CinemaHlsActivity.this, 1);
                    }
                }
            }

            @Override public void onPlayerError(androidx.media3.common.PlaybackException error) {
                if (playbackSuspended || nativeAudioOpen) return;
                if (embeddedAudio.recover(adaptivePlayer, error)) return;
                String fallback = getIntent().getStringExtra("fallback_url");
                if (fallback != null && !fallback.isBlank()) {
                    getIntent().removeExtra("fallback_url");
                    long position = Math.max(0L, adaptivePlayer.getCurrentPosition());
                    currentAudioUrl = null;
                    currentFormat = "progressive";
                    getIntent().removeExtra("audio_url");
                    getIntent().putExtra("format", currentFormat).setData(Uri.parse(fallback));
                    adaptiveRetryCount = 0;
                    adaptivePlayer.setMediaItem(buildAdaptiveMediaItem(subIsHlsPlaylist
                            ? getIntent().getStringExtra("subtitle_url") : null), position);
                    adaptivePlayer.prepare();
                    return;
                }
                addonPlaybackFailed = true;
                if (localTorrent != null) {
                    Toast.makeText(CinemaHlsActivity.this, CinemaTorrentStream.errorMessage(error), Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                handleAdaptiveError(error);
            }
        });
        if (currentSpeedPercent != 100) {
            adaptivePlayer.setPlaybackSpeed(currentSpeedPercent / 100f);
        }
        if (nativeAudioOpen) return;
        if (playbackSuspended) {
            if (activityResumed) resumeSuspendedPlayback();
        } else if (!activityStopped && isScreenInteractive()) {
            adaptivePlayer.prepare();
            adaptivePlayer.play();
        } else {
            suspendPlayback();
            resumeAfterSuspend = true;
        }
    }

    private static boolean isBehindLiveWindow(androidx.media3.common.PlaybackException error) {
        if (error == null) return false;
        if (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) return true;
        Throwable cause = error.getCause();
        while (cause != null) {
            if (cause instanceof androidx.media3.exoplayer.source.BehindLiveWindowException) return true;
            cause = cause.getCause();
        }
        return false;
    }

    private void handleAdaptiveError(androidx.media3.common.PlaybackException error) {
        if (adaptivePlayer == null || isDestroyed() || isFinishing()) return;
        if (liveChannelStatus != null) {
            progressHandler.removeCallbacks(channelWatchdog);
            liveChannelStatus.setText(R.string.addon_live_reconnecting);
            liveChannelStatus.setVisibility(View.VISIBLE);
        }
        String errName = error != null ? error.getErrorCodeName() : "UNKNOWN";
        if (isBehindLiveWindow(error)) {
            android.util.Log.w("CinemaWebPlayer", "Behind live window, recovering to live edge");
            adaptiveRetryCount = 0;
            adaptivePlayer.seekToDefaultPosition();
            adaptivePlayer.prepare();
            adaptivePlayer.play();
            return;
        }
        if (!addonFrameRendered && localTorrent == null && isFormatMismatchError(error)) {
            if (isCatalogChannel() && !liveCandidates.isEmpty() && liveStreamMode == LIVE_MODE_AUTO) {
                int fallbackMode = currentLiveCandidateLooksHls() ? LIVE_MODE_PROGRESSIVE : LIVE_MODE_HLS;
                android.util.Log.w("CinemaWebPlayer", "Live format mismatch (" + errName
                        + "), switching immediately to mode=" + fallbackMode);
                switchLiveCandidate(activeLiveCandidateIndex, fallbackMode);
                return;
            }
            if (libraryProxy == null && !isCatalogChannel() && liveStreamMode == LIVE_MODE_AUTO && getIntent() != null && getIntent().getData() != null) {
                String dataStr = getIntent().getData().toString();
                boolean looksHls = "hls".equals(currentFormat) || dataStr.toLowerCase(java.util.Locale.ROOT).contains(".m3u8");
                liveStreamMode = looksHls ? LIVE_MODE_PROGRESSIVE : LIVE_MODE_HLS;
                var vodCandidate = new LiveCandidate(dataStr, getIntent().getStringExtra("title"),
                        currentFormat == null ? "addon" : currentFormat, getIntent().getBundleExtra(CHANNEL_HEADERS));
                android.util.Log.w("CinemaWebPlayer", "VOD HTTP format mismatch (" + errName
                        + "), retrying with mode=" + liveStreamMode);
                adaptivePlayer.stop();
                adaptivePlayer.setMediaSource(buildLiveMediaSource(vodCandidate, liveStreamMode));
                adaptivePlayer.prepare();
                adaptivePlayer.play();
                return;
            }
        }
        int maxRetries = isCatalogChannel() ? (liveCandidates.size() > 1 ? 1 : 2) : MAX_ADAPTIVE_RETRIES;
        if (adaptiveRetryCount < maxRetries) {
            long delayMs = Math.min(8000L, 1000L * (1L << adaptiveRetryCount));
            adaptiveRetryCount++;
            android.util.Log.w("CinemaWebPlayer", "Playback error " + errName
                    + ", retry " + adaptiveRetryCount + "/" + maxRetries + " in " + delayMs + "ms");
            if (adaptiveRetryCount == 1 && !isCatalogChannel() && !playbackStarted) {
                Toast.makeText(this, "جاري استعادة البث...", Toast.LENGTH_SHORT).show();
            }
            if (pendingRetryRunnable != null) progressHandler.removeCallbacks(pendingRetryRunnable);
            pendingRetryRunnable = () -> {
                pendingRetryRunnable = null;
                if (adaptivePlayer == null || isDestroyed() || isFinishing()) return;
                if (live()) adaptivePlayer.seekToDefaultPosition();
                if (liveChannelStatus != null) {
                    adaptivePlayer.stop();
                    addonFrameRendered = false;
                }
                adaptivePlayer.prepare();
                adaptivePlayer.play();
            };
            progressHandler.postDelayed(pendingRetryRunnable, delayMs);
            return;
        }
        if (isCatalogChannel() && activeLiveCandidateIndex + 1 < liveCandidates.size()) {
            int nextIndex = activeLiveCandidateIndex + 1;
            android.util.Log.w("CinemaWebPlayer", "Switching to alternate live stream "
                    + (nextIndex + 1) + "/" + liveCandidates.size());
            switchLiveCandidate(nextIndex, LIVE_MODE_AUTO);
            return;
        }
        android.util.Log.w("CinemaWebPlayer", "Playback failed after retries: " + errName);
        keepScreenOn(false);
        updateMediaSessionState(PlaybackStateCompat.STATE_STOPPED);
        if (isCatalogChannel()) Toast.makeText(this, R.string.addon_live_source_failed, Toast.LENGTH_LONG).show();
        else Toast.makeText(this, "تعذّر تشغيل البث حالياً", Toast.LENGTH_SHORT).show();
        finish();
    }

    boolean live() { return isLiveChannelPlayback(); }

    void goLive() {
        if (adaptivePlayer != null && live()) adaptivePlayer.seekToDefaultPosition();
    }

    boolean playing() {
        if (adaptivePlayer != null) return adaptivePlayer.isPlaying();
        return video != null && video.isPlaying();
    }

    boolean hasPlaybackSession() {
        if (isFinishing()) return false;
        if (adaptivePlayer != null) {
            int state = adaptivePlayer.getPlaybackState();
            return state == androidx.media3.common.Player.STATE_BUFFERING
                    || state == androidx.media3.common.Player.STATE_READY;
        }
        return video != null && (playing() || duration() > 0 && position() < duration());
    }

    int position() {
        if (adaptivePlayer != null) return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, adaptivePlayer.getCurrentPosition()));
        if (video != null) return Math.max(0, video.getCurrentPosition());
        return 0;
    }

    int duration() {
        if (adaptivePlayer != null) return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, adaptivePlayer.getDuration()));
        if (video != null) return Math.max(0, video.getDuration());
        return 0;
    }

    void seek(int position) {
        seekInternal(position, true);
    }

    private void seekInternal(int position, boolean userInitiated) {
        int clamped = Math.max(0, position);
        long dur = duration();
        if (userInitiated && dur > 0 && (long) clamped * 100L < dur * 85L) {
            userSoughtBelowThreshold = true;
        }
        if (adaptivePlayer != null) adaptivePlayer.seekTo(clamped);
        else if (video != null) video.seekTo(clamped);
        CinemaLinkServer.playbackChanged();
        if (userInitiated && dur > 0) {
            saveStreamProgressAtAsync((long) clamped, false);
        }
    }

    void toggle() {
        hudDismissedByBack = false;
        if (adaptivePlayer != null) {
            adaptivePlayer.setPlayWhenReady(!adaptivePlayer.getPlayWhenReady());
            refreshOsdLabels();
            return;
        }
        if (video == null) return;
        CinemaLinkServer.playbackChanged();
        if (playing()) {
            video.pause();
            keepScreenOn(false);
            updateMediaSessionState(PlaybackStateCompat.STATE_PAUSED);
            abandonVideoAudioFocus();
            saveStreamProgressAsync(false);
        } else {
            requestVideoAudioFocus();
            video.start();
            keepScreenOn(true);
            updateMediaSessionState(PlaybackStateCompat.STATE_PLAYING);
        }
        refreshOsdLabels();
    }

    void speed(float speed) {
        currentSpeedPercent = Math.max(50, Math.min(200, Math.round(speed * 100f)));
        refreshOsdLabels();
        if (adaptivePlayer != null) {
            adaptivePlayer.setPlaybackSpeed(speed);
            return;
        }
        if (player == null || video == null) return;
        boolean wasPlaying = playing();
        try {
            player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));
            if (!wasPlaying) video.pause();
        } catch (IllegalArgumentException | IllegalStateException error) {
            android.util.Log.w("CinemaHls", "Could not change playback speed", error);
        }
    }

    private void clearSubtitles() {
        clearSecondaryTrack();
        appliedSecondaryOrder = java.util.List.of();
        if (secondarySubtitleView != null) {
            secondarySubtitleView.setText(null);
            secondarySubtitleView.setVisibility(View.GONE);
        }
        clearPrimarySubtitles();
    }

    private void turnOffPrimarySubtitle(Uri media) {
        CinemaTrackChoices.embedded(this, media, -1);
        appliedPrimaryChoice = CinemaTrackChoices.subtitle(this, media, false);
        clearPrimarySubtitles();
    }

    private void clearPrimarySubtitles() {
        primaryRendererSelected = false;
        invalidateSubtitleHub();
        primaryExternalSubtitle = CinemaSubtitleHubDialog.ActiveSubtitleInfo.NONE;
        primaryRendererSubtitleUri = null;
        subtitleRevision++;
        lastSubtitleBytes = null;
        lastSubtitleExt = null;
        externalSubtitlesEnabled = false;
        externalCues = java.util.Collections.emptyList();
        if (!secondarySubtitlesEnabled) progressHandler.removeCallbacks(subtitleTicker);
        if (externalSubtitleView != null) {
            externalSubtitleView.setText(null);
            externalSubtitleView.setVisibility(View.GONE);
        }
        if (exoSubtitles != null) {
            exoSubtitles.setText(null);
            exoSubtitles.setVisibility(subtitleVisible ? View.VISIBLE : View.GONE);
        }
        if (exoBitmapSubtitles != null) {
            bitmapCues = java.util.Collections.emptyList();
            exoBitmapSubtitles.setCues(bitmapCues);
            exoBitmapSubtitles.setVisibility(View.GONE);
        }
        if (videoViewSubtitles != null) {
            videoViewSubtitles.setText(null);
            videoViewSubtitles.setVisibility(subtitleVisible ? View.VISIBLE : View.GONE);
        }
        if (adaptivePlayer != null) {
            // Disable embedded/intent text track without calling setMediaItem/prepare
            adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters()
                    .buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
                    .build());
        } else if (player != null && subtitleTrack >= 0) {
            try { player.deselectTrack(subtitleTrack); } catch (Exception ignored) {}
            subtitleTrack = -1;
        }
    }

    private int subtitleMarginPx() {
        return SubtitleTextView.bottomInsetPx(this, captionViewportHeight(), subtitleVpos);
    }

    private int captionViewportHeight() {
        return rootContainer == null ? 0 : rootContainer.getHeight();
    }

    private int secondarySubtitleMarginPx() {
        return SubtitleTextView.bottomInsetPx(this, captionViewportHeight(),
                UnifiedSubtitleConfig.appearance(this, true).vpos());
    }

    private int bitmapBottomPaddingPx() {
        return Math.max(CinemaUi.dp(this, 2), subtitleMarginPx());
    }

    private boolean isHdrVideoActive() {
        if (adaptivePlayer == null) return false;
        var fmt = adaptivePlayer.getVideoFormat();
        if (fmt == null) return false;
        if (MimeTypes.VIDEO_DOLBY_VISION.equals(fmt.sampleMimeType)) return true;
        if (fmt.codecs != null && fmt.codecs.matches("(?i).*(?:dvh[e1]|dav1).*")) return true;
        return fmt.colorInfo != null
                && (fmt.colorInfo.colorTransfer == androidx.media3.common.C.COLOR_TRANSFER_ST2084
                    || fmt.colorInfo.colorTransfer == androidx.media3.common.C.COLOR_TRANSFER_HLG);
    }

    private void renderAdaptiveCueGroup(androidx.media3.common.text.CueGroup cueGroup, boolean notifyFilters) {
        if (!primaryRendererSelected || externalSubtitlesEnabled || cueGroup == null || cueGroup.cues.isEmpty()) {
            if (!showingAppearancePreviewCue || openSubtitleHubControls == null) {
                updateAdaptiveSubtitleText(null);
            }
            if (exoBitmapSubtitles != null) {
                bitmapCues = java.util.Collections.emptyList();
                exoBitmapSubtitles.setCues(bitmapCues);
                exoBitmapSubtitles.setVisibility(View.GONE);
            }
            return;
        }
        StringBuilder sb = new StringBuilder();
        java.util.List<androidx.media3.common.text.Cue> bottomBitmaps = new java.util.ArrayList<>();
        for (var cue : cueGroup.cues) {
            if (cue.bitmap != null && (cue.text == null || cue.text.length() == 0)) {
                bottomBitmaps.add(cue.buildUpon()
                        .setLine(1f, androidx.media3.common.text.Cue.LINE_TYPE_FRACTION)
                        .setLineAnchor(androidx.media3.common.text.Cue.ANCHOR_TYPE_END)
                        .setPosition(0.5f)
                        .setPositionAnchor(androidx.media3.common.text.Cue.ANCHOR_TYPE_MIDDLE)
                        .build());
                continue;
            }
            String rawText = CinemaSubtitleText.displayText(cue.text, false);
            if (notifyFilters && !rawText.isBlank() && playbackFilters != null) {
                playbackFilters.observeSubtitle(rawText, -1, -1);
            }
            String text = subtitleRemoveSdh ? CinemaSubtitleText.stripSdhCues(rawText) : rawText;
            if (!text.isBlank()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(text);
            }
        }
        if (sb.length() > 0 || !bottomBitmaps.isEmpty()) showingAppearancePreviewCue = false;
        if (!showingAppearancePreviewCue || openSubtitleHubControls == null) {
            updateAdaptiveSubtitleText(sb.length() > 0 ? sb.toString() : null);
        }
        if (!bottomBitmaps.isEmpty() && dualSubtitlesAllowed() && exoSubtitles != null) {
            exoSubtitles.setMedia3Cues(cueGroup.cues);
            if (!subtitleVisible) exoSubtitles.setVisibility(View.GONE);
            bottomBitmaps.clear();
        }
        if (exoBitmapSubtitles != null) {
            bitmapCues = bottomBitmaps;
            exoBitmapSubtitles.setCues(bottomBitmaps);
            exoBitmapSubtitles.setVisibility(subtitleVisible && !bottomBitmaps.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void applyAllSubtitleStyles() {
        updateCaptionAnchors();
        int bottomInset = bitmapBottomPaddingPx();
        if (exoBitmapSubtitles != null && exoBitmapSubtitles.getPaddingBottom() != bottomInset) {
            exoBitmapSubtitles.setPadding(0, 0, 0, bottomInset);
        }
        refreshSubtitleTypefaces();
        applySubtitleViewStyle(exoSubtitles);
        applySubtitleViewStyle(videoViewSubtitles);
        applySubtitleViewStyle(externalSubtitleView);
        applySecondarySubtitleViewStyle();
        applyPrimarySubtitleVisibility();
    }

    private record BitmapCaptionStyle(int foreground, int background, int edge, int edgeColor,
                                      android.graphics.Typeface typeface) {}

    private BitmapCaptionStyle bitmapCaptionStyle;

    private void refreshSubtitleTypefaces() {
        var primary = CinemaSubtitleSyncBridge.subtitleTypeface(this, false, subtitleBoldText);
        var secondary = CinemaSubtitleSyncBridge.subtitleTypeface(this, true, subtitleBoldText);
        com.archos.mediacenter.video.player.Subtitle3DTextView.applyCaptionTypeface(exoSubtitles, primary);
        com.archos.mediacenter.video.player.Subtitle3DTextView.applyCaptionTypeface(videoViewSubtitles, primary);
        com.archos.mediacenter.video.player.Subtitle3DTextView.applyCaptionTypeface(externalSubtitleView, primary);
        com.archos.mediacenter.video.player.Subtitle3DTextView.applyCaptionTypeface(secondarySubtitleView, secondary);
        if (exoBitmapSubtitles != null) {
            boolean hdrDim = subtitleHdrDimmer && isHdrVideoActive();
            int fgBase = UnifiedSubtitleConfig.applyHdrDimmer(subtitleColor, hdrDim);
            int foreground = UnifiedSubtitleConfig.applyColorOpacity(fgBase, subtitleTextOpacity);
            int background = (subtitleOpaqueBg && subtitleBgOpacity > 0)
                    ? UnifiedSubtitleConfig.applyColorOpacity(subtitleBgColor, subtitleBgOpacity)
                    : android.graphics.Color.TRANSPARENT;
            int edge = (subtitleOutlineLevel > 0 && subtitleOutlineOpacity > 0)
                    ? androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE
                    : androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE;
            int edgeColor = UnifiedSubtitleConfig.applyColorOpacity(subtitleOutlineColor, subtitleOutlineOpacity);
            BitmapCaptionStyle next = new BitmapCaptionStyle(foreground, background, edge, edgeColor, primary);
            if (!next.equals(bitmapCaptionStyle)) {
                bitmapCaptionStyle = next;
                exoBitmapSubtitles.setStyle(new androidx.media3.ui.CaptionStyleCompat(foreground, background,
                        android.graphics.Color.TRANSPARENT, edge, edgeColor, primary));
                exoBitmapSubtitles.invalidate();
            }
        }
    }

    void updateCastTitle(String newTitle) {
        if (newTitle == null || newTitle.isBlank()) return;
        if (getIntent() != null) getIntent().putExtra("title", newTitle);
        if (mediaSession != null) {
            mediaSession.setMetadata(new MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, newTitle)
                    .build());
        }
    }

    org.json.JSONArray getSubtitleTracksJson() {
        var arr = new org.json.JSONArray();
        if (adaptivePlayer == null) {
            if (player == null) return arr;
            try {
                var tracks = player.getTrackInfo();
                for (int i = 0, ordinal = 0; i < tracks.length; i++) {
                    var track = tracks[i];
                    if (track.getTrackType() != android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT) continue;
                    arr.put(new org.json.JSONObject().put("index", ordinal++).put("label", track.getLanguage())
                            .put("language", track.getLanguage()).put("selected", subtitleTrack == i));
                }
            } catch (Exception ignored) {}
            return arr;
        }
        try {
            var groups = adaptivePlayer.getCurrentTracks().getGroups();
            int idx = 0;
            for (var group : groups) {
                if (group.getType() != androidx.media3.common.C.TRACK_TYPE_TEXT) continue;
                for (int i = 0; i < group.length; i++) {
                    var fmt = group.getTrackFormat(i);
                    String label = fmt.label != null ? fmt.label : (fmt.language != null ? fmt.language : "Track " + (idx + 1));
                    if (!group.isTrackSupported(i) || com.archos.mediacenter.video.player.CinemaSubtitleText.isStoryboardTrackHint(
                            label + " " + (fmt.id != null ? fmt.id : "") + " " + (fmt.sampleMimeType != null ? fmt.sampleMimeType : ""))) {
                        idx++;
                        continue;
                    }
                    arr.put(new org.json.JSONObject()
                            .put("index", idx)
                            .put("label", label)
                            .put("language", fmt.language != null ? fmt.language : "")
                            .put("selected", group.isTrackSelected(i)));
                    idx++;
                }
            }
        } catch (Exception ignored) {}
        return arr;
    }

    void selectEmbeddedSubtitleTrack(int targetIndex) {
        subtitleRevision++;
        if (applyEmbeddedSubtitleTrack(targetIndex)) {
            CinemaTrackChoices.embedded(this, getIntent().getData(), targetIndex);
            appliedPrimaryChoice = "track:" + targetIndex;
            appliedPrimarySelection = UnifiedSubtitleConfig.primarySelection(this, effectiveSubtitleMode());
            if (targetIndex >= 0) setDualSubtitleMode(dualSubtitlesAllowed() ? SUB_MODE_DUAL : SUB_MODE_PRIMARY);
        }
    }

    private boolean applyEmbeddedSubtitleTrack(int targetIndex) {
        if (adaptivePlayer == null) {
            if (player != null) {
                try {
                    if (subtitleTrack >= 0) player.deselectTrack(subtitleTrack);
                    subtitleTrack = -1;
                    var tracks = player.getTrackInfo();
                    for (int i = 0, ordinal = 0; i < tracks.length && targetIndex >= 0; i++) {
                        if (tracks[i].getTrackType() != android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT
                                || ordinal++ != targetIndex) continue;
                        if (targetIndex == secondaryEmbeddedOrdinal) selectSecondaryEmbeddedSubtitleTrack(-1);
                        externalSubtitlesEnabled = false;
                        externalCues = java.util.Collections.emptyList();
                        if (externalSubtitleView != null) externalSubtitleView.setVisibility(View.GONE);
                        player.selectTrack(i);
                        subtitleTrack = i;
                        invalidateSubtitleHub();
                        return true;
                    }
                } catch (Exception ignored) {}
            }
            return false;
        }
        try {
            if (targetIndex < 0) {
                primaryRendererSelected = false;
                adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters()
                        .buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true).build());
                if (osdBar != null && osdBar.getVisibility() == View.VISIBLE) scheduleHideOsd();
                return true;
            }
            var groups = adaptivePlayer.getCurrentTracks().getGroups();
            int idx = 0;
            for (var group : groups) {
                if (group.getType() != androidx.media3.common.C.TRACK_TYPE_TEXT) continue;
                for (int i = 0; i < group.length; i++) {
                    if (idx == targetIndex) {
                        if (!group.isTrackSupported(i)) return false;
                        if (targetIndex == secondaryEmbeddedOrdinal) selectSecondaryEmbeddedSubtitleTrack(-1);
                        externalSubtitlesEnabled = false;
                        externalCues = java.util.Collections.emptyList();
                        if (externalSubtitleView != null) externalSubtitleView.setVisibility(View.GONE);
                        subtitleVisible = true;
                        primaryRendererSelected = true;
                        primaryRendererSubtitleUri = null;
                        adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters()
                                .buildUpon()
                                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(
                                        group.getMediaTrackGroup(), java.util.List.of(i)))
                                .build());
                        applyAllSubtitleStyles();
                        if (osdBar != null && osdBar.getVisibility() == View.VISIBLE) scheduleHideOsd();
                        return true;
                    }
                    idx++;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    private boolean hasSecondaryTrack() {
        return secondaryEmbeddedTrack != null || !secondaryCues.isEmpty();
    }

    private void closeEmbeddedSecondaryTrack() {
        if (secondaryEmbeddedTrack != null) {
            secondaryEmbeddedTrack.close();
            secondaryEmbeddedTrack = null;
        }
        secondaryEmbeddedOrdinal = -1;
        embeddedSecondaryCues = java.util.List.of();
    }

    private void clearSecondaryTrack() {
        secondaryLoadRevision++;
        closeEmbeddedSecondaryTrack();
        secondaryCues = java.util.List.of();
        secondaryExternalSubtitle = CinemaSubtitleHubDialog.ActiveSubtitleInfo.NONE;
        secondarySubtitlesEnabled = false;
        if (secondarySubtitleView != null) secondarySubtitleView.setMedia3Cues(java.util.List.of());
        invalidateSubtitleHub();
    }

    void selectSecondaryEmbeddedSubtitleTrack(int ordinal) {
        selectSecondaryEmbeddedSubtitleTrack(ordinal, true);
    }

    private void selectSecondaryEmbeddedSubtitleTrack(int ordinal, boolean enableDual) {
        Uri source = getIntent().getData();
        clearSecondaryTrack();
        appliedSecondaryChoice = ordinal < 0 ? "off" : "track:" + ordinal;
        if (ordinal < 0) {
            CinemaTrackChoices.saveSubtitle(this, source, true, appliedSecondaryChoice);
            return;
        }
        if (enableDual) CinemaTrackChoices.saveSecondary(this, source, appliedSecondaryChoice);
        else CinemaTrackChoices.saveSubtitle(this, source, true, appliedSecondaryChoice);
        if (dualSubtitlesAllowed()) playSecondaryEmbeddedTrack(ordinal);
        invalidateSubtitleHub();
    }

    private void playSecondaryEmbeddedTrack(int ordinal) {
        if (adaptivePlayer == null && player == null) return;
        if (secondaryMediaSourceFactory == null) {
            secondaryMediaSourceFactory = new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(this)
                    .setDataSourceFactory(new androidx.media3.datasource.DefaultDataSource.Factory(this,
                            buildHttpDataSourceFactory(getIntent().getStringExtra(CHANNEL_USER_AGENT),
                                    getIntent().getStringExtra(CHANNEL_REFERER), getIntent().getBundleExtra(CHANNEL_HEADERS), false)));
        }
        var tracks = getSubtitleTracksJson();
        for (int i = 0; i < tracks.length(); i++) {
            var choice = tracks.optJSONObject(i);
            if (choice != null && !externalSubtitlesEnabled && choice.optInt("index", -1) == ordinal
                    && choice.optBoolean("selected", false)) return;
        }
        closeEmbeddedSecondaryTrack();
        secondaryEmbeddedOrdinal = ordinal;
        subDisplayMode = SUB_MODE_DUAL;
        secondaryEmbeddedTrack = new CinemaSubtitleRenderersFactory.SecondaryTrack(this,
                secondaryMediaSourceFactory.createMediaSource(buildAdaptiveMediaItem(null)), ordinal,
                this::position, this::playing, () -> currentSpeedPercent / 100d,
                () -> -subtitleDelayMs, cues -> {
                    embeddedSecondaryCues = cues;
                    refreshEmbeddedSecondaryCue();
                }, () -> {
                    closeEmbeddedSecondaryTrack();
                    invalidateSubtitleHub();
                    Toast.makeText(this, CinemaUi.label(this, "تعذّر تشغيل الترجمة الثانوية المدمجة",
                            "Could not play the embedded secondary subtitle"), Toast.LENGTH_SHORT).show();
                });
        invalidateSubtitleHub();
    }

    private void refreshEmbeddedSecondaryCue() {
        if (secondarySubtitleView != null) {
            secondarySubtitleView.setMedia3Cues(subtitleVisible && dualSubtitlesAllowed()
                    && subDisplayMode != SUB_MODE_PRIMARY ? embeddedSecondaryCues : java.util.List.of());
        }
    }

    private java.util.List<String> secondarySourceOrder() {
        return UnifiedSubtitleConfig.automaticSecondarySources(effectiveSubtitleMode(),
                CinemaSubtitleSyncBridge.secondarySourceOrder(this, false),
                UnifiedSubtitleConfig.autoSubtitlesEnabled(this));
    }

    private boolean allowsAutomaticOnlineSubtitles() {
        return UnifiedSubtitleConfig.primarySelection(this, effectiveSubtitleMode()).sources()
                .contains(UnifiedSubtitleConfig.PRIO_ONLINE);
    }

    private void restoreSecondaryChoice(boolean retry) {
        if (!dualSubtitlesAllowed() || isLiveChannelPlayback()) return;
        if (effectiveSubtitleMode() == UnifiedSubtitleConfig.SUB_MODE_OFF
                && (!CinemaTrackChoices.isManualPrimary(appliedPrimaryChoice) || "track:-1".equals(appliedPrimaryChoice))) {
            clearSecondaryTrack();
            return;
        }
        Uri media = getIntent().getData();
        String choice = CinemaTrackChoices.subtitle(this, media, true);
        String language = com.meedx.providers.UnifiedSubtitleConfig.secondaryLanguage(this);
        var order = secondarySourceOrder();
        if (!retry && choice.equals(appliedSecondaryChoice) && language.equals(appliedSecondaryLanguage)
                && order.equals(appliedSecondaryOrder)) return;
        appliedSecondaryLanguage = language;
        appliedSecondaryOrder = order;
        clearSecondaryTrack();
        appliedSecondaryChoice = choice;
        if (choice.startsWith("track:")) {
            try { playSecondaryEmbeddedTrack(Integer.parseInt(choice.substring(6))); } catch (NumberFormatException ignored) {}
        } else if (choice.startsWith("file:")) {
            loadSelectedSubtitle(CinemaTrackChoices.subtitleFile(choice), true, false, false);
        } else if ("online".equals(choice) && allowsAutomaticOnlineSubtitles()) {
            fetchSecondaryOnlineSubtitleAsync(subtitleRevision);
        } else if (choice.isEmpty() && !language.isBlank()
                && !language.equals(com.meedx.providers.UnifiedSubtitleConfig.primaryLanguage(this))) {
            runSecondarySourceOrder(media, language, order, 0, secondaryLoadRevision);
        }
    }

    private void runSecondarySourceOrder(Uri media, String language, java.util.List<String> order, int index,
                                         int revision) {
        if (isDestroyed() || isFinishing() || !dualSubtitlesAllowed()
                || revision != secondaryLoadRevision || index >= order.size()) return;
        String step = order.get(index);
        if (com.meedx.providers.UnifiedSubtitleConfig.PRIO_EMBEDDED.equals(step)) {
            var tracks = getSubtitleTracksJson();
            for (int i = 0; i < tracks.length(); i++) {
                var track = tracks.optJSONObject(i);
                if (track == null || (!externalSubtitlesEnabled && track.optBoolean("selected"))) continue;
                if (language.equals(CinemaSubtitleLabels.resolveEmbeddedLanguageCanonical(
                        track.optString("language"), track.optString("label")))) {
                    playSecondaryEmbeddedTrack(track.optInt("index"));
                    return;
                }
            }
        } else if (com.meedx.providers.UnifiedSubtitleConfig.PRIO_SOURCE.equals(step)) {
            subtitleIo.execute(() -> {
                var found = findMovieSourceSubtitle(media, language);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || !dualSubtitlesAllowed() || revision != secondaryLoadRevision) return;
                    if (found != null) {
                        bindCachedSubtitleToMedia3(found.decoded(), true, found.origin(), "", language);
                    } else {
                        runSecondarySourceOrder(media, language, order, index + 1, revision);
                    }
                });
            });
            return;
        } else if (com.meedx.providers.UnifiedSubtitleConfig.PRIO_ONLINE.equals(step)
                && allowsAutomaticOnlineSubtitles()) {
            fetchSecondaryOnlineSubtitleAsync(subtitleRevision,
                    () -> runSecondarySourceOrder(media, language, order, index + 1, revision));
            return;
        }
        runSecondarySourceOrder(media, language, order, index + 1, revision);
    }

    void applyPhoneSubtitleStyle(String action, int value) {
        if (action == null) return;
        invalidateSubtitleHub();
        switch (action) {
            case "appearance_refresh" -> {
                reloadUnifiedSubtitleAppearance();
                maybeShowTemporaryAppearancePreviewCue();
                return;
            }
            case "size", "size_set", "color", "text_opacity", "position", "position_set", "background",
                    "bg_color", "bg_opacity", "outline", "outline_thickness", "outline_color",
                    "outline_opacity", "bold", "bold_text", "remove_sdh", "hdr_dimmer" -> {
                CinemaSubtitleAppearancePanel.defaultConfigStyleCallback(this).onAction(action, value);
                reloadUnifiedSubtitleAppearance();
                maybeShowTemporaryAppearancePreviewCue();
                return;
            }
            case "visible" -> {
                subtitleVisible = !subtitleVisible;
                if (secondaryEmbeddedTrack != null) refreshEmbeddedSecondaryCue();
                updateExternalSubtitleNow();
            }
            case "dual_position" -> {
                setLegacySubtitleOrder(Math.max(0, Math.min(2, value)));
                updateCaptionAnchors();
            }
            case "sub_mode" -> {
                if (value == 3) {
                    setLegacySubtitleOrder((UnifiedSubtitleConfig.dualSubPosition(this) + 1) % 3);
                    subtitleVisible = true;
                    updateCaptionAnchors();
                } else {
                    setDualSubtitleMode(Math.max(0, Math.min(2, value)));
                    return;
                }
            }
            case "sub_clear_secondary" -> {
                selectSecondaryEmbeddedSubtitleTrack(-1);
                subDisplayMode = SUB_MODE_PRIMARY;
            }
            case "delay" -> setSubtitleDelayMs(subtitleDelayMs + value);
            case "delay_reset" -> setSubtitleDelayMs(0L);
            case "reset" -> {
                setSubtitleDelayMs(0L);
                CinemaSubtitleAppearancePanel.defaultConfigStyleCallback(this).onAction(action, value);
                reloadUnifiedSubtitleAppearance();
                subtitleVisible = true;
                if (externalSubtitlesEnabled || secondarySubtitlesEnabled) {
                    updateExternalSubtitleNow();
                }
                maybeShowTemporaryAppearancePreviewCue();
            }
        }
        applyAllSubtitleStyles();
        if (externalSubtitlesEnabled && externalSubtitleView != null) {
            if (exoSubtitles != null) exoSubtitles.setVisibility(View.GONE);
            if (videoViewSubtitles != null) videoViewSubtitles.setVisibility(View.GONE);
        }
    }

    private void maybeShowTemporaryAppearancePreviewCue() {
        if (openSubtitleHubControls == null || isLiveChannelPlayback() || !subtitleVisible || !primarySubtitleEnabled) return;
        SubtitleTextView target = externalSubtitlesEnabled ? externalSubtitleView
                : (exoSubtitles != null ? exoSubtitles : videoViewSubtitles);
        if (target == null) return;
        boolean hasBitmap = exoBitmapSubtitles != null && exoBitmapSubtitles.getVisibility() == View.VISIBLE && !bitmapCues.isEmpty();
        boolean hasRealText = !showingAppearancePreviewCue && target.getVisibility() == View.VISIBLE
                && target.getText() != null && !target.getText().toString().isBlank();
        if (hasBitmap || hasRealText) return;
        showingAppearancePreviewCue = true;
        String sample = CinemaUi.arabic(this)
                ? "معاينة حيّة لمظهر الترجمة فوق الفيديو"
                : "Live subtitle appearance preview over video";
        target.setText(sample);
        target.setVisibility(View.VISIBLE);
    }

    private void clearTemporaryAppearancePreviewCue() {
        if (!showingAppearancePreviewCue) return;
        showingAppearancePreviewCue = false;
        if (externalSubtitlesEnabled) {
            updateExternalSubtitleNow();
        } else if (adaptivePlayer != null) {
            renderAdaptiveCueGroup(lastAdaptiveCueGroup, false);
        } else if (videoViewSubtitles != null) {
            videoViewSubtitles.setText(null);
            videoViewSubtitles.setVisibility(View.GONE);
        }
    }

    private void setLegacySubtitleOrder(int order) {
        UnifiedSubtitleConfig.setDualSubPosition(this, order);
        dualSubtitlePosition = UnifiedSubtitleConfig.dualSubtitleOrder(this);
        CinemaSubtitleSyncBridge.onTvSubtitleConfigChanged(this);
    }

    /** Reloads subtitle appearance from UnifiedSubtitleConfig when synced live from Phone or Hub. */
    private void readUnifiedAppearance() {
        var style = UnifiedSubtitleConfig.appearance(this, false);
        currentSubtitleAppearance = style;
        subtitleSizeSp = style.size();
        subtitleColor = style.color();
        subtitleTextOpacity = style.textOpacity();
        subtitleVpos = style.vpos();
        subtitleOpaqueBg = style.opaqueBg();
        subtitleBgColor = style.bgColor();
        subtitleBgOpacity = style.bgOpacity();
        subtitleOutlineLevel = style.outline();
        subtitleOutlineColor = style.outlineColor();
        subtitleOutlineOpacity = style.outlineOpacity();
        subtitleBoldText = style.boldText();
        subtitleRemoveSdh = style.removeSdh();
        subtitleHdrDimmer = style.hdrDimmer();
        dualSubtitlePosition = UnifiedSubtitleConfig.dualSubtitleOrder(this);
    }

    void reloadUnifiedSubtitleAppearance() {
        readUnifiedAppearance();
        boolean wasDualDisabled = !lastDualEnabled && dualSubtitlesAllowed();
        lastDualEnabled = dualSubtitlesAllowed();
        invalidateSubtitleHub();
        if (appliedLibraryTracks) applyConfiguredSubtitleModeOrAuto(false);
        if (!dualSubtitlesAllowed()) {
            closeEmbeddedSecondaryTrack();
            secondarySubtitlesEnabled = false;
            if (secondarySubtitleView != null) secondarySubtitleView.setVisibility(View.GONE);
        } else if (appliedLibraryTracks && (!CinemaTrackChoices.subtitle(this, getIntent().getData(), true)
                .equals(appliedSecondaryChoice) || !com.meedx.providers.UnifiedSubtitleConfig.secondaryLanguage(this)
                .equals(appliedSecondaryLanguage) || !secondarySourceOrder().equals(appliedSecondaryOrder) || wasDualDisabled)) {
            restoreSecondaryChoice(wasDualDisabled);
        } else if (!secondaryCues.isEmpty()) {
            secondarySubtitlesEnabled = true;
            subDisplayMode = SUB_MODE_DUAL;
        }
        updateCaptionAnchors();
        applyAllSubtitleStyles();
        if (adaptivePlayer != null && !externalSubtitlesEnabled) {
            renderAdaptiveCueGroup(lastAdaptiveCueGroup, false);
        }
        if (secondaryEmbeddedTrack != null) refreshEmbeddedSecondaryCue();
        updateExternalSubtitleNow();
    }

    private void applySubtitleViewStyle(com.archos.mediacenter.video.player.SubtitleTextView view) {
        if (view == null) return;
        if (currentSubtitleAppearance == null) readUnifiedAppearance();
        boolean hasText = view.getCompoundDrawables()[1] != null
                || (view.getText() != null && view.getText().toString().trim().length() > 0);
        if (view == externalSubtitleView) {
            boolean showPrimary = ((externalSubtitlesEnabled && !externalCues.isEmpty()) || showingAppearancePreviewCue)
                    && subDisplayMode != SUB_MODE_SECONDARY;
            view.setVisibility(showPrimary && subtitleVisible && hasText ? View.VISIBLE : View.GONE);
        } else if (externalSubtitlesEnabled) {
            view.setVisibility(View.GONE);
        } else {
            view.setVisibility(subtitleVisible && hasText ? View.VISIBLE : View.GONE);
        }
        view.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        view.applyUnifiedAppearance(currentSubtitleAppearance, isHdrVideoActive());
        if (view.getLayoutParams() instanceof FrameLayout.LayoutParams lp) {
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            int margin = subtitleMarginPx();
            if (lp.bottomMargin != margin) {
                lp.bottomMargin = margin;
                view.setLayoutParams(lp);
            }
        }
    }

    private void applySecondarySubtitleViewStyle() {
        if (secondarySubtitleView == null) return;
        var style = com.meedx.providers.UnifiedSubtitleConfig.appearance(this, true);
        secondarySubtitleView.applyUnifiedAppearance(style, isHdrVideoActive());
        if (!subtitleVisible || !dualSubtitlesAllowed()) secondarySubtitleView.setVisibility(View.GONE);
    }

    void setSubtitle(String extension, byte[] data) {
        setSubtitle(extension, data, false);
    }

    void setSubtitle(String extension, byte[] data, boolean isSecondary) {
        setSubtitle(extension, data, isSecondary, "", "", "");
    }

    private void setSubtitle(String extension, byte[] data, boolean isSecondary,
                             String path, String name, String language) {
        if (data == null || data.length == 0) return;
        String resolvedExt = CinemaSubtitleCodec.sniffExtension(data, "." + (extension == null ? "" : extension));
        var parsed = parseExternalCues(resolvedExt, data);
        if (parsed.isEmpty()) return;
        var info = CinemaSubtitleLabels.buildExternalActiveInfo(this, path,
                String.valueOf(getIntent().getData()), language, name);
        invalidateSubtitleHub();
        subtitleVisible = true;
        if (isSecondary) {
            closeEmbeddedSecondaryTrack();
            secondaryExternalSubtitle = info;
            secondaryCues = parsed;
            secondarySubtitlesEnabled = dualSubtitlesAllowed();
            subDisplayMode = secondarySubtitlesEnabled ? SUB_MODE_DUAL : SUB_MODE_PRIMARY;
            applyAllSubtitleStyles();
            updateExternalSubtitleNow();
            progressHandler.removeCallbacks(subtitleTicker);
            progressHandler.post(subtitleTicker);
            if (osdBar != null && osdBar.getVisibility() == View.VISIBLE) scheduleHideOsd();
            return;
        }
        subtitleRevision++;
        lastSubtitleExt = resolvedExt;
        lastSubtitleBytes = data;
        if (playbackFilters != null) playbackFilters.setLoadedSubtitleBytes(data);
        externalCues = parsed;
        primaryExternalSubtitle = info;
        externalSubtitlesEnabled = true;
        subDisplayMode = secondarySubtitlesEnabled ? SUB_MODE_DUAL : SUB_MODE_PRIMARY;
        if (exoSubtitles != null) {
            exoSubtitles.setText(null);
            exoSubtitles.setVisibility(View.GONE);
        }
        if (exoBitmapSubtitles != null) {
            bitmapCues = java.util.Collections.emptyList();
            exoBitmapSubtitles.setCues(bitmapCues);
            exoBitmapSubtitles.setVisibility(View.GONE);
        }
        if (videoViewSubtitles != null) {
            videoViewSubtitles.setText(null);
            videoViewSubtitles.setVisibility(View.GONE);
        }
        if (adaptivePlayer != null) {
            adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters()
                    .buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
                    .build());
        }
        applyAllSubtitleStyles();
        updateExternalSubtitleNow();
        progressHandler.removeCallbacks(subtitleTicker);
        progressHandler.post(subtitleTicker);
        if (osdBar != null && osdBar.getVisibility() == View.VISIBLE) scheduleHideOsd();
    }

    private void loadRemoteSecondarySubtitleAsync(String subUrl) {
        loadRemoteSubtitleAsync(subUrl, true);
    }

    private void applySubtitleOverlayWithoutRestart(String extension, byte[] rawData) {
        setSubtitle(extension, rawData, false);
    }

    private void updateAdaptiveSubtitleText(CharSequence text) {
        if (exoSubtitles == null) return;
        if (exoSubtitles.getCompoundDrawables()[1] != null) exoSubtitles.setCompoundDrawables(null, null, null, null);
        exoSubtitles.setText(text);
        exoSubtitles.setVisibility(subtitleVisible && !externalSubtitlesEnabled
                && !android.text.TextUtils.isEmpty(text) ? View.VISIBLE : View.GONE);
    }

    private void updateExternalSubtitleNow() {
        long posMs = position();
        // +subtitleDelayMs advances (speeds up) subtitle appearance; -subtitleDelayMs delays it
        long lookupMs = posMs + subtitleDelayMs;
        if (posMs < 0 || lookupMs < 0) {
            if (externalSubtitleView != null) {
                externalSubtitleView.setText(null);
                externalSubtitleView.setVisibility(View.GONE);
            }
            if (secondarySubtitleView != null && secondaryEmbeddedTrack == null) {
                secondarySubtitleView.setText(null);
                secondarySubtitleView.setVisibility(View.GONE);
            }
            return;
        }
        String primaryTxt = (externalSubtitlesEnabled && !externalCues.isEmpty() && subDisplayMode != SUB_MODE_SECONDARY)
                ? findActiveCueText(externalCues, lookupMs) : null;
        String secondaryTxt = (secondarySubtitlesEnabled && !secondaryCues.isEmpty() && subDisplayMode != SUB_MODE_PRIMARY)
                ? findActiveCueText(secondaryCues, lookupMs) : null;

        if (externalSubtitleView != null) {
            if (primaryTxt != null && !primaryTxt.isEmpty()) {
                showingAppearancePreviewCue = false;
            }
            if (!showingAppearancePreviewCue || openSubtitleHubControls == null) {
                externalSubtitleView.setText(primaryTxt);
                boolean showP = subtitleVisible && primaryTxt != null && !primaryTxt.isEmpty();
                externalSubtitleView.setVisibility(showP ? View.VISIBLE : View.GONE);
            }
        }
        if (secondarySubtitleView != null && secondaryEmbeddedTrack == null) {
            secondarySubtitleView.setText(secondaryTxt);
            boolean showS = subtitleVisible && secondaryTxt != null && !secondaryTxt.isEmpty();
            secondarySubtitleView.setVisibility(showS ? View.VISIBLE : View.GONE);
        }
    }

    private String findActiveCueText(java.util.List<ExternalCue> cues, long lookupMs) {
        StringBuilder sb = null;
        for (int i = 0; i < cues.size(); i++) {
            ExternalCue c = cues.get(i);
            if (c.startMs() > lookupMs) break;
            if (lookupMs <= c.endMs() && !c.text().isEmpty()) {
                if (playbackFilters != null) playbackFilters.observeSubtitle(c.text(),
                        c.startMs() - subtitleDelayMs, c.endMs() - subtitleDelayMs);
                String text = subtitleRemoveSdh ? CinemaSubtitleText.stripSdhCues(c.text()) : c.text();
                if (!text.isEmpty()) {
                    if (sb == null) sb = new StringBuilder(text);
                    else sb.append('\n').append(text);
                }
            }
        }
        return sb != null ? sb.toString() : null;
    }

    private static java.util.List<ExternalCue> parseExternalCues(String extension, byte[] rawData) {
        if (rawData == null || rawData.length == 0) return java.util.Collections.emptyList();
        String text = new String(rawData, java.nio.charset.StandardCharsets.UTF_8)
                .replace("\r\n", "\n").replace('\r', '\n');
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
        if (com.archos.mediacenter.video.player.CinemaSubtitleText.isEntirelyStoryboardVtt(text)) {
            return java.util.Collections.emptyList();
        }
        var cues = new java.util.ArrayList<ExternalCue>();
        if ("ass".equals(extension) || "ssa".equals(extension) || text.contains("Dialogue:")) {
            for (String rawLine : text.split("\n")) {
                String line = rawLine.trim();
                if (!line.regionMatches(true, 0, "Dialogue:", 0, 9)) continue;
                String[] parts = line.substring(9).split(",", 10);
                if (parts.length < 10) continue;
                long start = parseAssTimeMs(parts[1].trim());
                long end = parseAssTimeMs(parts[2].trim());
                String body = CinemaSubtitleText.displayText(parts[9]).trim();
                if (start >= 0 && end >= start && !body.isEmpty()) {
                    cues.add(new ExternalCue(start, end, body));
                }
            }
            if (!cues.isEmpty()) {
                cues.sort(java.util.Comparator.comparingLong(ExternalCue::startMs));
                return cues;
            }
        }
        var timeLinePattern = java.util.regex.Pattern.compile(
                "(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})[.,](\\d{1,3})\\s*-->\\s*(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})[.,](\\d{1,3})");
        String[] lines = text.split("\n");
        int i = 0;
        while (i < lines.length) {
            String line = lines[i].trim();
            var m = timeLinePattern.matcher(line);
            if (!m.find()) {
                i++;
                continue;
            }
            long start = parseSrtVttGroupMs(m.group(1), m.group(2), m.group(3), m.group(4));
            long end = parseSrtVttGroupMs(m.group(5), m.group(6), m.group(7), m.group(8));
            i++;
            StringBuilder body = new StringBuilder();
            while (i < lines.length) {
                String content = lines[i].trim();
                if (content.isEmpty()) break;
                if (timeLinePattern.matcher(content).find()) break;
                if (content.matches("^\\d+$") && i + 1 < lines.length
                        && timeLinePattern.matcher(lines[i + 1].trim()).find()) {
                    break;
                }
                String cleaned = CinemaSubtitleText.displayText(content).replaceAll("<[^>]+>", "")
                        .replace("&amp;", "&").replace("&lt;", "<")
                        .replace("&gt;", ">").replace("&nbsp;", " ")
                        .trim();
                if (!cleaned.isEmpty()) {
                    if (body.length() > 0) body.append('\n');
                    body.append(cleaned);
                }
                i++;
            }
            if (start >= 0 && end >= start && body.length() > 0) {
                cues.add(new ExternalCue(start, end, body.toString()));
            }
        }
        cues.sort(java.util.Comparator.comparingLong(ExternalCue::startMs));
        return cues;
    }

    private static long parseSrtVttGroupMs(String hrsStr, String minsStr, String secsStr, String msStr) {
        long h = hrsStr != null ? Long.parseLong(hrsStr) : 0L;
        long m = Long.parseLong(minsStr);
        long s = Long.parseLong(secsStr);
        long ms = Long.parseLong(msStr);
        if (msStr.length() == 1) ms *= 100L;
        else if (msStr.length() == 2) ms *= 10L;
        return ((h * 3600L + m * 60L + s) * 1000L) + ms;
    }

    private static long parseAssTimeMs(String raw) {
        var m = java.util.regex.Pattern.compile("(\\d{1,2}):(\\d{2}):(\\d{2})[.,](\\d{2,3})").matcher(raw);
        if (!m.find()) return -1L;
        long h = Long.parseLong(m.group(1));
        long mins = Long.parseLong(m.group(2));
        long s = Long.parseLong(m.group(3));
        String frac = m.group(4);
        long ms = frac.length() == 2 ? Long.parseLong(frac) * 10L : Long.parseLong(frac);
        return ((h * 3600L + mins * 60L + s) * 1000L) + ms;
    }

    private void loadChapterMetadata(androidx.media3.common.Tracks tracks) {
        if (playbackFilters == null) return;
        for (var group : tracks.getGroups()) {
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSelected(i)) playbackFilters.addChapterMetadata(group.getTrackFormat(i).metadata);
            }
        }
    }

    @Override public void finish() {
        if (!isFinishing()) {
            final String resultKey = com.archos.mediacenter.video.utils.PlayUtils.EXTRA_EPISODE_RESULT;
            final String indexKey = com.archos.mediacenter.video.utils.PlayUtils.EXTRA_EPISODE_INDEX;
            if (getIntent().getBooleanExtra(resultKey, false)) {
                int index = getIntent().getIntExtra(indexKey, -1);
                long[] ids = getIntent().getLongArrayExtra(com.archos.mediacenter.video.utils.PlayUtils.EXTRA_EPISODE_IDS);
                if (ids != null && index >= 0 && index < ids.length) {
                    int total = duration();
                    int elapsed = position();
                    if (total > 0 && elapsed > 0) {
                        long bookmark = elapsed * 100L >= total * 85L
                                ? com.archos.mediacenter.video.player.PlayerActivity.LAST_POSITION_END : elapsed;
                        CinemaMediaTime.rememberState(ids[index], getIntent().getData(), total, bookmark);
                    }
                    setResult(RESULT_OK, new Intent().putExtra("current_episode_id", ids[index]).putExtra(indexKey, index));
                }
            }
        }
        super.finish();
    }

    @Override protected void onStart() {
        super.onStart();
        activityStopped = false;
        var filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screenReceiver, filter);
        }
    }

    private boolean isScreenInteractive() {
        android.os.PowerManager power = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        return power == null || power.isInteractive();
    }

    private void setAdaptiveSurfaceAttached(boolean attached) {
        // This activity owns its video surface directly to support rotation and FIT layout.
        if (adaptiveSurface instanceof TextureView texture) {
            if (attached) adaptivePlayer.setVideoTextureView(texture);
            else adaptivePlayer.clearVideoTextureView(texture);
        } else if (adaptiveSurface instanceof SurfaceView surface) {
            if (attached) adaptivePlayer.setVideoSurfaceView(surface);
            else adaptivePlayer.clearVideoSurfaceView(surface);
        }
    }

    private void applyAdaptiveDisplayMode() {
        if (displayModeRequestedForMedia || adaptivePlayer == null || playbackSuspended) return;
        var format = adaptivePlayer.getVideoFormat();
        if (format != null) {
            displayModeRequestedForMedia = CinemaEngineBoundary.applyDisplayMode(
                    getWindow(), format.frameRate, rawVideoWidth, rawVideoHeight);
        }
    }

    private void suspendPlayback() {
        if (playbackSuspended || (adaptivePlayer == null && video == null)) return;
        playbackSuspended = true;
        suspendedPositionMs = position();
        suspendedLive = isLiveChannelPlayback();
        resumeAfterSuspend = adaptivePlayer != null ? adaptivePlayer.getPlayWhenReady() : video.isPlaying();
        saveStreamProgressAsync(false);
        if (pendingRetryRunnable != null) {
            progressHandler.removeCallbacks(pendingRetryRunnable);
            pendingRetryRunnable = null;
        }
        progressHandler.removeCallbacks(channelWatchdog);
        progressHandler.removeCallbacks(subtitleTicker);
        progressHandler.removeCallbacks(refreshPausedSubtitleTiming);
        if (adaptivePlayer != null) {
            adaptivePlayer.pause();
            setAdaptiveSurfaceAttached(false);
            Uri source = getIntent().getData();
            String scheme = source == null ? null : source.getScheme();
            if (libraryProxy != null || localTorrent != null
                    || scheme != null && !"file".equalsIgnoreCase(scheme) && !"content".equalsIgnoreCase(scheme)) {
                adaptivePlayer.stop();
            }
            var attributes = getWindow().getAttributes();
            attributes.preferredDisplayModeId = originalDisplayModeId;
            getWindow().setAttributes(attributes);
            displayModeRequestedForMedia = false;
        } else {
            video.pause();
        }
        keepScreenOn(false);
    }

    private void seekAdaptiveExactly(long positionMs) {
        adaptivePlayer.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT);
        adaptivePlayer.seekTo(positionMs);
        if (libraryProxy != null) {
            adaptivePlayer.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC);
        }
    }

    private void resumeSuspendedPlayback() {
        if (nativeAudioOpen || !isScreenInteractive() || !playbackSuspended || isFinishing()
                || (adaptivePlayer == null && video == null)) return;
        playbackSuspended = false;
        if (adaptivePlayer != null) {
            setAdaptiveSurfaceAttached(true);
            if (suspendedLive) {
                if (adaptivePlayer.getPlaybackState() == androidx.media3.common.Player.STATE_IDLE) {
                    adaptivePlayer.seekToDefaultPosition();
                }
            } else {
                seekAdaptiveExactly(Math.max(0L, suspendedPositionMs));
            }
            if (adaptivePlayer.getPlaybackState() == androidx.media3.common.Player.STATE_IDLE
                    || adaptivePlayer.getPlayerError() != null) {
                adaptivePlayer.prepare();
            }
            applyAdaptiveDisplayMode();
            if (resumeAfterSuspend) adaptivePlayer.play();
        } else {
            if (!suspendedLive) video.seekTo((int) Math.max(0L, Math.min(Integer.MAX_VALUE, suspendedPositionMs)));
            if (resumeAfterSuspend) video.start();
        }
        resumeAfterSuspend = false;
        if (externalSubtitlesEnabled || secondarySubtitlesEnabled) {
            progressHandler.removeCallbacks(subtitleTicker);
            progressHandler.post(subtitleTicker);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("native_audio_open", nativeAudioOpen);
        if (playbackSuspended) {
            state.putLong(STATE_SUSPENDED_POSITION, suspendedLive ? -1L : suspendedPositionMs);
            state.putBoolean(STATE_RESUME_PLAYBACK, resumeAfterSuspend);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        activityResumed = true;
        updatePauseHud();
        scheduleHideOsd();
        if (performanceHud != null) performanceHud.setResumed(true);
        if (nativeAudioOpen || isFinishing()) return;
        resumeSuspendedPlayback();
        if (isFinishing() || isLiveChannelPlayback() || playbackSuspended) return;
        if (playbackFilters == null) {
            playbackFilters = new CinemaPlaybackFilters(this, this::position, this::duration,
                    () -> playing() && !live(),
                    target -> seekInternal(target, false),
                    muted -> {
                        float vol = muted ? 0f : 1f;
                        if (adaptivePlayer != null) adaptivePlayer.setVolume(vol);
                        else if (player != null) {
                            try { player.setVolume(vol, vol); } catch (Exception ignored) {}
                        }
                    });
        }
        playbackFilters.setMedia(getIntent().getData(), getIntent().getLongExtra("cinema_filter_video_id", -1), getIntent());
        if (lastSubtitleBytes != null && lastSubtitleBytes.length > 0) {
            playbackFilters.setLoadedSubtitleBytes(lastSubtitleBytes);
        }
        playbackFilters.resume();
        if (adaptivePlayer != null) loadChapterMetadata(adaptivePlayer.getCurrentTracks());
        reloadUnifiedSubtitleAppearance();
        if (resumePlaybackOnReturn) {
            resumePlaybackOnReturn = false;
            if (adaptivePlayer != null) adaptivePlayer.play();
            else if (video != null) video.start();
        }
        if (externalSubtitlesEnabled || secondarySubtitlesEnabled) {
            updateExternalSubtitleNow();
            progressHandler.removeCallbacks(subtitleTicker);
            progressHandler.post(subtitleTicker);
        }
    }

    @Override protected void onPause() {
        activityResumed = false;
        updatePauseHud();
        if (performanceHud != null) performanceHud.setResumed(false);
        if (!isScreenInteractive()) suspendPlayback();
        if (playbackFilters != null) playbackFilters.pause();
        saveStreamProgressAsync(false);
        super.onPause();
    }

    @Override protected void onStop() {
        activityStopped = true;
        suspendPlayback();
        unregisterReceiver(screenReceiver);
        remoteSeek.cancel();
        if (pauseHud != null) pauseHud.hide();
        progressHandler.removeCallbacks(periodicProgressSave);
        progressHandler.removeCallbacks(subtitleTicker);
        progressHandler.removeCallbacks(hideOsd);
        if (pendingRetryRunnable != null) {
            progressHandler.removeCallbacks(pendingRetryRunnable);
            pendingRetryRunnable = null;
        }
        saveStreamProgressAsync(false);
        keepScreenOn(false);
        updateMediaSessionState(PlaybackStateCompat.STATE_STOPPED);
        abandonVideoAudioFocus();
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (subtitleTimingOverlay != null) subtitleTimingOverlay.dismiss();
        progressHandler.removeCallbacksAndMessages(null);
        saveStreamProgressAsync(false);
        progressIo.shutdown();
        subtitleIo.shutdownNow();
        keepScreenOn(false);
        abandonVideoAudioFocus();
        updateMediaSessionState(PlaybackStateCompat.STATE_NONE);
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
            mediaSession = null;
        }
        if (torrentPreparation != null) torrentPreparation.dismiss();
        closeEmbeddedSecondaryTrack();
        if (adaptivePlayer != null) adaptivePlayer.release();
        else if (video != null) video.stopPlayback();
        if (libraryProxy != null) libraryProxy.close();
        if (localTorrent != null) localTorrent.release();
        super.onDestroy();
    }
}
