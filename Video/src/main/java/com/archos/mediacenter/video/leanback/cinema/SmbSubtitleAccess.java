package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.preference.PreferenceManager;

import com.archos.mediacenter.video.R;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class SmbSubtitleAccess {
    private static final String MODE = "cinema_smb_subtitles_read_only";
    private static final long RETRY_AFTER = TimeUnit.HOURS.toMillis(24);

    private SmbSubtitleAccess() {}

    private static SharedPreferences failures(Context c) {
        return c.getSharedPreferences("cinema_smb_subtitle_write_failures", Context.MODE_PRIVATE);
    }

    // Only the server, port and share identify a permission failure. Exclude user info.
    private static String share(Uri folder) {
        String name = folder.getPathSegments().isEmpty() ? "" : folder.getPathSegments().get(0);
        int port = folder.getPort() < 0 ? 445 : folder.getPort();
        return (folder.getHost() + ":" + port + "/" + name).toLowerCase(Locale.ROOT);
    }

    static boolean canWrite(Context c, Uri folder) {
        if (!SubtitleStorage.isSmb(folder)) return true;
        if (readOnly(c)) return false;
        long last = failures(c).getLong(share(folder), 0);
        long age = System.currentTimeMillis() - last;
        return last == 0 || age < 0 || age >= RETRY_AFTER;
    }

    static void rememberFailure(Context c, Uri folder) {
        if (SubtitleStorage.isSmb(folder)) {
            failures(c).edit().putLong(share(folder), System.currentTimeMillis()).apply();
        }
    }

    private static boolean readOnly(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c).getBoolean(MODE, false);
    }

    static String label(Context c) {
        return c.getString(readOnly(c) ? R.string.cinema_smb_readonly : R.string.cinema_smb_write);
    }

    static void reset(Context c) {
        failures(c).edit().clear().apply();
    }

    static void choose(Context c, Runnable changed) {
        String[] options = {c.getString(R.string.cinema_smb_write), c.getString(R.string.cinema_smb_readonly)};
        CinemaUi.settingsDialog(c).setTitle(R.string.cinema_smb_access)
                .setSingleChoiceItems(options, readOnly(c) ? 1 : 0, (d, index) -> {
                    PreferenceManager.getDefaultSharedPreferences(c).edit().putBoolean(MODE, index == 1).apply();
                    d.dismiss();
                    changed.run();
                }).show();
    }
}
