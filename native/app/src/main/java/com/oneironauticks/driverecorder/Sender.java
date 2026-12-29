package com.oneironauticks.driverecorder;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.util.Log;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The Android part of sharing: saves the photo and the GPX in the car, and opens them for a short time only to phones on the car's hotspot (PhotoShare). */
final class Sender implements Share.Way {
    private static final String TAG = "Engine";
    private final Context app; private final Handler ui; private final Runnable shut;
    private final PhotoShare phone;
    private final ExecutorService saver = Executors.newSingleThreadExecutor();      // one at a time, in order of arrival
    private Saved saved;                                      // used only on saver
    private int turn;                                         // the turn that was last sent or stopped: anything ready too late is not opened. Read and written while locking this

    /** shut = it was open for too long, taken = the phone fetched it. Both on the main thread */
    Sender(Context c, final Handler ui, Runnable shut, final Runnable taken) {
        app = c.getApplicationContext(); this.ui = ui; this.shut = shut;
        phone = new PhotoShare(Share.OPEN_MS, new Runnable() { @Override public void run() { ui.post(taken); } });
    }

    @Override public void draw(final Runnable heavy, final Runnable then) { new Thread("photo-draw") { @Override public void run() { heavy.run(); ui.post(then); } }.start(); }
    @Override public Photo.Tiles tiles() {
        final MapTiles maps = MapTiles.get((android.app.Application) app);
        return new Photo.Tiles() { @Override public Bitmap tile(String theme, int z, int x, int y) {
            try (InputStream in = maps.tile(theme, z, x, y)) { return in == null ? null : BitmapFactory.decodeStream(in); } catch (IOException | RuntimeException | OutOfMemoryError e) { Log.w(TAG, "tile not drawn: " + e); return null; }
        } };
    }

    @Override public void send(final int kind, final Trip t, final boolean covered, final byte[] jpg, final Share.Done done) {
        final int mine; synchronized (this) { mine = ++turn; }
        if (kind == Share.PHOTO) { saver.execute(new Runnable() { @Override public void run() {
            String name = "drive-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date(t.start)) + ".jpg"; File dir = app.getExternalFilesDir("photo"); boolean ok = false;
            if (dir != null) try (FileOutputStream out = new FileOutputStream(new File(dir, name))) { out.write(jpg); out.getFD().sync(); ok = true; } catch (IOException e) { Log.w(TAG, "photo not saved: " + e); }
            open(mine, ok ? jpg : null, name, done);
        } }); return; }
        // The complete GPX is always saved in the car, and the trimmed one is made separately for sending
        saver.execute(new Runnable() { @Override public void run() {
            if (saved == null) saved = new Saved(app);
            File part = new File(app.getCacheDir(), "part.gpx"); String name = saved.gpx(t.id, covered ? part : null);
            open(mine, name.isEmpty() ? null : read(covered ? part : new File(app.getExternalFilesDir("gpx"), name)), name, done);
        } });
    }
    private static byte[] read(File f) {
        byte[] b = new byte[(int) f.length()];
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) { in.readFully(b); return b; } catch (IOException e) { Log.w(TAG, "gpx not read: " + e); return null; }
    }
    private void open(final int mine, byte[] file, String name, final Share.Done done) {
        String it = "save";
        if (Privacy.valet(app)) it = "valet";
        else if (file != null) try {
            InetAddress at = PhotoShare.hotspot();
            if (at == null) it = "hotspot"; else synchronized (this) { if (mine == turn) it = phone.open(file, name, at); }
        } catch (IOException | RuntimeException e) { Log.w(TAG, "not shared: " + e); }
        final String answer = it;
        ui.post(new Runnable() { @Override public void run() {
            synchronized (Sender.this) { if (mine != turn) return; }
            if (answer.startsWith("http")) ui.postDelayed(shut, Share.OPEN_MS);
            done.done(answer);
        } });
    }
    @Override public synchronized void stop() { turn++; phone.close(); ui.removeCallbacks(shut); }
}
