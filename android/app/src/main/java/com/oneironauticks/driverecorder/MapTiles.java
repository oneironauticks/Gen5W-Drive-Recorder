package com.oneironauticks.driverecorder;

import android.app.Application;
import android.os.Process;
import android.util.Log;

import org.mapsforge.core.graphics.TileBitmap;
import org.mapsforge.core.model.Tile;
import org.mapsforge.map.android.graphics.AndroidGraphicFactory;
import org.mapsforge.map.layer.cache.TileCache;
import org.mapsforge.map.layer.queue.Job;
import org.mapsforge.map.layer.renderer.DatabaseRenderer;
import org.mapsforge.map.layer.renderer.RendererJob;
import org.mapsforge.map.model.DisplayModel;
import org.mapsforge.map.model.common.Observer;
import org.mapsforge.map.reader.MapFile;
import org.mapsforge.map.android.rendertheme.AssetsRenderTheme;
import org.mapsforge.map.rendertheme.rule.RenderThemeFuture;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Turns the offline map (OpenStreetMap, MapsForge .map) into 512 px picture tiles, for the map in a shared photo.
 *
 * To keep the load low, the vectors of a tile are drawn only once and the result is kept as a file. Three threads draw (one of the four cores stays free) at a slightly
 * lower priority, so they do not push aside the navigation or the screen. (From 10 on, Android moves a thread to a group that gets almost no CPU, and the map would fill in late.)
 */
public final class MapTiles {
    private static final String TAG = "MapTiles";
    private static final int SIZE = 512, KEEP = 4000;             // one tile is 10 to 40 KB
    public static final int MIN_ZOOM = 6, MAX_ZOOM = 17;

    private static MapTiles instance;
    public static synchronized MapTiles get(Application app) { if (instance == null) instance = new MapTiles(app); return instance; }

    private final Application app;
    private final File cache;
    private final MapFiles files;
    private final Map<String, RenderThemeFuture> themes = new ConcurrentHashMap<>();
    private volatile DisplayModel display;
    private final Map<String, Open> open = new HashMap<>();      // country/theme
    private volatile Region preferred;
    private final AtomicInteger drawn = new AtomicInteger();
    private volatile String[] packed;                                      // countries whose wide view has been drawn in advance

    private MapTiles(Application app) { this.app = app; cache = new File(app.getCacheDir(), "map"); files = new MapFiles(app); }

    /** Which one to look at first where the maps of two countries overlap. */
    void prefer(Region r) { preferred = r; }

    /** Swaps in the new, checked file and throws away the pictures drawn from the old map. */
    void replace(Region r, File fresh) throws IOException {
        using.writeLock().lock();
        try {
            synchronized (this) { for (String theme : new String[] { "dark", "light" }) { Open o = open.remove(r.id + "/" + theme); if (o != null) o.map.close(); } }
            if (!fresh.renameTo(files.file(r))) throw new IOException("cannot replace");
            wipe(new File(cache, r.id));
        } finally { using.writeLock().unlock(); }
    }
    private static void wipe(File f) { File[] all = f.listFiles(); if (all != null) for (File x : all) wipe(x); f.delete(); }

    /** The map file here that contains this place. null if there is none. */
    File fileAt(double lat, double lon) { Region r = regionAt(lat, lon); return r == null ? null : files.file(r); }

