package com.archos.mediacenter.video.leanback.cinema;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import com.archos.filecorelibrary.FileEditor;
import com.archos.filecorelibrary.FileEditorFactory;
import com.archos.filecorelibrary.FileUtils;
import com.archos.filecorelibrary.MetaFile2;
import com.archos.mediacenter.filecoreextension.upnp2.RawListerFactoryWithUpnp;
import com.archos.mediacenter.video.browser.subtitlesmanager.SubtitleManager;
import com.meedx.providers.SubtitleMatch;
import com.meedx.providers.UnifiedSubtitleConfig;
import com.meedx.providers.UnifiedSubtitleEngine.SubtitleFile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Subtitle files and bindings use worker I/O. Live timing writes are synchronous and local. */
public final class SubtitleStorage extends SQLiteOpenHelper {
    public record Entry(String name,byte[] bytes){}
    public enum Location { BESIDE_VIDEO, TV_STORAGE, CACHE, PRIVATE_FILES }
    public record Saved(Uri uri, Location location) {
        public boolean besideVideo() { return location == Location.BESIDE_VIDEO; }
    }
    public record Download(Saved current, CinemaSubtitleCodec.DecodedSubtitle decoded, int installed,
                           int onTv, int cached, int skipped, boolean pack) {}
    private final Context context;
    public SubtitleStorage(Context context) {
        super(context.getApplicationContext(), "cinema_subtitles.db", null, 3);
        this.context = context.getApplicationContext();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE subtitle_binding (media_uri TEXT PRIMARY KEY, subtitle_uri TEXT NOT NULL, is_manual INTEGER NOT NULL DEFAULT 0)");
        createTimingTable(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) createTimingTable(db);
        if (oldVersion < 3) db.execSQL("ALTER TABLE subtitle_binding ADD COLUMN is_manual INTEGER NOT NULL DEFAULT 0");
    }

