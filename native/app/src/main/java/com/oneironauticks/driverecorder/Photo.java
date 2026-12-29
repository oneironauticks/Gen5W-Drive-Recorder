package com.oneironauticks.driverecorder;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** One picture of a past drive: map and route, and below them everything from the right-hand panel (distance and time, speed, energy, altitude). A box is left out if the car gave no energy or there is no altitude. It waits for map tiles, so never make it on the main thread. */
final class Photo {
    /** A map tile (512 x 512). null without a map. Called from several threads at once */
    interface Tiles { Bitmap tile(String theme, int z, int x, int y); }
    private static final int W = 1600, MAP = 990, PAD = 48, IN = W - 2 * PAD, TILE = 512, SMALL = 598;
    private static final float ZOOM = 1.6f;                    // lines and text are larger, so that they can be read small on a phone
    final byte[] jpg;
    /** The small picture for the screen */
    final Bitmap small;

    private final Skin s; private final Canvas c; private final int ink, dim;

    /** parts = what to show of the route { first, one past the last, first, ... }: hideEnds or whole */
    Photo(Trip t, int[] parts, boolean marks, boolean night, Tiles tiles) {
        s = new Skin(null, night); int back = night ? 0xff1a182c : 0xffffffff; ink = night ? 0xfff5f3ff : 0xff17142b; dim = night ? 0xffc8c3de : 0xff454160;
        int[] alt = new int[t.n]; Arrays.fill(alt, Trip.NO_ALT); for (int g = 0; g < parts.length; g += 2) System.arraycopy(t.high, parts[g], alt, parts[g], parts[g + 1] - parts[g]);       // the altitude graph leaves out the same places
        int first = 0, last = t.n - 1; while (first < t.n && alt[first] == Trip.NO_ALT) first++; while (last > first && alt[last] == Trip.NO_ALT) last--;
        boolean energy = !Double.isNaN(t.used), hills = last > first; int top = MAP + 234, power = top + 170, hill = power + (energy ? 210 : 0), high = hill + (hills ? 300 : 0);
        Bitmap b = Bitmap.createBitmap(W, high, Bitmap.Config.ARGB_8888); c = new Canvas(b); c.drawColor(back);
        if (parts.length > 0) map(t, parts, marks, tiles);
        s.right(c, "© OpenStreetMap", W - 20, MAP - 20, 24, Skin.PLAIN, dim);
        numbers(t, energy, top); if (energy) energy(t, power + 48);
        if (hills) {
            s.text(c, Words.say("고도", "Altitude"), PAD, hill + 44, 34, Skin.PLAIN, dim); long up = Math.round(t.climbed), down = Math.round(t.descended);
            s.right(c, Words.say("오르막 " + up + " m, 내리막 " + down + " m", "Up " + up + " m, down " + down + " m"), W - PAD, hill + 44, 34, Skin.PLAIN, dim);
            c.save(); c.translate(0, hill + 60); c.scale(ZOOM, ZOOM); Hud.heights(c, s, W / ZOOM, 240 / ZOOM, t.t, alt, t.v, first, last, true); c.restore();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(400000); b.compress(Bitmap.CompressFormat.JPEG, 88, out); jpg = out.toByteArray();
        int wide = Math.round((float) W * SMALL / high); small = Bitmap.createBitmap(wide, SMALL, Bitmap.Config.ARGB_8888); Canvas k = new Canvas(small);
        Path round = new Path(); round.addRoundRect(new RectF(0, 0, wide, SMALL), 32, 32, Path.Direction.CW); k.clipPath(round); k.drawBitmap(b, new Rect(0, 0, W, high), new RectF(0, 0, wide, SMALL), s.p);
        b.recycle();
    }

    private void map(Trip t, int[] parts, boolean marks, final Tiles tiles) {
        int from = parts[0], to = parts[parts.length - 1]; double[] px = new double[to - from], py = new double[to - from]; double a = 1, b = 0, d = 1, e = 0;
        for (int g = 0; g < parts.length; g += 2) for (int i = parts[g]; i < parts[g + 1]; i++) { double k = Math.sin(Math.toRadians(t.la[i] / 1e6)), x = px[i - from] = t.lo[i] / 360e6 + 0.5, y = py[i - from] = 0.5 - Math.log((1 + k) / (1 - k)) / (4 * Math.PI); a = Math.min(a, x); b = Math.max(b, x); d = Math.min(d, y); e = Math.max(e, y); }
        final double size = Math.min(Math.min((W - 112) / Math.max(b - a, 1e-9), (MAP - 80 - 92) / Math.max(e - d, 1e-9)), TILE * 65536.0), left = (a + b) / 2 * size - W / 2.0, top = (d + e) / 2 * size - (MAP + 80 - 92) / 2.0;       // the upper 80 are for the marks, which stand on the route, the lower 92 for the scale
        final int z = (int) Math.max(6, Math.min(17, Math.round(Math.log(size / TILE) / Math.log(2) - 0.25))), n = 1 << z; final double one = size / n; final String theme = s.night ? "dark" : "light";
        final java.util.List<int[]> all = new java.util.ArrayList<>(); for (int y = Math.max(0, (int) (top / one)); y < n && y * one - top < MAP; y++) for (int x = Math.max(0, (int) (left / one)); x < n && x * one - left < W; x++) all.add(new int[] { x, y });
        final java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger(); final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.save(); c.clipRect(0, 0, W, MAP);
        Thread[] team = new Thread[3];                         // three threads draw tiles (MapTiles)
        for (int i = 0; i < team.length; i++) (team[i] = new Thread("photo-tiles") { @Override public void run() {
            for (int k; (k = next.getAndIncrement()) < all.size(); ) {
                int[] at = all.get(k); Bitmap m = tiles.tile(theme, z, at[0], at[1]); if (m == null) continue;
                float x = Math.round(at[0] * one - left), y = Math.round(at[1] * one - top), wide = (float) Math.ceil(one);
                synchronized (c) { c.drawBitmap(m, new Rect(0, 0, m.getWidth(), m.getHeight()), new RectF(x, y, x + wide, y + wide), p); }
                m.recycle();
            }
        } }).start();
        for (Thread k : team) try { k.join(); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }

        c.scale(ZOOM, ZOOM); int m = px.length; float[] x = new float[m], y = new float[m]; for (int i = 0; i < m; i++) { x[i] = (float) ((px[i] * size - left) / ZOOM); y[i] = (float) ((py[i] * size - top) / ZOOM); }
        Paint q = s.p; q.setShader(null); q.setStyle(Paint.Style.STROKE); q.setStrokeCap(Paint.Cap.ROUND); q.setStrokeJoin(Paint.Join.ROUND);
        Path line = new Path(); for (int g = 0; g < parts.length; g += 2) { line.moveTo(x[parts[g] - from], y[parts[g] - from]); for (int i = parts[g] - from + 1; i < parts[g + 1] - from; i++) line.lineTo(x[i], y[i]); } q.setStrokeWidth(14); q.setColor(s.night ? 0xff0f1217 : 0xffffffff); c.drawPath(line, q);
        q.setStrokeWidth(8);
        for (int g = 0; g < parts.length; g += 2) for (int i = parts[g] - from + 1, end = parts[g + 1] - from; i < end; ) { int band = band(t.v[from + i]); Path run = new Path(); run.moveTo(x[i - 1], y[i - 1]); while (i < end && band(t.v[from + i]) == band) { run.lineTo(x[i], y[i]); i++; } q.setColor(s.speeds[band]); c.drawPath(run, q); }
        q.setStyle(Paint.Style.FILL); if (marks) { s.end(c, x[0], y[0], true); s.end(c, x[m - 1], y[m - 1], false); }

        double metre = size / ZOOM * Math.cosh(Math.PI * (1 - 2 * (top + MAP / 2.0) / size)) / 40075017; int far = 20; for (int k : new int[] { 200000, 100000, 50000, 20000, 10000, 5000, 3000, 2000, 1000, 500, 200, 100, 50, 20 }) if (k * metre <= 155) { far = k; break; }
        float low = MAP / ZOOM - 26, end = 24 + (float) (far * metre); int grey = s.night ? 0xcce6edf3 : 0xcc1b2127; Path bar = new Path(); bar.moveTo(24, low - 8); bar.lineTo(24, low); bar.lineTo(end, low); bar.lineTo(end, low - 8);
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2); q.setColor(grey); c.drawPath(bar, q); s.text(c, far >= 1000 ? far / 1000 + " km" : far + " m", 24, low - 18, 18, Skin.PLAIN, grey);
        c.restore();
    }
    private static int band(float kmh) { return Math.max(0, Math.min(4, (int) (kmh / 30))); }

