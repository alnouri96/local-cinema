package com.archos.mediacenter.video.leanback.cinema;

import com.meedx.providers.OpenMetadata;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.archos.mediacenter.video.browser.adapters.object.Episode;
import com.archos.mediacenter.video.browser.adapters.object.Video;
import com.archos.mediacenter.video.browser.adapters.object.Movie;
import com.archos.mediacenter.video.leanback.LeanbackActivity;
import com.archos.mediacenter.video.leanback.details.VideoDetailsFragment;
import com.archos.mediacenter.video.utils.DbUtils;
import com.archos.mediascraper.BaseTags;
import com.archos.mediascraper.ScraperImage;
import com.archos.mediascraper.ScraperTrailer;
import com.squareup.picasso.Picasso;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.*;

/** Keeps NOVA's playback and database actions; artwork lookup never delays Play. */
public class CinemaDetailsActivity extends LeanbackActivity {
    public static final String EXTRA_SEASON_EPISODES = "cinema_season_episodes";
    public static final String EXTRA_EPISODE_INDEX = "cinema_episode_index";
    public static final String EXTRA_SHOW_TITLE = "cinema_show_title";
    public static final String EXTRA_SHOW_IMDB = "cinema_show_imdb";
    private static final int REQ_EPISODE_PLAYER = 701;

