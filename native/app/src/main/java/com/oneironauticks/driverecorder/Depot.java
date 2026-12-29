package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.Set;
import java.util.TreeSet;

/** Managing the stored maps, in the place of Shelf: how full the two storages are, which one new maps go to, and every map with its size, date and storage. Pressing the other storage beside a map moves it there. Maps can be updated here too, and chosen and deleted. MapUpdate does the work */
final class Depot extends Hud {
    private static final int HEAD = 126, PAD = 30, ROW = 72, MORE = 66, LIST = 292, TITLE = 44, FIRST = LIST + TITLE;        // the line above the maps stays in place while they are scrolled
    boolean open;
    /** ids chosen for deletion / asking once more */
    final Set<String> marked = new TreeSet<>(); boolean sure;
    private Atlas m; private float at;                         // how far the list is scrolled
    private String[] ask = {}; private float foot;             // the question at the bottom and its height, 0 without one
    Depot(Skin s, Live v) { super(s, v); }

    void show() { open = true; at = 0; }
    void shut() { open = false; clear(); }
    void clear() { marked.clear(); sure = false; lay(m); }
    void pick(String id) {
        boolean on = !marked.remove(id); if (on) marked.add(id); sure = false; lay(m);
        if (on) for (int i = 0; i < m.held.length; i++) if (m.held[i].id.equals(id)) at = Math.max(at, Math.min(end(), TITLE + rows(i) + ROW - (bottom() - LIST)));          // the question must not cover the map that was just chosen
    }
    /** New state: what is gone or being worked on is no longer chosen */
    void lay(Atlas now) {
        m = now; if (m == null) return;
        Set<String> can = new TreeSet<>(); for (Atlas.One o : m.held) if (!busy(o)) can.add(o.id);
        if (marked.retainAll(can)) sure = false;
        ask = marked.isEmpty() ? new String[0] : s.wrap(question(), 22, Skin.PLAIN, w - 2 * PAD);
        foot = marked.isEmpty() ? 0 : beside() ? 84 : 92 + 30 * ask.length;
    }
    private boolean busy(Atlas.One o) { return o.id.equals(m.here.id) && m.busy(); }
    /** A map with a new version has a second line, for the button */
    private boolean renew(Atlas.One o) { return o.have && o.fresh && !busy(o); }
    /** Height of the first n maps in the list */
    private float rows(int n) { float y = 0; for (int i = 0; i < n; i++) y += renew(m.held[i]) ? ROW + MORE : ROW; return y; }
    private String question() {
        long bytes = 0; boolean near = false; for (Atlas.One o : m.held) if (marked.contains(o.id)) { bytes += o.bytes; near |= o.near && o.have; }
        return !sure ? Words.say("지우면 " + Shelf.mb(bytes) + "가 비워집니다", "Deleting frees up " + Shelf.mb(bytes)) : near ? Words.say("지금 위치의 지도도 지웁니다. 주행 기록은 남습니다", "Includes the map of this area. Your drives stay") : Words.say("되돌릴 수 없습니다. 주행 기록은 남습니다", "This cannot be undone. Your drives stay");
    }
    private String erase() { return sure ? Words.say(marked.size() + "개 지우기", "Delete " + marked.size()) : Words.say("지우기", "Delete"); }
    private static String cancel() { return Words.say("취소", "Cancel"); }
    /** The question fits left of its buttons */
    private boolean beside() { return ask.length == 1 && s.width(ask[0], 22, Skin.PLAIN) + s.width(erase(), 22, Skin.MEDIUM) + s.width(cancel(), 22, Skin.MEDIUM) + 2 * 56 + 12 + 20 <= w - 2 * PAD; }

