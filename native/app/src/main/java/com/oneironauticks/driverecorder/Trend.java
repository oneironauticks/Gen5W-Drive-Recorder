package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.ArrayList;
import java.util.List;

/** The efficiency screen: on the left the whole period, on the right day by day (month by month for the year). The value of the day pressed or scrubbed to appears above the needle. */
final class Trend extends Blank {
    private static final int H = 566, LEFT = 64, RIGHT = 68, TOP = 122, BASE = 402, LANE = 430, FLOOR = 508, CALL = 404, ATX = 585, ATY = 32;
    private static final int[] STEP = { 1, 3, 1 };              // a date every how many boxes
    private final Deck.Host host;
    /** The drives. null if not received yet */
    List<Slots.Use> uses;
    int period;
    private Chart chart; private long picked = -1; private int asked, room = 1218;
    /** true if the width for the graph changed: it has to be worked out again */
    boolean turned() { int now = Math.max(400, (int) w - 614 - edge(w)); if (now == room) return false; room = now; return true; }
    Trend(Skin s, Live v, Deck.Host host) { super(s, v); this.host = host; }

    /** One graph, worked out. Made by the worker thread */
    private static final class Chart {
        final Units unit = Units.now; final int W, period; final Slots.Slot[] all; final double[] sum, old; final int[] marks; final float[] x, y, bar; final float slot, wide, level; final Path line, was, mean = new Path();
        Chart(List<Slots.Use> uses, int period, long now, int W) {
            this.W = W; this.period = period; all = Slots.slots(uses, period, now); Slots.Slot[] past = Slots.slots(uses, period, Slots.before(period, now)); sum = Slots.sum(all); old = Slots.sum(past);
            for (Slots.Slot[] a : new Slots.Slot[][] { all, past }) for (Slots.Slot k : a) k.eff = unit.eff(k.eff); sum[2] = unit.eff(sum[2]); old[2] = unit.eff(old[2]);
            int n = all.length; x = new float[n]; y = new float[n]; bar = new float[n]; slot = (float) (W - LEFT - RIGHT) / n; wide = Math.min(40, slot * .6f);
            double lo = Double.isNaN(sum[2]) ? 0 : sum[2], hi = lo, far = 1; for (Slots.Slot[] a : new Slots.Slot[][] { all, past }) for (Slots.Slot k : a) if (k.known()) { lo = Math.min(lo, k.eff); hi = Math.max(hi, k.eff); }
            for (Slots.Slot k : all) far = Math.max(far, k.m);
            marks = Slots.ticks(lo, hi); level = height(sum[2]);
            for (int i = 0; i < n; i++) { x[i] = LEFT + (i + .5f) * slot; y[i] = all[i].known() ? height(all[i].eff) : 0; bar[i] = all[i].m > 0 ? (float) Math.max(3, all[i].m / far * (FLOOR - LANE)) : 0; }
            line = trace(all); was = trace(past);
            for (float a = LEFT; a <= W - RIGHT; a += 11) { mean.moveTo(a, level); mean.lineTo(a + 2, level); }
        }
        float height(double v) { return Double.isNaN(v) ? BASE : (float) (BASE - (v - marks[0]) / (marks[marks.length - 1] - marks[0]) * (BASE - TOP)); }
        private Path trace(Slots.Slot[] of) {
            float[] px = new float[of.length], py = new float[of.length]; int n = 0; for (int i = 0; i < of.length; i++) if (of[i].known()) { px[n] = LEFT + (i + .5f) * slot; py[n++] = height(of[i].eff); }
            Path p = new Path(); if (n < 2) return p;
            p.moveTo(px[0], py[0]); for (float[] k : Slots.smooth(px, py, n)) p.cubicTo(k[0], k[1], k[2], k[3], k[4], k[5]);
            return p;
        }
        int at(long picked) { int last = -1; for (int i = 0; i < all.length; i++) if (all[i].known()) { if (all[i].from == picked) return i; last = i; } return last; }
    }
    /** The records, the period or the distance of this drive changed. Swapped in when the math is done */
    void count(final long now) {
        if (uses == null) return;
        final List<Slots.Use> all = new ArrayList<>(uses.size() + 1); for (Slots.Use u : uses) if (!v.on || u.id != v.id) all.add(u);
        if (v.on && !Double.isNaN(v.used)) all.add(new Slots.Use(v.id, v.start, v.distance, v.used));
        final int mine = ++asked, period = this.period, room = this.room; final Chart[] made = { null };
        host.work(new Runnable() { @Override public void run() { made[0] = new Chart(all, period, now, room); } }, new Runnable() { @Override public void run() { if (mine == asked) { chart = made[0]; host.redraw(Trend.this); } } });
    }
    void choose(int period, long now) { this.period = period; picked = -1; count(now); }

