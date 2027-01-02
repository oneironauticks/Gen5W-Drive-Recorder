package com.oneironauticks.driverecorder;

import org.oscim.backend.GL;
import org.oscim.backend.GLAdapter;
import org.oscim.backend.canvas.Paint;
import org.oscim.core.MapPosition;
import org.oscim.core.Tile;
import org.oscim.renderer.BucketRenderer;
import org.oscim.renderer.GLState;
import org.oscim.renderer.GLViewport;
import org.oscim.renderer.MapRenderer;
import org.oscim.renderer.bucket.LineBucket;
import org.oscim.renderer.bucket.RenderBuckets;
import org.oscim.theme.styles.LineStyle;
import org.oscim.utils.geom.LineClipper;

/**
 * The route driven. A color for each speed band, with an outline below. An hour of driving has thousands of points, so it is split into three and only what changed is worked out again.
 * The old part (most of it): the worker thread (Work) does the math, and the render thread only puts the result on the chip. Only when KEEP more points have come, the zoom changed, or the car went far.
 * The recent part (about KEEP points, and those whose places can still change): once per 1 second, when a point is added. The end up to the car: every frame, two points.
 */
final class Trail extends BucketRenderer {
    /** Gives work to a thread that does not block the screen */
    interface Work { void run(Runnable heavy); }
    /** name of the graphics chip, and how often the old part was worked out again. For the log */
    static volatile String chip = "?"; static volatile int count;
    private static final int LIMIT = (int) (Short.MAX_VALUE / MapRenderer.COORD_SCALE), FAR = 1400, KEEP = 32;       // coordinates sent to the chip are short

    /** Lines worked out relative to one place (pos) */
    private static final class Piece {
        final RenderBuckets edge = new RenderBuckets(), core = new RenderBuckets(); final MapPosition pos = new MapPosition();
        boolean hasEdge, hasCore; int end, more, trip = -1, look = -1; double[] rest;        // up to where, of which drive, in which colors
        void place(GLViewport v) { pos.copy(v.pos); pos.scale = 1 << pos.zoomLevel; }
        boolean away(GLViewport v) { return v.pos.zoomLevel != pos.zoomLevel || Math.max(Math.abs(v.pos.x - pos.x), Math.abs(v.pos.y - pos.y)) * Tile.SIZE * pos.scale >= FAR; }
        void clear() { edge.clear(); core.clear(); hasEdge = hasCore = false; }
        void load() { hasEdge = edge.compile(false); hasCore = core.compile(false); }
    }
    private final Work work; private final Runnable done;
    // put in by the main thread, taken out by the render thread
    private double[] xy = {}, rest = {}; private int[] bands = {}, restBands = {}; private int points, more, band, trip, look;
    private LineStyle halo; private LineStyle[] lines;
    private double carX, carY; private boolean near;
    // only touched by the render thread
    private Piece old = new Piece(), spare = new Piece(); private final Piece recent = new Piece(), tail = new Piece();
    private final Pen pen = new Pen(), far = new Pen();        // far belongs to the worker thread
    private volatile Piece made; private boolean busy;
    private final double[] end = new double[4]; private final int[] endBands = new int[2];
    private double tailX, tailY;

    /** done = the math is finished, please draw one more frame. Called on the worker thread */
    Trail(Work work, Runnable done) { this.work = work; this.done = done; }

    private int edge; private int[] speeds; private float wide = 8;
    synchronized void colors(int edge, int[] speeds) { this.edge = edge; this.speeds = speeds; paint(); }
    /** a past route fits on one screen and overlaps a lot: thinner (VTM draws twice the value given) */
    synchronized void fine(boolean on) { float w = on ? 4.5f : 8; if (w != wide) { wide = w; if (speeds != null) paint(); } }
    private void paint() {
        halo = style(edge, wide + (wide > 5 ? 6 : 3)); lines = new LineStyle[5];
        for (int i = 0; i < 5; i++) lines[i] = style(speeds[i], wide);
        look++;
    }
    private static LineStyle style(int color, float width) { return LineStyle.builder().color(color).strokeWidth(width).fixed(true).cap(Paint.Cap.ROUND).build(); }

    /**
     * xy = coordinates with the whole world laid out as 0..1 (x, y, x, y, ...), bands = color index of the speed on the way to that point. Values up to count never change afterwards. restart = it does not continue what was given before.
     * rest, restBands = the points after them (more), whose places can still change: other arrays each time they do.
     */
    synchronized void route(double[] xy, int[] bands, int count, double[] rest, int[] restBands, int more, boolean restart) { this.xy = xy; this.bands = bands; points = count; this.rest = rest; this.restBands = restBands; this.more = more; if (restart) trip++; }
    /** The place of the car as shown now. Unless near, it is not joined to the end of the route. band = color of the speed now */
    synchronized void car(double x, double y, boolean near, int band) { carX = x; carY = y; this.near = near; this.band = band; }

    @Override public boolean setup() { chip = GLAdapter.gl.getString(GL.RENDERER) + ", " + GLAdapter.gl.getString(GL.VERSION); return super.setup(); }

