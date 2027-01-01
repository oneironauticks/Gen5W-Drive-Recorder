package com.oneironauticks.driverecorder;

import org.oscim.backend.CanvasAdapter;
import org.oscim.backend.canvas.Bitmap;
import org.oscim.core.MapPosition;
import org.oscim.core.Tile;
import org.oscim.event.Event;
import org.oscim.event.MotionEvent;
import org.oscim.layers.tile.MapTile;
import org.oscim.layers.tile.TileLoader;
import org.oscim.layers.tile.TileManager;
import org.oscim.layers.tile.buildings.BuildingLayer;
import org.oscim.layers.tile.vector.VectorTileLayer;
import org.oscim.layers.tile.vector.labeling.Names;
import org.oscim.map.Map;
import org.oscim.renderer.LayerRenderer;
import org.oscim.renderer.MapRenderer;
import org.oscim.theme.IRenderTheme;
import org.oscim.theme.StreamRenderTheme;
import org.oscim.theme.ThemeCallback;
import org.oscim.theme.ThemeLoader;
import org.oscim.theme.styles.ExtrusionStyle;
import org.oscim.theme.styles.RenderStyle;
import org.oscim.tiling.source.mapfile.MapFileTileSource;
import org.oscim.tiling.source.mapfile.MultiMapFileTileSource;
import org.oscim.utils.Parameters;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;

/**
 * The VTM map: the graphics chip draws roads and buildings directly. There are no picture tiles, so it stays sharp when turned, tilted or enlarged.
 * A position comes once a second. frame fills in between. It draws nothing if nothing moves, and rarely if it moves slowly (pace).
 * Does not depend on Android. Everything is called on the main thread, and only places are worked out here.
 * The heavy work is split up: drawing = VTM's render thread, map tiles = three VTM loader threads, labels = VTM's background thread (Names), the route driven = the worker thread (Trail.Work).
 */
final class Ground {
    /** north up / direction of travel up / direction of travel up, tilted, with buildings */
    static final int NORTH = 0, AHEAD = 1, DEEP = 2;
    static final int MIN = 9, MAX = 20, FINE = 18;           // 20 = scale 5 m, the limit of VTM. Closer than FINE, the tiles of FINE are drawn larger: the shapes are the same, and at scale 5 m it loads a hundredth (1/100) of the tiles while driving
    /** draws per 1 second: driving straight / while the map turns, and while it moves or zooms after a press. Straight on, one frame moves it by about 1 pixel, so more frames would not show; in a turn the far parts move a lot */
    static final int FPS = 30, QUICK = 60;
    private static final int QUICK_MS = 2000, REST_MS = 250;
    private static final int FAR = 6;                          // a past route may cross a whole country
    private static final float TILT = 52;
    private static final long BACK_MS = 10000;
    /** drawn = the map has appeared for the first time, opened = other map files are open now and the old ones are closed */
    interface Eye { void changed(); void drawn(); void opened(); }

