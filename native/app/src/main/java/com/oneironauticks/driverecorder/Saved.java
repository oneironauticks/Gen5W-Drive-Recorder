package com.oneironauticks.driverecorder;

import android.content.Context;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Reads the list of saved drives. Opens the recorder's file separately, for reading only: even a long list does not block the recorder thread (GPS and car signals). Only the recorder writes to the file and deletes from it. */
final class Saved {
    /** folders and endings of the copies that sharing leaves in the car (Sender, Store.gpx) */
    private static final String[][] COPIES = { { "photo", ".jpg" }, { "gpx", ".gpx" } };
    /** Number of finished drives, and the size in use in the file (without empty pages left by deletes) */
    static final String COUNT = "SELECT COUNT(*) FROM trip WHERE open = 0", PAGE = "PRAGMA page_size", PAGES = "PRAGMA page_count", FREE = "PRAGMA freelist_count";
    private final Context app; private final Store store;
    Saved(Context c) { app = c; store = new Store(c); }

    /** limit drives, newest first, for Trips.Book. If the recorder is just writing and it cannot be read, tries again a little later. "" after three failures */
    String book(int limit) {
        for (int i = 0; ; i++) try {
            SQLiteDatabase d = store.getReadableDatabase();
            long bytes = (DatabaseUtils.longForQuery(d, PAGES, null) - DatabaseUtils.longForQuery(d, FREE, null)) * DatabaseUtils.longForQuery(d, PAGE, null);
            for (String[] kind : COPIES) { File dir = app.getExternalFilesDir(kind[0]); File[] all = dir == null ? null : dir.listFiles(); if (all != null) for (File f : all) bytes += f.length(); }
            return "{\"count\":" + DatabaseUtils.longForQuery(d, COUNT, null) + ",\"bytes\":" + bytes + ",\"all\":" + store.list(limit) + "}";
        } catch (RuntimeException | JSONException e) { Log.w("Recorder", "drives not listed", e); if (i == 2) return ""; SystemClock.sleep(300); }
    }
    /** Writes the GPX of a drive: always the complete one, into files/gpx, and into part, if given, the one without the surroundings of start and destination. The answer is the file name, "" if it did not work. */
    String gpx(long id, File part) {
        File dir = app.getExternalFilesDir("gpx"); if (dir == null) return "";
        for (int i = 0; ; i++) try { return store.gpx(id, dir, part); }
        catch (IOException | RuntimeException e) { Log.w("Recorder", "gpx not written", e); if (i == 2) return ""; SystemClock.sleep(300); }
    }
    /** Also deletes the copies shared from a deleted drive, so that a deleted route does not stay as a file */
    static void forget(Context c, long start) {
        String name = "drive-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date(start));
        for (String[] kind : COPIES) { File dir = c.getExternalFilesDir(kind[0]); if (dir == null) continue; File f = new File(dir, name + kind[1]); if (f.exists() && !f.delete()) Log.w("Recorder", "copy not deleted: " + kind[0]); }
    }
}
