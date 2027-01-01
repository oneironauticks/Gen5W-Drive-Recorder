package org.oscim.renderer.bucket;

import org.oscim.layers.tile.MapTile;
import org.oscim.theme.styles.LineStyle;

/**
 * Draws the lines of a map tile that look the same with one command. VTM puts the lines of a tile one after another into the graphics memory, and every line begins and ends with a doubled corner,
 * so buckets that follow each other there can be drawn as one strip: the same picture in the same order. Belongs to its tile and goes with it.
 * This class is in this package because how many corners a bucket has is open only to it.
 */
public final class Joined extends MapTile.TileData {
    private final RenderBucket[] all; private final int[] own;                // as VTM has put them: the buckets, and how many corners each of them has
    /** The scale for which they are joined now, 0 = not joined yet */
    public double at;

    public Joined(RenderBuckets b) {
        int n = 0; for (RenderBucket r = b.get(); r != null; r = r.next) n++;
        all = new RenderBucket[n]; own = new int[n]; n = 0;
        for (RenderBucket r = b.get(); r != null; r = r.next) { own[n] = r.numVertices; all[n++] = r; }
    }
    /** Each one by itself again, before their widths change */
    public void apart() { for (int i = 0; i < all.length; i++) { all[i].next = i + 1 < all.length ? all[i + 1] : null; all[i].numVertices = own[i]; } }
    public void together() {
        for (RenderBucket r = all.length == 0 ? null : all[0]; r != null; r = r.next)
            while (r.next != null && same(r, r.next)) { r.numVertices += r.next.numVertices; r.next = r.next.next; }
    }
    private static boolean same(RenderBucket p, RenderBucket q) {
        if (p.type != RenderBucket.LINE || q.type != RenderBucket.LINE) return false;
        LineBucket a = (LineBucket) p, b = (LineBucket) q; LineStyle s = a.line, t = b.line; float wide = a.scale * s.width;
        return s.color == t.color && Math.abs(b.scale * t.width - wide) < wide * .004f && a.roundCap == b.roundCap && a.scale < 1 == b.scale < 1 && s.blur == t.blur && s.fadeScale == t.fadeScale
                && a.heightOffset == b.heightOffset && s.heightOffset == t.heightOffset && !(s.outline | t.outline | s.fixed | t.fixed);
    }
    @Override protected void dispose() { }
}