    private final Map map;
    private final Eye eye;
    private final Tiles tiles;
    private final BuildingLayer buildings;
    private final Trail trail;
    private final Me me = new Me(), from = new Me(me), to = new Me(me);    // from, to = start and destination. This drive has only a start
    private Bitmap start, end;                                 // their pictures
    private Bitmap[] faces = new Bitmap[3];                    // pictures of my position: arrow, spot, last position (gray)
    private boolean old;                                       // showing the last known place
    private final MapPosition view = new MapPosition();
    private List<File> files = new ArrayList<>(); private String made = ""; private boolean dressed;       // the theme is on. No map is loaded before that
    private int mode = DEEP, zoom = 17;
    private boolean free, whole;
    private boolean known, still = true;                      // the position is known / the direction is unknown
    private double x0, y0, x1, y1, x, y;                       // my position: the one before, the one received, the one shown now
    private double dir0, dir1, dir;
    private long at, span = 1000, last;                        // when it came, how long it takes, the last frame
    private double offX, offY, z, tilt = -1, turn, midX, midY; // how far the center is from my position, zoom, tilt, direction of the map, place on the screen
    private float left, right, top, height = 1, width = 1;
    /** One route: coordinates with the whole world laid out as 0..1, index of the speed color, the rectangle around all of it */
    private static final class Way {
        double[] xy = {}; int[] bands = {}; int count; double west = 1, east, north = 1, south;
        /** Degrees x 1,000,000, km/h. Points already handed over are never changed: another thread is reading them */
        void add(int[] lat, int[] lon, float[] kmh, int n) {
            if (n > bands.length) { int room = count == 0 ? n : n * 3 / 2 + 256; xy = java.util.Arrays.copyOf(xy, 2 * room); bands = java.util.Arrays.copyOf(bands, room); }
            for (int i = count; i < n; i++) {
                double s = Math.sin(Math.toRadians(lat[i] / 1e6)), px = lon[i] / 360e6 + 0.5, py = 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI);
                xy[2 * i] = px; xy[2 * i + 1] = py; bands[i] = Units.now.band(kmh[i]);
                west = Math.min(west, px); east = Math.max(east, px); north = Math.min(north, py); south = Math.max(south, py);
            }
            count = n;
        }
    }
    private Way mine = new Way(), way = mine;                  // the route of this drive, and the route shown now (the past one while looking at the history)
    private Way open = new Way(); private Trip opened;         // the last points of this drive, whose places can still change (Live.open)
    private int settled, passed;                               // how many points of mine and of open the car has passed
    private boolean jump, asleep;                              // jump there without moving / another screen covers the whole map
    private long leftAt; private double leftX, leftY;          // when it was moved by hand, and my position then
    private float downX, downY; private boolean down;
    private int frames, worst, loaded, names, routes; private long before;
    /** The time set by a preview. Always -1 in the app */
    static long fixed = -1;
    private static long clock() { return fixed >= 0 ? fixed : System.nanoTime() / 1000000; }

    /** Once, before MapView is made */
    static void prepare() { Parameters.CUSTOM_TILE_SIZE = true; Tile.SIZE = 512; }        // with tiles of 512, zoom 17 = scale 50 m

    Ground(final Map map, Trail.Work work, Eye eye) {
        this.map = map; this.eye = eye;
        CanvasAdapter.dpi = CanvasAdapter.DEFAULT_DPI;         // pixels as they are, whatever density the car reports
        CanvasAdapter.userScale = 1.35f; CanvasAdapter.textScale = 1.12f;        // line width and text size that read well on this screen
        tiles = new Tiles(map);
        map.setBaseMap(tiles);
        map.layers().add(buildings = new BuildingLayer(map, tiles));
        buildings.getExtrusionRenderer().setZLimit(420);         // cut at about 20 m so that tall buildings do not hide the road (in units of 0.1 pixel at zoom 17)
        map.layers().add(new Names(map, tiles));
        trail = new Trail(work, new Runnable() { @Override public void run() { map.render(); } });
        map.layers().add(new Shown(map, trail)); map.layers().add(new Shown(map, from)); map.layers().add(new Shown(map, to)); map.layers().add(new Shown(map, me));         // above buildings and labels: the route must always be visible
        map.getEventLayer().enableRotation(false); map.getEventLayer().enableTilt(false);
        map.input.bind(new Map.InputListener() { @Override public void onInputEvent(Event e, MotionEvent m) { touch(m); } });
        tiles.getManager().events.bind(new TileManager.Listener() { @Override public void onTileManagerEvent(Event e, MapTile t) { if (e != TileManager.TILE_LOADED) return; if (loaded++ == 0) Ground.this.eye.drawn(); if (!tiles.getManager().hasTileJobs()) tiles.calm(); } });
        map.events.bind(new Map.UpdateListener() { @Override public void onMapEvent(Event e, MapPosition p) { meter(); if (free) { z = Math.log(p.scale) / Math.log(2); eye.changed(); } } });
    }
    /** Three threads load map tiles: one of the four cores stays free. Normal priority until the first screen is complete, after that only spare CPU */
    private static final class Tiles extends VectorTileLayer {
        private volatile boolean calm, several;
        Tiles(Map m) { super(m, new TileManager(m, 100), new Paving()); }
        @Override protected int getNumLoaders() { return 3; }
        @Override protected TileLoader createLoader() { return new Land(this) { @Override protected int getThreadPriority() { return calm ? 3 : Thread.NORM_PRIORITY; } @Override boolean several() { return several; } }; }
        void calm() { if (calm) return; calm = true; for (TileLoader t : mTileLoader) t.setPriority(3); }
        private final List<Runnable> turns = new ArrayList<>();
        /** Calls then when all loader threads have stopped. Left to VTM, the screen thread would stand and wait for them */
        void rest(Runnable then) { turns.add(then); if (turns.size() == 1) wait.run(); }
        private final Runnable wait = new Runnable() { @Override public void run() {
            pauseLoaders(false);
            for (TileLoader t : mTileLoader) if (!t.isPausing()) { mMap.postDelayed(this, 10); return; }
            Runnable[] now = turns.toArray(new Runnable[0]); turns.clear(); for (Runnable r : now) r.run();
            resumeLoaders();
        } };
    }
    private static final class Shown extends org.oscim.layers.Layer { Shown(Map m, LayerRenderer p) { super(m); mRenderer = p; } }

    /** xml = Mapsforge theme (the shared photo is drawn with the same one). VTM adds the buildings itself (in white), so only their color is changed. Unpacking takes long, so call it on the worker thread */
    static IRenderTheme theme(String xml, boolean night) {
        final int side = night ? 0xcc2b3641 : 0xccd5d9de, top = night ? 0xcc35424f : 0xcce9ecef, line = night ? 0xff46545f : 0xffc3c9cf;
        ThemeCallback c = new ThemeCallback() { @Override public int getColor(RenderStyle s, int color) { return !(s instanceof ExtrusionStyle) ? color : color == 0xeaf9f8f6 ? top : color == 0xeaecebe9 ? side : color == 0xffd9d8d6 ? line : color; } };
        try { return ThemeLoader.load(new StreamRenderTheme("", new ByteArrayInputStream(Land.spare(xml).getBytes("UTF-8"))), c); }
        catch (UnsupportedEncodingException e) { throw new RuntimeException(e); }
    }
    /** Background color while there is nothing yet: so that the window does not flash white at night */
    void dawn(boolean night) { if (!dressed) MapRenderer.setBackgroundColor(night ? 0xff1a222b : 0xfff6f7f8); }
    void look(final IRenderTheme theme, final boolean night, final int[] speeds) {
        boolean first = !dressed; dressed = true;
        tiles.rest(new Runnable() { @Override public void run() { map.setTheme(theme); trail.colors(night ? 0xff0f1217 : 0xffffffff, speeds); map.updateMap(true); } });
        if (first && !files.isEmpty()) read();
    }

    /** All maps in the car, shown together. Without any, only the route is drawn. A newly downloaded map has the same name, so made (names and dates) tells when to open them again */
    void open(List<File> all, String made) {
        if (made.equals(this.made)) return;
        files = all; this.made = made;
        if (dressed) read();
    }
    /** The old files are closed here. Until then a deleted map still takes up its space */
    private void read() {
        final MultiMapFileTileSource all = new MultiMapFileTileSource(2, FINE); int n = 0;
        for (File f : files) { MapFileTileSource s = new MapFileTileSource(2, FINE); if (s.setMapFile(f.getPath()) && s.open().isSuccess()) { s.close(); all.add(s); n++; } }      // tried one by one: with a single broken map among them, VTM would open none
        final boolean several = n > 1;
        tiles.rest(new Runnable() { @Override public void run() { tiles.several = several; tiles.setTileSource(all); map.clearMap(); map.updateMap(true); eye.opened(); } });
    }

    /** l, r = width covered on either side, t = extra height covered at the top (the one-line summary of the narrow history). A whole route is fitted into the part not covered */
    void size(int w, int h, float l, float r, float t) { width = w; height = h; left = l; right = r; top = t; map.viewport().setViewSize(w, h); hurry(); run(); }

    // ---- my position and the route ----
    /** A new position. heading < 0 if the direction is unknown. old = the last known place */
    void move(double lat, double lon, float heading, boolean old, long now) {
        double nx = lon / 360 + 0.5, s = Math.sin(Math.toRadians(lat)), ny = 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI);
        double jump = Math.hypot(nx - x1, ny - y1) * 40075017 * Math.cos(Math.toRadians(lat));
        step(now);
        this.old = old;
        boolean first = !known || jump > 500;
        if (heading >= 0) { dir0 = still || first ? heading : dir; dir1 = dir0 + Math.IEEEremainder(heading - dir0, 360); if (still || first) dir = heading; still = false; }
        else if (first) still = true;
        if (first) { x0 = x = nx; y0 = y = ny; offX = offY = 0; if (!known) { z = zoom; free = false; turn = aim(); } known = true; }
        else { x0 = x; y0 = y; span = Math.max(500, Math.min(1700, (now - at) * 23 / 20)); }        // 15% longer, so that it does not stall if the next position is a little late
        x1 = nx; y1 = ny; at = now;
        if (way == mine && free && now - leftAt > BACK_MS && !down && Math.hypot(nx - leftX, ny - leftY) * 40075017 * Math.cos(Math.toRadians(lat)) > 30) follow();       // if driving, go back to the car
        if (way == mine && (first || !going || now - drew > 3 * REST_MS)) run();           // If it is already drawing, this goes with the next turn: no extra frame for each position. Starts again if it lost its turn
    }
    /** What to show while the position is unknown: the middle of the country, wide. Goes there at once when a position comes */
    void stand(double lat, double lon) {
        if (known || way != mine) return;
        z = 10; free = true; whole = false; map.viewport().setMapViewCenter((left - right) / width, 0); map.setMapPosition(new MapPosition(lat, lon, Math.pow(2, z))); map.updateMap(true); eye.changed();
    }
    /** The route of this drive, right after each position (move). restart = it does not continue the one before */
    void path(Live v, boolean restart) {
        if (restart) { boolean seen = way == mine; mine = new Way(); if (seen) way = mine; }
        int had = mine.count; mine.add(v.la, v.lo, v.v, v.n);
        if (restart || v.open != opened) { opened = v.open; open = new Way(); open.add(opened.la, opened.lo, opened.v, opened.n); }
        settled = v.ready; passed = v.after; settle(restart);
        if (whole && way == mine && mine.count != had) run();
    }
    private void settle(boolean restart) { if (way != mine) return; trail.route(mine.xy, mine.bands, settled, open.xy, open.bands, passed, restart); link(); marks(); }
    /** from the last point the car has passed to the car as shown now, in the color of the point after it */
    private void link() {
        Way w = passed > 0 ? open : mine; int n = passed > 0 ? passed : settled;
        boolean near = known && n > 0 && Math.hypot(w.xy[2 * n - 2] - x, w.xy[2 * n - 1] - y) < 3e-5;         // more than 1 km apart, the car moved while the recording was paused
        trail.car(x, y, near, !near ? 0 : settled < mine.count ? mine.bands[settled] : open.count > 0 ? open.bands[Math.min(passed, open.count - 1)] : mine.bands[mine.count - 1]);
    }

    // ---- past routes ----
    /** Shows one past route as a whole. My position and the route of this drive are hidden. n = 0 while the route is being fetched: the view stays */
    void past(Trip t) {
        trail.fine(true); put(t);
        me.put(null, 0, 0, 0);
        buildings.setEnabled(false);
        map.animator().cancel(); free = false; whole = true; jump = true; hurry();
        map.updateMap(true); run(); eye.changed();
    }
    /** The past route on the screen now lies on its roads better than before. The view stays as it is, also when it shows the whole route */
    void again(Trip t) { Way was = way; put(t); way.west = was.west; way.east = was.east; way.north = was.north; way.south = was.south; map.updateMap(true); }
    private void put(Trip t) { way = new Way(); way.add(t.la, t.lo, t.v, t.n); trail.route(way.xy, way.bands, t.n, open.xy, open.bands, 0, true); trail.car(0, 0, false, 0); marks(); }
    /** The pictures for day or night: my position (arrow, spot, last position), start and destination */
    void marks(Bitmap[] faces, Bitmap start, Bitmap end) { this.faces = faces; this.start = start; this.end = end; marks(); if (way == mine && known) car(); map.updateMap(true); }
    private Bitmap face() { return faces[old ? 2 : still ? 1 : 0]; }
    private void car() { me.put(face(), x, y, still ? 0 : (float) dir); }
    private void marks() {
        int n = way == mine ? settled : way.count; Way first = n > 0 || way != mine || passed == 0 ? way : open;       // a drive that has just begun has only points that can still change
        if (n == 0 && first == way) from.put(null, 0, 0, 0); else from.put(start, first.xy[0], first.xy[1], 0);
        if (n == 0 || way == mine) to.put(null, 0, 0, 0); else to.put(end, way.xy[2 * n - 2], way.xy[2 * n - 1], 0);
    }
    /** Back to this drive */
    void now() {
        if (way == mine) return;
        way = mine; trail.fine(false); settle(true);
        buildings.setEnabled(mode == DEEP);
        map.animator().cancel(); free = whole = false; jump = true; hurry();
        run(); eye.changed();
    }
    /** Does not draw while another screen covers the whole map. My position is still worked out */
    void sleep(boolean on) { if (asleep == on) return; asleep = on; if (!on) { map.updateMap(true); run(); } }

    // ---- the view ----
    void mode(int m) { mode = m; if (way != mine) return; if (free || whole) follow(); buildings.setEnabled(m == DEEP); hurry(); run(); }
    int mode() { return mode; }
    void zoom(int z) { zoom = z; if (!known) this.z = z; }
    /** One step closer (1) or wider (-1). Returns the zoom to save. While looking at a past route, only the view changes */
    int step(int by) {
        double now = free || whole ? z : zoom;
        int to = (int) Math.max(low(), Math.min(MAX, by > 0 ? Math.ceil(now + 0.5) : Math.floor(now - 0.5)));
        if (way == mine) zoom = to; else free = true;
        if (free) { whole = false; MapPosition p = map.getMapPosition(); p.setScale(Math.pow(2, to)); map.animator().animateTo(280, p); leftAt = clock(); }
        else { whole = false; hurry(); run(); }
        return zoom;
    }
    private int low() { return way == mine ? MIN : FAR; }
    boolean canStep(int by) { double now = free || whole ? z : zoom; return by > 0 ? now < MAX - 0.01 : now > low() + 0.01; }        // after moving by hand, the zoom comes as 19.9999
    /** Not following: moved by hand, or showing the whole route. For a past route: moved by hand */
    boolean away() { return free || whole && way == mine; }
    boolean canSeeWhole() { return way.count > 1; }
    void follow() { MapPosition p = map.getMapPosition(); offX = p.x - x; offY = p.y - y; z = Math.log(p.scale) / Math.log(2); free = whole = false; map.animator().cancel(); hurry(); run(); eye.changed(); }
    void seeWhole() {
        if (free) { MapPosition p = map.getMapPosition(); lookX = p.x; lookY = p.y; z = Math.log(p.scale) / Math.log(2); offX = offY = 0; wasWhole = false; map.animator().cancel(); }       // from what is shown now
        whole = true; free = false; hurry(); run(); eye.changed();
    }

    private void touch(MotionEvent m) {
        int a = m.getAction() & 255; long now = m.getTime();
        if (a == MotionEvent.ACTION_DOWN) {
            down = true; downX = m.getX(); downY = m.getY();
        } else if (a == MotionEvent.ACTION_MOVE) { if (m.getPointerCount() > 1 || Math.hypot(m.getX() - downX, m.getY() - downY) > 12) leave(now); }
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { if (!down) leave(now); down = false; leftAt = clock(); }        // a release without a press = double tap: VTM takes the press, and zooms on the release
    }
    private void leave(long now) { if (!free) { free = true; whole = false; eye.changed(); } leftAt = clock(); leftX = x1; leftY = y1; }

    /** The scale bar: { distance (m), length (px) } */
    double[] ruler() {
        double metre = Tile.SIZE * Math.pow(2, z) * Math.cosh(Math.PI * (1 - 2 * map.getMapPosition().y)) / 40075017;
        double n = Units.now.ruler(metre, 155); return new double[] { n, n * metre };
    }

    // ---- moving ----
    private double aim() { return mode == NORTH || whole || still ? 0 : -dir; }
    /** One frame at once. If the next frame was already waiting, that one is dropped */
    void run() { if (asleep) return; if (!going) last = 0; map.post(frame = new Frame()); }
    private Frame frame; private boolean going; private long drew;
    private final class Frame implements Runnable { @Override public void run() {
        if (this != frame) return;
        long now = drew = clock();
        going = step(now);
        if (going) map.postDelayed(this, Math.max(1, pace() - (clock() - now)));
    } }
    private double rate; private boolean eased, spin;          // spin = the map turns by more than 4 degrees per 1 second
    private long quick;                                        // after a press, draw densely until this time
    private void hurry() { quick = clock() + QUICK_MS; }
    /**
     * How long to wait for the next frame (ms). While the screen would not move by even 0.7 pixels the picture is the same, so it rests: less work in slow traffic or in a wide view.
     * If drawing takes long, it waits twice that time: the render thread never uses more than half of one core.
     */
    int pace() { double still = eased || rate <= 0 ? 0 : 0.7 / rate; return (int) Math.max(1000 / (spin || eased && clock() < quick ? QUICK : FPS), Math.min(REST_MS, Math.max(still, 2 * me.cost))); }

    /** Moves to the place for the time now. true if there is still something to move. A preview calls this with its own clock */
    boolean step(long now) {
        boolean live = way == mine;
        if (live && !known) return false;
        double dt = last == 0 ? 0 : Math.min(200, now - last), k = 1 - Math.exp(-dt / 90), slow = 1 - Math.exp(-dt / 260);
        last = now;
        boolean moving = Math.hypot(x1 - x0, y1 - y0) > 2.5e-9 || Math.abs(dir1 - dir0) > 0.3;       // 10 cm. Not drawn again while standing
        double p = !moving ? 1 : Math.min(1, Math.max(0, (now - at) / (double) span));
        x = x0 + (x1 - x0) * p; y = y0 + (y1 - y0) * p; if (!still) dir = dir0 + (dir1 - dir0) * p;
        if (asleep) return false;
        if (live) { car(); if (settled + passed > 0) link(); }
        boolean more = live && p < 1;
        rate = (Math.hypot(x1 - x0, y1 - y0) * Tile.SIZE * Math.pow(2, z) + Math.toRadians(Math.abs(dir1 - dir0)) * (mode == NORTH || whole || free ? 100 : 900)) / span; eased = spin = false;       // up to the speed at which a place 900 pixels from the center turns
        double mx = (left - right) / width, my = whole && !live ? 0.053 + top / height : mode == NORTH || whole ? 0.06 : mode == AHEAD ? 0.36 : 0.44, lean = mode == DEEP && !whole ? TILT : 0;
        if (free) {                                            // a map moved by hand: the picture is the same if my position is unchanged (positions come every 1 second even when standing)
            Object face = !live ? null : face(); if (more || x != sawX || y != sawY || dir != sawDir || face != sawFace) map.updateMap(true);
            sawX = x; sawY = y; sawDir = dir; sawFace = face; return more;
        }
        double tx = x, ty = y, tz = zoom;
        if (whole && way.count > (live ? 1 : 0)) {
            tx = (way.west + way.east) / 2; ty = (way.north + way.south) / 2;
            tz = Math.max(FAR - 1, Math.min(16, Math.log(Math.min((width - left - right - 112) / Math.max(way.east - way.west, 1e-9), (height - (live ? 190 : 215) - top) / Math.max(way.south - way.north, 1e-9)) / Tile.SIZE) / Math.log(2)));
        } else if (!live) return false;                        // the route is being fetched, or the record has no points
        boolean hop = jump; if (jump) { jump = false; wasWhole = whole; z = tz; turn = aim(); offX = offY = 0; tilt = -1; }       // another route was opened: do not fly to a far place
        if (wasWhole != whole) { offX += lookX - tx; offY += lookY - ty; wasWhole = whole; }       // the target changed: move there from what was shown until now
        lookX = tx; lookY = ty;
        if (tilt < 0) { tilt = lean; midX = mx; midY = my; }
        double wantTurn = turn + Math.IEEEremainder(aim() - turn, 360); spin = Math.abs(wantTurn - turn) > 1;       // the map turns 0.26 seconds behind: 1 degree behind means about 4 degrees per 1 second
        z += (tz - z) * k; tilt += (lean - tilt) * k; midX += (mx - midX) * k; midY += (my - midY) * k; turn += (wantTurn - turn) * slow; offX -= offX * k; offY -= offY * k;
        double px = Tile.SIZE * Math.pow(2, z);
        boolean ease = Math.abs(tz - z) > 0.002 || Math.abs(lean - tilt) > 0.05 || Math.abs(wantTurn - turn) > 0.1 || Math.hypot(offX, offY) * px > 0.5 || Math.abs(mx - midX) + Math.abs(my - midY) > 0.001;
        if (!ease) { z = tz; tilt = lean; turn = wantTurn; offX = offY = 0; midX = mx; midY = my; }
        map.viewport().setMapViewCenter((float) midX, (float) midY);
        view.set(tx + offX, ty + offY, Math.pow(2, z), (float) Math.IEEEremainder(turn, 360), (float) tilt);
        map.setMapPosition(view);
        eased = ease; if (ease || hop) eye.changed();
        return more || ease;
    }
    private boolean wasWhole; private double lookX, lookY, sawX, sawY, sawDir; private Object sawFace;

    /** My position as shown now (0..1). For tests */
    double[] shown() { return new double[] { x, y }; }

    // ---- measuring ----
    private void meter() {
        long now = clock();
        if (now - before < 200) { frames++; worst = Math.max(worst, (int) (now - before)); }       // not counting a new start after a rest
        before = now;
    }
    /** Number of draws since last time and the longest gap. Logged every 1 minute */
    String report() {
        int n = Names.count - names, r = Trail.count - routes; names += n; routes += r;
        String s = "map: " + frames + " frames of " + Math.round(me.cost) + " ms, longest gap " + worst + " ms, " + loaded + " tiles, " + n + " label passes, " + r + " route passes, " + Trail.chip + ", " + (mode == DEEP ? "3D" : mode == AHEAD ? "heading up" : "north up") + ", zoom " + Math.round(z * 10) / 10.0;
        frames = worst = 0; return s;
    }
}
