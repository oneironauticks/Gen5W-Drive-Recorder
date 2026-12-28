package com.oneironauticks.driverecorder;

import android.graphics.Canvas;

import java.util.ArrayList;
import java.util.List;

/** Places text and buttons from the left and goes to the next line when there is no room. The places are worked out once when the content changes, and drawing uses them as they are. */
final class Flow {
    private static final class Bit { String name, icon; String[] lines; boolean strong, can; float x, y, w, h, size; int color; }
    private final List<Bit> all = new ArrayList<>(); private final Skin s; private final float left, wide, gap, between; private final int soft;
    private float x, y, tall; private int first;
    /** the farthest right reached */
    float far;
    /** soft = background of a button that may be pressed or left alone */
    Flow(Skin s, float left, float top, float wide, float gap, float between, int soft) { this.s = s; this.left = x = far = left; y = top; this.wide = wide; this.gap = gap; this.between = between; this.soft = soft; }

    void button(String name, String text, String icon, boolean strong, boolean can) {
        Bit b = new Bit(); b.name = name; b.icon = icon; b.lines = new String[] { text }; b.strong = strong; b.can = can; b.w = s.width(text, 22, Skin.MEDIUM) + 56 + (icon == null ? 0 : 38); b.h = 60; put(b);
    }
    void text(String text, float size, int color, float after) {
        if (text.isEmpty()) return;
        Bit b = new Bit(); b.size = size; b.color = color; b.lines = s.wrap(text, size, Skin.PLAIN, wide); for (String l : b.lines) b.w = Math.max(b.w, s.width(l, size, Skin.PLAIN)); b.w += after; b.h = 30 * b.lines.length; put(b);
    }
    private void put(Bit b) { if (x > left && x + b.w > left + wide) line(gap); b.x = x; x += b.w + between; far = Math.max(far, b.x + b.w); tall = Math.max(tall, b.h); all.add(b); }
    /** New line. space down to the next one */
    void line(float space) { if (tall == 0) return; for (; first < all.size(); first++) { Bit b = all.get(first); b.y = y + (tall - b.h) / 2; } y += tall + space; x = left; tall = 0; }
    /** Everything is placed. The bottom end */
    float end() { line(0); return y; }

    void paint(Canvas c, Hud h) {
        for (Bit b : all) {
            if (b.name == null) { for (int i = 0; i < b.lines.length; i++) s.text(c, b.lines[i], b.x, b.y + 30 * i + 22, b.size, Skin.PLAIN, b.color); continue; }
            button(c, h, s, b.name, b.lines[0], b.icon, b.x, b.y, b.w, b.strong ? s.brand : soft, b.strong ? 0xffffffff : s.title, b.can);
        }
    }
    /** Faded if it cannot be pressed. The background changes while it is pressed */
    static void button(Canvas c, Hud h, Skin s, String name, String text, String icon, float x, float y, float w, int face, int ink, boolean can) {
        int thin = can ? 0xffffffff : 0x73ffffff;
        s.box(c, x, y, w, 60, 22, face & thin); if (name.equals(h.pressed)) s.box(c, x, y, w, 60, 22, s.track);
        if (icon != null) s.icon(c, icon, x + 28, y + 17, 26, 1.6f, ink & thin);
        s.text(c, text, x + (icon == null ? 28 : 66), y + 38, 22, Skin.MEDIUM, ink & thin);
        if (can) h.spot(name, x, y, w, 60, 5);
    }
}
