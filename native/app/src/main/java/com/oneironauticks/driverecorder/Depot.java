package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

/** Managing the maps, in the place of Shelf. First the list: how full the two storages are, which one new maps go to, the way to more maps (Order), the maps waiting to be downloaded and every map that is here. Pressing a map opens its page, with what can be done with it: update, move to the other storage, delete, or not download it. MapUpdate does the work */
final class Depot extends Hud {
    private static final int HEAD = 126, PAD = 30, ROW = 72, LIST = 292, TITLE = 76, FIRST = LIST + TITLE;        // the text and the button above the maps stay in place while they are scrolled
    private static final int INFO = 222, ACTS = 312;           // on the page of one map: where the text begins, and the first button
    boolean open;
    /** id of the map whose page is open, null for the list / asking before deleting it */
    String one; boolean sure;
    private Atlas m; private float at;                         // how far the list is scrolled
    Depot(Skin s, Live v) { super(s, v); }

    void show() { open = true; at = 0; }
    void shut() { open = false; list(); }
    void list() { one = null; sure = false; }
    void pick(String id) { one = id; sure = false; }
    /** New state: the page closes when its map is gone, and a map being worked on is not deleted */
    void lay(Atlas now) { m = now; if (m == null || one == null) return; Atlas.One o = picked(); if (o == null) list(); else if (busy(o)) sure = false; }
    private Atlas.One picked() { if (one != null) for (Atlas.One o : m.held) if (o.id.equals(one)) return o; return null; }
    private boolean busy(Atlas.One o) { return o.id.equals(m.here.id) && m.busy(); }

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

    @Override int grab(float x, float y) { return one == null && y > LIST && y < bottom() && end() > 0 ? SCROLL : TAP; }
    private float bottom() { return h - 8; }
    private float end() { return m == null ? 0 : Math.max(0, TITLE + ROW * m.held.length + 8 - (bottom() - LIST)); }
    @Override boolean scroll(float d) { float was = at; at = Math.max(0, Math.min(end(), at + d)); return at != was; }

