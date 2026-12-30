package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * The picture and the name of a turn, from the code sent to the cluster. Up to 2E the codes are kinds of turns that the cluster draws by an angle, from 40 on they are ready-made pictures.
 * Only codes with a known meaning are here. For any other of gives null: no arrow is better than a wrong one.
 * Angles are in degrees, clockwise from straight on. -180 is a U-turn to the left, 180 one to the right.
 */
final class Arrow {
    private static final int ROAD = 0, RING = 1, CLOCK = 2, FLAG = 3, SIGN = 4, NONE = 999;
    private static final String TUNNEL = "M3.5 19.5 L3.5 12.5 A8.5 8.5 0 0 1 20.5 12.5 L20.5 19.5 M9.2 19.5 L10.7 12.5 M14.8 19.5 L13.3 12.5", TOLL = "M4 20 L4 9.5 L10 9.5 L10 20 M4 14 L10 14 M10 12.5 L21 5.5 M2.5 20 L21.5 20",
            REST = "M5.5 9 L16 9 L16 14.5 A4.5 4.5 0 0 1 11.5 19 L10 19 A4.5 4.5 0 0 1 5.5 14.5 Z M16 10.5 L17.2 10.5 A2.3 2.3 0 0 1 17.2 15.1 L16 15.1 M8.8 3.8 L8.8 5.8 M12.7 3.8 L12.7 5.8", FERRY = "M3.5 14 L20.5 14 L17.8 19.5 L6.2 19.5 Z M7 14 L7 8.5 L17 8.5 L17 14 M12 8.5 L12 4.5";

    private final int what, to, off;                           // off = a road that is there but not taken
    private final String sign, ko, en;
    private Arrow(int what, int to, int off, String sign, String ko, String en) { this.what = what; this.to = to; this.off = off; this.sign = sign; this.ko = ko; this.en = en; }

    static final Arrow GOAL = new Arrow(FLAG, 0, NONE, null, "목적지", "Destination");
    /** What to call it if no road name came with it */
    String say() { return Words.say(ko, en); }
    /** Some kinds have a name only: an exit without a side must not point anywhere */
    boolean drawn() { return what != SIGN || sign != null; }