    /** One storage: its name, what is free, and a bar with our maps (violet) and everything else (gray) */
    static void gauge(Canvas c, Skin s, Atlas.Storage k, float x, float y, float wide) {
        String left = Words.say(Shelf.mb(k.free) + " 남음", Shelf.mb(k.free) + " free"); float size = 20 * Math.min(1, (wide - 14) / (s.width(k.name, 20, Skin.MEDIUM) + s.width(left, 20, Skin.PLAIN)));
        s.text(c, k.name, x, y + 18, size, Skin.MEDIUM, s.title); s.right(c, left, x + wide, y + 18, size, Skin.PLAIN, s.line1);
        float all = Math.max(1, k.total), maps = k.maps == 0 ? 0 : Math.max(6, wide * k.maps / all), rest = Math.max(0, wide * (k.total - k.free - k.maps) / all);
        Path round = new Path(); round.addRoundRect(new RectF(x, y + 32, x + wide, y + 44), 6, 6, Path.Direction.CW); c.save(); c.clipPath(round);
        s.box(c, x, y + 32, wide, 12, 0, s.track); s.box(c, x, y + 32, maps, 12, 0, s.brand); s.box(c, x + maps + (maps > 0 ? 2 : 0), y + 32, rest, 12, 0, s.line2); c.restore();
    }
    /** Both side by side */
    static float gauges(Canvas c, Skin s, Atlas m, float y, float w) { int n = m.storages.length; float one = (w - 2 * PAD - 28 * (n - 1)) / Math.max(1, n); for (int i = 0; i < n; i++) gauge(c, s, m.storages[i], PAD + i * (one + 28), y, one); return one; }
    static String gb(double bytes) { return bytes < 1e9 ? Shelf.mb(bytes) : fixed(bytes / 1e9, 1) + "GB"; }

    @Override int grab(float x, float y) { return y > LIST && y < bottom() && end() > 0 ? SCROLL : TAP; }
    private float bottom() { return h - 8 - foot; }
    private float end() { return m == null ? 0 : Math.max(0, TITLE + rows(m.held.length) + 8 - (bottom() - LIST)); }
    @Override boolean scroll(float d) { float was = at; at = Math.max(0, Math.min(end(), at + d)); return at != was; }

