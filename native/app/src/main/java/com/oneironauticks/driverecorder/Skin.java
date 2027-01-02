package com.oneironauticks.driverecorder;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/** Colors, fonts, icons and drawing tools. The colors have passed a color-blindness check: check again after changing them. */
final class Skin {
    static final int PLAIN = 0, MEDIUM = 1, BOLD = 2;
    final boolean night;
    final int face, raise, track, title, line1, line2, onBrand2, fill0, fill1, ink, brand, light, rest, stop, warm, warmer, onWarm = 0xff2a1c06, rec, edge;
    /** light backgrounds and the drawings on them: light violet, sky blue, pink, apricot */
    final int[] tone, toneIn;
    /** drivetrain, climate, electronics, battery care */
    final int[] uses;
    /** speed colors. From 0, 30, 60, 90, 120 km/h: violet, blue, green, yellow, red. Five hues with names of their own, in the order of the spectrum, so that no two bands look alike, slow or fast, also to color-blind eyes */
    final int[] speeds;
    /** the two edges of the arrow that marks my position: blue and pink. Pink is no speed color, so the arrow stands out from any line */
    private final int[] edges;

    private static Typeface[] faces;
    private static final Map<String, Path> icons = new java.util.concurrent.ConcurrentHashMap<>();          // The photo is drawn on another thread
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private final AssetManager files;

    Skin(AssetManager a, boolean night) {
        if (faces == null) faces = new Typeface[] { Typeface.createFromAsset(a, "fonts/DriveSans-Regular.ttf"), Typeface.createFromAsset(a, "fonts/DriveSans-Medium.ttf"), Typeface.createFromAsset(a, "fonts/DriveSans-SemiBold.ttf") };
        this.night = night; files = a;
        face = night ? 0xff1a182c : 0xffffffff; raise = night ? 0xff29263f : 0xfff2f0fc; track = night ? 0x2eb4acf0 : 0x214b3caa; edge = night ? 0x1fa59beb : 0x2b41329b;
        title = night ? 0xfff5f3ff : 0xff17142b; line1 = night ? 0xffc8c3de : 0xff454160; line2 = night ? 0xffa19cbd : 0xff68647f;
        onBrand2 = night ? 0xffd9d4fb : 0xfff0edff; fill0 = night ? 0xff5548c4 : 0xff6454e2; fill1 = night ? 0xff3d329f : 0xff5040cc; ink = night ? 0xffa99fff : 0xff5545d2; brand = night ? 0xff6a5ce0 : 0xff6353e3; light = night ? 0xffb3aaff : 0xffaaa0f6; rest = night ? 0xff8a85a6 : 0xff7f7b96; stop = night ? 0xffd2464a : 0xffcf3f43;
        warm = night ? 0xfff2c464 : 0xffffd77d; warmer = night ? 0xffe8923a : 0xfff59f39; rec = night ? 0xffff6b6b : 0xffdd3f45;
        tone = night ? new int[] { 0xff332d5e, 0xff203a56, 0xff4a2a46, 0xff4b3425 } : new int[] { 0xffe5e0fe, 0xffd5edfd, 0xfffcdcee, 0xffffe6cd };
        toneIn = night ? new int[] { 0xffada3ff, 0xff7cc8fa, 0xfff79fd0, 0xfff8b070 } : new int[] { 0xff5545d2, 0xff0f669f, 0xffa82872, 0xffae560a };
        uses = night ? new int[] { 0xff7d70f5, 0xff56bdf5, 0xfff29a45, 0xffe67fbd } : new int[] { 0xff6c5ce7, 0xff3aa6ec, 0xffee8a2c, 0xffe36bb4 };
        speeds = night ? new int[] { 0xffa259ea, 0xff56beff, 0xff3ee6a8, 0xffffc222, 0xfff0503e } : new int[] { 0xff7c22c8, 0xff2f94f6, 0xff00895c, 0xffd89d00, 0xffc81810 };
        edges = night ? new int[] { 0xff4dbcf5, 0xffec6fb3 } : new int[] { 0xff2f9fe6, 0xffdd4fa0 };
    }

