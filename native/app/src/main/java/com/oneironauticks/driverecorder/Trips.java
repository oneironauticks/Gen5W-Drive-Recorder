package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Set;

/** The list of the history. Newest first, slides up and down. At the end the number of records and the space they take. Several can be chosen for deletion */
final class Trips extends Hud {
    private static final int PAD = 10, ROW = 90, FOOT = 36, MORE = 64;
    /** how many are read at once: Deck asks and Saved answers */
    static final int PAGE = 200;
    static final class Book {
        /** null if it could not be read */
        Trip[] all; long count, bytes;
        static Book read(String text) { Book b = new Book(); try { JSONObject o = new JSONObject(text); b.count = o.optLong("count"); b.bytes = o.optLong("bytes"); b.all = Trip.saved(o.getJSONArray("all")); } catch (JSONException e) { /* could not be read */ } return b; }
    }
    /** null if not received yet */
    Trip[] all; Trip picked;
    /** Number and size of all saved drives (bytes) */
    long count, bytes;
    /** numbers of those chosen for deletion. null if not choosing */
    Set<Long> marked;
    private float at;                                          // how far it is scrolled
    Trips(Skin s, Live v) { super(s, v); }
    /** To the top */
    void top() { at = 0; }

    private float end() { return all == null ? 0 : Math.max(0, all.length * ROW + 2 * PAD + FOOT + (more() ? MORE : 0) - h); }
    private boolean more() { return all.length < count; }
    /** "38 drives, 2.1 MB" */
    String foot() {
        String size = bytes > 0 ? ", " + fixed(Math.max(.1, bytes / 1e6), 1) + " MB" : "";
        return (more() ? Words.say(count + "개 중 " + all.length + "개 표시", all.length + " of " + count + " drives") : Words.say("주행 " + all.length + "개", all.length + (all.length == 1 ? " drive" : " drives"))) + size;
    }
    @Override int grab(float x, float y) { return SCROLL; }
    @Override boolean scroll(float d) { float was = at; at = Math.max(0, Math.min(end(), at + d)); return at != was; }

    @Override void paint(Canvas c) {
        s.box(c, 0, 0, w, h, 36, s.raise); s.ring(c, 0, 0, w, h, 36);
        if (all == null) return;
        at = Math.min(at, end());                              // shorter after a delete
        Path round = new Path(); round.addRoundRect(new RectF(2, 2, w - 2, h - 2), 34, 34, Path.Direction.CW); c.save(); c.clipPath(round);
        for (int i = Math.max(0, (int) ((at - PAD) / ROW)); i < all.length; i++) {
            float y = PAD + i * ROW - at; if (y >= h) break;
            Trip t = all[i]; boolean on = t == picked; float wide = w - 2 * PAD;
            if (on || ("row" + i).equals(pressed)) s.box(c, PAD, y, wide, ROW, 28, s.face);
            if (on) s.ring(c, PAD, y, wide, ROW, 28);
            s.box(c, PAD + 12, y + 12, 62, 66, 21, on ? s.brand : s.tone[0]); int ink = on ? 0xffffffff : s.toneIn[0];
            s.center(c, Words.month(t.start), PAD + 43, y + 36, 17, Skin.MEDIUM, ink); s.center(c, Words.date(t.start), PAD + 43, y + 64, 28, Skin.BOLD, ink);
            String day = Words.weekday(t.start) + " " + Words.clock(t.start); if (marked != null && s.width(day, 22, Skin.BOLD) > wide - 144) day = day.substring(0, 3) + " " + Words.clock(t.start);          // place of the selection circle (long weekdays in English)
            s.text(c, day, PAD + 88, y + 38, 22, on ? Skin.BOLD : Skin.MEDIUM, on ? s.title : s.line1);
            s.text(c, far(t.distance) + " " + Units.now.far, PAD + 88, y + 66, 19, Skin.PLAIN, s.line2);
            if (marked != null) { float cx = PAD + wide - 32, cy = y + 32; if (marked.contains(t.id)) { s.dot(c, cx, cy, 15, s.brand); s.icon(c, Skin.CHECK, cx - 11, cy - 11, 22, 2.6f, 0xffffffff); } else { s.dot(c, cx, cy, 15, s.line2); s.dot(c, cx, cy, 13, on ? s.face : s.raise); } }
            s.right(c, Words.time(t.time()), PAD + wide - 16, y + 66, 19, Skin.PLAIN, s.line2);
            spot("row" + i, PAD, y, wide, ROW, 0);
        }
        float y = PAD + all.length * ROW + PAD - at;
        if (more() && y < h) { boolean down = "more".equals(pressed); s.box(c, PAD, y, w - 2 * PAD, 56, 22, down ? s.track : s.face); s.center(c, Words.say("이전 기록 더 보기", "Show older drives"), w / 2, y + 35, 20, Skin.MEDIUM, s.title); spot("more", PAD, y, w - 2 * PAD, 56, 4); }
        if (more()) y += MORE;
        if (y < h && all.length > 0) s.center(c, foot(), w / 2, y + 17, 18, Skin.PLAIN, s.line2);
        c.restore();
    }
}
