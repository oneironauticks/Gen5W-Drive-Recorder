package com.oneironauticks.driverecorder;

import org.oscim.core.Tile;
import org.oscim.layers.tile.MapTile;
import org.oscim.layers.tile.VectorTileRenderer;
import org.oscim.renderer.GLViewport;
import org.oscim.renderer.bucket.Joined;
import org.oscim.renderer.bucket.LineBucket;
import org.oscim.renderer.bucket.RenderBucket;
import org.oscim.renderer.bucket.RenderBuckets;
import org.oscim.theme.styles.LineStyle;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Draws the map tiles with the roads as wide as they are, so that the car is on the road and not beside it.
 * VTM lets a line grow 1.4 times from one zoom to the next, but the ground grows 2 times. So the theme gives a road two widths: one that reads well from far away (stroke-width), and the real one in meters
 * (cat, with "+" for its edge). Up to zoom FAR the first one counts. One zoom closer it is the wider of the two, and in between the one turns into the other: nothing jumps while zooming.
 * So many widths would be many commands for the graphics chip. Roads that look the same at this scale are drawn together (Joined): the theme lists them next to each other.
 */
final class Paving extends VectorTileRenderer {
    static final int FAR = 15; private static final double EDGE = 3.4;        // px, on both sides together
    private static final byte READY = 8;
    private final Map<LineStyle, Double> widths = new IdentityHashMap<>();    // meters, negative for an edge

    @Override public synchronized void render(GLViewport v) {
        if (widths.size() > 200) widths.clear();                              // themes that are gone (day and night)
        for (int i = mDrawTiles.cnt + mProxyTileCnt; --i >= 0; ) {
            MapTile t = mDrawTiles.tiles[i];
            if (t.state(READY)) { pave(t, v); continue; }                     // one that is not is just being filled by another thread
            for (int k = 0; k < 4; k++) pave(t.getProxyChild(k, READY), v);   // drawn in its place until it is loaded
            pave(t.getProxy(MapTile.PROXY_PARENT, READY), v); pave(t.getProxy(MapTile.PROXY_GRAMPA, READY), v);
        }
        super.render(v);
    }
    private void pave(MapTile t, GLViewport v) {
        RenderBuckets all = t == null ? null : t.getBuckets(); if (all == null) return;
        Joined j = (Joined) t.getData(Joined.class); if (j == null) t.addData(Joined.class, j = new Joined(all)); else if (j.at == v.pos.scale || t.zoomLevel < FAR) return; else j.apart();       // on the road the scale stays, and there is nothing to do
        j.at = v.pos.scale; if (t.zoomLevel >= FAR) widen(t, all, v); j.together();
    }
    private void widen(MapTile t, RenderBuckets all, GLViewport v) {
        double north = Math.PI * (1 - 2 * t.y), grown = v.pos.scale / (1 << t.zoomLevel), metre = Tile.SIZE * v.pos.scale * Math.cosh(north) / 40075017;
        double line = Math.pow(1.4, t.zoomLevel - 12) * (0.4 + 0.6 * Math.abs(Math.tanh(north))), close = Math.max(0, Math.min(1, Math.log(v.pos.scale) / Math.log(2) - FAR));       // line = how VTM scales a line in this tile
        for (RenderBucket b = all.get(); b != null; b = b.next) {
            if (b.type != RenderBucket.LINE) continue;
            LineBucket l = (LineBucket) b; double w = width(l.line); if (w == 0) continue;
            double far = 2 * line * l.line.width * Math.sqrt(grown), real = Math.abs(w) * metre + (w < 0 ? EDGE : 0);
            l.scale = (float) (line * Math.pow(Math.max(1, real / far), close));
        }
    }
    private double width(LineStyle s) {
        Double w = widths.get(s);
        if (w == null) { String c = s.cat; w = c == null ? 0 : c.endsWith("+") ? -Double.parseDouble(c.substring(0, c.length() - 1)) : Double.parseDouble(c); widths.put(s, w); }
        return w;
    }
}
