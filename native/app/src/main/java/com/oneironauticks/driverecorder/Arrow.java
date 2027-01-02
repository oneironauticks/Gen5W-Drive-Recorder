package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * The picture and the name of a turn, from the code sent to the cluster. Up to 2E the codes are kinds of turns that the cluster draws by an angle, from 41 on they are ready-made pictures.
 * Every picture the cluster of the EV6 has is here, drawn in our own way. For any other code of gives null: no arrow is better than a wrong one.
 * Angles are in degrees, clockwise from straight on. -180 is a U-turn to the left, 180 one to the right.
 */
final class Arrow {
    private static final int ROAD = 0, RING = 1, CLOCK = 2, FLAG = 3, SIGN = 4, ENTER = 5, LEAVE = 6, WALK = 7, PIN = 8;
    private static final int[] NONE = {};
    private static final String TUNNEL = "M3.5 19.5 L3.5 12.5 A8.5 8.5 0 0 1 20.5 12.5 L20.5 19.5 M9.2 19.5 L10.7 12.5 M14.8 19.5 L13.3 12.5", TOLL = "M4 20 L4 9.5 L10 9.5 L10 20 M4 14 L10 14 M10 12.5 L21 5.5 M2.5 20 L21.5 20",
            REST = "M5.5 9 L16 9 L16 14.5 A4.5 4.5 0 0 1 11.5 19 L10 19 A4.5 4.5 0 0 1 5.5 14.5 Z M16 10.5 L17.2 10.5 A2.3 2.3 0 0 1 17.2 15.1 L16 15.1 M8.8 3.8 L8.8 5.8 M12.7 3.8 L12.7 5.8", FERRY = "M3.5 14 L20.5 14 L17.8 19.5 L6.2 19.5 Z M7 14 L7 8.5 L17 8.5 L17 14 M12 8.5 L12 4.5",
            SHIP = "M4.5 9 L19.5 9 L17.2 13.6 L6.8 13.6 Z M7.6 9 L7.6 4.8 L16.4 4.8 L16.4 9 M12 4.8 L12 2 ", BOARD = SHIP + "M12 22 L12 17.2 M9.2 20 L12 17.2 L14.8 20", LAND = SHIP + "M12 17.2 L12 22 M9.2 19.2 L12 22 L14.8 19.2";

    private final int what, to;                                // to = the way to take, for a flag the side of the road it is on: 1 right, -1 left
    private final int[] off;                                   // roads that are there but not taken
    private final String sign, ko, en;                         // sign = the drawing of a sign, the words on a plate below the arrow, or the number of a stop
    private Arrow(int what, int to, int[] off, String sign, String ko, String en) { this.what = what; this.to = to; this.off = off; this.sign = sign; this.ko = ko; this.en = en; }

    static final Arrow GOAL = new Arrow(FLAG, 0, NONE, null, "목적지", "Destination");
    /** What to call it if no road name came with it */
    String say() { return Words.say(ko, en); }
    /** Some kinds have a name only */
    boolean drawn() { return what != SIGN || sign != null; }