    private void numbers(Trip t, boolean energy, float top) {
        s.text(c, Words.full(t.start) + " " + Words.clock(t.start) + " ~ " + Words.clock(t.stop), PAD, MAP + 60, 34, Skin.PLAIN, dim);
        float x = W - PAD;
        for (int i = 4; i >= 0; i--) { String n = i * 30 + (i == 4 ? "+" : ""); s.right(c, n, x, MAP + 58, 26, Skin.PLAIN, dim); x -= s.width(n, 26, Skin.PLAIN) + 44; s.box(c, x, MAP + 45, 34, 8, 0, s.speeds[i]); x -= 22; }       // speed colors
        s.right(c, "km/h", x, MAP + 58, 26, Skin.PLAIN, dim);
        x = s.text(c, Hud.km(t.distance), PAD, MAP + 158, 84, Skin.BOLD, ink) + 12; x = s.text(c, "km", x, MAP + 158, 36, Skin.PLAIN, dim) + 64;
        s.text(c, Words.time(t.time()), x, MAP + 158, 84, Skin.BOLD, ink);
        s.text(c, Words.rests(t), PAD, MAP + 208, 32, Skin.PLAIN, dim);
        double eff = t.efficiency(); int n = energy ? 3 : 2, i = 0; float wide = (IN - 16f * (n - 1)) / n;
        if (energy) tile(i++, wide, top, 0, Skin.EV, Words.say("전비", "Efficiency"), Double.isNaN(eff) ? "--" : Hud.fixed(eff, 1), "km/kWh");
        tile(i++, wide, top, 1, Skin.GAUGE, Words.say("평균 속도", "Average"), String.valueOf(t.average()), "km/h"); tile(i, wide, top, 2, Skin.PEAK, Words.say("최고 속도", "Top speed"), String.valueOf(Trip.kmh(t.maxSpeed)), "km/h");
    }
    private void tile(int i, float wide, float y, int tone, String icon, String name, String value, String unit) {
        float x = PAD + i * (wide + 16); int on = s.toneIn[tone]; s.box(c, x, y, wide, 146, 32, s.tone[tone]); s.icon(c, icon, x + 24, y + 18, 42, 1.8f, on); s.text(c, name, x + 76, y + 51, 32, Skin.MEDIUM, on);
        s.text(c, unit, s.text(c, value, x + 26, y + 122, 66, Skin.BOLD, ink) + 12, y + 122, 32, Skin.PLAIN, dim);
    }
    private void energy(Trip t, float y) {
        if (!Double.isNaN(t.soc)) s.right(c, Hud.Numbers.charge(t), W - PAD, y, 36, Skin.PLAIN, dim);
        float x = s.text(c, Hud.kwh(t.used), PAD, y, 52, Skin.BOLD, ink) + 12; x = s.text(c, Words.say("kWh 사용", "kWh used"), x, y, 36, Skin.PLAIN, dim) + 48;
        if (!Double.isNaN(t.regen)) s.text(c, Hud.kwh(t.regen), s.text(c, Words.say("회생", "Regen"), x, y, 36, Skin.PLAIN, dim) + 12, y, 36, Skin.BOLD, ink);
        double sum = 0; int n = 0; for (double k : t.uses) { sum += k; if (k > 0) n++; } if (sum <= 0) return;
        x = PAD; for (int i = 0; i < 4; i++) if (t.uses[i] > 0) { float wide = (float) ((IN - 6 * (n - 1)) * t.uses[i] / sum); s.box(c, x, y + 32, wide, 24, Math.min(12, wide / 2), s.uses[i]); x += wide + 6; }
        for (int i = 0; i < 4; i++) { float at = PAD + i * IN / 4f; s.icon(c, Skin.USES[i], at, y + 80, 42, 1.8f, s.uses[i]); s.text(c, t.shares()[i] + "%", s.text(c, Words.uses()[i], at + 52, y + 112, 34, Skin.PLAIN, dim) + 12, y + 112, 34, Skin.BOLD, ink); }
    }

    static int[] whole(Trip t) { return t.n == 0 ? new int[0] : new int[] { 0, t.n }; }
    /** The route without everything within 500 m of start and destination, so that the place of a home or an office does not show, not even where the route comes past it again on the way: { first, one past the last } of each part that is left. */
    static int[] hideEnds(Trip t) {
        int[] parts = new int[2 * t.n]; int k = 0; boolean in = false;
        for (int i = 0; i <= t.n; i++) {
            boolean out = i == t.n || near(t, i, i);
            if (in && (out || near(t, i - 1, i))) { parts[k++] = i; in = false; }
            if (!in && !out) { parts[k++] = i; in = true; }
        }
        return Arrays.copyOf(parts, k);
    }
    /** Does the line between these two points come near the start or the destination? */
    private static boolean near(Trip t, int a, int b) { int z = t.n - 1; return Gpx.near(t.la[a], t.lo[a], t.la[b], t.lo[b], t.la[0], t.lo[0]) || Gpx.near(t.la[a], t.lo[a], t.la[b], t.lo[b], t.la[z], t.lo[z]); }
}