    private static void createTimingTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE subtitle_timing (media_key TEXT PRIMARY KEY NOT NULL, offset_ms INTEGER NOT NULL)");
    }

    /** Uses the original media identity, before any temporary proxy or subtitle URI is chosen. */
    public static String timingKey(Uri media, long libraryId, Intent intent) {
        if (libraryId > 0 && libraryId < 900_000_000L) return "library:" + libraryId;
        int season = intent == null ? -1 : intent.getIntExtra("season", -1);
        int episode = intent == null ? -1 : intent.getIntExtra("episode", -1);
        String type = intent == null ? "" : intent.getStringExtra("media_type");
        boolean hasEpisode = season >= 0 && episode > 0;
        boolean episodic = "series".equals(type) || "episode".equals(type) || "tv".equals(type) || hasEpisode;
        if (intent != null && (!episodic || hasEpisode)) {
            String suffix = episodic ? ":" + season + ":" + episode : ":movie";
            String imdb = intent.getStringExtra("imdb_id");
            if (imdb != null && imdb.matches("tt[0-9]+")) return "imdb:" + imdb + suffix;
            long tmdb = intent.getLongExtra("tmdb_id", 0L);
            if (tmdb > 0) return "tmdb:" + tmdb + suffix;
        }
        String streamKey = intent == null ? null : intent.getStringExtra("stream_key");
        if (streamKey != null && !streamKey.isBlank() && (!episodic || hasEpisode)) {
            return "stream:" + streamKey + (episodic ? ":" + season + ":" + episode : "");
        }
        if (media == null) return null;
        if (media.getScheme() == null && media.getPath() != null && media.getPath().startsWith("/")) {
            media = Uri.fromFile(new File(media.getPath()));
        }
        int fileIndex = intent == null ? -1 : intent.getIntExtra("torrent_file_index", -1);
        return "uri:" + media.normalizeScheme() + (fileIndex >= 0 ? ":file:" + fileIndex : "");
    }

    public long readOffsetMs(String mediaKey, long fallbackMs) {
        if (mediaKey == null) return fallbackMs;
        try (Cursor cursor = getReadableDatabase().query("subtitle_timing", new String[]{"offset_ms"},
                "media_key=?", new String[]{mediaKey}, null, null, null)) {
            return cursor.moveToFirst() ? cursor.getLong(0) : fallbackMs;
        }
    }

    /** Commits a local write before returning so the timing control can acknowledge the change. */
    public void saveOffsetMs(String mediaKey, long offsetMs) {
        if (mediaKey == null) return;
        ContentValues values = new ContentValues();
        values.put("media_key", mediaKey);
        values.put("offset_ms", offsetMs);
        getWritableDatabase().replaceOrThrow("subtitle_timing", null, values);
    }

    public Uri lookup(Uri video) {
        return existingFile(readBinding(video, false));
    }

    public Uri lookupManual(Uri video) {
        return existingFile(readBinding(video, true));
    }

    private static Uri existingFile(Uri uri) {
        if (uri == null || !"file".equalsIgnoreCase(uri.getScheme())) return uri;
        String path = uri.getPath();
        return path != null && new File(path).isFile() ? uri : null;
    }

    private Uri readBinding(Uri video, boolean manualOnly) {
        if (video == null) return null;
        String where = manualOnly ? "media_uri=? AND is_manual=1" : "media_uri=?";
        try (Cursor cursor = getReadableDatabase().query("subtitle_binding", new String[]{"subtitle_uri"},
                where, new String[]{video.toString()}, null, null, null)) {
            return cursor.moveToFirst() ? Uri.parse(cursor.getString(0)) : null;
        }
    }

    public static String preferenceKey(Uri video){
        try{byte[] digest=MessageDigest.getInstance("SHA-256").digest(video.toString().getBytes(StandardCharsets.UTF_8));StringBuilder key=new StringBuilder("cinema_subtitle_");for(byte b:digest)key.append(String.format(Locale.US,"%02x",b));return key.toString();}
        catch(Exception e){throw new IllegalStateException(e);}
    }

    public void bind(Uri video, Uri subtitle) {
        writeBinding(video, subtitle, true);
        CinemaTrackChoices.saveSubtitle(context, video, false, "file:" + subtitle);
    }

    public void bindDiscovered(Uri video, Uri subtitle, BooleanSupplier current) {
        requireCurrent(current);
        writeBinding(video, subtitle, false);
    }

    private void writeBinding(Uri video, Uri subtitle, boolean manual) {
        ContentValues values = new ContentValues();
        values.put("media_uri", video.toString());
        values.put("subtitle_uri", subtitle.toString());
        values.put("is_manual", manual ? 1 : 0);
        if (manual) {
            getWritableDatabase().replaceOrThrow("subtitle_binding", null, values);
        } else {
            SQLiteDatabase db = getWritableDatabase();
            if (db.insertWithOnConflict("subtitle_binding", null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1L
                    && db.update("subtitle_binding", values, "media_uri=? AND is_manual=0",
                        new String[]{video.toString()}) == 0) return;
        }
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString(preferenceKey(video) + "_name", subtitle.getLastPathSegment())
                .putBoolean(preferenceKey(video) + "_manual", false).commit();
        SubtitleManager.invalidateCache(video);
    }

    Saved saveAutomatic(Uri video, Entry entry, String language, BooleanSupplier current) throws Exception {
        requireCurrent(current);
        int dot = entry.name.lastIndexOf('.');
        String extension = dot < 0 ? "srt" : entry.name.substring(dot + 1).toLowerCase(Locale.ROOT);
        Saved saved = saveCurrent(video, sourceFolder(video), entry.bytes, language, extension, false, current);
        bindDiscovered(video, saved.uri(), current);
        return saved;
    }

    private static Uri sourceFolder(Uri video) {
        String scheme = video.getScheme();
        if (scheme == null && video.getPath() != null && video.getPath().startsWith("/")) {
            video = Uri.fromFile(new File(video.getPath()));
        } else if (!"file".equalsIgnoreCase(scheme) && !isSmb(video)) {
            return null;
        }
        if (isSmb(video)) video = FileUtils.smbPathUri(video);
        String path = video.getEncodedPath();
        int slash = path == null ? -1 : path.lastIndexOf('/');
        return slash < 0 ? null : video.buildUpon().encodedPath(path.substring(0, slash + 1))
                .clearQuery().fragment(null).build();
    }

    public static boolean isSmb(Uri uri) {
        return uri != null && uri.getScheme() != null && uri.getScheme().toLowerCase(Locale.ROOT).startsWith("smb");
    }

    private static String stem(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    public static Uri findPreferredBesideVideo(Uri video, String language, int season, int episode) throws Exception {
        Uri folder = video == null ? null : sourceFolder(video);
        if (folder == null) return null;
        List<MetaFile2> files = RawListerFactoryWithUpnp.getRawListerForUrl(folder).getFileList();
        if (files == null) return null;
        List<MetaFile2> candidates = new ArrayList<>(files);
        for (MetaFile2 file : files) {
            if (file == null || !file.isDirectory()
                    || !("subs".equalsIgnoreCase(file.getName()) || "subtitles".equalsIgnoreCase(file.getName()))) continue;
            try {
                var nested = RawListerFactoryWithUpnp.getRawListerForUrl(file.getUri()).getFileList();
                if (nested != null) candidates.addAll(nested);
            } catch (Exception unavailable) {
                // Keep looking among the files in the movie folder.
            }
        }
        String videoName = videoName(video);
        String videoStem = stem(videoName).toLowerCase(Locale.ROOT);
        var expected = episode > 0 ? new SubtitleMatch.EpisodeNumber(season, episode)
                : SubtitleMatch.episodeNumber(videoName, season);
        long videos = files.stream().filter(file -> file != null && !file.isDirectory()
                && file.getName() != null && CinemaFileOperations.isVideoName(file.getName())).count();
        Uri best = null;
        int bestScore = 0;
        for (MetaFile2 file : candidates) {
            if (file == null || file.isDirectory() || file.getName() == null
                    || !file.getName().matches("(?i).*\\.(srt|ass|ssa|vtt)$")) continue;
            String name = stem(file.getName()).toLowerCase(Locale.ROOT);
            boolean sameStem = name.startsWith(videoStem)
                    && name.substring(videoStem.length()).matches("^[ ._-].*");
            boolean languageMatches = matchesLanguage(file.getUri(), language);
            var number = SubtitleMatch.episodeNumber(file.getName(), season);
            boolean sameEpisode = expected != null && number != null && number.episode() == expected.episode()
                    && (expected.season() < 0 || number.season() < 0 || number.season() == expected.season());
            if (!languageMatches) continue;
            if (expected != null && number != null && !sameEpisode) continue;
            int score = sameStem ? 5 : sameEpisode ? 3
                    : expected == null && number == null && videos == 1 ? 2 : 0;
            if (score > bestScore) {
                bestScore = score;
                best = file.getUri();
            }
        }
        return best;
    }

    public static boolean matchesLanguage(Uri file, String language) {
        if (file == null) return false;
        String name = stem(file.getLastPathSegment()).toLowerCase(Locale.ROOT);
        name = name.replaceFirst("(?:[ ._-](?:forced|sdh|cc))+$", "");
        var localeSuffix = java.util.regex.Pattern.compile("(?:^|[ ._-])([a-z]{2,3}[-_](?:[a-z]{2}|[a-z]{4}))$").matcher(name);
        if (localeSuffix.find()) {
            return language.equals(UnifiedSubtitleConfig.canonicalLangName(localeSuffix.group(1)));
        }
        int delimiter = Math.max(Math.max(name.lastIndexOf('.'), name.lastIndexOf('_')),
                Math.max(name.lastIndexOf('-'), name.lastIndexOf(' ')));
        return language.equals(UnifiedSubtitleConfig.canonicalLangName(name.substring(delimiter + 1)));
    }

    static boolean isSeasonPack(List<SubtitleFile> files, String release, int season, int episode) {
        if (episode <= 0) return false;
        return (SubtitleMatch.seasonNumber(release) >= 0 && SubtitleMatch.episodeNumber(release, season) == null)
                || files.stream().map(file -> SubtitleMatch.episodeNumber(file.archivePath, season))
                        .filter(java.util.Objects::nonNull).distinct().limit(2).count() > 1;
    }

    static SubtitleFile bestEpisodeFile(List<SubtitleFile> files, String videoName, String release,
                                        int season, int episode) {
        if (files.isEmpty()) return null;
        if (episode <= 0) return files.get(0);
        SubtitleFile best = null;
        int score = Integer.MIN_VALUE;
        for (SubtitleFile file : files) {
            var number = SubtitleMatch.episodeNumber(file.archivePath, season);
            if (number == null || (season >= 0 && number.season() >= 0 && number.season() != season)
                    || number.episode() != episode) continue;
            int rank = SubtitleMatch.rank(videoName, file.name, true, season, episode,
                    null, null, null, null, 0, 0).score();
            if (rank > score) {
                best = file;
                score = rank;
            }
        }
        if (best != null || files.size() != 1 || isSeasonPack(files, release, season, episode)) return best;
        SubtitleFile only = files.get(0);
        var releaseNumber = SubtitleMatch.episodeNumber(release, season);
        if (releaseNumber != null && (releaseNumber.episode() != episode
                || (season >= 0 && releaseNumber.season() >= 0 && releaseNumber.season() != season))) return null;
        return SubtitleMatch.episodeNumber(only.archivePath, season) == null ? only : null;
    }

    Download installDownload(Uri video, SubtitleFile selected, List<SubtitleFile> files, String release,
                             String language, String source, int season, int episode, boolean manual,
                             BooleanSupplier current) throws Exception {
        return installDownload(video, selected, files, release, language, source, language, source,
                season, episode, manual, current);
    }

    Download installDownload(Uri video, SubtitleFile selected, List<SubtitleFile> files, String release,
                             String language, String source, String siblingLanguage, String siblingSource,
                             int season, int episode, boolean manual, BooleanSupplier current) throws Exception {
        requireCurrent(current);
        var decoded = selected == null ? null
                : CinemaSubtitleCodec.decodeAndCache(context, selected.utf8Bytes, selected.name);
        Uri folder = sourceFolder(video);
        boolean pack = isSeasonPack(files, release, season, episode);
        int installed = 0;
        int onTv = 0;
        int cached = 0;
        int skipped = 0;
        Saved saved = null;
        if (selected != null) {
            saved = saveCurrent(video, folder, decoded.utf8Bytes(), language, selected.extension, manual, current);
            switch (saved.location()) {
                case BESIDE_VIDEO -> installed++;
                case TV_STORAGE -> onTv++;
                case CACHE -> cached++;
            }
        }
        if (pack && folder != null) {
            File workspace = new File(context.getCacheDir(), "subtitle-pack-" + UUID.randomUUID());
            HashMap<SubtitleFile, File> staged = new HashMap<>();
            try {
                if (!workspace.mkdir()) throw new IOException("Cannot prepare subtitle pack");
                for (SubtitleFile file : files) {
                    requireCurrent(current);
                    File entry = File.createTempFile("entry-", "." + file.extension, workspace);
                    staged.put(file, entry);
                    try (FileOutputStream out = new FileOutputStream(entry)) {
                        out.write(file.utf8Bytes);
                    }
                }
                List<MetaFile2> siblings = RawListerFactoryWithUpnp.getRawListerForUrl(folder).getFileList();
                if (siblings == null) throw new IOException("Cannot list season folder");
                for (MetaFile2 sibling : siblings) {
                    requireCurrent(current);
                    if (sibling == null || sibling.isDirectory() || sibling.getName() == null
                            || sibling.getName().equalsIgnoreCase(videoName(video))
                            || !CinemaFileOperations.isVideoName(sibling.getName())) continue;
                    var number = SubtitleMatch.episodeNumber(sibling.getName(), season);
                    if (number == null || (season >= 0 && number.season() != season)) continue;
                    SubtitleFile file = bestEpisodeFile(files, sibling.getName(), release, number.season(), number.episode());
                    if (file == null) continue;
                    try {
                        Saved siblingSub;
                        String name = sidecarName(sibling.getName(), siblingLanguage, file.extension, "");
                        Uri target = null;
                        if (SmbSubtitleAccess.canWrite(context, folder)) {
                            try (InputStream bytes = new FileInputStream(staged.get(file))) {
                                target = writeSidecar(folder, name, bytes, manual, current);
                            } catch (FileAlreadyExistsException existing) {
                                continue;
                            } catch (CancellationException cancelled) {
                                throw cancelled;
                            } catch (Exception unavailable) {
                                if (!isSmb(video)) throw unavailable;
                                requireCurrent(current);
                                SmbSubtitleAccess.rememberFailure(context, folder);
                            }
                        }
                        if (target != null) {
                            siblingSub = new Saved(target, Location.BESIDE_VIDEO);
                        } else {
                            siblingSub = saveFallback(sibling.getUri(), file.utf8Bytes,
                                    siblingLanguage, file.extension, current);
                            rememberPackFallback(sibling.getUri(), siblingSub.uri(), current);
                        }
                        CinemaSubtitleLabels.recordSavedSource(context, siblingSub.uri(), siblingSource,
                                siblingLanguage, file.name, siblingSub.besideVideo());
                        SubtitleManager.invalidateCache(sibling.getUri());
                        switch (siblingSub.location()) {
                            case BESIDE_VIDEO -> installed++;
                            case TV_STORAGE -> onTv++;
                            case CACHE -> cached++;
                        }
                    } catch (CancellationException cancelled) {
                        throw cancelled;
                    } catch (Exception unavailable) {
                        skipped++;
                    }
                }
            } catch (CancellationException cancelled) {
                throw cancelled;
            } catch (Exception unavailable) {
                skipped++;
            } finally {
                for (File entry : staged.values()) entry.delete();
                workspace.delete();
            }
        }
        requireCurrent(current);
        if (saved != null) {
            CinemaSubtitleLabels.recordSavedSource(context, saved.uri(), source, language,
                    selected.name, saved.besideVideo());
            if (manual) bind(video, saved.uri());
            else writeBinding(video, saved.uri(), false);
        }
        return new Download(saved, decoded, installed, onTv, cached, skipped, pack);
    }

    private Saved saveCurrent(Uri video, Uri folder, byte[] bytes, String language, String extension,
                              boolean manual, BooleanSupplier current) throws IOException {
        if (folder != null && SmbSubtitleAccess.canWrite(context, folder)) {
            String name = sidecarName(videoName(video), language, extension, "");
            try {
                Uri target;
                try {
                    target = writeSidecar(folder, name, new ByteArrayInputStream(bytes), manual, current);
                } catch (FileAlreadyExistsException collision) {
                    String alternate = sidecarName(videoName(video), language, extension, ".cinema-" + UUID.randomUUID());
                    target = writeSidecar(folder, alternate, new ByteArrayInputStream(bytes), manual, current);
                }
                return new Saved(target, Location.BESIDE_VIDEO);
            } catch (CancellationException cancelled) {
                throw cancelled;
            } catch (Exception unavailable) {
                requireCurrent(current);
                SmbSubtitleAccess.rememberFailure(context, folder);
                try {
                    return saveFallback(video, bytes, language, extension, current);
                } catch (IOException storageFailure) {
                    storageFailure.addSuppressed(unavailable);
                    throw storageFailure;
                }
            }
        }
        return saveFallback(video, bytes, language, extension, current);
    }

    private Saved saveFallback(Uri video, byte[] bytes, String language, String extension,
                               BooleanSupplier current) throws IOException {
        String suffix = "." + languageCode(language) + "." + extension;
        if (isSmb(video)) {
            try {
                File root = context.getExternalFilesDir(null);
                if (root != null) return writeLocalCopy(video, root, bytes, suffix, Location.TV_STORAGE, current);
            } catch (IOException | SecurityException unavailable) {
                // The volume may be unmounted or out of space.
            }
            try {
                return writeLocalCopy(video, context.getFilesDir(), bytes, suffix, Location.TV_STORAGE, current);
            } catch (IOException | SecurityException unavailable) {
                return writeLocalCopy(video, context.getCacheDir(), bytes, suffix, Location.CACHE, current);
            }
        }
        return writeLocalCopy(video, context.getFilesDir(), bytes, suffix, Location.PRIVATE_FILES, current);
    }

    private Saved writeLocalCopy(Uri video, File root, byte[] bytes, String suffix, Location location,
                                 BooleanSupplier current) throws IOException {
        requireCurrent(current);
        File dir = new File(root, "subtitles/" + preferenceKey(video));
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("Cannot create subtitle folder");
        }
        File target = File.createTempFile("subtitle-", suffix, dir);
        boolean saved = false;
        try {
            try (FileOutputStream output = new FileOutputStream(target)) {
                output.write(bytes);
                output.getFD().sync();
            }
            requireCurrent(current);
            saved = true;
            return new Saved(Uri.fromFile(target), location);
        } finally {
            if (!saved) target.delete();
        }
    }

    private void rememberPackFallback(Uri video, Uri subtitle, BooleanSupplier current) {
        requireCurrent(current);
        var prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        if (prefs.getBoolean(preferenceKey(video) + "_manual", false)
                || CinemaTrackChoices.embedded(context, video) != -2) return;
        ContentValues binding = new ContentValues();
        binding.put("media_uri", video.toString());
        binding.put("subtitle_uri", subtitle.toString());
        Uri previous = readBinding(video, false);
        if (previous == null) {
            getWritableDatabase().insertWithOnConflict("subtitle_binding", null, binding, SQLiteDatabase.CONFLICT_IGNORE);
        } else if ("file".equalsIgnoreCase(previous.getScheme())) {
            String path = previous.getPath();
            if (path != null && path.startsWith(context.getCacheDir().getAbsolutePath() + File.separator)
                    && !new File(path).isFile()) {
                getWritableDatabase().update("subtitle_binding", binding, "media_uri=? AND subtitle_uri=? AND is_manual=0",
                        new String[]{video.toString(), previous.toString()});
            }
        }
    }

    private static String languageCode(String language) {
        String code = UnifiedSubtitleConfig.toIso2(language);
        return code == null || code.isBlank() ? "ar" : code;
    }

    private static String videoName(Uri video) {
        Uri pathUri = isSmb(video) ? FileUtils.smbPathUri(video) : video;
        String name = pathUri.getLastPathSegment();
        return name == null ? "video" : name;
    }

    private static String sidecarName(String videoName, String language, String extension, String tag) {
        return stem(videoName) + tag + "." + languageCode(language) + "." + extension;
    }

    private Uri writeSidecar(Uri folder, String name, InputStream bytes, boolean manual,
                             BooleanSupplier current) throws Exception {
        requireCurrent(current);
        Uri target = folder.buildUpon().appendPath(name).build();
        FileEditor editor = FileEditorFactory.getFileEditorForUrl(target, context);
        boolean created = false;
        try (OutputStream out = openSidecar(editor, folder, manual, current)) {
            if (out == null) throw new IOException("Cannot create subtitle beside video");
            created = true;
            byte[] buffer = new byte[8192];
            int size;
            while ((size = bytes.read(buffer)) != -1) {
                requireCurrent(current);
                out.write(buffer, 0, size);
            }
            out.flush();
        } catch (Exception failure) {
            if (created) try { editor.delete(); } catch (Exception cleanupFailed) { failure.addSuppressed(cleanupFailed); }
            throw failure;
        }
        return target;
    }

    private OutputStream openSidecar(FileEditor editor, Uri folder, boolean manual,
                                     BooleanSupplier current) throws Exception {
        try {
            return editor.getOutputStreamExclusive();
        } catch (NoSuchFileException missing) {
            // A download may recreate its immediate folder only when explicitly requested
            // and only below an existing parent on the same share.
            if (!manual || !isSmb(folder) || folder.getPathSegments().size() < 2) throw missing;
            requireCurrent(current);
            String path = folder.getEncodedPath();
            int slash = path.lastIndexOf('/', path.length() - 2);
            Uri parent = folder.buildUpon().encodedPath(path.substring(0, slash + 1)).build();
            FileEditor directory = FileEditorFactory.getFileEditorForUrl(folder, context);
            if (!directory.exists()) {
                if (!FileEditorFactory.getFileEditorForUrl(parent, context).exists()) throw missing;
                FileEditor.beginManualSmbOperation();
                try {
                    if (!directory.mkdir() && !directory.exists()) throw missing;
                } finally {
                    FileEditor.endManualSmbOperation();
                }
            }
            return editor.getOutputStreamExclusive();
        }
    }

    private static void requireCurrent(BooleanSupplier current) {
        if (Thread.currentThread().isInterrupted() || !current.getAsBoolean()) throw new CancellationException();
    }
    public static List<Entry> unpack(byte[] archive) throws Exception {
        List<Entry> entries=new ArrayList<>();
        // The documented API returns ZIP. Reject HTML/error pages and unsupported archives.
        if(archive.length<4||archive[0]!='P'||archive[1]!='K')throw new IOException("Expected ZIP archive");
        int count=0,total=0;
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(archive))){ZipEntry item;
            while((item=zip.getNextEntry())!=null){
                if(++count>256)throw new IOException("Too many archive entries");
                String name=item.getName().replace('\\','/');
                boolean safe=!item.isDirectory()&&!name.startsWith("/")&&!name.contains("../")&&!name.contains(":");
                String leaf=name.substring(name.lastIndexOf('/')+1);
                boolean subtitle=safe&&leaf.toLowerCase(Locale.ROOT).matches(".*\\.(srt|ass|ssa|vtt)$");
                try(ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] buffer=new byte[8192];int n;
                    int expanded=0;
                    while((n=zip.read(buffer))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedException();expanded+=n;total+=n;if(total>20*1024*1024||expanded>4*1024*1024)throw new IOException("Expanded archive too large");if(subtitle)out.write(buffer,0,n);}
                    if(subtitle&&out.size()>0)entries.add(new Entry(leaf,utf8(out.toByteArray())));
                }
            }
        }
        if(entries.isEmpty())throw new IOException("No supported text subtitles in archive");return entries;
    }
    public static byte[] utf8(byte[] bytes) throws Exception {
        String text;
        if(bytes.length>=2&&bytes[0]==(byte)0xff&&bytes[1]==(byte)0xfe)text=new String(bytes,StandardCharsets.UTF_16LE);
        else if(bytes.length>=2&&bytes[0]==(byte)0xfe&&bytes[1]==(byte)0xff)text=new String(bytes,StandardCharsets.UTF_16BE);
        else try{text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();}
        catch(CharacterCodingException e){text=new String(bytes,Charset.forName("windows-1256"));}
        if(text.indexOf('\0')>=0)throw new IOException("Binary subtitle is not supported");
        text=text.replace("\uFEFF","");
        if(!text.contains("-->")&&!text.contains("Dialogue:")&&!text.contains("[Script Info]"))throw new IOException("Invalid text subtitle");
        return text.getBytes(StandardCharsets.UTF_8);
    }
    /** Retain a picked file using the SMB policy, and an app-owned copy for other media. */
    public Saved savePicked(Uri video, Entry entry, String language, String source,
                            BooleanSupplier current) throws Exception {
        int dot = entry.name.lastIndexOf('.');
        String extension = dot < 0 ? "srt" : entry.name.substring(dot + 1).toLowerCase(Locale.ROOT);
        Saved saved = saveCurrent(video, isSmb(video) ? sourceFolder(video) : null,
                entry.bytes, language, extension, true, current);
        requireCurrent(current);
        CinemaSubtitleLabels.recordSavedSource(context, saved.uri(), source, language, entry.name, saved.besideVideo());
        bind(video, saved.uri());
        return saved;
    }

    /** Secondary downloads have their own per-film/language binding and never replace the primary track. */
    public static Uri retainSecondary(Context c, Uri media, CinemaSubtitleCodec.DecodedSubtitle decoded,
                                      String language, boolean manual, BooleanSupplier current) throws IOException {
        try (SubtitleStorage storage = new SubtitleStorage(c)) {
            Saved saved = storage.saveCurrent(media, sourceFolder(media), decoded.utf8Bytes(), language,
                    decoded.ext(), manual, current);
            requireCurrent(current);
            if (!manual) {
                secondaryBindings(c).edit().putString(preferenceKey(media) + languageCode(language),
                        saved.uri().toString()).apply();
            }
            return saved.uri();
        }
    }

    private static android.content.SharedPreferences secondaryBindings(Context c) {
        return c.getSharedPreferences("cinema_smb_secondary_subtitles", Context.MODE_PRIVATE);
    }

    public static Uri secondaryBinding(Context c, Uri media, String language) {
        if (!isSmb(media)) return null;
        String path = secondaryBindings(c).getString(preferenceKey(media) + languageCode(language), null);
        return path == null ? null : existingFile(Uri.parse(path));
    }

    /** Resolve a previous automatic fallback without turning it into a manual track selection. */
    public static Uri localSmbSubtitle(Context context, Uri video, String language) {
        if (!isSmb(video)) return null;
        try (SubtitleStorage storage = new SubtitleStorage(context)) {
            Uri saved = storage.lookup(video);
            return saved != null && "file".equals(saved.getScheme()) && matchesLanguage(saved, language) ? saved : null;
        } catch (android.database.sqlite.SQLiteException unavailable) {
            return null;
        }
    }

    public Saved save(Uri video,Entry entry,long subtitleId) throws Exception {
        return save(video,entry,subtitleId,"ar","",()->true);
    }
    public Saved save(Uri video,Entry entry,long subtitleId,java.util.function.BooleanSupplier current) throws Exception {
        return save(video,entry,subtitleId,"ar","",current);
    }
    public Saved save(Uri video,Entry entry,long subtitleId,String languageCode,String sourceName,java.util.function.BooleanSupplier current) throws Exception {
        requireCurrent(current);
        int dot = entry.name.lastIndexOf('.');
        String extension = dot >= 0 ? entry.name.substring(dot + 1).toLowerCase(Locale.ROOT) : "srt";
        Saved saved = saveCurrent(video, sourceFolder(video), entry.bytes, languageCode, extension, false, current);
        requireCurrent(current);
        CinemaSubtitleLabels.recordSavedSource(context, saved.uri(), sourceName, languageCode,
                entry.name, saved.besideVideo());
        bind(video, saved.uri());
        return saved;
    }
}