    @Override void stamp(Canvas c, float w, float h) {
        panel(c, w, h, HEAD); s.box(c, 8, LIST, w - 16, h - 8 - LIST, 32, s.raise); s.box(c, 8, LIST, w - 16, 32, 0, s.raise);
    }
    @Override void paint(Canvas c) {
        if (m == null) return;
        plate(c, 0, 0, (int) w, (int) h, ""); long bytes = 0, spare = 0; int into = 0; for (Atlas.One o : m.held) bytes += o.bytes;
        for (int i = 0; i < m.storages.length; i++) if (m.storages[i].name.equals(m.into)) into = i + 1;
        for (int i = 0; i < m.storages.length; i++) if (into == 0 || into == i + 1) spare = Math.max(spare, m.storages[i].spare);
        int n = m.held.length; s.text(c, Words.say("지도 관리", "Manage maps"), 28, 37, 20, Skin.MEDIUM, 0xffffffff);
        s.text(c, n == 0 ? Words.say("저장된 지도 없음", "No maps stored") : Words.say("지도 " + n + "개, " + gb(bytes), n + (n == 1 ? " map, " : " maps, ") + gb(bytes)), 28, 96, 36, Skin.BOLD, 0xffffffff);
        pill(c, "close", Words.say("닫기", "Close"), w - 28, 54, 0x2bffffff, 0xffffffff);
        float y = HEAD + 16, one = gauges(c, s, m, y, w);
        for (int i = 0; i < m.storages.length; i++) { Atlas.Storage k = m.storages[i]; float x = PAD + i * (one + 28); s.text(c, Words.say("지도 ", "Maps ") + Shelf.mb(k.maps), x, y + 66, 18, Skin.PLAIN, s.line2); s.right(c, Words.say("전체 ", "of ") + gb(k.total), x + one, y + 66, 18, Skin.PLAIN, s.line2); }
        if (m.storages.length > 1) into(c, y + 78, into, spare);
        else s.text(c, spare < TINY ? Words.say("지도를 더 넣을 자리가 없습니다", "No room for another map") : Words.say("지도 한 장을 " + Shelf.mb(spare) + "까지 더 넣을 수 있습니다", "Room for one more map of up to " + Shelf.mb(spare)), PAD, y + 115, 20, Skin.PLAIN, s.line1);
        list(c); if (foot > 0) foot(c);
    }
    private static final int TINY = 5000000;                   // no map is smaller, in bytes
    /** Which storage new maps go to, and how large one more map may be there */
    private void into(Canvas c, float y, int on, long spare) {
        choice(c, new String[] { Words.say("자동", "Auto"), m.storages[0].name, m.storages[1].name }, new String[] { "into0", "into1", "into2" }, on, w - PAD, y, 20, w < 560 ? 32 : 44, s.raise, s.title, true);
        s.text(c, w < 560 ? Words.say("새 지도", "New maps") : Words.say("새 지도를 넣을 곳", "New maps go to"), PAD, y + 26, 20, Skin.MEDIUM, s.title);
        s.text(c, spare < TINY ? Words.say("자리 없음", "No room") : Words.say(Shelf.mb(spare) + "까지", "Up to " + Shelf.mb(spare)), PAD, y + 51, 18, Skin.PLAIN, spare < TINY ? s.toneIn[3] : s.line2);
    }
    /** Choices side by side, each as wide as its text and room. on = the one that applies now. Without seen or a key they are only drawn. Returns the left end */
    private float choice(Canvas c, String[] texts, String[] keys, int on, float right, float y, float size, float room, int face, int ink, boolean seen) {
        float x = right; float[] wide = new float[texts.length]; for (int i = 0; i < texts.length; i++) x -= wide[i] = s.width(texts[i], size, Skin.MEDIUM) + room;
        float left = x; s.box(c, left, y, right - left, 60, 22, face);
        for (int i = 0; i < texts.length; i++) {
            if (i == on) s.box(c, x, y, wide[i], 60, 22, s.brand); else if (pressed != null && pressed.equals(keys[i])) s.box(c, x, y, wide[i], 60, 22, s.track);
            s.center(c, texts[i], x + wide[i] / 2, y + 37, size, Skin.MEDIUM, i == on ? 0xffffffff : ink); if (seen && keys[i] != null) spot(keys[i], x, y, wide[i], 60, 0); x += wide[i];
        }
        return left;
    }
    private void list(Canvas c) {
        at = Math.max(0, Math.min(at, end())); float low = bottom(), right = w - PAD; boolean can = !m.busy() && !m.is("checking");
        Path sheet = new Path(); sheet.addRoundRect(new RectF(8, HEAD, w - 8, h - 8), 32, 32, Path.Direction.CW); c.save(); c.clipPath(sheet);
        float y = LIST + 14; String bad = m.problem.equals("delete") ? Words.say("지우지 못한 지도가 있습니다. 다시 해 보세요", "A map could not be deleted. Try again") : m.problem.equals("move") ? Words.say("옮기지 못했습니다. 지도는 원래 자리에 있습니다", "Could not move the map. It is still where it was")
                : m.problem.equals("full") ? Words.say("옮길 자리가 약 " + Shelf.mb(m.lack) + " 모자랍니다", "Too little room to move it, by about " + Shelf.mb(m.lack)) : "";
        s.text(c, !bad.isEmpty() ? bad : m.held.length == 0 ? Words.say("와이파이나 USB로 지도를 넣으면 여기에 나옵니다", "Maps from Wi-Fi or USB appear here") : Words.say("지울 지도 고르기", "Choose to delete"), PAD, y + 20, 20, Skin.MEDIUM, bad.isEmpty() ? s.title : s.toneIn[3]);
        if (bad.isEmpty() && m.held.length > 0 && m.storages.length > 1 && !m.busy()) s.right(c, Words.say("누르면 옮겨집니다", "Press to move"), right, y + 20, 20, Skin.MEDIUM, s.title);
        c.clipRect(0, FIRST, w, low); y = FIRST - at;
        for (Atlas.One o : m.held) {
            if (y > low) break;
            float tall = renew(o) ? ROW + MORE : ROW; if (y + tall > FIRST) row(c, o, y, tall, right, low, can);
            y += tall;
        }
        c.restore();
        if (at > 0) s.box(c, 8, FIRST, w - 16, 1.5f, 0, s.track);
        if (end() > 0) { float room = low - FIRST - 24, all = room + 24 + end(), thumb = Math.max(36, room * (room + 24) / all); s.box(c, w - 18, FIRST + 12 + (room - thumb) * at / end(), 5, thumb, 2.5f, s.track); }
    }
    /** What is being done with the map, and how far it is */
    private String doing() {
        boolean all = m.is("verifying") || m.total > 0 && m.done >= m.total; int part = m.total > 0 ? (int) (100 * m.done / m.total) : 0;
        return all ? Words.say("검사하는 중", "Checking") : (m.is("moving") ? Words.say("옮기는 중 ", "Moving ") : m.is("copying") ? Words.say("복사 중 ", "Copying ") : Words.say("받는 중 ", "Downloading ")) + part + "%";
    }
    /** can = nothing else is being done with the maps */
    private void row(Canvas c, Atlas.One o, float y, float tall, float right, float low, boolean can) {
        boolean busy = busy(o), on = marked.contains(o.id), two = o.have && !busy && m.storages.length > 1; String key = "pick:" + o.id; float x = PAD + 46, cy = y + ROW / 2f;
        if (key.equals(pressed)) s.box(c, 16, y + 2, w - 32, tall - 4, 22, s.track);
        if (on) { s.dot(c, PAD + 15, cy, 15, s.brand); s.icon(c, Skin.CHECK, PAD + 4, cy - 11, 22, 2.6f, 0xffffffff); } else if (!busy) { s.dot(c, PAD + 15, cy, 15, s.line2); s.dot(c, PAD + 15, cy, 13, s.raise); }
        float edge;                                            // where the right part begins: the storages, or one phrase on the state
        if (two) {
            String[] in = new String[m.storages.length], keys = new String[in.length]; int at = -1; boolean room = false;
            for (int i = 0; i < in.length; i++) { in[i] = m.storages[i].name; keys[i] = "mapMove:" + o.id; if (in[i].equals(o.in)) { at = i; keys[i] = null; } else room = m.storages[i].spare >= o.size; }
            edge = choice(c, in, keys, at, right, y + 6, 18, 28, s.face, can && room ? s.title : s.line2, can && shown(y + 6, low));          // without room it can still be pressed: the answer says how much is missing
        } else {
            String t = busy ? doing() : !o.have ? o.part == o.bytes ? Words.say("받다 만 파일", "Unfinished") : Words.say("읽을 수 없음", "Unreadable") : o.fresh ? Words.say("새 버전 있음", "New version") : o.newDate > 0 ? Words.say("최신 버전", "Up to date") : "";
            edge = right - s.width(t, 20, Skin.MEDIUM); s.text(c, t, edge, y + 43, 20, Skin.MEDIUM, !busy && (!o.have || o.fresh) ? s.toneIn[3] : s.ink);
        }
        String near = o.near ? Words.say("지금 위치", "Here") : ""; float tag = near.isEmpty() ? 0 : s.width(near, 17, Skin.MEDIUM) + 20, most = edge - 14 - x, fit = most - (tag > 0 ? tag + 10 : 0), k = Math.min(1, fit / s.width(o.name, 22, Skin.MEDIUM));
        String name = o.name; if (k < 0.75f) { k = 0.75f; while (name.length() > 1 && k * s.width(name + "...", 22, Skin.MEDIUM) > fit) name = name.substring(0, name.length() - 1); name = name.trim() + "..."; }          // smaller letters are hard to read in the car
        float end = s.text(c, name, x, y + 31, 22 * k, Skin.MEDIUM, s.title);
        if (tag > 0) { s.box(c, end + 10, y + 10, tag, 28, 14, s.tone[0]); s.text(c, near, end + 20, y + 30, 17, Skin.MEDIUM, s.toneIn[0]); }
        String more = (o.have ? Shelf.date(o.date) + ", " : "") + Shelf.mb(busy && m.is("moving") ? o.size : o.bytes) + (two ? "" : ", " + o.in); s.text(c, more, x, y + 56, 18 * Math.min(1, most / s.width(more, 18, Skin.PLAIN)), Skin.PLAIN, s.line2);
        if (tall > ROW) { String t = o.part > 0 ? Shelf.resume() : Shelf.update(o.mb); Flow.button(c, this, s, "mapUpdate:" + o.id, t, null, x, y + ROW - 2, s.width(t, 22, Skin.MEDIUM) + 56, s.face, s.title, can && m.wifi && shown(y + ROW - 2, low)); }
        float a = Math.max(y, FIRST), b = Math.min(y + tall, low); if (!busy && b > a) spot(key, 8, a, (two ? edge - 6 : w - 8) - 8, b - a, 0);
    }
    /** A button at y in the list is in sight. Scrolled out it cannot be pressed */
    private static boolean shown(float y, float low) { return y > FIRST - 20 && y + 60 < low + 20; }
    private void foot(Canvas c) {
        float y = bottom(), x; s.box(c, 8, y, w - 16, foot, 32, s.face); s.box(c, 8, y, w - 16, 32, 0, s.face); s.box(c, 8, y, w - 16, 1.5f, 0, s.track);
        x = pill(c, "erase", erase(), w - PAD + 10, h - 80, s.stop, 0xffffffff); pill(c, "keep", cancel(), x - 12, h - 80, s.raise, s.title);
        if (beside()) s.text(c, ask[0], PAD, h - 42, 22, Skin.PLAIN, s.title); else for (int i = 0; i < ask.length; i++) s.text(c, ask[i], PAD, y + 36 + 30 * i, 22, Skin.PLAIN, s.title);
    }
}