    /** Text that ships with the app (assets) */
    String read(String name) throws IOException { try (InputStream in = files.open(name)) { byte[] b = new byte[in.available()]; new DataInputStream(in).readFully(b); return new String(b, "UTF-8"); } }

    // ---- text ----
    float width(String s, float size, int weight) { font(size, weight); return p.measureText(s); }
    private void font(float size, int weight) { p.setTypeface(faces[weight]); p.setTextSize(size); }
    /** Left end x, baseline y. Returns the right end */
    float text(Canvas c, String s, float x, float y, float size, int weight, int color) { font(size, weight); p.setColor(color); p.setShader(null); p.setStyle(Paint.Style.FILL); c.drawText(s, x, y, p); return x + p.measureText(s); }
    void right(Canvas c, String s, float x, float y, float size, int weight, int color) { text(c, s, x - width(s, size, weight), y, size, weight, color); }
    void center(Canvas c, String s, float x, float y, float size, int weight, int color) { text(c, s, x - width(s, size, weight) / 2, y, size, weight, color); }

    /** Breaks lines between words to fit this width */
    String[] wrap(String text, float size, int weight, float wide) {
        java.util.List<String> all = new java.util.ArrayList<>(); String line = "";
        for (String word : text.split(" ")) { String more = line.isEmpty() ? word : line + " " + word; if (!line.isEmpty() && width(more, size, weight) > wide) { all.add(line); line = word; } else line = more; }
        all.add(line); return all.toArray(new String[0]);
    }

