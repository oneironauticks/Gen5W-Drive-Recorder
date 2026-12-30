package com.oneironauticks.driverecorder;

import org.oscim.core.GeometryBuffer;
import org.oscim.core.MapElement;
import org.oscim.core.Tag;
import org.oscim.core.Tile;
import org.oscim.layers.tile.MapTile;
import org.oscim.layers.tile.vector.VectorTileLayer;
import org.oscim.layers.tile.vector.VectorTileLoader;
import org.oscim.theme.styles.AreaStyle;
import org.oscim.tiling.QueryResult;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The thread that loads map tiles. Only sea and land are handled differently from VTM.
 * A map file lays the sea under the whole tile and puts land on top. The land is cut into a grid whose cells overlap their neighbors by about 100 m.
 * VTM fills shapes of the same color together and leaves overlaps empty, so strips in the color of the sea appear there. Therefore
 * 1. If land covers the whole tile, both are dropped: the background is the color of land. Inland this also saves filling the screen twice.
 * 2. At the coast, pieces of land that overlap go to different levels. The levels are places kept free in the theme (spare).
 * 3. If two maps have the same shape (their edges overlap a little at a border), it is kept once: the shape would leave itself empty in the same way.
 * A tile that no map covers counts as done and blank. VTM would ask for it again with every movement of the map.
 * Stopping differs as well (interrupt).
 */
class Land extends VectorTileLoader {
    private static final Tag SEA = new Tag("natural", "sea"), LAND = new Tag("natural", "nosea");
    static final int SPARE = 6;
    private final List<MapElement> seas = new ArrayList<>(), lands = new ArrayList<>();
    private final Set<Long> have = new HashSet<>();             // shapes of this tile so far, while there are several maps
    private int step;

    Land(VectorTileLayer layer) { super(layer); }
    /** whether there are several maps */
    boolean several() { return false; }

    private boolean busy;
    /**
     * VTM interrupts the loader threads when day and night or the map change. But if a thread is interrupted while it reads a file, Java closes that file (ClosedByInterruptException),
     * and every later tile of this thread comes out empty. So interrupts are not accepted during a read. The stop mark remains, so the thread stops by itself after finishing one tile.
     */
    @Override public synchronized void interrupt() { if (!busy) super.interrupt(); }
    @Override public boolean loadTile(MapTile t) {
        synchronized (this) { busy = true; interrupted(); }                // also clears one that came in just before the read
        have.clear(); seas.clear(); lands.clear();        // a tile that was given up halfway may have left some
        try { return super.loadTile(t); } finally { synchronized (this) { busy = false; } }
    }

    /** keep a level that nobody uses right above the land */
    static String spare(String theme) {
        int at = theme.indexOf("v=\"nosea\""), end = theme.indexOf("</rule>", at) + 7;
        if (at < 0 || end < 7) throw new IllegalArgumentException("no land in the theme");
        StringBuilder b = new StringBuilder(theme.substring(0, end));
        for (int i = 1; i < SPARE; i++) b.append("<rule e=\"way\" k=\"spare\" v=\"").append(i).append("\"><area fill=\"#000000\"/></rule>");
        return b.append(theme.substring(end)).toString();
    }

    @Override public void process(MapElement e) {
        if (e.isPoly() && several() && !have.add(print(e))) return;
        boolean land = e.isPoly() && e.tags.contains(LAND);
        if (land || e.isPoly() && e.tags.contains(SEA)) (land ? lands : seas).add(copy(e, land ? LAND : SEA)); else super.process(e);
    }
    private static long print(MapElement e) {
        long h = e.layer; for (int i = 0; i < e.pointNextPos; i++) h = h * 1000003 + Float.floatToRawIntBits(e.points[i]);
        for (int i = 0; i < e.index.length && e.index[i] >= 0; i++) h = h * 1000003 + e.index[i];
        for (int i = 0; i < e.tags.size(); i++) { Tag t = e.tags.get(i); h = h * 1000003 + t.key.hashCode(); h = h * 1000003 + t.value.hashCode(); }
        return h;
    }
    /** the reader reuses a single shape */
    private static MapElement copy(MapElement e, Tag tag) {
        int n = 0; while (n < e.index.length && e.index[n] >= 0) n++;
        int[] index = Arrays.copyOf(e.index, n + 1); index[n] = -1;
        MapElement c = new MapElement(Arrays.copyOf(e.points, e.pointNextPos), index);
        c.type = GeometryBuffer.GeometryType.POLY; c.pointNextPos = e.pointNextPos; c.indexCurrentPos = Math.max(0, n - 1); c.tags.add(tag); c.setLayer(e.layer);
        return c;
    }

