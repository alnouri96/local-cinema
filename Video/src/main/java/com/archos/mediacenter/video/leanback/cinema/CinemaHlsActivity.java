package com.archos.mediacenter.video.leanback.cinema;

import com.archos.mediacenter.video.player.CinemaSubtitleText;
import com.archos.mediacenter.video.player.CinemaDpadSeek;

import android.app.Activity;
import android.content.Intent;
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
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;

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

    private record LiveCandidate(String url, String label, String format, Bundle headers) {}
    private final java.util.List<LiveCandidate> liveCandidates = new java.util.ArrayList<>();
    private int activeLiveCandidateIndex = 0;
    private int lastPreferredDisplayModeId;
    private boolean displayModeRequestedForMedia;
    private int liveStreamMode = LIVE_MODE_AUTO;
    private TextView osdLiveSourceButton;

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
    private TextView osdRotateButton;
    private TextView osdSpeedButton;
    private TextView osdPlayPauseButton;
    private TextView osdSubtitleButton;
    private boolean appliedSavedAudio;
    private TextView osdLiveBadge;
    private androidx.media3.exoplayer.ExoPlayer adaptivePlayer;
    private android.media.MediaPlayer player;
    private com.archos.mediacenter.video.player.SubtitleTextView videoViewSubtitles;
    private com.archos.mediacenter.video.player.SubtitleTextView exoSubtitles;
    private androidx.media3.ui.SubtitleView exoBitmapSubtitles;
    private com.archos.mediacenter.video.player.SubtitleTextView externalSubtitleView;
    private com.archos.mediacenter.video.player.SubtitleTextView secondarySubtitleView;
    private LinearLayout osdBar;
    private FrameLayout rootContainer;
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
    private TextView liveChannelStatus;
    private final Runnable channelWatchdog = () -> handleAdaptiveError(null);

    boolean isCatalogChannel() {
        return getIntent().getBooleanExtra(LIVE_CHANNEL, false);
    }

    private boolean isLiveChannelPlayback() {
        if (isCatalogChannel()) return true;
        Intent i = getIntent();
        if (i != null) {
            String mt = i.getStringExtra("media_type");
            if (mt != null) {
                String m = mt.trim().toLowerCase(java.util.Locale.ROOT);
                if ("tv".equals(m) || "live".equals(m) || "channel".equals(m) || "channels".equals(m)
                        || "sport".equals(m) || "sports".equals(m) || "iptv".equals(m) || "radio".equals(m)) {
                    return true;
                }
            }
            if (i.getBooleanExtra("is_live_cast", false)) return true;
        }
        return false;
    }
    private Runnable pendingRetryRunnable;
    private String currentFormat;
    private final CinemaRemoteSeek remoteSeek = new CinemaRemoteSeek(progressHandler, this::seek);
    private static final int HUD_TEXT_COLOR = 0xFFE6E6E6;
    private android.widget.TextClock seekClock;
    private TextView seekTitle;
    private String seekLabel = "";
    private LinearLayout seekHud;
    private android.widget.ProgressBar seekBar;
    private TextView seekTime;
    private long seekHudUntil;
    private final Runnable updateSeekHud = new Runnable() {
        @Override public void run() {
            if (seekHud == null || seekHud.getVisibility() != View.VISIBLE) return;
            if (android.os.SystemClock.uptimeMillis() >= seekHudUntil) {
                hideSeekHud();
                return;
            }
            updateSeekTime(remoteSeek.targetOr(position()));
            progressHandler.postDelayed(this, 250);
        }
    };
    private boolean playbackStarted;
    private CinemaTorrentStream localTorrent;
    private androidx.appcompat.app.AlertDialog torrentPreparation;
    private String currentAudioUrl;
    private String currentCastId = "";
    private float subtitleSizeSp = 20f;
    private int subtitleColor = com.meedx.providers.UnifiedSubtitleConfig.DEFAULT_TEXT_COLOR;
    private int subtitleBottomMarginDp = 32;
    private boolean subtitleOpaqueBg = false;
    private int subtitleBgOpacity = 70;
    private int subtitleOutlineLevel = 0;
    private int subtitleOutlineColor = android.graphics.Color.BLACK;
    private boolean subtitleVisible = true;
    private volatile boolean primarySubtitleEnabled = true;
    private String primarySubtitleFileLabel = "";
    private final CinemaSubtitleHubDialog.FontDocumentPicker subtitleFontPicker =
            new CinemaSubtitleHubDialog.FontDocumentPicker(this);
    private volatile long subtitleDelayMs = 0L;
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
    private LinearLayout bottomSubtitleStack;
    private LinearLayout topSubtitleStack;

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

    private boolean isLiveCast() {
        Intent i = getIntent();
        if (i == null) return false;
        if (i.getBooleanExtra("is_live_cast", false)
                || i.getBooleanExtra("exclude_from_history", false)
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
        if (!playbackStarted && !playing()) return;
        if (live() || isLiveCast()) return;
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
        if (pendingResumeApplied || live() || isLiveCast() || getIntent() == null) return;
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
                    if (!isDestroyed() && !isFinishing()) {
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
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        var defaultPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this);
        CinemaSubtitleSyncBridge.ensureBootstrapped(this);
        readUnifiedAppearance();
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
        videoViewSubtitles.setTextColor(subtitleColor);
        videoViewSubtitles.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        videoViewSubtitles.setTextSize(subtitleSizeSp);
        videoViewSubtitles.setMaxWidth(Math.max(CinemaUi.dp(this, 260),
                getResources().getDisplayMetrics().widthPixels - CinemaUi.dp(this, 48)));
        videoViewSubtitles.setSubtitleBackground(subtitleOpaqueBg, subtitleBgOpacity);
        videoViewSubtitles.setOutline(subtitleOutlineLevel, subtitleOutlineColor);
        videoViewSubtitles.setVisibility(View.GONE);
        var position = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        position.bottomMargin = subtitleMarginPx();
        root.addView(videoViewSubtitles, position);
        attachExternalSubtitleOverlay(root);
        attachOsdBar(root);
        setContentView(root);
        initMediaSession();
        video.setOnPreparedListener(prepared -> {
            CinemaLinkServer.playbackChanged();
            player = prepared;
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
                String text = cue == null ? null : CinemaSubtitleText.displayText(cue.getText());
                if (playbackFilters != null) playbackFilters.observeSubtitle(text, -1, -1);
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
            if (subUrl != null && !subUrl.isEmpty()) {
                loadRemoteSubtitleAsync(subUrl, false);
            }
            String sub2Url = getIntent().getStringExtra("secondary_subtitle_url");
            if (sub2Url != null && !sub2Url.isEmpty()) {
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
        video.start();
    }

    private void attachOsdBar(FrameLayout root) {
        float d = getResources().getDisplayMetrics().density;
        osdBar = new LinearLayout(this);
        osdBar.setOrientation(LinearLayout.HORIZONTAL);
        osdBar.setGravity(Gravity.CENTER);
        osdBar.setPadding(Math.round(14 * d), Math.round(10 * d), Math.round(14 * d), Math.round(10 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xe618181d);
        bg.setCornerRadius(16 * d);
        bg.setStroke(Math.round(1.5f * d), 0xffe5b94c);
        osdBar.setBackground(bg);
        osdBar.setVisibility(View.GONE);

        boolean ar = CinemaUi.arabic(this);
        osdLiveBadge = CinemaUi.text(this, 13, true);
        osdLiveBadge.setText(ar ? "● مباشر" : "● LIVE");
        osdLiveBadge.setTextColor(0xffff6b6b);
        osdLiveBadge.setPadding(Math.round(12 * d), Math.round(6 * d), Math.round(12 * d), Math.round(6 * d));
        osdLiveBadge.setBackground(CinemaUi.rounded(0x33ef4444, Math.round(10 * d), 0x88ef4444));
        var liveBadgeLp = new LinearLayout.LayoutParams(-2, -2);
        liveBadgeLp.setMarginEnd(Math.round(8 * d));
        osdLiveBadge.setVisibility(View.GONE);
        osdBar.addView(osdLiveBadge, liveBadgeLp);

        osdPlayPauseButton = osdButton(osdPlayPauseLabel(), this::toggle);
        osdBar.addView(osdPlayPauseButton);
        if (CinemaLibraryPlayback.hasNeighbor(getIntent(), -1)) osdBar.addView(osdButton(
                ar ? "السابقة" : "Previous", () -> CinemaLibraryPlayback.advance(this, -1)));
        if (CinemaLibraryPlayback.hasNeighbor(getIntent(), 1)) osdBar.addView(osdButton(
                ar ? "التالية" : "Next", () -> CinemaLibraryPlayback.advance(this, 1)));
        osdLiveSourceButton = osdButton(osdLiveSourceLabel(ar), this::openLiveSourceMenuFromOsd);
        osdLiveSourceButton.setVisibility(liveCandidates.size() > 1 ? View.VISIBLE : View.GONE);
        osdBar.addView(osdLiveSourceButton);
        osdSubtitleButton = osdButton(ar ? "💬 الترجمة" : "💬 Subtitles", this::openSubtitleMenuFromRemote);
        osdBar.addView(osdSubtitleButton);
        osdBar.addView(osdButton(ar ? "الصوت" : "Audio", this::openAudioTracks));
        osdRotateButton = osdButton(osdRotateLabel(ar), this::cycleManualRotationFromOsd);
        osdBar.addView(osdRotateButton);
        osdSpeedButton = osdButton(osdSpeedLabel(ar), this::openSpeedMenuFromOsd);
        osdBar.addView(osdSpeedButton);
        if (!isLiveChannelPlayback() && !"audio".equals(getIntent().getStringExtra("media_type"))) {
            for (CinemaPlaybackOption option : CinemaPlaybackOption.values()) {
                String prefix = option == CinemaPlaybackOption.FAMILY_WATCH ? "🛡 " : "⏭ ";
                TextView button = osdButton(prefix + getString(option.title), () -> {
                    option.toggle(this);
                    refreshOsdLabels();
                    Toast.makeText(this,
                            getString(option.title) + ": " + option.state(this),
                            Toast.LENGTH_SHORT).show();
                });
                button.setEnabled(option.available());
                button.setAlpha(option.available() ? 1f : 0.48f);
                button.setTag(option);
                osdBar.addView(button);
            }
        }
        refreshOsdLabels();

        var lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Math.round(72 * d);
        android.widget.HorizontalScrollView toolbarViewport = new android.widget.HorizontalScrollView(this);
        toolbarViewport.setHorizontalScrollBarEnabled(false);
        toolbarViewport.setFocusable(false);
        toolbarViewport.setFillViewport(false);
        toolbarViewport.addView(osdBar);
        root.addView(toolbarViewport, lp);
        attachSeekHud(root);
        updateLiveControlsVisibility();
    }

    private void openAudioTracks() {
        var choices = new java.util.ArrayList<CinemaPreferredAudio.Track>();
        if (adaptivePlayer != null) {
            int ordinal = 0;
            for (var group : adaptivePlayer.getCurrentTracks().getGroups()) {
                if (group.getType() != androidx.media3.common.C.TRACK_TYPE_AUDIO) continue;
                for (int i = 0; i < group.length; i++) {
                    final int index = i;
                    final int trackNumber = ordinal++;
                    var format = group.getTrackFormat(i);
                    String language = format.language == null || format.language.isBlank()
                            ? CinemaUi.label(this, "لغة غير معروفة", "Unknown language")
                            : CinemaPreferredAudio.displayName(this, format.language);
                    String codec = format.codecs != null ? format.codecs : format.sampleMimeType;
                    String label = language + (codec == null ? "" : " · " + codec)
                            + (format.channelCount > 0 ? " · " + format.channelCount
                                + CinemaUi.label(this, " قناة", " ch") : "");
                    choices.add(new CinemaPreferredAudio.Track(label, group.isTrackSelected(i), () -> {
                        if (selectAudio(group, index)) CinemaTrackChoices.audio(this, getIntent().getData(), trackNumber);
                        scheduleHideOsd();
                    }));
                }
            }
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
                                Toast.makeText(this, CinemaUi.label(this, "مسار صوت غير مدعوم",
                                        "Unsupported audio track"), Toast.LENGTH_SHORT).show();
                            }
                        }));
            }
        }
        progressHandler.removeCallbacks(hideOsd);
        CinemaPreferredAudio.showTracks(this, choices, () -> {
            if (adaptivePlayer == null) return;
            adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters().buildUpon()
                    .setPreferredAudioLanguages(CinemaPreferredAudio.languages(this)).build());
        });
        scheduleHideOsd();
    }

    private void restoreVideoViewAudio(android.media.MediaPlayer media) {
        int saved = CinemaTrackChoices.audio(this, getIntent().getData());
        if (saved < 0) return;
        var tracks = media.getTrackInfo();
        for (int index = 0; index < tracks.length; index++) {
            if (tracks[index].getTrackType() != android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) continue;
            if (saved-- == 0) {
                try { media.selectTrack(index); } catch (RuntimeException ignored) {}
                return;
            }
        }
    }

    private void applySavedAudio(androidx.media3.common.Tracks tracks) {
        int saved = CinemaTrackChoices.audio(this, getIntent().getData());
        if (saved < 0) return;
        for (var group : tracks.getGroups()) {
            if (group.getType() != androidx.media3.common.C.TRACK_TYPE_AUDIO) continue;
            if (saved < group.length) {
                selectAudio(group, saved);
                return;
            }
            saved -= group.length;
        }
    }

    private boolean selectAudio(androidx.media3.common.Tracks.Group group, int index) {
        if (adaptivePlayer == null) return false;
        if (!group.isTrackSupported(index)) {
            Toast.makeText(this, CinemaUi.label(this, "ترميز صوت غير مدعوم", "Unsupported audio codec"), Toast.LENGTH_SHORT).show();
            return false;
        }
        adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters().buildUpon()
                .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(group.getMediaTrackGroup(), index))
                .build());
        return true;
    }

    private void updateLiveControlsVisibility() {
        boolean isLive = isLiveChannelPlayback();
        int seekVis = isLive ? View.GONE : View.VISIBLE;
        if (osdSpeedButton != null) {
            osdSpeedButton.setVisibility(seekVis);
            osdSpeedButton.setFocusable(!isLive);
            osdSpeedButton.setEnabled(!isLive);
        }
        if (osdSubtitleButton != null) {
            osdSubtitleButton.setVisibility(seekVis);
            osdSubtitleButton.setFocusable(!isLive);
            osdSubtitleButton.setEnabled(!isLive);
        }
        if (osdLiveBadge != null) {
            osdLiveBadge.setVisibility(isLive ? View.VISIBLE : View.GONE);
        }
        if (isLive) {
            if (seekHud != null) {
                progressHandler.removeCallbacks(updateSeekHud);
                hideSeekHud();
            }
            if (externalSubtitleView != null) externalSubtitleView.setVisibility(View.GONE);
            if (secondarySubtitleView != null) secondarySubtitleView.setVisibility(View.GONE);
            if (exoSubtitles != null) exoSubtitles.setVisibility(View.GONE);
            if (exoBitmapSubtitles != null) exoBitmapSubtitles.setVisibility(View.GONE);
            if (videoViewSubtitles != null) videoViewSubtitles.setVisibility(View.GONE);
        }
    }

    private void attachSeekHud(FrameLayout root) {
        seekHud = new LinearLayout(this);
        seekHud.setOrientation(LinearLayout.VERTICAL);
        seekHud.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        seekHud.setPadding(CinemaUi.dp(this, 16), CinemaUi.dp(this, 6),
                CinemaUi.dp(this, 16), CinemaUi.dp(this, 10));
        seekHud.setBackground(CinemaUi.rounded(0xe618181d, CinemaUi.dp(this, 12), 0xff544026));
        seekHud.setVisibility(View.GONE);
        seekTime = CinemaUi.text(this, 14, true);
        seekTime.setGravity(Gravity.CENTER);
        seekTime.setTextColor(HUD_TEXT_COLOR);
        seekTime.setTextDirection(View.TEXT_DIRECTION_LTR);
        seekHud.addView(seekTime, new LinearLayout.LayoutParams(-1, -2));
        seekBar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        seekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffe5a93b));
        seekBar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        seekHud.addView(seekBar, new LinearLayout.LayoutParams(-1, CinemaUi.dp(this, 10)));
        var size = new FrameLayout.LayoutParams(Math.min(CinemaUi.dp(this, 420),
                getResources().getDisplayMetrics().widthPixels * 3 / 4), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        size.bottomMargin = CinemaUi.dp(this, 2);
        root.addView(seekHud, size);

        seekTitle = CinemaUi.text(this, 16, false);
        seekTitle.setSingleLine(true);
        seekTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        seekTitle.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        seekTitle.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        seekTitle.setLayoutDirection(CinemaUi.arabic(this) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        seekTitle.setTextColor(HUD_TEXT_COLOR);
        seekTitle.setShadowLayer(3, 1, 1, android.graphics.Color.BLACK);
        var titlePosition = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        titlePosition.leftMargin = titlePosition.rightMargin = CinemaUi.dp(this, 112);
        titlePosition.topMargin = CinemaUi.dp(this, 12);
        root.addView(seekTitle, titlePosition);

        seekClock = new android.widget.TextClock(this);
        seekClock.setTextColor(HUD_TEXT_COLOR);
        seekClock.setTextSize(16);
        seekClock.setShadowLayer(3, 1, 1, android.graphics.Color.BLACK);
        var clockPosition = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.RIGHT);
        clockPosition.leftMargin = clockPosition.rightMargin = CinemaUi.dp(this, 20);
        clockPosition.topMargin = CinemaUi.dp(this, 12);
        root.addView(seekClock, clockPosition);

        seekClock.setVisibility(View.GONE);
        seekTitle.setVisibility(View.GONE);
    }

    private void updateSeekTime(int position) {
        int duration = duration();
        if (duration <= 0) return;
        seekBar.setMax(duration);
        seekBar.setProgress(position);
        seekTime.setText(seekLabel + android.text.format.DateUtils.formatElapsedTime(position / 1000L) + " / "
                + android.text.format.DateUtils.formatElapsedTime(duration / 1000L) + "    -"
                + android.text.format.DateUtils.formatElapsedTime((duration - position) / 1000L));
    }

    private boolean seekFromRemote(KeyEvent event) {
        if (seekHud == null || isLiveChannelPlayback()) return false;
        if (CinemaDpadSeek.isHorizontal(event.getKeyCode()) && osdBar != null
                && osdBar.getVisibility() == View.VISIBLE && osdBar.hasFocus()) return false;
        int duration = duration();
        if (live() || duration <= 0 || (adaptivePlayer != null && !adaptivePlayer.isCurrentMediaItemSeekable())) return false;
        if (event.getAction() == KeyEvent.ACTION_UP) return true;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;

        int digit = CinemaRemoteSeek.digit(event.getKeyCode());
        if (digit >= 0) {
            if (event.getRepeatCount() > 0) return true;
            remoteSeek.cancel();
            int target = (int) ((long) duration * digit / 10);
            seek(target);
            showSeekHud(target, digit * 10 + "% • ");
        } else {
            int delta = remoteSeek.step(event, position(), duration);
            int secs = Math.abs(delta) / 1000;
            showSeekHud(remoteSeek.targetOr(position()), (delta < 0 ? "−" : "+")
                    + (secs >= 60 ? secs / 60 + "m" : secs + "s") + " • ");
        }
        return true;
    }

    private void hideSeekHud() {
        if (seekHud != null) seekHud.setVisibility(View.GONE);
        if (seekClock != null) seekClock.setVisibility(View.GONE);
        if (seekTitle != null) seekTitle.setVisibility(View.GONE);
        applyAllSubtitleStyles();
    }

    private void showSeekHud(int target, String label) {
        if (seekHud == null) return;
        seekLabel = label;
        seekTitle.setText(getIntent().getStringExtra("title"));
        seekTitle.setVisibility(View.VISIBLE);
        seekTitle.bringToFront();
        seekClock.setVisibility(View.VISIBLE);
        seekClock.bringToFront();
        seekHudUntil = android.os.SystemClock.uptimeMillis() + 1500;
        seekHud.setVisibility(View.VISIBLE);
        seekHud.bringToFront();
        applyAllSubtitleStyles();
        updateSeekTime(target);
        progressHandler.removeCallbacks(updateSeekHud);
        progressHandler.postDelayed(updateSeekHud, 250);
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
        CinemaUi.dialog(this)
                .setTitle(ar ? "مصادر القناة" : "Channel Sources")
                .setItems(items, (d, which) -> {
                    if (which >= 0 && which < liveCandidates.size() && which != activeLiveCandidateIndex) {
                        switchLiveCandidate(which, LIVE_MODE_AUTO);
                    }
                })
                .setNegativeButton(R.string.addon_back, null)
                .show();
    }

    private String osdRotateLabel(boolean ar) {
        if (manualRotationDegrees == 0) return ar ? "⟳ تدوير" : "⟳ Rotate";
        return "⟳ " + manualRotationDegrees + "°";
    }

    private String osdSpeedLabel(boolean ar) {
        if (currentSpeedPercent == 100) return ar ? "⚡ السرعة" : "⚡ Speed";
        return "⚡ " + ((currentSpeedPercent % 10 == 0)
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

    void refreshOsdLabels() {
        boolean ar = CinemaUi.arabic(this);
        if (osdPlayPauseButton != null) {
            osdPlayPauseButton.setText(osdPlayPauseLabel());
        }
        if (osdLiveSourceButton != null) {
            osdLiveSourceButton.setText(osdLiveSourceLabel(ar));
            osdLiveSourceButton.setVisibility(liveCandidates.size() > 1 ? View.VISIBLE : View.GONE);
        }
        if (osdRotateButton != null) osdRotateButton.setText(osdRotateLabel(ar));
        if (osdSpeedButton != null) osdSpeedButton.setText(osdSpeedLabel(ar));
        if (osdBar != null) {
            for (CinemaPlaybackOption option : CinemaPlaybackOption.values()) {
                TextView button = osdBar.findViewWithTag(option);
                if (button != null) {
                    String prefix = option == CinemaPlaybackOption.FAMILY_WATCH ? "🛡 " : "⏭ ";
                    button.setText(prefix + getString(option.title) + " · " + option.state(this));
                }
            }
        }
    }

    private void cycleManualRotationFromOsd() {
        int next = (manualRotationDegrees + 90) % 360;
        setManualRotation(next);
        boolean ar = CinemaUi.arabic(this);
        Toast.makeText(this,
                (ar ? "تدوير الفيديو: " : "Video rotation: ") + manualRotationDegrees + "°",
                Toast.LENGTH_SHORT).show();
    }

    void openSpeedMenuFromOsd() {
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
        CinemaUi.dialog(this)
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
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private TextView osdButton(String label, Runnable action) {
        float d = getResources().getDisplayMetrics().density;
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(14);
        btn.setTextColor(0xfff4f4f6);
        btn.setPadding(Math.round(14 * d), Math.round(8 * d), Math.round(14 * d), Math.round(8 * d));
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        GradientDrawable focusBg = new GradientDrawable();
        focusBg.setColor(0xff26272e);
        focusBg.setCornerRadius(12 * d);
        btn.setBackground(focusBg);
        btn.setOnFocusChangeListener((v, has) -> {
            GradientDrawable fd = new GradientDrawable();
            fd.setColor(has ? 0xffe5b94c : 0xff26272e);
            fd.setCornerRadius(12 * d);
            btn.setBackground(fd);
            btn.setTextColor(has ? 0xff141517 : 0xfff4f4f6);
            if (has) scheduleHideOsd();
        });
        btn.setOnClickListener(v -> {
            scheduleHideOsd();
            action.run();
            if (v.getTag() instanceof CinemaPlaybackOption) refreshOsdLabels();
        });
        var lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(Math.round(4 * d));
        lp.setMarginEnd(Math.round(4 * d));
        btn.setLayoutParams(lp);
        return btn;
    }

    private void showOsdAndFocus(View preferred) {
        if (osdBar == null) return;
        updateLiveControlsVisibility();
        refreshOsdLabels();
        osdBar.setVisibility(View.VISIBLE);
        if (osdBar.getParent() instanceof View viewport) viewport.bringToFront();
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
        progressHandler.postDelayed(hideOsd, 3500L);
    }

    private boolean dismissPlaybackOverlay() {
        if (osdBar != null && osdBar.getVisibility() == View.VISIBLE) {
            progressHandler.removeCallbacks(hideOsd);
            hideOsd.run();
            return true;
        }
        if (seekHud != null && seekHud.getVisibility() == View.VISIBLE) {
            progressHandler.removeCallbacks(updateSeekHud);
            hideSeekHud();
            return true;
        }
        return false;
    }

    @Override public void onBackPressed() {
        if (subtitleTimingOverlay != null && subtitleTimingOverlay.isShowing()) {
            subtitleTimingOverlay.dismiss();
            return;
        }
        if (isLiveChannelPlayback()) {
            finish();
            return;
        }
        if (dismissPlaybackOverlay()) return;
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
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && !isLiveChannelPlayback()) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                consumedOverlayBack = dismissPlaybackOverlay();
            }
            if (consumedOverlayBack) {
                if (event.getAction() == KeyEvent.ACTION_UP) consumedOverlayBack = false;
                return true;
            }
        }
        if (osdBar != null && osdBar.getVisibility() == View.VISIBLE && event.getAction() == KeyEvent.ACTION_DOWN) {
            scheduleHideOsd();
            if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN) {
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
            if (isLiveChannelPlayback()) return true;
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
                showSeekHud(remoteSeek.targetOr(position()), "");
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
        subtitleDelayMs = Math.max(CinemaSubtitleTimingOverlay.MIN_DELAY_MS,
                Math.min(CinemaSubtitleTimingOverlay.MAX_DELAY_MS, delayMs));
        if (externalSubtitlesEnabled || secondarySubtitlesEnabled) updateExternalSubtitleNow();
    }

    private androidx.appcompat.app.AlertDialog preparedSubtitleHub;
    private CinemaSubtitleHubDialog.Builder preparedSubtitleHubControls;
    private CinemaSubtitleHubDialog.Builder openSubtitleHubControls;
    private long preparedConfigTime;
    private final Runnable warmSubtitleHub = () -> {
        if (!isFinishing() && !isDestroyed() && hasWindowFocus() && preparedSubtitleHub == null) prepareSubtitleMenu();
    };

    private void invalidateSubtitleHub() {
        preparedSubtitleHub = null;
        preparedSubtitleHubControls = null;
        if (openSubtitleHubControls != null) {
            progressHandler.post(() -> {
                if (openSubtitleHubControls != null) openSubtitleHubControls.refreshTrackRows();
            });
        }
        progressHandler.removeCallbacks(warmSubtitleHub);
        progressHandler.postDelayed(warmSubtitleHub, 200);
    }

    private void showSubtitleMenuDialog() {
        if (openSubtitleHubControls != null) return;
        if (preparedSubtitleHub == null || preparedConfigTime != com.meedx.providers.UnifiedSubtitleConfig.updatedAt(this))
            prepareSubtitleMenu();
        var menu = preparedSubtitleHub;
        openSubtitleHubControls = preparedSubtitleHubControls;
        preparedSubtitleHub = null;
        preparedSubtitleHubControls = null;
        if (menu != null) {
            menu.setOnDismissListener(ignored -> {
                openSubtitleHubControls = null;
                invalidateSubtitleHub();
            });
            menu.show();
        }
    }

    private void prepareSubtitleMenu() {
        if (isLiveChannelPlayback()) return;
        boolean ar = CinemaUi.arabic(this);
        String streamTitle = getIntent() != null ? getIntent().getStringExtra("title") : null;
        if (streamTitle == null || streamTitle.isBlank()) streamTitle = "Video";
        final String titleFinal = streamTitle;

        boolean hasSecondary = hasSecondaryTrack();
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

        var hub = CinemaSubtitleHubDialog.create(this)
                .liveTimingShortcut(subtitleDelayMs, this::showLiveSubtitleTimingOverlay, this::setSubtitleDelayMs,
                        () -> subtitleTimingOverlay != null && subtitleTimingOverlay.isShowing(), () -> subtitleDelayMs)
                .primaryToggle(() -> primarySubtitleEnabled, this::setPrimarySubtitleEnabled, this::activePrimarySubtitleLabel)
                .embeddedLabels(this::activePrimaryEmbeddedLabel, () -> embeddedSubtitleLabel(secondaryEmbeddedOrdinal, false))
                .fontDocuments(subtitleFontPicker)
                .liveFontRefresh(this::refreshSubtitleTypefaces)
                .onTurnOffPrimary(() -> setPrimarySubtitleEnabled(false));

        boolean anyTrackActive = false;
        // External / Stream active tracks remain directly visible at top level with crisp compact labels
        if (!externalCues.isEmpty()) {
            boolean primActive = subtitleVisible && externalSubtitlesEnabled && subDisplayMode != SUB_MODE_SECONDARY;
            if (primActive) anyTrackActive = true;
            hub.addTrack(
                    CinemaSubtitleLabels.formatStreamSubtitleLabel(this, titleFinal,
                            getString(com.archos.mediacenter.video.R.string.cinema_sub_active_primary),
                            com.meedx.providers.UnifiedSubtitleConfig.primaryLanguage(this), "SRT"),
                    primActive,
                    () -> {
                        setPrimarySubtitleEnabled(true);
                        setDualSubtitleMode(dualSubtitlesAllowed() ? SUB_MODE_DUAL : SUB_MODE_PRIMARY);
                    });
        }
        hub.liveSecondarySelection(() -> {
            if (!dualSubtitlesAllowed() || (!secondarySubtitlesEnabled && secondaryEmbeddedTrack == null)) return "";
            String selected = selectedSecondarySubtitleLabel(data);
            return selected.isBlank() ? CinemaLanguagePreferences.localizedSubtitleLabel(this,
                    com.meedx.providers.UnifiedSubtitleConfig.secondaryLanguage(this)) : selected;
        }, dualSubtitlesAllowed() && hasSecondary);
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
                hub.addEmbeddedTrack(cleanLabel, langCanon, sel, secondaryActive, () -> {
                    setPrimarySubtitleEnabled(true);
                    CinemaTrackChoices.embedded(this, data, idx);
                    appliedPrimaryChoice = "track:" + idx;
                    selectEmbeddedSubtitleTrack(idx);
                });
                hub.addSecondaryEmbeddedTrack(cleanLabel, langCanon, secondaryActive, () -> {
                    var current = getSubtitleTracksJson();
                    for (int trackIndex = 0; trackIndex < current.length(); trackIndex++) {
                        var track = current.optJSONObject(trackIndex);
                        if (track != null && !externalSubtitlesEnabled && track.optInt("index", -1) == idx
                                && track.optBoolean("selected")) return;
                    }
                    selectSecondaryEmbeddedSubtitleTrack(idx, false);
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
                            if (!selectPreferredEmbeddedSubtitleTrack(true)) {
                                Toast.makeText(this, ar
                                        ? "لا توجد ترجمة مدمجة داخل هذا الفيديو"
                                        : "No embedded subtitles inside this video", Toast.LENGTH_SHORT).show();
                            }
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
                            applyDualSubtitleLayout();
                            applyAllSubtitleStyles();
                            updateExternalSubtitleNow();
                        },
                        launchSecondarySourcePicker)
                .liveAppearance(subtitleDelayMs, currentSizeVal, subtitleColor, subtitleOpaqueBg,
                        subtitleBgOpacity, subtitleOutlineLevel, subtitleOutlineColor, subtitleVisible,
                        this::applyPhoneSubtitleStyle);
        preparedSubtitleHub = hub.prepare();
        preparedSubtitleHubControls = hub;
        preparedConfigTime = com.meedx.providers.UnifiedSubtitleConfig.updatedAt(this);
    }

    private String selectedSecondarySubtitleLabel(Uri media) {
        String saved = CinemaTrackChoices.subtitle(this, media, true);
        if (saved.startsWith("file:")) {
            String name = Uri.parse(saved.substring(5)).getLastPathSegment();
            if (name != null && !name.isBlank()) return name;
        }
        int ordinal = secondaryEmbeddedOrdinal;
        if (ordinal < 0 && saved.startsWith("track:")) {
            try { ordinal = Integer.parseInt(saved.substring(6)); } catch (NumberFormatException ignored) {}
        }
        if (ordinal >= 0) {
            var tracks = getSubtitleTracksJson();
            for (int i = 0; i < tracks.length(); i++) {
                var track = tracks.optJSONObject(i);
                if (track != null && track.optInt("index", -1) == ordinal) {
                    return CinemaSubtitleLabels.formatEmbeddedLabel(this, track.optString("language"),
                            track.optString("label"));
                }
            }
        }
        return "";
    }

    private String activePrimarySubtitleLabel() {
        if (externalSubtitlesEnabled && !externalCues.isEmpty()) {
            if (!primarySubtitleFileLabel.isBlank()) return primarySubtitleFileLabel;
            return CinemaLanguagePreferences.localizedSubtitleLabel(this,
                    com.meedx.providers.UnifiedSubtitleConfig.primaryLanguage(this));
        }
        return activePrimaryEmbeddedLabel();
    }

    private String activePrimaryEmbeddedLabel() {
        return externalSubtitlesEnabled ? "" : embeddedSubtitleLabel(-1, true);
    }

    private String embeddedSubtitleLabel(int ordinal, boolean selected) {
        if (!selected && ordinal < 0) return "";
        var tracks = getSubtitleTracksJson();
        for (int i = 0; i < tracks.length(); i++) {
            var track = tracks.optJSONObject(i);
            if (track != null && (selected ? track.optBoolean("selected") : track.optInt("index", -1) == ordinal)) {
                return CinemaSubtitleLabels.formatEmbeddedLabel(this, track.optString("language"), track.optString("label"));
            }
        }
        return "";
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
            int choice = CinemaTrackChoices.embedded(this, getIntent().getData());
            boolean primaryOff = choice == -1 || (choice < 0
                    && effectiveSubtitleMode() == com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_OFF);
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
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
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
        loadSelectedSubtitle(targetUri, isSecondary, persistBinding);
    }

    private void loadSelectedSubtitle(Uri subUri, boolean isSecondary, boolean persistForVideo) {
        loadSelectedSubtitle(subUri, isSecondary, persistForVideo, isSecondary);
    }

    private void loadSelectedSubtitle(Uri subUri, boolean isSecondary, boolean persistForVideo, boolean rememberSecondary) {
        if (subUri == null) return;
        final int primaryRevision = isSecondary ? subtitleRevision : ++subtitleRevision;
        final int secondaryRevision = isSecondary ? ++secondaryLoadRevision : secondaryLoadRevision;
        final Uri videoUri = getIntent() != null ? getIntent().getData() : null;
        subtitleIo.execute(() -> {
            try {
                // 1. Always copy/decode into a local temp file inside cacheDir FIRST so SMB high-bitrate never stalls
                CinemaSubtitleCodec.DecodedSubtitle decoded = CinemaSubtitleCodec.cacheFromUri(this, subUri);
                if (persistForVideo && videoUri != null) {
                    try (SubtitleStorage storage = new SubtitleStorage(this)) {
                        String leaf = subUri.getLastPathSegment() != null ? subUri.getLastPathSegment() : ("subtitle." + decoded.ext());
                        storage.saveLocalFast(videoUri, new SubtitleStorage.Entry(leaf, decoded.utf8Bytes()),
                                0L, com.meedx.providers.UnifiedSubtitleConfig.primaryLanguage(this),
                                "Movie Source", () -> !isDestroyed() && !isFinishing());
                        CinemaTrackChoices.embedded(this, videoUri, -3);
                    } catch (Exception ignored) {}
                }
                // 2. Immediately bind local cacheDir subtitle to Media3 subtitle layer on UI thread
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()
                            && (isSecondary ? secondaryRevision == secondaryLoadRevision : primaryRevision == subtitleRevision)) {
                        if (isSecondary && rememberSecondary
                                && !parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) {
                            appliedSecondaryChoice = "file:" + subUri;
                            CinemaTrackChoices.saveSubtitle(this, videoUri, true, appliedSecondaryChoice);
                        }
                        if (!isSecondary && persistForVideo) {
                            CinemaTrackChoices.saveSubtitle(this, videoUri, false, "file:" + subUri);
                        }
                        bindCachedSubtitleToMedia3(decoded, isSecondary);
                        if (!isSecondary && externalSubtitlesEnabled) {
                            String name = subUri.getLastPathSegment();
                            primarySubtitleFileLabel = name == null ? "" : name;
                        }
                    }
                });
            } catch (Exception error) {
                android.util.Log.w("CinemaHls", "Could not cache and bind selected subtitle", error);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(this, CinemaUi.label(this,
                                "تعذّر قراءة ملف الترجمة المحدد", "Could not load selected subtitle"),
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void bindCachedSubtitleToMedia3(CinemaSubtitleCodec.DecodedSubtitle decoded, boolean isSecondary) {
        if (decoded == null || decoded.utf8Bytes() == null || decoded.utf8Bytes().length == 0) return;
        if (!isSecondary) {
            activeCachedSubtitleFile = decoded.cachedFile();
            primarySubtitleFileLabel = "";
        }
        setSubtitle(decoded.ext(), decoded.utf8Bytes(), isSecondary);
    }

    private com.archos.mediacenter.video.browser.adapters.object.Video queryIndexedVideo(long videoId) {
        return SubtitleSources.indexedVideo(this, videoId);
    }

    /**
     * Scans SubtitleStorage binding first, then the movie's own SMB/local source directory (and Subs/ subfolder)
     * for matching subtitle files, copying the chosen file into local cacheDir first before returning.
     */
    private CinemaSubtitleCodec.DecodedSubtitle findMovieSourceSubtitleDecoded(Uri videoUri) {
        String language = com.meedx.providers.UnifiedSubtitleConfig.primaryLanguage(this);
        try {
            Uri found = SubtitleStorage.findPreferredBesideVideo(videoUri, language,
                    getIntent().getIntExtra("season", -1), getIntent().getIntExtra("episode", -1));
            if (found != null) {
                var decoded = CinemaSubtitleCodec.cacheFromUri(this, found);
                if (!parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) return decoded;
            }
        } catch (Exception ignored) {}
        if (videoUri != null) try (SubtitleStorage storage = new SubtitleStorage(this)) {
            Uri bound = storage.lookup(videoUri);
            if (SubtitleStorage.matchesLanguage(bound, language)) return CinemaSubtitleCodec.cacheFromUri(this, bound);
        } catch (Exception ignored) {}
        return null;
    }

    private CinemaSubtitleCodec.DecodedSubtitle findMovieSourceSubtitleDecoded(Uri videoUri, String prefCanon,
                                                                                boolean secondary) {
        if (videoUri == null) return null;
        if (!secondary) {
            try (SubtitleStorage storage = new SubtitleStorage(this)) {
                Uri bound = storage.lookup(videoUri);
                if (bound != null) return CinemaSubtitleCodec.cacheFromUri(this, bound);
            } catch (Exception ignored) {}
        }

        String scheme = videoUri.getScheme();
        if (scheme != null && !"file".equalsIgnoreCase(scheme) && !scheme.toLowerCase(java.util.Locale.ROOT).startsWith("smb")) {
            return null;
        }
        String path = videoUri.getPath();
        if (path == null || !path.contains("/")) return null;
        String videoLeaf = videoUri.getLastPathSegment();
        if (videoLeaf == null || videoLeaf.isBlank()) {
            videoLeaf = path.substring(path.lastIndexOf('/') + 1);
        }
        int dot = videoLeaf.lastIndexOf('.');
        String videoStem = (dot > 0 ? videoLeaf.substring(0, dot) : videoLeaf).toLowerCase(java.util.Locale.ROOT);
        Uri parentUri = videoUri.buildUpon().path(path.substring(0, path.lastIndexOf('/') + 1)).build();
        String prefIso2 = com.meedx.providers.UnifiedSubtitleConfig.toIso2(prefCanon);
        String prefIso3 = com.meedx.providers.UnifiedSubtitleConfig.toIso3(prefCanon);

        try {
            var files = com.archos.mediacenter.filecoreextension.upnp2.RawListerFactoryWithUpnp
                    .getRawListerForUrl(parentUri).getFileList();
            java.util.List<com.archos.filecorelibrary.MetaFile2> candidates = new java.util.ArrayList<>();
            java.util.List<com.archos.filecorelibrary.MetaFile2> subFolders = new java.util.ArrayList<>();
            if (files != null) {
                for (var f : files) {
                    if (f == null || f.getName() == null) continue;
                    String nm = f.getName();
                    if (f.isDirectory()) {
                        if (nm.equalsIgnoreCase("subs") || nm.equalsIgnoreCase("subtitles") || nm.equalsIgnoreCase("sub")) {
                            subFolders.add(f);
                        }
                    } else if (CinemaFileOperations.isSubtitleName(nm)) {
                        candidates.add(f);
                    }
                }
            }
            for (var dir : subFolders) {
                try {
                    var subList = com.archos.mediacenter.filecoreextension.upnp2.RawListerFactoryWithUpnp
                            .getRawListerForUrl(dir.getUri()).getFileList();
                    if (subList != null) {
                        for (var sf : subList) {
                            if (sf != null && !sf.isDirectory() && sf.getName() != null
                                    && CinemaFileOperations.isSubtitleName(sf.getName())) {
                                candidates.add(sf);
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }
            if (candidates.isEmpty()) return null;

            Uri bestUri = null;
            int bestScore = -1;
            for (var cand : candidates) {
                String nm = cand.getName();
                int d = nm.lastIndexOf('.');
                String stem = (d > 0 ? nm.substring(0, d) : nm).toLowerCase(java.util.Locale.ROOT);
                boolean stemMatch = stem.equals(videoStem) || stem.startsWith(videoStem + ".")
                        || stem.startsWith(videoStem + "_") || stem.startsWith(videoStem + "-")
                        || stem.startsWith(videoStem + " ");
                String tail = stem.startsWith(videoStem) ? stem.substring(videoStem.length()) : stem;
                String detectedCanon = com.meedx.providers.UnifiedSubtitleConfig.canonicalLangName(
                        tail.replaceAll("^[._\\s-]+", ""));
                boolean langMatch = prefCanon.equals(detectedCanon)
                        || (!prefIso2.isEmpty() && nm.toLowerCase(java.util.Locale.ROOT).matches(".*[._ -]" + java.util.regex.Pattern.quote(prefIso2) + "\\.[a-z0-9]+$"))
                        || (!prefIso3.isEmpty() && nm.toLowerCase(java.util.Locale.ROOT).matches(".*[._ -]" + java.util.regex.Pattern.quote(prefIso3) + "\\.[a-z0-9]+$"))
                        || ("arabic".equals(prefCanon) && (nm.toLowerCase(java.util.Locale.ROOT).contains("arab") || nm.contains("عرب")));
                if (secondary && !langMatch) continue;
                int score = 0;
                if (stemMatch && langMatch) score = 100;
                else if (langMatch) score = 80;
                else if (stem.equals(videoStem)) score = 65;
                else if (stemMatch && candidates.size() == 1) score = 50;
                else if (candidates.size() == 1) score = 40;
                if (nm.toLowerCase(java.util.Locale.ROOT).endsWith(".srt")) score += 3;
                if (score > bestScore) {
                    bestScore = score;
                    bestUri = cand.getUri();
                }
            }
            if (bestUri != null && bestScore >= 40) {
                return CinemaSubtitleCodec.cacheFromUri(this, bestUri);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private boolean selectPreferredEmbeddedSubtitleTrack(boolean fallbackFirstIfNoLangMatch) {
        if (adaptivePlayer == null && player == null) return false;
        String prefCanon = com.meedx.providers.UnifiedSubtitleConfig.primaryLanguage(this);
        var tracksJson = getSubtitleTracksJson();
        int firstAvailableIdx = -1;
        for (int i = 0; i < tracksJson.length(); i++) {
            var obj = tracksJson.optJSONObject(i);
            if (obj == null) continue;
            int idx = obj.optInt("index", i);
            if (firstAvailableIdx < 0) firstAvailableIdx = idx;
            String lbl = obj.optString("label", "");
            String lng = obj.optString("language", "");
            String canon = CinemaSubtitleLabels.resolveEmbeddedLanguageCanonical(lng, lbl);
            if (prefCanon.equals(canon)) {
                selectEmbeddedSubtitleTrack(idx);
                return true;
            }
        }
        if (fallbackFirstIfNoLangMatch && firstAvailableIdx >= 0) {
            selectEmbeddedSubtitleTrack(firstAvailableIdx);
            return true;
        }
        return false;
    }

    private void applyConfiguredSubtitleModeOrAuto(boolean explicitUserTrigger) {
        if (isLiveChannelPlayback() || isFinishing() || isDestroyed() || !primarySubtitleEnabled) return;
        Intent intent = getIntent();
        Uri source = intent != null ? intent.getData() : null;
        if (!explicitUserTrigger) {
            if (intent != null && intent.getBooleanExtra("suppress_auto_subtitles", false)) return;
            String explicitSubUrl = intent != null ? intent.getStringExtra("subtitle_url") : null;
            if (explicitSubUrl != null && !explicitSubUrl.isBlank()
                    && !com.archos.mediacenter.video.player.CinemaSubtitleText.isStoryboardTrackHint(explicitSubUrl)) {
                return;
            }
        }
        int perFile = CinemaTrackChoices.embedded(this, source);
        String selectedFile = !explicitUserTrigger ? CinemaTrackChoices.subtitle(this, source, false) : "";
        appliedPrimaryChoice = CinemaTrackChoices.subtitle(this, source, false);
        if (selectedFile.startsWith("file:")) {
            loadSelectedSubtitle(Uri.parse(selectedFile.substring(5)), false, false);
            return;
        }
        if (perFile == -1) {
            clearPrimarySubtitles();
            return;
        }
        if (perFile >= 0) {
            selectEmbeddedSubtitleTrack(perFile);
            return;
        }
        int mode = effectiveSubtitleMode();
        if (mode == com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_OFF) {
            clearPrimarySubtitles();
            return;
        }
        if (mode == com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_EMBEDDED) {
            selectPreferredEmbeddedSubtitleTrack(true);
            return;
        }
        boolean offline = mode == com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_MOVIE_SOURCE;
        var order = offline ? CinemaSubtitleSyncBridge.OFFLINE_SUBTITLE_ORDER
                : explicitUserTrigger ? com.meedx.providers.UnifiedSubtitleConfig.autoPriorityOrder(this)
                : CinemaSubtitleSyncBridge.PRIMARY_STARTUP_ORDER;
        runAutoPriorityPipeline(order, 0, ++subtitleRevision, offline);
    }

    private int effectiveSubtitleMode() {
        return CinemaSubtitleSyncBridge.primaryMode(this, getIntent().getData());
    }

    private void runAutoPriorityPipeline(java.util.List<String> order, int stepIdx, int revision, boolean offline) {
        if (isDestroyed() || isFinishing() || !primarySubtitleEnabled
                || revision != subtitleRevision || stepIdx >= order.size()) return;
        String step = order.get(stepIdx);
        Uri source = getIntent() != null ? getIntent().getData() : null;

        if (com.meedx.providers.UnifiedSubtitleConfig.PRIO_SOURCE.equals(step)) {
            subtitleIo.execute(() -> {
                var decoded = findMovieSourceSubtitleDecoded(source);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || !primarySubtitleEnabled || revision != subtitleRevision) return;
                    if (decoded != null) {
                        bindCachedSubtitleToMedia3(decoded, false);
                    } else {
                        runAutoPriorityPipeline(order, stepIdx + 1, revision, offline);
                    }
                });
            });
            return;
        }

        if (com.meedx.providers.UnifiedSubtitleConfig.PRIO_EMBEDDED.equals(step)) {
            if (selectPreferredEmbeddedSubtitleTrack(offline)) {
                return;
            }
            runAutoPriorityPipeline(order, stepIdx + 1, revision, offline);
            return;
        }

        if (com.meedx.providers.UnifiedSubtitleConfig.PRIO_ONLINE.equals(step)) {
            if (!com.meedx.providers.UnifiedSubtitleConfig.autoSubtitlesEnabled(this)) {
                runAutoPriorityPipeline(order, stepIdx + 1, revision, offline);
                return;
            }
            subtitleIo.execute(() -> {
                boolean matched = fetchBestOnlineSubtitleIntoCacheSync(revision, false);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || revision != subtitleRevision) return;
                    if (!matched) runAutoPriorityPipeline(order, stepIdx + 1, revision, offline);
                });
            });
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
            boolean found = fetchBestOnlineSubtitleIntoCacheSync(revision, true);
            runOnUiThread(() -> {
                if (pendingSecondaryOnlineLoad == load) pendingSecondaryOnlineLoad = -1;
                if (found || load != secondaryLoadRevision || isFinishing() || isDestroyed()) return;
                if (onMiss != null) onMiss.run();
                else if ("online".equals(appliedSecondaryChoice)) {
                    Toast.makeText(this, CinemaUi.label(this, "لم يتم العثور على ترجمة ثانوية",
                            "No secondary subtitle found"), Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    /**
     * Cleans the movie filename/title, resolves metadata (MediaDB/TMDb/IMDb/Cinemeta), searches both
     * Stremio subtitle add-ons (if applicable) and UnifiedSubtitleEngine sources, writes the best match
     * into local cacheDir FIRST, and immediately binds it to Media3 on the UI thread.
     */
    private boolean fetchBestOnlineSubtitleIntoCacheSync(int revision, boolean secondary) {
        int secondaryRevision = secondaryLoadRevision;
        if (isDestroyed() || isFinishing() || (!secondary && revision != subtitleRevision)) return false;
        Intent intent = getIntent();
        if (intent == null) return false;
        Uri targetVideoUri = intent.getData();
        String primaryCanon = com.meedx.providers.UnifiedSubtitleConfig.primaryLanguage(this);
        String targetCanon = secondary
                ? CinemaLanguagePreferences.secondarySubtitleLanguage(this)
                : primaryCanon;
        if (targetCanon == null || targetCanon.isBlank()) return false;
        if (secondary && targetCanon.equalsIgnoreCase(primaryCanon)) return false;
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
                                () -> primarySubtitleEnabled && revision == subtitleRevision && !isFinishing() && !isDestroyed());
                        return applyAutomaticPrimaryDownload(targetVideoUri, targetCanon, candidate.sourceBadge, revision, download);
                    }
                }
                var decoded = CinemaSubtitleCodec.downloadUnpackAndCache(this, url);
                if (parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) continue;
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing() && (secondary ? secondaryRevision == secondaryLoadRevision && dualSubtitlesAllowed() : revision == subtitleRevision)) {
                        bindCachedSubtitleToMedia3(decoded, secondary);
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
                        () -> primarySubtitleEnabled && revision == subtitleRevision && !isFinishing() && !isDestroyed());
                return match != null && applyAutomaticPrimaryDownload(targetVideoUri, targetCanon,
                        match.source(), revision, match.download());
            }
            var sources = com.meedx.providers.UnifiedSubtitleConfig.enabledSources(getApplicationContext());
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
                    runOnUiThread(() -> {
                        if (!isDestroyed() && !isFinishing() && (secondary ? secondaryRevision == secondaryLoadRevision && dualSubtitlesAllowed() : revision == subtitleRevision)) {
                            bindCachedSubtitleToMedia3(decoded, secondary);
                        }
                    });
                    return true;
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return false;
    }

    private boolean applyAutomaticPrimaryDownload(Uri video, String language, String source, int revision,
                                                   SubtitleStorage.Download download) {
        var decoded = download.decoded();
        if (parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) return false;
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing() || !primarySubtitleEnabled || revision != subtitleRevision) return;
            bindCachedSubtitleToMedia3(decoded, false);
            CinemaAutoSubtitleFetcher.showInstalled(this, video, download, language, source, true);
        });
        return true;
    }

    private void loadRemoteSubtitleAsync(String subtitleUrl, boolean isSecondary) {
        if (subtitleUrl == null || subtitleUrl.isBlank()) return;
        subtitleIo.execute(() -> {
            try {
                var decoded = CinemaSubtitleCodec.downloadUnpackAndCache(this, subtitleUrl);
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing()) {
                        bindCachedSubtitleToMedia3(decoded, isSecondary);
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
        if (adaptivePlayer != null) {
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
        int hPad = Math.round(24 * getResources().getDisplayMetrics().density);
        topSubtitleStack = new LinearLayout(this);
        topSubtitleStack.setOrientation(LinearLayout.VERTICAL);
        topSubtitleStack.setGravity(Gravity.CENTER_HORIZONTAL);
        topSubtitleStack.setPadding(hPad, 0, hPad, 0);
        var topLp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        topLp.topMargin = Math.round(24 * getResources().getDisplayMetrics().density);
        root.addView(topSubtitleStack, topLp);

        bottomSubtitleStack = new LinearLayout(this);
        bottomSubtitleStack.setOrientation(LinearLayout.VERTICAL);
        bottomSubtitleStack.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bottomSubtitleStack.setPadding(hPad, 0, hPad, 0);
        var botLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        botLp.bottomMargin = subtitleMarginPx();
        root.addView(bottomSubtitleStack, botLp);

        int maxSubW = Math.max(CinemaUi.dp(this, 260),
                getResources().getDisplayMetrics().widthPixels - CinemaUi.dp(this, 48));
        externalSubtitleView = new com.archos.mediacenter.video.player.SubtitleTextView(this);
        externalSubtitleView.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        externalSubtitleView.setTextColor(subtitleColor);
        externalSubtitleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        externalSubtitleView.setTextSize(subtitleSizeSp);
        externalSubtitleView.setMaxWidth(maxSubW);
        externalSubtitleView.setSubtitleBackground(subtitleOpaqueBg, subtitleBgOpacity);
        externalSubtitleView.setOutline(subtitleOutlineLevel, subtitleOutlineColor);
        externalSubtitleView.setVisibility(View.GONE);

        secondarySubtitleView = new com.archos.mediacenter.video.player.SubtitleTextView(this);
        secondarySubtitleView.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        secondarySubtitleView.setTextColor(com.meedx.providers.UnifiedSubtitleConfig.appearance(this, true).color());
        secondarySubtitleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        secondarySubtitleView.setTextSize(Math.max(14f, subtitleSizeSp - 2f));
        secondarySubtitleView.setMaxWidth(maxSubW);
        secondarySubtitleView.setSubtitleBackground(subtitleOpaqueBg, subtitleBgOpacity);
        secondarySubtitleView.setOutline(subtitleOutlineLevel, subtitleOutlineColor);
        secondarySubtitleView.setVisibility(View.GONE);

        applyDualSubtitleLayout();
        var placement = new com.archos.mediacenter.video.player.Subtitle3DTextView.CaptionPlacement();
        root.getViewTreeObserver().addOnPreDrawListener(() -> {
            View primary = externalSubtitlesEnabled ? externalSubtitleView
                    : exoSubtitles != null ? exoSubtitles : videoViewSubtitles;
            int secondaryPosition = com.meedx.providers.UnifiedSubtitleConfig.appearance(this, true).vpos() / 2;
            placement.update(root, primary, null, secondarySubtitleView,
                    primarySubtitleEnabled && hasSecondaryTrack() && dualSubtitlesAllowed(), dualSubtitlePosition,
                    subtitleMarginPx(), CinemaUi.dp(this, secondaryPosition));
            return true;
        });
    }

    private void applyDualSubtitleLayout() {
        if (topSubtitleStack == null || bottomSubtitleStack == null
                || externalSubtitleView == null || secondarySubtitleView == null) {
            return;
        }
        if (externalSubtitleView.getParent() == null) {
            topSubtitleStack.addView(externalSubtitleView, new LinearLayout.LayoutParams(-2, -2));
            bottomSubtitleStack.addView(secondarySubtitleView, new LinearLayout.LayoutParams(-2, -2));
        }
        updateCaptionAnchors();
    }

    private void updateCaptionAnchors() {
        if (topSubtitleStack == null) return;
        setCaptionAnchor(topSubtitleStack, subtitleMarginPx());
        int secondaryMargin = com.meedx.providers.UnifiedSubtitleConfig.appearance(this, true).vpos() / 2;
        setCaptionAnchor(bottomSubtitleStack, CinemaUi.dp(this, secondaryMargin));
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

    private View torrentLoadingOverlay(FrameLayout root) {
        var loading = new android.widget.LinearLayout(this);
        loading.setOrientation(android.widget.LinearLayout.VERTICAL);
        loading.setGravity(Gravity.CENTER);
        loading.setBackgroundColor(0xff171717);
        var spinner = new android.widget.ProgressBar(this);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xffe5a93b));
        int size = CinemaUi.dp(this, 32);
        loading.addView(spinner, new android.widget.LinearLayout.LayoutParams(size, size));
        var label = CinemaUi.text(this, 17, true);
        label.setText(com.archos.mediacenter.video.R.string.addon_torrent_prepare);
        label.setPadding(0, CinemaUi.dp(this, 12), 0, 0);
        loading.addView(label);
        root.addView(loading, new FrameLayout.LayoutParams(-1, -1));
        return loading;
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
        factory.setUserAgent(ua != null && !ua.isBlank() ? ua : DEFAULT_HTTP_UA);
        if (!props.isEmpty()) {
            factory.setDefaultRequestProperties(props);
        }
        return factory;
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
        exoBitmapSubtitles.setBottomPaddingFraction(0.06f);
        exoBitmapSubtitles.setApplyEmbeddedStyles(false);
        exoBitmapSubtitles.setApplyEmbeddedFontSizes(false);
        exoBitmapSubtitles.setVisibility(View.GONE);
        root.addView(exoBitmapSubtitles, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        exoSubtitles = new com.archos.mediacenter.video.player.SubtitleTextView(this);
        exoSubtitles.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        exoSubtitles.setTextColor(subtitleColor);
        exoSubtitles.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        exoSubtitles.setTextSize(subtitleSizeSp);
        exoSubtitles.setMaxWidth(Math.max(CinemaUi.dp(this, 260),
                getResources().getDisplayMetrics().widthPixels - CinemaUi.dp(this, 48)));
        exoSubtitles.setSubtitleBackground(subtitleOpaqueBg, subtitleBgOpacity);
        exoSubtitles.setOutline(subtitleOutlineLevel, subtitleOutlineColor);
        exoSubtitles.setVisibility(View.GONE);
        var subLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        subLp.bottomMargin = subtitleMarginPx();
        root.addView(exoSubtitles, subLp);
        attachExternalSubtitleOverlay(root);
        attachOsdBar(root);
        View torrentLoading = localTorrent == null ? null : torrentLoadingOverlay(root);
        if (isCatalogChannel()) {
            liveChannelStatus = CinemaUi.text(this, 18, true);
            liveChannelStatus.setText(R.string.addon_live_connecting);
            liveChannelStatus.setTextColor(0xffe5a93b);
            liveChannelStatus.setGravity(Gravity.CENTER);
            liveChannelStatus.setPadding(CinemaUi.dp(this, 20), CinemaUi.dp(this, 12),
                    CinemaUi.dp(this, 20), CinemaUi.dp(this, 12));
            liveChannelStatus.setBackground(CinemaUi.rounded(0xff171717, CinemaUi.dp(this, 12), 0xff54432c));
            root.addView(liveChannelStatus, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        }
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
        var loadControl = new androidx.media3.exoplayer.DefaultLoadControl.Builder();
        if (isCatalogChannel()) {
            loadControl.setBufferDurationsMs(4500, 20_000, 1000, 2000);
        } else if (libraryProxy != null && getIntent().getData().getScheme() != null
                && getIntent().getData().getScheme().startsWith("smb")) {
            loadControl.setBufferDurationsMs(25_000, 80_000, 2_500, 4_000)
                    .setTargetBufferBytes(96 * 1024 * 1024)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .setBackBuffer(0, false);
        } else if (localTorrent == null) {
            loadControl.setBufferDurationsMs(15_000, 50_000, 2500, 5000)
                    .setPrioritizeTimeOverSizeThresholds(true);
        } else {
            loadControl.setBufferDurationsMs(6000, 20_000, 700, 1500)
                    .setTargetBufferBytes(8 * 1024 * 1024);
        }
        var builder = new androidx.media3.exoplayer.ExoPlayer.Builder(this,
                new CinemaSubtitleRenderersFactory(this, () -> subtitleDelayMs))
                .setMediaSourceFactory(mediaSourceFactory)
                .setLoadControl(loadControl.build());
        if ("G08".equalsIgnoreCase(android.os.Build.DEVICE)
                && "mt5896".equalsIgnoreCase(android.os.Build.HARDWARE)) {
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
        if (libraryProxy != null) adaptivePlayer.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC);
        boolean applyPreferredAudio = localTorrent != null || getIntent().getBooleanExtra("addon_subtitles", false);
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
        if (adaptiveSurface instanceof TextureView textureView) {
            adaptivePlayer.setVideoTextureView(textureView);
        } else if (adaptiveSurface instanceof SurfaceView surfaceView) {
            adaptivePlayer.setVideoSurfaceView(surfaceView);
        }

        String subUrl = getIntent().getStringExtra("subtitle_url");
        String sub2Url = getIntent().getStringExtra("secondary_subtitle_url");
        if (com.archos.mediacenter.video.player.CinemaSubtitleText.isStoryboardTrackHint(subUrl)) {
            subUrl = null;
        }
        if (com.archos.mediacenter.video.player.CinemaSubtitleText.isStoryboardTrackHint(sub2Url)) {
            sub2Url = null;
        }
        if (getIntent().getBooleanExtra("suppress_auto_subtitles", false)
                && (subUrl == null || subUrl.isBlank())) {
            adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters()
                    .buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
                    .build());
        }
        boolean subIsHlsPlaylist = subUrl != null && subUrl.toLowerCase(java.util.Locale.ROOT).contains(".m3u8");
        if (isCatalogChannel() && !liveCandidates.isEmpty() && (audio == null || audio.isEmpty())) {
            adaptivePlayer.setMediaSource(buildLiveMediaSource(liveCandidates.get(activeLiveCandidateIndex), liveStreamMode));
        } else {
            var mediaItem = buildAdaptiveMediaItem(subIsHlsPlaylist ? subUrl : null);
            if (audio == null || audio.isEmpty()) {
                adaptivePlayer.setMediaItem(mediaItem);
            } else {
                adaptivePlayer.setMediaSource(new androidx.media3.exoplayer.source.MergingMediaSource(
                        mediaSourceFactory.createMediaSource(mediaItem),
                        mediaSourceFactory.createMediaSource(androidx.media3.common.MediaItem.fromUri(audio))));
            }
        }
        if (subUrl != null && !subUrl.isBlank() && !subIsHlsPlaylist) {
            loadRemoteSubtitleAsync(subUrl, false);
        }
        if (sub2Url != null && !sub2Url.isBlank()) {
            loadRemoteSubtitleAsync(sub2Url, true);
        }
        final boolean hasIntentSecondary = sub2Url != null && !sub2Url.isBlank();
        adaptivePlayer.addListener(new androidx.media3.common.Player.Listener() {
            @Override public void onCues(androidx.media3.common.text.CueGroup cueGroup) {
                readUnifiedAppearance();
                applyAllSubtitleStyles();
                if (externalSubtitlesEnabled || cueGroup == null || cueGroup.cues.isEmpty()) {
                    updateAdaptiveSubtitleText(null);
                    if (exoBitmapSubtitles != null) {
                        exoBitmapSubtitles.setCues(java.util.Collections.emptyList());
                        exoBitmapSubtitles.setVisibility(View.GONE);
                    }
                    return;
                }
                StringBuilder sb = new StringBuilder();
                java.util.List<androidx.media3.common.text.Cue> bottomBitmaps = new java.util.ArrayList<>();
                for (var cue : cueGroup.cues) {
                    if (cue.bitmap != null && (cue.text == null || cue.text.length() == 0)) {
                        bottomBitmaps.add(cue.buildUpon()
                                .setLine(0.92f, androidx.media3.common.text.Cue.LINE_TYPE_FRACTION)
                                .setLineAnchor(androidx.media3.common.text.Cue.ANCHOR_TYPE_END)
                                .setPosition(0.5f)
                                .setPositionAnchor(androidx.media3.common.text.Cue.ANCHOR_TYPE_MIDDLE)
                                .build());
                        continue;
                    }
                    String text = CinemaSubtitleText.displayText(cue.text);
                    if (!text.isBlank()) {
                        if (playbackFilters != null) playbackFilters.observeSubtitle(text, -1, -1);
                        if (sb.length() > 0) sb.append('\n');
                        sb.append(text);
                    }
                }
                updateAdaptiveSubtitleText(sb.length() > 0 ? sb.toString() : null);
                if (!bottomBitmaps.isEmpty() && dualSubtitlesAllowed() && exoSubtitles != null) {
                    exoSubtitles.setMedia3Cues(cueGroup.cues);
                    if (!subtitleVisible) exoSubtitles.setVisibility(View.GONE);
                    bottomBitmaps.clear();
                }
                if (exoBitmapSubtitles != null) {
                    exoBitmapSubtitles.setCues(bottomBitmaps);
                    exoBitmapSubtitles.setVisibility(subtitleVisible && !bottomBitmaps.isEmpty() ? View.VISIBLE : View.GONE);
                }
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
                if (torrentLoading != null) torrentLoading.setVisibility(View.GONE);
            }

            @Override public void onTracksChanged(androidx.media3.common.Tracks tracks) {
                invalidateSubtitleHub();
                readUnifiedAppearance();
                applyAllSubtitleStyles();
                loadChapterMetadata(tracks);
                if (!appliedSavedAudio && tracks.containsType(androidx.media3.common.C.TRACK_TYPE_AUDIO)) {
                    appliedSavedAudio = true;
                    applySavedAudio(tracks);
                }
                if (!appliedLibraryTracks && !tracks.getGroups().isEmpty() && !isLiveChannelPlayback()) {
                    appliedLibraryTracks = true;
                    if (!externalSubtitlesEnabled) {
                        applyConfiguredSubtitleModeOrAuto(false);
                    }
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
                if (!displayModeRequestedForMedia && fmt != null && fmt.frameRate > 0) {
                    android.view.Display display = getWindowManager().getDefaultDisplay();
                    var mode = CinemaEngineBoundary.selectDisplayMode(display.getMode(), display.getSupportedModes(),
                            fmt.frameRate, videoSize.width, videoSize.height, CinemaEngineBoundary.getDisplayMode(CinemaHlsActivity.this));
                    if (mode != null && mode.getModeId() != display.getMode().getModeId()
                            && mode.getModeId() != lastPreferredDisplayModeId) {
                        lastPreferredDisplayModeId = mode.getModeId();
                        displayModeRequestedForMedia = true;
                        var attributes = getWindow().getAttributes();
                        attributes.preferredDisplayModeId = lastPreferredDisplayModeId;
                        getWindow().setAttributes(attributes);
                    }
                }
                int containerRot = fmt != null ? normalizeRotationDegrees(fmt.rotationDegrees) : 0;
                rawVideoRotation = containerRot != 0 ? containerRot : intentVideoRotation;
                if (needsTexturePresentation(videoSize.width, videoSize.height, rawVideoRotation)) {
                    ensureTexturePresentation();
                }
                updateAdaptivePresentation();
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
                refreshOsdLabels();
            }

            @Override public void onIsPlayingChanged(boolean isPlaying) {
                refreshOsdLabels();
                if (isPlaying) {
                    playbackStarted = true;
                    if (torrentLoading != null && adaptivePlayer.getVideoFormat() == null) {
                        torrentLoading.setVisibility(View.GONE);
                    }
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
                CinemaLinkServer.playbackChanged();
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
                    if (!initialLiveSeekApplied && (isLiveChannelPlayback() || adaptivePlayer.isCurrentMediaItemLive())) {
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
                addonPlaybackFailed = true;
                if (localTorrent != null) {
                    Toast.makeText(CinemaHlsActivity.this, CinemaTorrentStream.errorMessage(error), Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                handleAdaptiveError(error);
            }
        });
        adaptivePlayer.prepare();
        if (currentSpeedPercent != 100) {
            adaptivePlayer.setPlaybackSpeed(currentSpeedPercent / 100f);
        }
        adaptivePlayer.play();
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
                if (adaptivePlayer.isCurrentMediaItemLive() || isLiveChannelPlayback()) adaptivePlayer.seekToDefaultPosition();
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

    boolean live() { return adaptivePlayer != null && adaptivePlayer.isCurrentMediaItemLive(); }

    void goLive() {
        if (live()) adaptivePlayer.seekToDefaultPosition();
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
        subtitleDelayMs = 0L;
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
        invalidateSubtitleHub();
        primarySubtitleFileLabel = "";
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
            exoBitmapSubtitles.setCues(java.util.Collections.emptyList());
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
        int minimum = seekHud != null && seekHud.getVisibility() == View.VISIBLE ? 52 : 0;
        return CinemaUi.dp(this, Math.max(subtitleBottomMarginDp, minimum));
    }

    private void applyAllSubtitleStyles() {
        updateCaptionAnchors();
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
        var primary = CinemaSubtitleSyncBridge.subtitleTypeface(this, false);
        var secondary = CinemaSubtitleSyncBridge.subtitleTypeface(this, true);
        com.archos.mediacenter.video.player.Subtitle3DTextView.applyCaptionTypeface(exoSubtitles, primary);
        com.archos.mediacenter.video.player.Subtitle3DTextView.applyCaptionTypeface(videoViewSubtitles, primary);
        com.archos.mediacenter.video.player.Subtitle3DTextView.applyCaptionTypeface(externalSubtitleView, primary);
        com.archos.mediacenter.video.player.Subtitle3DTextView.applyCaptionTypeface(secondarySubtitleView, secondary);
        if (exoBitmapSubtitles != null) {
            int background = subtitleOpaqueBg
                    ? android.graphics.Color.argb(Math.round(subtitleBgOpacity * 255f / 100f), 0, 0, 0)
                    : android.graphics.Color.TRANSPARENT;
            int edge = subtitleOutlineLevel > 0 ? androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE
                    : androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE;
            BitmapCaptionStyle next = new BitmapCaptionStyle(subtitleColor, background, edge, subtitleOutlineColor, primary);
            if (!next.equals(bitmapCaptionStyle)) {
                bitmapCaptionStyle = next;
                exoBitmapSubtitles.setStyle(new androidx.media3.ui.CaptionStyleCompat(subtitleColor, background,
                        android.graphics.Color.TRANSPARENT, edge, subtitleOutlineColor, primary));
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
                    if (com.archos.mediacenter.video.player.CinemaSubtitleText.isStoryboardTrackHint(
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
                        if (externalSubtitleView != null) externalSubtitleView.setVisibility(View.GONE);
                        player.selectTrack(i);
                        subtitleTrack = i;
                        break;
                    }
                } catch (Exception ignored) {}
            }
            return;
        }
        try {
            if (targetIndex < 0) {
                adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters()
                        .buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true).build());
                if (osdBar != null && osdBar.getVisibility() == View.VISIBLE) scheduleHideOsd();
                return;
            }
            var groups = adaptivePlayer.getCurrentTracks().getGroups();
            int idx = 0;
            for (var group : groups) {
                if (group.getType() != androidx.media3.common.C.TRACK_TYPE_TEXT) continue;
                for (int i = 0; i < group.length; i++) {
                    if (idx == targetIndex) {
                        if (targetIndex == secondaryEmbeddedOrdinal) selectSecondaryEmbeddedSubtitleTrack(-1);
                        if (externalSubtitlesEnabled) setSubtitleDelayMs(0L);
                        externalSubtitlesEnabled = false;
                        if (externalSubtitleView != null) externalSubtitleView.setVisibility(View.GONE);
                        subtitleVisible = true;
                        adaptivePlayer.setTrackSelectionParameters(adaptivePlayer.getTrackSelectionParameters()
                                .buildUpon()
                                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(
                                        group.getMediaTrackGroup(), java.util.List.of(i)))
                                .build());
                        applyAllSubtitleStyles();
                        if (osdBar != null && osdBar.getVisibility() == View.VISIBLE) scheduleHideOsd();
                        return;
                    }
                    idx++;
                }
            }
        } catch (Exception ignored) {}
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
        secondarySubtitlesEnabled = false;
        if (secondarySubtitleView != null) secondarySubtitleView.setMedia3Cues(java.util.List.of());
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
                () -> subtitleDelayMs, cues -> {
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
        return CinemaSubtitleSyncBridge.secondarySourceOrder(this, false);
    }

    private void restoreSecondaryChoice(boolean retry) {
        if (!dualSubtitlesAllowed() || isLiveChannelPlayback()) return;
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
            loadSelectedSubtitle(Uri.parse(choice.substring(5)), true, false, false);
        } else if ("online".equals(choice)) {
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
                var decoded = findMovieSourceSubtitleDecoded(media, language, true);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || !dualSubtitlesAllowed() || revision != secondaryLoadRevision) return;
                    if (decoded != null && !parseExternalCues(decoded.ext(), decoded.utf8Bytes()).isEmpty()) {
                        bindCachedSubtitleToMedia3(decoded, true);
                    } else {
                        runSecondarySourceOrder(media, language, order, index + 1, revision);
                    }
                });
            });
            return;
        } else if (com.meedx.providers.UnifiedSubtitleConfig.PRIO_ONLINE.equals(step)
                && com.meedx.providers.UnifiedSubtitleConfig.autoSubtitlesEnabled(this)) {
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
                return;
            }
            case "size", "color", "position", "background", "bg_opacity", "outline", "outline_color" -> {
                CinemaSubtitleAppearancePanel.defaultConfigStyleCallback(this).onAction(action, value);
                reloadUnifiedSubtitleAppearance();
                return;
            }
            case "visible" -> {
                subtitleVisible = !subtitleVisible;
                if (secondaryEmbeddedTrack != null) refreshEmbeddedSecondaryCue();
                updateExternalSubtitleNow();
            }
            case "dual_position" -> {
                dualSubtitlePosition = Math.max(0, Math.min(2, value));
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
                        .edit().putInt("pref_dual_sub_position", dualSubtitlePosition).apply();
                applyDualSubtitleLayout();
            }
            case "sub_mode" -> {
                if (value == 3) {
                    dualSubtitlePosition = (dualSubtitlePosition + 1) % 3;
                    androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
                            .edit().putInt("pref_dual_sub_position", dualSubtitlePosition).apply();
                    subtitleVisible = true;
                    applyDualSubtitleLayout();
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
                subtitleDelayMs = 0L;
                CinemaSubtitleAppearancePanel.defaultConfigStyleCallback(this).onAction(action, value);
                reloadUnifiedSubtitleAppearance();
                subtitleVisible = true;
                if (externalSubtitlesEnabled || secondarySubtitlesEnabled) {
                    updateExternalSubtitleNow();
                }
            }
        }
        applyAllSubtitleStyles();
        if (externalSubtitlesEnabled && externalSubtitleView != null) {
            if (exoSubtitles != null) exoSubtitles.setVisibility(View.GONE);
            if (videoViewSubtitles != null) videoViewSubtitles.setVisibility(View.GONE);
        }
    }

    /** Reloads subtitle appearance from UnifiedSubtitleConfig when synced live from Phone. */
    private void readUnifiedAppearance() {
        subtitleSizeSp = com.meedx.providers.UnifiedSubtitleConfig.textSize(this);
        subtitleColor = com.meedx.providers.UnifiedSubtitleConfig.textColor(this);
        subtitleBottomMarginDp = Math.max(16, Math.min(180, com.meedx.providers.UnifiedSubtitleConfig.vpos(this) / 2));
        subtitleOpaqueBg = com.meedx.providers.UnifiedSubtitleConfig.opaqueBg(this);
        subtitleBgOpacity = com.meedx.providers.UnifiedSubtitleConfig.bgOpacity(this);
        subtitleOutlineLevel = com.meedx.providers.UnifiedSubtitleConfig.outlineLevel(this);
        subtitleOutlineColor = com.meedx.providers.UnifiedSubtitleConfig.outlineColor(this);
        dualSubtitlePosition = com.meedx.providers.UnifiedSubtitleConfig.dualSubtitleOrder(this);
    }

    void reloadUnifiedSubtitleAppearance() {
        readUnifiedAppearance();
        boolean wasDualDisabled = !lastDualEnabled && dualSubtitlesAllowed();
        lastDualEnabled = dualSubtitlesAllowed();
        invalidateSubtitleHub();
        if (appliedLibraryTracks && !CinemaTrackChoices.subtitle(this, getIntent().getData(), false)
                .equals(appliedPrimaryChoice)) {
            applyConfiguredSubtitleModeOrAuto(false);
        }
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
        applyDualSubtitleLayout();
        applyAllSubtitleStyles();
        updateExternalSubtitleNow();
    }

    private void applySubtitleViewStyle(com.archos.mediacenter.video.player.SubtitleTextView view) {
        if (view == null) return;
        boolean hasText = view.getCompoundDrawables()[1] != null
                || (view.getText() != null && view.getText().toString().trim().length() > 0);
        if (view == externalSubtitleView) {
            boolean showPrimary = externalSubtitlesEnabled && !externalCues.isEmpty() && subDisplayMode != SUB_MODE_SECONDARY;
            view.setVisibility(showPrimary && subtitleVisible && hasText ? View.VISIBLE : View.GONE);
        } else if (externalSubtitlesEnabled) {
            view.setVisibility(View.GONE);
        } else {
            view.setVisibility(subtitleVisible && hasText ? View.VISIBLE : View.GONE);
        }
        view.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        view.setTextColor(subtitleColor);
        view.setTextSize(subtitleSizeSp);
        view.setSubtitleBackground(subtitleOpaqueBg, subtitleBgOpacity);
        view.setOutline(subtitleOutlineLevel, subtitleOutlineColor);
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
        secondarySubtitleView.setTextSize(style.size());
        secondarySubtitleView.setTextColor(style.color());
        secondarySubtitleView.setSubtitleBackground(style.opaqueBg(), style.bgOpacity());
        secondarySubtitleView.setOutline(style.outline(), style.outlineColor());
        if (!subtitleVisible || !dualSubtitlesAllowed()) secondarySubtitleView.setVisibility(View.GONE);
    }

    void setSubtitle(String extension, byte[] data) {
        setSubtitle(extension, data, false);
    }

    void setSubtitle(String extension, byte[] data, boolean isSecondary) {
        if (data == null || data.length == 0) return;
        String resolvedExt = CinemaSubtitleCodec.sniffExtension(data, "." + (extension == null ? "" : extension));
        var parsed = parseExternalCues(resolvedExt, data);
        if (parsed.isEmpty()) return;
        invalidateSubtitleHub();
        subtitleVisible = true;
        if (isSecondary) {
            closeEmbeddedSecondaryTrack();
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
        externalSubtitlesEnabled = true;
        subDisplayMode = secondarySubtitlesEnabled ? SUB_MODE_DUAL : SUB_MODE_PRIMARY;
        if (exoSubtitles != null) {
            exoSubtitles.setText(null);
            exoSubtitles.setVisibility(View.GONE);
        }
        if (exoBitmapSubtitles != null) {
            exoBitmapSubtitles.setCues(java.util.Collections.emptyList());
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
            externalSubtitleView.setText(primaryTxt);
            boolean showP = subtitleVisible && primaryTxt != null && !primaryTxt.isEmpty();
            externalSubtitleView.setVisibility(showP ? View.VISIBLE : View.GONE);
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
                if (sb == null) sb = new StringBuilder(c.text());
                else sb.append('\n').append(c.text());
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

    @Override protected void onResume() {
        super.onResume();
        if (isFinishing() || isLiveChannelPlayback()) return;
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
        if (playbackFilters != null) playbackFilters.pause();
        saveStreamProgressAsync(false);
        super.onPause();
    }

    @Override protected void onStop() {
        remoteSeek.cancel();
        progressHandler.removeCallbacks(warmSubtitleHub);
        preparedSubtitleHub = null;
        hideSeekHud();
        progressHandler.removeCallbacks(periodicProgressSave);
        progressHandler.removeCallbacks(subtitleTicker);
        progressHandler.removeCallbacks(hideOsd);
        progressHandler.removeCallbacks(updateSeekHud);
        if (seekHud != null) seekHud.setVisibility(View.GONE);
        if (pendingRetryRunnable != null) {
            progressHandler.removeCallbacks(pendingRetryRunnable);
            pendingRetryRunnable = null;
        }
        saveStreamProgressAsync(false);
        keepScreenOn(false);
        updateMediaSessionState(PlaybackStateCompat.STATE_STOPPED);
        abandonVideoAudioFocus();
        if (adaptivePlayer != null) adaptivePlayer.pause();
        else if (video != null) video.pause();
        player = null;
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