    @Override int grab(float x, float y) { return chart != null && x >= ATX + LEFT - 30 && x < ATX + chart.W - RIGHT + 30 && hit(x, y) == null ? RUB : TAP; }
    @Override void rub(float x) {
        int n = chart.all.length, k = Math.max(0, Math.min(n - 1, (int) ((x - ATX - LEFT) / chart.slot))), was = chart.at(picked); if (was < 0 || k == was) return;
        long to = chart.all[Slots.pick(chart.all, k, was)].from; if (to != chart.all[was].from) { picked = to; host.redraw(this); } else picked = to;
    }

    private static String much(double wh) { return fixed(wh / 1000, wh < 99950 ? 1 : 0); }
    private static final float HEAD = 306;
    @Override void stamp(Canvas c, float w, float h) {
        panel(c, w, h, HEAD);
        for (int i = 0; i < 2; i++) { float y = row(i, h); s.box(c, 28, y, 58, 58, 20, s.tone[i == 0 ? 1 : 3]); s.icon(c, i == 0 ? Skin.ROAD : Skin.EV, 42, y + 14, 30, 1.7f, s.toneIn[i == 0 ? 1 : 3]); s.text(c, i == 0 ? Words.say("달린 거리", "Distance") : Words.say("쓴 전기", "Energy used"), 100, y + 37, 22, Skin.PLAIN, s.line1); }
    }
    private static float row(int i, float h) { float gap = (h - HEAD - 72 - 116) / 3; return HEAD + 8 + gap + i * (58 + gap); }

    @Override void paint(Canvas c) {
        if (v.valetOn) { text = Words.say("발레 모드에서는 전비를 표시하지 않습니다", "Efficiency is hidden in valet mode"); back(c); s.center(c, text, (DOCK + w) / 2, h / 2 + 9, 26, Skin.PLAIN, s.line1); return; }
        back(c);
        Chart k = chart != null && chart.unit == Units.now ? chart : null; float tall = h - 2 * EDGE;
        s.sheet(c, 556, EDGE, w - 556 - edge(w), tall, 40);
        c.save(); c.translate(DOCK, EDGE); plate(c, 0, 0, 400, (int) tall, "");
        if (k != null) {
            String span = Words.span(k.period); boolean known = !Double.isNaN(k.sum[2]), was = !Double.isNaN(k.old[2]);
            s.text(c, Words.say("최근 " + span + " 평균 전비", "Average, last " + span), 28, 37, 20, Skin.MEDIUM, 0xffffffff);
            String big = known ? fixed(k.sum[2], 1) : "--"; float size = Math.min(126, 126 * (324 - s.width(k.unit.eff, 26, Skin.PLAIN)) / s.width(big, 126, Skin.BOLD)), x = s.text(c, big, 24, 160, size, Skin.BOLD, 0xffffffff); s.text(c, k.unit.eff, x + 12, 160, 26, Skin.PLAIN, s.onBrand2);
            if (known && was) s.text(c, Words.than(k.period, Math.round(k.sum[2] * 10) - Math.round(k.old[2] * 10)), 28, 208, 22, Skin.PLAIN, 0xffffffff);
            for (int i = 0; i < 2; i++) { float y = row(i, tall) + 40; String unit = i == 0 ? k.unit.far : "kWh"; s.right(c, unit, 372, y, 20, Skin.PLAIN, s.line1); s.right(c, !known ? "--" : i == 0 ? far(k.sum[0]) : much(k.sum[1]), 367 - s.width(unit, 20, Skin.PLAIN), y, 30, Skin.BOLD, s.title); }
            float y = tall - 31; s.box(c, 28, y - 10, 26, 6, 3, s.uses[0]); x = s.text(c, Words.say("최근 " + span, "Last " + span), 63, y, 20, Skin.PLAIN, s.line1);
            if (was) { s.box(c, x + 23, y - 10, 26, 6, 3, faint()); s.text(c, Words.say("그 전 " + span, "Previous"), x + 58, y, 20, Skin.PLAIN, s.line1); }
        }
        c.restore();
        segment(c, "period", Words.periods(), period, DOCK + 28, EDGE + 234, 344);
        if (k == null || k.W != room) return;                  // the width has just changed: a new graph comes soon
        int at = k.at(picked);
        if (at < 0) { s.center(c, Double.isNaN(k.sum[2]) ? Words.say("최근 " + Words.span(k.period) + " 동안 전비를 잰 주행이 없습니다", "No drives with efficiency data in the last " + Words.span(k.period)) : Words.say("하루에 " + far(500) + " " + k.unit.far + " 넘게 달리면 여기에 그려집니다", "Drive more than " + far(500) + " " + k.unit.far + " in a day to see it here"), (556 + w - EDGE) / 2, h / 2 + 9, 26, Skin.PLAIN, s.line1); return; }
        c.save(); c.translate(ATX, ATY); draw(c, k, at); c.restore();
    }
    private int faint() { return s.uses[1] & 0xffffff | 0x99000000; }

