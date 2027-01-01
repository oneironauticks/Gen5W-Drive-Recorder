package com.oneironauticks.driverecorder;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** Sharing: the photo to send in place of the map (also for GPX, to show how far it reaches), and on the right the QR code of the chosen one. The phone can fetch it only while this screen is up. */
final class Share extends Blank {
    static final int PHOTO = 0, GPX = 1, OPEN_MS = 5 * 60000;
    /** The Android part (Sender): draw the photo, save it in the car, open it to the phone */
    interface Way {
        /** heavy on a new thread, then on the main thread afterwards */
        void draw(Runnable heavy, Runnable then);
        Photo.Tiles tiles();
        /** Saves and opens. Answers on the main thread: the address (starts with http), or the reason: save, hotspot, valet */
        void send(int kind, Trip t, boolean covered, byte[] jpg, Done done);
        void stop();
    }
    interface Done { void done(String it); }

    private final Deck.Host host;
    /** The drive being shared. null if this screen is closed */
    Trip t;
    private int kind, asked; private boolean covered; private int[] rest;
    private final Photo[] made = new Photo[2];                // complete, trimmed at both ends
    private Photo shot; private String got; private boolean seen; private Path code;
    Share(Skin s, Live v, Deck.Host host) { super(s, v); this.host = host; }

    void open(Trip t) { this.t = t = t.copy(); kind = PHOTO; covered = false; shot = made[0] = made[1] = null; rest = Photo.hideEnds(t); start(); }
    void shut() { if (t == null) return; t = null; asked++; shot = made[0] = made[1] = null; code = null; host.way().stop(); }
    void kind(int k) { if (k != kind) { kind = k; start(); } }
    void cover() { covered = !covered; start(); }
    /** The phone has fetched it */
    void taken() { if (t != null && code != null) { seen = true; host.redraw(this); } }

    void start() {
        final int mine = ++asked, i = covered ? 1 : 0; final Trip of = t; final boolean night = s.night; final Share.Way way = host.way();
        got = null; code = null; seen = false; way.stop(); host.redraw(this);
        if (made[i] != null) { send(mine); return; }
        final int[] parts = covered ? rest : Photo.whole(of); final Photo[] p = { null };
        way.draw(new Runnable() { @Override public void run() { try { p[0] = new Photo(of, parts, !covered, night, way.tiles()); } catch (RuntimeException | OutOfMemoryError e) { android.util.Log.w("Engine", "photo not drawn", e); } } }, new Runnable() { @Override public void run() {
            if (mine != asked) return;
            if (p[0] == null) { got = "save"; host.redraw(Share.this); return; }
            made[i] = shot = p[0]; host.redraw(Share.this); send(mine);
        } });
    }
    private void send(final int mine) {
        shot = made[covered ? 1 : 0];
        host.way().send(kind, t, covered, shot.jpg, new Done() { @Override public void done(String it) {
            if (mine != asked) return;
            got = it; code = it.startsWith("http") ? cells(it) : null; host.redraw(Share.this);
        } });
    }
    private static Path cells(String url) {
        boolean[][] m = Qr.code(url); Path p = new Path();
        for (int y = 0; y < Qr.N; y++) for (int x = 0; x < Qr.N; x++) if (m[y][x]) { int to = x; while (to < Qr.N && m[y][to]) to++; p.moveTo(7 * x, 7 * y); p.lineTo(7 * to, 7 * y); p.lineTo(7 * to, 7 * y + 7); p.lineTo(7 * x, 7 * y + 7); p.close(); x = to; }
        return p;
    }