    static Arrow of(int code, int angle) {
        int a = (angle % 360 + 540) % 360 - 180, side = a > 0 ? 1 : -1;
        if (code >= 0x60 && code <= 0x6b || code >= 0xc0 && code <= 0xcb) return ring((code & 15) * 30, code >= 0xc0);          // the last digit is the hour of a clock with us coming from 6
        switch (code) {
            case 0x02: case 0x03: case 0x04: case 0x05: case 0x70: return GOAL;
            case 0x71: return new Arrow(FLAG, 0, NONE, null, "목적지(오른쪽)", "Destination on the right");
            case 0x72: return new Arrow(FLAG, 0, NONE, null, "목적지(왼쪽)", "Destination on the left");
            case 0x06: case 0x07: return named("지도에 없는 길", "Off the map");
            case 0x0b: case 0x41: case 0x92: case 0xac: return turn(0);
            case 0x09: case 0x0a: return named("경로 탐색 중", "Finding a route");
            case 0x0c: return a == 0 || a == -180 ? named("차로 변경", "Change lanes") : new Arrow(ROAD, 45 * side, NONE, null, "차로 변경", "Change lanes");
            case 0x0d: case 0x0e: case 0x0f: case 0x10: case 0x22: return turn(a);
            case 0x24: return a == 0 || a == -180 ? named("출구", "Exit") : exit(side);
            case 0x11: case 0x13: case 0x14: case 0x27: case 0x28: case 0xa4: return exit(1);
            case 0x12: case 0x15: case 0x16: case 0x29: case 0x2a: case 0xa5: return exit(-1);
            case 0x56: case 0xa3: return named("출구", "Exit");
            case 0xa0: return named("진입로", "Ramp");
            case 0xa1: return new Arrow(ROAD, 45, 0, null, "오른쪽 진입로", "Ramp on the right");
            case 0xa2: return new Arrow(ROAD, -45, 0, null, "왼쪽 진입로", "Ramp on the left");
            case 0x19: case 0x1a: return a == 0 ? turn(0) : a == -180 ? null : fork(side);
            case 0x17: case 0x51: case 0x54: case 0xad: return fork(1);
            case 0x18: case 0x52: case 0x55: case 0xae: return fork(-1);
            case 0x2b: case 0x57: return fork(1, "고가차도 진입", "Take the overpass");
            case 0x2c: case 0x58: return fork(-1, "고가차도 진입", "Take the overpass");
            case 0x2d: case 0x5a: return fork(1, "지하차도 진입", "Take the underpass");
            case 0x2e: case 0x5b: return fork(-1, "지하차도 진입", "Take the underpass");
            case 0x1f: case 0x26: return turn(180 * side);
            case 0x1b: case 0x1d: case 0x20: case 0x23: case 0x25: return ring(a, false);
            case 0x1c: case 0x1e: case 0x21: return ring(a, true);
            case 0x42: case 0x90: return turn(45);
            case 0x43: return turn(90);
            case 0x44: return turn(135);
            case 0x45: return turn(-135);
            case 0x46: return turn(-90);
            case 0x47: case 0x91: return turn(-45);
            case 0x48: return turn(-180);
            case 0x49: return turn(180);
            case 0xb0: return new Arrow(SIGN, 0, NONE, FERRY, "페리", "Ferry");
            case 0xb1: return new Arrow(SIGN, 0, NONE, TUNNEL, "터널", "Tunnel");
            case 0xb2: case 0xb8: return new Arrow(SIGN, 0, NONE, TOLL, "톨게이트", "Toll gate");
            case 0xb7: return new Arrow(SIGN, 0, NONE, REST, "휴게소", "Rest area");
            default: return null;
        }
    }
    private static Arrow named(String ko, String en) { return new Arrow(SIGN, 0, NONE, null, ko, en); }
    private static Arrow turn(int to) {
        int a = Math.abs(to); boolean r = to > 0;
        if (a < 15) return new Arrow(ROAD, 0, NONE, null, "직진", "Continue straight");
        if (a >= 165) return new Arrow(ROAD, r ? 180 : -180, NONE, null, "유턴", "U-turn");
        return a < 60 ? new Arrow(ROAD, to, NONE, null, r ? "오른쪽 방향" : "왼쪽 방향", r ? "Bear right" : "Bear left") : a < 115 ? new Arrow(ROAD, to, NONE, null, r ? "우회전" : "좌회전", r ? "Turn right" : "Turn left")
                : new Arrow(ROAD, to, NONE, null, r ? "5시 방향 우회전" : "7시 방향 좌회전", r ? "Sharp right" : "Sharp left");
    }
    private static Arrow exit(int side) { return new Arrow(ROAD, 45 * side, 0, null, side > 0 ? "오른쪽 출구" : "왼쪽 출구", side > 0 ? "Exit right" : "Exit left"); }
    private static Arrow fork(int side) { return fork(side, side > 0 ? "오른쪽 길" : "왼쪽 길", side > 0 ? "Keep right" : "Keep left"); }
    private static Arrow fork(int side, String ko, String en) { return new Arrow(ROAD, 30 * side, -30 * side, null, ko, en); }
    /** clock = clockwise, where traffic keeps to the left. Back the way we came is the last way out, and it is drawn beside the road we come on, so that both can be told apart */
    private static Arrow ring(int to, boolean clock) { int a = (to + 540) % 360 - 180; return new Arrow(clock ? CLOCK : RING, a == -180 ? clock ? 135 : -135 : Math.max(-135, Math.min(135, a)), NONE, null, "회전교차로", "Roundabout"); }

    // ---- the picture ----
    /** Into a square at x, y. line = thickness on a 24 grid, ink = the way to take, faint = what is there besides. The flag has colors of its own */
    void draw(Canvas c, Skin s, float x, float y, float size, float line, int ink, int faint) {
        if (what == FLAG) { float k = size / 40; c.save(); c.translate(x + size / 2 - 11 * k, y + size / 2 + 16 * k); c.scale(k, k); s.end(c, 0, 0, false); c.restore(); return; }
        if (what == SIGN) { if (sign != null) s.icon(c, sign, x, y, size, line * .8f, ink); return; }
        Lines l = new Lines(); if (what == ROAD) l.road(to, off); else l.ring(to, what == CLOCK); l.draw(c, s.p, x, y, size, line, ink, faint);
    }
    /** The arrow of a lane. go = one direction or more, in degrees */
    static void lane(Canvas c, Paint p, float x, float y, float size, float line, int ink, int[] go) { Lines l = new Lines(); l.lane(go); l.draw(c, p, x, y, size, line, ink, 0); }

    /** Lines in units of their own, and how far they reach. We come from below, and the roads part near 0, 0 */
    private static final class Lines {
        private final Path way = new Path(), other = new Path(); private float left, top, right, bottom;