    private void draw(Canvas c, Chart k, int at) {
        final int W = k.W; Slots.Slot now = k.all[at]; float x = k.x[at], band = Math.max(k.slot, 56), call = Math.max(0, Math.min(W - CALL, x - CALL / 2f)); Paint p = s.p;
        s.box(c, x - band / 2, TOP - 14, band, H - TOP + 14, 22, s.raise);
        for (int m : k.marks) { float y = k.height(m); s.box(c, LEFT, y - .5f, W - LEFT - RIGHT, 1, 0, s.track); s.right(c, String.valueOf(m), LEFT - 18, y + 7, 22, Skin.PLAIN, s.line2); }
        stroke(c, k.mean, 2, s.line2); s.text(c, Words.say("평균", "Avg"), W - RIGHT + 14, k.level + 7, 22, Skin.PLAIN, s.line2);
        s.right(c, Words.say("거리", "Dist."), LEFT - 18, FLOOR, 22, Skin.PLAIN, s.line2);
        for (int i = 0; i < k.all.length; i++) if (k.bar[i] > 0) s.box(c, k.x[i] - k.wide / 2, FLOOR - k.bar[i], k.wide, k.bar[i], Math.min(Math.min(10, k.wide / 3), k.bar[i] / 2), i == at ? s.brand : s.tone[0]);
        stroke(c, k.was, 5, faint()); stroke(c, k.line, 6, s.uses[0]);
        s.dot(c, x, k.y[at], 15.5f, s.face); s.dot(c, x, k.y[at], 10.5f, s.brand);
        float label = 0; for (Slots.Slot o : k.all) label = Math.max(label, s.width(Words.tick(o.from, k.period), 22, Skin.MEDIUM) + 14);
        int step = Math.max(STEP[k.period], (int) Math.ceil(label / k.slot));       // fewer if it is narrow
        for (int i = 0; i < k.all.length; i++) if (i == at || (k.all.length - 1 - i) % step == 0 && Math.abs(i - at) * k.slot > (W < 1000 ? label : 84)) s.center(c, Words.tick(k.all[i].from, k.period), k.x[i], H - 14, 22, i == at ? Skin.MEDIUM : Skin.PLAIN, i == at ? s.title : s.line2);
        Path tail = new Path(); tail.moveTo(x - 13, 95); tail.lineTo(x + 13, 95); tail.lineTo(x, 109); tail.close(); p.setColor(s.tone[2]); p.setStyle(Paint.Style.FILL); c.drawPath(tail, p);
        s.box(c, call, 0, CALL, 96, 28, s.tone[2]);
        s.text(c, k.period == Slots.YEAR ? Words.monthYear(now.from) : Words.day(now.from), call + 24, 32, 22, Skin.PLAIN, s.line1); s.right(c, far(now.m) + " " + k.unit.far, call + CALL - 24, 32, 22, Skin.PLAIN, s.line1);
        s.text(c, k.unit.eff, s.text(c, fixed(now.eff, 1), call + 23, 78, 46, Skin.BOLD, s.title) + 8, 78, 22, Skin.PLAIN, s.line1); s.right(c, much(now.wh) + " kWh", call + CALL - 24, 78, 22, Skin.PLAIN, s.line1);
    }
    private void stroke(Canvas c, Path q, float wide, int color) { Paint p = s.p; p.setColor(color); p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(wide); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); c.drawPath(q, p); p.setStyle(Paint.Style.FILL); }
}