    /** A map here that contains the middle of this tile. */
    private Region regionOf(int z, int x, int y) {
        double n = 1 << z, lon = (x + .5) / n * 360 - 180, lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * (y + .5) / n))));
        return regionAt(lat, lon);
    }
    private Region regionAt(double lat, double lon) {
        Region p = preferred, near = null;
        if (p != null && p.has(lat, lon) && files.file(p).length() > 0) return p;
        for (Region r : Region.all(app)) if (r.box(lat, lon) && files.file(r).length() > 0) {
            if (r.has(lat, lon)) return r;
            if (near == null || r == p) near = r;                 // A place that is in the file even though it is outside the border (sea, the edge of a wide view)
        }
        return near;
    }

    /** One tile. At once if it is saved, otherwise drawn. null without a map. */
    public InputStream tile(String theme, int z, int x, int y) throws IOException {
        if (z < MIN_ZOOM || z > MAX_ZOOM || x < 0 || y < 0 || x >= 1 << z || y >= 1 << z || !(theme.equals("dark") || theme.equals("light"))) return null;
        Region r = regionOf(z, x, y);
        String name = theme + "/" + z + "/" + x + "-" + y + ".png";
        if (packed == null) packed = app.getAssets().list("map/tiles");
        // if this country's map is here, use only its pictures. This country is blank in a neighbor's pictures
        for (String id : packed) if (r == null || id.equals(r.id)) try { return app.getAssets().open("map/tiles/" + id + "/" + name); } catch (IOException notPacked) { }
        if (r == null) return null;
        File f = new File(cache, r.id + "/" + name);
        if (f.length() == 0) f = draw(r, theme, z, x, y, f);
        return f == null ? null : new FileInputStream(f);
    }

    private final Once<File> painters = new Once<>(3, new ThreadFactory() {
        @Override public Thread newThread(final Runnable r) { return new Thread("tile") { @Override public void run() { Process.setThreadPriority(5); r.run(); } }; }
    });
    /** a read lock while drawing, a write lock while swapping the map file */
    private final ReadWriteLock using = new ReentrantReadWriteLock();

    private File draw(final Region region, final String theme, final int z, final int x, final int y, final File f) throws IOException {
        return painters.get(f.getPath(), new Callable<File>() { @Override public File call() throws IOException {
            using.readLock().lock();
            try { return f.length() > 0 ? f : paint(region, theme, new Tile(x, y, (byte) z, SIZE), f); }
            finally { using.readLock().unlock(); }
        } });
    }
    private File paint(Region region, String theme, Tile at, File f) throws IOException {
        Open o = open(region, theme);
        if (o == null) return null;
        long begin = System.nanoTime();
        // hasAlpha = true: draws in 32-bit color (otherwise 16-bit, and the colors come out wrong)
        TileBitmap b = o.renderer.executeJob(new RendererJob(at, o.map, themes.get(theme), display, 1.5f, true, false));
        if (b == null) return null;
        File part = new File(f.getPath() + ".part");
        f.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(part)) { b.compress(out); }
        b.decrementRefCount();
        if (!part.renameTo(f)) return null;
        Log.d(TAG, "drew z" + at.zoomLevel + " in " + (System.nanoTime() - begin) / 1000000 + " ms");      // coordinates are never logged
        if (drawn.incrementAndGet() % 200 == 0) prune();
        return f;
    }

    /** One per country and theme: the renderer remembers names that reach into the next tile, so sharing one would put names from the night map on the day map. Several threads may draw with the same one (the library is made for that) */
    private static final class Open { MapFile map; DatabaseRenderer renderer; }
    private synchronized Open open(Region r, String theme) {
        Open o = open.get(r.id + "/" + theme);
        if (o != null) return o;
        try {
            if (display == null) {
                AndroidGraphicFactory.createInstance(app);
                DisplayModel d = new DisplayModel();
                d.setFixedTileSize(SIZE);
                display = d;
            }
            if (!themes.containsKey(theme)) {
                RenderThemeFuture t = new RenderThemeFuture(AndroidGraphicFactory.INSTANCE, new AssetsRenderTheme(app.getAssets(), "map/", theme + ".xml"), display);
                t.run();
                themes.put(theme, t);
            }
            o = new Open();
            o.map = new MapFile(files.file(r));
            o.renderer = new DatabaseRenderer(o.map, AndroidGraphicFactory.INSTANCE, new Drawn(new File(cache, r.id + "/" + theme)), null, true, true, null);
            open.put(r.id + "/" + theme, o);
            Log.i(TAG, "map opened");
            return o;
        } catch (RuntimeException e) { Log.w(TAG, "map not readable", e); return null; }
    }

    /** Deletes the tiles unused for the longest time first. */
    private void prune() {
        File[] all = new File[0];
        String[] regions = cache.list();
        if (regions == null) return;
        for (String r : regions) for (String t : new String[] { "dark", "light" }) for (int z = MIN_ZOOM; z <= MAX_ZOOM; z++) {
            File[] f = new File(cache, r + "/" + t + "/" + z).listFiles();
            if (f != null) { int n = all.length; all = Arrays.copyOf(all, n + f.length); System.arraycopy(f, 0, all, n, f.length); }
        }
        if (all.length <= KEEP) return;
        Arrays.sort(all, new Comparator<File>() { @Override public int compare(File a, File b) { return Long.compare(a.lastModified(), b.lastModified()); } });
        for (int i = 0; i < all.length - KEEP * 3 / 4; i++) all[i].delete();
    }

    /** Only tells whether the next tile has been drawn. Used so that a name on the edge is not drawn by half. */
    private static final class Drawn implements TileCache {
        private final File dir;
        Drawn(File dir) { this.dir = dir; }
        @Override public boolean containsKey(Job j) { return new File(dir, j.tile.zoomLevel + "/" + j.tile.tileX + "-" + j.tile.tileY + ".png").exists(); }
        @Override public TileBitmap get(Job j) { return null; }
        @Override public TileBitmap getImmediately(Job j) { return null; }
        @Override public int getCapacity() { return KEEP; }
        @Override public int getCapacityFirstLevel() { return KEEP; }
        @Override public void put(Job j, TileBitmap b) { }
        @Override public void setWorkingSet(Set<Job> s) { }
        @Override public void purge() { }
        @Override public void destroy() { }
        @Override public void addObserver(Observer o) { }
        @Override public void removeObserver(Observer o) { }
    }
}
