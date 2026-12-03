// Copyright 2017 Archos SA
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.archos.mediacenter.video.player;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Looper;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.ServiceCompat;
import androidx.preference.PreferenceManager;
import androidx.core.app.NotificationCompat;

import android.support.v4.media.session.PlaybackStateCompat;

import android.widget.Toast;

import com.archos.environment.ArchosFeatures;
import com.archos.filecorelibrary.FileUtils;
import com.archos.mediacenter.filecoreextension.UriUtils;
import com.archos.mediacenter.filecoreextension.upnp2.StreamUriFinder;
import com.archos.mediacenter.utils.ISO639codes;
import com.archos.mediacenter.utils.trakt.Trakt;
import com.archos.mediacenter.utils.trakt.TraktService;
import com.archos.mediacenter.utils.videodb.IndexHelper;
import com.archos.mediacenter.utils.videodb.VideoDbInfo;
import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.BootupRecommandationService;
import com.archos.mediacenter.video.browser.TorrentObserverService;
import com.archos.mediacenter.video.browser.adapters.object.Video;
import com.archos.mediacenter.video.leanback.cinema.CinemaSubtitleTimingOverlay;
import com.archos.mediacenter.video.leanback.cinema.SubtitleStorage;
import com.archos.mediacenter.video.leanback.cinema.CinemaTrackChoices;
import com.archos.mediacenter.video.leanback.cinema.CinemaSubtitleLabels;
import com.meedx.providers.UnifiedSubtitleConfig;
import com.archos.mediacenter.video.browser.subtitlesmanager.SubtitleManager;
import com.archos.mediacenter.video.leanback.channels.ChannelManager;
import com.archos.mediacenter.video.utils.VideoMetadata;
import com.archos.mediacenter.video.utils.AdditionalServiceSingleton;
import com.archos.medialib.Subtitle;
import com.archos.mediaprovider.video.VideoStore;
import com.archos.mediaprovider.video.VideoStoreImportImpl;
import com.archos.mediascraper.BaseTags;
import com.archos.mediascraper.ScrapeDetailResult;
import com.archos.environment.ArchosUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

import static com.archos.filecorelibrary.FileUtils.removeFileSlashSlash;
import static com.archos.mediacenter.video.utils.VideoPreferencesCommon.KEY_PLAYBACK_SPEED;
import static com.archos.mediascraper.StringUtils.stringContainsForced;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Created by alexandre on 28/08/15.
 */
public class PlayerService extends Service implements Player.Listener, IndexHelper.Listener {
    /*
        some explanations

        start playeractivity with specific Uri
        start PlayerService with the same intent
        PlayerService search for videoInfodb
        PlayerService send videoInfoDb to playerActivity which makes a choice between local and remote
        playerActivity send back chosen videoInfoDb
        PlayerService starts reading Video

        -

        PlayerActivity goes to floating mode :
            remove itself ad frontend with transition (removeFrontend(true))
            start floatingplayerservice
            FloatingPlayer binds to playerservice
            PlayerActivity unbind from playerservice
            PlayerActivity destroys itself
        addPlayerFrontend
        PlayerService starts itself with last intent
        onPrepared is called
        seeks to last position
     */

    private static final Logger log = LoggerFactory.getLogger(PlayerService.class);

    public static final String PLAYER_SERVICE_STARTED = "PLAYER_SERVICE_STARTED";

    public static final boolean AUDIO_SPEED_ON_THE_FLY = true;
    public static final boolean USE_NONETRACK_IF_SUB_LANG_NOT_FOUND = false;
    public static final int RESUME_NO = 0;
    public static final int RESUME_FROM_LAST_POS = 1;
    public static final int RESUME_FROM_BOOKMARK = 2;
    public static final int RESUME_FROM_REMOTE_POS = 3;
    public static final int RESUME_FROM_LOCAL_POS = 4;
    public static final String RESUME = "resume";

    private static final boolean PERIODIC_BOOKMARK_SAVE = true;
    private static final long COMPLETION_CHECK_INTERVAL = 5000L;
    private long mAutoCompletedVideoId = -1L;
    private boolean mStartedCompleted = false;
    private boolean mInitialResumeSeekPending = false;
    private boolean mUserSoughtBelowThreshold = false;
    private final Runnable mThresholdCheckTask = new Runnable() {
        @Override
        public void run() {
            if (mPlayer != null && mPlayer.isPlaying() && mVideoInfo != null
                    && mAutoCompletedVideoId != mVideoInfo.id) {
                long dur = mPlayer.getDuration();
                long pos = getBookmarkPosition();
                if (dur > 0 && pos > 0 && pos * 100L >= dur * 85L) {
                    saveVideoStateIfReady();
                    return;
                }
            }
            if (mPlayer != null && mPlayer.isPlaying()) {
                mHandler.postDelayed(this, COMPLETION_CHECK_INTERVAL);
            }
        }
    };

    public static final String PLAY_INTENT = "playerservice.play";
    public static final String PAUSE_INTENT = "playerservice.pause";
    public static final String EXIT_INTENT = "playerservice.exit";
    public static final String FULLSCREEN_INTENT = "playerservice.fullscreen";
    public static final String PLAYLIST_ID = "playlist_id";
    public static final String VIDEO = "extra_video";
    private static final long AUTO_SAVE_INTERVAL = 5000L;
    public static PlayerService sPlayerService;
    private SharedPreferences mPreferences;
    private PlayerFrontend mPlayerFrontend;
    private Handler mHandler;
    private static Player mPlayer;
    public static final String KEY_STREAMING_URI = "streaming_uri";
    private Uri mUri;
    private Uri mStreamingUri;
    private boolean mDatabaseInfoHasBeenRetrieved;
    private boolean mPlayOnResume;
    private long mVideoId;
    public PlayerState  mPlayerState = PlayerState.INIT;
    private MediaSessionCompat mSession;
    private UpdateNextTask mUpdateNextTask;
    private Uri mNextUri;
    private long mNextVideoId;
    // keep in sync with res/values/arrays.xml - pref_play_mode_entries
    private static final int PLAYMODE_SINGLE = 0;
    private static final int PLAYMODE_FOLDER = 1;
    private static final int PLAYMODE_REPEAT_SINGLE = 2;
    private static final int PLAYMODE_REPEAT_FOLDER = 3;
    private static final int PLAYMODE_BINGE = 4;

    public static final int LAST_POSITION_UNKNOWN = -1;
    public static final int LAST_POSITION_END = -2;

    public static final String KEY_ORIGINAL_TORRENT_URL = "original_torrent_uri";

    private static final String KEY_NETWORK_BOOKMARKS = "network_bookmarks";
    private static final String VIDEO_PLAYER_DEMO_MODE_EXTRA = "demo_mode";
    private boolean mForceSingleRepeatMode;

    public static final String PREFERENCE_LAST_TIME_VIDEO_PLAYED_UTC = "last_time_video_played_utc";

    private boolean mNetworkBookmarksEnabled;
    private int mLastPosition = -1;
    private String mSubtitleTimingKey;
    private Intent mSubtitleIdentityIntent;
    private int mStreamingOpenRequest;
    static final String EXTRA_STANDBY_POSITION = "cinema_standby_position_ms";
    private int mExplicitPosition = -1; // Position passed from intent (e.g., from floating player)
    private boolean mIsChangingSurface;
    private int mResume;
    private boolean firstTimeAudioCalled = true;

    private int mNewSubtitleTrack;
    private boolean mAudioSubtitleNeedUpdate;
    private Intent mIntent;
    public int mPlayMode=0;
    private int mAudioDelay;
    private float mAudioSpeed = 1.0f;
    private int mNewAudioTrack;
    public int mAudioFilt;
    public boolean mNightModeOn;
    private static final String KEY_AUDIO_FILT = "pref_audio_filt_int_key"; // used to be "pref_audio_filt_key", containing a string
    private static final String KEY_AUDIO_FILT_NIGHT = "pref_audio_filt_night_int_key";
    private boolean mCallOnDataUriOKWhenVideoInfoIsSet;
    private boolean mIsPreparingSubs;
    private boolean mDestroyed;
    private Runnable mAutoSaveTask;

    public enum PlayerState {
        INIT,
        PREPARING,
        PREPARED,
        PLAYING,
        PAUSED,
        STOPPED,
    }

    /* private static final int PLAYER_NOTIFICATION_ID = 5;
    private NotificationManager nm;
    private NotificationCompat.Builder nb;
    private static final String notifChannelId = "PlayerService_id";
    private static final String notifChannelName = "PlayerService";
    private static final String notifChannelDescr = "PlayerService"; */

    private boolean isSeeking = false;

    public boolean isSeeking() {
        return isSeeking;
    }

    public void setSeeking(boolean seek) {
        isSeeking = seek;
    }

    /* Torrent */


