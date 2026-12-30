package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** Background of screens that cover the whole map. Used as it is, it shows one line of text: valet mode is on, there are no saved drives, or the country is unknown. A folded menu must be possible to unfold here too */
class Blank extends Hud {
    String text = ""; float left = DOCK, right = EDGE; boolean foldL, fixed, maps;       // right = width covered on the right, maps = with the button for managing maps
    Blank(Skin s, Live v) { super(s, v); }
    @Override void paint(Canvas c) {
        back(c); s.center(c, text, (left + w - right) / 2, h / 2 + 9, 26, Skin.PLAIN, s.line1);
        if (!fixed) handle(c, "foldl", left - 8, h / 2, foldL); else { float x = pill(c, "legal", Legal.title(), w - Math.max(right, edge(w)), EDGE, s.face, s.title); if (maps) pill(c, "store", Shelf.manage(), x - 12, EDGE, s.face, s.title); }
    }
    /** background color */
    final void back(Canvas c) {
        c.drawColor(s.night ? 0xff12111f : 0xffefedfb);
        glow(c, .25f * w, 1.1f * h, .5f * w, h, s.night ? 0xff1b2347 : 0xffd6e6ff); glow(c, .92f * w, 0, .5f * w, .9f * h, s.night ? 0xff2b1d3f : 0xfff7dcef);
    }
    private void glow(Canvas c, float x, float y, float rx, float ry, int color) {
        Paint p = s.p; p.setStyle(Paint.Style.FILL); p.setColor(0xffffffff);
        p.setShader(new RadialGradient(0, 0, 100, new int[] { color, color & 0xffffff }, new float[] { 0, 1 }, Shader.TileMode.CLAMP));
        c.save(); c.clipRect(0, 0, w, h); c.translate(x, y); c.scale(rx / 100, ry / 100); c.drawCircle(0, 0, 100, p); c.restore(); p.setShader(null);
    }
}