        void road(int to, int off) {
            float more = Math.abs(to) == 180 ? 0 : Math.max(0, Math.abs(to) - 45) / 9f;           // the sharper the turn, the longer its lines have to be to stay apart
            if (off == NONE) { arm(way, 10 + more * .8f, 0, to, 10 + more, 4.5f); return; }
            arm(other, 9, 0, off, off == 0 ? 13 : 15, 0); arm(way, 9, 0, to, off == 0 ? 16 : 15, 4.2f);
        }
        /** Several directions: the sharper one leaves the lane earlier, and one straight on keeps some distance to the others */
        void lane(int[] go) {
            if (go.length == 1) { road(go[0], NONE); return; }
            boolean on = false, back = false; for (int a : go) { on |= a == 0; back |= Math.abs(a) == 180; }
            for (int a : go) {
                int k = Math.abs(a); boolean wide = on && k == 45; float y = k == 180 ? 4 : back ? -6 : wide ? 3 : k > 90 ? 0 : (k - 54) / 9f;
                arm(way, 10, y, wide ? a / 3 * 4 : a, k == 0 ? 11 + y : wide ? 11 : 10, 3.5f);
            }
        }
        void ring(int to, boolean clock) {
            way.moveTo(0, 13); reach(0, 13); way.lineTo(0, 5); way.arcTo(new RectF(-5, -5, 5, 5), 90, clock ? 180 + to : to - 180); reach(-5, -5); reach(5, 5);
            float[] tip = at(to, 13); way.lineTo(tip[0], tip[1]); head(way, tip, to, 4); other.addCircle(0, 0, 5, Path.Direction.CW);
        }

        /** From below up to y, then on to the angle a. Without an arrowhead if head = 0 */
        private void arm(Path q, float low, float y, int a, float far, float head) {
            int k = Math.abs(a); float[] d = at(a, 1), tip = { d[0] * far, y + d[1] * far }; q.moveTo(0, low); reach(0, low);
            if (k == 180) {
                boolean alone = y == 0; float r = alone ? 4.2f : 3, x = a > 0 ? 2 * r : -2 * r; if (alone) y = -5;
                q.lineTo(0, y); q.arcTo(new RectF(Math.min(0, x), y - r, Math.max(0, x), y + r), a > 0 ? 180 : 0, a); reach(0, y - r); tip = new float[] { x, alone ? 4 : 9.5f }; a = 180;
            } else if (k >= 15) {                                 // the corner is an arc: a curve through two points near it
                double t = Math.toRadians(k), round = Math.min(Math.min(10, 360.0 / k), .62 * Math.min(low - y, far) / Math.tan(t / 2)); float ends = (float) (round * Math.tan(t / 2)), near = (float) (ends - round * 4 / 3 * Math.tan(t / 4));
                q.lineTo(0, y + ends); q.cubicTo(0, y + near, d[0] * near, y + d[1] * near, d[0] * ends, y + d[1] * ends);
            }
            q.lineTo(tip[0], tip[1]); reach(tip[0], tip[1]); if (head > 0) head(q, tip, a, head);
        }
        private void head(Path q, float[] tip, float a, float big) {
            float[] l = at(a - 135, big * 1.4142f), r = at(a + 135, big * 1.4142f); reach(tip[0] + l[0], tip[1] + l[1]); reach(tip[0], tip[1]); reach(tip[0] + r[0], tip[1] + r[1]);
            q.moveTo(tip[0] + l[0], tip[1] + l[1]); q.lineTo(tip[0], tip[1]); q.lineTo(tip[0] + r[0], tip[1] + r[1]);
        }
        private static float[] at(float a, float far) { double t = Math.toRadians(a); return new float[] { (float) Math.sin(t) * far, (float) -Math.cos(t) * far }; }
        private void reach(float x, float y) { left = Math.min(left, x); top = Math.min(top, y); right = Math.max(right, x); bottom = Math.max(bottom, y); }

        /** In the middle of the square, as large as fits */
        void draw(Canvas c, Paint p, float x, float y, float size, float line, int ink, int faint) {
            float wide = line * size / 24, k = (size - wide) / Math.max(20, Math.max(right - left, bottom - top));
            c.save(); c.translate(x + size / 2, y + size / 2); c.scale(k, k); c.translate(-(left + right) / 2, -(top + bottom) / 2);
            p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(wide / k); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(faint); c.drawPath(other, p); p.setColor(ink); c.drawPath(way, p); p.setStyle(Paint.Style.FILL); c.restore();
        }
    }
}
