package com.archos.mediacenter.video.leanback.cinema;

import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import com.archos.mediacenter.video.ui.loading.SkeletonShimmerDrawable;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper;
import com.archos.mediacenter.video.browser.adapters.object.Video;
import com.archos.mediacenter.video.browser.adapters.object.Movie;
import com.archos.mediacenter.video.browser.adapters.object.Episode;
import com.archos.mediacenter.video.leanback.LeanbackActivity;
import com.archos.mediacenter.video.leanback.MainActivityLeanback;
import com.archos.mediacenter.video.leanback.details.VideoDetailsFragment;
import com.squareup.picasso.Picasso;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.*;

/** Poster collection backed by the same per-media watchlist as the details action. */
public class CinemaWatchlistActivity extends LeanbackActivity {
    public static final String KEY="cinema_watchlist";
    public static final String EXTRA_WATCHED="cinema_watched_mode";
    public static final String EXTRA_FAVORITES = "cinema_favorites_mode";
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final ExecutorService artIo=Executors.newSingleThreadExecutor();
    private java.util.concurrent.Future<?> artworkTask;
    private Runnable pendingArt;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final List<Video> videos=new ArrayList<>();
    private final Map<String,Uri> posters=new HashMap<>();
    private final Map<String,CinemaArtwork.Art> artwork=new HashMap<>();
    private FrameLayout root;private ImageView backdrop;private RecyclerView grid;private TextView count,status,retry,syncBtn;
    private TextView traktStatus, syncTime, disconnect;
    private boolean favoritesMode, manualSync;
    private final Map<String, String> displayTitles = new HashMap<>();
    private final Map<String, Integer> posterStates = new HashMap<>();
    private Posters adapter;private boolean loading=true;private int generation,columns,posterWidth,posterHeight;
    private record WatchedSeason(long showId,int number) {}
    private final java.util.Map<String,WatchedSeason> watchedSeasons=new java.util.HashMap<>();
    private final java.util.Map<String,CinemaWatchStore.TraktItem> traktEntries=new java.util.HashMap<>();
    private final android.content.BroadcastReceiver syncReceiver=new android.content.BroadcastReceiver(){
        @Override public void onReceive(android.content.Context ctx,Intent intent){
            if (isDestroyed()) return;
            renderTraktStatus();
            if (CinemaLinkServer.ACTION_WATCH_SYNC_UPDATED.equals(intent.getAction())) load();
        }
    };
    private String selectedPath;private int selectedPosition;private int savedFirstVisible=-1,savedTopOffset;private boolean layoutCheck,watchedMode;
    public static boolean contains(android.content.Context context, Video video) {
        if (context == null || video == null) return false;
        var media = CinemaCollections.from(context, video).work();
        if (CinemaCollections.contains(context, CinemaCollections.WATCHLIST, media)) return true;
        var prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String path = video.getFilePath();
        return path != null && prefs.getStringSet(KEY, Set.of()).contains(path)
                && !prefs.getStringSet("cinema_trakt_watchlist_paths", Set.of()).contains(path)
                && !CinemaCollections.removed(context, CinemaCollections.WATCHLIST, media);
    }

    public static boolean toggle(android.content.Context context, Video video) {
        boolean add = !contains(context, video);
        CinemaCollections.removeLegacyPath(context, video);
        CinemaCollections.set(context, CinemaCollections.WATCHLIST, CinemaCollections.from(context, video), add);
        return add;
    }