    private static final float HEAD = 126;
    @Override void stamp(Canvas c, float w, float h) { panel(c, w, h, HEAD); }
    @Override void paint(Canvas c) {
        back(c);
        int panel = w < SLIM ? 500 : 556;
        if (shot != null) {
            Bitmap b = shot.small; float room = w - panel - edge(w) - 12 - left, k = Math.min(1, room / b.getWidth()), wide = b.getWidth() * k, high = b.getHeight() * k, x = Math.round(left + (room - wide) / 2), y = Math.round((h - high) / 2);          // drawn smaller if it is narrow (a brush with the filter on)
            c.save(); c.translate(x, y); c.scale(k, k); c.drawBitmap(b, 0, 0, s.p); c.restore(); s.ring(c, x, y, wide, high, 32 * k);
        }
        float x = w - panel - edge(w), tall = h - 2 * EDGE, mid = x + panel / 2; plate(c, x, EDGE, panel, (int) tall, "");
        s.text(c, Words.say("공유", "Share"), x + 28, EDGE + 37, 20, Skin.MEDIUM, 0xffffffff);
        if (code != null) s.right(c, Words.say("5분 뒤에 닫힙니다", "Closes in 5 minutes"), x + panel - 28, EDGE + 37, 20, Skin.PLAIN, s.onBrand2);
        segment(c, "kind", new String[] { Words.say("사진", "Photo"), "GPX" }, kind, x + 28, EDGE + 54, 260);
        pill(c, "close", Words.say("닫기", "Close"), x + panel - 28, EDGE + 54, 0x2bffffff, 0xffffffff);

        float q = Math.round(mid - 143.5f), top = EDGE + HEAD + (tall - 598) / 4 + 14;
        s.box(c, q, top, 287, 287, 28, code != null ? 0xffffffff : s.raise);
        if (code != null) { Paint p = s.p; p.setColor(0xff000000); p.setAntiAlias(false); c.save(); c.translate(q + 28, top + 28); c.drawPath(code, p); c.restore(); p.setAntiAlias(true); }
        else if (got != null && !got.equals("valet")) { String again = Words.say("다시 시도", "Try again"); pill(c, "again", again, mid + s.width(again, 22, Skin.MEDIUM) / 2 + 28, top + 113, s.face, s.title); }
        String[] lines = s.wrap(text(), 23, Skin.PLAIN, panel - 56); for (int i = 0; i < lines.length; i++) s.center(c, lines[i], mid, top + 330 + 30 * i, 23, seen ? Skin.BOLD : Skin.PLAIN, seen ? s.ink : s.title);

        boolean can = rest.length > 0; String hide = can ? Words.say("출발지와 도착지 주변 " + Units.now.scale(500) + " 가리기", "Hide " + Units.now.scale(500) + " around start and end") : Words.say("짧은 주행이라 가리면 남는 길이 없습니다", "Too short to hide both ends");
        float size = 22 * Math.min(1, (panel - 56 - 84) / s.width(hide, 22, Skin.PLAIN)), wide = 84 + s.width(hide, size, Skin.PLAIN), at = mid - wide / 2, y = EDGE + tall - 70;
        s.toggle(c, at, y + 9, covered); s.text(c, hide, at + 84, y + 36, size, Skin.PLAIN, can ? s.line1 : s.line2); if (can) spot("cover", at - 12, y, wide + 24, 56, 0);
    }
    private String text() {
        if (got == null) return kind == PHOTO ? Words.say("사진을 준비하는 중입니다", "Preparing the photo") : Words.say("GPX를 준비하는 중입니다", "Preparing the GPX file");
        if (code != null) return seen ? Words.say("휴대폰에서 받았습니다", "Received on your phone") : Words.say("차 핫스팟에 연결한 휴대폰의 카메라로 찍으세요", "Join the car hotspot with your phone, then scan with its camera");
        return got.equals("hotspot") ? Words.say("차의 핫스팟이 꺼져 있습니다. 핫스팟을 켜고 다시 시도하세요. 파일은 차에 저장했습니다", "The car hotspot is off. Turn it on and try again. The file is saved in the car") : got.equals("valet") ? Words.say("발레 모드에서는 공유할 수 없습니다", "Sharing is off in valet mode") : Words.say("파일을 저장하지 못했습니다", "The file could not be saved");
    }
}
