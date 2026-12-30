package com.oneironauticks.driverecorder;

import android.graphics.Canvas;

import java.util.Arrays;
import java.util.Locale;

/**
 * The guidance box on the map of this drive: arrow, distance and road. Below them the lanes, the turn after this one and the arrival, each only if it came.
 * If the way to the turn after this one is known (Ahead), that turn has a row of its own. Otherwise it shares the last row with the arrival.
 * It sits below the speed: beside it, it would cover the road ahead of the car.
 * Arrows and lanes stay the same for minutes, so they are part of the kept picture (stamp). Only the text is drawn each time.
 */
final class Guide extends Hud {
    static final int WIDE = 420, THIN = 300;
    private static final int LANES = 60, ROW = 54, WHITE = 0xffffffff;
    private boolean lanes, then, foot; private float head;
    Guide(Skin s, Live v) { super(s, v); }

    @Override String said() { return v.turn == null ? "" : v.turn.all; }
    /** Works out which rows there are in this width. Returns the height */
    float lay(float wide) {
        Turn t = v.turn; head = wide < WIDE ? 104 : 130;
        lanes = t.lanes != null && cell(wide) >= 26; then = seen(t.then) && !t.then.far.isEmpty(); foot = next() || !t.rest.isEmpty() || t.arrive >= 0 || t.left >= 0;
        return head + (lanes ? LANES : 0) + (then ? ROW : 0) + (foot ? ROW : 0) + (lanes || then || foot ? 8 : 0);
    }
    private float cell(float wide) { return Math.min(52, (wide - 56) / v.turn.lanes.length); }
    private static boolean seen(Turn t) { return t != null && t.arrow != null && t.arrow.drawn(); }
    /** Whether the turn after this one is in the last row */
    private boolean next() { return !then && seen(v.turn.then); }
    /** From the top of a row to its text, 1 = the last row, 2 = the one above it */
    private float row(int up) { return h - 8 - up * ROW + 34; }

    @Override void paint(Canvas c) {
        Turn t = v.turn; if (t == null) return;
        plate(c, 0, 0, (int) w, (int) h, t.look + lanes + then + foot);
        boolean thin = w < WIDE; float x = !seen(t) ? 40 : thin ? 96 : 128, most = w - x - 24;
        String name = !t.road.isEmpty() ? t.road : t.arrow == null ? "" : t.arrow.say();
        if (t.far.isEmpty()) fitted(c, name, x, head / 2 + 12, most, thin ? 28 : 36, WHITE);
        else {
            float size = thin ? 54 : 72, small = thin ? 24 : 30, k = Math.min(1, most / (s.width(t.far, size, Skin.BOLD) + 8 + s.width(t.unit, small, Skin.MEDIUM))), y = name.isEmpty() ? head / 2 + size * .36f * k : thin ? 62 : 79;
            s.text(c, t.unit, s.text(c, t.far, x, y, size * k, Skin.BOLD, WHITE) + 8, y, small * k, Skin.MEDIUM, s.onBrand2);
            if (!name.isEmpty()) fitted(c, name, x + 2, thin ? 91 : 115, most - 2, thin ? 22 : 26, WHITE);
        }
        if (then) following(c, t.then, row(foot ? 2 : 1), thin);
        if (foot) foot(c, t, row(1));
    }
    /** How far the turn after this one is from it, and where it leads */
    private void following(Canvas c, Turn t, float y, boolean thin) {
        float x = fitted(c, (thin ? "" : Words.say("이어서 ", "Then ")) + t.far + " " + t.unit, 66, y, w - 28 - 66, 22, s.title) + 18, most = w - 28 - x; String name = t.road.isEmpty() ? t.arrow.say() : t.road;
        if (most > 44) fitted(c, name, Math.max(x, w - 28 - s.width(name, 22, Skin.MEDIUM)), y, most, 22, s.line1);
    }
    /** Two things at most: the turn after this one and the arrival, or without such a turn the way left and the arrival */
    private void foot(Canvas c, Turn t, float y) {
        String time = Words.arrival(t), way = t.rest.isEmpty() ? "" : t.rest + " " + t.restUnit, first = way.isEmpty() ? time : way, last = way.isEmpty() ? "" : time;
        if (next()) {
            first = t.then.arrow.say(); last = time.isEmpty() ? way : time;
            String whole = Words.say("이어서 ", "Then ") + (first.startsWith("U-") ? first : first.substring(0, 1).toLowerCase(Locale.US) + first.substring(1)); if (room(whole, last)) first = whole;
        }
        if (!room(first, last)) last = "";
        fitted(c, first, 66, y, w - 28 - 66, 22, s.title); s.text(c, last, w - 28 - s.width(last, 22, Skin.PLAIN), y, 22, Skin.PLAIN, s.line1);
    }
    private boolean room(String first, String last) { return 66 + s.width(first, 22, Skin.MEDIUM) + 12 + s.width(last, 22, Skin.PLAIN) <= w - 28; }
    @Override void stamp(Canvas c, float w, float h) {
        Turn t = v.turn; boolean thin = w < WIDE; panel(c, w, h, head);
        if (seen(t)) t.arrow.draw(c, s, thin ? 14 : 20, 16, thin ? 74 : 98, 2.9f, WHITE, 0x59ffffff);
        if (lanes) {
            float one = cell(w), x = (w - one * t.lanes.length) / 2, y = head + 8, size = Math.min(34, one - 4);
            for (int[] a : t.lanes) {
                boolean mine = a[0] == 1; if (mine) s.box(c, x + 3, y, one - 6, 46, Math.min(16, one / 3), s.tone[0]);
                if (a.length > 1) Arrow.lane(c, s.p, x + (one - size) / 2, y + 23 - size / 2, size, 2.5f, mine ? s.toneIn[0] : s.line2, Arrays.copyOfRange(a, 1, a.length));
                x += one;
            }
        }
        if (then) t.then.arrow.draw(c, s, 26, row(foot ? 2 : 1) - 23, 30, 2.5f, s.ink, s.track);
        if (foot) (next() ? t.then.arrow : Arrow.GOAL).draw(c, s, 26, row(1) - 23, 30, 2.5f, s.ink, s.track);
    }
}
