package com.oneironauticks.driverecorder;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What floats on the map. Split up so that only what changed is drawn again. This file has the numbers panel and the map buttons, shared by two screens, and the speed of this drive. The rest: Rail (menu), Trips (list of the history), Trend (efficiency), Share, Legal (licenses), Shelf (managing maps), Blank (when there is nothing to show).
 * What never changes in the numbers panel (background, pattern, boxes) is kept as one picture, and the worker thread draws the altitude graph. The screen thread draws only two pictures and the text.
 * Uses only Canvas.
 */
abstract class Hud {
    /** width covered by what floats on the map (16 at the edge, 12 in between): menu 112, list 312, numbers panel 556 */
    static final int EDGE = 16, DOCK = 140, LIST = 464, PANEL = 656;
    /** How far the right-hand panels stay from the end of a wide window. The button that opens the stock panel floats on the last 80 pixels (174 to 366 from the top) and covered text of the panels. While the stock panel is open, that button is on the stock side */
    static int edge(float w) { return w >= SLIM ? EDGE + 72 : EDGE; }
    /** if we use less width than this (the stock right panel is open: 1280), use the layout for a narrow screen */
    static final int SLIM = 1600;
    Skin s; final Live v;
    /** Place and size in the window, and whether it is visible. Set by Deck */
    float x, y, w, h; boolean on;
    /** The button pressed now. null if there is none */
    String pressed;
    private final List<Object[]> spots = new ArrayList<>();
    Hud(Skin s, Live v) { this.s = s; this.v = v; }

    /** The text to show now. If it equals what is on the screen (shown), it is not drawn again (Deck.tell) */
    String said() { return ""; }
    String shown = "";
    void draw(Canvas c) { spots.clear(); paint(c); }
    abstract void paint(Canvas c);
    void place(boolean on, float x, float y, float w, float h) { this.on = on; this.x = x; this.y = y; this.w = w; this.h = h; }
    /** A gesture that starts here: press only / slide up and down / scrub */
    static final int TAP = 0, SCROLL = 1, RUB = 2;
    int grab(float x, float y) { return TAP; }
    /** Shows what is d below. false if there is nowhere left to go */
    boolean scroll(float d) { return false; }
    void rub(float x) { }
    /** A place that can be pressed. Larger than what is seen */
    void spot(String name, float x, float y, float w, float h, float more) { spots.add(new Object[] { name, new RectF(x - more, y - more, x + w + more, y + h + more) }); }
    String hit(float x, float y) { for (Object[] o : spots) if (((RectF) o[1]).contains(x, y)) return (String) o[0]; return null; }

    /** String.format is slow on this car's Android (4.4), and drawing the numbers panel would call it several times */
    static String fixed(double v, int digits) {
        int ten = digits == 0 ? 1 : digits == 1 ? 10 : 100; long k = Math.round(Math.abs(v) * ten); String part = String.valueOf(k % ten);
        return (v < 0 && k > 0 ? "-" : "") + k / ten + (digits == 0 ? "" : "." + (digits == 2 && part.length() < 2 ? "0" : "") + part);
    }
    /** Like the "drive info" on the cluster, 0.1 is added only after a full 100 m (no rounding). 0.5 m is for leftovers of the math */
    static String far(double m) { double one = Units.now.length(), tenth = Math.floor((Math.max(0, m) + 0.5) / one * 10); return m < 100 * one ? fixed(tenth / 10, 1) : fixed(Math.floor(tenth / 10), 0); }
    /** The efficiency of a drive. "--" if there is none */
    static String eff(Trip t) { double e = t.shown(); return Double.isNaN(e) ? "--" : fixed(e, 1); }
    static String kwh(double wh) { return fixed(wh / 1000, Math.abs(wh) < 9950 ? 2 : 1); }