    // ---- shapes ----
    void box(Canvas c, float x, float y, float w, float h, float round, int color) { p.setColor(color); p.setShader(null); p.setStyle(Paint.Style.FILL); r.set(x, y, x + w, y + h); c.drawRoundRect(r, round, round, p); }
    /** Something floating on the map: background and border. A border instead of a shadow (a shadow costs time with every draw) */
    void sheet(Canvas c, float x, float y, float w, float h, float round) { box(c, x, y, w, h, round, face); ring(c, x, y, w, h, round); }
    void ring(Canvas c, float x, float y, float w, float h, float round) { p.setColor(edge); p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f); r.set(x + .75f, y + .75f, x + w - .75f, y + h - .75f); c.drawRoundRect(r, round, round, p); p.setStyle(Paint.Style.FILL); }
    /** A box whose left and right ends are rounded differently */
    void piece(Canvas c, float x, float y, float w, float h, float left, float right, int color) {
        if (w <= 0) return; Path q = new Path(); r.set(x, y, x + w, y + h); q.addRoundRect(r, new float[] { left, left, right, right, right, right, left, left }, Path.Direction.CW);
        p.setColor(color); p.setShader(null); p.setStyle(Paint.Style.FILL); c.drawPath(q, p);
    }
    /** Slanted stripes: room that is kept free */
    void stripes(Canvas c, float x, float y, float w, float h, int color) {
        if (w <= 0) return; p.setColor(color); p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setStrokeCap(Paint.Cap.ROUND); c.save(); c.clipRect(x, y, x + w, y + h);
        for (float at = x - h; at < x + w; at += 7) c.drawLine(at, y + h, at + h, y, p);
        c.restore(); p.setStyle(Paint.Style.FILL);
    }
    void dot(Canvas c, float x, float y, float radius, int color) { p.setColor(color); p.setShader(null); p.setStyle(Paint.Style.FILL); c.drawCircle(x, y, radius, p); }

    // ---- icons: line drawings on a grid of 24 ----
    static final String GAUGE = "M5.2 17.5 A8.5 8.5 0 1 1 18.8 17.5 M12 13 L16 8.6 M13.2 13 A1.2 1.2 0 1 0 10.8 13 A1.2 1.2 0 1 0 13.2 13 Z", PEAK = "M4 17 L9.5 10.5 L13 14 L20 6.5 M14.8 6.5 L20 6.5 L20 11.7",
            LOCATE = "M18 12 A6 6 0 1 0 6 12 A6 6 0 1 0 18 12 Z M12 3 L12 6 M12 18 L12 21 M3 12 L6 12 M18 12 L21 12 M13 12 A1 1 0 1 0 11 12 A1 1 0 1 0 13 12 Z",
            WHOLE = "M4.5 9 L4.5 4.5 L9 4.5 M15 4.5 L19.5 4.5 L19.5 9 M19.5 15 L19.5 19.5 L15 19.5 M9 19.5 L4.5 19.5 L4.5 15", PLUS = "M12 5.5 L12 18.5 M5.5 12 L18.5 12", MINUS = "M5.5 12 L18.5 12", BACK = "M14.5 5.5 L8 12 L14.5 18.5",
            EV = "M13.4 3.6 L6.8 13 L11.2 13 L10 20.4 L17.2 10.6 L12.6 10.6 Z", NORTH = "M12 3.5 L12 9 M12 3.5 L9 6.8 M12 3.5 L15 6.8 M8.5 20.5 L8.5 13 L15.5 20.5 L15.5 13", AHEAD = "M12 3.4 L18.8 20.4 C16.1 18.8 13.9 18.3 12 18.3 C10.1 18.3 7.9 18.8 5.2 20.4 Z M12 10 L12 11.2 M12 14.3 L12 15.5", LIST = "M9 6.5 L19.5 6.5 M9 12 L19.5 12 M9 17.5 L19.5 17.5 M5.9 6.5 A0.7 0.7 0 1 0 4.5 6.5 A0.7 0.7 0 1 0 5.9 6.5 Z M5.9 12 A0.7 0.7 0 1 0 4.5 12 A0.7 0.7 0 1 0 5.9 12 Z M5.9 17.5 A0.7 0.7 0 1 0 4.5 17.5 A0.7 0.7 0 1 0 5.9 17.5 Z",
            MAPFOLD = "M3.5 8 L9 6 L15 8.4 L20.5 6.4 L20.5 17 L15 19 L9 16.6 L3.5 18.6 Z M9 6 L9 16.6 M15 8.4 L15 19 M12 13.6 C10.2 11.2 9.4 10 9.4 8.6 A2.6 2.6 0 0 1 14.6 8.6 C14.6 10 13.8 11.2 12 13.6 Z",
            REFRESH = "M19 11 A7.2 7.2 0 0 0 6.2 7.6 M5.6 3.8 L6 8 L10.2 7.8 M5 13 A7.2 7.2 0 0 0 17.8 16.4 M18.4 20.2 L18 16 L13.8 16.2", USB = "M9 4 L15 4 L15 8.5 L9 8.5 Z M7.5 8.5 L16.5 8.5 L16.5 15 A4.5 4.5 0 0 1 7.5 15 Z M11 6.2 L11 6.3 M13 6.2 L13 6.3 M12 19.5 L12 21",
            CHECK = "M6 12.6 L10.4 17 L18.2 8", ROAD = "M8 4 L4.5 20 M16 4 L19.5 20 M12 4.5 L12 7.5 M12 10.5 L12 13.5 M12 16.5 L12 19.5", SWAP = "M4 8.5 L19 8.5 M15.5 5 L19 8.5 L15.5 12 M20 15.5 L5 15.5 M8.5 12 L5 15.5 L8.5 19", NEXT = "M9.5 5.5 L16 12 L9.5 18.5", TRASH = "M5 7 L19 7 M9.5 7 L9.5 4.5 L14.5 4.5 L14.5 7 M6.5 7 L7.4 19.5 L16.6 19.5 L17.5 7 M10.4 10.5 L10.7 16 M13.6 10.5 L13.3 16",
            SHARE = "M8.4 12 A2.4 2.4 0 1 0 3.6 12 A2.4 2.4 0 1 0 8.4 12 Z M19.4 6 A2.4 2.4 0 1 0 14.6 6 A2.4 2.4 0 1 0 19.4 6 Z M19.4 18 A2.4 2.4 0 1 0 14.6 18 A2.4 2.4 0 1 0 19.4 18 Z M8.2 10.9 L14.8 7.2 M8.2 13.1 L14.8 16.8",
            PAGE = "M6.5 3.8 L13.8 3.8 L17.8 7.8 L17.8 20.2 L6.5 20.2 Z M13.8 3.8 L13.8 7.8 L17.8 7.8 M9.4 12 L14.9 12 M9.4 15.6 L14.9 15.6",
            DEEP = "M12 3.5 L19.5 7.8 L19.5 16.2 L12 20.5 L4.5 16.2 L4.5 7.8 Z M4.5 7.8 L12 12 L19.5 7.8 M12 12 L12 20.5";
    static final String[] USES = { "M20 12 A8 8 0 1 0 4 12 A8 8 0 1 0 20 12 Z M14.4 12 A2.4 2.4 0 1 0 9.6 12 A2.4 2.4 0 1 0 14.4 12 Z M12 9.6 L12 4 M14.28 11.26 L19.61 9.53 M13.41 13.94 L16.7 18.47 M10.59 13.94 L7.3 18.47 M9.72 11.26 L4.39 9.53",
            "M12 12 L12 20 M12 17.28 L10.2 18.32 M12 17.28 L13.8 18.32 M12 12 L5.07 16 M7.43 14.64 L5.63 13.6 M7.43 14.64 L7.43 16.72 M12 12 L5.07 8 M7.43 9.36 L7.43 7.28 M7.43 9.36 L5.63 10.4 M12 12 L12 4 M12 6.72 L13.8 5.68 M12 6.72 L10.2 5.68 M12 12 L18.93 8 M16.57 9.36 L18.37 10.4 M16.57 9.36 L16.57 7.28 M12 12 L18.93 16 M16.57 14.64 L16.57 16.72 M16.57 14.64 L18.37 13.6",
            "M7 7 L17 7 L17 17 L7 17 Z M10 10 L14 10 L14 14 L10 14 Z M9.5 7 L9.5 4 M14.5 7 L14.5 4 M9.5 20 L9.5 17 M14.5 20 L14.5 17 M4 9.5 L7 9.5 M4 14.5 L7 14.5 M17 9.5 L20 9.5 M17 14.5 L20 14.5",
            "M4.25 7.5 L17.75 7.5 L17.75 16.5 L4.25 16.5 Z M17.75 10.5 L19.75 10.5 L19.75 13.5 L17.75 13.5 M8 12 L14 12 M11 9 L11 15" };

    void icon(Canvas c, String d, float x, float y, float size, float line, int color) {
        Path q = icons.get(d + size);
        if (q == null) icons.put(d + size, q = path(d, size / 24));          // the hardware Canvas of 4.4 blurs shapes drawn enlarged: one shape is kept for each size
        p.setColor(color); p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(line * size / 24); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        c.save(); c.translate(x, y); c.drawPath(q, p); c.restore();
        p.setStyle(Paint.Style.FILL);
    }
    /** Only knows "M x y L x y C x y x y x y A r r 0 large direction x y Z". Every arc is a circle */
    static Path path(String d, float k) {
        Path q = new Path(); String[] t = d.split(" "); float x = 0, y = 0;
        for (int i = 0; i < t.length; ) {
            char what = t[i].charAt(0);
            if (what == 'Z') { q.close(); i++; continue; }
            float a = k * Float.parseFloat(t[i].substring(1));
            if (what == 'A') {
                boolean large = t[i + 3].equals("1"), clock = t[i + 4].equals("1"); float x1 = k * Float.parseFloat(t[i + 5]), y1 = k * Float.parseFloat(t[i + 6]);
                double dx = x1 - x, dy = y1 - y, far = Math.hypot(dx, dy), h = Math.sqrt(Math.max(0, a * a - far * far / 4)) * (large == clock ? -1 : 1), cx = (x + x1) / 2 - dy / far * h, cy = (y + y1) / 2 + dx / far * h;
                h = 0; double from = Math.toDegrees(Math.atan2(y - cy, x - cx)), sweep = Math.toDegrees(Math.atan2(y1 - cy, x1 - cx)) - from;
                if (clock && sweep <= 0) sweep += 360; if (!clock && sweep >= 0) sweep -= 360;
                q.arcTo(new RectF((float) cx - a, (float) cy - a, (float) cx + a, (float) cy + a), (float) from, (float) sweep);
                x = x1; y = y1; i += 7;
            } else if (what == 'C') { float[] f = new float[6]; f[0] = a; for (int j = 1; j < 6; j++) f[j] = k * Float.parseFloat(t[i + j]); q.cubicTo(f[0], f[1], f[2], f[3], x = f[4], y = f[5]); i += 6;
            } else { float b = k * Float.parseFloat(t[i + 1]); if (what == 'M') q.moveTo(a, b); else q.lineTo(a, b); x = a; y = b; i += 2; }
        }
        return q;
    }

    /** A switch: 68 x 38 */
    void toggle(Canvas c, float x, float y, boolean on) { box(c, x, y, 68, 38, 19, on ? brand : track); dot(c, x + (on ? 49 : 19), y + 19, 15, 0xffffffff); }

    // ---- start and destination ----
    /** Marks of a past route in the speed colors of the route: a pin with a steering wheel, a checkered flag. The foot marks the place and is in the middle of the bitmap */
    Bitmap end(boolean start) { Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888); end(new Canvas(b), 48, 48, start); return b; }
    /** The marks reach at most 40 up from the place and 28 to the right */
    void end(Canvas c, float x, float y, boolean start) { mark(c, x, y, start, null); }
    /** stop = the number on the flag of a stop on the way. Such a flag has one color. Empty without a number, null for the other marks */
    void mark(Canvas c, float x, float y, boolean start, String stop) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); float k = start ? .7f : .55f, t = .7f / k;       // t: outline and pole are as thick on the smaller flag as on the pin
        Path body = start ? path("M0 0 C-4 -9 -20 -16 -20 -32 A20 20 0 1 1 20 -32 C20 -16 4 -9 0 0 Z", 1) : cloth(0, 45, 0, 28.5f), pole = new Path();
        pole.addRoundRect(new RectF(-2 * t, -58 - 2 * t, 2 * t, 2 * t - 1), 2 * t, 2 * t, Path.Direction.CW);
        c.save(); c.translate(x, y); c.scale(k, k);
        p.setColor(0x730c0824); c.drawOval(new RectF(-8, -3.4f, 8, 3.4f), p);
        Path all = new Path(body); if (!start) all.addPath(pole);
        p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeJoin(Paint.Join.ROUND);
        if (!night) { c.translate(0, 1.5f); p.setColor(0x420c0824); p.setStrokeWidth(5 * t + 3); c.drawPath(all, p); c.translate(0, -1.5f); }       // a white outline does not stand off the light map without a shadow
        p.setColor(night ? 0xff0f1217 : 0xffffffff); p.setStrokeWidth(5 * t); c.drawPath(all, p);
        p.setStyle(Paint.Style.FILL);
        if (start) wheel(c, p, body);
        else if (stop != null) {
            p.setColor(0xff2f86e6); c.drawPath(body, p); p.setColor(night ? 0xffffffff : 0xff1b2127); c.drawPath(pole, p);
            p.setTypeface(faces[BOLD]); p.setTextSize(27); p.setColor(0xffffffff); c.drawText(stop, 23.5f - p.measureText(stop) / 2, -33, p);
        } else {
            p.setColor(0xffffffff); c.drawPath(body, p);
            for (int i = 0; i < 5; i++) for (int j = i % 2; j < 3; j += 2) { p.setColor(speeds[i]); c.drawPath(cloth(9 * i, 9 * i + 9, 9.5f * j, 9.5f * j + 9.5f), p); }
            p.setColor(night ? 0xffffffff : 0xff1b2127); c.drawPath(pole, p);
        }
        c.restore();
    }
    /** The pin's face. The rim runs through the speed colors from the lower left over the top to the lower right */
    private void wheel(Canvas c, Paint p, Path body) {
        p.setShader(new LinearGradient(0, -52, 0, 0, 0xff8f81ff, 0xff5140d6, Shader.TileMode.CLAMP)); c.drawPath(body, p); p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setColor(0xffffffff); p.setStrokeWidth(2.4f); c.drawPath(body, p);
        p.setStyle(Paint.Style.FILL); c.translate(0, -32); c.drawCircle(0, 0, 18, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6.4f); RectF rim = new RectF(-13.2f, -13.2f, 13.2f, 13.2f); int dark = 0xff2a2440;
        p.setColor(dark); c.drawArc(rim, 54, 72, false, p);
        for (int i = 0; i < 5; i++) { p.setColor(speeds[i]); c.drawArc(rim, 125.4f + 57.6f * i, 58.8f, false, p); }
        p.setColor(dark); p.setStrokeWidth(3.6f); c.drawLine(-10.4f, 0, 10.4f, 0, p); c.drawLine(0, 0, 0, 10.4f, p);
        p.setStyle(Paint.Style.FILL); c.drawCircle(0, 0, 4, p);
    }
    /** A piece of the waving flag: x from a to b, height from top to low below its upper edge */
    private static Path cloth(float a, float b, float top, float low) {
        Path q = new Path(); int n = Math.round((b - a) / 2.25f);
        for (int i = 0; i <= 2 * n + 1; i++) { float x = a + (b - a) * (i <= n ? i : 2 * n + 1 - i) / n, y = -57 + 3.2f * (float) Math.sin(x / 45 * 2 * Math.PI) + (i <= n ? top : low); if (i == 0) q.moveTo(x, y); else q.lineTo(x, y); }
        q.close(); return q;
    }

    // ---- my position ----
    /**
     * My position, seen from above and pointing up: an arrow that is a road running ahead, one edge blue and one pink, with light in the direction of travel.
     * Unless arrow (the direction is unknown) a round spot in the same colors, gray if old. Drawn for a scale of .66: outline, edges and lane marks are thick enough to stay clear at that size
     */
    Bitmap me(boolean arrow, boolean old) {
        int glow = old ? 0x009693ac : 0x007c6efa, n = 160, road = old ? 0xff4a475c : 0xff251d5c, left = old ? 0xffa19eb3 : edges[0], right = old ? 0xffa19eb3 : edges[1];
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); c.translate(n / 2, n / 2); c.scale(.66f, .66f);
        p.setShader(new RadialGradient(0, 0, 62, new int[] { glow | 0x75000000, glow | 0x6b000000, glow }, new float[] { 0, .33f, 1 }, Shader.TileMode.CLAMP)); c.drawCircle(0, 0, 62, p);
        if (arrow) {
            p.setShader(new RadialGradient(0, 0, 116, new int[] { glow | 0xd9000000, glow | 0xcc000000, glow }, new float[] { 0, .2f, 1 }, Shader.TileMode.CLAMP));
            Path q = new Path(); q.moveTo(0, 0); q.arcTo(new RectF(-108, -108, 108, 108), -110, 40); q.close(); c.drawPath(q, p);
        }
        p.setShader(null);
        Path body; if (arrow) body = path("M0 -40 L25 25 C15 19 7 17 0 17 C-7 17 -15 19 -25 25 Z", 1); else { body = new Path(); body.addCircle(0, 0, 20, Path.Direction.CW); }
        p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeJoin(Paint.Join.ROUND);
        c.translate(0, 2); p.setColor(0x180c0824); for (int w = 15; w <= 21; w += 3) { p.setStrokeWidth(w); c.drawPath(body, p); } c.translate(0, -2);       // a soft shadow
        p.setColor(0xffffffff); p.setStrokeWidth(12); c.drawPath(body, p);
        p.setStyle(Paint.Style.FILL); p.setColor(road); c.drawPath(body, p);
        if (arrow) {
            p.setColor(left); c.drawPath(path("M0 -40 L-25 25 L-16 20.4 Z", 1), p); p.setColor(right); c.drawPath(path("M0 -40 L25 25 L16 20.4 Z", 1), p);
            p.setColor(0xffffffff); c.drawPath(path("M-1.7 -19 L1.7 -19 L2.8 -8 L-2.8 -8 Z M-3.3 -1 L3.3 -1 L4.8 14 L-4.8 14 Z", 1), p);
        } else {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6.5f); RectF rim = new RectF(-16.8f, -16.8f, 16.8f, 16.8f);
            p.setColor(left); c.drawArc(rim, 100, 160, false, p); p.setColor(right); c.drawArc(rim, -80, 160, false, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xffffffff); c.drawCircle(0, 0, 6.5f, p);
        }
        return b;
    }
}
