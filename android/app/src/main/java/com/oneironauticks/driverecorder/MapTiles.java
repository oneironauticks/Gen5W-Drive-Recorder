package com.oneironauticks.driverecorder;

import android.app.Application;
import android.os.Process;
import android.util.Log;

import org.mapsforge.core.graphics.TileBitmap;
import org.mapsforge.core.model.Tile;
import org.mapsforge.map.android.graphics.AndroidGraphicFactory;
import org.mapsforge.map.datastore.MultiMapDataStore;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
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
    private final Map<String, Open> open = new HashMap<>();      // by theme
    private final AtomicInteger drawn = new AtomicInteger();

    private MapTiles(Application app) { this.app = app; cache = new File(app.getCacheDir(), "map"); files = new MapFiles(app); }

    /** Swaps in the new, checked file and throws away the pictures drawn from the old map. */
    void replace(Region r, File fresh) throws IOException {
        using.writeLock().lock();
        try { shut(); files.place(r, fresh); } finally { wipe(cache); using.writeLock().unlock(); }
    }
    /** Deletes a map and everything unfinished of it. false if something is still there. */
    boolean delete(String id) {
        using.writeLock().lock();
        try { shut(); return files.delete(id); } finally { wipe(cache); using.writeLock().unlock(); }
    }
    private synchronized void shut() { for (Open o : open.values()) o.map.close(); open.clear(); }
    private static void wipe(File f) { File[] all = f.listFiles(); if (all != null) for (File x : all) wipe(x); f.delete(); }

    /** Every map here that can be read, in both storages. */
    List<File> maps() {
        List<File> l = new ArrayList<>();
        for (String id : new TreeSet<>(files.owned())) { Region r = Region.byId(app, id); File f = r == null ? null : files.file(r); if (f != null && Region.header(f) != null) l.add(f); }
        return l;
    }
    /** Another number if a map was added, deleted or replaced */
    long state() { long n = 1; for (String id : new TreeSet<>(files.owned())) { Region r = Region.byId(app, id); File f = r == null ? null : files.file(r); if (f != null) n = 31 * (31 * (31 * n + id.hashCode()) + f.length()) + f.lastModified(); } return n; }
    /** Those that contain this place or begin at most about 5 km away. */
    List<File> near(double lat, double lon) {
        List<File> l = new ArrayList<>();
        for (Region r : Region.all(app)) if (r.box(lat, lon, .05) && files.file(r).length() > 0) l.add(files.file(r));
        return l;
    }
    /** Whether one of the maps here contains this place. */
    boolean covers(double lat, double lon) { for (Region r : Region.all(app)) if (r.box(lat, lon) && files.file(r).length() > 0) return true; return false; }

    /** One tile. At once if it is saved, otherwise drawn. null where no map is. */
    public InputStream tile(String theme, int z, int x, int y) throws IOException {
        if (z < MIN_ZOOM || z > MAX_ZOOM || x < 0 || y < 0 || x >= 1 << z || y >= 1 << z || !(theme.equals("dark") || theme.equals("light"))) return null;
        File f = new File(cache, theme + "/" + z + "/" + x + "-" + y + ".png");
        if (f.length() == 0) f = draw(theme, z, x, y, f);
        return f == null ? null : new FileInputStream(f);
    }

    private final Once<File> painters = new Once<>(3, new ThreadFactory() {
        @Override public Thread newThread(final Runnable r) { return new Thread("tile") { @Override public void run() { Process.setThreadPriority(5); r.run(); } }; }
    });
    /** a read lock while drawing, a write lock while swapping the map file */
    private final ReadWriteLock using = new ReentrantReadWriteLock();

    private File draw(final String theme, final int z, final int x, final int y, final File f) throws IOException {
        return painters.get(f.getPath(), new Callable<File>() { @Override public File call() throws IOException {
            using.readLock().lock();
            try { return f.length() > 0 ? f : paint(theme, new Tile(x, y, (byte) z, SIZE), f); }
            finally { using.readLock().unlock(); }
        } });
    }
    private File paint(String theme, Tile at, File f) throws IOException {
        Open o = open(theme);
        if (o == null || !o.map.supportsTile(at)) return null;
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

    /** One per theme, with all maps in it, so that a tile on a border shows both sides. The renderer remembers names that reach into the next tile, so sharing one would put names from the night map on the day map. Several threads may draw with the same one (the library is made for that) */
    private static final class Open { MultiMapDataStore map; DatabaseRenderer renderer; }
    private synchronized Open open(String theme) {
        Open o = open.get(theme);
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
            o.map = new MultiMapDataStore(MultiMapDataStore.DataPolicy.RETURN_ALL);         // at a border the maps overlap a little. Drawn twice, it looks the same, and looking for doubles would take long
            int n = 0;
            for (File f : maps()) try { o.map.addMapDataStore(new MapFile(f), false, false); n++; } catch (RuntimeException e) { Log.w(TAG, "map not readable", e); }
            if (n == 0) return null;
            o.renderer = new DatabaseRenderer(o.map, AndroidGraphicFactory.INSTANCE, new Drawn(new File(cache, theme)), null, true, true, null);
            open.put(theme, o);
            Log.i(TAG, n + " maps opened");
            return o;
        } catch (RuntimeException e) { Log.w(TAG, "map not readable", e); return null; }
    }

    /** Deletes the tiles unused for the longest time first. */
    private void prune() {
        File[] all = new File[0];
        for (String t : new String[] { "dark", "light" }) for (int z = MIN_ZOOM; z <= MAX_ZOOM; z++) {
            File[] f = new File(cache, t + "/" + z).listFiles();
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
