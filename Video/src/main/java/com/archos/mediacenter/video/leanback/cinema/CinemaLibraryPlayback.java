package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import com.archos.mediacenter.video.browser.adapters.object.Video;
import com.archos.mediacenter.video.utils.PlayUtils;
import java.util.ArrayList;

/** Stable library identity and season queue shared by Media3 launches and transitions. */
final class CinemaLibraryPlayback {
    static final String FORMAT = "library_file";
    private CinemaLibraryPlayback() {}

    static boolean handles(Context context, Video video) {
        Uri uri = video.getFileUri();
        if (uri == null || !CinemaEngineBoundary.usesMedia3(context)) return false;
        String scheme = uri.getScheme();
        return scheme == null || "file".equals(scheme) || "content".equals(scheme)
                || "smb".equals(scheme) || "smbj".equals(scheme);
    }

    static void launch(Context context, Video video, Bundle queue, boolean beginning, long resume, int request) {
        Intent intent = new Intent(context, CinemaHlsActivity.class)
                .setAction(Intent.ACTION_VIEW).setData(video.getFileUri())
                .putExtra("video_filename", video.getFileNameWithExtension())
                .putExtra("format", FORMAT).putExtra("title", video.getName())
                .putExtra("media_type", "movie").putExtra("cinema_filter_video_id", video.getId());
        if (queue != null) {
            intent.putExtras(queue);
            select(intent, queue.getInt(PlayUtils.EXTRA_EPISODE_INDEX));
        }
        intent.putExtra("start_from_beginning", beginning).putExtra("resume_ms", beginning ? 0L : resume);
        if (context instanceof Activity activity && request >= 0) activity.startActivityForResult(intent, request);
        else {
            if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        }
    }

    static boolean hasNeighbor(Intent current, int delta) {
        ArrayList<String> uris = current.getStringArrayListExtra(PlayUtils.EXTRA_EPISODE_URIS);
        int index = current.getIntExtra(PlayUtils.EXTRA_EPISODE_INDEX, -1);
        int neighbor = index + delta;
        if (!FORMAT.equals(current.getStringExtra("format")) || uris == null || index < 0 || index >= uris.size()
                || neighbor < 0 || neighbor >= uris.size()) return false;
        int[] seasons = current.getIntArrayExtra(PlayUtils.EXTRA_EPISODE_SEASONS);
        return seasons != null && index < seasons.length && neighbor < seasons.length
                && seasons[index] == seasons[neighbor];
    }

    static void advance(Activity activity, int delta) {
        Intent current = activity.getIntent();
        if (activity.isFinishing() || !hasNeighbor(current, delta)) return;
        Intent next = new Intent(current).addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT);
        select(next, current.getIntExtra(PlayUtils.EXTRA_EPISODE_INDEX, 0) + delta);
        next.putExtra("resume_ms", 0L).putExtra("start_from_beginning", true);
        activity.startActivity(next);
        activity.finish();
    }

    private static void select(Intent intent, int index) {
        Uri uri = Uri.parse(intent.getStringArrayListExtra(PlayUtils.EXTRA_EPISODE_URIS).get(index));
        intent.setData(uri).putExtra("video_filename", uri.getLastPathSegment())
                .putExtra(PlayUtils.EXTRA_EPISODE_INDEX, index)
                .putExtra("title", intent.getStringArrayListExtra(PlayUtils.EXTRA_EPISODE_TITLES).get(index))
                .putExtra("cinema_filter_video_id", intent.getLongArrayExtra(PlayUtils.EXTRA_EPISODE_IDS)[index])
                .putExtra("season", intent.getIntArrayExtra(PlayUtils.EXTRA_EPISODE_SEASONS)[index])
                .putExtra("episode", intent.getIntArrayExtra(PlayUtils.EXTRA_EPISODE_NUMBERS)[index])
                .putExtra("imdb_id", intent.getStringExtra(PlayUtils.EXTRA_EPISODE_SHOW_IMDB))
                .putExtra("media_type", "episode");
    }
}
