package com.oneironauticks.driverecorder;

import org.oscim.backend.canvas.Bitmap;
import org.oscim.core.Tile;
import org.oscim.renderer.BucketRenderer;
import org.oscim.renderer.GLMatrix;
import org.oscim.renderer.GLState;
import org.oscim.renderer.GLViewport;
import org.oscim.renderer.MapRenderer;
import org.oscim.renderer.bucket.SymbolBucket;
import org.oscim.renderer.bucket.SymbolItem;
import org.oscim.renderer.bucket.TextureBucket;

/**
 * A picture at one place: my position, or an end of a route. The picture goes to the chip only when it changes, and the chip moves and turns it.
 * VTM's LocationTextureLayer uploads the same picture again for every frame. This is the top layer, so the time to draw one frame is measured here too.
 */
final class Me extends BucketRenderer {
    private final GLMatrix spin = new GLMatrix();
    private Bitmap face, loaded;
    private double x, y;
    private float dir;
    private final Me car;
    /** My position: lies on the map and turns with dir */
    Me() { this(null); }
    /** An end of a route: always stands upright, however the map is turned or tilted, and is hidden while the car is right next to it */
    Me(Me car) { this.car = car; }
    private static final int ROOM = 110;                       // pixels on the map. In 3D about 65 are left on the screen: half of my position and the height of the pin
    private synchronized boolean near(double x, double y, double scale) { return face != null && Math.hypot(x - this.x, y - this.y) * scale * Tile.SIZE < ROOM; }
    /** time to draw one frame (ms, smoothed) */
    volatile float cost;

    /** On the main thread. Hidden if face is null */
    synchronized void put(Bitmap face, double x, double y, float dir) { this.face = face; this.x = x; this.y = y; this.dir = dir; }

    @Override public synchronized void update(GLViewport v) {
        cost += (Math.min(500, System.currentTimeMillis() - MapRenderer.frametime) - cost) * .05f;
        if (face != loaded) {
            loaded = face;
            buckets.clear();
            if (face == null) { setReady(false); return; }
            SymbolBucket b = new SymbolBucket(); SymbolItem s = SymbolItem.pool.get();
            s.set(0, 0, face, car != null); b.pushSymbol(s); buckets.set(b);
            compile();
        }
    }
    @Override public synchronized void render(GLViewport v) {
        if (car != null && car.near(x, y, v.pos.scale)) return;
        GLState.test(false, false); GLState.blend(true);
        buckets.bind();
        mMapPosition.x = x; mMapPosition.y = y; mMapPosition.scale = v.pos.scale;
        setMatrix(v, false);
        spin.setRotation(dir, 0, 0, 1); v.mvp.multiplyRhs(spin);
        TextureBucket.Renderer.draw(buckets.get(), v, 1);
    }
}