    @Override void stamp(Canvas c, float w, float h) {
        float top = one == null ? LIST : INFO; panel(c, w, h, HEAD); s.box(c, 8, top, w - 16, h - 8 - top, 32, s.raise); s.box(c, 8, top, w - 16, 32, 0, s.raise);
    }
    @Override void paint(Canvas c) {
        if (m == null) return;
        Atlas.One o = picked(); plate(c, 0, 0, (int) w, (int) h, one == null ? "" : "one"); s.text(c, Shelf.manage(), 28, 37, 20, Skin.MEDIUM, 0xffffffff);
        if (o == null) all(c); else page(c, o);
    }
    private void all(Canvas c) {
        long bytes = 0, spare = m.most(); int into = 0, n = m.stored(); for (Atlas.One o : m.held) bytes += o.bytes;
        for (int i = 0; i < m.storages.length; i++) if (m.storages[i].name.equals(m.into)) into = i + 1;
        float edge = pill(c, "close", Words.say("닫기", "Close"), w - 28, 54, 0x2bffffff, 0xffffffff); if (m.waiting() > 0) edge = m.going ? pill(c, "mapPause", Words.say("멈추기", "Pause"), edge - 12, 54, 0x2bffffff, 0xffffffff) : pill(c, "mapQueue", Words.say("이어서 받기", "Resume"), edge - 12, 54, 0xffffffff, 0xff5040cc);
        String t = n == 0 ? Words.say("저장된 지도 없음", "No maps stored") : Words.say("지도 " + n + "개, " + gb(bytes), n + (n == 1 ? " map, " : " maps, ") + gb(bytes)); s.text(c, t, 28, 96, 36 * Math.min(1, (edge - 44) / s.width(t, 36, Skin.BOLD)), Skin.BOLD, 0xffffffff); room(c);
        if (m.storages.length > 1) into(c, HEAD + 94, into, spare);
        else s.text(c, spare < TINY ? Words.say("지도를 더 넣을 공간이 없습니다", "No room for another map") : Words.say("최대 " + Shelf.mb(spare) + "인 지도를 한 장 더 넣을 수 있습니다", "Room for one more map, up to " + Shelf.mb(spare)), PAD, HEAD + 131, 20, Skin.PLAIN, s.line1);
        rows(c);
    }
    /** How full the storages are */
    private void room(Canvas c) {
        float y = HEAD + 16, one = gauges(c, s, m, y, w);
        for (int i = 0; i < m.storages.length; i++) { Atlas.Storage k = m.storages[i]; float x = PAD + i * (one + 28); s.text(c, Words.say("지도 ", "Maps ") + Shelf.mb(k.maps), x, y + 66, 18, Skin.PLAIN, s.line2); s.right(c, Words.say("전체 ", "of ") + gb(k.total), x + one, y + 66, 18, Skin.PLAIN, s.line2); }
    }
    private static final int TINY = 5000000;                   // no map is smaller, in bytes
    /** Which storage new maps go to, and how large one more map may be there */
    private void into(Canvas c, float y, int on, long spare) {
        choice(c, new String[] { Words.say("자동", "Auto"), m.storages[0].name, m.storages[1].name }, new String[] { "into0", "into1", "into2" }, on, w - PAD, y, w < 560 ? 32 : 44);
        s.text(c, w < 560 ? Words.say("새 지도", "New maps") : Words.say("새 지도를 넣을 곳", "New maps go to"), PAD, y + 26, 20, Skin.MEDIUM, s.title);
        s.text(c, spare < TINY ? Words.say("공간 없음", "No room") : Words.say("최대 " + Shelf.mb(spare), "Up to " + Shelf.mb(spare)), PAD, y + 51, 18, Skin.PLAIN, spare < TINY ? s.toneIn[3] : s.line2);
    }
    /** Choices side by side, each as wide as its text and room. on = the one that applies now */
    private void choice(Canvas c, String[] texts, String[] keys, int on, float right, float y, float room) {
        float x = right; float[] wide = new float[texts.length]; for (int i = 0; i < texts.length; i++) x -= wide[i] = s.width(texts[i], 20, Skin.MEDIUM) + room;
        s.box(c, x, y, right - x, 60, 22, s.raise);
        for (int i = 0; i < texts.length; i++) {
            if (i == on) s.box(c, x, y, wide[i], 60, 22, s.brand); else if (keys[i].equals(pressed)) s.box(c, x, y, wide[i], 60, 22, s.track);
            s.center(c, texts[i], x + wide[i] / 2, y + 37, 20, Skin.MEDIUM, i == on ? 0xffffffff : s.title); spot(keys[i], x, y, wide[i], 60, 0); x += wide[i];
        }
    }
    private void rows(Canvas c) {
        at = Math.max(0, Math.min(at, end())); float low = bottom();
        Path sheet = new Path(); sheet.addRoundRect(new RectF(8, HEAD, w - 8, h - 8), 32, 32, Path.Direction.CW); c.save(); c.clipPath(sheet);
        float y; String bad = trouble(), more = Order.title(); float button = s.width(more, 22, Skin.MEDIUM) + 94, x = w - PAD + 8 - button; Flow.button(c, this, s, "order", more, Skin.PLUS, x, LIST + 8, button, s.face, s.ink, true);
        String t = !bad.isEmpty() ? bad : m.waiting() > 0 ? coming() : m.held.length == 0 ? Words.say("와이파이로 받거나 USB로 넣은 지도가 여기에 나옵니다", "Maps you download or copy from USB appear here") : m.storages.length > 1 ? Words.say("업데이트하거나 옮기거나 지울 지도를 누르세요", "Press a map to update, move or delete it") : Words.say("업데이트하거나 지울 지도를 누르세요", "Press a map to update or delete it"); float one = (x - 14 - PAD) / s.width(t, 19, Skin.MEDIUM); String[] l = one > .92f ? new String[] { t } : s.wrap(t, 19, Skin.MEDIUM, x - 14 - PAD);         // a little smaller rather than one word alone on a second line
        for (int i = 0; i < l.length; i++) s.text(c, l[i], PAD, LIST + 45 - 12.5f * (l.length - 1) + 25 * i, 19 * Math.min(1, l.length == 1 ? one : 3f / Math.max(3, l.length)), Skin.MEDIUM, bad.isEmpty() ? s.title : s.toneIn[3]);
        c.clipRect(0, FIRST, w, low); y = FIRST - at;
        for (Atlas.One o : m.held) { if (y > low) break; if (y + ROW > FIRST) row(c, o, y, low); y += ROW; }
        c.restore();
        if (at > 0) s.box(c, 8, FIRST, w - 16, 1.5f, 0, s.track);
        thumb(c, FIRST + 12, low, at, end());
    }
    /** How the maps that wait will come */
    private String coming() {
        int n = m.waiting(); long left = 0; for (Atlas.One o : m.held) if (o.next > 0) left += Math.max(0, o.mb * 1000000L - o.part);
        return m.is("waiting") ? Shelf.waiting() : m.going ? Words.say("지도 " + n + "개를 차례로 받습니다", n == 1 ? "Downloading 1 map" : "Downloading " + n + " maps, one after another")
                : m.metered ? Shelf.metered(Shelf.mb(left)) : Words.say("받을 지도가 " + n + "개 남았습니다", n + (n == 1 ? " map" : " maps") + " left to download");
    }
    /** What went wrong with the last move, deletion or download from the queue */
    private String trouble() {
        Atlas.One o = m.held(m.here.id); if (o != null && o.next > 0 && m.is("failed")) return failed();
        return m.problem.equals("delete") ? Words.say("지도를 지우지 못했습니다. 다시 시도하세요", "Could not delete the map. Try again") : m.problem.equals("move") ? Words.say("옮기지 못했습니다. 지도는 그대로 있습니다", "Could not move the map. It stayed where it was")
                : m.problem.equals("full") ? Words.say("옮길 공간이 약 " + Shelf.mb(m.lack) + " 부족합니다", "Not enough room to move (about " + Shelf.mb(m.lack) + " short)") : "";
    }
    private String failed() { return m.problem.equals("space") ? Words.say("받을 공간이 약 " + Shelf.mb(m.lack) + " 부족합니다", "Not enough room to download (about " + Shelf.mb(m.lack) + " short)") : m.problem.equals("network") ? Words.say("지도를 받지 못했습니다. 다시 시도하세요", "The download failed. Try again") : m.problem.equals("usb") ? Shelf.usbFailed() : ""; }
    /** What is being done with the map, and how far it is */
    private String doing() {
        boolean all = m.is("verifying") || m.total > 0 && m.done >= m.total; int part = m.total > 0 ? (int) (100 * m.done / m.total) : 0;
        return all ? Words.say("검사 중", "Checking") : (m.is("moving") ? Words.say("옮기는 중 ", "Moving ") : m.is("copying") ? Words.say("복사 중 ", "Copying ") : Words.say("받는 중 ", "Downloading ")) + part + "%";
    }
    /** What to know about a map before opening it: work going on, a broken file, a new version */
    private String state(Atlas.One o) { return busy(o) ? doing() : o.next > 0 ? queued() : !o.have ? broken(o) : o.fresh ? Words.say("새 버전", "New version") : ""; }
    private String queued() { return m.going ? Words.say("받을 예정", "In the queue") : Words.say("멈춤", "Paused"); }
    /** About how large a map is that is not here yet */
    private static String about(Atlas.One o) { return Words.say("약 " + o.mb + "MB", "about " + o.mb + "MB"); }
    private static String broken(Atlas.One o) { return o.part == o.bytes ? Words.say("받다 만 지도", "Unfinished") : Words.say("읽을 수 없음", "Unreadable"); }
    private void row(Canvas c, Atlas.One o, float y, float low) {
        String key = "open:" + o.id, t = state(o), more = o.bytes == 0 ? about(o) : (o.have ? Shelf.date(o.date) + ", " : "") + Shelf.mb(busy(o) && m.is("moving") ? o.size : o.bytes) + ", " + o.in; float right = w - PAD - 22, edge = right - 8 - s.width(t, 20, Skin.MEDIUM), most = edge - 14 - PAD;
        if (key.equals(pressed)) s.box(c, 16, y + 2, w - 32, ROW - 4, 22, s.track);
        s.text(c, t, edge, y + 43, 20, Skin.MEDIUM, busy(o) ? s.ink : o.next > 0 && m.going ? s.line1 : s.toneIn[3]); s.icon(c, Skin.NEXT, right - 2, y + 25, 22, 2.2f, s.line2);
        float end = fit(c, o.name, PAD, y + 31, most - (o.near ? near(c, 0, 0, false) + 10 : 0), s.title); if (o.near) near(c, end + 10, y + 10, true);
        s.text(c, more, PAD, y + 56, 18 * Math.min(1, most / s.width(more, 18, Skin.PLAIN)), Skin.PLAIN, s.line2);
        float a = Math.max(y, FIRST), b = Math.min(y + ROW, low); if (b > a) spot(key, 8, a, w - 16, b - a, 0);
    }

