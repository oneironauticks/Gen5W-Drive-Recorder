package org.oscim.layers.tile.vector.labeling;

import org.oscim.core.MapPosition;
import org.oscim.core.Tile;
import org.oscim.event.Event;
import org.oscim.layers.Layer;
import org.oscim.layers.tile.MapTile;
import org.oscim.layers.tile.TileManager;
import org.oscim.layers.tile.ZoomLimiter;
import org.oscim.layers.tile.vector.VectorTileLayer;
import org.oscim.map.Map;
import org.oscim.renderer.BucketRenderer;
import org.oscim.renderer.GLState;
import org.oscim.renderer.GLViewport;
import org.oscim.renderer.bucket.RenderBucket;
import org.oscim.renderer.bucket.TextureBucket;

/**
 * Labels on the map. Uses the same math as VTM's LabelLayer (LabelPlacement), but only when needed.
 * LabelLayer works out the places all the time while the map moves, so for almost every frame it draws the text into a picture (1024 x 256) again and uploads it to the chip.
 * Labels are fixed to the map and move with it, so for a short distance they can stay as they are. This class is in this package because LabelPlacement is open only to it.
 */
public final class Names extends Layer implements Map.UpdateListener, TileManager.Listener {
    /** How often the places have been worked out so far. For the log */
    public static volatile int count;
    private static final int FAR = 64;                         // worked out again after moving by this much (px)
    private static final float TURN = 3, SCALE = .04f;         // or after turning by this much (degrees) or changing the scale. Small enough that names along a road stay on the road
    private final LabelPlacement placer;
    private LabelTask todo = new LabelTask(), shown = new LabelTask(), done;        // being worked out, being shown, finished and waiting
    private boolean busy, fresh = true;
    private final MapPosition asked = new MapPosition();

    public Names(Map map, VectorTileLayer tiles) {
        super(map);
        tiles.getManager().events.bind(this);
        tiles.addHook(new LabelTileLoaderHook());
        int max = map.viewport().getMaxZoomLevel();
        placer = new LabelPlacement(map, tiles.tileRenderer(), new ZoomLimiter(tiles.getManager(), map.viewport().getMinZoomLevel(), max, max));
        mRenderer = new Text();
    }

    /** On VTM's background threads. There are several, so it locks */
    private final Runnable place = new Runnable() { @Override public void run() {
        LabelTask t; boolean ok;
        synchronized (Names.this) { t = todo; }
        synchronized (placer) { ok = placer.updateLabels(t); }
        synchronized (Names.this) { busy = false; if (ok) { done = t; todo = null; count++; } }
        if (ok) mMap.render();
    } };
    private final Runnable clean = new Runnable() { @Override public void run() { synchronized (placer) { placer.cleanup(); } } };

    @Override public void onMapEvent(Event e, MapPosition p) { if (e == Map.CLEAR_EVENT) { synchronized (this) { fresh = true; } mMap.addTask(clean); } }
    @Override public void onTileManagerEvent(Event e, MapTile t) { if (e == TileManager.TILE_LOADED && t.isVisible) synchronized (this) { fresh = true; } }
    @Override public void onDetach() { clean.run(); super.onDetach(); }

    /** true if it has to be worked out again */
    private boolean moved(MapPosition p) {
        double px = Tile.SIZE * p.scale;
        return fresh || p.zoomLevel != asked.zoomLevel || Math.abs(p.scale / asked.scale - 1) > SCALE || Math.abs(Math.IEEEremainder(p.bearing - asked.bearing, 360)) > TURN || Math.abs(p.tilt - asked.tilt) > TURN
                || Math.max(Math.abs(p.x - asked.x), Math.abs(p.y - asked.y)) * px > FAR;
    }

    /** On the render thread */
    private final class Text extends BucketRenderer {
        @Override public void update(GLViewport v) {
            boolean ask = false;
            synchronized (Names.this) {
                if (done != null) { buckets.clear(); todo = shown; shown = done; done = null; buckets.set(shown.layers); mMapPosition = shown.pos; compile(); }
                if (!busy && moved(v.pos)) { asked.copy(v.pos); fresh = false; busy = ask = true; }
            }
            if (ask) mMap.addTask(place);
        }
        @Override public synchronized void render(GLViewport v) {
            GLState.test(false, false);
            buckets.vbo.bind();
            float scale = (float) (v.pos.scale / mMapPosition.scale);
            setMatrix(v, false);
            for (RenderBucket b = buckets.get(); b != null; ) b = TextureBucket.Renderer.draw(b, v, scale);
        }
    }
}