    private Video video;
    private java.util.ArrayList<Episode> seasonEpisodes;
    private int episodeIndex = -1;
    private String showTitle;
    private String showImdb;
    private ImageView backdrop;
    private ImageView logo;
    private TextView nameView,actionHint,fileView,episodeProgressPill;
    private View episodeProgressFill;
    private FrameLayout episodeProgressTrack;
    private TextView description,director,watchButton,seenButton,trailerButton,playButton,nextEpisodeButton,seasonListButton;
    private TextView favoriteButton;
    private boolean resumedForTrakt;
    private final android.content.BroadcastReceiver collectionUpdates = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, Intent intent) {
            if (video != null && favoriteButton != null) {
                updateLabels();
                if (!seenBusy) reloadVideoFromDb();
            }
        }
    };
    private LinearLayout infoRow,cast,technical,ratings;
    private com.archos.mediacenter.video.utils.VideoMetadata trackMetadata;private TextView audioChip;private String videoCapsule;
    private boolean watched;
    private Uri trailer;
    private long measuredDuration;private CinemaArtwork.Art detailsArt;
    private OpenMetadata.Item publicMetadata;
    private com.meedx.providers.MultiRatingsProvider.Ratings multiRatings;
    private Double resolvedImdb;private int resolvedImdbVotes;private Integer resolvedCritics,resolvedMetacritic;private boolean seenBusy;
    private final ExecutorService io=Executors.newFixedThreadPool(2);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private CinemaSubtitleHubDialog.Builder openSubtitleHubControls;
    private String l(String ar,String en){return label(this,ar,en);}
    private boolean rtl;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        video=(Video)getIntent().getSerializableExtra(VideoDetailsFragment.EXTRA_VIDEO);
        if(video==null){finish();return;}watched=video.isWatched();
        @SuppressWarnings("unchecked")
        java.util.ArrayList<Episode> epsExtra=(java.util.ArrayList<Episode>)getIntent().getSerializableExtra(EXTRA_SEASON_EPISODES);
        seasonEpisodes=epsExtra;
        episodeIndex=getIntent().getIntExtra(EXTRA_EPISODE_INDEX,-1);
        showTitle=getIntent().getStringExtra(EXTRA_SHOW_TITLE);
        showImdb=getIntent().getStringExtra(EXTRA_SHOW_IMDB);
        if(video instanceof Episode ep && seasonEpisodes!=null && episodeIndex<0){
            for(int i=0;i<seasonEpisodes.size();i++){
                if(seasonEpisodes.get(i).getId()==ep.getId()){episodeIndex=i;break;}
            }
        }
        rtl=CinemaUi.arabic(this);
        FrameLayout root=new FrameLayout(this);root.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);root.setBackgroundColor(CinemaTokens.CANVAS);setContentView(root);
        backdrop=new ImageView(this);backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);root.addView(backdrop,new FrameLayout.LayoutParams(-1,-1));
        View shade=new View(this);shade.setBackground(new GradientDrawable(rtl?GradientDrawable.Orientation.RIGHT_LEFT:GradientDrawable.Orientation.LEFT_RIGHT,new int[]{CinemaTokens.CANVAS,0xd9171717,0x18171717}));root.addView(shade,new FrameLayout.LayoutParams(-1,-1));
        View bottom=new View(this);bottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x00171717,0x55171717,CinemaTokens.CANVAS}));root.addView(bottom,new FrameLayout.LayoutParams(-1,-1));
        ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.setClipChildren(false);scroll.setClipToPadding(false);root.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setClipChildren(false);content.setClipToPadding(false);content.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);content.setGravity(rtl?Gravity.RIGHT:Gravity.LEFT);content.setPaddingRelative(dp(this,CinemaTokens.GUTTER),dp(this,36),dp(this,48),dp(this,32));scroll.addView(content);
        FrameLayout identity=new FrameLayout(this);identity.setClipChildren(false);identity.setClipToPadding(false);LinearLayout.LayoutParams identityLp=new LinearLayout.LayoutParams(dp(this,500),-2);identityLp.bottomMargin=dp(this,4);content.addView(identity,identityLp);
        TextView name=text(this,CinemaTokens.FILM_TITLE,true);nameView=name;name.setVisibility(View.INVISIBLE);name.setText(formatHeaderTitle(video));name.setMaxLines(2);name.setTextSize(30);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setMinimumHeight(dp(this,42));name.setGravity(Gravity.CENTER_VERTICAL|(rtl?Gravity.RIGHT:Gravity.LEFT));identity.addView(name,new FrameLayout.LayoutParams(-1,-2));
        logo=new ImageView(this);logo.setAdjustViewBounds(true);logo.setMaxWidth(dp(this,340));logo.setMaxHeight(dp(this,56));logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setVisibility(View.GONE);identity.addView(logo,new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|(rtl?Gravity.RIGHT:Gravity.LEFT)));
        LinearLayout infoWrap=new LinearLayout(this);infoWrap.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);infoWrap.setOrientation(LinearLayout.HORIZONTAL);infoWrap.setGravity(Gravity.CENTER_VERTICAL|(rtl?Gravity.RIGHT:Gravity.LEFT));content.addView(infoWrap,new LinearLayout.LayoutParams(-1,dp(this,30)));
        infoRow=new LinearLayout(this);infoRow.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);infoRow.setOrientation(LinearLayout.HORIZONTAL);infoRow.setGravity(Gravity.CENTER_VERTICAL|(rtl?Gravity.RIGHT:Gravity.LEFT));infoRow.setPadding(0,dp(this,4),0,dp(this,6));infoWrap.addView(infoRow);
        episodeProgressPill=text(this,11,true);episodeProgressPill.setTextColor(0xff101113);episodeProgressPill.setPadding(dp(this,8),dp(this,2),dp(this,8),dp(this,2));episodeProgressPill.setBackground(rounded(CinemaTokens.GOLD,dp(this,10),0));episodeProgressPill.setVisibility(View.GONE);LinearLayout.LayoutParams pillLp=new LinearLayout.LayoutParams(-2,-2);pillLp.setMarginStart(dp(this,8));infoWrap.addView(episodeProgressPill,pillLp);
        episodeProgressTrack=new FrameLayout(this);episodeProgressTrack.setBackground(rounded(0x33ffffff,dp(this,2),0));episodeProgressTrack.setClipToOutline(true);episodeProgressTrack.setVisibility(View.INVISIBLE);
        episodeProgressFill=new View(this);episodeProgressFill.setBackgroundColor(CinemaTokens.GOLD);episodeProgressTrack.addView(episodeProgressFill,new FrameLayout.LayoutParams(0,-1));
        LinearLayout.LayoutParams barLp=new LinearLayout.LayoutParams(dp(this,320),dp(this,4));barLp.bottomMargin=dp(this,6);content.addView(episodeProgressTrack,barLp);
        ratings=new LinearLayout(this);ratings.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);ratings.setOrientation(LinearLayout.HORIZONTAL);ratings.setGravity(Gravity.CENTER_VERTICAL|(rtl?Gravity.RIGHT:Gravity.LEFT));ratings.setPadding(0,0,0,dp(this,10));ratings.setVisibility(View.GONE);CinemaUi.addFixedSlot(content,ratings,-1,dp(this,28));
        description=text(this,CinemaTokens.LABEL,false);description.setText(video.getDescriptionBody());description.setMaxLines(3);description.setGravity(rtl?Gravity.RIGHT:Gravity.LEFT);description.setLineSpacing(dp(this,2),1);description.setEllipsize(android.text.TextUtils.TruncateAt.END);CinemaUi.addFixedSlot(content,description,dp(this,450),dp(this,60));
        director=text(this,CinemaTokens.CAPTION,false);director.setTextColor(CinemaTokens.SECONDARY);director.setGravity(rtl?Gravity.RIGHT:Gravity.LEFT);director.setPadding(0,dp(this,8),0,dp(this,8));director.setMaxLines(1);director.setEllipsize(android.text.TextUtils.TruncateAt.END);CinemaUi.addFixedSlot(content,director,-1,dp(this,34));
        HorizontalScrollView actionsScroll=new HorizontalScrollView(this);actionsScroll.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);actionsScroll.setFillViewport(true);actionsScroll.setHorizontalScrollBarEnabled(false);actionsScroll.setClipChildren(false);actionsScroll.setClipToPadding(false);LinearLayout actionLine=new LinearLayout(this);actionLine.setClipChildren(false);actionLine.setClipToPadding(false);actionLine.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);actionLine.setGravity(Gravity.CENTER_VERTICAL);actionLine.setOrientation(LinearLayout.HORIZONTAL);content.addView(actionLine,new LinearLayout.LayoutParams(-1,dp(this,58)));
        actionLine.addView(actionsScroll,new LinearLayout.LayoutParams(-2,-2));
        LinearLayout actions=new LinearLayout(this);actions.setClipChildren(false);actions.setClipToPadding(false);actions.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);actions.setOrientation(LinearLayout.HORIZONTAL);actions.setGravity(Gravity.CENTER_VERTICAL|(rtl?Gravity.RIGHT:Gravity.LEFT));actionsScroll.addView(actions);
        TextView play=chipAction(actions,playLabel(),com.archos.mediacenter.video.R.drawable.cinema_play_movie,()->play(false));playButton=play;
        applyPlayIcon();
        iconAction(actions,getString(com.archos.mediacenter.video.R.string.cinema_restart),com.archos.mediacenter.video.R.drawable.cinema_restart,()->play(true));
        if(video instanceof Episode){
            nextEpisodeButton=iconAction(actions,l("الحلقة التالية","Next Episode"),com.archos.mediacenter.video.R.drawable.cinema_play_movie,()->{
                if(seasonEpisodes!=null && episodeIndex>=0 && episodeIndex+1<seasonEpisodes.size()){
                    switchToEpisode(episodeIndex+1);
                }
            });
            seasonListButton=iconAction(actions,l("حلقات الموسم","Season Episodes"),com.archos.mediacenter.video.R.drawable.cinema_more,this::finish);
            refreshEpisodeNavigationButtons();
        }
        watchButton=iconAction(actions,getString(com.archos.mediacenter.video.R.string.cinema_add_to_watchlist),com.archos.mediacenter.video.R.drawable.cinema_watchlist,()->{CinemaWatchlistActivity.toggle(this,video);updateLabels();});
        favoriteButton = iconAction(actions, l("المفضلة", "Favorites"), com.archos.mediacenter.video.R.drawable.cinema_heart, () -> {
            CinemaCollections.toggle(this, CinemaCollections.FAVORITES, CinemaCollections.from(this, video));
            updateLabels();
        });
        seenButton=iconAction(actions,getString(com.archos.mediacenter.video.R.string.cinema_mark_as_watched),com.archos.mediacenter.video.R.drawable.cinema_check,()->{
            if(seenBusy)return;
            seenBusy=true;
            View focusedBefore=getCurrentFocus();
            final boolean restoreSeen=focusedBefore==seenButton||seenButton.hasFocus();
            boolean desired=!watched;
            io.execute(()->{try{if(desired)DbUtils.markAsRead(getApplicationContext(),video);else DbUtils.markAsNotRead(getApplicationContext(),video);
                CinemaLinkServer.broadcastWatchSync(CinemaWatchStore.buildSyncRecordForVideo(
                        getApplicationContext(),video,0L,desired,!desired));
                CinemaWatchStore.pushVideoWatchedToTraktAsync(getApplicationContext(),video,desired);
                CinemaWatchStore.syncWithTraktAsync(getApplicationContext());
                handler.post(()->{if(!isDestroyed()){seenBusy=false;watched=desired;applyPlayIcon();updateLabels();if(restoreSeen||getCurrentFocus()==null)seenButton.requestFocus();}});
            }catch(Exception e){handler.post(()->{if(!isDestroyed()){seenBusy=false;if(restoreSeen)seenButton.requestFocus();Toast.makeText(this,getString(com.archos.mediacenter.video.R.string.cinema_could_not_save_watched_status),Toast.LENGTH_LONG).show();}});}});
        });
        trailerButton=iconAction(actions,"Trailer",com.archos.mediacenter.video.R.drawable.cinema_trailer,this::launchTrailer);
        String trailerLabel=video instanceof com.archos.mediacenter.video.browser.adapters.object.Episode?getString(com.archos.mediacenter.video.R.string.cinema_watch_series_trailer):getString(com.archos.mediacenter.video.R.string.cinema_watch_trailer);
        trailerButton.setContentDescription(trailerLabel);trailerButton.setTooltipText(trailerLabel);trailerButton.setVisibility(View.VISIBLE);
        iconAction(actions, getString(com.archos.mediacenter.video.R.string.cinema_audio_tracks),
                com.archos.mediacenter.video.R.drawable.cinema_ic_audio, this::audioTracks);
        TextView subtitles=iconAction(actions,getString(com.archos.mediacenter.video.R.string.cinema_subtitles_cinemadetailsactivity),com.archos.mediacenter.video.R.drawable.cinema_subtitles,()->{});
        subtitles.setOnClickListener(v->subtitleMenu(subtitles));
        TextView more=iconAction(actions,getString(com.archos.mediacenter.video.R.string.cinema_more),com.archos.mediacenter.video.R.drawable.cinema_more,()->{});
        more.setOnClickListener(v->moreMenu(more));
        actionHint=text(this,CinemaTokens.CAPTION,false);actionHint.setTextColor(CinemaTokens.SECONDARY);
        // Action names are no longer shown under the buttons (Plex style); descriptions stay for accessibility.
        updateLabels();play.requestFocus();
        technical=new LinearLayout(this);technical.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);technical.setGravity((rtl?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL);technical.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams techParams=new LinearLayout.LayoutParams(0,-2,1);techParams.setMarginStart(dp(this,16));actionLine.addView(technical,techParams);
        LinearLayout.LayoutParams castGap=new LinearLayout.LayoutParams(-1,-2);castGap.topMargin=dp(this,16);
        TextView castTitle=text(this,CinemaTokens.ROW_TITLE,true);castTitle.setGravity(rtl?Gravity.RIGHT:Gravity.LEFT);castTitle.setText(getString(com.archos.mediacenter.video.R.string.cinema_cast_crew));content.addView(castTitle,castGap);
        HorizontalScrollView castScroll=new HorizontalScrollView(this);castScroll.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);castScroll.setFillViewport(true);castScroll.setHorizontalScrollBarEnabled(false);castScroll.setClipChildren(false);castScroll.setClipToPadding(false);castScroll.setPaddingRelative(dp(this,8),dp(this,10),dp(this,16),dp(this,12));content.addView(castScroll,new LinearLayout.LayoutParams(-1,-2));
        cast=new LinearLayout(this);cast.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);cast.setOrientation(LinearLayout.HORIZONTAL);cast.setGravity(rtl?Gravity.RIGHT:Gravity.LEFT);cast.setClipChildren(false);cast.setClipToPadding(false);castScroll.addView(cast);
        TextView file=text(this,12,false);fileView=file;file.setGravity(rtl?Gravity.RIGHT:Gravity.LEFT);file.setText(formatFileSummary(video.getSize()));file.setPadding(0,dp(this,18),0,dp(this,12));content.addView(file);
        if(rtl){
            actionsScroll.post(()->actionsScroll.scrollTo(Math.max(0,actions.getWidth()-actionsScroll.getWidth()),0));
            castScroll.post(()->castScroll.scrollTo(Math.max(0,cast.getWidth()-castScroll.getWidth()),0));
        }
        settingsNav=null;refreshInfo();applyPlayIcon();loadTags();loadTechnical();
    }

    private String formatHeaderTitle(Video v) {
        if (v instanceof Episode ep) {
            String baseShow = (showTitle != null && !showTitle.isBlank()) ? showTitle.trim() : ep.getShowName();
            String code = String.format(Locale.US, "S%02d E%02d", ep.getSeasonNumber(), ep.getEpisodeNumber());
            String epName = ep.getEpisodeName();
            if (epName != null && !epName.isBlank() && !epName.trim().matches("(?i)S\\d+E\\d+")) {
                return (baseShow != null && !baseShow.isBlank() ? baseShow + " · " : "") + code + " — " + epName.trim();
            }
            return (baseShow != null && !baseShow.isBlank() ? baseShow + " · " : "") + code;
        }
        return v.getName();
    }

    private void refreshEpisodeNavigationButtons() {
        if (nextEpisodeButton != null) {
            boolean hasNext = seasonEpisodes != null && episodeIndex >= 0 && episodeIndex + 1 < seasonEpisodes.size();
            nextEpisodeButton.setVisibility(hasNext ? View.VISIBLE : View.GONE);
            nextEpisodeButton.setEnabled(hasNext);
        }
        if (seasonListButton != null) {
            seasonListButton.setVisibility(video instanceof Episode ? View.VISIBLE : View.GONE);
        }
    }

    private void refreshEpisodeProgressBadge() {
        if (episodeProgressPill == null || episodeProgressTrack == null) return;
        if (!(video instanceof Episode)) {
            episodeProgressPill.setVisibility(View.GONE);
            episodeProgressTrack.setVisibility(View.INVISIBLE);
            return;
        }
        long dur = effectiveDuration();
        long res = effectiveResume();
        int pct;
        if (watched || CinemaPlaybackRouter.isCompletedBookmark(res)) {
            pct = 100;
        } else if (dur > 0 && res > 0) {
            pct = (int) Math.min(99, Math.max(1, res * 100L / dur));
        } else {
            pct = 0;
        }
        if (pct == 100) {
            episodeProgressPill.setText(l("تمت المشاهدة ✓ · 100%", "Watched ✓ · 100%"));
            episodeProgressPill.setVisibility(View.VISIBLE);
            episodeProgressTrack.setVisibility(View.VISIBLE);
            episodeProgressFill.getLayoutParams().width = dp(this, 320);
            episodeProgressFill.requestLayout();
        } else if (pct > 0) {
            episodeProgressPill.setText(l("نسبة المشاهدة: ", "Watched: ") + pct + "%");
            episodeProgressPill.setVisibility(View.VISIBLE);
            episodeProgressTrack.setVisibility(View.VISIBLE);
            episodeProgressFill.getLayoutParams().width = Math.max(dp(this, 6), dp(this, 320) * pct / 100);
            episodeProgressFill.requestLayout();
        } else {
            episodeProgressPill.setText(l("لم تُشاهد بعد · 0%", "Unwatched · 0%"));
            episodeProgressPill.setVisibility(View.VISIBLE);
            episodeProgressTrack.setVisibility(View.INVISIBLE);
        }
    }

    private void switchToEpisode(int newIndex) {
        if (seasonEpisodes == null || newIndex < 0 || newIndex >= seasonEpisodes.size()) return;
        episodeIndex = newIndex;
        Episode nextEp = seasonEpisodes.get(newIndex);
        video = nextEp;
        watched = nextEp.isWatched();
        measuredDuration = 0L;
        detailsArt = null;
        trackMetadata = null;
        videoCapsule = null;
        setResult(RESULT_OK, new Intent().putExtra("current_episode_id", nextEp.getId()));
        nameView.setVisibility(View.VISIBLE);
        nameView.setText(formatHeaderTitle(nextEp));
        description.setText(nextEp.getDescriptionBody());
        if (fileView != null) fileView.setText(formatFileSummary(nextEp.getSize()));
        applyPlayIcon();
        updateLabels();
        refreshInfo();
        refreshEpisodeNavigationButtons();
        loadTags();
        loadTechnical();
        reloadVideoFromDb();
    }
    private void moreMenu(View anchor){
        CinemaMediaMoreDialog.with(this)
                .video(video)
                .metadata(trackMetadata)
                .publicMetadata(publicMetadata)
                .displayTitle(formatHeaderTitle(video))
                .onPlayResume(() -> play(false))
                .onPlayFromBeginning(() -> play(true))
                .onOpenAudioTracks(this::audioTracks)
                .onOpenSubtitles(() -> subtitleMenu(anchor))
                .onOpenAddonStreams(() -> CinemaAddonPicker.show(this, io, handler, video, publicMetadata,
                        video instanceof Episode ep ? ep.getSeasonNumber() : 0,
                        video instanceof Episode ep ? ep.getEpisodeNumber() : 0))
                .onStateChanged(() -> {
                    if (isDestroyed()) return;
                    watched = video.isWatched() || CinemaPlaybackRouter.isCompletedBookmark(effectiveResume());
                    applyPlayIcon();
                    updateLabels();
                    refreshInfo();
                    reloadVideoFromDb();
                })
                .show();
    }

    private void subtitleMenu(View anchor){
        if (openSubtitleHubControls != null) return;
        int savedChoice = CinemaTrackChoices.embedded(this, video.getFileUri());
        int activeMode = switch (savedChoice) {
            case -2 -> CinemaSubtitleHubDialog.hubModeFromCentral(this);
            case -3 -> CinemaSubtitleHubDialog.MODE_MOVIE_SOURCE;
            case -4 -> CinemaSubtitleHubDialog.MODE_EMBEDDED;
            case -1 -> CinemaSubtitleHubDialog.MODE_OFF;
            default -> CinemaSubtitleHubDialog.MODE_CUSTOM_TRACK;
        };
        Uri media = video.getFileUri();
        String secondaryChoice = CinemaTrackChoices.subtitle(this, media, true);
        var hub = CinemaSubtitleHubDialog.create(this)
                .title(getString(com.archos.mediacenter.video.R.string.cinema_sub_hub_short))
                .activeSubtitleInfo(
                        () -> CinemaSubtitleLabels.resolvePrePlayActiveSubtitle(this, media, trackMetadata, false),
                        () -> CinemaSubtitleLabels.resolvePrePlayActiveSubtitle(this, media, trackMetadata, true))
                .subtitleMode(activeMode,
                        () -> {
                            CinemaSubtitleHubDialog.saveCentralMode(this,
                                    com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_AUTO);
                            CinemaTrackChoices.embedded(this, video.getFileUri(), -2);
                            Toast.makeText(this, getString(com.archos.mediacenter.video.R.string.cinema_subtitle_choice_saved_for_playback), Toast.LENGTH_SHORT).show();
                        },
                        () -> {
                            CinemaSubtitleHubDialog.saveCentralMode(this,
                                    com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_MOVIE_SOURCE);
                            CinemaTrackChoices.embedded(this, video.getFileUri(), -3);
                            Toast.makeText(this, getString(com.archos.mediacenter.video.R.string.cinema_subtitle_choice_saved_for_playback), Toast.LENGTH_SHORT).show();
                        },
                        () -> {
                            CinemaSubtitleHubDialog.saveCentralMode(this,
                                    com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_EMBEDDED);
                            CinemaTrackChoices.embedded(this, video.getFileUri(), -4);
                            Toast.makeText(this, getString(com.archos.mediacenter.video.R.string.cinema_subtitle_choice_saved_for_playback), Toast.LENGTH_SHORT).show();
                        },
                        () -> {
                            int yr = detailsArt != null && detailsArt.year() > 0 ? detailsArt.year()
                                    : (video instanceof Movie m ? m.getYear() : -1);
                            try {
                                if (publicMetadata != null && !publicMetadata.year().isBlank()) {
                                    yr = Integer.parseInt(publicMetadata.year().replaceAll("[^0-9]", ""));
                                }
                            } catch (Exception ignored) {}
                            String knownImdbId = publicMetadata != null && publicMetadata.imdb() != null && !publicMetadata.imdb().isBlank()
                                    ? publicMetadata.imdb()
                                    : (detailsArt != null && detailsArt.imdbId() != null && !detailsArt.imdbId().isBlank()
                                            ? detailsArt.imdbId() : showImdb);
                            String posterTitle = publicMetadata != null && !publicMetadata.title().isBlank()
                                    ? publicMetadata.title()
                                    : (detailsArt != null && detailsArt.title() != null && !detailsArt.title().isBlank()
                                            ? detailsArt.title() : showTitle);
                            long tmdbId = video instanceof Movie m ? m.getOnlineId() : 0L;
                            final int fYr = yr;
                            SubtitleSources.MediaSearchSeed seed = SubtitleSources.resolveSeed(
                                    this, video, posterTitle, null, knownImdbId, tmdbId, fYr);
                            CinemaAutoSubtitleFetcher.fetchNow(this, video.getFileUri(),
                                    seed.primaryPosterTitle(), seed.englishTitleHint(), seed.alternateDbTitle(),
                                    seed.imdbId(), seed.tmdbId(), seed.year(),
                                    seed.isSeries(), seed.season(), seed.episode(),
                                    video.getFileNameWithExtension(), video.getSize(), null, null,
                                    seed.hasIndexedRecord(),
                                    savedUri -> CinemaTrackChoices.embedded(this, video.getFileUri(), -3),
                                    () -> SubtitleSources.search(this, video, posterTitle, seed.englishTitleHint(),
                                            seed.imdbId(), seed.tmdbId(), seed.year()));
                        },
                        () -> {
                            CinemaSubtitleHubDialog.saveCentralMode(this,
                                    com.meedx.providers.UnifiedSubtitleConfig.SUB_MODE_OFF);
                            CinemaTrackChoices.embedded(this, video.getFileUri(), -1);
                            Toast.makeText(this, getString(com.archos.mediacenter.video.R.string.cinema_subtitle_choice_saved_for_playback), Toast.LENGTH_SHORT).show();
                        });
        if (trackMetadata != null) {
            int ordinal = 0;
            for (int n = 0; n < trackMetadata.getSubtitleTrackNb(); n++) {
                var track = trackMetadata.getSubtitleTrack(n);
                if (track == null || track.isExternal) continue;
                final int pickOrd = ordinal++;
                String trackLabel = CinemaSubtitleLabels.formatEmbeddedLabel(this, track);
                String langCanon = CinemaSubtitleLabels.resolveEmbeddedLanguageCanonical(track.language, track.name);
                String selection = "track:" + pickOrd;
                hub.addSecondaryEmbeddedTrack(trackLabel, langCanon, pickOrd + 1, selection.equals(secondaryChoice),
                        () -> saveDetailsSecondary(media, selection));
                hub.addEmbeddedTrack(trackLabel, langCanon, pickOrd + 1, savedChoice == pickOrd, false, () -> {
                    CinemaTrackChoices.embedded(this, video.getFileUri(), pickOrd);
                    Toast.makeText(this, getString(com.archos.mediacenter.video.R.string.cinema_subtitle_choice_saved_for_playback), Toast.LENGTH_SHORT).show();
                });
            }
        }
        hub.onSearchOnline(() -> {
            int yr = detailsArt != null && detailsArt.year() > 0 ? detailsArt.year()
                    : (video instanceof Movie m ? m.getYear() : -1);
            try {
                if (publicMetadata != null && !publicMetadata.year().isBlank()) {
                    yr = Integer.parseInt(publicMetadata.year().replaceAll("[^0-9]", ""));
                }
            } catch (Exception ignored) {}
            String knownImdbId = publicMetadata != null && publicMetadata.imdb() != null && !publicMetadata.imdb().isBlank()
                    ? publicMetadata.imdb()
                    : (detailsArt != null && detailsArt.imdbId() != null && !detailsArt.imdbId().isBlank()
                            ? detailsArt.imdbId() : showImdb);
            String posterTitle = publicMetadata != null && !publicMetadata.title().isBlank()
                    ? publicMetadata.title()
                    : (detailsArt != null && detailsArt.title() != null && !detailsArt.title().isBlank()
                            ? detailsArt.title() : showTitle);
            long tmdbId = video instanceof Movie m ? m.getOnlineId() : 0L;
            SubtitleSources.search(this, video, posterTitle, null, knownImdbId, tmdbId, yr);
        })
                .onPickMovieSource(() -> startActivityForResult(
                        CinemaFileBrowserActivity.subtitlePickerIntent(this, media, false), 914))
                .secondaryPickers(() -> startActivityForResult(
                                CinemaFileBrowserActivity.subtitlePickerIntent(this, media, true), 915),
                        () -> saveDetailsSecondary(media, "online"))
                .dualControls(true, !secondaryChoice.isEmpty() && !"off".equals(secondaryChoice), null, null,
                        () -> startActivityForResult(CinemaFileBrowserActivity.subtitlePickerIntent(this, null, true), 915),
                        () -> CinemaTrackChoices.saveSubtitle(this, media, true, "off"))
                .show()
                .setOnDismissListener(dialog -> openSubtitleHubControls = null);
        openSubtitleHubControls = hub;
    }

    private void saveDetailsSecondary(Uri media, String choice) {
        CinemaTrackChoices.saveSecondary(this, media, choice);
        if (openSubtitleHubControls != null) openSubtitleHubControls.refreshTrackRows();
        Toast.makeText(this, getString(com.archos.mediacenter.video.R.string.cinema_subtitle_choice_saved_for_playback),
                Toast.LENGTH_SHORT).show();
    }

    private String language(String code){if(code==null||code.isBlank()||code.equals("und"))return getString(com.archos.mediacenter.video.R.string.cinema_unknown_language);return com.meedx.providers.UnifiedSubtitleConfig.languageDisplay(code, CinemaUi.arabic(this));}
    private String audioLabel(int index){var track=trackMetadata.getAudioTrack(index);return join(language(track.language),join(track.format,track.channels));}
    private int resolvedAudioTrackIndex() {
        if (trackMetadata == null || trackMetadata.getAudioTrackNb() <= 0) return -1;
        int count = trackMetadata.getAudioTrackNb();
        int explicit = CinemaTrackChoices.audio(this, video.getFileUri());
        if (explicit >= 0 && explicit < count) return explicit;
        int byPriority = CinemaPreferredAudio.bestTrackIndex(this, trackMetadata);
        if (byPriority >= 0 && byPriority < count) return byPriority;
        return Math.max(0, Math.min(video.getCalculatedBestAudiotrack(), count - 1));
    }

    private void audioTracks() {
        int count = trackMetadata == null ? 0 : trackMetadata.getAudioTrackNb();
        int active = resolvedAudioTrackIndex();
        java.util.List<String> items = new java.util.ArrayList<>();
        for (int n = 0; n < count; n++) {
            String prefix = (n == active ? "✓  " : "") + (n + 1) + " · ";
            items.add(prefix + audioLabel(n));
        }
        int priorityRowIndex = items.size();
        items.add("🌐  " + getString(com.archos.mediacenter.video.R.string.cinema_pref_audio_lang)
                + "  (" + CinemaPreferredAudio.label(this) + ")");
        CinemaUi.dialog(this)
                .setTitle(getString(com.archos.mediacenter.video.R.string.cinema_audio_tracks))
                .setItems(items.toArray(new String[0]), (dialog, index) -> {
                    if (index == priorityRowIndex) {
                        CinemaPreferredAudio.choose(this, this::renderTechnical);
                        return;
                    }
                    if (index >= 0 && index < count) {
                        CinemaTrackChoices.audio(this, video.getFileUri(), index);
                        renderTechnical();
                        Toast.makeText(this, getString(com.archos.mediacenter.video.R.string.cinema_audio_track_saved_for_playback),
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(com.archos.mediacenter.video.R.string.addon_back, null)
                .show();
    }

    private void renderTechnical() {
        technical.removeAllViews();
        audioChip = null;
        if (videoCapsule != null && !videoCapsule.isBlank()) {
            chip(technical, videoCapsule);
        }
    }
    private long effectiveDuration(){
        long d=measuredDuration>0?measuredDuration:CinemaMediaTime.known(video.getId(),video.getFilePath(),video.getDurationMs());
        if(d<=0&&detailsArt!=null&&detailsArt.runtime()>0)d=detailsArt.runtime()*60000L;
        return d;
    }
    private long effectiveResume(){
        return CinemaMediaTime.knownResume(video.getId(),video.getFilePath(),video.getResumeMs());
    }
    private void refreshInfo(){
        if(infoRow==null)return;long duration=measuredDuration>0?measuredDuration:CinemaMediaTime.known(video.getId(),video.getFilePath(),video.getDurationMs());
        int year=detailsArt!=null&&detailsArt.year()>0?detailsArt.year():video instanceof Movie movie?movie.getYear():0;
        if (publicMetadata != null && !publicMetadata.year().isBlank()) year = Integer.parseInt(publicMetadata.year());
        String time=duration>0?CinemaMediaTime.format(duration):detailsArt!=null&&detailsArt.runtime()>0?CinemaMediaTime.format(detailsArt.runtime()*60000L):null;
        String cert=detailsArt!=null&&detailsArt.certification()!=null&&!detailsArt.certification().isBlank()?detailsArt.certification():video instanceof Movie m?m.getContentRating():null;
        String genres=detailsArt!=null?detailsArt.genres():null;
        CinemaRatingBadge.renderInfoLine(this,infoRow,year,time,genres,cert);
        double tmdb=detailsArt!=null?detailsArt.rating():video instanceof Movie m?m.getRating():0;
        int tmdbVotes=detailsArt!=null?detailsArt.votes():100;
        if (OpenMetadata.enabled(this)) CinemaRatingBadge.renderMulti(this, ratings, multiRatings, publicMetadata,
                resolvedImdb, tmdb > 0 ? tmdb : null, resolvedCritics, resolvedMetacritic);
        else CinemaRatingBadge.renderAll(this,ratings,cert,genres,resolvedImdb,resolvedImdbVotes,resolvedCritics,tmdb,tmdbVotes);
    }
    private String join(String a,String b){return (a==null?"":a)+(a!=null&&!a.isBlank()&&b!=null&&!b.isBlank()?"  ·  ":"")+(b==null?"":b);}
    /** "Resume · 1h 12m left" when a resume point exists and the duration is known, otherwise "Watch". */
    private String playLabel(){
        long resume=effectiveResume(),total=effectiveDuration();
        if(resume<=0)return getString(com.archos.mediacenter.video.R.string.cinema_watch);
        String base=getString(com.archos.mediacenter.video.R.string.cinema_resume);
        String rem=CinemaMediaTime.formatRemaining(total,resume);
        return rem==null?base:base+"  ·  "+rem+getString(com.archos.mediacenter.video.R.string.cinema_left);
    }
    private void applyPlayIcon(){
        if(playButton==null)return;
        setChipIcon(playButton,effectiveResume()>0?com.archos.mediacenter.video.R.drawable.cinema_resume:com.archos.mediacenter.video.R.drawable.cinema_play_movie);
        CinemaActionChip.setLabel(playButton,playLabel());
        refreshEpisodeProgressBadge();
    }
    private TextView button(LinearLayout parent,String name,Runnable action){
        TextView t=text(this,14,true);t.setText(name);t.setGravity(Gravity.CENTER);t.setPadding(dp(this,16),dp(this,12),dp(this,16),dp(this,12));focusable(t);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.rightMargin=dp(this,8);parent.addView(t,p);t.setOnClickListener(v->action.run());return t;
    }
    private TextView iconAction(LinearLayout parent,String name,int icon,Runnable action){return chipAction(parent,name,icon,action);}
    private TextView chipAction(LinearLayout parent,String name,int icon,Runnable action){return CinemaActionChip.create(this,parent,name,icon,action);}
    private void setChipIcon(TextView t,int icon){CinemaActionChip.setIcon(t,icon);}
    private void syncChip(TextView t){CinemaActionChip.sync(t);}
    private void roundAction(View view){android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();states.addState(new int[]{android.R.attr.state_focused},rounded(CinemaTokens.FOCUS,dp(this,24),0));states.addState(new int[]{android.R.attr.state_pressed},rounded(CinemaTokens.PRESSED,dp(this,24),0));states.addState(new int[]{},rounded(Color.TRANSPARENT,dp(this,24),0));view.setBackground(states);}
    private android.graphics.drawable.GradientDrawable castRing(){android.graphics.drawable.GradientDrawable ring=rounded(Color.TRANSPARENT,dp(this,52),0);ring.setStroke(dp(this,3),CinemaTokens.FOCUS);return ring;}
    private void updateLabels(){
        boolean inList=CinemaWatchlistActivity.contains(this,video);
        CinemaCollections.bindFavoriteChip(favoriteButton, CinemaCollections.contains(this, CinemaCollections.FAVORITES,
                CinemaCollections.from(this, video)));
        CinemaActionChip.setLabel(watchButton, inList?getString(com.archos.mediacenter.video.R.string.cinema_remove_from_watchlist):getString(com.archos.mediacenter.video.R.string.cinema_add_to_watchlist_cinemadetailsactivity));
        watchButton.setSelected(inList);
        CinemaActionChip.setLabel(seenButton, watched?getString(com.archos.mediacenter.video.R.string.cinema_mark_as_unwatched):getString(com.archos.mediacenter.video.R.string.cinema_mark_as_watched_cinemadetailsactivity));
        seenButton.setSelected(watched);
        CinemaActionChip.setActive(watchButton, inList);
        CinemaActionChip.setActive(seenButton, watched);
    }
    private TextView chip(LinearLayout row,String value){
        TextView t=text(this,CinemaTokens.CAPTION,false);t.setText(value);t.setMaxLines(2);t.setMaxWidth(dp(this,180));t.setGravity(Gravity.CENTER_VERTICAL);
        t.setFocusable(false);t.setClickable(false);
        t.setPadding(dp(this,8),dp(this,6),dp(this,8),dp(this,6));t.setBackground(rounded(CinemaTokens.CAPSULE,dp(this,8),0));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMarginEnd(dp(this,8));row.addView(t,lp);return t;
    }
    private String formatFileSummary(long bytes){
        long b=bytes;
        if(b<=0&&video!=null&&video.getFilePath()!=null){try{File f=new File(video.getFilePath());if(f.isFile())b=f.length();}catch(Exception ignored){}}
        String name=video!=null?video.getFileNameWithExtension():"";
        if(b<=0)return name;
        String size=b>=1073741824L?String.format(Locale.US,"%.2f GB",b/1073741824.0):String.format(Locale.US,"%.1f MB",b/1048576.0);
        return name+"\n"+size;
    }
    private void loadTechnical(){io.execute(()->{try{
        com.archos.mediacenter.video.utils.VideoMetadata resolved=CinemaEngineBoundary.probeMediaMetadata(this,video);
        handler.post(()->{if(isDestroyed()||isFinishing())return;trackMetadata=resolved;if(resolved!=null){if(resolved.getDuration()>0){measuredDuration=resolved.getDuration();CinemaMediaTime.remember(video.getFilePath(),measuredDuration);refreshInfo();applyPlayIcon();}if(fileView!=null&&resolved.getFileSize()>0)fileView.setText(formatFileSummary(resolved.getFileSize()));String dimensions=resolved.getVideoWidth()>0&&resolved.getVideoHeight()>0?resolved.getVideoWidth()+" × "+resolved.getVideoHeight():null;videoCapsule=join(dimensions,resolved.getVideoTrack()==null?null:resolved.getVideoTrack().format);}renderTechnical();});
    }catch(Exception failure){handler.post(()->{if(!isDestroyed()){technical.removeAllViews();}});}});}
    private void play(boolean beginning){
        if (CinemaAddonPicker.requiresSources(video)) {
            CinemaAddonPicker.show(this, io, handler, video, publicMetadata, 0, 0);
            return;
        }
        long r=effectiveResume();
        if(video instanceof Episode ep && seasonEpisodes!=null && !seasonEpisodes.isEmpty()){
            CinemaPlaybackRouter.playEpisode(this,ep,seasonEpisodes,showTitle,showImdb,beginning,false,r,REQ_EPISODE_PLAYER);
            return;
        }
        CinemaPlaybackRouter.playVideo(this,video,beginning,r);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 915 && resultCode == RESULT_OK && data != null && data.getData() != null && video != null) {
            saveDetailsSecondary(video.getFileUri(), "file:" + data.getData());
            return;
        }
        if (requestCode == 914 && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri subUri = data.getData();
            if (video != null && video.getFileUri() != null) {
                io.execute(() -> {
                    try (SubtitleStorage storage = new SubtitleStorage(this)) {
                        storage.bind(video.getFileUri(), subUri);
                        CinemaTrackChoices.saveSubtitle(this, video.getFileUri(), false, "file:" + subUri);
                        handler.post(() -> {
                            if (openSubtitleHubControls != null) openSubtitleHubControls.refreshTrackRows();
                            if (!isDestroyed()) Toast.makeText(this,
                                    getString(com.archos.mediacenter.video.R.string.cinema_subtitle_choice_saved_for_playback),
                                    Toast.LENGTH_SHORT).show();
                        });
                    } catch (Exception ignored) {}
                });
            }
            return;
        }
        if (requestCode == REQ_EPISODE_PLAYER && resultCode == RESULT_OK && data != null && seasonEpisodes != null) {
            int newIdx = CinemaPlaybackRouter.extractReturnedEpisodeIndex(data);
            if (newIdx >= 0 && newIdx < seasonEpisodes.size() && newIdx != episodeIndex) {
                switchToEpisode(newIdx);
                return;
            }
        }
        reloadVideoFromDb();
    }
    private void loadTags(){
        io.execute(()->{
            try{
                BaseTags tags=video.getFullScraperTags(getApplicationContext());
                if (OpenMetadata.enabled(this)) {
                    loadOpenMetadata(tags == null ? null : tags.getImdbId());
                    return;
                }
                if(tags==null){handler.post(this::showFallbackTitle);return;}
                List<ScraperImage> backgrounds=tags.getAllBackdropsInDb(getApplicationContext());
                Uri image=null;if(backgrounds!=null&&!backgrounds.isEmpty()){ScraperImage b=backgrounds.get(0);String path=b.getLargeFile();image=path!=null&&new File(path).isFile()?Uri.fromFile(new File(path)):b.getLargeUrl()==null?null:Uri.parse(b.getLargeUrl());}
                Uri verifiedTrailer=null;
                // Legacy records lack an official flag. Only the verified TMDB
                // response below may expose the new trailer button.
                Uri art=image,official=verifiedTrailer;
                handler.post(()->{
                    if(isDestroyed()||isFinishing())return;
                    if(art!=null)Picasso.get().load(art).resize(1280,720).centerCrop().into(backdrop);
                    if(tags.getPlot()!=null)description.setText(tags.getPlot());
                    if(tags.getDirectorsFormatted()!=null)director.setText(getString(com.archos.mediacenter.video.R.string.cinema_directed_by)+tags.getDirectorsFormatted());
                    if (official != null) { trailer = official; trailerButton.setVisibility(View.VISIBLE); }
                    String actors=tags.getActorsFormatted();
                    if(actors!=null&&!actors.isBlank())for(String actor:actors.split(",")){if(cast.getChildCount()>=16)break;actor(actor.trim());}
                });
                CinemaArtwork.Art fetched=null;
                if(video instanceof Movie movie)fetched=CinemaArtwork.load(getApplicationContext(),movie.getOnlineId(),false,MetadataLanguage.resolve(this));
                else if(video instanceof com.archos.mediacenter.video.browser.adapters.object.Episode episode&&tags instanceof com.archos.mediascraper.EpisodeTags episodeTags){
                    com.archos.mediascraper.ShowTags show=com.archos.mediascraper.TagsFactory.buildShowTags(getApplicationContext(),episodeTags.getShowId());
                    if(show!=null)fetched=CinemaArtwork.loadEpisode(getApplicationContext(),show.getOnlineId(),episode.getSeasonNumber(),episode.getEpisodeNumber(),MetadataLanguage.resolve(this));
                }
                if(fetched!=null){
                    CinemaArtwork.Art enriched=fetched;
                    if(enriched!=null)handler.post(()->{
                        if(isDestroyed()||isFinishing())return;
                        if(enriched.title()!=null&&!enriched.title().isBlank()){nameView.setText(enriched.title());nameView.setVisibility(View.VISIBLE);}
                        if(enriched.director()!=null&&!enriched.director().isBlank())director.setText(getString(com.archos.mediacenter.video.R.string.cinema_directed_by)+enriched.director());
                        if(enriched.logo()!=null&&!(video instanceof com.archos.mediacenter.video.browser.adapters.object.Episode)){logo.setVisibility(View.VISIBLE);Picasso.get().load(enriched.logo()).resize(dp(this,360),dp(this,100)).centerInside().into(logo,new com.squareup.picasso.Callback(){
                            @Override public void onSuccess(){if(!isDestroyed())nameView.setVisibility(View.GONE);}
                            @Override public void onError(Exception e){if(!isDestroyed())logo.setVisibility(View.GONE);}
                        });}
                        if(enriched.backdrop()!=null)Picasso.get().load(enriched.backdrop()).resize(1280,720).centerCrop().into(backdrop);
                        if(enriched.overview()!=null&&!enriched.overview().isBlank())description.setText(enriched.overview());
                        detailsArt=enriched;refreshInfo();applyPlayIcon();
                        if(enriched.trailer()!=null){trailer=Uri.parse(enriched.trailer());trailerButton.setVisibility(View.VISIBLE);}
                        if(!enriched.cast().isEmpty()){cast.removeAllViews();for(CinemaArtwork.Person person:enriched.cast())actorPhoto(person);}
                    });
                    String imdb=enriched.imdbId();if(imdb==null||imdb.isBlank())imdb=tags.getImdbId();
                    CinemaImdbRatings.Rating local=null;CinemaOmdbRatings.Scores remote=null;
                    try{local=CinemaImdbRatings.lookup(getApplicationContext(),imdb);}catch(Exception ignored){}
                    try{remote=CinemaOmdbRatings.load(getApplicationContext(),imdb);}catch(Exception ignored){}
                    CinemaImdbRatings.Rating score=local;CinemaOmdbRatings.Scores extra=remote;
                    handler.post(()->{if(isDestroyed()||isFinishing())return;
                        resolvedImdb=CinemaRatingBadge.imdbValue(score,extra);
                        resolvedImdbVotes=score!=null?score.votes():extra==null?0:extra.votes();
                        resolvedCritics=extra!=null?extra.critics():null;
                        refreshInfo();
                    });
                    if(video instanceof Movie movie&&enriched.trailer()==null&&!"en".equals(getResources().getConfiguration().locale.getLanguage())){
                        CinemaArtwork.Art english=CinemaArtwork.load(getApplicationContext(),movie.getOnlineId(),false,"en");
                        if(english!=null&&english.trailer()!=null)handler.post(()->{
                            if(!isDestroyed()&&!isFinishing()){trailer=Uri.parse(english.trailer());trailerButton.setVisibility(View.VISIBLE);}
                        });
                    }
                }
            }catch(Exception ignored){/* Missing scraper data must not block playback. */}finally{handler.post(this::showFallbackTitle);}
        });
    }
    private void loadOpenMetadata(String imdb) {
        CinemaPosters.Query query = CinemaPosters.query(video);
        if (query.show()) imdb = (showImdb != null && !showImdb.isBlank()) ? showImdb : null;
        int s = video instanceof com.archos.mediacenter.video.browser.adapters.object.Episode ep ? ep.getSeasonNumber() : 0;
        int e = video instanceof com.archos.mediacenter.video.browser.adapters.object.Episode ep ? ep.getEpisodeNumber() : 0;
        String fileUri = video.getFileUri() != null ? video.getFileUri().toString() : null;
        OpenMetadata.Query oq = new OpenMetadata.Query(query.title(), query.year(), query.show());
        BaseTags fallbackTags = video.getFullScraperTags(getApplicationContext());
        String localActors = fallbackTags != null ? fallbackTags.getActorsFormatted() : null;

        OpenMetadata.Item cached = OpenMetadata.getCachedOnly(getApplicationContext(), oq, imdb);
        if (cached != null) {
            int yc = query.year();
            try { if (cached.year() != null && !cached.year().isBlank()) yc = Integer.parseInt(cached.year()); } catch (NumberFormatException ignored) {}
            CinemaWatchStore.saveForBase(getApplicationContext(), video, cached.imdb(),
                    video instanceof Movie m ? m.getOnlineId() : 0L, cached.title(), yc,
                    cached.poster(), cached.backdrop(), cached.attribution());
            Double knownImdb = "IMDb".equals(cached.ratingSource()) ? cached.score() : null;
            Double knownMal = "MAL".equals(cached.ratingSource()) ? cached.score() : null;
            var cachedMulti = com.meedx.providers.MultiRatingsProvider.getCached(
                    getApplicationContext(), cached.imdb(), query.show(), knownImdb, knownMal);
            applyOpenMetadataToUi(cached, cachedMulti, localActors);
            boolean missingTmdbKeyed = cachedMulti != null && cachedMulti.tmdb == null
                    && !com.meedx.providers.ProviderKeys.get(getApplicationContext(), com.meedx.providers.ProviderKeys.TMDB).isBlank();
            if (cachedMulti == null || missingTmdbKeyed || (query.show() && cachedMulti.tvmaze == null)) {
                io.execute(() -> fetchMultiRatingsAsync(cached, query.show()));
            }
            final int fyc = yc;
            io.execute(() -> resolveOpenTrailerAsync(cached.title(), fyc, cached.imdb(), query.show()));
            return;
        }

        OpenMetadata.Item found = OpenMetadata.lookup(getApplicationContext(), oq, imdb, fileUri, s, e);
        if (found == null) {
            if (localActors != null && !localActors.isBlank()) {
                handler.post(() -> {
                    if (isDestroyed() || isFinishing() || cast.getChildCount() > 0) return;
                    for (String actorName : localActors.split(",")) {
                        if (cast.getChildCount() >= 16) break;
                        actor(actorName.trim());
                    }
                });
            }
            return;
        }
        int y = query.year();
        try { if (found.year() != null && !found.year().isBlank()) y = Integer.parseInt(found.year()); } catch (NumberFormatException ignored) {}
        CinemaWatchStore.saveForBase(getApplicationContext(), video, found.imdb(),
                video instanceof Movie m ? m.getOnlineId() : 0L, found.title(), y,
                found.poster(), found.backdrop(), found.attribution());
        Double knownImdb = "IMDb".equals(found.ratingSource()) ? found.score() : null;
        Double knownMal = "MAL".equals(found.ratingSource()) ? found.score() : null;
        var cachedMulti = com.meedx.providers.MultiRatingsProvider.getCached(
                getApplicationContext(), found.imdb(), query.show(), knownImdb, knownMal);
        applyOpenMetadataToUi(found, cachedMulti, localActors);
        io.execute(() -> fetchMultiRatingsAsync(found, query.show()));
        final int finalY = y;
        io.execute(() -> resolveOpenTrailerAsync(found.title(), finalY, found.imdb(), query.show()));
    }

    private void resolveOpenTrailerAsync(String titleStr, int year, String imdbId, boolean isShow) {
        String ytUrl = com.meedx.providers.OpenTrailersProvider.resolveTrailerUrl(
                getApplicationContext(), titleStr, year, imdbId, isShow);
        if (ytUrl != null && !ytUrl.isBlank()) {
            handler.post(() -> {
                if (!isDestroyed() && !isFinishing()) {
                    trailer = Uri.parse(ytUrl);
                    trailerButton.setVisibility(View.VISIBLE);
                }
            });
        }
    }

    private void launchTrailer() {
        CinemaPosters.Query q = CinemaPosters.query(video);
        String searchTitle = publicMetadata != null && !publicMetadata.title().isBlank() ? publicMetadata.title()
                : (detailsArt != null && detailsArt.title() != null ? detailsArt.title() : q.title());
        int year = q.year();
        try {
            if (publicMetadata != null && !publicMetadata.year().isBlank()) {
                year = Integer.parseInt(publicMetadata.year().replaceAll("[^0-9]", ""));
            }
        } catch (Exception ignored) {}
        CinemaYouTubeLauncher.openUriOrSearch(this, trailer, searchTitle, year);
    }

    private void applyOpenMetadataToUi(OpenMetadata.Item item,
                                       com.meedx.providers.MultiRatingsProvider.Ratings initialMulti,
                                       String localActors) {
        handler.post(() -> {
            if (isDestroyed() || isFinishing()) return;
            publicMetadata = item;
            if ("IMDb".equals(item.ratingSource())) resolvedImdb = item.score();
            if (initialMulti != null) multiRatings = initialMulti;
            if (!(video instanceof Episode)) {
                nameView.setText(item.title());
            } else {
                nameView.setText(formatHeaderTitle(video));
            }
            if (!item.plot().isBlank() && !(video instanceof Episode)) {
                description.setText(item.plot() + "\n" + item.attribution());
            }
            nameView.setVisibility(View.VISIBLE);
            String image = item.backdrop() == null ? item.poster() : item.backdrop();
            if (image != null) Picasso.get().load(image).resize(1280,720).centerCrop().into(backdrop);
            if (video instanceof Episode ep && item.imdb() != null && !item.imdb().isBlank()) {
                final Episode targetEp = ep;
                io.execute(() -> {
                    for (OpenMetadata.EpisodeMeta em : OpenMetadata.fetchCinemetaEpisodes(getApplicationContext(), item.imdb())) {
                        if (em.season() == targetEp.getSeasonNumber() && em.episode() == targetEp.getEpisodeNumber()) {
                            handler.post(() -> {
                                if (isDestroyed() || isFinishing() || video != targetEp) return;
                                String baseShow = (showTitle != null && !showTitle.isBlank()) ? showTitle : item.title();
                                String code = String.format(Locale.US, "S%02d E%02d", targetEp.getSeasonNumber(), targetEp.getEpisodeNumber());
                                String epTitle = !em.title().isBlank() ? code + " — " + em.title() : code;
                                nameView.setText((baseShow != null && !baseShow.isBlank() ? baseShow + " · " : "") + epTitle);
                                if (!em.overview().isBlank()) description.setText(em.overview());
                                else if (!item.plot().isBlank()) description.setText(item.plot());
                                if (!em.thumbnail().isBlank()) {
                                    Picasso.get().load(em.thumbnail()).resize(1280, 720).centerCrop().into(backdrop);
                                }
                                if (em.runtimeMinutes() != null && em.runtimeMinutes() > 0 && measuredDuration <= 0) {
                                    measuredDuration = em.runtimeMinutes() * 60_000L;
                                    applyPlayIcon();
                                }
                                refreshInfo();
                            });
                            break;
                        }
                    }
                });
            }
            if (!item.cast().isEmpty()) {
                cast.removeAllViews();
                for (OpenMetadata.CastMember cm : item.cast()) {
                    actorPhoto(new CinemaArtwork.Person(cm.name(), cm.role(), cm.image()), cm.personId());
                }
            } else if (localActors != null && !localActors.isBlank() && cast.getChildCount() == 0) {
                for (String actorName : localActors.split(",")) {
                    if (cast.getChildCount() >= 16) break;
                    actor(actorName.trim());
                }
            }
            refreshInfo();
        });
    }

    private void fetchMultiRatingsAsync(OpenMetadata.Item item, boolean isShow) {
        Double knownImdb = "IMDb".equals(item.ratingSource()) ? item.score() : null;
        Double knownMal = "MAL".equals(item.ratingSource()) ? item.score() : null;
        var fetchedMulti = com.meedx.providers.MultiRatingsProvider.fetch(
                getApplicationContext(), item.imdb(), isShow, knownImdb, knownMal);
        if (item.imdb() != null && !item.imdb().isBlank()) {
            CinemaImdbRatings.Rating local = null;
            CinemaOmdbRatings.Scores remote = null;
            try { local = CinemaImdbRatings.lookup(getApplicationContext(), item.imdb()); } catch (Exception ignored) {}
            try { remote = CinemaOmdbRatings.load(getApplicationContext(), item.imdb()); } catch (Exception ignored) {}
            CinemaImdbRatings.Rating fl = local;
            CinemaOmdbRatings.Scores fr = remote;
            handler.post(() -> {
                if (isDestroyed() || isFinishing()) return;
                if (resolvedImdb == null) resolvedImdb = CinemaRatingBadge.imdbValue(fl, fr);
                if (fr != null) {
                    if (fr.critics() != null) resolvedCritics = fr.critics();
                    if (fr.metacritic() != null) resolvedMetacritic = fr.metacritic();
                }
                refreshInfo();
            });
        }
        handler.post(() -> {
            if (isDestroyed() || isFinishing()) return;
            multiRatings = fetchedMulti;
            refreshInfo();
        });
    }

    private void showFallbackTitle(){if(!isDestroyed()&&nameView.getVisibility()==View.INVISIBLE){nameView.setText(video.getName());nameView.setVisibility(View.VISIBLE);}}
    private View settingsNav;
    private void lockCastFocus(View item){
        item.setOnKeyListener((v,k,e)->{
            if(e.getAction()!=android.view.KeyEvent.ACTION_DOWN)return k==android.view.KeyEvent.KEYCODE_DPAD_RIGHT||k==android.view.KeyEvent.KEYCODE_DPAD_LEFT;
            int idx=cast.indexOfChild(v);
            int logical=k;
            if(rtl){
                if(k==android.view.KeyEvent.KEYCODE_DPAD_LEFT)logical=android.view.KeyEvent.KEYCODE_DPAD_RIGHT;
                else if(k==android.view.KeyEvent.KEYCODE_DPAD_RIGHT)logical=android.view.KeyEvent.KEYCODE_DPAD_LEFT;
            }
            if(logical==android.view.KeyEvent.KEYCODE_DPAD_RIGHT){if(idx+1<cast.getChildCount())return cast.getChildAt(idx+1).requestFocus();return true;}
            if(logical==android.view.KeyEvent.KEYCODE_DPAD_LEFT){if(idx>0)return cast.getChildAt(idx-1).requestFocus();return true;}
            return false;
        });
    }
    private void actor(String name){
        if(name.isEmpty())return;
        String cleanName = OpenMetadata.cleanPersonName(name);
        actorPhoto(new CinemaArtwork.Person(cleanName.isEmpty() ? name : cleanName, null, null), null);
    }
    private void actorPhoto(CinemaArtwork.Person person){
        actorPhoto(person, null);
    }
    private void actorPhoto(CinemaArtwork.Person person, String personId){
        String displayName = person.name() == null ? "" : person.name().trim();
        if (displayName.isEmpty()) return;
        String cleanName = OpenMetadata.cleanPersonName(displayName);
        if (cleanName.isEmpty()) cleanName = displayName;
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setGravity(Gravity.CENTER_HORIZONTAL);box.setClipChildren(false);box.setClipToPadding(false);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(this,115),-2);p.setMarginEnd(dp(this,14));p.topMargin=dp(this,14);cast.addView(box,p);
        FrameLayout avatarWrap=new FrameLayout(this);
        avatarWrap.setBackground(rounded(0xff292929,dp(this,50),0));
        avatarWrap.setClipToOutline(true);
        TextView fallback=text(this,28,true);
        fallback.setGravity(Gravity.CENTER);
        fallback.setTextColor(CinemaTokens.GOLD);
        fallback.setText(cleanName.substring(0,1).toUpperCase(Locale.ROOT));
        avatarWrap.addView(fallback,new FrameLayout.LayoutParams(-1,-1));
        ImageView photo=new ImageView(this);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatarWrap.addView(photo,new FrameLayout.LayoutParams(-1,-1));
        box.addView(avatarWrap,new LinearLayout.LayoutParams(dp(this,96),dp(this,96)));
        final String[] resolvedPhoto = new String[]{person.image()};
        if(person.image()!=null && !person.image().isBlank()){
            Picasso.get().load(person.image()).resize(dp(this,96),dp(this,96)).centerCrop().into(photo);
        } else {
            OpenMetadata.lookupPersonPhotoAsync(getApplicationContext(), cleanName, url -> {
                if (isDestroyed() || isFinishing() || url == null || url.isBlank()) return;
                resolvedPhoto[0] = url;
                Picasso.get().load(url).resize(dp(this,96),dp(this,96)).centerCrop().into(photo);
            });
        }
        TextView text=text(this,12,false);text.setText(person.role()!=null&&!person.role().isBlank()?cleanName+"\n"+person.role():cleanName);text.setMaxLines(3);text.setGravity(Gravity.CENTER);text.setPadding(0,dp(this,6),0,0);box.addView(text);box.setFocusable(true);box.setClickable(true);lockCastFocus(box);box.setContentDescription(cleanName);box.setOnFocusChangeListener((v,focused)->{avatarWrap.setForeground(focused?castRing():null);avatarWrap.animate().scaleX(focused?1.06f:1).scaleY(focused?1.06f:1).setDuration(CinemaTokens.FOCUS_MS).start();});
        final String actorClean = cleanName;
        box.setOnClickListener(v->CinemaActorActivity.open(this,actorClean,person.role(),resolvedPhoto[0],personId));
    }
    private void reloadVideoFromDb(){
        if(video==null||!video.isIndexed()||playButton==null)return;
        long id=video.getId();
        io.execute(()->{try(android.database.Cursor cursor=getContentResolver().query(com.archos.mediaprovider.video.VideoStore.Video.Media.EXTERNAL_CONTENT_URI,com.archos.mediacenter.video.browser.loader.VideoLoader.mProjection,"_id=?",new String[]{Long.toString(id)},null)){if(cursor!=null&&cursor.moveToFirst()){var mapper=new com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper();mapper.bindColumns(cursor);Video refreshed=(Video)mapper.bind(cursor);handler.post(()->{if(isDestroyed())return;video=refreshed;watched=video.isWatched()||CinemaPlaybackRouter.isCompletedBookmark(effectiveResume());applyPlayIcon();updateLabels();refreshInfo();});}}catch(Exception ignored){}});
    }
    @Override public void onStart() {
        super.onStart();
        androidx.core.content.ContextCompat.registerReceiver(this, collectionUpdates,
                new android.content.IntentFilter(CinemaLinkServer.ACTION_WATCH_SYNC_UPDATED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
    }
    @Override public void onStop() {
        unregisterReceiver(collectionUpdates);
        if (isFinishing()) CinemaWatchStore.syncTraktOnReturn(this);
        super.onStop();
    }
    @Override public void onResume(){super.onResume();if(video==null||playButton==null)return;if(resumedForTrakt)CinemaWatchStore.syncTraktOnReturn(this);resumedForTrakt=true;watched=video.isWatched()||CinemaPlaybackRouter.isCompletedBookmark(effectiveResume());applyPlayIcon();updateLabels();refreshInfo();reloadVideoFromDb();handler.postDelayed(()->{if(!isDestroyed())reloadVideoFromDb();},450);}
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);io.shutdownNow();if(backdrop!=null)Picasso.get().cancelRequest(backdrop);if(logo!=null)Picasso.get().cancelRequest(logo);super.onDestroy();}
}