    // ---- the page of one map ----
    private void page(Canvas c, Atlas.One o) {
        float edge = pill(c, "up", Words.say("뒤로", "Back"), w - 28, 54, 0x2bffffff, 0xffffffff), low = h - 78; s.text(c, o.name, 28, 96, 36 * Math.min(1, (edge - 44) / s.width(o.name, 36, Skin.BOLD)), Skin.BOLD, 0xffffffff); room(c);
        if (sure) { ask(c, o, low); return; }
        boolean busy = busy(o), can = !m.busy() && !m.is("checking"); String bad = wrong(o), other = m.busy() ? Words.say("다른 지도 작업 중", "Busy with another map") : "";
        boolean wait = o.next > 0 && !o.have; s.text(c, wait ? about(o) : (o.have ? Shelf.date(o.date) + ", " : "") + Shelf.mb(busy && m.is("moving") ? o.size : o.bytes), PAD, INFO + 38, 22, Skin.MEDIUM, s.title); if (o.near) near(c, w - PAD - near(c, 0, 0, false), INFO + 18, true);
        String t = !bad.isEmpty() ? bad : wait && busy ? Shelf.mb(m.done) + " / " + (m.total > 0 ? Shelf.mb(m.total) : o.mb + "MB") : wait ? m.going ? Words.say("차례가 되면 받습니다", "Downloads when its turn comes") : Words.say("목록에서 이어서 받을 수 있습니다", "Can be resumed from the list") : Words.say(o.in + "에 저장됨", "Stored on " + o.in) + (o.have && !o.fresh && o.newDate > 0 ? Words.say(", 최신 버전", ", up to date") : ""); s.text(c, t, PAD, INFO + 68, 20 * Math.min(1, (w - 2 * PAD) / s.width(t, 20, Skin.PLAIN)), Skin.PLAIN, bad.isEmpty() ? s.line1 : s.toneIn[3]);
        if (busy) {
            float wide = w - 2 * PAD, part = m.is("verifying") ? 1 : m.total > 0 ? Math.min(1, (float) m.done / m.total) : 0; s.text(c, doing(), PAD, ACTS + 62, 30, Skin.BOLD, s.ink);
            s.box(c, PAD, ACTS + 84, wide, 12, 6, s.track); s.box(c, PAD, ACTS + 84, Math.max(12, wide * part), 12, 6, s.brand);
            if (wait && m.is("downloading")) act(c, "mapDrop:" + o.id, drop(), null, true, "", low, s.face, s.title); return;
        }
        if (wait) { act(c, "mapDrop:" + o.id, drop(), null, true, "", low, s.face, s.title); return; }
        float y = ACTS;
        if (o.have && o.fresh) { act(c, "mapUpdate:" + o.id, o.part > 0 ? Shelf.resume() : Shelf.update(o.mb), Skin.REFRESH, can && m.wifi, !can ? other : Words.say("와이파이 필요", "Needs Wi-Fi"), y, s.brand, 0xffffffff); y += 72; }
        if (o.have) for (Atlas.Storage k : m.storages) if (!k.name.equals(o.in)) {
            act(c, "mapMove:" + o.id, Words.say(k.name + "로 옮기기", "Move to " + k.name), Skin.SWAP, can && k.spare >= o.size, !can ? other : Words.say("공간 " + Shelf.mb(Math.max(1e6, o.size - k.spare)) + " 부족", Shelf.mb(Math.max(1e6, o.size - k.spare)) + " short"), y, s.face, s.title); y += 72;
            if (can && k.spare < o.size && k.free >= o.size) s.text(c, Words.say("차가 쓸 공간은 남겨 둡니다", "The app keeps some space free for the car"), PAD, y + 14, 18, Skin.PLAIN, s.line2);          // otherwise the free space above looks like enough
        }
        act(c, "erase", Words.say("지우기", "Delete"), Skin.TRASH, true, "", low, s.face, s.rec);
    }
    private static String drop() { return Words.say("받지 않기", "Do not download"); }
    /** What to say on this page about the last attempt */
    private String wrong(Atlas.One o) {
        if (!o.have && o.next == 0) return broken(o); if (!o.id.equals(m.here.id) && (!m.problem.equals("full") || o.next > 0)) return "";
        String t = failed(); return t.isEmpty() ? trouble() : t;
    }
    /** One thing to do with the map, as wide as the page. If it cannot be done now, why stands beside it */
    private void act(Canvas c, String key, String text, String icon, boolean can, String why, float y, int face, int ink) {
        float x = PAD - 10, wide = w - 2 * x; Flow.button(c, this, s, key, text, icon, x, y, wide, face, ink, can); if (can || why.isEmpty()) return;
        float room = wide - 66 - s.width(text, 22, Skin.MEDIUM) - 40; s.right(c, why, x + wide - 24, y + 37, 18 * Math.min(1, room / s.width(why, 18, Skin.MEDIUM)), Skin.MEDIUM, face == s.brand ? 0xffffffff : s.toneIn[3]);
    }
    private void ask(Canvas c, Atlas.One o, float low) {
        String t = (o.near && o.have ? Words.say("지금 있는 지역의 지도입니다. ", "This map covers where you are now. ") : "") + Words.say("지우면 " + Shelf.mb(o.bytes) + "가 비워지고, 되돌릴 수 없습니다. 주행 기록은 남습니다.", "Deleting it frees up " + Shelf.mb(o.bytes) + " and cannot be undone. Your drives are kept."); float y = INFO + 84;
        s.text(c, Words.say("이 지도를 지울까요?", "Delete this map?"), PAD, INFO + 44, 26, Skin.BOLD, s.title); for (String l : s.wrap(t, 22, Skin.PLAIN, w - 2 * PAD)) { s.text(c, l, PAD, y, 22, Skin.PLAIN, s.line1); y += 32; }
        act(c, "keep", Words.say("취소", "Cancel"), null, true, "", low - 72, s.face, s.title); act(c, "erase", Words.say("지우기", "Delete"), Skin.TRASH, true, "", low, s.stop, 0xffffffff);
    }
}
