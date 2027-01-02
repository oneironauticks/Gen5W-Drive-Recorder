package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.LinkedHashMap;
import java.util.Map;

/** A list for ticking maps, in the place of Depot, which opens it: a title, the rows, and below them how full the storages get, what was chosen and the button. Order lists the maps to download, Stick those on a USB drive */
abstract class Picker extends Hud {
    static final int HEAD = 126, PAD = 30, ROW = 72, DISKS = 62, FOOT = DISKS + 92;
    static final int PLAIN = 0, LEADS = 1, OFF = 2, ON = 3;    // at the right end of a row: nothing, an arrow, a circle, a ticked circle
    boolean open; Atlas m; float at;                           // how far the list is scrolled
    /** id of every ticked map and its size in bytes, in the order they were ticked */
    final Map<String, Long> ticked = new LinkedHashMap<>();
    Picker(Skin s, Live v) { super(s, v); }

    abstract void lay(Atlas now);
    abstract int count();
    abstract void row(Canvas c, int i, float y);
    abstract void foot(Canvas c);
    /** The small line on top, and the large one */
    abstract String title(); abstract String head();
    abstract void tick(String id);
    void shut() { open = false; }
    void clear() { shut(); ticked.clear(); }
    /** The ids of the ticked maps for MapUpdate. Then nothing is ticked any more */
    String take() { StringBuilder b = new StringBuilder(); for (String id : ticked.keySet()) b.append(b.length() > 0 ? "," : "").append(id); clear(); return b.toString(); }
    /** How many bytes are missing for the ticked maps */
    final long lack() { return m.lack(ticked); }
    final long bytes() { long n = 0; for (long b : ticked.values()) n += b; return n; }

    @Override int grab(float x, float y) { return y > HEAD && y < low() && end() > 0 ? SCROLL : TAP; }
    final float low() { return h - 8 - FOOT; }
    private float end() { return Math.max(0, ROW * count() + 12 - (low() - HEAD)); }
    @Override boolean scroll(float d) { float was = at; at = Math.max(0, Math.min(end(), at + d)); return at != was; }

    @Override void stamp(Canvas c, float w, float h) { panel(c, w, h, HEAD); s.box(c, 8, low(), w - 16, FOOT, 32, s.raise); s.box(c, 8, low(), w - 16, 32, 0, s.raise); }
    @Override void paint(Canvas c) {
        if (m == null) return;
        plate(c, 0, 0, (int) w, (int) h, ""); s.text(c, title(), 28, 37, 20, Skin.MEDIUM, 0xffffffff);
        float edge = pill(c, "up", Words.say("뒤로", "Back"), w - 28, 54, 0x2bffffff, 0xffffffff); String t = head(); s.text(c, t, 28, 96, 36 * Math.min(1, (edge - 44) / s.width(t, 36, Skin.BOLD)), Skin.BOLD, 0xffffffff);
        foot(c);
        at = Math.max(0, Math.min(at, end())); Path sheet = new Path(); sheet.addRoundRect(new RectF(8, HEAD, w - 8, h - 8), 32, 32, Path.Direction.CW); c.save(); c.clipPath(sheet); c.clipRect(0, HEAD, w, low());
        float y = HEAD + 6 - at; for (int i = 0; i < count(); i++) { if (y > low()) break; if (y + ROW > HEAD) row(c, i, y); y += ROW; }
        c.restore(); thumb(c, HEAD + 12, low(), at, end());
    }
    /** One row: the name (here = we are there), more below it, and at the right what it ends with and its mark. Without a key it cannot be pressed */
    final void line(Canvas c, float y, String key, String name, boolean here, String more, String ends, int ink, int mark) {
        float right = w - PAD, mid = y + ROW / 2f;
        if (!key.isEmpty() && key.equals(pressed)) s.box(c, 16, y + 2, w - 32, ROW - 4, 22, s.track);
        if (mark == ON) { s.dot(c, right - 17, mid, 17, s.brand); s.icon(c, Skin.CHECK, right - 29, mid - 12, 24, 2.6f, 0xffffffff); } else if (mark == OFF) { s.dot(c, right - 17, mid, 17, s.line2); s.dot(c, right - 17, mid, 15, s.face); }
        if (mark == LEADS) { right -= 30; s.icon(c, Skin.NEXT, right + 6, y + 25, 22, 2.2f, s.line2); } else if (mark != PLAIN) right -= ends.isEmpty() ? 34 : 48;
        float edge = right - s.width(ends, 20, Skin.MEDIUM), tag = here ? near(c, 0, 0, false) + 10 : 0; s.text(c, ends, edge, y + 43, 20, Skin.MEDIUM, ink);
        float end = fit(c, name, PAD, y + 31, edge - 14 - PAD - tag, s.title); if (here) near(c, end + 10, y + 10, true);
        s.text(c, more, PAD, y + 56, 18, Skin.PLAIN, s.line2);
        float a = Math.max(y, HEAD), b = Math.min(y + ROW, low()); if (!key.isEmpty() && b > a) spot(key, 8, a, w - 16, b - a, 0);
    }
    /** Below the list: what was chosen, more about it (bad = a reason why it cannot be done), and the button */
    final void foot(Canvas c, String line, String more, boolean bad, String go, boolean can) {
        float wide = s.width(go, 22, Skin.MEDIUM) + 56, y = low() + DISKS, most = w - 2 * PAD - wide - 16; Depot.gauges(c, s, m.plan(ticked), low() + 16, w);
        s.text(c, line, PAD, y + 40, 22 * Math.min(1, most / s.width(line, 22, Skin.MEDIUM)), Skin.MEDIUM, s.title); s.text(c, more, PAD, y + 67, 18 * Math.min(1, most / s.width(more, 18, Skin.PLAIN)), Skin.PLAIN, bad ? s.toneIn[3] : s.line1);
        Flow.button(c, this, s, "get", go, null, w - PAD - wide, y + 16, wide, s.brand, 0xffffffff, can);
    }
    static String none() { return Words.say("고른 지도 없음", "No maps chosen"); }
    static String queued() { return Words.say("받을 예정", "In the queue"); }
    static String stored() { return Words.say("저장됨", "Stored"); }
    static String noRoom() { return Words.say("공간 부족", "No room"); }
    /** The storage a person chose for new maps, "" if the app chooses. Then only that one counts, and the texts about room name it: the other may be nearly empty */
    final String only() { return m.storages.length > 1 ? m.into : ""; }
    /** How much room is missing for the ticked maps, and what is kept free there: the free room alone may look like enough */
    final String lacking() { long miss = 0, kept = 0; for (Atlas.Plan p : m.plan(ticked)) if (p.miss > 0) { miss += p.miss; kept += p.kept; } String n = Shelf.mb(Math.max(1e6, miss)), k = Shelf.mb(kept); return Words.say("공간 " + n + " 부족 (예약 " + k + " 제외)", n + " short (" + k + " is reserved)"); }
}