    private TorrentObserverService mTorrent;
    private int mTorrentFilePosition;
    private String mTorrentURL;
    private ServiceConnection mTorrentObserverServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName arg0, IBinder binder) {
            mTorrent  =  ((TorrentObserverService.TorrentServiceBinder) binder).getService();
            mTorrent.setParameters(mTorrentURL, mTorrentFilePosition);
            mTorrent.setObserver(mTorrentThreadObserver);
            mTorrent.start();
            // start();
        }

        @Override
        public void onServiceDisconnected(ComponentName arg0) {
            mTorrent = null;
        }
    };


    private TorrentObserverService.TorrentThreadObserver mTorrentThreadObserver = new TorrentObserverService.TorrentThreadObserver() {
        @Override
        public void setPort(int port) {
            if(mIntent.getData()!=null){
                mStreamingUri = Uri.parse("http://localhost:"+port+mIntent.getData().getPath());
            }
        } // we have to get the new port

        @Override
        public void setFilesList(ArrayList<String> files) {
            mTorrent.selectFile(mTorrentFilePosition);
        }

        @Override
        public void notifyDaemonStreaming() {
            mHandler.post(new Runnable() {
                @Override
                public void run() {
                    onDataUriOK();
                }
            });
        }

        @Override
        public void onEndOfTorrentProcess() {
        }

        @Override
        public void notifyObserver(String daemonString) {
            if(mPlayerFrontend!=null)
                mPlayerFrontend.onTorrentUpdate(daemonString);
        }

        @Override
        public void warnOnNotEnoughSpace() {
            if(mPlayerFrontend!=null)
                mPlayerFrontend.onTorrentNotEnoughSpace();
        }
    };

    /* Everything to update playmode */

    private static final String KEY_PLAY_MODE = "pref_play_mode_int_key"; // used to be "pref_play_mode_key", containing a string
    private static volatile int sOneShotPlayMode = -1;
    public static void requestBingePlayMode(boolean binge) { sOneShotPlayMode = binge ? PLAYMODE_BINGE : PLAYMODE_SINGLE; }

    /**
     * Updates mNextUri and mNextVideoId based on the media db or by scanning the directory
     * @param repeatFolder <ul>
     *              <li><b>true</b> starts again with first in folder<br>
     *              <li><b>false</b> ends after last in folder
     *              </ul>
     */
    private void updateNextVideo(boolean repeatFolder, boolean binge, boolean sync) {
        if (log.isDebugEnabled()) log.debug("updateNextVideo: repeatfolder {}, binge {}, sync {}", repeatFolder, binge, sync);
        // reset to nothing
        mNextUri = null;
        mNextVideoId = -1;
        if (mUpdateNextTask != null) {
            mUpdateNextTask.cancel(false);
            mUpdateNextTask.setListener(null);
        }
        mUpdateNextTask = new UpdateNextTask(getContentResolver(),(Video)mIntent.getSerializableExtra(VIDEO), mUri, null, -1, mIntent.getLongExtra(PLAYLIST_ID, -1));
        if (!sync) { // seems to be always the case in the calls
            mUpdateNextTask.setListener(new UpdateNextTask.Listener() {
                @Override
                public void onResult(Uri uri, long id) {
                    if (log.isDebugEnabled()) log.debug("updateNextVideo: UpdateNextTask onResult: next video and id {}, id: {}", uri, id);
                    mNextUri = uri;
                    mNextVideoId = id;
                    mUpdateNextTask = null;
                }
            });
            mUpdateNextTask.execute(repeatFolder, binge);
        } else {
            mUpdateNextTask.execute(repeatFolder, binge);
            UpdateNextTask.Result result = null;
            try {
                result = mUpdateNextTask.get();
            } catch (InterruptedException e) {
            } catch (ExecutionException e) {
            }
            if (result != null) {
                mNextUri = result.uri;
                mNextVideoId = result.id;
            } else {
                mNextUri = null;
                mNextVideoId = -1;
            }
            mUpdateNextTask = null;
        }
    }
    public void menuChangePlayMode(int which) {
        int newPlaymode = which; // Caution here, playmode values must be [0,n[
        if (newPlaymode != mPlayMode) {
            mPreferences.edit()
                    .putInt(KEY_PLAY_MODE, newPlaymode)
                    .apply(); // commit is blocking.. avoid!
            PlayerService.sPlayerService.setPlayMode(newPlaymode, false);
            mPlayMode = newPlaymode;
        }
    }

    public void setPlayMode(int newPlaymode, boolean wait) {
        mPlayMode = newPlaymode;
        if (log.isDebugEnabled()) log.debug("setPlaymode: new Playmode {}", newPlaymode);
        if (PLAYMODE_REPEAT_SINGLE == newPlaymode || mForceSingleRepeatMode) {
            mPlayer.setLooping(true);
            // just in Case we drop out to OnCompletion
            mNextUri = mUri;
            mNextVideoId = mVideoId;
        } else {
            mPlayer.setLooping(false);
            if (PLAYMODE_SINGLE == newPlaymode) {
                if (log.isDebugEnabled()) log.debug("setPlaymode: PLAYMODE_SINGLE");
                // clear next
                mNextUri = null;
                mNextVideoId = -1;
            } else if (PLAYMODE_FOLDER == newPlaymode) {
                if (log.isDebugEnabled()) log.debug("setPlaymode: PLAYMODE_FOLDER");
                updateNextVideo(false, false, wait);
            } else if (PLAYMODE_REPEAT_FOLDER == newPlaymode) {
                if (log.isDebugEnabled()) log.debug("setPlaymode: PLAYMODE_REPEAT_FOLDER");
                updateNextVideo(true, false, wait);
            } else if (PLAYMODE_BINGE == newPlaymode) {
                if (log.isDebugEnabled()) log.debug("setPlaymode: PLAYMODE_BINGE");
                updateNextVideo(false, true, wait);
            } else {
                if (log.isDebugEnabled()) log.debug("unknown Playmode: {}", newPlaymode);
            }
        }
    }

    /*
        TO TEST
        Indexing
        Scraping
        Trakt
        do not save on network when network resume disabled
     */
    @Override
    public void onCreate() {
        super.onCreate();

	AdditionalServiceSingleton.getInstance().bindToService(getApplicationContext());
        if (log.isDebugEnabled()) log.debug("onCreate()");
        sPlayerService = this;
        mHandler = new Handler();
        if (PERIODIC_BOOKMARK_SAVE) {
            mAutoSaveTask = new Runnable() {
                @Override
                public void run() {
                    if (mPlayer != null && mPlayer.isPlaying() && !mSeekInFlight) {
                        saveVideoStateIfReady(false);
                    }
                    if (mPlayer != null && mPlayer.isPlaying()) {
                        mHandler.postDelayed(mAutoSaveTask, AUTO_SAVE_INTERVAL);
                    }
                }
            };
        }
        mVideoObserver = new VideoObserver(new Handler());
        mPreferences = PreferenceManager.getDefaultSharedPreferences(this);

        if (Trakt.isTraktV2Enabled(this, mPreferences) && !PrivateMode.isActive()) {
            mTraktClient = new TraktService.Client(this, mTraktListener, false);
        }

        if (log.isDebugEnabled()) log.debug("onCreate: register headsetPluggedReceiver");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(headsetPluggedReceiver, new IntentFilter(Intent.ACTION_HEADSET_PLUG), Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(headsetPluggedReceiver, new IntentFilter(Intent.ACTION_HEADSET_PLUG));
        setPlayer();
        Intent intent = new Intent(PLAYER_SERVICE_STARTED);
        intent.setPackage(ArchosUtils.getGlobalContext().getPackageName());
        sendBroadcast(intent);
    }

    /* init variables from intent

        if dataUri is ok, start player loading process
        if mVideoInfo isn't null + uri of video info equals to intent uri : start video with videoinfo and current resume

     */

    public int onStartCommand(Intent intent, int flags, int startId) {
        if (log.isDebugEnabled()) log.debug("onStartCommand");
        super.onStartCommand(intent, flags, startId);
        return START_NOT_STICKY;
    }

    public void onStart(Intent intent) {
        onStart(intent, true);
    }

    private void onStart(Intent intent, boolean useLaunchSubtitleIdentity) {
        if (intent == null || intent.getData() == null) {
            return;
        }
        mStreamingOpenRequest++;
        mLastNativeSubtitleTrack = null;
        mCinemaSelectedSubtitleName = null;
        mCinemaManualSubtitle = false;
        firstTimeAudioCalled = true;
        mAutoCompletedVideoId = -1L;
        if (mHandler != null) mHandler.removeCallbacks(mThresholdCheckTask);
        if (log.isDebugEnabled()) log.debug("onStart() ");
        mCallOnDataUriOKWhenVideoInfoIsSet = true;
        mIntent = intent;
        boolean isDemoMode = (intent.getIntExtra(VIDEO_PLAYER_DEMO_MODE_EXTRA, 0) == 1);
        mNetworkBookmarksEnabled = mPreferences.getBoolean(KEY_NETWORK_BOOKMARKS, true);
        mAudioFilt = mPreferences.getInt(KEY_AUDIO_FILT, 0);
        mNightModeOn = mPreferences.getBoolean(KEY_AUDIO_FILT_NIGHT, false);
        mForceSingleRepeatMode = isDemoMode;
        int oneShot = sOneShotPlayMode;
        if (oneShot >= 0) {
            sOneShotPlayMode = -1;
            mPlayMode = oneShot;
            intent.putExtra("cinema_play_mode", oneShot);
        } else if (intent.hasExtra("cinema_play_mode")) {
            mPlayMode = intent.getIntExtra("cinema_play_mode", PLAYMODE_SINGLE);
        } else {
            mPlayMode = mPreferences.getInt(KEY_PLAY_MODE, PLAYMODE_SINGLE);
        }
        mResume = intent.getIntExtra(RESUME, RESUME_NO);
        if (log.isDebugEnabled()) log.debug("PlayerService.onStart: read mResume={} from intent", mResume);

        // Check if user had paused the video before - this persists in preferences
        boolean userPausedVideo = useLaunchSubtitleIdentity && intent.hasExtra(CinemaNativeAudioActivity.PLAY)
                ? !intent.getBooleanExtra(CinemaNativeAudioActivity.PLAY, true)
                : mPreferences.getBoolean("user_paused_video", false);
        if (log.isDebugEnabled()) log.debug("PlayerService.onStart: userPausedVideo={} from preferences", userPausedVideo);

        if (userPausedVideo) {
            // User had paused - preserve pause state
            if (log.isDebugEnabled()) log.debug("PlayerService.onStart: user had paused video, preserving mPlayOnResume = false");
            mPlayOnResume = false;
        } else {
            // New video or should play - reset to true
            if (log.isDebugEnabled()) log.debug("PlayerService.onStart: starting/resuming video, setting mPlayOnResume = true");
            mPlayOnResume = true;
        }

        // Standby checkpoints include a valid zero position.
        mExplicitPosition = intent.getIntExtra(EXTRA_STANDBY_POSITION, -1);
        if (mExplicitPosition < 0 && useLaunchSubtitleIdentity && intent.hasExtra(CinemaNativeAudioActivity.TRACK)) {
            mExplicitPosition = intent.getIntExtra("position", 0);
        }
        mSubtitleTimingKey = null;
        mSubtitleIdentityIntent = useLaunchSubtitleIdentity ? new Intent(intent) : null;

        // Check if floating player is passing position when switching between players
        if (mExplicitPosition < 0 && intent.hasExtra("floating_player_position")) {
            mExplicitPosition = intent.getIntExtra("floating_player_position", -1);
            if (log.isDebugEnabled()) log.debug("PlayerService.onStart: Found floating_player_position={}", mExplicitPosition);
        } else if (mExplicitPosition < 0 && intent.hasExtra("position")) {
            int position = intent.getIntExtra("position", -1);
            if (position > 0) {
                mExplicitPosition = position;
                if (log.isDebugEnabled()) log.debug("PlayerService.onStart: Found position extra={}", mExplicitPosition);
            }
        }

        mUri = intent.getData();
        mTorrentURL = mIntent.getStringExtra(PlayerActivity.KEY_TORRENT_URL);
        if(mIntent.hasExtra(KEY_ORIGINAL_TORRENT_URL)){
            mUri = Uri.parse(mIntent.getStringExtra(KEY_ORIGINAL_TORRENT_URL));
        }
        mUri = Uri.parse(removeFileSlashSlash(mUri.toString())); // we need to remove "file://"
        if (log.isDebugEnabled()) log.debug("onStart() {}", mUri);
        mStreamingUri = intent.getParcelableExtra(KEY_STREAMING_URI);
        if(mPlayerFrontend!=null)
            mPlayerFrontend.setUri(mUri, mStreamingUri);
        mVideoId = intent.getIntExtra("id", -1);
        if (log.isDebugEnabled()) log.debug("onStart mVideoId={}", mVideoId);
        mTorrentFilePosition = mIntent.getIntExtra(PlayerActivity.KEY_TORRENT, -1);

        // when mVideoInfo uri is the same as intent uri -> info has already been retrieved !
        if(mVideoInfo!=null&&mVideoInfo.uri.equals(mUri)){
            // Only override to RESUME_FROM_LAST_POS if not already set to RESUME_FROM_REMOTE_POS
            if (mResume != RESUME_FROM_REMOTE_POS) {
                mResume = RESUME_FROM_LAST_POS;
            }
            if (log.isDebugEnabled()) log.debug("PlayerService.onStart: URI matches existing mVideoInfo, mResume={}", mResume);
            mDatabaseInfoHasBeenRetrieved = true;
            // Always reload audio settings from preferences even when replaying same video
            mAudioDelay = mPreferences.getInt(getString(R.string.save_delay_setting_pref_key), 0);
            mAudioSpeed = getAudioSpeedFromPreferences();
            if (log.isDebugEnabled()) log.debug("onStart: mAudioSpeed={}", mAudioSpeed);
        }
        else {
            mVideoInfo = null; //reset info
            mDatabaseInfoHasBeenRetrieved = false;
            mAudioDelay = mPreferences.getInt(getString(R.string.save_delay_setting_pref_key), 0);
            mAudioSpeed = getAudioSpeedFromPreferences();
            if (log.isDebugEnabled()) log.debug("onStart: mAudioSpeed={}", mAudioSpeed);
        }
        if(mTorrentFilePosition>=0){
            mCallOnDataUriOKWhenVideoInfoIsSet = false;
            mPlayer.setIsTorrent(true);
            mPlayer.stayAwake(true);
            if(mTorrent==null){
                Intent connectionIntent = new Intent(this, TorrentObserverService.class);
                bindService(connectionIntent, mTorrentObserverServiceConnection,
                        Context.BIND_AUTO_CREATE);
            }
            else {
                mTorrent.setObserver(mTorrentThreadObserver);
                mTorrent.start();
            }
        }
        else if(!"content".equals(mUri.getScheme()) || intent.hasExtra(CinemaNativeAudioActivity.TRACK) && mStreamingUri != null)
            onDataUriOK();
        else if(mVideoId==-1){
            Uri correctedUri = null;
            try {
                correctedUri = FileUtils.getRealUriFromVideoURI(this, mUri);
            } catch (Exception e) {
                log.warn("onStart: getRealUriFromVideoURI failed for {}", mUri, e);
            }
            if(correctedUri!=null) {
                if (log.isDebugEnabled()) log.debug("onStart: correctedUri {}", correctedUri);
                mUri = Uri.parse(removeFileSlashSlash(correctedUri.toString()));
                if (!"content".equals(correctedUri.getScheme())) {
                    if (mStreamingUri == null || "content".equals(mStreamingUri.getScheme())) {
                        mStreamingUri = mUri;
                    }
                    onDataUriOK();
                }
            }
        }
        if (log.isDebugEnabled()) log.debug("onStart: mIndexHelper != null {}", String.valueOf(mIndexHelper != null));

        // store file that is playing: this is too soon at this point because information is not available do it later in onStreamingUriOK
        if (log.isDebugEnabled()) log.debug("onStart videoUri {}, videoId {}, mVideoInfo.id={}, mVideoInfo.uri={}", mUri, mVideoId, (mVideoInfo != null ? mVideoInfo.id : "null"), (mVideoInfo != null ? mVideoInfo.uri : "null"));
        //CustomApplication.setLastVideoPlayedId(mVideoId);
        //CustomApplication.setLastVideoPlayedUri(mUri);

        if(mIndexHelper!=null&&mVideoInfo==null) {
            if (log.isDebugEnabled()) log.debug("onStart: mIndexHelper != null, call requestVideoDb()");
            requestVideoDb();
        } else if(mVideoInfo!=null){
            if (log.isDebugEnabled()) log.debug("onStart: mVideoInfo != null, call mPlayerFrontend.onVideoDb");
            mPlayerFrontend.onVideoDb(mVideoInfo, null);
        }
        if (ArchosFeatures.isAndroidTV(this) && !PrivateMode.isActive()) {
            setNowPlayingCard();
        }
    }

    public Uri getStreamingUri() {
        return mStreamingUri;
    }

    /* public void stopStatusbarNotification(){
        nm.cancel(PLAYER_NOTIFICATION_ID);
        stopForeground(true);
    }*/ 

    /* public void startStatusbarNotification(boolean isDicreteOrMinimized) {

        // need to do that early to avoid ANR on Android 26+
        nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel nc = new NotificationChannel(notifChannelId, notifChannelName,
                    NotificationManager.IMPORTANCE_LOW);
            nc.setDescription(notifChannelDescr);
            if (nm != null)
                nm.createNotificationChannel(nc);
        }
        nb = new NotificationCompat.Builder(this, notifChannelId)
                .setSmallIcon(R.drawable.cinema_tv_notification)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setTicker(null).setOnlyAlertOnce(true).setOngoing(true).setAutoCancel(true);

        Intent playIntent = new Intent(PLAY_INTENT);
        PendingIntent playPendingIntent = PendingIntent.getBroadcast(this, 1, playIntent,
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) ? PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT : PendingIntent.FLAG_UPDATE_CURRENT);

        Intent pauseIntent = new Intent(PAUSE_INTENT);
        PendingIntent pausePendingIntent = PendingIntent.getBroadcast(this, 2, pauseIntent,
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) ? PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT : PendingIntent.FLAG_UPDATE_CURRENT);

        Intent fullscreenIntent = new Intent(FULLSCREEN_INTENT);
        PendingIntent fullscreenPendingIntent = PendingIntent.getBroadcast(this, 3, fullscreenIntent,
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) ? PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT : PendingIntent.FLAG_UPDATE_CURRENT);

        Intent notificationIntent = new Intent("DISPLAY_FLOATING_PLAYER");
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, notificationIntent,
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) ? PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT : PendingIntent.FLAG_UPDATE_CURRENT);

        PendingIntent exitIntent = PendingIntent.getBroadcast(this, 4, new Intent(EXIT_INTENT),
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) ? PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT : PendingIntent.FLAG_UPDATE_CURRENT);

        nb.setContentIntent(contentIntent);
        String title = "";
        if(getVideoInfo()!=null&&PlayerService.sPlayerService.getVideoInfo().scraperTitle!=null&&!PlayerService.sPlayerService.getVideoInfo().scraperTitle.isEmpty())
            title = sPlayerService.getVideoInfo().scraperTitle;
        else if(getVideoInfo()!=null&&getVideoInfo().title!=null)
            title = getVideoInfo().title;
        else
            title = FileUtils.getFileNameWithoutExtension(mUri);
        nb.setContentTitle(getString(R.string.now_playing));
        nb.setContentText(title);
        if (mPlayer != null) {
            if (mPlayer.isPlaying()) {
                nb.addAction(new NotificationCompat.Action(R.drawable.video_pause, getString(R.string.floating_player_pause), pausePendingIntent));
            } else if (mPlayer.isInPlaybackState()) {
                nb.addAction(new NotificationCompat.Action(R.drawable.video_play, getString(R.string.floating_player_play), playPendingIntent));
            }
        }

        if (isDicreteOrMinimized) {
            nb.addAction(new NotificationCompat.Action(R.drawable.ic_menu_unfade, getString(R.string.floating_player_restore), contentIntent));
        } else {
            nb.addAction(new NotificationCompat.Action(R.drawable.video_format_fullscreen, getString(R.string.format_fullscreen), fullscreenPendingIntent));
        }

        nb.setDeleteIntent(exitIntent);

        //notif.bigContentView = new RemoteViews(getPackageName(), R.layout.notification_controls);
        ServiceCompat.startForeground(this, PLAYER_NOTIFICATION_ID, nb.build(),
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK : 0
        );
    } */ 


    private int getLastPosition(VideoDbInfo videoInfo, int resume) {
        int lastPosition = 0;

        // If an explicit position was passed from intent (e.g., from floating player), use it
        if (mExplicitPosition >= 0) {
            if (log.isDebugEnabled()) log.debug("getLastPosition: Using explicit position={}", mExplicitPosition);
            return mExplicitPosition;
        }

        if (resume != RESUME_NO && (videoInfo.lastTimePlayed > 0 || resume == RESUME_FROM_REMOTE_POS)) {
            if (mResume == RESUME_FROM_LAST_POS || mResume == RESUME_FROM_REMOTE_POS || mResume ==  RESUME_FROM_LOCAL_POS) {
                lastPosition = videoInfo.resume;
            } else if (mResume == RESUME_FROM_BOOKMARK) {
                lastPosition = videoInfo.bookmark;
            }
            if (lastPosition <= 0) {
                return 0;
            }
        } else {
        }
        return lastPosition;
    }

    private void onDataUriOK() {
        if (log.isDebugEnabled()) log.debug("onDataUriOK {}", mUri);
        mCallOnDataUriOKWhenVideoInfoIsSet = false;
        //we check if we have a streaming uri, if we don't, streaming Uri must be equal to mUri
        if (mStreamingUri == null) {
            mStreamingUri = mUri;
        }
        //streamingUri shouldn't start by upnp otherwise player won't be able to play it
        if ("upnp".equals(mStreamingUri.getScheme())) {
            StreamUriFinder streamUriFinder = new StreamUriFinder(mStreamingUri, this);
            streamUriFinder.setListener(new StreamUriFinder.Listener() {
                @Override
                public void onUriFound(Uri uri) {
                    mStreamingUri = uri;
                    onStreamingUriOK();
                }

                @Override
                public void onError() {
                    //TODO error
                    //mHandler.sendEmptyMessage(MSG_ERROR_UPNP);
                }
            });
            streamUriFinder.start();
        }
        else
            onStreamingUriOK();
    }

    private String mCinemaSelectedSubtitleName;
    private volatile boolean mCinemaManualSubtitle;
    private VideoMetadata.SubtitleTrack mLastNativeSubtitleTrack;
    private volatile String mCinemaSubtitleDiagnostic="not initialized";
    private volatile String mCinemaAudioDiagnostic="not initialized";
    public void rememberManualSubtitleChoice() {
        CinemaTrackChoices.clearEmbedded(this, mUri);
        mCinemaManualSubtitle = true;
        mCinemaSelectedSubtitleName = null;
        if (mUri != null) mPreferences.edit().putBoolean(com.archos.mediacenter.video.leanback.cinema.SubtitleStorage.preferenceKey(mUri)+"_manual",true)
                .remove(com.archos.mediacenter.video.leanback.cinema.SubtitleStorage.preferenceKey(mUri)+"_name").apply();
    }
    public void reloadDownloadedSubtitle() {
        reloadDownloadedSubtitle(CinemaTrackChoices.subtitleFile(CinemaTrackChoices.primaryChoice(this, mUri)));
    }
    public void reloadDownloadedSubtitle(Uri selected) {
        mCinemaManualSubtitle = false;
        mCinemaSelectedSubtitleName = selected == null ? null : selected.getLastPathSegment();
        if (mVideoInfo != null) {
            mVideoInfo.subtitleTrack = -1;
            mVideoInfo.subtitleLanguage = null;
        }
        if (mUri != null) SubtitleManager.invalidateCache(mUri);
        prepareSubs();
    }

    private void prepareSubs() {
        if (log.isDebugEnabled()) log.debug("prepareSubs: checking cache for mUri={}", mUri);
        if(!mIsPreparingSubs) {
            mIsPreparingSubs = true;
            // Only use cache for local files. Remote files (SMB, FTP, etc.) need to be copied locally
            // by privatePrefetchSub() before AVOS can access them. Skipping this causes subtitles to disappear.
            // See: https://github.com/nova-video-player/aos-AVP/issues/1605
            boolean isLocalFile = FileUtils.isLocal(mUri);
            List<SubtitleManager.SubtitleFile> cachedFiles = null;
            if (isLocalFile) {
                // Check if raw subtitle files are cached (within 10 second TTL)
                // If cached, we can skip the expensive enumeration
                cachedFiles = SubtitleManager.getCachedSubtitleFiles(mUri);
            } else {
                if (log.isDebugEnabled()) log.debug("prepareSubs: skipping cache for remote file (requires local copy): {}", mUri);
            }

            if (cachedFiles != null) {
                if (log.isDebugEnabled()) log.debug("prepareSubs: cache HIT - found {} cached subtitle files, skipping enumeration", cachedFiles.size());
                // Check if AVOS metadata is also cached
                VideoMetadata cachedMetadata =
                        SubtitleManager.getCachedProcessedMetadata(mUri);
                if (cachedMetadata != null) {
                    if (log.isDebugEnabled()) log.debug("prepareSubs: cache HIT for both files AND metadata - using cached AVOS metadata, skipping checkSubtitles entirely");
                    // Both file list and AVOS result cached - skip all processing
                    onSubtitleMetadataUpdated(cachedMetadata, cachedMetadata.getSubtitleTrack(0) != null ? 0 : -1);
                    mIsPreparingSubs = false;
                    return;
                } else {
                    if (log.isDebugEnabled()) log.debug("prepareSubs: cache HIT for files, but not metadata - will call checkSubtitles");
                    // Files cached but not AVOS result - call checkSubtitles to process them
                    mIsPreparingSubs = false;
                    mPlayer.checkSubtitles();
                    return;
                }
            }

            if (log.isDebugEnabled()) log.debug("prepareSubs: cache MISS - proceeding with normal enumeration");
            SubtitleManager subtitleManager =
                    new SubtitleManager(this, new SubtitleManager.Listener() {
                        @Override
                        public void onAbort() {
                            mIsPreparingSubs = false;
                        }

                        @Override
                        public void onError(Uri uri, Exception e) {
                            mIsPreparingSubs = false;
                        }

                        @Override
                        public void onSuccess(Uri uri) {
                            if (log.isDebugEnabled()) log.debug("prepareSubs: onSuccess request player to check subs if {} = {}", mUri, uri);
                            mIsPreparingSubs = false;
                            if(mUri.equals(uri)) {
                                // Check if AVOS metadata is cached (within 10 second TTL)
                                VideoMetadata cachedMetadata =
                                        SubtitleManager.getCachedProcessedMetadata(mUri);
                                if (cachedMetadata != null) {
                                    if (log.isDebugEnabled()) log.debug("prepareSubs: onSuccess - using cached AVOS metadata, skipping checkSubtitles");
                                    // Use cached metadata directly instead of querying AVOS again
                                    onSubtitleMetadataUpdated(cachedMetadata, cachedMetadata.getSubtitleTrack(0) != null ? 0 : -1);
                                } else {
                                    if (log.isDebugEnabled()) log.debug("prepareSubs: onSuccess - no cached metadata, calling checkSubtitles");
                                    mPlayer.checkSubtitles(); // will trigger subs reload
                                }
                            }
                        }

                        @Override
                        public void onNoSubtitlesFound(Uri uri) {
                            mIsPreparingSubs = false;
                            if(uri.equals(mUri)&&mVideoInfo!=null&&mPlayer.getVideoMetadata()!=null)
                                onSubtitleMetadataUpdated(mPlayer.getVideoMetadata(),mNewSubtitleTrack);
                        }
                    });
            subtitleManager.preFetchHTTPSubtitlesAndPrepareUpnpSubs(mUri, mStreamingUri);
        } else {
            if (log.isDebugEnabled()) log.debug("prepareSubs: already preparing subs");
        }
    }

    private void onStreamingUriOK() {
        if (Looper.myLooper() != mHandler.getLooper()) {
            mHandler.post(this::onStreamingUriOK);
            return;
        }
        if (mDestroyed || mPlayer == null || mUri == null || mStreamingUri == null) return;
        if (log.isDebugEnabled()) log.debug("onStreamingUriOK");
        if(mPlayerFrontend!=null)
            mPlayerFrontend.setUri(mUri, mStreamingUri);
        final int request = ++mStreamingOpenRequest;
        final Uri source = mStreamingUri;
        final Player target = mPlayer;
        final var headers = buildStreamingHeaders();
        long libraryId = mVideoInfo != null && mUri.equals(mVideoInfo.uri) && mVideoInfo.id > 0
                ? mVideoInfo.id : mVideoId;
        if (libraryId <= 0 && mSubtitleIdentityIntent != null) {
            libraryId = mSubtitleIdentityIntent.getLongExtra("cinema_filter_video_id", -1L);
        }
        mSubtitleTimingKey = SubtitleStorage.timingKey(mUri, libraryId, mSubtitleIdentityIntent);
        final String timingKey = mSubtitleTimingKey;
        new Thread(() -> {
            long offsetMs = -UnifiedSubtitleConfig.defaultDelayMs(this);
            try (SubtitleStorage storage = new SubtitleStorage(this)) {
                offsetMs = storage.readOffsetMs(timingKey, offsetMs);
            } catch (android.database.sqlite.SQLiteException error) {
                log.warn("Could not read subtitle timing", error);
            }
            int delay = (int) -CinemaSubtitleTimingOverlay.clamp(offsetMs);
            mHandler.post(() -> {
                if (!mDestroyed && request == mStreamingOpenRequest && target == mPlayer) {
                    target.setVideoURI(source, headers, delay);
                }
            });
        }, "CinemaSubtitleStartup").start();
    }

    void saveSubtitleOffset(long offsetMs) {
        try (SubtitleStorage storage = new SubtitleStorage(this)) {
            storage.saveOffsetMs(mSubtitleTimingKey, offsetMs);
        } catch (android.database.sqlite.SQLiteException error) {
            log.warn("Could not save subtitle timing", error);
            Toast.makeText(this, com.archos.mediacenter.video.leanback.cinema.CinemaUi.label(this,
                    "تعذّر حفظ توقيت الترجمة", "Could not save subtitle timing"), Toast.LENGTH_SHORT).show();
        }
    }

    int suspendForStandby() {
        if (mPlayer == null) return -1;
        boolean capturePosition = mPlayer.isInPlaybackState() && !mSeekInFlight;
        mPlayer.setScreenOff(true);
        int exactPosition = capturePosition ? mPlayer.getCurrentPosition() : mLastPosition;
        if (exactPosition >= 0) mLastPosition = exactPosition;
        return exactPosition;
    }

    private java.util.Map<String, String> buildStreamingHeaders() {
        java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
        if (mIntent != null) {
            for (String bundleKey : new String[]{"headers", "channel_headers"}) {
                android.os.Bundle b = mIntent.getBundleExtra(bundleKey);
                if (b != null) {
                    for (String k : b.keySet()) {
                        Object v = b.get(k);
                        if (k != null && !k.isBlank() && v instanceof String sv && !sv.isBlank()) {
                            map.put(k, sv);
                        }
                    }
                }
            }
            String ua = mIntent.getStringExtra("channel_ua");
            if (ua != null && !ua.isBlank() && !map.containsKey("User-Agent")) map.put("User-Agent", ua);
            String ref = mIntent.getStringExtra("channel_referer");
            if (ref != null && !ref.isBlank() && !map.containsKey("Referer")) map.put("Referer", ref);
        }
        if (mStreamingUri != null) {
            String scheme = mStreamingUri.getScheme();
            if (("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && map.keySet().stream().noneMatch("User-Agent"::equalsIgnoreCase)) {
                map.put("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
            }
        }
        return map.isEmpty() ? null : map;
    }

    public void setPlayer(){
        if(mPlayer!=null)
            mPlayer.setListener(null);
        else if (log.isDebugEnabled()) log.debug("setPlayer: mPlayer is null");
        if(Player.sPlayer==null) {
            if (log.isDebugEnabled()) log.debug("setPlayer: Player.sPlayer is null allocating a new one");
            Player.sPlayer = new Player(this, null, null, false);
        } else {
            if (log.isDebugEnabled()) log.debug("setPlayer: Player.sPlayer is not null");
        }
        mPlayer = Player.sPlayer;
        mPlayer.setListener(this);
    }

    /*
        Player
     */

    public interface PlayerFrontend extends Player.Listener{
        void onAudioError(boolean isNotSupported, String msg);

        void onVideoDb(VideoDbInfo info, VideoDbInfo remoteInfo);

        void setUri(Uri mUri, Uri streamingUri);

        void setVideoInfo(VideoDbInfo mVideoInfo);

        void onEnd();

        void onTorrentUpdate(String daemonString);

        void onTorrentNotEnoughSpace();

        void onFrontendDetached();

        void onFirstPlay();
        // mHandler.sendMessage(mHandler.obtainMessage(MSG_TORRENT_STARTED));
    }

    public void removePlayerFrontend(PlayerFrontend playerFrontend, boolean prepareForSurfaceSwitch) {
        if(mPlayerFrontend!=playerFrontend)
            return;
        if (log.isDebugEnabled()) log.debug("removePlayerFrontend {}", String.valueOf(prepareForSurfaceSwitch));
        mIsChangingSurface = prepareForSurfaceSwitch;
        mPlayerFrontend = null;
        stopAndSaveVideoState();
        Player.sPlayer.setListener(null);
        Player.sPlayer = null;
        playerFrontend.onFrontendDetached();
        if (!prepareForSurfaceSwitch) {
            mVideoInfo = null;
            stopSelf();
        }
    }

    /**
     *
     * @return player progress in milli when available
     */
    private int getBookmarkPosition() {
        if (mPlayer.getDuration() != 0) {
            int position = mPlayer.getCurrentPosition();
            return Math.max(0, position);
        } else {
            return mPlayer.getRelativePosition();
        }
    }

    private boolean mSeekInFlight = false;

    public long getCurrentVideoId() {
        return mVideoInfo != null ? mVideoInfo.id : -1L;
    }

    public void saveVideoStateIfReady(){
        saveVideoStateIfReady(true);
    }

    public void saveVideoStateIfReady(boolean pushRemote){
        if(mIndexHelper!=null) {
            if ((mPlayerState != PlayerState.INIT && mPlayerState != PlayerState.PREPARING)) {// if it has really been played at least once, otherwise it would overwrite lastresume with 0
                if (log.isDebugEnabled()) log.debug("saveVideoStateIfReady");
                if (mLastPosition != LAST_POSITION_END) {//if last position, we went there through "onCompletion"
                    // If a seek is currently in flight, keep the target seek position; otherwise capture exact current position in ms
                    if (mSeekInFlight && mLastPosition >= 0) {
                        if (log.isDebugEnabled()) log.debug("saveVideoStateIfReady: seek in flight, keeping target position {}", mLastPosition);
                    } else if (mPlayer != null) {
                        int pos = mPlayer.getCurrentPosition();
                        if (pos > 0 || (mPlayer.isInPlaybackState() && mLastPosition < 0)) {
                            mLastPosition = pos;
                        }
                        if (log.isDebugEnabled()) log.debug("saveVideoStateIfReady: updated to exact position {}", mLastPosition);
                    }
                }
                String uriStr = mUri != null ? mUri.toString() : "";
                boolean isPhoneServerStream = uriStr.toLowerCase(java.util.Locale.ROOT).contains(":8766/")
                        || uriStr.toLowerCase(java.util.Locale.ROOT).contains("/proxy/")
                        || uriStr.toLowerCase(java.util.Locale.ROOT).contains("/local/");
                if (mIntent != null && (mIntent.getBooleanExtra("is_live_cast", false)
                        || mIntent.getBooleanExtra("exclude_from_history", false)
                        || "phone_local_media".equals(mIntent.getStringExtra("source_type"))
                        || isPhoneServerStream
                        || com.archos.mediacenter.video.leanback.cinema.CinemaWatchStore.isEphemeralLiveCast(
                                uriStr, mVideoInfo != null ? mVideoInfo.title : "",
                                mIntent.getStringExtra("media_type"), mIntent.getStringExtra("imdb_id"),
                                mIntent.getLongExtra("tmdb_id", 0L)))) {
                    return;
                }
                if (isPhoneServerStream) {
                    return;
                }
                if (mVideoInfo != null && !PrivateMode.isActive()) {
                    int duration = mPlayer != null ? mPlayer.getDuration() : 0;
                    if (duration > 0)
                        mVideoInfo.duration = duration;
                    if (mVideoInfo.id > 0 && mAutoCompletedVideoId == mVideoInfo.id && !mUserSoughtBelowThreshold) {
                        mLastPosition = LAST_POSITION_END;
                        mVideoInfo.resume = LAST_POSITION_END;
                        mVideoInfo.traktSeen = Trakt.TRAKT_DB_MARKED;
                        com.archos.mediacenter.video.leanback.cinema.CinemaMediaTime.rememberState(
                                mVideoInfo.id, mVideoInfo.uri != null ? mVideoInfo.uri : mUri, mVideoInfo.duration, LAST_POSITION_END);
                        mIndexHelper.writeVideoInfo(mVideoInfo, mNetworkBookmarksEnabled);
                        return;
                    }
                    boolean completedByThreshold = mLastPosition > 0 && mVideoInfo.duration > 0
                            && (long) mLastPosition * 100L >= (long) mVideoInfo.duration * 85L;
                    if (completedByThreshold) {
                        mLastPosition = LAST_POSITION_END;
                    } else if (mStartedCompleted && mLastPosition <= 1000 && !mUserSoughtBelowThreshold) {
                        mLastPosition = LAST_POSITION_END;
                    }
                    mVideoInfo.resume = mLastPosition;
                    if (mLastPosition == LAST_POSITION_END || mStartedCompleted) {
                        mVideoInfo.traktSeen = Trakt.TRAKT_DB_MARKED;
                    }
                    com.archos.mediacenter.video.leanback.cinema.CinemaMediaTime.rememberState(
                            mVideoInfo.id, mVideoInfo.uri != null ? mVideoInfo.uri : mUri, mVideoInfo.duration, mVideoInfo.resume);
                    if (mLastPosition == LAST_POSITION_END && mVideoInfo.id > 0) {
                        final long finishedId = mVideoInfo.id;
                        mAutoCompletedVideoId = finishedId;
                        final Context appCtx = getApplicationContext();
                        final String titleSnap = mVideoInfo.scraperTitle != null && !mVideoInfo.scraperTitle.isEmpty() ? mVideoInfo.scraperTitle : mVideoInfo.title;
                        final String uriSnap = mVideoInfo.uri != null ? mVideoInfo.uri.toString() : (mUri != null ? mUri.toString() : "");
                        final long durSnap = mVideoInfo.duration;
                        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
                            try {
                                android.content.ContentValues cv = new android.content.ContentValues();
                                cv.put(VideoStore.Video.VideoColumns.BOOKMARK, LAST_POSITION_END);
                                cv.put(VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN, Trakt.TRAKT_DB_MARKED);
                                cv.put(VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED, System.currentTimeMillis() / 1000L);
                                appCtx.getContentResolver().update(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, cv,
                                        VideoStore.Video.VideoColumns._ID + "=?", new String[]{Long.toString(finishedId)});
                            } catch (Exception ignored) {}
                            var desc = com.archos.mediacenter.video.leanback.cinema.CinemaWatchStore.resolvePlaybackDescriptor(appCtx, finishedId, uriSnap, titleSnap);
                            com.archos.mediacenter.video.leanback.cinema.CinemaLinkServer.broadcastWatchSync(
                                    com.archos.mediacenter.video.leanback.cinema.CinemaWatchStore.buildSyncRecordJson(
                                            desc.canonicalKey(), desc.streamKey(), "tv", titleSnap, desc.mediaType(),
                                            desc.imdbId(), desc.tmdbId(), desc.season(), desc.episode(),
                                            0L, Math.max(0L, durSnap), true, false, System.currentTimeMillis()));
                            com.archos.mediacenter.video.leanback.cinema.CinemaWatchStore.pushPlaybackScrobbleAsync(
                                    appCtx, finishedId, uriSnap, titleSnap, desc.mediaType(),
                                    desc.imdbId(), desc.tmdbId(), desc.season(), desc.episode(),
                                    Math.max(1L, durSnap), Math.max(1L, durSnap), true);
                            com.archos.mediacenter.video.leanback.cinema.CinemaWatchStore.syncWithTraktAsync(appCtx);
                        });
                    } else if (mLastPosition > 1000 && mVideoInfo.id > 0) {
                        final long playedId = mVideoInfo.id;
                        final boolean keepWatched = mStartedCompleted || mVideoInfo.traktSeen == Trakt.TRAKT_DB_MARKED;
                        final boolean doPushRemote = pushRemote;
                        final Context appCtx = getApplicationContext();
                        final String titleSnap = mVideoInfo.scraperTitle != null && !mVideoInfo.scraperTitle.isEmpty() ? mVideoInfo.scraperTitle : mVideoInfo.title;
                        final String uriSnap = mVideoInfo.uri != null ? mVideoInfo.uri.toString() : (mUri != null ? mUri.toString() : "");
                        final long posSnap = mLastPosition;
                        final long durSnap = mVideoInfo.duration;
                        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
                            if (keepWatched) {
                                try {
                                    android.content.ContentValues cv = new android.content.ContentValues();
                                    cv.put(VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN, Trakt.TRAKT_DB_MARKED);
                                    appCtx.getContentResolver().update(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, cv,
                                            VideoStore.Video.VideoColumns._ID + "=?", new String[]{Long.toString(playedId)});
                                } catch (Exception ignored) {}
                            }
                            var desc = com.archos.mediacenter.video.leanback.cinema.CinemaWatchStore.resolvePlaybackDescriptor(appCtx, playedId, uriSnap, titleSnap);
                            com.archos.mediacenter.video.leanback.cinema.CinemaWatchStore.clearContinueTombstone(
                                    appCtx, desc.canonicalKey(), desc.streamKey(), uriSnap, titleSnap,
                                    desc.imdbId(), desc.tmdbId(), desc.season(), desc.episode());
                            if (doPushRemote) {
                                com.archos.mediacenter.video.leanback.cinema.CinemaLinkServer.broadcastWatchSync(
                                        com.archos.mediacenter.video.leanback.cinema.CinemaWatchStore.buildSyncRecordJson(
                                                desc.canonicalKey(), desc.streamKey(), "tv", titleSnap, desc.mediaType(),
                                                desc.imdbId(), desc.tmdbId(), desc.season(), desc.episode(),
                                                posSnap, Math.max(0L, durSnap), keepWatched || desc.watched(), false, System.currentTimeMillis()));
                                com.archos.mediacenter.video.leanback.cinema.CinemaWatchStore.pushPlaybackScrobbleAsync(
                                        appCtx, playedId, uriSnap, titleSnap, desc.mediaType(),
                                        desc.imdbId(), desc.tmdbId(), desc.season(), desc.episode(),
                                        posSnap, durSnap, false);
                            }
                        });
                    }
                    long utcSeconds = System.currentTimeMillis() / 1000L;
                    // Save UTC seconds only if the video has been scraped (has media information)
                    if (mVideoInfo.scraperTitle != null && !mVideoInfo.scraperTitle.isEmpty()) {
                        PreferenceManager.getDefaultSharedPreferences(this)
                                .edit()
                                .putLong(PREFERENCE_LAST_TIME_VIDEO_PLAYED_UTC, utcSeconds)
                                .apply();
                        if (log.isDebugEnabled()) log.debug("saveVideoStateIfReady: saved last video played UTC timestamp {}", utcSeconds);
                    }
                    // saving seconds since the Unix epoch (January 1, 1970, 00:00:00 UTC) and this value is in UTC
                    // traktResume is set to -resume unless synced
                    mVideoInfo.lastTimePlayed = utcSeconds;
                    log.info("saveVideoStateIfReady: save bookmark at {} for videoId {}", mVideoInfo.lastTimePlayed, mVideoInfo.id);
                    mIndexHelper.writeVideoInfo(mVideoInfo, mNetworkBookmarksEnabled);
                    // disable periodic trakt save this should be done with pauseTrakt() anyway
                    //stopTrakt(); //this writes mVideoInfo.traktResume
                    // BootupRecommendationService is for before Android O otherwise TV channels are used
                    if (pushRemote && ArchosFeatures.isAndroidTV(this))
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                            Intent intent = new Intent(BootupRecommandationService.UPDATE_ACTION);
                            intent.setPackage(ArchosUtils.getGlobalContext().getPackageName());
                            sendBroadcast(intent);
                        } else
                            ChannelManager.refreshChannels(this);
                }
            }
        }
    }

    public void stopAndSaveVideoState(){
        mStreamingOpenRequest++;
        if (log.isDebugEnabled()) log.debug("stopAndSaveVideoState");
        if(mIndexHelper!=null) {
            mIndexHelper.abort(); //too late : do not retrieve db info
            saveVideoStateIfReady();
            if ((mPlayerState != PlayerState.INIT && mPlayerState != PlayerState.PREPARING)) {
                if (log.isDebugEnabled()) log.debug("stopAndSaveVideoState: stopTrakt");
                stopTrakt();
            }
            if (mUpdateNextTask != null) {
                mUpdateNextTask.cancel(false);
                mUpdateNextTask.setListener(null);
                mUpdateNextTask = null;
            }
            if (PERIODIC_BOOKMARK_SAVE)
                mHandler.removeCallbacks(mAutoSaveTask);
            mHandler.removeCallbacks(mThresholdCheckTask);
            mPlayer.pause(PlayerController.STATE_OTHER);
            mPlayer.stopPlayback();
            mPlayerState = PlayerState.STOPPED;
            TorrentObserverService.staticExitProcess();
            TorrentObserverService.killProcess();
            if (ArchosFeatures.isAndroidTV(this) && !PrivateMode.isActive()) {
                stopNowPlayingCard();
            }
        }
    }
    public Intent getLastIntent(){
        return mIntent;

    }

    /**
     * be aware that if playerFrontend != mPlayerFrontend, Player.sPlayer will be set to null
     * @param playerFrontend
     */
    public void switchPlayerFrontend(PlayerFrontend playerFrontend) {
        if(mPlayerFrontend!=null&&mPlayerFrontend!=playerFrontend)
            removePlayerFrontend(mPlayerFrontend, true);
        mPlayerFrontend= playerFrontend;

        if(mUri!=null)
            playerFrontend.setUri(mUri,mStreamingUri);
        if (log.isDebugEnabled()) log.debug("switchPlayerFrontend {}", String.valueOf(mVideoInfo != null));

        if(mVideoInfo!=null)
            playerFrontend.setVideoInfo(mVideoInfo);

        mIsChangingSurface = false;
    }

    /**
     *
     * @return player progress in percentage
     */
    private int getPlayerProgress() {
        if (log.isDebugEnabled()) log.debug("getPlayerProgress");
        if (Player.sPlayer == null || mVideoInfo == null)
            return 0;
        if (mLastPosition == LAST_POSITION_END)
            return 100;
        int progress = 0;
        int position = Player.sPlayer.getCurrentPosition();
        int duration = mVideoInfo.duration;
        if (duration <= 0) {
            duration = Player.sPlayer.getDuration();
        }
        if (position >= 0 && duration >= 0)
            progress = (int) (position / (double) duration * 100);

        return progress;
    }


    /*
        Trakt
     */

    // TODO MARC not sure we need to do this: only on pause
    private final Runnable mTraktWatchingRunnable = new Runnable() {
        @Override
        public void run() {
            if (log.isDebugEnabled()) log.debug("mTraktWatchingRunnable");
            if (Player.sPlayer != null) {
                mTraktClient.watching(mVideoInfo, getPlayerProgress());
                mHandler.postDelayed(mTraktWatchingRunnable, Trakt.WATCHING_DELAY_MS);
            }
        }
    };

    private void startTrakt() {
        if (log.isDebugEnabled()) log.debug("startTrakt");
        if (mTraktClient != null) {
            mTraktError = false;
            mTraktLiveScrobblingEnabled = Trakt.isLiveScrobblingEnabled(mPreferences);
            if (mTraktLiveScrobblingEnabled) {
                if (mVideoInfo == null) {
                    log.error("startTrakt: mVideoInfo is null, cannot start Trakt!");
                    return;
                }
                int progress = getPlayerProgress();
                mVideoInfo.traktResume = -progress; // traktResume is set to -resume unless synced with trakt
                mVideoInfo.duration = Player.sPlayer.getDuration();
                if (log.isDebugEnabled()) log.debug("startTrakt: trakt watching progress={}", progress);
                mTraktClient.watching(mVideoInfo, progress);
                mHandler.postDelayed(mTraktWatchingRunnable, Trakt.WATCHING_DELAY_MS);
                mTraktWatching = true;
            }
        }
    }

    private void stopTrakt() {
        if (log.isDebugEnabled()) log.debug("stopTrakt");
        if (mTraktClient != null) {
            if (log.isDebugEnabled()) log.debug("stopTrakt: mTraktClient != null, mTraktWatching={}", mTraktWatching);
            if (mTraktWatching) {
                mHandler.removeCallbacks(mTraktWatchingRunnable);
                int progress = getPlayerProgress();
                if (progress >= 0){
                    mVideoInfo.traktResume = - progress; // traktResume is set to -resume unless synced with trakt
                    if (log.isDebugEnabled()) log.debug("stopTrakt: watchingStop progress={}", progress);
                    mTraktClient.watchingStop(mVideoInfo, progress);
                }
                if (log.isDebugEnabled()) log.debug("stopTrakt: progress negative not doing anything, progress={}", progress);
                mTraktWatching = false;
            } else if (!mTraktError && Trakt.shouldMarkAsSeen(getPlayerProgress())) {
                if (log.isDebugEnabled()) log.debug("stopTrakt: Trakt.ACTION_SEEN");
                mTraktClient.markAs(mVideoInfo, Trakt.ACTION_SEEN);
            } else {
                if (log.isDebugEnabled()) log.debug("stopTrakt: mTraktWatching=false and should not mark as seend, doing nothing!!!");
            }
        }
        // We now use the DB flag ARCHOS_TRAKT_SEEN even if there is no sync with trakt
        else {
            if (log.isDebugEnabled()) log.debug("stopTrakt: mTraktClient == null, not sending watchStop");
            if (mVideoInfo != null) {
                if (mVideoInfo.id >= 0 && Trakt.shouldMarkAsSeen(getPlayerProgress()) && !PrivateMode.isActive()) {
                    if (log.isDebugEnabled()) log.debug("stopTrakt: marking video {} as seen in VideoStore", mVideoInfo.id);
                    final ContentValues cv = new ContentValues(1);
                    cv.put(VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN, Trakt.TRAKT_DB_MARKED);
                    String where = VideoStore.Video.VideoColumns._ID + " = ?";
                    String[] whereArgs = new String[]{Long.toString(mVideoInfo.id)};
                    getContentResolver().update(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, cv, where, whereArgs);
                } else {
                    if (log.isDebugEnabled()) log.debug("stopTrakt: not marking video mVideoInfo.id={} any resume", mVideoInfo.id);
                }
            } else {
                log.warn("stopTrakt: mVideoInfo is null");
            }
        }
    }

    private void pauseTrakt() {
        if (log.isDebugEnabled()) log.debug("pauseTrakt");
        if (mTraktClient != null) {
            if (mTraktWatching) {
                int progress = getPlayerProgress();
                if (progress > 0) {
                    mVideoInfo.traktResume = - progress; // traktResume is set to -resume unless synced with trakt
                    if (log.isDebugEnabled()) log.debug("pauseTrakt: watchingPause progress={}", progress);
                    mTraktClient.watchingPause(mVideoInfo, progress);
                }
                // consider that in pause we are still watching it is only on stop that it is the end
                //mTraktWatching = false;
            }
        }
    }

    private final TraktService.Client.Listener mTraktListener = new TraktService.Client.Listener() {
        @Override
        public void onResult(Bundle bundle) {
            Trakt.Status status = (Trakt.Status) bundle.get("status");
            if (status == Trakt.Status.ERROR) {
                mTraktWatching = false;
                mTraktError = true;
                mHandler.removeCallbacks(mTraktWatchingRunnable);
            }
        }
    };

    /*
        Indexing
     */
    private VideoObserver mVideoObserver;
    private boolean mHasRequestedIndexing;
    private VideoDbInfo mVideoInfo;
    private BaseTags mScraperTag;
    private IndexHelper mIndexHelper;
    private TraktService.Client mTraktClient = null;
    private boolean mTraktLiveScrobblingEnabled = false;
    private boolean mTraktWatching = false;
    private boolean mTraktError = false;

    /**
     * if new uri, retrieve its database info
     * @param indexHelper
     */
    public void setIndexHelper(IndexHelper indexHelper){
        mIndexHelper = indexHelper;
        if(!mDatabaseInfoHasBeenRetrieved&&mUri!=null) {
            requestVideoDb();
        }
    }

    private void requestVideoDb() {
        if (log.isDebugEnabled()) log.debug("requestVideoDb");
        mDatabaseInfoHasBeenRetrieved= true;
        mIndexHelper.requestVideoDb(mUri, mVideoId,
                null,
                this, false, true);
    }

    private class VideoObserver extends ContentObserver implements IndexHelper.ScraperTask.Listener {

        public VideoObserver(Handler handler) {
            super(handler);
        }

        @Override
        public void onChange(boolean selfChange) {
            if (mVideoInfo != null && (mVideoInfo.id==-1||mVideoInfo.scraperId <=0)&&!PrivateMode.isActive()){ // if we need to update
                if (log.isDebugEnabled()) log.debug("VideoObserver onChange: update from db");
                VideoDbInfo info = VideoDbInfo.fromUri(getContentResolver(), mVideoInfo.uri);
                if (info != null) {
                    info.subtitleTrack = mVideoInfo.subtitleTrack;
                    info.audioTrack = mVideoInfo.audioTrack;
                    mVideoInfo = info;
                    if (mPlayerFrontend != null)
                        mPlayerFrontend.setVideoInfo(mVideoInfo);

                    if(mVideoInfo.lastTimePlayed<=0&&mVideoInfo.id!=-1) {
                        mVideoInfo.lastTimePlayed = Long.valueOf(System.currentTimeMillis() / 1000L);
                        mIndexHelper.writeVideoInfo(mVideoInfo, true);
                    }

                    if (ArchosFeatures.isAndroidTV(PlayerService.this) && !PrivateMode.isActive())
                        updateNowPlayingMetadata();
                    // check if it has been scraped
                }
            } else {
                if (log.isDebugEnabled()) log.debug("VideoObserver onChange: no need to update");
            }
        }

        @Override
        public void onScraperTaskResult(ScrapeDetailResult result) {
            /*if (mVideoInfo != null && result.tag != null) {
                mVideoInfo.updateFromScraper(result);
                mVideoInfo.title = result.tag.getTitle();
                if(result.tag.getCover()!=null)
                    mVideoInfo.scraperCover = result.tag.getCover().getPath();
                if (mVideoInfo.id != -1) {
                    result.tag.save(PlayerService.this, mVideoInfo.id);
                }
                else
                    mScraperTag = result.tag; // save it, it will be retrieved when index has worked
                if (ArchosFeatures.isAndroidTV(PlayerService.this) && !PrivateMode.isActive())
                updateNowPlayingMetadata();
            }*/
        }
    }

    /**
     * Record last played + starts playing video
     * we should go to this method only on first start of service, NOT when switching player frontend
     * otherwise when playing in private mode, resume will be set to DB resume instead of the real last position
     * @param videoInfo
     */
    public void setVideoInfo(VideoDbInfo videoInfo){
        if (mVideoInfo == null || videoInfo == null || !java.util.Objects.equals(mVideoInfo.uri, videoInfo.uri)) {
            mCinemaSelectedSubtitleName = null;
            mLastNativeSubtitleTrack = null;
            mCinemaManualSubtitle = false;
            if (videoInfo != null && videoInfo.uri != null) {
                mCinemaManualSubtitle = mPreferences.getBoolean(SubtitleStorage.preferenceKey(videoInfo.uri) + "_manual", false);
            }
        }
        if (log.isDebugEnabled()) log.debug("setVideoInfo: videoInfo.id={}, videoInfo.uri={}", (videoInfo != null ? videoInfo.id : "null"), (videoInfo != null ? videoInfo.uri : "null"));
        mVideoInfo = videoInfo;
        if (mVideoInfo != null) {
            if (log.isDebugEnabled()) log.debug("setVideoInfo: setLastVideoPlayed");
            CustomApplication.setLastVideoPlayedId(mVideoInfo.id);
            CustomApplication.setLastVideoPlayedUri(mVideoInfo.uri);
        }
        mLastPosition = getLastPosition(mVideoInfo, mResume);
        mStartedCompleted = (mVideoInfo != null && (mVideoInfo.resume == LAST_POSITION_END || mVideoInfo.traktSeen == Trakt.TRAKT_DB_MARKED));
        if (mStartedCompleted && mVideoInfo != null) {
            mVideoInfo.traktSeen = Trakt.TRAKT_DB_MARKED;
            if (!PrivateMode.isActive() && mVideoInfo.id > 0) {
                final long watchedVid = mVideoInfo.id;
                final Context appCtx = getApplicationContext();
                java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
                    try {
                        android.content.ContentValues cv = new android.content.ContentValues();
                        cv.put(VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN, Trakt.TRAKT_DB_MARKED);
                        appCtx.getContentResolver().update(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, cv,
                                VideoStore.Video.VideoColumns._ID + "=?", new String[]{Long.toString(watchedVid)});
                    } catch (Exception ignored) {}
                });
            }
        }
        mUserSoughtBelowThreshold = false;
        mInitialResumeSeekPending = false;
        if (mVideoInfo != null && mVideoInfo.id > 0 && mAutoCompletedVideoId == mVideoInfo.id && !mStartedCompleted) {
            mAutoCompletedVideoId = -1L;
        }
        // Do not write videoInfo here to avoid race condition overwriting resume position
        // when returning quickly from screensaver (issue #1590). The lastTimePlayed will
        // be updated when the video is actually stopped via saveVideoStateIfReady().
        // Simply update the in-memory timestamp for now.
        if (!PrivateMode.isActive()&&mVideoInfo!=null) {
            mVideoInfo.lastTimePlayed = Long.valueOf(System.currentTimeMillis() / 1000L);
        }
        mUri = mVideoInfo.uri;
        mIntent.setData(mUri);
        if (ArchosFeatures.isAndroidTV(this) && !PrivateMode.isActive()) {
            updateNowPlayingMetadata();
        }
        if(mCallOnDataUriOKWhenVideoInfoIsSet)
            onDataUriOK();
        else //when onDataUriOk has been called or when torrent file
            postPreparedAndVideoDb();
    }
    @Override
    public void onDestroy(){
        super.onDestroy();
        if (log.isDebugEnabled()) log.debug("onDestroy");
        saveVideoStateIfReady();
        if (log.isDebugEnabled()) log.debug("onDestroy: release mediaSessionCompat");
        if (mSession != null) {
            stopNowPlayingCard();
            mSession.setActive(false);
            mSession.release();
        }
        if(mIndexHelper!=null)
            mIndexHelper.abort();
        mDestroyed = true;
        if (log.isDebugEnabled()) log.debug("onDestroy: unregister headsetPluggedReceiver");
        unregisterReceiver(headsetPluggedReceiver);
        sPlayerService=null;
        if(mTorrent!=null)
            try {
                unbindService(mTorrentObserverServiceConnection);
            }catch(java.lang.IllegalArgumentException e) {}
        if (log.isDebugEnabled()) log.debug("onDestroy");
    }

    /**
     * When we receive videoDbInfo, just propose player frontend which one to choose
     * @param info
     * @param remoteInfo
     */
    @Override
    public void onVideoDb(VideoDbInfo info, VideoDbInfo remoteInfo) {
        if(mDestroyed) //will perhaps fix some weird crashes on playstore console
            return;
        if(mPlayerFrontend!=null) {
            if (log.isDebugEnabled()) log.debug("onVideoDb: mPlayerFrontend.onVideoDb");
            mPlayerFrontend.onVideoDb(info, remoteInfo);
        }
    }

    @Override
    public void onScraped(ScrapeDetailResult result) {}

    private void postPreparedAndVideoDb() {
        if (log.isDebugEnabled()) log.debug("postPreparedAndVideoDb");
        if(mVideoInfo!=null&&mPlayerState==PlayerState.PREPARED) {
            if (mLastPosition == mPlayer.getDuration())
                mLastPosition = 0;
            mInitialResumeSeekPending = mLastPosition > 0;
            if (log.isDebugEnabled()) log.debug("postPreparedAndVideoDb: seeking to position {}", mLastPosition);
            Player.sPlayer.seekTo(mLastPosition); //mLastPosition = mVideoInfo.resume when first start of service OR position on stop when switching player
            setAudioDelay(mAudioDelay, true);
            // no audio_speed if in passthrough
            if (log.isDebugEnabled()) log.debug("postPreparedAndVideoDb: setAudioSpeed force {}", mAudioSpeed);
            setAudioSpeed(mAudioSpeed, true);
            if (mAudioSubtitleNeedUpdate) {
                onSubtitleMetadataUpdated(mPlayer.getVideoMetadata(), mNewSubtitleTrack);
                onAudioMetadataUpdated(mPlayer.getVideoMetadata(), mNewAudioTrack);
                mAudioSubtitleNeedUpdate = false;
            }
            if(mPlayOnResume) {
                mPlayerFrontend.onFirstPlay();
                if (log.isDebugEnabled()) log.debug("postPreparedAndVideoDb: player start PlayerController.STATE_NORMAL");
                Player.sPlayer.start(PlayerController.STATE_NORMAL);
                PlayerService.sPlayerService.mPlayerState = PlayerService.PlayerState.PLAYING;
            }
            if (log.isDebugEnabled()) log.debug("postPreparedAndVideoDb: mPlayerFrontend.onPrepared, setPlaMode {}", mPlayMode);
            setPlayMode(mPlayMode, false); //look for next uri
            setAudioFilt();
            if (PERIODIC_BOOKMARK_SAVE)
                mHandler.postDelayed(mAutoSaveTask, AUTO_SAVE_INTERVAL);
        }
    }

    public void requestIndexAndScrap(){
        if (!PrivateMode.isActive()) {
            if (mVideoInfo.id == -1) {
                mHasRequestedIndexing = true;

                getContentResolver().registerContentObserver(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, true, mVideoObserver);
                if(UriUtils.isIndexable(mVideoInfo.uri)) {
                    final Uri uri = mVideoInfo.uri;
                    new Thread() {
                        public void run() {
                            if (!VideoStoreImportImpl.isNoMediaPath(uri))
                                VideoStore.requestIndexing(uri, PlayerService.this);
                        }
                    }.start();
                }
            }
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return new Binder();
    }

    @Override
    public void onPrepared() {
        if (log.isDebugEnabled()) log.debug("onPrepared()");
        mPlayerState = PlayerState.PREPARED;
        if(mPlayerFrontend!=null) {
            mPlayerFrontend.onPrepared();
        }
        postPreparedAndVideoDb();
    }

    /**
     * save video state and look for the next video to play
     */
    @Override
    public void onCompletion() {
        if (log.isDebugEnabled()) log.debug("onCompletion");
        mHandler.removeCallbacks(mThresholdCheckTask);

        if (ArchosFeatures.isAndroidTV(this) && !PrivateMode.isActive()) {
            updateNowPlayingState();
        }
        mLastPosition = LAST_POSITION_END;
        if (mNextUri != null) {
            if (log.isDebugEnabled()) log.debug("onCompletion: we have a new video {}", mNextUri);
            stopAndSaveVideoState();
            if(mPlayerFrontend!=null) {
                mPlayerFrontend.onCompletion();
            }
            mUri = mNextUri;
            mStreamingUri=mUri;
            mIntent.setData(mUri);
            mIntent.putExtra(KEY_STREAMING_URI, mStreamingUri);
            mIntent.putExtra(RESUME, RESUME_NO);
            mIntent.putExtra("position", -1);       //Must reset the position after a playback, we dont resume next episode at same point as this one was!
            mIntent.removeExtra(EXTRA_STANDBY_POSITION);
            mVideoId = mNextVideoId;
            mNextUri = null;
            mNextVideoId = -1;
            mLastPosition = 0;
            onStart(mIntent, false);
        } else {
            if (log.isDebugEnabled()) log.debug("onCompletion: we have no new video after {} mVideoInfo.id {}", mVideoId, mVideoInfo.id);
            if(mPlayerFrontend!=null) {
                mPlayerFrontend.onEnd();
            }
        }
    }

    public void switchEpisodeUri(Uri targetUri, long videoId, int episodeIndex) {
        if (targetUri == null) return;
        stopAndSaveVideoState();
        if (mPlayerFrontend != null) {
            mPlayerFrontend.onCompletion();
        }
        mVideoInfo = null;
        mDatabaseInfoHasBeenRetrieved = false;
        mCinemaManualSubtitle = false;
        mCinemaSelectedSubtitleName = null;
        mPreferences.edit().putBoolean("user_paused_video", false).apply();
        mPlayOnResume = true;
        mUri = targetUri;
        mStreamingUri = targetUri;
        if (mIntent == null) mIntent = new Intent();
        mIntent.setData(mUri);
        mIntent.putExtra(KEY_STREAMING_URI, mStreamingUri);
        mIntent.removeExtra(VIDEO);
        mIntent.putExtra("id", (int) videoId);
        mIntent.putExtra(RESUME, RESUME_NO);
        mIntent.putExtra("position", -1);
        mIntent.removeExtra(EXTRA_STANDBY_POSITION);
        mIntent.putExtra(com.archos.mediacenter.video.utils.PlayUtils.EXTRA_EPISODE_INDEX, episodeIndex);
        mVideoId = videoId;
        mNextUri = null;
        mNextVideoId = -1;
        mLastPosition = 0;
        onStart(mIntent, false);
    }

    @Override
    public boolean onError(int errorCode, int errorQualCode, String msg) {
        if (log.isDebugEnabled()) log.debug("onError");
        if (ArchosFeatures.isAndroidTV(this) && !PrivateMode.isActive()) {
            updateNowPlayingState();
        }
        if(mPlayerFrontend!=null) {
            mPlayerFrontend.onError(errorCode, errorQualCode, msg);
        }
        return false;
    }

    @Override
    public void onSeekStart(int pos) {
        mSeekInFlight = true;
        if (pos >= 0) {
            mLastPosition = pos;
        }
        int dur = mPlayer != null ? mPlayer.getDuration() : (mVideoInfo != null ? mVideoInfo.duration : 0);
        if (!mInitialResumeSeekPending && dur > 0 && pos >= 0 && (long) pos * 100L < (long) dur * 85L) {
            mUserSoughtBelowThreshold = true;
            if (mVideoInfo != null && mAutoCompletedVideoId == mVideoInfo.id) {
                mAutoCompletedVideoId = -1L;
            }
        }
        if(mPlayerFrontend!=null) {
            mPlayerFrontend.onSeekStart(pos);
        }
    }

    @Override
    public void onSeekComplete() {
        if(mPlayerFrontend!=null) {
            mPlayerFrontend.onSeekComplete();
        }
    }

    @Override
    public void onAllSeekComplete() {
        mSeekInFlight = false;
        boolean wasInitialSeek = mInitialResumeSeekPending;
        mInitialResumeSeekPending = false;
        if (!wasInitialSeek && mPlayer != null && mPlayer.isInPlaybackState()) {
            int pos = mPlayer.getCurrentPosition();
            if (pos >= 0) {
                mLastPosition = pos;
            }
        }
        saveVideoStateIfReady();
        if(mPlayerFrontend!=null) {
            mPlayerFrontend.onAllSeekComplete();
        }
    }

    @Override
    public void onPlay(int state) {
        mSeekInFlight = false;
        mInitialResumeSeekPending = false;
        mHandler.removeCallbacks(mThresholdCheckTask);
        mHandler.postDelayed(mThresholdCheckTask, COMPLETION_CHECK_INTERVAL);
        if (PERIODIC_BOOKMARK_SAVE && mAutoSaveTask != null) {
            mHandler.removeCallbacks(mAutoSaveTask);
            mHandler.postDelayed(mAutoSaveTask, AUTO_SAVE_INTERVAL);
        }
        if (log.isDebugEnabled()) log.debug("onPlay");
        if (state == PlayerController.STATE_NORMAL) {
            if (log.isDebugEnabled()) log.debug("onPlay: PlayerController.STATE_NORMAL -> startTrakt()");
            startTrakt();
        } else {
            if (log.isDebugEnabled()) log.debug("onPlay: !PlayerController.STATE_NORMAL -> not startTrakt()!");
        }
        if (ArchosFeatures.isAndroidTV(this) && !PrivateMode.isActive()) {
            updateNowPlayingState();
        }
        if(mPlayerFrontend!=null) {
            mPlayerFrontend.onPlay(state);
        }
    }

    @Override
    public void onPause(int state) {
        if (log.isDebugEnabled()) log.debug("onPause");
        mHandler.removeCallbacks(mThresholdCheckTask);
        if (PERIODIC_BOOKMARK_SAVE && mAutoSaveTask != null)
            mHandler.removeCallbacks(mAutoSaveTask);
        saveVideoStateIfReady();
        if (state == PlayerController.STATE_NORMAL) {
            if (log.isDebugEnabled()) log.debug("onPause: normal state thus pauseTrakt()!");
            pauseTrakt();
        } else {
            if (log.isDebugEnabled()) log.debug("onPause: other/seek state thus not doing pauseTrakt()!");
        }
        if (ArchosFeatures.isAndroidTV(this) && !PrivateMode.isActive()) {
            updateNowPlayingState();
        }
        if(mPlayerFrontend!=null){
            mPlayerFrontend.onPause(state);
        }
    }

    @Override
    public void onOSDUpdate() {
        if(mPlayerFrontend!=null) {
            mPlayerFrontend.onOSDUpdate();
        }
    }

    @Override
    public void onVideoMetadataUpdated(VideoMetadata vMetadata) {
        if(mPlayerFrontend!=null) {
            mPlayerFrontend.onVideoMetadataUpdated(vMetadata);
        }
    }

    @Override
    public void onAudioMetadataUpdated(VideoMetadata vMetadata, int newAudioTrack) {
        if (mVideoInfo == null) {
            mNewAudioTrack = newAudioTrack;
            mAudioSubtitleNeedUpdate = true;
            if (log.isDebugEnabled()) log.debug("onAudioMetadataUpdated: mVideoInfo == null, mNewAudioTrack={} newAudioTrack={} mAudioSubtitleNeedUpdate={}", mNewAudioTrack, newAudioTrack, mAudioSubtitleNeedUpdate);
            return;
        } else {
            if (log.isDebugEnabled()) log.debug("onAudioMetadataUpdated: mVideoInfo != null, mVideoInfo.audioTrack={} newAudioTrack={} mAudioSubtitleNeedUpdate={}", mVideoInfo.audioTrack, newAudioTrack, mAudioSubtitleNeedUpdate);
        }
        int count = vMetadata.getAudioTrackNb();
        int actual = newAudioTrack >= 0 && newAudioTrack < count ? newAudioTrack : -1;
        if (firstTimeAudioCalled && count > 0) {
            firstTimeAudioCalled = false;
            Intent launch = mSubtitleIdentityIntent;
            android.net.Uri identity = launch != null ? launch.getData() : mVideoInfo.uri;
            int explicit = CinemaTrackChoices.audio(this, identity);
            if (explicit < 0) explicit = CinemaTrackChoices.audio(this, mVideoInfo.uri);
            int requested = launch == null ? -1 : launch.getIntExtra(CinemaNativeAudioActivity.TRACK, -1);
            if (launch != null && requested >= 0) {
                requested = com.archos.mediacenter.video.leanback.cinema.CinemaPreferredAudio.nativeOrdinal(vMetadata,
                        requested, launch.getIntExtra("cinema_exposed_audio_count", 0),
                        launch.getStringExtra("cinema_audio_mime"), launch.getStringExtra("cinema_audio_language"),
                        launch.getIntExtra("cinema_audio_channels", -1));
            }
            if (requested < 0 || requested >= count) requested = explicit;
            if (requested < 0 || requested >= count) requested = mVideoInfo.audioTrack;
            if (requested < 0 || requested >= count) {
                requested = com.archos.mediacenter.video.leanback.cinema.CinemaPreferredAudio.bestTrackIndex(this, vMetadata);
            }
            if (requested < 0 || requested >= count) requested = actual >= 0 ? actual : 0;

            boolean accepted = actual == requested || mPlayer.setAudioTrack(requested);
            if (accepted) {
                actual = requested;
                if (launch != null && launch.getBooleanExtra(CinemaNativeAudioActivity.REMEMBER, false)) {
                    CinemaTrackChoices.audio(this, identity, actual);
                }
            } else if (mPlayerFrontend != null) {
                VideoMetadata.AudioTrack track = vMetadata.getAudioTrack(requested);
                mPlayerFrontend.onAudioError(true, track == null ? "" : track.format);
            }
            mCinemaAudioDiagnostic = "track=" + actual + "; count=" + count + "; requested=" + requested + "; accepted=" + accepted;
            mVideoInfo.audioTrack = actual;
        } else if (actual >= 0 || !firstTimeAudioCalled && count == 0) {
            mVideoInfo.audioTrack = actual;
        }
        mNewAudioTrack = mVideoInfo.audioTrack;

        if(mPlayerFrontend!=null) {
            if (log.isDebugEnabled()) log.debug("onAudioMetadataUpdated: mPlayerFrontend.onAudioMetadataUpdated");
            mPlayerFrontend.onAudioMetadataUpdated(vMetadata, mNewAudioTrack);
        }
    }

    @Override
    public void onSubtitleMetadataUpdated(VideoMetadata metadata, int reportedTrack) {
        if (mVideoInfo == null) {
            mNewSubtitleTrack = reportedTrack;
            mAudioSubtitleNeedUpdate = true;
            return;
        }
        Uri media = mVideoInfo.uri;
        String choice = CinemaTrackChoices.primaryChoice(this, media);
        int ordinal = CinemaTrackChoices.embeddedOrdinal(this, media, choice);
        var selection = UnifiedSubtitleConfig.primarySelection(this, CinemaTrackChoices.primaryMode(this, media));
        int track = restoreNativeSubtitleTrack(metadata, ordinal, CinemaTrackChoices.subtitleFile(choice), selection);
        if (!mPlayer.setSubtitleTrack(track)) track = -1;
        mVideoInfo.nbSubtitles = metadata.getSubtitleTrackNb();
        mVideoInfo.subtitleTrack = track >= 0 ? track : mVideoInfo.nbSubtitles;
        mNewSubtitleTrack = mVideoInfo.subtitleTrack;
        mLastNativeSubtitleTrack = track >= 0 ? metadata.getSubtitleTrack(track) : null;
        mVideoInfo.subtitleLanguage = track >= 0
                ? UnifiedSubtitleConfig.toIso2(nativeSubtitleLanguage(metadata, mLastNativeSubtitleTrack)) : null;
        if (track >= 0 && mVideoInfo.subtitleRatio >= 0) mPlayer.setSubtitleRatio(mVideoInfo.subtitleRatio);
        mCinemaSubtitleDiagnostic = "track=" + mNewSubtitleTrack + "; count=" + metadata.getSubtitleTrackNb()
                + "; language=" + mVideoInfo.subtitleLanguage + "; manual=" + CinemaTrackChoices.isManualPrimary(choice);
        if (mPlayerFrontend != null) mPlayerFrontend.onSubtitleMetadataUpdated(metadata, mNewSubtitleTrack);
        SubtitleManager.cacheProcessedMetadata(mUri, metadata);
    }

    private int restoreNativeSubtitleTrack(VideoMetadata metadata, int ordinal, Uri file,
                                           UnifiedSubtitleConfig.PrimarySelection selection) {
        if (ordinal == -1) return -1;
        if (ordinal >= 0) {
            int embedded = 0;
            for (int i = 0; i < metadata.getSubtitleTrackNb(); i++) {
                var track = metadata.getSubtitleTrack(i);
                if (track != null && !track.isExternal && embedded++ == ordinal) return i;
            }
            return -1;
        }
        String pendingName = mCinemaSelectedSubtitleName;
        if (file == null && pendingName == null && selection.mode() == UnifiedSubtitleConfig.SUB_MODE_OFF) return -1;
        for (int i = 0; i < metadata.getSubtitleTrackNb(); i++) {
            var track = metadata.getSubtitleTrack(i);
            if (track == null) continue;
            if (pendingName != null) {
                if (track.isExternal && track.path != null
                        && pendingName.equals(Uri.parse(Uri.decode(track.path)).getLastPathSegment())) {
                    mCinemaSelectedSubtitleName = null;
                    return i;
                }
            } else if (sameNativeSubtitleTrack(track, mLastNativeSubtitleTrack)
                    && (file == null || track.isExternal && file.equals(CinemaTrackChoices.subtitleFile("file:" + track.path)))) {
                return i;
            }
        }
        int previous = mVideoInfo.subtitleTrack;
        if (pendingName == null && file == null && mCinemaManualSubtitle
                && previous >= 0 && previous < metadata.getSubtitleTrackNb()) return previous;
        if (file == null && pendingName == null && !(mPlayerFrontend instanceof PlayerActivity.PlayerListener)
                && !selection.sources().isEmpty()
                && UnifiedSubtitleConfig.PRIO_EMBEDDED.equals(selection.sources().get(0))) {
            for (int i = 0; i < metadata.getSubtitleTrackNb(); i++) {
                var track = metadata.getSubtitleTrack(i);
                if (track != null && !track.isExternal
                        && selection.language().equals(nativeSubtitleLanguage(metadata, track))) return i;
            }
        }
        return -1;
    }

    private static boolean sameNativeSubtitleTrack(VideoMetadata.SubtitleTrack first, VideoMetadata.SubtitleTrack second) {
        return first == second || second != null && first.isExternal == second.isExternal
                && java.util.Objects.equals(first.path, second.path)
                && java.util.Objects.equals(first.language, second.language)
                && java.util.Objects.equals(first.name, second.name);
    }

    private String nativeSubtitleLanguage(VideoMetadata metadata, VideoMetadata.SubtitleTrack track) {
        if (track == null) return "";
        return track.isExternal
                ? CinemaSubtitleLabels.resolveExternalLanguageCanonical(this, track,
                    metadata.getFile() == null ? String.valueOf(mUri) : metadata.getFile().getPath())
                : CinemaSubtitleLabels.resolveEmbeddedLanguageCanonical(track.language, track.name);
    }

    boolean hasLegacyManualSubtitle() {
        return mCinemaManualSubtitle && mVideoInfo != null && mLastNativeSubtitleTrack != null;
    }

    void onNativeSubtitleTrackSelected(VideoMetadata.SubtitleTrack track) {
        mCinemaSelectedSubtitleName = null;
        mLastNativeSubtitleTrack = track;
    }

    @Override
    public void onBufferingStateChanged(boolean buffering) {
        if (mPlayerFrontend != null) mPlayerFrontend.onBufferingStateChanged(buffering);
    }

    @Override
    public void onBufferingUpdate(int percent) {
        if(mPlayerFrontend!=null) {
            mPlayerFrontend.onBufferingUpdate(percent);
        }
    }

    @Override
    public void onSubtitle(Subtitle subtitle) {
        if(mPlayerFrontend!=null) {
            mPlayerFrontend.onSubtitle(subtitle);
        }
    }

    public VideoDbInfo getVideoInfo() {
        return mVideoInfo;
    }
    @Override protected void dump(java.io.FileDescriptor fd,java.io.PrintWriter writer,String[] args){
        if(com.archos.mediacenter.video.BuildConfig.DEBUG){writer.println("NOVA_CINEMA_SUBTITLE "+mCinemaSubtitleDiagnostic+"; auto=managed-by-player");writer.println("NOVA_CINEMA_AUDIO "+mCinemaAudioDiagnostic);}
    }

    /**
     * displays now playing card on android TV
     */
    private void setNowPlayingCard() {
        /**
         * in case our activity has been stopped, relaunch the video
         */
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setData(mUri);
        intent.setClass(getApplicationContext(), PlayerActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        PendingIntent pi = PendingIntent.getActivity(getApplicationContext(), 99, intent,
                ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) ? PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT: PendingIntent.FLAG_UPDATE_CURRENT));
        if (mSession == null) {
            mSession = new MediaSessionCompat(this, "PlayerActivity");
            MediaSessionCompat.Callback mediaSessionCallback = new  MediaSessionCompat.Callback() {
                @Override
                public void onPlay() {
                    super.onPlay();
                    if (log.isDebugEnabled()) log.debug("setNowPlayingCards.onPlay PlayerController.STATE_OTHER");
                    if (Player.sPlayer != null) {
                        Player.sPlayer.start(PlayerController.STATE_OTHER);
                        updateNowPlayingState();
                    }
                }

                @Override
                public void onPause() {
                    super.onPause();
                    if (log.isDebugEnabled()) log.debug("setNowPlayingCards.onPause PlayerController.STATE_OTHER");
                    if (Player.sPlayer != null) {
                        Player.sPlayer.pause(PlayerController.STATE_OTHER);
                        updateNowPlayingState();
                    }
                }
            };
            mSession.setCallback(mediaSessionCallback);
            // deprecated and always true
            //mSession.setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS | MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS);
            mSession.setActive(true);
            // Set initial stopped state to avoid reporting undefined/playing state
            PlaybackStateCompat.Builder initialStateBuilder = new PlaybackStateCompat.Builder()
                    .setActions(getAvailableActions());
            initialStateBuilder.setState(PlaybackStateCompat.STATE_STOPPED, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 0.0f);
            mSession.setPlaybackState(initialStateBuilder.build());
        }

        mSession.setSessionActivity(pi);;
    }

    /**
     * update state of now playing card to play / buffering / pause / stop
     */
    private void updateNowPlayingState() {
        if(mSession==null)
            return;
        if (mPlayer != null && mPlayer.isPlaying()) {
            if (!mSession.isActive()) {
                mSession.setActive(true);
            }
            PlaybackStateCompat.Builder stateBuilder = new PlaybackStateCompat.Builder()
                    .setActions(getAvailableActions());
            stateBuilder.setState(PlaybackStateCompat.STATE_PLAYING, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1.0f);
            mSession.setPlaybackState(stateBuilder.build());
        }
        else if (mPlayerState==PlayerState.PREPARING) {
            if (!mSession.isActive()) {
                mSession.setActive(true);
            }
            PlaybackStateCompat.Builder stateBuilder = new PlaybackStateCompat.Builder()
                    .setActions(getAvailableActions());
            stateBuilder.setState(PlaybackStateCompat.STATE_BUFFERING, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1.0f);
            mSession.setPlaybackState(stateBuilder.build());
        }
        else if (mPlayer != null && mPlayer.isPaused()) {
            // Video is paused - report PAUSED state, not STOPPED
            if (!mSession.isActive()) {
                mSession.setActive(true);
            }
            PlaybackStateCompat.Builder stateBuilder = new PlaybackStateCompat.Builder()
                    .setActions(getAvailableActions());
            stateBuilder.setState(PlaybackStateCompat.STATE_PAUSED, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 0.0f);
            mSession.setPlaybackState(stateBuilder.build());
        }
        else stopNowPlayingCard();
    }

    /**
     * set now playing card to stop
     */
    private void stopNowPlayingCard() {
        if(mSession==null)
            return;
        if (log.isDebugEnabled()) log.debug("stopNowPlayingCard");

        PlaybackStateCompat.Builder stateBuilder = new PlaybackStateCompat.Builder()
                .setActions(getAvailableActions());
        stateBuilder.setState(PlaybackStateCompat.STATE_STOPPED, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 0.0f);
        mSession.setPlaybackState(stateBuilder.build());
        mSession.setActive(false);
    }

    /**
     * Update title and pic on now playing card
     */
    private void updateNowPlayingMetadata() {
        MediaMetadataCompat.Builder metadataBuilder = new MediaMetadataCompat.Builder();
        String title = mVideoInfo.scraperTitle!=null?mVideoInfo.scraperTitle:mVideoInfo.title!=null?mVideoInfo.title:FileUtils.getFileNameWithoutExtension(mUri);
        metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE,
                title);
        metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_TITLE,title);
        metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON_URI,
                mVideoInfo.scraperCover);
        Bitmap bitmap = null;
        if (mVideoInfo.scraperCover != null && !mVideoInfo.scraperCover.isEmpty()) {
            // Video has a poster, try to decode it
            bitmap = BitmapFactory.decodeFile(mVideoInfo.scraperCover);
        }
        if (bitmap == null && mVideoInfo.id >= 0 && (mVideoInfo.scraperCover == null || mVideoInfo.scraperCover.isEmpty())) {
            // No poster available, generate thumbnail
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 2;
            bitmap = VideoStore.Video.Thumbnails.getThumbnail(getContentResolver(),mVideoInfo.id, VideoStore.Video.Thumbnails.MINI_KIND, options);
        }
        if (bitmap == null) {
            bitmap = BitmapFactory.decodeResource(getResources(), R.drawable.widget_default_video);
        }
        metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ART, bitmap);
        mSession.setMetadata(metadataBuilder.build());
    }

    public long getAvailableActions() {
        long availableActions = PlaybackState.ACTION_PLAY;
        if(mPlayer!=null){
            if(mPlayer.isPlaying())
                availableActions =PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP;
        }
        return availableActions;
    }

    public void setAudioDelay(int delay, boolean force) {
        boolean delayChanged = delay != mAudioDelay||force;
        if (delayChanged) {
            mAudioDelay = delay;
            mPlayer.setAvDelay(mAudioDelay * -1); // change sign because we want an audio delay
        }
    }

    protected float mAudioSpeedStep = 0.05f;
    protected float mAudioSpeedMin = 0.50f;
    protected float mAudioSpeedMax = 2.0f;
    private final float epsilon = 1e-5f;

    public void incrementAudioSpeed() {
        float modulo = (mAudioSpeed + mAudioSpeedStep) % mAudioSpeedStep;
        if (Math.abs(Math.abs(modulo) - mAudioSpeedStep) < epsilon)
            modulo = 0;
        float speed = (float)(mAudioSpeed + mAudioSpeedStep - modulo);
        setAudioSpeed(speed > mAudioSpeedMax ? mAudioSpeedMax : speed, false);
    }

    public void decrementAudioSpeed() {
        float modulo = (mAudioSpeed - mAudioSpeedStep) % mAudioSpeedStep;
        if (Math.abs(Math.abs(modulo) - mAudioSpeedStep) < epsilon)
            modulo = 0;
        float speed = (float)(mAudioSpeed - mAudioSpeedStep - modulo);
        setAudioSpeed(speed < mAudioSpeedMin ? mAudioSpeedMin : speed, false);
    }

    public void setAudioSpeed(float speed, boolean force) {
        boolean speedChanged = speed != mAudioSpeed || force;
        if (speedChanged &&
                (Integer.parseInt(mPreferences.getString("force_audio_passthrough_multiple","0")) == 0) &&
                speed > 0.45f && speed < 2.05f) { // min granularity is 0.05
            if (log.isDebugEnabled()) log.debug("setAudioSpeed: audio speed changed from {} to {}", mAudioSpeed, speed);
            mAudioSpeed = speed;
            if ((AUDIO_SPEED_ON_THE_FLY && mPreferences.getBoolean(KEY_PLAYBACK_SPEED,false)) || force) {
                mPlayer.setAvSpeed(mAudioSpeed);
            }
        }
        if (Integer.parseInt(mPreferences.getString("force_audio_passthrough_multiple","0")) != 0) {
            if (log.isDebugEnabled()) log.debug("setAudioSpeed does nothing coz passthrough");
            mAudioSpeed = 1.0f;
        }
    }

    public int getAudioDelay() {
        return mAudioDelay;
    }

    public float getAudioSpeed() { // no audio_speed if in passthrough
        if (Integer.parseInt(mPreferences.getString("force_audio_passthrough_multiple","0")) == 0) {
            if (log.isDebugEnabled()) log.debug("getAudioSpeed: {}", mAudioSpeed);
            return mAudioSpeed;
        } else {
            if (log.isDebugEnabled()) log.debug("getAudioSpeed: {}", 1.0f);
            return 1.0f;
        }
    }

    public float getAudioSpeedFromPreferences() { // no audio_speed if in passthrough
        if (Integer.parseInt(mPreferences.getString("force_audio_passthrough_multiple","0")) == 0) {
            if (log.isDebugEnabled()) log.debug("getAudioSpeedFromPreferences: {}", mPreferences.getFloat(getString(R.string.save_audio_speed_setting_pref_key), 1.0f));
            return mPreferences.getFloat(getString(R.string.save_audio_speed_setting_pref_key), 1.0f);
        } else {
            if (log.isDebugEnabled()) log.debug("getAudioSpeedFromPreferences: {}", 1.0f);
            return 1.0f;
        }
    }

    public void setAudioFilt(int which) {
        int newAudioFilt = which; // Caution here, audiofilt values must be [0,n[
        if (newAudioFilt != mAudioFilt) {
            mPreferences.edit()
                    .putInt(KEY_AUDIO_FILT, newAudioFilt)
                    .apply(); // commit is blocking.. avoid!
            mAudioFilt = newAudioFilt;
            setAudioFilt();
        }
    }

    public void setNightMode(boolean enable) {
        boolean newNightMode = enable;
        if (mNightModeOn != newNightMode) {
            mPreferences.edit()
                    .putBoolean(KEY_AUDIO_FILT_NIGHT, newNightMode)
                    .apply(); // commit is blocking.. avoid!
            mNightModeOn = newNightMode;
            setAudioFilt();
        }
    }

    public void setAudioFilt() {
        mPlayer.setAudioFilter(mAudioFilt, mNightModeOn);
    }

    public void setPlayOnResume(boolean playOnResume) {
        if (log.isDebugEnabled()) log.debug("setPlayOnResume: {}", playOnResume);
        mPlayOnResume = playOnResume;
    }

    public boolean isPlayOnResume() {
        return mPlayOnResume;
    }

    public static void pausePlayer() {
        if (mPlayer != null && mPlayer.isPlaying()) mPlayer.pause(PlayerController.STATE_NORMAL);
    }

    public static void playPausePlayer() {
        if (mPlayer != null) {
            if (mPlayer.isPlaying())
                mPlayer.pause(PlayerController.STATE_NORMAL);
            else if (mPlayer.isPaused())
                mPlayer.start(PlayerController.STATE_NORMAL);
        }
    }

    public static void startPlayer() {
        if (mPlayer != null && mPlayer.isPaused()) mPlayer.start(PlayerController.STATE_NORMAL);
    }

    // Pause when wired headset is disconnected
    private final BroadcastReceiver headsetPluggedReceiver = new BroadcastReceiver() {
        private static final int UNPLUGGED = 0;
        private static final int PLUGGED = 1;
        @Override
        public void onReceive(Context context, Intent intent) {
            if (isInitialStickyBroadcast()) {
                // intent received just after started reflects only the current state do not process it
                return;
            }
            if (intent.getAction().equals(Intent.ACTION_HEADSET_PLUG)) {
                int state = intent.getIntExtra("state", -1);
                if (log.isDebugEnabled()) log.debug("headsetPluggedReceiver: headset plug event: {}", state);
                if (state != -1) {
                    if (state == UNPLUGGED) {
                        if (log.isDebugEnabled()) log.debug("headsetPluggedReceiver: headset unplugged during playback");
                        if (mPlayer != null && mPlayer.isPlaying()) mPlayer.pause(PlayerController.STATE_NORMAL);
                    } else if (state == PLUGGED) {
                        if (log.isDebugEnabled()) log.debug("headsetPluggedReceiver: headset plugged during playback");
                    }
                } else {
                    log.error("headsetPluggedReceiver: received invalid ACTION_HEADSET_PLUG intent");
                }
            }
        }
    };
}