    static Arrow of(int code, int angle) {
        int a = (angle % 360 + 540) % 360 - 180, side = a > 0 ? 1 : -1;
        if (code >= 0x60 && code <= 0x6b || code >= 0xc0 && code <= 0xcb) return ring((code & 15) * 30, code >= 0xc0);          // the last digit is the hour of a clock with us coming from 6
        if (code >= 0x71 && code <= 0x7e) return flag((code - 0x70) / 3, (code - 0x70) % 3);                                     // the destination, then four stops, each ahead, on the right and on the left
        switch (code) {
            case 0x02: case 0x03: case 0x04: case 0x05: case 0x70: return GOAL;
            case 0x89: return new Arrow(WALK, 0, NONE, null, "걸어서 목적지까지", "Walk to the destination");
            case 0x8a: return new Arrow(WALK, 0, NONE, "", "걸어서 경유지까지", "Walk to the waypoint");
            case 0xdb: return new Arrow(PIN, 0, NONE, null, "출발", "Start");
            case 0x06: case 0x07: return named("지도에 없는 길", "Off the map");
            case 0x0b: case 0x41: case 0xac: case 0xd9: return turn(0);
            case 0x09: case 0x0a: return named("경로 탐색 중", "Finding a route");
            case 0x0c: return a == 0 || a == -180 ? named("차로 변경", "Change lanes") : new Arrow(ROAD, 45 * side, NONE, null, "차로 변경", "Change lanes");
            case 0x0d: case 0x0e: case 0x0f: case 0x10: case 0x22: return turn(a);
            case 0x24: return a == 0 || a == -180 ? plate(0, "EXIT", "출구", "Exit") : exit(side);
            case 0x11: case 0x13: case 0x14: case 0x27: case 0x28: case 0xa4: return exit(1);
            case 0x12: case 0x15: case 0x16: case 0x29: case 0x2a: case 0xa5: return exit(-1);
            case 0xa3: return plate(0, "EXIT", "출구", "Exit");
            case 0xa0: return plate(0, "IN", "진입로", "Ramp");
            case 0xa1: return new Arrow(ROAD, 45, new int[1], null, "오른쪽 진입로", "Ramp on the right");
            case 0xa2: return new Arrow(ROAD, -45, new int[1], null, "왼쪽 진입로", "Ramp on the left");
            case 0x4c: return plate(-90, "비보호", "비보호 좌회전", "Unprotected left turn");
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
            case 0x90: return split(45, -45);
            case 0x91: return split(-45, 45);
            case 0x92: case 0xdc: case 0xde: case 0xe9: return split(0, 45);
            case 0x94: case 0xdd: case 0xdf: case 0xea: return split(0, -45);
            case 0x93: return split(45, 0);
            case 0x95: return split(-45, 0);
            case 0xce: case 0xe0: case 0xe6: case 0xeb: return split(0, 40, 80);
            case 0xcf: case 0xe2: case 0xe5: case 0xe8: case 0xed: return split(0, -40, -80);
            case 0x56: case 0xd0: case 0xda: case 0xe1: case 0xe4: case 0xe7: case 0xec: return split(0, -45, 45);
            case 0xd1: case 0xe3: return split(-45, 0, 45);
            case 0xd2: return split(45, 0, -45);
            case 0xd5: return split(-75, -30);
            case 0xd6: return split(-30, -75);
            case 0xd7: return split(30, 75);
            case 0xd8: return split(75, 30);
            case 0xee: return split(-85, -50, -15);
            case 0xef: return split(-50, -85, -15);
            case 0xf0: return split(-15, -85, -50);
            case 0xf1: return split(15, 50, 85);
            case 0xf2: return split(50, 15, 85);
            case 0xf3: return split(85, 15, 50);
            case 0x42: return turn(45);
            case 0x43: return turn(90);
            case 0x44: return turn(135);
            case 0x45: return turn(-135);
            case 0x46: return turn(-90);
            case 0x47: return turn(-45);
            case 0x48: case 0xf8: case 0xf9: case 0xfa: case 0xfb: case 0xfc: return turn(-180);
            case 0x49: return turn(180);
            case 0xcc: return new Arrow(ENTER, 0, NONE, null, "회전교차로 진입", "Enter the roundabout");
            case 0xcd: return new Arrow(LEAVE, 0, NONE, null, "회전교차로 진출", "Leave the roundabout");
            case 0xb0: return new Arrow(SIGN, 0, NONE, FERRY, "페리", "Ferry");
            case 0xd3: return new Arrow(SIGN, 0, NONE, BOARD, "페리 타기", "Board the ferry");
            case 0xd4: return new Arrow(SIGN, 0, NONE, LAND, "페리에서 내리기", "Leave the ferry");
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
    /** An arrow with a small plate below it */
    private static Arrow plate(int to, String words, String ko, String en) { return new Arrow(ROAD, to, NONE, words, ko, en); }
    /** stop = 0 for the destination, side = 0 ahead, 1 on the right, 2 on the left */
    private static Arrow flag(int stop, int side) {
        String ko = stop == 0 ? "목적지" : "경유지 " + stop, en = stop == 0 ? "Destination" : "Waypoint " + stop;
        return new Arrow(FLAG, side == 2 ? -1 : side, NONE, stop == 0 ? null : "" + stop, side == 0 ? ko : ko + (side == 1 ? "(오른쪽)" : "(왼쪽)"), side == 0 ? en : en + (side == 1 ? " on the right" : " on the left"));
    }
    private static Arrow exit(int side) { return new Arrow(ROAD, 45 * side, new int[1], null, side > 0 ? "오른쪽 출구" : "왼쪽 출구", side > 0 ? "Exit right" : "Exit left"); }
    private static Arrow fork(int side) { return fork(side, side > 0 ? "오른쪽 길" : "왼쪽 길", side > 0 ? "Keep right" : "Keep left"); }
    private static Arrow fork(int side, String ko, String en) { return new Arrow(ROAD, 30 * side, new int[] { -30 * side }, null, ko, en); }
    /** A road that parts into several. If all of them lead to one side, the name counts them from there */
    private static Arrow split(int to, int... off) {
        int left = 0, right = 0; boolean across = to == 0; for (int o : off) { if (o < to) left++; else right++; across |= o == 0 || o > 0 != to > 0; }
        if (across) return to != 0 ? new Arrow(ROAD, to, off, null, to > 0 ? "오른쪽 길" : "왼쪽 길", to > 0 ? "Keep right" : "Keep left") : left > 0 && right > 0 ? new Arrow(ROAD, 0, off, null, "가운데 길", "Middle road") : new Arrow(ROAD, 0, off, null, "직진", "Continue straight");
        int n = to > 0 ? right : left; String ko = to > 0 ? "오른쪽" : "왼쪽", en = to > 0 ? "right" : "left";
        return new Arrow(ROAD, to, off, null, n == 0 ? "맨 " + ko + " 길" : ko + "에서 " + (n == 1 ? "두" : "세") + " 번째 길", n == 0 ? "Far " + en + " road" : (n == 1 ? "Second" : "Third") + " from the " + en);
    }
    /** clock = clockwise, where traffic keeps to the left. Back the way we came is the last way out, and it is drawn beside the road we come on, so that both can be told apart */
    private static Arrow ring(int to, boolean clock) { int a = (to + 540) % 360 - 180; return new Arrow(clock ? CLOCK : RING, a == -180 ? clock ? 135 : -135 : Math.max(-135, Math.min(135, a)), NONE, null, "회전교차로", "Roundabout"); }

    // ---- the picture ----
    /** Into a square at x, y. line = thickness on a 24 grid, ink = the way to take, faint = what is there besides. The flag has colors of its own */
    void draw(Canvas c, Skin s, float x, float y, float size, float line, int ink, int faint) {
        if (what == SIGN) { if (sign != null) s.icon(c, sign, x, y, size, line * .8f, ink); return; }
        if (what == FLAG || what == WALK || what == PIN) { c.save(); c.translate(x, y); c.scale(size / 40, size / 40); mark(c, s, line * 40 / 24, ink); c.restore(); return; }
        Lines l = new Lines(); if (what == ROAD) l.road(to, off); else if (what == RING || what == CLOCK) l.ring(to, what == CLOCK); else l.circle(what == ENTER);
        boolean plate = sign != null && size > 50; float low = plate ? size * .66f : size;           // in a row the plate would be too small to read, and its name is beside it
        c.save(); if (plate) c.clipRect(x, y, x + size, y + low - 4); l.draw(c, s.p, x, y, size, line, ink, faint); c.restore();
        if (plate) { float text = size * .25f, wide = s.width(sign, text, Skin.BOLD) + text * .7f; s.box(c, x + (size - wide) / 2, y + low, wide, size - low, text * .3f, ink); s.center(c, sign, x + size / 2, y + low + (size - low) / 2 + text * .36f, text, Skin.BOLD, s.fill1); }
    }
    /** Flags and the pin, on a grid of 40. They have colors of their own */
    private void mark(Canvas c, Skin s, float line, int ink) {
        if (what == PIN) { c.scale(.92f, .92f); s.mark(c, 21.7f, 39.5f, true, null); return; }
        if (what == WALK) { foot(c, s, 27.4f, 37.5f, -10, ink); foot(c, s, 34.6f, 26.5f, 10, ink); c.translate(3.5f, 33); c.scale(.84f, .84f); s.mark(c, 0, 0, false, sign); return; }
        if (to == 0) { s.mark(c, 9, 36, false, sign); return; }
        Lines l = new Lines(); l.beside(); l.draw(c, s.p, to > 0 ? -12.7f : 12.7f, 0, 40, line * 24 / 40, ink, 0);
        c.translate(to > 0 ? 17.4f : 3.2f, 35); c.scale(.82f, .82f); s.mark(c, 0, 0, false, sign);
    }
    /** A print of a shoe, turned a little outward. x, y = its heel */
    private static void foot(Canvas c, Skin s, float x, float y, float turn, int ink) { c.save(); c.rotate(turn, x, y); s.box(c, x - 2.9f, y - 13, 5.8f, 7.8f, 2.8f, ink); s.box(c, x - 2.4f, y - 4, 4.8f, 4, 1.8f, ink); c.restore(); }
    /** The arrows of a lane (Turn.lanes). If only some of them are to be taken, the others are faint */
    static void lane(Canvas c, Paint p, float x, float y, float size, float line, int ink, int faint, int[] lane) { Lines l = new Lines(); l.lane(lane); l.draw(c, p, x, y, size, line, ink, faint); }

    /** Lines in units of their own, and how far they reach. We come from below, and the roads part near 0, 0 */
    private static final class Lines {
        private final Path way = new Path(), other = new Path(); private float left, top, right, bottom;

        void road(int to, int[] off) {
            float more = Math.abs(to) == 180 ? 0 : Math.max(0, Math.abs(to) - 45) / 9f;           // the sharper the turn, the longer its lines have to be to stay apart
            if (off.length == 0) { arm(way, 10 + more * .8f, 0, to, 10 + more, 4.5f); return; }
            int near = 180; for (int o : off) near = Math.min(near, Math.abs(o - to));
            boolean even = off.length == 1 && off[0] == -to; float far = even ? 15 : near < 40 ? 12 : 13;       // the closer the roads, the farther the arrowhead has to be from their ends
            for (int o : off) arm(other, 9, 0, o, far, 0);
            arm(way, 9, 0, to, even ? 15 : near < 40 ? 17 : 16, 4.2f);
        }
        /** The road beside a flag */
        void beside() { arm(way, 14, 0, 0, 12, 3.4f); }
        /** Several directions: the sharper one leaves the lane earlier, and one straight on keeps some distance to the others */
        void lane(int[] lane) {
            if (lane.length == 2) { road(lane[1], NONE); return; }
            boolean on = false, back = false; for (int i = 1; i < lane.length; i++) { on |= lane[i] == 0; back |= Math.abs(lane[i]) == 180; }
            for (int i = 1; i < lane.length; i++) {
                int a = lane[i], k = Math.abs(a); boolean wide = on && k == 45; float y = k == 180 ? 4 : back ? -6 : wide ? 3 : k > 90 ? 0 : (k - 54) / 9f;
                arm(lane[0] == 0 || (lane[0] >> i - 1 & 1) == 1 ? way : other, 10, y, wide ? a / 3 * 4 : a, k == 0 ? 11 + y : wide ? 11 : 10, 3.5f);
            }
        }
        /** Into a roundabout, or out of one */
        void circle(boolean in) {
            RectF r = new RectF(-7, -7, 7, 7); reach(-7, -7); reach(7, 7); other.addCircle(0, 0, 7, Path.Direction.CW);
            if (in) { way.moveTo(0, 15); reach(0, 15); way.lineTo(0, 7); way.arcTo(r, 90, -122); head(way, at(58, 7), -14, 4.2f); }       // the arrowhead lies along the last piece of the bend
            else { float[] q = at(120, 7); way.moveTo(q[0], q[1]); way.arcTo(r, 30, -120); way.lineTo(0, -16); head(way, new float[] { 0, -16 }, 0, 4.2f); }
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
