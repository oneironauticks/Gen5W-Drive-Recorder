package com.oneironauticks.driverecorder;

import android.graphics.Canvas;

import java.util.Locale;

/**
 * The guidance box on the map of this drive: arrow, distance and road. Below them the lanes, the turn after this one and the arrival, each only if it came.
 * If the turn after this one follows closely and the way to it is known (Ahead), it has a row of its own. Otherwise it shares the last row with the arrival.
 * It sits in the top left corner, away from the road ahead, and even with every row it ends above the handle that folds the menu.
 * Arrows and lanes stay the same for minutes, so they are part of the kept picture (stamp). Only the text is drawn each time.
 */
final class Guide extends Hud {
    static final int WIDE = 344, THIN = 284;
    private static final int LANES = 46, ROW = 42, SIDE = 24, WHITE = 0xffffffff;
    private boolean lanes, then, foot; private float head;
    Guide(Skin s, Live v) { super(s, v); }

    @Override String said() { return v.turn == null ? "" : v.turn.all; }
    /** Works out which rows there are in this width. Returns the height */
    float lay(float wide) {
        Turn t = v.turn; head = wide < WIDE ? 92 : 102;
        lanes = t.lanes != null && cell(wide) >= 26; then = seen(t.then) && !t.then.far.isEmpty(); foot = next() || !t.rest.isEmpty() || t.arrive >= 0 || t.left >= 0;
        return head + (lanes ? LANES : 0) + (then ? ROW : 0) + (foot ? ROW : 0) + (lanes || then || foot ? 8 : 0);
    }
    private float cell(float wide) { return Math.min(46, (wide - 44) / v.turn.lanes.length); }
    private static boolean seen(Turn t) { return t != null && t.arrow != null && t.arrow.drawn(); }
    /** Whether the turn after this one is in the last row */
    private boolean next() { return !then && seen(v.turn.then); }
    /** From the top of a row to its text, 1 = the last row, 2 = the one above it */
    private float row(int up) { return h - 8 - up * ROW + 28; }

    @Override void paint(Canvas c) {
        Turn t = v.turn; if (t == null) return;
        plate(c, 0, 0, (int) w, (int) h, t.look + lanes + then + foot);
        boolean thin = w < WIDE; float x = !seen(t) ? 32 : thin ? 90 : 110, most = w - x - 20;
        String name = !t.road.isEmpty() ? t.road : t.arrow == null ? "" : t.arrow.say();
        if (t.far.isEmpty()) {
            float size = thin ? 27 : 31; if (t.road.isEmpty()) size *= Math.min(1, most / s.width(name, size, Skin.MEDIUM));       // a name of ours is never cut
            fitted(c, name, x, head / 2 + 11, most, size, WHITE);
        } else {
            float size = thin ? 50 : 58, small = thin ? 23 : 25, k = Math.min(1, most / (s.width(t.far, size, Skin.BOLD) + 8 + s.width(t.unit, small, Skin.MEDIUM))), y = name.isEmpty() ? head / 2 + size * .36f * k : thin ? 52 : 60;
            s.text(c, t.unit, s.text(c, t.far, x, y, size * k, Skin.BOLD, WHITE) + 8, y, small * k, Skin.MEDIUM, s.onBrand2);
            if (!name.isEmpty()) fitted(c, name, x + 2, thin ? 81 : 91, most - 2, thin ? 21 : 23, WHITE);
        }
        if (then) following(c, t.then, row(foot ? 2 : 1), thin);
        if (foot) foot(c, t, row(1));
    }
    /** How far the turn after this one is from it, and where it leads. A name of ours is there only as a whole, the arrow says the same */
    private void following(Canvas c, Turn t, float y, boolean thin) {
        float x = fitted(c, (thin ? "" : Words.say("이어서 ", "Then ")) + t.far + " " + t.unit, 62, y, w - SIDE - 62, 21, s.title) + 16, most = w - SIDE - x; boolean ours = t.road.isEmpty(); String name = ours ? t.arrow.say() : t.road;
        if (most > (ours ? .75f * s.width(name, 21, Skin.MEDIUM) : 44)) fitted(c, name, Math.max(x, w - SIDE - s.width(name, 21, Skin.MEDIUM)), y, most, 21, s.line1);
    }
    /** Two things at most: the turn after this one and the arrival, or without such a turn the way left and the arrival */
    private void foot(Canvas c, Turn t, float y) {
        String time = Words.arrival(t), way = t.rest.isEmpty() ? "" : t.rest + " " + t.restUnit, first = way.isEmpty() ? time : way, last = way.isEmpty() ? "" : time;
        if (next()) {
            first = t.then.arrow.say(); last = time.isEmpty() ? way : time;
            String whole = Words.say("이어서 ", "Then ") + (first.startsWith("U-") ? first : first.substring(0, 1).toLowerCase(Locale.US) + first.substring(1)); if (room(whole, last)) first = whole;
        }
        if (!room(first, last)) last = "";
        fitted(c, first, 62, y, w - SIDE - 62, 21, s.title); s.text(c, last, w - SIDE - s.width(last, 21, Skin.PLAIN), y, 21, Skin.PLAIN, s.line1);
    }
    private boolean room(String first, String last) { return 62 + s.width(first, 21, Skin.MEDIUM) + 10 + s.width(last, 21, Skin.PLAIN) <= w - SIDE; }
    @Override void stamp(Canvas c, float w, float h) {
        Turn t = v.turn; boolean thin = w < WIDE; panel(c, w, h, head);
        if (seen(t)) t.arrow.draw(c, s, thin ? 12 : 16, thin ? 12 : 11, thin ? 68 : 80, 2.9f, WHITE, 0x59ffffff);
        if (lanes) {
            float one = cell(w), x = (w - one * t.lanes.length) / 2, y = head + 5, size = Math.min(30, one - 4);
            for (int[] a : t.lanes) {
                boolean mine = a[0] > 0; if (mine) s.box(c, x + 2, y, one - 4, 38, Math.min(14, one / 3), s.tone[0]);
                if (a.length > 1) Arrow.lane(c, s.p, x + (one - size) / 2, y + 19 - size / 2, size, 2.5f, mine ? s.toneIn[0] : s.line2, s.toneIn[0] & 0xffffff | 0x59000000, a);
                else s.dot(c, x + one / 2, y + 19, 3, s.line2);         // a lane without an arrow is still a lane to count
                x += one;
            }
        }
        if (then) t.then.arrow.draw(c, s, SIDE, row(foot ? 2 : 1) - 21, 28, 2.5f, s.ink, s.track);
        if (foot) (next() ? t.then.arrow : Arrow.GOAL).draw(c, s, SIDE, row(1) - 21, 28, 2.5f, s.ink, s.track);
    }
}