    // ---- shared by several panels ----
    private Bitmap plate; private String stamped;
    /** What never changes (background, pattern, boxes) is kept as one picture. stamp draws it again only when the size, day or night, language or key changes */
    final void plate(Canvas c, float x, float y, int wide, int high, String key) {
        key = wide + "/" + high + "/" + s.night + "/" + Lang.ko() + "/" + key;
        if (!key.equals(stamped)) { stamped = key; plate = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888); stamp(new Canvas(plate), wide, high); }
        c.drawBitmap(plate, x, y, null);
    }
    void stamp(Canvas c, float w, float h) { }
    /** The indigo panel (contour pattern) and the sheet on top of it, from top down. No sheet if top = h */
    final void panel(Canvas c, float w, float h, float top) {
        Paint p = s.p;
        p.setShader(new LinearGradient(w * .2f, 0, w * .8f, h, s.fill0, s.fill1, Shader.TileMode.CLAMP)); p.setColor(0xffffffff); p.setStyle(Paint.Style.FILL); c.drawRoundRect(new RectF(0, 0, w, h), 40, 40, p); p.setShader(null);
        c.save(); c.clipRect(2, 14, w - 2, top + 10);                         // the lower part under the sheet is not drawn
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(0x1cffffff);
        for (float[] k : CONTOUR) { if (Math.min(k[0], k[1]) > top) break; Path land = new Path(); land.moveTo(-20, k[0]); land.cubicTo(90, k[1], 150, k[2], 270, k[3]); land.cubicTo(390, 2 * k[3] - k[2], 460, k[4], 600, k[5]); c.drawPath(land, p); }
        p.setStyle(Paint.Style.FILL);
        c.restore();
        if (top < h) s.box(c, 8, top, w - 16, h - 8 - top, 32, s.face);
    }
    private static final float[][] CONTOUR = { { 30, -40, 80, 16, -60, 10 }, { 74, 8, 118, 60, -7, 54 }, { 118, 56, 156, 104, 46, 98 }, { 162, 104, 194, 148, 99, 142 }, { 206, 152, 232, 192, 152, 186 }, { 250, 200, 270, 236, 205, 230 }, { 294, 248, 308, 280, 258, 274 }, { 338, 296, 346, 324, 311, 318 } };
    /** Choice buttons: a light background on indigo, only the chosen one white. Named name0, name1, ... */
    final void segment(Canvas c, String name, String[] texts, int on, float x, float y, float wide) {
        float one = wide / texts.length; s.box(c, x, y, wide, 60, 22, 0x2bffffff);
        for (int i = 0; i < texts.length; i++) {
            float at = x + i * one; boolean down = (name + i).equals(pressed);
            if (i == on || down) s.box(c, at, y, one, 60, 22, i == on ? 0xffffffff : 0x2bffffff);
            s.center(c, texts[i], at + one / 2, y + 38, 22, i == on ? Skin.BOLD : Skin.PLAIN, i == on ? 0xff5040cc : 0xffffffff);
            spot(name + i, at, y, one, 60, 0);
        }
    }
    /** A button with text only. right is its right end. Returns the left end */
    final float pill(Canvas c, String name, String text, float right, float y, int color, int ink) {
        float wide = s.width(text, 22, Skin.MEDIUM) + 56, x = right - wide; boolean down = name.equals(pressed);
        s.box(c, x, y, wide, 60, 22, down && color == s.face ? s.raise : color); if (color == s.face) s.ring(c, x, y, wide, 60, 22);
        s.text(c, text, x + 28, y + 38, 22, Skin.MEDIUM, ink); spot(name, x, y, wide, 60, 5); return x;
    }
    /** The name in a row of a list: smaller if it is long, and cut if even that is not enough (letters smaller still are hard to read in the car). Returns its end */
    final float fit(Canvas c, String name, float x, float y, float most, int color) { return fitted(c, name, x, y, most, 22, color); }
    final float fitted(Canvas c, String name, float x, float y, float most, float size, int color) {
        float k = Math.min(1, most / s.width(name, size, Skin.MEDIUM));
        if (k < 0.75f) { k = 0.75f; while (name.length() > 1 && k * s.width(name + "...", size, Skin.MEDIUM) > most) name = name.substring(0, name.length() - 1); name = name.trim() + "..."; }
        return s.text(c, name, x, y, size * k, Skin.MEDIUM, color);
    }
    /** The mark on the map of this place. Returns its width */
    final float near(Canvas c, float x, float y, boolean seen) {
        String t = Words.say("현재 위치", "Here"); float wide = s.width(t, 17, Skin.MEDIUM) + 20;
        if (seen) { s.box(c, x, y, wide, 28, 14, s.tone[0]); s.text(c, t, x + 10, y + 20, 17, Skin.MEDIUM, s.toneIn[0]); }
        return wide;
    }
    /** How far a list between top and low is scrolled: at of end */
    final void thumb(Canvas c, float top, float low, float at, float end) {
        if (end <= 0) return;
        float room = low - top - 12, all = room + 24 + end, tall = Math.max(36, room * (room + 24) / all); s.box(c, w - 18, top + (room - tall) * at / end, 5, tall, 2.5f, s.track);
    }
    /** Fold handle: attached to the side of the panel, and moves to the edge of the screen when folded */
    final void handle(Canvas c, String name, float x, float mid, boolean right) {
        s.box(c, x, mid - 48, 32, 96, 16, name.equals(pressed) ? s.raise : s.face); s.ring(c, x, mid - 48, 32, 96, 16);
        if (!right) s.icon(c, Skin.BACK, x + 2, mid - 14, 28, 2, s.line1);
        else { c.save(); c.scale(-1, 1); s.icon(c, Skin.BACK, -(x + 2) - 28, mid - 14, 28, 2, s.line1); c.restore(); }
        spot(name, x, mid - 48, 32, 96, 22);
    }

    /**
     * Cluster speed: a small card on the right of the map, away from the road ahead. Below the number the speed limit and the camera ahead, while the stock map tells them (Live.limit).
     */
    static final class Speed extends Hud {
        static final int WIDE = 124, TALL = 312; private static final int WHITE = 0xffffffff;
        Speed(Skin s, Live v) { super(s, v); }
        /** while charging the car stands still, so the power coming in takes the place of a speed that is always 0 */
        private String big() { return !Double.isNaN(v.charge) ? v.charge < 0 ? "--" : fixed(v.charge, v.charge < 99.95 ? 1 : 0) : v.speed() < 0 ? "" : String.valueOf(v.speed()); }
        @Override String said() { return big() + "|" + !Double.isNaN(v.charge) + "|" + v.fast + "|" + v.limit + "|" + v.camera + "|" + v.away; }
        @Override void paint(Canvas c) {
            boolean go = Double.isNaN(v.charge), limit = go && v.limit > 0, away = go && !v.away.isEmpty(); String big = big(), unit = go ? Units.now.speed : "kW"; String[] kind = !go || v.camera == 0 ? new String[0] : s.wrap(Words.camera(v.camera), 19, Skin.MEDIUM, w - 24);
            float mid = w / 2, y = big.isEmpty() ? 8 : 94, tall = y + (limit ? 92 : 0) + (away ? 40 : 0) + (kind.length > 0 ? 18 + 22 * kind.length : 0) + 4;
            if (tall < 20) return;
            s.sheet(c, 0, 0, w, tall, 34);
            if (!big.isEmpty()) { s.center(c, big, mid, 62, 60 * Math.min(1, (w - 20) / s.width(big, 60, Skin.BOLD)), Skin.BOLD, go && v.fast ? s.rec : s.title); s.center(c, unit, mid, 85, 18, Skin.PLAIN, s.line1); }
            if (limit) { sign(c, mid, y + 42); y += 92; }
            if (away) { float size = v.camera == Cluster.INSIDE ? 18 : 22; s.box(c, 8, y, w - 16, 36, 18, s.stop); s.center(c, Words.away(v), mid, y + 18 + size * .36f, size, Skin.BOLD, WHITE); y += 40; }
            if (kind.length > 0) s.box(c, 8, y, w - 16, 14 + 22 * kind.length, 18, s.warmer);
            for (int i = 0; i < kind.length; i++) s.center(c, kind[i], mid, y + 25 + 22 * i, 19, Skin.MEDIUM, s.onWarm);
        }
        /** The road sign. With a traffic light in it if the camera watches one */
        private void sign(Canvas c, float x, float y) {
            boolean light = v.camera == Live.LIGHT || v.camera == Live.BOTH; String n = String.valueOf(v.limit);
            s.dot(c, x, y, 42, 0xffd8322f); s.dot(c, x, y, 34, s.night ? 0xfff5f3ff : WHITE); s.center(c, n, x, y + (light ? 21 : 13), n.length() > 2 ? 32 : 38, Skin.BOLD, 0xff17142b);
            if (light) { s.box(c, x - 18, y - 25, 36, 14, 7, 0xff17142b); s.dot(c, x - 10, y - 18, 4, 0xfff0544f); s.dot(c, x, y - 18, 4, 0xffffc53d); s.dot(c, x + 10, y - 18, 4, 0xff3ecf8e); }
        }
    }

    /** What is going on (Words.state), in the top left corner of the map or below the guidance box. Two lines where one would reach our own position. Nothing while there is nothing to tell */
    static final class State extends Hud {
        static final int WIDE = 440, TALL = 76;
        State(Skin s, Live v) { super(s, v); }
        @Override String said() { return Words.state(v); }
        @Override void paint(Canvas c) {
            String t = said(); if (t.isEmpty()) return;
            boolean plug = !Double.isNaN(v.charge) && !v.unsaved && v.note == null; float at = plug ? 54 : 24, wide = 0;
            String[] l = s.wrap(t, 22, Skin.PLAIN, w - at - 24); for (String x : l) wide = Math.max(wide, s.width(x, 22, Skin.PLAIN));
            s.sheet(c, 0, 0, at + wide + 24, 20 + 28 * l.length, 24); for (int i = 0; i < l.length; i++) s.text(c, l[i], at, 32 + 28 * i, 22, Skin.PLAIN, s.line1);
            if (plug) s.icon(c, Skin.EV, 22, 11, 26, 1.9f, s.ink);
        }
    }

    /**
     * "Power in use now", on top of the numbers panel of this drive: the total and four uses (the same values as the power usage on the stock split screen). It changes every 0.4 seconds, so it is separate: the numbers panel need not be drawn again for it.
     * The numbers panel (Numbers.uses) draws the names and shares.
     */
    static final class Power extends Hud {
        static final int WIDE = 496, TALL = 122, ROW = 114, THIN = 312, THICK = 184;
        static final int[] AT = { 0, 138, 252, 366 };                  // left ends of the four boxes. The drivetrain needs a sign and two digits, and battery care is wide because its name is long
        Power(Skin s, Live v) { super(s, v); }
        /** two digits like the stock screen. Shrinks to fit the box when it gets larger */
        static String kw(double v) { double a = Math.abs(v); return fixed(v, a < 9.995 ? 2 : a < 99.95 ? 1 : 0).replace('-', '−'); }
        @Override String said() {
            if (Double.isNaN(v.kw)) return "";
            StringBuilder b = new StringBuilder(kw(v.kw)); for (double k : v.now) b.append('|').append(kw(k)); return b.toString();
        }
        @Override void paint(Canvas c) {
            String all = said(); if (all.isEmpty()) return;
            String[] k = all.split("\\|"); float x = w - s.width(" kW", 20, Skin.PLAIN);
            s.text(c, " kW", x, 24, 20, Skin.PLAIN, s.line1); s.right(c, k[0], x, 24, 26, Skin.BOLD, s.title);
            s.right(c, Words.say("지금 ", "Now "), x - Math.max(s.width("0.00", 26, Skin.BOLD), s.width(k[0], 26, Skin.BOLD)) - 4, 24, 20, Skin.PLAIN, s.line1);
            if (w < WIDE) { for (int i = 0; i < 4; i++) { float y = Numbers.CELL + 46 + i / 2 * Numbers.CELLS; s.text(c, "kW", s.text(c, k[i + 1], i % 2 * Numbers.HALF, y, 24, Skin.BOLD, s.title) + 4, y, 17, Skin.PLAIN, s.line1); } return; }
            for (int i = 0; i < 4; i++) s.text(c, "kW", s.text(c, k[i + 1], AT[i], ROW, 28, Skin.BOLD, s.title) + 5, ROW, 18, Skin.PLAIN, s.line1);
        }
    }

    /** The numbers panel on the right: distance and time, efficiency and speed, energy used, altitude. Shared by this drive and the history */
    static final class Numbers extends Hud {
        private final Deck.Host host;
        /** The past drive to show. null for this drive */
        Trip past; boolean auto = true;
        private Graph graph, spare, making;                    // what is shown, what to draw next, what is being drawn now
        Numbers(Skin s, Live v, Deck.Host host) { super(s, v); this.host = host; }

        @Override void paint(Canvas c) {
            plate(c, 0, 0, (int) w, (int) h, Words.efficiency(past) + Units.now);
            Trip t = past != null ? past : v;
            if (slim()) { slim(c, t); return; }
            s.text(c, past != null ? Words.day(t.start) : Words.say("이번 주행", "Drive"), 28, 37, 20, Skin.MEDIUM, 0xffffffff);
            if (past != null) s.right(c, Words.clock(t.start) + " ~ " + Words.clock(t.stop), w - 28, 37, 20, Skin.PLAIN, s.onBrand2);
            else if (v.on) {
                String left = Words.clock(v.start); left = Words.say(left + " 출발", "Left at " + left);
                s.right(c, left, w - 28, 37, 20, Skin.PLAIN, s.onBrand2);
                if (!Double.isNaN(v.soc)) s.right(c, charge(v), w - 52 - s.width(left, 20, Skin.PLAIN), 37, 20, Skin.PLAIN, s.onBrand2);
            }
            float x = s.text(c, far(t.distance), 23, 121, 94, Skin.BOLD, 0xffffffff);
            s.text(c, Units.now.far, x + 12, 121, 32, Skin.PLAIN, s.onBrand2);
            time(c, Words.time(t.driving), w - 28, 121);
            fit(c, past != null || v.on ? Words.rests(t) : hint(), 28, 151, 20, w - 56, s.onBrand2);

            float one = one(), first = w - 60 - 2 * one;
            value(c, 20, first, eff(t), Units.now.eff);
            value(c, 30 + first, one, String.valueOf(t.average()), Units.now.speed);
            value(c, 40 + first + one, one, String.valueOf(t.top()), Units.now.speed);
            energy(c, t, ENERGY);
            altitude(c, t, hills() - 36);
        }
        private String hint() { return auto ? Words.say("출발하면 기록이 자동으로 시작됩니다", "Recording starts when you drive off") : Words.say("기록 시작을 누르면 숫자가 나옵니다", "Press Start recording to see numbers here"); }

        // ---- the narrow panel: when the stock right panel is open ----
        /** width of the narrow panel / where the four uses begin (from the energy line) and the height of one row, where the second box begins */
        static final int THIN = 372, CELL = 66, CELLS = 60, HALF = 170;
        private boolean slim() { return w < 500; }
        /** Where the energy line begins. The power now (Power) goes on top of it */
        float energy() { return slim() ? 334 : ENERGY; }
        /** Distance and efficiency large, the rest one line each. For this drive the graph is left out and the power by use is kept */
        private void slim(Canvas c, Trip t) {
            float right = w - 26; boolean live = past == null; int soft = s.onBrand2;
            s.text(c, live ? Words.say("이번 주행", "Drive") : Words.day(t.start), 26, 37, 20, Skin.MEDIUM, 0xffffffff);
            if (!live) s.right(c, Words.clock(t.start) + " ~ " + Words.clock(t.stop), right, 37, 20, Skin.PLAIN, soft); else if (v.on) { String left = Words.clock(v.start); s.right(c, Words.say(left + " 출발", "Left at " + left), right, 37, 20, Skin.PLAIN, soft); }
            s.text(c, Units.now.far, s.text(c, far(t.distance), 23, 108, 74, Skin.BOLD, 0xffffffff) + 9, 108, 26, Skin.PLAIN, soft);
            if (!live || v.on) {
                float e = s.text(c, Words.time(t.driving), 26, 149, 28, Skin.BOLD, 0xffffffff);
                if (!Double.isNaN(t.soc)) { String b = charge(t); if (e + 16 + s.width(b, 20, Skin.PLAIN) > right) b = percent(t.soc0) + " → " + percent(t.soc) + "%"; s.right(c, b, right, 149, 20, Skin.PLAIN, soft); }
            } else fit(c, hint(), 26, 149, 20, right - 26, soft);

            String[] n = { eff(t), String.valueOf(t.average()), String.valueOf(t.top()) };
            float x = right - 8 - s.width(Units.now.eff, small(), Skin.PLAIN); s.text(c, Units.now.eff, x, 222, small(), Skin.PLAIN, s.line1); s.right(c, n[0], x - 7, 222, 38, Skin.BOLD, s.title);
            for (int i = 1; i < 3; i++) s.text(c, Units.now.speed, s.text(c, n[i], i == 1 ? 32 : w / 2 + 19, 314, 32, Skin.BOLD, s.title) + 6, 314, 18, Skin.PLAIN, s.line1);

            float y = energy(), bar = w - 60; boolean known = !Double.isNaN(t.used);
            String used = known ? kwh(t.used) : "--", what = Words.say(" kWh 사용", " kWh used"); if (s.width(used, 26, Skin.BOLD) + s.width(what, 20, Skin.PLAIN) > 156) what = " kWh";          // the power now goes on the right
            s.text(c, what, s.text(c, used, 30, y + 24, 26, Skin.BOLD, s.title), y + 24, 20, Skin.PLAIN, s.line1);
            if (!live && !Double.isNaN(t.regen)) { x = right - 4; s.right(c, kwh(t.regen), x, y + 24, 20, Skin.BOLD, s.title); s.right(c, Words.say("회생 ", "Regen "), x - s.width(kwh(t.regen), 20, Skin.BOLD), y + 24, 20, Skin.PLAIN, s.line1); }
            if (!known && t.sec > 0 && (!live || Double.isNaN(v.kw))) fit(c, Words.say("차에서 전기 값을 읽지 못했습니다", "The car sent no energy values"), 30, y + 62, 20, bar, s.line2);
            else {
                shares(c, t, y + 38, bar); String[] names = Words.uses(); int[] part = t.shares(); boolean some = part[0] + part[1] + part[2] + part[3] > 0;
                for (int i = 0; i < 4; i++) {
                    float cx = 30 + i % 2 * HALF, cy = y + CELL + i / 2 * (live ? CELLS : 30), end = cx + 142;
                    if (i % 2 == 1) s.box(c, cx - 14, cy, 1, live ? 48 : 22, 0, s.track);
                    s.icon(c, Skin.USES[i], cx - 2, cy - 1, 24, 1.7f, s.uses[i]); fit(c, names[i], cx + 26, cy + 17, 19, live || !some ? 116 : 74, s.line1);
                    if (live && Double.isNaN(v.kw)) s.text(c, "--", cx, cy + 46, 24, Skin.BOLD, s.title);
                    if (some) s.right(c, part[i] + "%", end, cy + (live ? 46 : 17), 18, Skin.MEDIUM, live ? s.line1 : s.title);
                }
            }
            float ay = live ? h - 30 : y + 142; x = s.text(c, Words.say("고도 ", "Altitude "), 30, ay, 20, Skin.PLAIN, s.line1);
            if (live) { x = s.text(c, Double.isNaN(v.alt) ? "--" : String.valueOf(Units.now.high(v.alt)), x, ay, 24, Skin.BOLD, s.title); x = s.text(c, " " + Units.now.high, x, ay, 20, Skin.PLAIN, s.line1); }
            boolean hills = live ? v.on : grow(); long up = Units.now.high(t.climbed), down = Units.now.high(t.descended); String m = " " + Units.now.high;
            if (hills) s.right(c, live ? Words.say("오르막 " + up + m, "Up " + up + m) : Words.say("오르막 " + up + ", 내리막 " + down + m, "Up " + up + ", down " + down + m), right - 4, ay, 20, Skin.PLAIN, s.line1);
            if (live) return;
            float gy = hills(); int gw = (int) w - 16, gh = (int) (h - 8 - gy);
            if (!hills) { if (t.n > 0) s.center(c, Words.say("고도 기록이 없습니다", "No altitude recorded"), w / 2, gy + gh / 2f, 20, Skin.PLAIN, s.line2); }
            else if (graph != null && graph.id == t.id && graph.fits(gw, gh, s.night)) c.drawBitmap(graph.b, 8, gy, null);
        }
        /** beyond this width the text shrinks */
        private void fit(Canvas c, String text, float x, float y, float size, float room, int color) { float all = s.width(text, size, Skin.PLAIN); s.text(c, text, x, y, all > room ? size * room / all : size, Skin.PLAIN, color); }

        static final float TOP = 170, ENERGY = TOP + 132, ALTITUDE = TOP + 230, LIVE = 56;
        /** Where the altitude graph begins. For this drive there is one more line above it, with the power in use now */
        private float hills() { return slim() ? energy() + 150 : 36 + (past != null ? ALTITUDE : ALTITUDE + LIVE); }
        @Override String said() {
            StringBuilder b = new StringBuilder(160).append(v.on).append(Double.isNaN(v.kw)).append(auto).append(v.start).append(v.sec > 0).append(Units.now).append('|').append(far(v.distance)).append('|').append(Words.time(v.driving)).append('|').append(Words.rests(v)).append('|');
            double sum = 0; int parts = 0; for (double u : v.uses) { sum += u; if (u > 0) parts++; }
            float room = room(parts);
            b.append(eff(v)).append('|').append(v.average()).append('|').append(v.top()).append('|').append(Double.isNaN(v.used) ? "-" : kwh(v.used)).append('|').append(Double.isNaN(v.regen) ? "-" : kwh(v.regen)).append('|');
            if (!Double.isNaN(v.soc)) b.append(percent(v.soc0)).append('|').append(percent(v.soc)).append('|');
            int[] p = v.shares(); for (int i = 0; i < 4; i++) b.append(p[i]).append(v.uses[i] > 0 ? "/" + Math.round(v.uses[i] / sum * room) : "-").append('|');
            return b.append(Double.isNaN(v.alt) ? "-" : String.valueOf(Units.now.high(v.alt))).append('|').append(Units.now.high(v.climbed)).append('|').append(Units.now.high(v.descended)).toString();
        }
        @Override void stamp(Canvas c, float w, float h) {
            panel(c, w, h, TOP);
            if (slim()) {
                s.box(c, 18, 180, w - 36, 62, 22, s.tone[0]); s.icon(c, Skin.EV, 32, 197, 28, 1.8f, s.toneIn[0]); String name = Words.efficiency(past); float room = 166 - s.width(Units.now.eff, small(), Skin.PLAIN); s.text(c, name, 67, 218, Math.min(20, 20 * room / s.width(name, 20, Skin.MEDIUM)), Skin.MEDIUM, s.toneIn[0]);        // two digits and a decimal fit beside it
                for (int i = 0; i < 2; i++) { float x = i == 0 ? 18 : w / 2 + 5; s.box(c, x, 250, w / 2 - 23, 78, 22, s.tone[1 + i]); s.text(c, i == 0 ? Words.say("평균 속도", "Average") : Words.say("최고 속도", "Top speed"), x + 14, 277, 19, Skin.MEDIUM, s.toneIn[1 + i]); }
                return;
            }
            float one = one(), first = w - 60 - 2 * one;
            tile(c, 0, 20, first, Words.efficiency(past), Skin.EV);
            tile(c, 1, 30 + first, one, Words.say("평균 속도", "Average"), Skin.GAUGE);
            tile(c, 2, 40 + first + one, one, Words.say("최고 속도", "Top speed"), Skin.PEAK);
        }
        /** In the narrow panel the longer unit is smaller, so that there is room for the title beside it */
        private static float small() { return Units.now == Units.PER_100 ? 15 : 18; }
        /** The width of the two speed boxes. The first box takes the rest: "17.8 kWh/100km" needs more, and all three are a little smaller then */
        private float one() { return (w - 60) / (Units.now == Units.PER_100 ? 3.38f : 3.16f); }
        /** "Battery 76 → 73.5%" */
        static String charge(Trip t) { return Words.say("배터리 ", "Battery ") + percent(t.soc0) + " → " + percent(t.soc) + "%"; }
        private static String percent(double soc) { return soc == Math.rint(soc) ? String.valueOf((int) soc) : fixed(soc, 1); }

        private static final Pattern PARTS = Pattern.compile("(?<=\\d)(?=\\D)|(?<=\\D)(?=\\d)");
        /** In "12 h 45 min" the numbers are large and the units small. Aligned to the right end */
        private void time(Canvas c, String text, float right, float y) {
            String[] part = PARTS.split(text); float x = right;
            for (int i = part.length - 1; i >= 0; i--) {
                boolean n = Character.isDigit(part[i].charAt(0)); String t = part[i].trim(); float size = n ? 46 : 24;
                if (!n && i < part.length - 1) x -= 8;
                x -= s.width(t, size, n ? Skin.BOLD : Skin.PLAIN); s.text(c, t, x, y, size, n ? Skin.BOLD : Skin.PLAIN, n ? 0xffffffff : s.onBrand2);
                if (!n) x -= 4;
            }
        }
        private void tile(Canvas c, int k, float x, float wide, String name, String icon) {
            float y = 182;
            s.box(c, x, y, wide, 108, 24, s.tone[k]);
            s.icon(c, icon, x + 14, y + 14, 28, 1.8f, s.toneIn[k]); float all = s.width(name, 20, Skin.MEDIUM), room = wide - 59; s.text(c, name, x + 49, y + 35, all > room ? 20 * room / all : 20, Skin.MEDIUM, s.toneIn[k]);
        }
        private void value(Canvas c, float x, float wide, String value, String unit) { boolean tight = Units.now == Units.PER_100; float e = s.text(c, value, x + 16, 270, tight ? 37 : 42, Skin.BOLD, s.title) + (tight ? 6 : 7); fit(c, unit, e, 270, tight ? 17 : 19, x + wide - 8 - e, s.line1); }
        /** Lengths that share a bar: 4 in between, never less than 8 */
        private float room(int parts) { return w - 60 - 4 * (parts - 1) - 8 * parts; }
        private void energy(Canvas c, Trip v, float y) {
            boolean known = !Double.isNaN(v.used);
            float x = s.text(c, known ? kwh(v.used) : "--", 30, y + 24, 26, Skin.BOLD, s.title); x = s.text(c, Words.say(" kWh 사용", " kWh used"), x, y + 24, 20, Skin.PLAIN, s.line1);
            if (!Double.isNaN(v.regen)) { x = s.text(c, Words.say("회생 ", "Regen "), x + 20, y + 24, 20, Skin.PLAIN, s.line1); s.text(c, kwh(v.regen), x, y + 24, 20, Skin.BOLD, s.title); }
            if (past != null && !Double.isNaN(v.soc)) s.right(c, charge(v), w - 30, y + 24, 20, Skin.PLAIN, s.line1);
            if (!known && v.sec > 0 && (past != null || Double.isNaN(this.v.kw))) { s.text(c, Words.say("차에서 전기 값을 읽지 못했습니다", "The car sent no energy values"), 30, y + 62, 20, Skin.PLAIN, s.line2); return; }
            float bar = w - 60; shares(c, v, y + 40, bar);
            if (past == null) { uses(c, y); return; }
            String[] names = Words.uses(); float[] wide = new float[4]; float all = 0; String[] share = new String[4]; int[] part = v.shares();
            for (int i = 0; i < 4; i++) { share[i] = String.valueOf(part[i]); all += wide[i] = 31 + s.width(names[i], 20, Skin.PLAIN) + 6 + s.width(share[i], 20, Skin.MEDIUM); }
            float at = 30, gap = (bar - all) / 3;
            for (int i = 0; i < 4; i++) { s.icon(c, Skin.USES[i], at, y + 63, 26, 1.7f, s.uses[i]); float e = s.text(c, names[i], at + 31, y + 83, 20, Skin.PLAIN, s.line1); s.text(c, share[i], e + 6, y + 83, 20, Skin.MEDIUM, s.title); at += wide[i] + gap; }
        }

        /** The combined bar: one color after another, as long as each use has used */
        private void shares(Canvas c, Trip v, float y, float bar) {
            double sum = 0; int parts = 0; for (double u : v.uses) { sum += u; if (u > 0) parts++; }
            if (sum <= 0) { s.box(c, 30, y, bar, 14, 7, s.track); return; }
            float at = 30, room = room(parts); for (int i = 0; i < 4; i++) if (v.uses[i] > 0) { float wide = 8 + Math.round(v.uses[i] / sum * room); s.box(c, at, y, wide, 14, 7, s.uses[i]); at += wide + 4; }
        }
        /** This drive: one box per use below the combined bar. The color of the icon is the legend of the bar. Power adds the power now, and the last line is the share of the bar */
        private void uses(Canvas c, float y) {
            String[] names = Words.uses(); int[] part = v.shares(); boolean some = part[0] + part[1] + part[2] + part[3] > 0;       // only the power now while nothing has been used yet
            for (int i = 0; i < 4; i++) {
                float x = 30 + Power.AT[i];
                if (i > 0) s.box(c, x - 13, y + 66, 1.5f, 72, 0, s.track);
                s.icon(c, Skin.USES[i], x - 2, y + 62, 24, 1.7f, s.uses[i]); s.text(c, names[i], x + 26, y + 81, 19, Skin.PLAIN, s.line1);
                if (Double.isNaN(v.kw)) s.text(c, "--", x, y + Power.ROW, 28, Skin.BOLD, s.title);
                if (some) s.text(c, part[i] + "%", x, y + 139, 19, Skin.MEDIUM, s.line1);
            }
        }

        private void altitude(Canvas c, Trip v, float y) {
            float x = s.text(c, Words.say("고도 ", "Altitude "), 30, y + 24, 20, Skin.PLAIN, s.line1);
            if (past == null) { double now = this.v.alt; x = s.text(c, Double.isNaN(now) ? "--" : String.valueOf(Units.now.high(now)), x, y + 24, 26, Skin.BOLD, s.title); s.text(c, " " + Units.now.high, x, y + 24, 20, Skin.PLAIN, s.line1); }
            float gy = y + 36; int gw = (int) w - 16, gh = (int) (h - 8 - gy);
            if (!grow()) { if (past == null || v.n > 0) s.center(c, past == null ? Words.say("달리면 고도가 여기에 그려집니다", "Altitude is drawn here as you drive") : Words.say("고도 기록이 없습니다", "No altitude recorded"), w / 2, gy + gh / 2f, 20, Skin.PLAIN, s.line2); return; }
            long up = Units.now.high(v.climbed), down = Units.now.high(v.descended); String m = " " + Units.now.high;
            s.right(c, Words.say("오르막 " + up + m + ", 내리막 " + down + m, "Up " + up + m + ", down " + down + m), w - 30, y + 24, 20, Skin.PLAIN, s.line1);
            if (graph != null && graph.id == v.id && graph.fits(gw, gh, s.night)) c.drawBitmap(graph.b, 8, gy, null);
        }
        /** If the route has grown, has the graph drawn again in the background. When it is ready, the panel is drawn again too. false if there is no altitude to draw yet */
        boolean grow() {
            if (slim() && past == null) return false;
            Trip v = past != null ? past : this.v; int gw = (int) w - 16, gh = (int) (h - 8 - hills());
            int first = 0, last = v.n - 1; while (first < v.n && v.high[first] == Trip.NO_ALT) first++; while (last > first && v.high[last] == Trip.NO_ALT) last--;
            if (last <= first) return false;
            // after an hour of driving, 1 second is less than 0.2 pixels on the screen: drawn again only when the end has moved by more than 1 pixel (a short route: every 3 seconds) or the route changed
            int wait = Math.max(2, (v.t[last] - v.t[first]) / Math.max(1, gw));
            if (gw > 0 && gh > 0 && making == null && (graph == null || graph.id != v.id || !graph.fits(gw, gh, s.night) || graph.times[graph.first] != v.t[first] || v.t[last] - graph.end > wait || v.n < graph.n || v.n - graph.n > 3 * wait + 9)) draw(v, gw, gh, first, last);
            return true;
        }
        /** Hands over the route so far and draws it on the worker thread. Swapped in when it is ready */
        private void draw(Trip v, int w, int h, int first, int last) {
            final Graph g = spare != null && spare.b.getWidth() == w && spare.b.getHeight() == h ? spare : new Graph(w, h);
            making = g; spare = null;
            g.id = v.id; g.times = v.t; g.high = v.high; g.kmh = v.v; g.first = first; g.last = last; g.n = v.n; g.end = v.t[last]; g.past = past != null; g.unit = Units.now; g.s = g.s != null && g.s.night == s.night ? g.s : new Skin(null, s.night);
            Runnable then = new Runnable() { @Override public void run() { spare = graph; graph = g; making = null; host.redraw(Numbers.this); } }, heavy = new Runnable() { @Override public void run() { g.draw(); } };
            if (past != null) host.soon(heavy, then); else host.work(heavy, then);
        }
    }

    /** One picture of the altitude graph. Its colors are the speed colors of the route on the map. Only drawn into one the screen is not looking at */
    private static final class Graph {
        final Bitmap b; long id; int[] times, high; float[] kmh; int first, last, n, end; boolean past; Units unit; Skin s;        // s is a brush used only by this thread
        Graph(int w, int h) { b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); }
        boolean fits(int w, int h, boolean night) { return b.getWidth() == w && b.getHeight() == h && s.night == night && unit == Units.now; }

        void draw() {
            b.eraseColor(0);
            Canvas c = new Canvas(b); Path corner = new Path(); corner.addRoundRect(new RectF(0, -40, b.getWidth(), b.getHeight()), 32, 32, Path.Direction.CW); c.clipPath(corner);
            heights(c, s, b.getWidth(), b.getHeight(), times, high, kmh, first, last, past);
        }
    }
    /** The altitude graph into w x h. The shared photo uses it too. first and last are the first and last points with an altitude. Unless past, a dot marks the place now at the end */
    static void heights(Canvas c, Skin s, float w, float h, int[] times, int[] high, float[] kmh, int first, int last, boolean past) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE; for (int i = first; i <= last; i++) if (high[i] != Trip.NO_ALT) { lo = Math.min(lo, high[i]); hi = Math.max(hi, high[i]); }
        float right = past ? w : w - 28, kx = right / Math.max(1, times[last] - times[first]), ky = (h - 58) / Math.max(hi - lo, 200), base = h - 22 + lo * ky;
        Path under = new Path(); under.moveTo(0, h); float x = 0, y = 0;
        Path run = new Path(); int band = -1; List<Path> runs = new ArrayList<>(); List<Integer> bands = new ArrayList<>(); float hx = 0, hy = 0, lx = 0, ly = 0;
        for (int i = first; i <= last; i++) {
            if (high[i] == Trip.NO_ALT) continue;
            float nx = (times[i] - times[first]) * kx, ny = base - high[i] * ky; boolean top = high[i] == hi && hy == 0, low = high[i] == lo && ly == 0;
            if (i > first && i < last && nx - x < 1 && !top && !low) continue;        // one per pixel is enough. The highest and the lowest place are never left out
            int k = Units.now.band(kmh[i]);
            if (i > first && k != band) { run = new Path(); run.moveTo(x, y); runs.add(run); bands.add(k); band = k; }
            if (i > first) run.lineTo(nx, ny);
            under.lineTo(x = nx, y = ny);
            if (top) { hx = x; hy = y; } if (low) { lx = x; ly = y; }
        }
        under.lineTo(right, h); under.close();
        Paint p = s.p; p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(s.night ? 0x21a59beb : 0x176353e3); c.drawPath(under, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        for (int i = 0; i < runs.size(); i++) { p.setColor(s.speeds[bands.get(i)]); c.drawPath(runs.get(i), p); }
        p.setStyle(Paint.Style.FILL);
        if (past || high[last] != hi) mark(c, s, hi, hx, hy, w); if (hi - lo >= 50 && (past || high[last] != lo)) mark(c, s, lo, lx, ly, w);
        if (!past) s.dot(c, right, y, 8, s.night ? 0xffffffff : 0xff17142b);
    }
    private static void mark(Canvas c, Skin s, int high, float x, float y, float w) { String t = Units.now.high(high / 10f) + " " + Units.now.high; float half = s.width(t, 20, Skin.PLAIN) / 2 + 28; s.center(c, t, Math.max(half, Math.min(w - half, x)), y - 13, 20, Skin.PLAIN, s.line1); }

    /** Map buttons: start and end recording (in the history: share and delete), scale, view, my position, fold panels, speed colors */
    static final class Tools extends Hud {
        boolean away, whole, in = true, out = true, map = true;
        /** looking at the history / its route has come */
        boolean past, ready;
        /** how many are chosen for deletion, -1 if not choosing / everything in the list is chosen / asking once more before deleting several */
        int marks = -1; boolean every, sure;
        /** the map screen: no record button and no folding / another panel says that there is no map */
        boolean chart, told;
        /** the folded side, and the width covered by panels on either side */
        boolean foldL, foldR; float left = DOCK, right = PANEL;
        int mode; double[] ruler = { 50, 100 };
        /** idling counts in the efficiency */
        boolean idle;
        /** Narrow history: the drive shown as one line on the map while the numbers panel is folded. null if there is none */
        Trip brief;
        Tools(Skin s, Live v) { super(s, v); }

        @Override void paint(Canvas c) {
            float r = w - right, wide;
            if (chart) { where(c); String t = Legal.title(); wide = s.width(t, 22, Skin.MEDIUM) + 76; button(c, "legal", r - wide, EDGE, wide, Skin.PAGE, t); } else if (past) saved(c, r); else { if (v.on || v.fix) split(c, r, v.on); idling(c, r); }
            if (!chart) { if (marks < 0) handle(c, "foldl", left - 8, h / 2, foldL); if (marks < 0 || w >= SLIM) handle(c, "foldr", side(), h / 2, !foldR); }
            if (v.valetOn) { s.center(c, Words.say("발레 모드에서는 경로를 표시하지 않습니다", "The route is hidden in valet mode"), (left + (chart ? r : side() - 12 - Speed.WIDE)) / 2, h / 2 + 9, 26, Skin.PLAIN, s.line1); return; }
            scale(c);
            float up = tight() ? 72 : 0;
            if (!past) { String view = Words.view(mode); button(c, "view", left + (up > 0 ? 0 : 303), h - 76 - up, s.width(view, 22, Skin.MEDIUM) + 76, mode == Ground.NORTH ? Skin.NORTH : mode == Ground.AHEAD ? Skin.AHEAD : Skin.DEEP, view); }
            if (!map && !told) { String t = Words.say("이곳의 지도가 아직 없습니다. 지나온 길만 그립니다", "No map for this area yet. Only your route is drawn"); float tw = s.width(t, 22, Skin.PLAIN) + 52; s.sheet(c, left, h - 148 - up, tw, 60, 30); s.text(c, t, left + 26, h - 110 - up, 22, Skin.PLAIN, s.title); }
            legend(c, r);
            if (past ? away && ready : v.placed && (away || whole && !chart)) {
                boolean me = away && !past; String t = me ? Words.say("내 위치", "My location") : Words.say("전체 보기", "Whole route"); wide = s.width(t, 22, Skin.MEDIUM) + 76;
                button(c, me ? "me" : "whole", r - wide, h - 126, wide, me ? Skin.LOCATE : Skin.WHOLE, t);
            }
        }
        /** Where the map is free below the record button and the switch */
        static final int BELOW = EDGE + 152;
        /** How much more room the map leaves at the top while the one-line summary (bottom end 120) is up: the marks at the ends of the route (40 high) stay clear of the card */
        static final int BRIEF = 45;
        /** Where the handle goes when the right side is folded (from the right end of the window). Left of the button that opens the stock panel (edge), clear of its touch margin */
        static final int STOCK = 134;
        /** Left end of the handle on the right */
        float side() { return foldR && w >= SLIM ? w - STOCK : w - right - 24; }
        /** scale, view and speed colors do not all fit in the bottom row: the view goes above the scale */
        boolean tight() { return !past && w - right - left < 303 + s.width(Words.view(mode), 22, Skin.MEDIUM) + 76 + 12 + legend(FULL); }
        /** the map screen: says so when it is not showing where we are */
        private void where(Canvas c) {
            if (v.fix) return;
            String t = v.placed ? Words.say("마지막으로 있던 곳", "Last known location") : Words.say("GPS 신호를 기다리는 중", "Waiting for GPS"); s.sheet(c, left, EDGE, Math.max(224, s.width(t, 22, Skin.PLAIN) + 52), 66, 33); s.text(c, t, left + 26, EDGE + 41, 22, Skin.PLAIN, s.line1);
        }
        /** the history: share and delete */
        private void saved(Canvas c, float r) {
            if (marks >= 0) {
                String stop = Words.say("지우기", "Delete"); float x;
                if (marks == 0) { x = r - s.width(stop, 22, Skin.MEDIUM) - 56; s.box(c, x, EDGE, r - x, 60, 22, s.face); s.text(c, stop, x + 28, EDGE + 38, 22, Skin.MEDIUM, s.line2); }       // The place is kept even if nothing is chosen: if cancel moved there, it would be pressed by mistake
                else x = pill(c, "remove", sure ? Words.say(marks + "개 지우기", "Delete " + marks) : stop, r, EDGE, s.stop, 0xffffffff);
                x = pill(c, "cancel", Words.say("취소", "Cancel"), x - 12, EDGE, s.face, s.title);
                if (!sure) x = pill(c, "every", every ? Words.say("모두 해제", "Clear all") : Words.say("모두 선택", "Select all"), x - 12, EDGE, s.face, s.title);
                String t = sure ? Words.say("되돌릴 수 없고, 전비에서도 빠집니다", "This cannot be undone. Efficiency changes too") : marks == 0 ? Words.say("지울 기록을 고르세요", "Choose drives to delete") : Words.say(marks + "개를 지울까요?", marks == 1 ? "Delete 1 drive?" : "Delete " + marks + " drives?"); float wide = s.width(t, 22, Skin.PLAIN) + 48; s.sheet(c, x - 12 - wide, EDGE, wide, 60, 22); s.text(c, t, x + 12 - wide, EDGE + 38, 22, Skin.PLAIN, s.title);
                return;
            }
            square(c, "trash", r - 60, Skin.TRASH, true); square(c, "share", r - 132, Skin.SHARE, ready);
            if (brief != null) brief(c, brief, r - 132 - 12 - left);
        }
        /** Date and four numbers of that drive. The handle opens the numbers panel with the rest */
        private void brief(Canvas c, Trip t, float most) {
            String[] n = { far(t.distance), eff(t), Double.isNaN(t.used) ? "--" : kwh(t.used) }, unit = { " " + Units.now.far, " " + Units.now.eff, " kWh" };
            String day = Words.day(t.start) + "  " + Words.clock(t.start) + " ~ " + Words.clock(t.stop) + "  " + Words.time(t.time()); float all = 48; for (int i = 0; i < 3; i++) all += s.width(n[i], 36, Skin.BOLD) + s.width(unit[i], 20, Skin.PLAIN);
            float k = Math.min(1, (most - 52) / Math.max(all, s.width(day, 20, Skin.PLAIN))), x = left + 26; s.sheet(c, left, EDGE, Math.max(all, s.width(day, 20, Skin.PLAIN)) * k + 52, 104, 30);
            s.text(c, day, x, EDGE + 37, 20 * k, Skin.PLAIN, s.line1);
            for (int i = 0; i < 3; i++) x = s.text(c, unit[i], s.text(c, n[i], x, EDGE + 82, 36 * k, Skin.BOLD, s.title), EDGE + 82, 20 * k, Skin.PLAIN, s.line1) + 24 * k;
        }
        private void square(Canvas c, String name, float x, String icon, boolean can) { s.box(c, x, EDGE, 60, 60, 22, name.equals(pressed) ? s.raise : s.face); s.ring(c, x, EDGE, 60, 60, 22); s.icon(c, icon, x + 15, EDGE + 15, 30, 1.7f, can ? s.title : s.track); if (can) spot(name, x, EDGE, 60, 60, 5); }
        private void button(Canvas c, String name, float x, float y, float wide, String icon, String text) {
            boolean down = name.equals(pressed);
            s.box(c, x, y, wide, 60, 22, down ? s.raise : s.face); s.ring(c, x, y, wide, 60, 22);
            s.icon(c, icon, x + 20, y + 16, 28, 1.8f, s.ink); s.text(c, text, x + 56, y + 38, 22, Skin.MEDIUM, s.title);
            spot(name, x, y, wide, 60, 5);
        }
        private void split(Canvas c, float r, boolean stop) {
            String t = stop ? Words.say("기록 마치기", "End recording") : Words.say("기록 시작", "Start recording"); float wide = s.width(t, 22, Skin.BOLD) + 112, x = r - wide;
            boolean down = pressed != null && pressed.equals("trip");
            s.box(c, x, EDGE, wide, 64, 24, down ? s.raise : stop ? s.face : s.warm); s.ring(c, x, EDGE, wide, 64, 24);
            s.text(c, t, x + 26, EDGE + 40, 22, Skin.BOLD, stop || down ? s.title : s.onWarm);
            s.box(c, r - 64, EDGE, 64, 64, 24, s.warmer);
            if (stop) s.box(c, r - 42, EDGE + 22, 20, 20, 6, s.onWarm); else s.dot(c, r - 32, EDGE + 32, 10, s.onWarm);
            spot("trip", x, EDGE, wide, 64, 5);
        }
        /** The switch for idling, below the record button: both belong to the recording. It keeps its place when there is no record button */
        private void idling(Canvas c, float r) {
            String t = Words.say("공회전 포함", "Include idling"); float wide = s.width(t, 22, Skin.MEDIUM) + 124, x = r - wide, y = EDGE + 76;
            s.box(c, x, y, wide, 64, 24, "idle".equals(pressed) ? s.raise : s.face); s.ring(c, x, y, wide, 64, 24);
            s.text(c, t, x + 26, y + 40, 22, Skin.MEDIUM, s.title); s.toggle(c, r - 82, y + 13, idle);
            spot("idle", x, y, wide, 64, 5);
        }
        private void scale(Canvas c) {
            float y = h - 76, x = left; s.sheet(c, x, y, 291, 60, 22);
            if ("out".equals(pressed)) s.box(c, x + 2, y + 2, 64, 56, 20, s.raise); if ("in".equals(pressed)) s.box(c, x + 225, y + 2, 64, 56, 20, s.raise);
            s.icon(c, Skin.MINUS, x + 20, y + 16, 28, 2, out ? s.title : s.track); s.icon(c, Skin.PLUS, x + 243, y + 16, 28, 2, in ? s.title : s.track);
            if (out) spot("out", x, y, 68, 60, 5); if (in) spot("in", x + 223, y, 68, 60, 5);
            float mid = x + 145.5f, half = (float) ruler[1] / 2;
            s.center(c, Units.now.scale(ruler[0]), mid, y + 32, 20, Skin.MEDIUM, s.title);
            Paint p = s.p; p.setColor(s.line1); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f); p.setStrokeCap(Paint.Cap.BUTT);
            c.drawLine(mid - half, y + 47, mid + half, y + 47, p); c.drawLine(mid - half + 1, y + 39, mid - half + 1, y + 48, p); c.drawLine(mid + half - 1, y + 39, mid + half - 1, y + 48, p); p.setStyle(Paint.Style.FILL);
        }
        /** As much of it as there is room for: FULL, BARE, SHORT, NONE */
        private void legend(Canvas c, float r) {
            int k = FULL; while (k < NONE && r - left < 303 + legend(k)) k++; String[] n = names(k);
            float wide = legend(k), x = r - wide, y = h - 52; s.sheet(c, x, y, wide, 36, 18); x += 16;
            if (k == SHORT) { x = s.text(c, n[0], x, y + 25, 20, Skin.PLAIN, s.line1) + 8; for (int i = 0; i < 5; i++, x += 20) chip(c, x, y, i); x = s.text(c, n[1], x + 6, y + 25, 20, Skin.PLAIN, s.line1) + 11; }
            else for (int i = 0; i < n.length; i++) { chip(c, x, y, i); x = s.text(c, n[i], x + LEAD[k], y + 25, 20, Skin.PLAIN, s.line1) + TRAIL[k]; }
            s.text(c, OSM, x + (k == NONE ? 0 : 2), y + 25, 20, Skin.PLAIN, s.line2);
        }
        private void chip(Canvas c, float x, float y, int band) { s.box(c, x, y + 12, 18, 12, 4, s.speeds[band]); }
        /** legend of the speed colors: a number for each color / the same closer together and without the unit / only both ends / no room, only the source of the map (this must always be visible) */
        private static final int FULL = 0, BARE = 1, SHORT = 2, NONE = 3; private static final float[] LEAD = { 24, 23, 0, 0 }, TRAIL = { 11, 9, 0, 0 }; private static final String OSM = "© OpenStreetMap";
        private static String[] names(int k) { int one = Units.now.step(); String top = 4 * one + (k == BARE ? "" : " " + Units.now.speed); return k <= BARE ? new String[] { "0", "" + one, "" + 2 * one, "" + 3 * one, top } : k == SHORT ? new String[] { "0", top } : new String[0]; }
        private float legend(int k) { float wide = 32 + s.width(OSM, 20, Skin.PLAIN) + (k == NONE ? 0 : 13) + (k == SHORT ? 114 : 0); for (String t : names(k)) wide += LEAD[k] + s.width(t, 20, Skin.PLAIN) + TRAIL[k]; return wide; }
    }
}