    @Override public void update(final GLViewport v) {
        final double[] xy, rest; final int[] bands, restBands; final int n, more, trip, look; final LineStyle halo; final LineStyle[] lines; double x, y; boolean near; int band;
        synchronized (this) { xy = this.xy; bands = this.bands; rest = this.rest; restBands = this.restBands; more = this.more; band = this.band; n = points; trip = this.trip; look = this.look; halo = this.halo; lines = this.lines; x = carX; y = carY; near = this.near; }
        if (halo == null) { setReady(false); return; }
        boolean swapped = false;
        final Piece got = made;
        if (got != null) {
            made = null; busy = false;
            if (got.trip == trip) { old.clear(); spare = old; old = got; old.load(); swapped = true; } else { got.clear(); spare = got; }        // dropped if it became another drive in between
        }
        if (old.trip != trip && n <= KEEP) { old.clear(); old.trip = trip; old.end = 0; swapped = true; }       // a drive that has just begun: all of it is recent
        if (!busy && (old.trip != trip || n - old.end > KEEP || old.end > 0 && (old.look != look || old.away(v)))) {
            busy = true; final Piece p = spare; p.place(v); p.trip = trip; p.look = look; p.end = n;
            work.run(new Runnable() { @Override public void run() { far.draw(p, xy, bands, 0, n, halo, lines); count++; made = p; done.run(); } });
        }
        if (old.trip == trip && (swapped || recent.end != n || recent.more != more || recent.rest != rest || recent.trip != trip || recent.look != look || recent.away(v))) {
            recent.clear(); recent.place(v); recent.end = n; recent.more = more; recent.rest = rest; recent.trip = trip; recent.look = look;
            int from = Math.max(0, old.end - 1), k = n - from; double[] all = new double[2 * (k + more)]; int[] b = new int[k + more];
            System.arraycopy(xy, 2 * from, all, 0, 2 * k); System.arraycopy(rest, 0, all, 2 * k, 2 * more); System.arraycopy(bands, from, b, 0, k); System.arraycopy(restBands, 0, b, k, more);
            pen.draw(recent, all, b, 0, k + more, halo, lines); recent.load();
        }
        double[] to = more > 0 ? rest : xy; int last = 2 * (more > 0 ? more : n) - 2;            // the last point of the line
        if (!near || last < 0) tail.clear();
        else if (x != tailX || y != tailY || endBands[1] != band || end[0] != to[last] || end[1] != to[last + 1] || tail.trip != trip || tail.look != look || !tail.hasEdge || tail.away(v)) {
            tail.clear(); tail.place(v); tail.trip = trip; tail.look = look;
            end[0] = to[last]; end[1] = to[last + 1]; end[2] = tailX = x; end[3] = tailY = y; endBands[1] = band;
            pen.draw(tail, end, endBands, 0, 2, halo, lines); tail.load();
        }
        setReady(true);
    }

    /** all outlines first, the colors on top: the joints do not show */
    @Override public void render(GLViewport v) {
        GLState.test(false, false); GLState.blend(true);
        for (int k = 0; k < 6; k++) {
            Piece p = k % 3 == 0 ? old : k % 3 == 1 ? recent : tail; RenderBuckets b = k < 3 ? p.edge : p.core;
            if (!(k < 3 ? p.hasEdge : p.hasCore)) continue;
            mMapPosition = p.pos; setMatrix(v, true); b.bind();
            LineBucket.Renderer.draw(b.get(), v, (float) (v.pos.scale / p.pos.scale), b);
        }
    }

    /** Turns points into lines for the chip. One for each thread */
    private static final class Pen {
        private float[] run = new float[256], cut;
        private final LineClipper clip = new LineClipper(-LIMIT, -LIMIT, LIMIT, LIMIT);

        void draw(Piece p, double[] xy, int[] bands, int from, int to, LineStyle halo, LineStyle[] lines) {
            if (to - from < 2) return;
            trace(p.edge, p.pos, xy, null, from, to, new LineStyle[] { halo });
            trace(p.core, p.pos, xy, bands, from, to, lines);
        }
        /** if bands is null, one color without breaks */
        private void trace(RenderBuckets out, MapPosition at, double[] xy, int[] bands, int from, int to, LineStyle[] styles) {
            double size = Tile.SIZE * at.scale;
            int n = 0, band = -1; float px = 0, py = 0;
            for (int i = from; i < to; i++) {
                float x = (float) ((xy[2 * i] - at.x) * size), y = (float) ((xy[2 * i + 1] - at.y) * size);
                if (i > from) {
                    int b = bands == null ? 0 : bands[i];
                    if (b != band) { if (n > 2) out.addLineBucket(band, styles[band]).addLine(run, n, false); n = 0; band = b; }
                    int in = n == 0 ? enter(px, py, x, y) : clip.clipNext((int) x, (int) y);
                    if (in == LineClipper.INSIDE) {
                        if (n == 0) { run[0] = px; run[1] = py; n = 2; }
                        if (n + 2 > run.length) run = java.util.Arrays.copyOf(run, n * 2);
                        if (i == to - 1 || Math.max(Math.abs(x - run[n - 2]), Math.abs(y - run[n - 1])) >= 2) { run[n++] = x; run[n++] = y; }
                    } else {
                        if (n > 2) out.addLineBucket(band, styles[band]).addLine(run, n, false);
                        n = 0;
                        if (in == LineClipper.INTERSECTION) { cut = clip.getLine(cut, 0); out.addLineBucket(band, styles[band]).addLine(cut, 4, false); }
                    }
                }
                px = x; py = y;
            }
            if (n > 2) out.addLineBucket(band, styles[band]).addLine(run, n, false);
        }
        private int enter(float px, float py, float x, float y) { clip.clipStart((int) px, (int) py); return clip.clipNext((int) x, (int) y); }
    }
}