    @Override public void completed(QueryResult r) {
        if (r == null) r = QueryResult.SUCCESS;                // no map covers this tile
        if (r == QueryResult.SUCCESS && !covered(lands, Tile.SIZE)) {
            for (MapElement e : seas) super.process(e);
            int[] steps = apart(lands, SPARE);
            for (int i = 0; i < steps.length; i++) { step = steps[i]; super.process(lands.get(i)); }
            step = 0;
        }
        seas.clear(); lands.clear();
        super.completed(r);
    }
    @Override public void renderArea(AreaStyle a, int level) { super.renderArea(a, level + step); }

    private static float[] box(MapElement e) {
        float[] b = { e.points[0], e.points[1], e.points[0], e.points[1] };
        for (int i = 2; i < e.index[0]; i += 2) { b[0] = Math.min(b[0], e.points[i]); b[1] = Math.min(b[1], e.points[i + 1]); b[2] = Math.max(b[2], e.points[i]); b[3] = Math.max(b[3], e.points[i + 1]); }
        return b;
    }
    /** Whether rectangles of land cover the tile (0..size) without gaps. Anything that is not a rectangle (coast) counts as not covering */
    static boolean covered(List<MapElement> lands, int size) {
        List<float[]> boxes = new ArrayList<>();
        for (MapElement e : lands) {
            if (e.index[0] != 8 || e.index[1] > 0) continue;
            float[] b = box(e); boolean square = true;
            for (int i = 0; i < 8; i += 2) { float px = e.points[(i + 6) % 8], py = e.points[(i + 7) % 8], x = e.points[i], y = e.points[i + 1]; square &= (x == b[0] || x == b[2]) && (y == b[1] || y == b[3]) && (x == px) != (y == py); }
            if (square) boxes.add(b);
        }
        if (boxes.isEmpty() || boxes.size() > 16) return false;
        float[] xs = cuts(boxes, 0, size), ys = cuts(boxes, 1, size);
        for (int i = 1; i < xs.length; i++) for (int j = 1; j < ys.length; j++) {
            float x = (xs[i - 1] + xs[i]) / 2, y = (ys[j - 1] + ys[j]) / 2; boolean in = xs[i - 1] == xs[i] || ys[j - 1] == ys[j];
            for (float[] b : boxes) in |= x > b[0] && x < b[2] && y > b[1] && y < b[3];
            if (!in) return false;
        }
        return true;
    }
    private static float[] cuts(List<float[]> boxes, int from, int size) {
        float[] c = new float[boxes.size() * 2 + 2]; int n = 0; c[n++] = 0; c[n++] = size;
        for (float[] b : boxes) { c[n++] = Math.max(0, Math.min(size, b[from])); c[n++] = Math.max(0, Math.min(size, b[from + 2])); }
        Arrays.sort(c); return c;
    }
    /** land that may overlap goes to different levels */
    static int[] apart(List<MapElement> lands, int steps) {
        float[][] boxes = new float[lands.size()][]; int[] out = new int[lands.size()];
        for (int i = 0; i < out.length; i++) {
            boxes[i] = box(lands.get(i)); boolean[] taken = new boolean[steps];
            for (int j = 0; j < i; j++) if (boxes[i][0] < boxes[j][2] && boxes[i][2] > boxes[j][0] && boxes[i][1] < boxes[j][3] && boxes[i][3] > boxes[j][1]) taken[out[j]] = true;
            while (out[i] < steps - 1 && taken[out[i]]) out[i]++;
        }
        return out;
    }
}