    static void toggleEpisodes(android.content.Context context, List<Episode> episodes) {
        if (episodes.isEmpty()) return;
        Episode representative = episodes.get(0);
        boolean add = !contains(context, representative);
        for (Episode episode : episodes) CinemaCollections.removeLegacyPath(context, episode);
        CinemaCollections.set(context, CinemaCollections.WATCHLIST, CinemaCollections.from(context, representative), add);
    }


    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null){
            selectedPath=state.getString("selected_path");
            selectedPosition=state.getInt("selected_pos",0);
            savedFirstVisible=state.getInt("saved_first",-1);
            savedTopOffset=state.getInt("saved_offset",0);
        }
        var changes = new android.content.IntentFilter(CinemaLinkServer.ACTION_WATCH_SYNC_UPDATED);
        changes.addAction(CinemaWatchStore.ACTION_TRAKT_STATUS);
        androidx.core.content.ContextCompat.registerReceiver(this, syncReceiver, changes,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        layoutCheck=com.archos.mediacenter.video.BuildConfig.DEBUG&&getIntent().getBooleanExtra("layout_check",false);
        watchedMode=getIntent().getBooleanExtra(EXTRA_WATCHED,false);
        favoritesMode = getIntent().getBooleanExtra(EXTRA_FAVORITES, false);
        boolean rtl=arabic(this);
        root=new FrameLayout(this);root.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);root.setBackgroundColor(CinemaTokens.CANVAS);root.setFocusableInTouchMode(true);setContentView(root);root.requestFocus();
        backdrop=new ImageView(this);backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);root.addView(backdrop,new FrameLayout.LayoutParams(-1,-1));
        View shade=new View(this);shade.setBackground(new GradientDrawable(rtl?GradientDrawable.Orientation.RIGHT_LEFT:GradientDrawable.Orientation.LEFT_RIGHT,new int[]{CinemaTokens.CANVAS,0xdd171717,0xbb171717}));root.addView(shade,new FrameLayout.LayoutParams(-1,-1));
        View bottom=new View(this);bottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x00171717,CinemaTokens.CANVAS}));root.addView(bottom,new FrameLayout.LayoutParams(-1,-1));
        TextView heading=text(this,CinemaTokens.PAGE_TITLE,true);heading.setGravity(rtl?Gravity.RIGHT:Gravity.LEFT);heading.setText(layoutCheck?"Watchlist · layout check":favoritesMode?label(this,"المفضلة","Favorites"):watchedMode?label(this,"تمت المشاهدة","Watched"):label(this,"قائمة المشاهدة","Watchlist"));
        FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|(rtl?Gravity.RIGHT:Gravity.LEFT));
        if(rtl)hp.rightMargin=dp(this,CinemaTokens.GUTTER);else hp.leftMargin=dp(this,CinemaTokens.GUTTER);
        hp.topMargin=dp(this,CinemaTokens.SAFE);root.addView(heading,hp);
        LinearLayout headerRight=new LinearLayout(this);headerRight.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);headerRight.setOrientation(LinearLayout.HORIZONTAL);headerRight.setGravity(Gravity.CENTER_VERTICAL);
        headerRight.setBackground(rounded(0xE6171717, dp(this, 12), 0x70E5A93B));
        headerRight.setPaddingRelative(dp(this, 12), dp(this, 6), dp(this, 10), dp(this, 6));
        LinearLayout statusBarLayout = new LinearLayout(this);
        statusBarLayout.setOrientation(LinearLayout.VERTICAL);
        traktStatus = text(this, CinemaTokens.LABEL, true);
        traktStatus.setSingleLine(true);
        traktStatus.setEllipsize(TextUtils.TruncateAt.END);
        traktStatus.setMaxWidth(dp(this, 310));
        statusBarLayout.addView(traktStatus);
        syncTime = text(this, CinemaTokens.CAPTION, false);
        syncTime.setTextColor(CinemaTokens.SECONDARY);
        statusBarLayout.addView(syncTime);
        headerRight.addView(statusBarLayout);
        count = text(this, CinemaTokens.LABEL, false);
        count.setTextColor(CinemaTokens.SECONDARY);
        FrameLayout.LayoutParams countParams = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        countParams.setMarginStart(dp(this, CinemaTokens.GUTTER));
        countParams.topMargin = dp(this, CinemaTokens.SAFE + 44);
        root.addView(count, countParams);
        syncBtn=text(this,CinemaTokens.LABEL,true);
        syncBtn.setGravity(Gravity.CENTER);syncBtn.setPadding(dp(this,14),0,dp(this,14),0);
        focusable(syncBtn);CinemaUi.icon(syncBtn,com.archos.mediacenter.video.R.drawable.ic_menu_refresh);syncBtn.setCompoundDrawablePadding(dp(this,8));
        syncBtn.setOnClickListener(v->refreshFromTraktAndReload());
        syncBtn.setOnKeyListener((v,key,event)->{if(event.getAction()==KeyEvent.ACTION_DOWN&&key==KeyEvent.KEYCODE_DPAD_DOWN&&!videos.isEmpty()){focus(0,2);return true;}return false;});
        headerRight.addView(syncBtn,new LinearLayout.LayoutParams(-2,-2));
        disconnect = text(this, CinemaTokens.LABEL, true);
        disconnect.setText(label(this, "فصل الحساب", "Disconnect"));
        disconnect.setGravity(Gravity.CENTER);
        disconnect.setPaddingRelative(dp(this, 10), 0, dp(this, 10), 0);
        focusable(disconnect);
        disconnect.setOnClickListener(v -> CinemaUi.dialog(this).setTitle(label(this, "فصل حساب Trakt", "Disconnect Trakt"))
                .setMessage(label(this, "هل تريد إزالة جلسة Trakt المحفوظة على هذا التلفاز؟", "Remove the saved Trakt session from this TV?"))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(label(this, "فصل", "Disconnect"), (d, which) -> io.execute(() ->
                        CinemaLinkServer.disconnectTraktAccount(getApplicationContext()))).show());
        headerRight.addView(disconnect, new LinearLayout.LayoutParams(-2,-2));
        renderTraktStatus();
        FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|(rtl?Gravity.LEFT:Gravity.RIGHT));
        if(rtl)cp.leftMargin=dp(this,48);else cp.rightMargin=dp(this,48);
        cp.topMargin=dp(this,24);root.addView(headerRight,cp);
        int available=getResources().getDisplayMetrics().widthPixels-dp(this,2*CinemaTokens.GUTTER);
        columns=Math.max(1,available/dp(this,136));posterWidth=(available-dp(this,16)*(columns-1))/columns;posterHeight=posterWidth*3/2;
        grid=new RecyclerView(this);grid.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);grid.setLayoutManager(new GridLayoutManager(this,columns));grid.setItemAnimator(null);grid.setClipChildren(false);grid.setClipToPadding(false);grid.setPadding(dp(this,8),dp(this,8),dp(this,8),dp(this,CinemaTokens.SAFE));
        grid.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);grid.setFocusable(false);
        FrameLayout.LayoutParams gp=new FrameLayout.LayoutParams(-1,-1);gp.leftMargin=dp(this,CinemaTokens.GUTTER-8);gp.rightMargin=dp(this,CinemaTokens.GUTTER-8);gp.topMargin=dp(this,108);root.addView(grid,gp);
        grid.addItemDecoration(new RecyclerView.ItemDecoration(){@Override public void getItemOffsets(android.graphics.Rect out,View view,RecyclerView parent,RecyclerView.State state){int p=parent.getChildAdapterPosition(view);int column=Math.max(0,p)%columns,gap=dp(CinemaWatchlistActivity.this,16);out.left=column*gap/columns;out.right=gap-(column+1)*gap/columns;out.bottom=dp(CinemaWatchlistActivity.this,24);}});
        adapter=new Posters();grid.setAdapter(adapter);
        LinearLayout message=new LinearLayout(this);message.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);message.setGravity(rtl?Gravity.RIGHT:Gravity.LEFT);message.setOrientation(LinearLayout.VERTICAL);message.setPaddingRelative(dp(this,CinemaTokens.GUTTER),dp(this,112),dp(this,48),0);root.addView(message,new FrameLayout.LayoutParams(-1,-2));
        status=text(this,CinemaTokens.BODY,false);status.setGravity(rtl?Gravity.RIGHT:Gravity.LEFT);status.setTextColor(CinemaTokens.SECONDARY);message.addView(status,new LinearLayout.LayoutParams(-1,-2));
        retry=text(this,CinemaTokens.LABEL,true);retry.setText(com.archos.mediacenter.video.R.string.cinema_watchlist_retry);retry.setGravity(Gravity.CENTER);focusable(retry);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(dp(this,160),dp(this,CinemaTokens.CONTROL_HEIGHT));rp.gravity=rtl?Gravity.RIGHT:Gravity.LEFT;rp.topMargin=dp(this,16);message.addView(retry,rp);retry.setVisibility(View.GONE);retry.setOnClickListener(v->load());
        CinemaNavigation.attach(this,root);
    }
    @Override public void onResume(){
        super.onResume();
        load();
        renderTraktStatus();
        CinemaWatchStore.syncWithTraktAsync(getApplicationContext());
    }
    private void load(){
        var settings = PreferenceManager.getDefaultSharedPreferences(this);
        int token=++generation;Set<String> saved = new HashSet<>(
                favoritesMode ? Set.of() : settings.getStringSet(KEY,Set.of()));
        saved.removeAll(settings.getStringSet("cinema_trakt_watchlist_paths", Set.of()));
        boolean hasTraktConnected=com.meedx.providers.TraktSyncClient.isConnected(getApplicationContext());
        loading=videos.isEmpty()&&(favoritesMode||watchedMode||hasTraktConnected||!saved.isEmpty()||layoutCheck);status.setText("");retry.setVisibility(View.GONE);adapter.notifyDataSetChanged();
        io.execute(()->{try{
            ArrayList<Video> loaded = new ArrayList<>();
            Map<String, WatchedSeason> grouped = new HashMap<>();
            Map<String, CinemaWatchStore.TraktItem> nextTrakt = new HashMap<>();
            Map<String, String> names = new HashMap<>();
            Map<String, CinemaCollections.Media> identities = new LinkedHashMap<>();
            Map<String, Integer> badges = new HashMap<>();
            String list = listType();
            var snapshot = CinemaCollections.snapshot(this);
            if (watchedMode || !saved.isEmpty() || layoutCheck) {
                String selection = watchedMode ? "("
                        + com.archos.mediaprovider.video.VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN + "=1 OR "
                        + com.archos.mediaprovider.video.VideoStore.Video.VideoColumns.BOOKMARK + "="
                        + CinemaPlaybackRouter.BOOKMARK_COMPLETED + ") AND "
                        + com.archos.mediaprovider.video.VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER + "=0"
                        : "_data IN (" + String.join(",", Collections.nCopies(saved.size(), "?")) + ")";
                String order = watchedMode
                        ? com.archos.mediaprovider.video.VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED + " DESC, _id DESC"
                        : "_id DESC";
                try (Cursor cursor = getContentResolver().query(
                        com.archos.mediaprovider.video.VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
                        com.archos.mediacenter.video.browser.loader.VideoLoader.mProjection,
                        layoutCheck ? null : selection, watchedMode || layoutCheck ? null : saved.toArray(new String[0]), order)) {
                    if (cursor == null) throw new IllegalStateException();
                    VideoCursorMapper mapper = new VideoCursorMapper();
                    mapper.bindColumns(cursor);
                    int showColumn = cursor.getColumnIndex(com.archos.mediaprovider.video.VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID);
                    while (cursor.moveToNext() && (!layoutCheck || loaded.size() < 18)) {
                        Video video = (Video) mapper.bind(cursor);
                        var media = CinemaCollections.from(this, video).work();
                        if (media.key().isBlank() || findMatch(identities, media) != null
                                || (!watchedMode && !layoutCheck && CinemaCollections.removed(this, list, media))) continue;
                        String path = video.getFilePath();
                        if (path == null || path.isBlank()) continue;
                        if (watchedMode && showColumn >= 0 && video instanceof Episode episode && cursor.getLong(showColumn) > 0) {
                            grouped.put(path, new WatchedSeason(cursor.getLong(showColumn), episode.getSeasonNumber()));
                        }
                        identities.put(path, media);
                        names.put(path, media.title());
                        badges.put(path, badgeState(snapshot, media, video));
                        loaded.add(video);
                    }
                }
            }
            if (!layoutCheck) {
                for (var item : CinemaCollections.rows(this, list)) {
                    var identity = CinemaCollections.from(item);
                    var work = identity.work();
                    if (work.key().isBlank() || work.title().isBlank()) continue;
                    String match = findMatch(identities, work);
                    if (match != null) {
                        var current = identities.get(match);
                        var combined = CinemaCollections.combine(work, current);
                        if (current.trakt() <= 0 || !current.hasId()) {
                            names.put(match, work.title());
                            identities.put(match, combined);
                            badges.put(match, (watchedMode || snapshot.watched(work) ? 1 : badges.getOrDefault(match, 0) & 1)
                                    | (favoritesMode || snapshot.favorite(work) ? 2 : 0));
                        }
                        List<String> duplicatePaths = new ArrayList<>();
                        for (var entry : identities.entrySet()) {
                            if (!match.equals(entry.getKey()) && CinemaCollections.same(combined, entry.getValue())) {
                                duplicatePaths.add(entry.getKey());
                            }
                        }
                        for (String duplicate : duplicatePaths) {
                            identities.remove(duplicate);
                            nextTrakt.remove(duplicate);
                            grouped.remove(duplicate);
                        }
                        if (!duplicatePaths.isEmpty()) loaded.removeIf(video -> duplicatePaths.contains(video.getFilePath()));
                        continue;
                    }
                    Video local = CinemaCollections.findLocal(this, identity);
                    if (local != null && local.getFilePath() != null && identities.containsKey(local.getFilePath())) continue;
                    String path;
                    Video video;
                    if (local != null && local.getFilePath() != null && !local.getFilePath().isBlank()) {
                        video = local;
                        path = video.getFilePath();
                    } else {
                        path = "trakt://" + work.key();
                        nextTrakt.put(path, item);
                        video = virtualVideo(item, work, path);
                    }
                    identities.put(path, work);
                    names.put(path, work.title());
                    badges.put(path, badgeState(snapshot, work, local));
                    loaded.add(video);
                }
            }

            handler.post(()->{if(isDestroyed()||token!=generation)return;loading=false;watchedSeasons.clear();watchedSeasons.putAll(grouped);traktEntries.clear();traktEntries.putAll(nextTrakt);displayTitles.clear();displayTitles.putAll(names);posterStates.clear();posterStates.putAll(badges);videos.clear();videos.addAll(loaded);adapter.notifyDataSetChanged();count.setText(digits(videos.size()+(arabic(this)?(videos.size()==1?" عنصر":" عناصر"):(videos.size()==1?" item":" items"))));
                if(videos.isEmpty()){backdrop.setImageDrawable(null);status.setText(watchedMode?label(this,"لا توجد عناوين تمت مشاهدتها بعد.","No watched titles yet."):label(this,"لم تضف عناصر بعد. أضفها من صفحة التفاصيل.","No items yet. Add them from a video's details."));retry.setText(label(this,"فتح المكتبة","Browse library"));retry.setVisibility(View.VISIBLE);retry.setOnClickListener(v->startActivity(new Intent(this,MainActivityLeanback.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)));retry.requestFocus();}
                else {
                    for(Video v : videos){
                        if(v.getFilePath()!=null && v.getFilePath().startsWith("trakt://")) prefetchTraktArt(v);
                    }
                    int chosen=-1;
                    for(int n=0;n<videos.size();n++)if(videos.get(n).getFilePath().equals(selectedPath)){chosen=n;break;}
                    if(chosen<0)chosen=Math.max(0,Math.min(selectedPosition,videos.size()-1));
                    selectedPosition=chosen;
                    if(savedFirstVisible>=0&&savedFirstVisible<videos.size()&&grid.getLayoutManager() instanceof GridLayoutManager lm){
                        lm.scrollToPositionWithOffset(savedFirstVisible,savedTopOffset);
                    }
                    focus(chosen,3);
                }
            });
        }catch(Exception failure){handler.post(()->{if(isDestroyed()||token!=generation)return;loading=false;videos.clear();count.setText("");adapter.notifyDataSetChanged();status.setText(watchedMode?label(this,"تعذر قراءة قائمة الأفلام المشاهدة","Could not read watched movies"):label(this,"تعذر قراءة قائمة المشاهدة","Could not read the watchlist"));retry.setText(label(this,"إعادة المحاولة","Retry"));retry.setVisibility(View.VISIBLE);retry.setOnClickListener(v->load());retry.requestFocus();});}});
    }
    private void captureGridState(Video video){
        if(video!=null){
            selectedPath=video.getFilePath();
            for(int i=0;i<videos.size();i++)if(videos.get(i).getFilePath().equals(selectedPath)){selectedPosition=i;break;}
        }
        if(grid!=null&&grid.getLayoutManager() instanceof GridLayoutManager lm){
            int first=lm.findFirstVisibleItemPosition();
            if(first!=RecyclerView.NO_POSITION){
                savedFirstVisible=first;
                View firstView=lm.findViewByPosition(first);
                savedTopOffset=firstView!=null?(firstView.getTop()-grid.getPaddingTop()):0;
            }
        }
    }
    @Override public void onPause(){captureGridState(null);super.onPause();}
    private void focus(int position,int attempts){
        if(grid.findViewHolderForAdapterPosition(position)==null)grid.scrollToPosition(position);
        grid.post(()->{if(isDestroyed())return;var holder=grid.findViewHolderForAdapterPosition(position);if(holder!=null)holder.itemView.requestFocus();else if(attempts>0){grid.scrollToPosition(position);focus(position,attempts-1);}});
    }
    private GradientDrawable focusRing(){return posterFocusRing(this,3);}

    private String listType() {
        return favoritesMode ? CinemaCollections.FAVORITES : watchedMode ? CinemaCollections.WATCHED : CinemaCollections.WATCHLIST;
    }

    private static String findMatch(Map<String, CinemaCollections.Media> identities, CinemaCollections.Media media) {
        for (var entry : identities.entrySet()) if (CinemaCollections.same(entry.getValue(), media)) return entry.getKey();
        return null;
    }

    private int badgeState(CinemaCollections.Snapshot snapshot, CinemaCollections.Media media, Video video) {
        boolean seen = watchedMode || snapshot.watched(media) || (video != null && (video.isWatched()
                || CinemaPlaybackRouter.isCompletedBookmark(CinemaMediaTime.knownResume(video.getId(),
                video.getFilePath(), video.getResumeMs()))));
        return (seen ? 1 : 0) | (favoritesMode || snapshot.favorite(media) ? 2 : 0);
    }

    private Video virtualVideo(CinemaWatchStore.TraktItem item, CinemaCollections.Media work, String path) {
        long id = 920_000_000L + Integer.toUnsignedLong(work.key().hashCode());
        if (work.show()) {
            return new Episode(id, id, Math.max(1, item.season()), Math.max(1, item.episode()), work.title(),
                    0L, 0f, "", "", work.title(), path, null, null, 0, 0, 0, 0, watchedMode, true,
                    false, false, work.tmdb(), item.updatedAt() / 1000L, 0, 0, "", "", "", "", 0, 1, 0L);
        }
        return new Movie(id, path, work.title(), work.tmdb(), "", work.year(), 0f, "", null, 0, 0,
                0, 0, watchedMode, true, false, false, work.tmdb(), item.updatedAt() / 1000L,
                0, 0, "", "", "", "", 0, 1, 0L, 0L);
    }


    private String displayName(Video video) {
        return displayTitles.getOrDefault(video.getFilePath(), video.getName());
    }

    private void open(Video video){
        captureGridState(video);
        CinemaWatchStore.TraktItem ti = traktEntries.get(video.getFilePath());
        if(ti!=null){
            openTraktItemMenu(video, ti);
            return;
        }
        var season=watchedSeasons.get(video.getFilePath());
        if(season!=null&&video instanceof Episode episode){
            var show=new com.archos.mediacenter.video.browser.adapters.object.Tvshow(season.showId(),episode.getShowName(),
                    episode.getPosterUri(),0,0,0,episode.getFilePath());
            startActivity(new Intent(this,CinemaSeriesActivity.class)
                    .putExtra(com.archos.mediacenter.video.leanback.tvshow.TvshowFragment.EXTRA_TVSHOW,show)
                    .putExtra("open_season",season.number()));
            return;
        }
        if(video instanceof Episode || CinemaHomeFragment.isSeriesOrEpisodeFile(video,video.getFilePath())){
            String showTitle=video instanceof Episode ep?ep.getShowName():CinemaPosters.query(video,true).title();
            var show=new com.archos.mediacenter.video.browser.adapters.object.Tvshow(0L,showTitle,
                    video.getPosterUri(),1,0,0,video.getFilePath());
            startActivity(new Intent(this,CinemaSeriesActivity.class)
                    .putExtra(com.archos.mediacenter.video.leanback.tvshow.TvshowFragment.EXTRA_TVSHOW,show));
            return;
        }
        startActivity(new Intent(this,CinemaDetailsActivity.class).putExtra(VideoDetailsFragment.EXTRA_VIDEO,video));}
    private void openTraktItemMenu(Video video, CinemaWatchStore.TraktItem ti){
        boolean isSeries = "show".equals(ti.mediaType()) || "episode".equals(ti.mediaType()) || ti.season()>0;
        java.util.List<CinemaContextDialog.Option> opts = new java.util.ArrayList<>();
        if(com.meedx.providers.StremioAddons.hasEnabled(this) && ti.imdbId()!=null && ti.imdbId().matches("tt[0-9]+")){
            opts.add(new CinemaContextDialog.Option(
                    com.archos.mediacenter.video.R.drawable.cinema_addons,
                    label(this,"تشغيل عبر الإضافات (Nuvio / Stremio)","Stream via Add-ons"),
                    label(this,"جلب مصادر البث المباشر للعمل","Browse streams from installed add-ons"),
                    () -> {
                        var meta = new com.meedx.providers.OpenMetadata.Item(ti.title(), ti.year()>0?String.valueOf(ti.year()):"",
                                "", "", "", ti.imdbId(), null, null, "");
                        CinemaAddonPicker.show(this, io, handler, video, meta, Math.max(1,ti.season()), Math.max(1,ti.episode()));
                    }));
        }
        opts.add(new CinemaContextDialog.Option(
                com.archos.mediacenter.video.R.drawable.cinema_ic_trakt,
                watchedMode ? label(this,"إزالة من تمت المشاهدة في Trakt","Mark as Unwatched on Trakt")
                        : favoritesMode ? label(this, "إزالة من المفضلة", "Remove from Favorites")
                        : label(this,"إزالة من قائمة المشاهدة","Remove from Watchlist"),
                null,
                () -> {
                    if (!watchedMode) {
                        CinemaCollections.set(this, listType(), CinemaCollections.from(ti), false);
                        return;
                    }
                    android.widget.Toast.makeText(this, label(this,"جاري التحديث في Trakt...","Updating Trakt..."), android.widget.Toast.LENGTH_SHORT).show();
                    io.execute(()->{
                        com.meedx.providers.TraktSyncClient.syncHistoryItem(getApplicationContext(), isSeries,
                                ti.imdbId(), ti.tmdbId(), ti.traktId(), 0, 0, false);
                        try { CinemaWatchStore.syncWithTrakt(getApplicationContext()); } catch (Exception ignored) {}
                        handler.post(()->{ if(!isDestroyed()) load(); });
                    });
                }));
        CinemaContextDialog.show(this, com.archos.mediacenter.video.R.drawable.cinema_ic_trakt,
                ti.title(), label(this, "خيارات العنصر", "Media Options"), opts);
    }
    private void actions(Video video){
        CinemaWatchStore.TraktItem ti = traktEntries.get(video.getFilePath());
        if(ti!=null){
            openTraktItemMenu(video, ti);
            return;
        }
        if(layoutCheck){
            CinemaContextDialog.show(this, com.archos.mediacenter.video.R.drawable.cinema_play_movie,
                    video.getName(), null,
                    java.util.List.of(new CinemaContextDialog.Option(
                            com.archos.mediacenter.video.R.drawable.cinema_play_movie,
                            getString(com.archos.mediacenter.video.R.string.cinema_open_details),
                            () -> open(video))));
            return;
        }
        if (favoritesMode) {
            CinemaContextDialog.show(this, com.archos.mediacenter.video.R.drawable.cinema_heart, displayName(video),
                    label(this, "خيارات المفضلة", "Favorite Options"), List.of(
                            new CinemaContextDialog.Option(com.archos.mediacenter.video.R.drawable.cinema_play_movie,
                                    getString(com.archos.mediacenter.video.R.string.cinema_open_details), () -> open(video)),
                            new CinemaContextDialog.Option(com.archos.mediacenter.video.R.drawable.cinema_heart,
                                    label(this, "إزالة من المفضلة", "Remove from Favorites"),
                                    () -> CinemaCollections.set(this, listType(), CinemaCollections.from(this, video), false))));
            return;
        }
        var season=watchedSeasons.get(video.getFilePath());
        if(season!=null){
            String removeLabel=label(this,"إزالة الموسم من تمت المشاهدة","Mark Season as Unwatched");
            CinemaContextDialog.show(this, com.archos.mediacenter.video.R.drawable.cinema_play_movie,
                    displayName(video), label(this, "خيارات الموسم", "Season Options"),
                    java.util.List.of(
                            new CinemaContextDialog.Option(
                                    com.archos.mediacenter.video.R.drawable.cinema_play_movie,
                                    getString(com.archos.mediacenter.video.R.string.cinema_open_details),
                                    () -> open(video)),
                            new CinemaContextDialog.Option(
                                    com.archos.mediacenter.video.R.drawable.cinema_restart,
                                    removeLabel,
                                    () -> io.execute(()->{
                                        com.archos.mediacenter.video.utils.DbUtils.markAsNotRead(getApplicationContext(),
                                                new com.archos.mediacenter.video.browser.adapters.object.Season(season.showId(),video.getName(),
                                                        video.getPosterUri(),season.number(),0,0));
                                        handler.post(this::load);
                                    }))));
            return;
        }
        CinemaMediaMoreDialog.with(this)
                .video(video)
                .displayTitle(displayName(video).replace('\n', ' '))
                .onOpenDetails(() -> open(video))
                .onPlayResume(() -> CinemaPlaybackRouter.playVideo(this, video, false,
                        CinemaMediaTime.knownResume(video.getId(), video.getFilePath(), video.getResumeMs())))
                .onStateChanged(this::load)
                .show();
    }
    private void prefetchTraktArt(Video video){
        String path = video.getFilePath();
        CinemaWatchStore.TraktItem ti = traktEntries.get(path);
        if(ti==null || artwork.containsKey(path)) return;
        artIo.submit(()->{
            try{
                boolean isShow = "show".equals(ti.mediaType()) || "episode".equals(ti.mediaType()) || ti.season()>0;
                CinemaArtwork.Art fetched = null;
                if(ti.tmdbId()>0){
                    fetched = CinemaArtwork.load(getApplicationContext(), ti.tmdbId(), isShow, MetadataLanguage.resolve(this));
                }
                if(fetched==null || fetched.poster()==null){
                    var meta = com.meedx.providers.OpenMetadata.lookup(getApplicationContext(),
                            new com.meedx.providers.OpenMetadata.Query(ti.title(), ti.year(), isShow),
                            ti.imdbId(), "", Math.max(0,ti.season()), Math.max(0,ti.episode()),
                            MetadataLanguage.resolve(this));
                    if(meta!=null && ((meta.poster()!=null && !meta.poster().isBlank()) || (meta.backdrop()!=null && !meta.backdrop().isBlank()))){
                        fetched = new CinemaArtwork.Art(
                                meta.logo(),
                                meta.poster(),
                                meta.backdrop(),
                                meta.plot() == null ? "" : meta.plot(),
                                meta.genres() == null ? "" : meta.genres(),
                                java.util.List.of(),
                                null,
                                0.0,
                                0,
                                ti.title(),
                                null,
                                ti.year(),
                                0,
                                null,
                                ti.imdbId());
                    }
                }
                CinemaArtwork.Art finalArt = fetched;
                if(finalArt==null) return;
                handler.post(()->{
                    if(isDestroyed()) return;
                    artwork.put(path, finalArt);
                    if(finalArt.poster()!=null && !finalArt.poster().isBlank()){
                        posters.put(path, Uri.parse(finalArt.poster()));
                        for(int i=0;i<videos.size();i++)if(videos.get(i).getFilePath().equals(path))adapter.notifyItemChanged(i,"artwork");
                    }
                    if(path.equals(selectedPath) && finalArt.backdrop()!=null && !finalArt.backdrop().isBlank()){
                        Picasso.get().load(finalArt.backdrop()).resize(1280,720).centerCrop().into(backdrop);
                    }
                });
            }catch(Exception ignored){}
        });
    }
    private void select(Video video){
        selectedPath=video.getFilePath();var art=artwork.get(selectedPath);Uri image=art!=null&&art.backdrop()!=null?Uri.parse(art.backdrop()):null;
        Picasso.get().cancelRequest(backdrop);if(image!=null)Picasso.get().load(image).resize(1280,720).centerCrop().into(backdrop);else backdrop.setImageDrawable(null);
        if(pendingArt!=null)handler.removeCallbacks(pendingArt);
        if(art!=null)return;
        if(traktEntries.containsKey(selectedPath)){prefetchTraktArt(video);return;}
        if(artworkTask!=null)artworkTask.cancel(true);
        String path=selectedPath;pendingArt=()->{if(isDestroyed()||!path.equals(selectedPath))return;artworkTask=artIo.submit(()->{try{CinemaArtwork.Art fetched;
            if(video instanceof Movie film)fetched=CinemaArtwork.load(getApplicationContext(),film.getOnlineId(),false,MetadataLanguage.resolve(this));
            else if(video instanceof Episode){var tags=video.getFullScraperTags(getApplicationContext());if(!(tags instanceof com.archos.mediascraper.EpisodeTags ep))return;var show=com.archos.mediascraper.TagsFactory.buildShowTags(getApplicationContext(),ep.getShowId());if(show==null)return;fetched=CinemaArtwork.load(getApplicationContext(),show.getOnlineId(),true,MetadataLanguage.resolve(this));}
            else return;handler.post(()->{if(isDestroyed()||fetched==null)return;artwork.put(path,fetched);if(fetched.poster()!=null){posters.put(path,Uri.parse(fetched.poster()));for(int i=0;i<videos.size();i++)if(videos.get(i).getFilePath().equals(path))adapter.notifyItemChanged(i,"artwork");}if(path.equals(selectedPath)&&fetched.backdrop()!=null)Picasso.get().load(fetched.backdrop()).resize(1280,720).centerCrop().into(backdrop);});}catch(Exception ignored){/* Cached library poster remains usable offline. */}});};handler.postDelayed(pendingArt,CinemaTokens.FOCUS_MS);
    }
    private final class Card extends RecyclerView.ViewHolder {
        final View skeleton;
        final FrameLayout poster;final ImageView image;final TextView title;final View progress;
        final CinemaCollections.Badges badges;
        final TextView episodeBadge;
        Card(LinearLayout body,FrameLayout poster,ImageView image,TextView title,View progress){
            super(body);this.poster=poster;this.image=image;this.title=title;this.progress=progress;
            skeleton = SkeletonShimmerDrawable.card(body.getContext());
            poster.addView(skeleton, new FrameLayout.LayoutParams(-1, -1));
            badges = CinemaCollections.attachBadges(body.getContext(), poster);
            episodeBadge = CinemaCollections.attachPosterLabel(body.getContext(), poster, "");
            episodeBadge.setVisibility(View.GONE);
        }
    }
    private final class Posters extends RecyclerView.Adapter<Card>{
        Posters(){setHasStableIds(true);}
        @Override public long getItemId(int p){return loading?Long.MIN_VALUE+p:videos.get(p).getId();}
        @Override public int getItemCount(){return loading?columns:videos.size();}
        @Override public Card onCreateViewHolder(ViewGroup parent,int type){
            LinearLayout body=new LinearLayout(CinemaWatchlistActivity.this);body.setOrientation(LinearLayout.VERTICAL);body.setClipChildren(false);body.setClipToPadding(false);focusable(body);body.setBackgroundColor(Color.TRANSPARENT);body.setLayoutParams(new RecyclerView.LayoutParams(-1,-2));
            FrameLayout poster=new FrameLayout(CinemaWatchlistActivity.this);poster.setBackground(rounded(CinemaTokens.PLAYER_PANEL,dp(CinemaWatchlistActivity.this,CinemaTokens.POSTER_RADIUS),0));poster.setClipToOutline(true);body.addView(poster,new LinearLayout.LayoutParams(-1,posterHeight));
            ImageView image=new ImageView(CinemaWatchlistActivity.this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);poster.addView(image,new FrameLayout.LayoutParams(-1,-1));
            View progress=new View(CinemaWatchlistActivity.this);progress.setBackgroundColor(CinemaTokens.GOLD);poster.addView(progress,new FrameLayout.LayoutParams(0,dp(CinemaWatchlistActivity.this,3),Gravity.BOTTOM));
            TextView title=text(CinemaWatchlistActivity.this,CinemaTokens.LABEL,false);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);title.setGravity(Gravity.START|Gravity.TOP);title.setPadding(0,dp(CinemaWatchlistActivity.this,8),0,0);body.addView(title,new LinearLayout.LayoutParams(-1,Math.max(dp(CinemaWatchlistActivity.this,48),title.getLineHeight()*2+dp(CinemaWatchlistActivity.this,12))));
            return new Card(body,poster,image,title,progress);
        }
        @Override public void onBindViewHolder(Card h,int p){
            Picasso.get().cancelRequest(h.image);h.image.setImageDrawable(null);h.itemView.animate().cancel();h.itemView.setScaleX(1);h.itemView.setScaleY(1);h.poster.setForeground(null);
            h.skeleton.setVisibility(loading ? View.VISIBLE : View.GONE);
            h.itemView.setFocusable(!loading);h.itemView.setClickable(!loading);h.title.setTextColor(h.itemView.hasFocus()?CinemaTokens.FOCUS:CinemaTokens.TEXT);h.title.setText(loading?"":displayName(videos.get(p)));h.progress.getLayoutParams().width=0;
            h.episodeBadge.setVisibility(View.GONE);
            if(loading){h.badges.bind(false, false);h.itemView.setContentDescription(h.itemView.getContext().getString(com.archos.mediacenter.video.R.string.cinema_watchlist_loading));return;}
            Video video=videos.get(p);h.itemView.setContentDescription(displayName(video));
            int state = posterStates.getOrDefault(video.getFilePath(), 0);
            h.badges.bind((state & 1) != 0, (state & 2) != 0);
            if (watchedMode && video instanceof Episode episode) {
                var remote = traktEntries.get(video.getFilePath());
                int season = remote == null ? episode.getSeasonNumber() : remote.season();
                int number = remote == null ? episode.getEpisodeNumber() : remote.episode();
                if (number > 0) {
                    h.episodeBadge.setText(String.format(Locale.US,
                            label(CinemaWatchlistActivity.this, "م %1$d · ح %2$d", "S%1$d · E%2$d"), season, number));
                    h.episodeBadge.setVisibility(View.VISIBLE);
                }
            }
            Uri cachedPoster=CinemaArtwork.getCachedPoster(CinemaWatchlistActivity.this,"v:"+video.getId(),video.getPosterUri());
            Uri poster=posters.getOrDefault(video.getFilePath(),cachedPoster);
            if(poster!=null)Picasso.get().load(poster).resize(posterWidth,posterHeight).centerCrop().into(h.image);
            long duration=CinemaMediaTime.known(video.getId(),video.getFilePath(),video.getDurationMs()),resume=CinemaMediaTime.knownResume(video.getId(),video.getFilePath(),video.getResumeMs());if(duration>0&&resume>0)h.progress.getLayoutParams().width=(int)Math.min(posterWidth,(long)posterWidth*resume/duration);
            h.progress.requestLayout();h.itemView.setOnClickListener(v->open(video));h.itemView.setOnLongClickListener(v->{actions(video);return true;});
            h.itemView.setOnFocusChangeListener((v,focused)->{h.poster.setForeground(focused?focusRing():null);animatePosterFocus(h.poster,focused);h.title.setTextColor(focused?CinemaTokens.FOCUS:CinemaTokens.TEXT);if(focused){int pos=h.getBindingAdapterPosition();if(pos>=0)selectedPosition=pos;select(video);}});
            h.itemView.setOnKeyListener((v,key,event)->{if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;int position=h.getBindingAdapterPosition();if(position<0)return false;if(key==KeyEvent.KEYCODE_MENU){actions(video);return true;}if(key==KeyEvent.KEYCODE_DPAD_UP&&position<columns)return syncBtn!=null&&syncBtn.requestFocus();boolean rtl=arabic(CinemaWatchlistActivity.this);int enterRail=rtl?KeyEvent.KEYCODE_DPAD_RIGHT:KeyEvent.KEYCODE_DPAD_LEFT;int outerEdge=rtl?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT;if(key==enterRail&&position%columns==0){ArrayList<View> targets=new ArrayList<>();root.findViewsWithText(targets,label(CinemaWatchlistActivity.this,"الإعدادات","Settings"),View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);if(!targets.isEmpty())targets.get(0).requestFocus();return true;}if(key==outerEdge&&(position%columns==columns-1||position==videos.size()-1))return true;return false;});
            h.poster.setForeground(h.itemView.hasFocus()?focusRing():null);animatePosterFocus(h.poster,h.itemView.hasFocus());
        }
        @Override public void onBindViewHolder(Card h,int p,List<Object> payloads){if(!payloads.isEmpty()&&!loading){Uri uri=posters.get(videos.get(p).getFilePath());if(uri!=null)Picasso.get().load(uri).resize(posterWidth,posterHeight).centerCrop().into(h.image);}else super.onBindViewHolder(h,p,payloads);}
        @Override public void onViewRecycled(Card h){Picasso.get().cancelRequest(h.image);h.itemView.animate().cancel();super.onViewRecycled(h);}
    }
    private void refreshFromTraktAndReload(){
        manualSync = true;
        renderTraktStatus();
        io.execute(()->{
            String msg;
            try{
                if(com.meedx.providers.TraktSyncClient.isConnected(getApplicationContext())){
                    int countSynced=CinemaWatchStore.syncWithTrakt(getApplicationContext());
                    msg=label(this,"تم التحديث (مزامنة: ","Refreshed (synced: ")+countSynced+")";
                }else{
                    CinemaLinkServer.broadcastWatchSync(getApplicationContext());
                    msg=label(this,"تم تحديث القائمة","List refreshed");
                }
            }catch(Exception e){
                msg=label(this,"تعذّرت مزامنة Trakt","Trakt sync failed");
            }
            String finalMsg=msg;
            handler.post(()->{
                if(isDestroyed())return;
                manualSync = false;
                renderTraktStatus();
                android.widget.Toast.makeText(this,finalMsg,android.widget.Toast.LENGTH_SHORT).show();
                load();
            });
        });
    }

    private void renderTraktStatus() {
        if (traktStatus == null || syncBtn == null) return;
        boolean linked = com.meedx.providers.TraktSyncClient.isConnected(this);
        String username = com.meedx.providers.TraktSyncClient.getConnectedUsername(this);
        if (username.isBlank()) username = com.meedx.providers.TraktSyncClient.getConnectedSlug(this);
        String account = username.isBlank() ? "" : " • @" + username;
        traktStatus.setText(linked ? label(this, "● Trakt متصل", "● Trakt connected") + account
                : label(this, "○ Trakt غير مرتبط (اربطه من تطبيق الهاتف)", "○ Trakt not linked (connect from Phone)"));
        traktStatus.setTextColor(linked ? CinemaTokens.GOLD : Color.WHITE);
        long last = CinemaWatchStore.lastTraktSync(this);
        syncTime.setText(last > 0 ? label(this, "آخر مزامنة ناجحة · ", "Last successful sync · ")
                + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(new Date(last))
                : label(this, "لا توجد مزامنة ناجحة بعد", "No successful sync yet"));
        boolean running = manualSync || CinemaWatchStore.traktSyncRunning();
        syncBtn.setText(running ? label(this, "جارٍ المزامنة…", "Syncing…") : label(this, "مزامنة الآن", "Sync Now"));
        syncBtn.setEnabled(!running);
        if (disconnect != null) disconnect.setVisibility(linked ? View.VISIBLE : View.GONE);
    }

    @Override public void onSaveInstanceState(Bundle state){captureGridState(null);state.putString("selected_path",selectedPath);state.putInt("selected_pos",selectedPosition);state.putInt("saved_first",savedFirstVisible);state.putInt("saved_offset",savedTopOffset);super.onSaveInstanceState(state);}
    @Override public void onDestroy(){try{unregisterReceiver(syncReceiver);}catch(Exception ignored){}generation++;handler.removeCallbacksAndMessages(null);Picasso.get().cancelRequest(backdrop);if(artworkTask!=null)artworkTask.cancel(true);artIo.shutdownNow();io.shutdownNow();super.onDestroy();}
}
