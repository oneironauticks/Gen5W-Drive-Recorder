package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

/** Managing the maps, in the place of Shelf. First the list: how full the two storages are, which one new maps go to, the way to more maps (Order, and Stick while a USB drive with maps is plugged in), the maps still to come and every map that is here. Pressing a map opens its page, with what can be done with it: update, move to the other storage, delete, or not download it. MapUpdate does the work */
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

    /** One storage, drawn the way a disk manager does: our maps (violet), everything else (gray), maps that still come (light violet), room for more, and at the right end what is kept free for the car (striped). What does not fit runs into that end, in orange. Returns where everything else, the maps that come and the striped end begin */
    static float[] disk(Canvas c, Skin s, Atlas.Plan p, float x, float y, float wide, float tall) {
        float k = wide / Math.max(1, p.in.total), right = x + wide, end = right - Math.min(p.kept, p.in.free) * k, maps = p.maps >= 500000 ? Math.min(wide, Math.max(6, p.maps * k)) : 0, a = x + (maps > 0 ? maps + 2 : 0), b = Math.min(end, Math.max(a, x + (p.maps + p.other) * k)), from = b > x ? b + 2 : x;
        float come = p.miss > 0 ? end : p.come > 0 ? Math.max(from + 4, end - p.left * k) : from, over = p.miss > 0 ? Math.min(right, end + Math.max(6, p.miss * k)) : end;
        s.box(c, x, y, wide, tall, tall / 2, s.track); part(c, s, x, x + maps, x, y, wide, tall, s.brand); part(c, s, a, b, x, y, wide, tall, s.rest); part(c, s, from, come, x, y, wide, tall, s.light);
        Path round = new Path(); round.addRoundRect(new RectF(x, y, right, y + tall), tall / 2, tall / 2, Path.Direction.CW); c.save(); c.clipPath(round); s.stripes(c, over, y, right - over, tall, s.line2); c.restore();
        part(c, s, end, over, x, y, wide, tall, s.toneIn[3]); return new float[] { a, from, end };
    }
    /** A part of that bar. At its ends it is as round as the bar */
    private static void part(Canvas c, Skin s, float a, float b, float x, float y, float wide, float tall, int color) { s.piece(c, a, y, b - a, tall, a <= x ? tall / 2 : 0, b >= x + wide - .5f ? tall / 2 : 0, color); }
    /** The storages side by side, each in short: its name, the room there is for maps or what is missing, and the bar. Their texts are of one size, whatever the numbers are. Returns how wide one is */
    static float gauges(Canvas c, Skin s, Atlas.Plan[] l, float y, float w) {
        int n = l.length; float one = (w - 2 * PAD - 28 * (n - 1)) / Math.max(1, n), size = 20;
        for (Atlas.Plan p : l) for (String t : new String[] { left(p), Words.say("888MB 사용 가능", "888MB short") }) size = Math.min(size, 20 * (one - 14) / (s.width(p.in.name, 20, Skin.MEDIUM) + s.width(t, 20, Skin.MEDIUM)));
        for (int i = 0; i < n; i++) {
            Atlas.Plan p = l[i]; float x = PAD + i * (one + 28); boolean no = p.miss > 0;
            s.text(c, p.in.name, x, y + 18, size, Skin.MEDIUM, s.title); s.right(c, left(p), x + one, y + 18, size, no ? Skin.MEDIUM : Skin.PLAIN, no || p.left < TINY ? s.toneIn[3] : s.line1); disk(c, s, p, x, y + 30, one, 14);
        }
        return one;
    }
    private static String left(Atlas.Plan p) { boolean no = p.miss > 0; String t = Shelf.mb(no ? Math.max(1e6, p.miss) : p.left); return no ? Words.say(t + " 부족", t + " short") : Words.say(t + " 사용 가능", t + " free"); }
    /** What our maps take, with those that still come */
    private static String maps(Atlas.Plan p) { return Words.say("지도 ", "Maps ") + Shelf.mb(p.maps + (p.miss > 0 ? 0 : p.come)); }
    static String kept(Atlas.Plan p) { return Words.say("예약 ", "Reserved ") + Shelf.mb(p.kept); }
    static String gb(double bytes) { return bytes < 1e9 ? Shelf.mb(bytes) : fixed(bytes / 1e9, 1) + "GB"; }

    @Override int grab(float x, float y) { return one == null && y > LIST && y < bottom() && end() > 0 ? SCROLL : TAP; }
    private float bottom() { return h - 8; }
    private float end() { return m == null ? 0 : Math.max(0, TITLE + ROW * (m.held.length + (usb() ? 1 : 0)) + 8 - (bottom() - LIST)); }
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
        float edge = pill(c, "close", Words.say("닫기", "Close"), w - 28, 54, 0x2bffffff, 0xffffffff); if (m.copying() > 0 || m.waiting() > 0) edge = m.copying() > 0 || m.going ? pill(c, "mapPause", Words.say("멈추기", m.copying() > 0 ? "Stop" : "Pause"), edge - 12, 54, 0x2bffffff, 0xffffffff) : pill(c, "mapQueue", Words.say("이어서 받기", "Resume"), edge - 12, 54, 0xffffffff, 0xff5040cc);
        String t = n == 0 ? Words.say("저장된 지도 없음", "No maps stored") : Words.say("지도 " + n + "개, " + gb(bytes), n + (n == 1 ? " map, " : " maps, ") + gb(bytes)); s.text(c, t, 28, 96, 36 * Math.min(1, (edge - 44) / s.width(t, 36, Skin.BOLD)), Skin.BOLD, 0xffffffff); room(c);
        if (m.storages.length > 1) into(c, HEAD + 94, into);
        else s.text(c, spare < TINY ? Words.say("지도를 더 넣을 공간이 없습니다", "No room for another map") : Words.say("최대 " + Shelf.mb(spare) + "인 지도를 한 장 더 넣을 수 있습니다", "Room for one more map, up to " + Shelf.mb(spare)), PAD, HEAD + 131, 20, Skin.PLAIN, s.line1);
        rows(c);
    }
    /** How full the storages are, and below each bar what our maps take and what is kept free. Where it is narrow only the latter */
    private void room(Canvas c) {
        Atlas.Plan[] l = m.plan(); float y = HEAD + 16, one = gauges(c, s, l, y, w), fits = 1;
        for (Atlas.Plan p : l) fits = Math.min(fits, (one - 46) / (s.width(maps(p), 18, Skin.PLAIN) + s.width(kept(p), 18, Skin.PLAIN)));
        boolean both = fits >= .86f; float size = both ? 18 * fits : 18;
        for (int i = 0; i < l.length; i++) {
            float x = PAD + i * (one + 28), at = x + one - s.width(kept(l[i]), size, Skin.PLAIN), top = y + 54.5f;
            s.text(c, kept(l[i]), at, y + 67, size, Skin.PLAIN, s.line2); s.box(c, at - 18, top, 12, 12, 0, s.track); s.stripes(c, at - 18, top, 12, 12, s.line2);
            if (both) { s.box(c, x, top, 12, 12, 3, s.brand); s.text(c, maps(l[i]), x + 18, y + 67, size, Skin.PLAIN, s.line2); }
        }
    }
    private static final int TINY = 5000000;                   // no map is smaller, in bytes
    /** Which storage new maps go to */
    private void into(Canvas c, float y, int on) {
        choice(c, new String[] { Words.say("자동", "Auto"), m.storages[0].name, m.storages[1].name }, new String[] { "into0", "into1", "into2" }, on, w - PAD, y, w < 560 ? 32 : 44);
        s.text(c, w < 560 ? Words.say("새 지도", "New maps") : Words.say("새 지도를 넣을 곳", "New maps go to"), PAD, y + 37, 20, Skin.MEDIUM, s.title);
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
        float y; String bad = trouble(), more = Order.more(); float button = s.width(more, 22, Skin.MEDIUM) + 94, x = w - PAD + 8 - button; Flow.button(c, this, s, "order", more, Skin.PLUS, x, LIST + 8, button, s.face, s.ink, true);
        String t = !bad.isEmpty() ? bad : m.copying() > 0 ? copying(m.copying()) : m.brought > 0 ? brought(m.brought) : m.waiting() > 0 ? coming() : m.held.length == 0 ? Words.say("와이파이로 받거나 USB로 넣은 지도가 여기에 나옵니다", "Maps you download or copy from USB appear here") : m.storages.length > 1 ? Words.say("업데이트하거나 옮기거나 지울 지도를 누르세요", "Press a map to update, move or delete it") : Words.say("업데이트하거나 지울 지도를 누르세요", "Press a map to update or delete it"); float one = (x - 14 - PAD) / s.width(t, 19, Skin.MEDIUM); String[] l = one > .92f ? new String[] { t } : s.wrap(t, 19, Skin.MEDIUM, x - 14 - PAD);         // a little smaller rather than one word alone on a second line
        for (int i = 0; i < l.length; i++) s.text(c, l[i], PAD, LIST + 45 - 12.5f * (l.length - 1) + 25 * i, 19 * Math.min(1, l.length == 1 ? one : 3f / Math.max(3, l.length)), Skin.MEDIUM, bad.isEmpty() ? s.title : s.toneIn[3]);
        c.clipRect(0, FIRST, w, low); y = FIRST - at; if (usb()) { if (y + ROW > FIRST) stick(c, y, low); y += ROW; }
        for (Atlas.One o : m.held) { if (y > low) break; if (y + ROW > FIRST) row(c, o, y, low); y += ROW; }
        c.restore();
        if (at > 0) s.box(c, 8, FIRST, w - 16, 1.5f, 0, s.track);
        thumb(c, FIRST + 12, low, at, end());
    }
    /** Whether the way to the maps on the USB drive is there. While everything new on it is being copied, and just after that, it would only take up room */
    private boolean usb() { return m.stick.length > 0 && (m.fresh() > 0 || m.copying() == 0 && m.brought == 0); }
    /** That way, the first row */
    private void stick(Canvas c, float y, float low) {
        s.box(c, 16, y + 4, w - 32, ROW - 8, 22, "stick".equals(pressed) ? s.track : s.tone[0]); s.icon(c, Skin.USB, PAD, y + 22, 28, 1.8f, s.toneIn[0]); s.icon(c, Skin.NEXT, w - PAD - 24, y + 25, 22, 2.2f, s.toneIn[0]);
        s.text(c, Shelf.usb(), PAD + 44, y + 31, 22, Skin.MEDIUM, s.title); s.text(c, Stick.news(m), PAD + 44, y + 56, 18, Skin.PLAIN, s.line1);
        float a = Math.max(y, FIRST), b = Math.min(y + ROW, low); if (b > a) spot("stick", 8, a, w - 16, b - a, 0);
    }
    private static String copying(int n) { return Words.say("지도 " + n + "개를 가져오는 중입니다. USB를 뽑지 마세요", "Copying " + n + (n == 1 ? " map" : " maps") + ". Keep the drive plugged in"); }
    private static String brought(int n) { return Words.say("지도 " + n + "개를 가져왔습니다. USB를 뽑아도 됩니다", n + (n == 1 ? " map" : " maps") + " copied. You can remove the USB drive"); }
    /** How the maps that wait will come */
    private String coming() {
        int n = m.waiting(); long left = 0; for (Atlas.One o : m.held) if (o.next > 0) left += Math.max(0, o.mb * 1000000L - o.part);
        return m.is("waiting") ? Shelf.waiting() : m.going ? Words.say("지도 " + n + "개를 차례로 받습니다", n == 1 ? "Downloading 1 map" : "Downloading " + n + " maps, one after another")
                : m.metered ? Shelf.metered(Shelf.mb(left)) : Words.say("받을 지도가 " + n + "개 남았습니다", n + (n == 1 ? " map" : " maps") + " left to download");
    }
    /** What went wrong with the last copying, move, deletion or download from the queue */
    private String trouble() {
        if (!m.slip.isEmpty()) return m.slip.equals("space") ? Words.say("공간이 약 " + Shelf.mb(m.lack) + " 부족해 가져오지 못했습니다", "Not copied: about " + Shelf.mb(m.lack) + " short of room") : Shelf.usbFailed();
        Atlas.One o = m.held(m.here.id); if (o != null && o.next > 0 && m.is("failed")) return failed();
        return m.problem.equals("delete") ? Words.say("지도를 지우지 못했습니다. 다시 시도하세요", "Could not delete the map. Try again") : m.problem.equals("move") ? Words.say("옮기지 못했습니다. 지도는 그대로 있습니다", "Could not move the map. It stayed where it was")
                : m.problem.equals("full") ? Words.say("옮길 공간이 약 " + Shelf.mb(m.lack) + " 부족합니다", "Not enough room to move (about " + Shelf.mb(m.lack) + " short)") : "";
    }
    private String failed() { return m.problem.equals("space") ? Words.say("받을 공간이 약 " + Shelf.mb(m.lack) + " 부족합니다", "Not enough room to download (about " + Shelf.mb(m.lack) + " short)") : m.problem.equals("network") ? Words.say("지도를 받지 못했습니다. 다시 시도하세요", "The download failed. Try again") : m.problem.equals("usb") ? Shelf.usbFailed() : ""; }
    /** What is being done with the map, and how far it is */
    private String doing() {
        boolean all = m.is("verifying") || m.total > 0 && m.done >= m.total; int part = m.total > 0 ? (int) (100 * m.done / m.total) : 0;
        return all ? Words.say("검사 중", "Checking") : (m.is("moving") ? Words.say("옮기는 중 ", "Moving ") : m.is("copying") ? Words.say("가져오는 중 ", "Copying ") : Words.say("받는 중 ", "Downloading ")) + part + "%";
    }
    /** What to know about a map before opening it: work going on, a broken file, a new version */
    private String state(Atlas.One o) { return busy(o) ? doing() : o.copy > 0 ? Stick.queued() : o.next > 0 ? queued() : !o.have ? broken(o) : o.fresh ? Words.say("새 버전", "New version") : ""; }
    private String queued() { return m.going ? Picker.queued() : Words.say("멈춤", "Paused"); }
    /** About how large a map is that is not here yet */
    private static String about(Atlas.One o) { return Words.say("약 " + o.mb + "MB", "about " + o.mb + "MB"); }
    /** A whole map is here while its copy, or a new version from USB, is being written somewhere else. The unfinished file does not count as its size */
    private boolean here(Atlas.One o) { return o.have && m.is("moving", "copying"); }
    private static String broken(Atlas.One o) { return o.part == o.bytes ? Words.say("받다 만 지도", "Unfinished") : Words.say("읽을 수 없음", "Unreadable"); }
    private void row(Canvas c, Atlas.One o, float y, float low) {
        String key = "open:" + o.id, t = state(o), more = o.bytes == 0 ? about(o) : (o.have ? Shelf.date(o.date) + ", " : "") + Shelf.mb(busy(o) && here(o) ? o.size : o.bytes) + ", " + o.in; float right = w - PAD - 22, edge = right - 8 - s.width(t, 20, Skin.MEDIUM), most = edge - 14 - PAD;
        boolean opens = o.have || o.copy == 0;                 // a map that is only coming from USB has no page: there is nothing to do with it yet
        if (key.equals(pressed)) s.box(c, 16, y + 2, w - 32, ROW - 4, 22, s.track);
        s.text(c, t, edge, y + 43, 20, Skin.MEDIUM, busy(o) ? s.ink : o.copy > 0 || o.next > 0 && m.going ? s.line1 : s.toneIn[3]); if (opens) s.icon(c, Skin.NEXT, right - 2, y + 25, 22, 2.2f, s.line2);
        float end = fit(c, o.name, PAD, y + 31, most - (o.near ? near(c, 0, 0, false) + 10 : 0), s.title); if (o.near) near(c, end + 10, y + 10, true);
        s.text(c, more, PAD, y + 56, 18 * Math.min(1, most / s.width(more, 18, Skin.PLAIN)), Skin.PLAIN, s.line2);
        float a = Math.max(y, FIRST), b = Math.min(y + ROW, low); if (opens && b > a) spot(key, 8, a, w - 16, b - a, 0);
    }

    // ---- the page of one map ----
    private void page(Canvas c, Atlas.One o) {
        float edge = pill(c, "up", Words.say("뒤로", "Back"), w - 28, 54, 0x2bffffff, 0xffffffff), low = h - 78; s.text(c, o.name, 28, 96, 36 * Math.min(1, (edge - 44) / s.width(o.name, 36, Skin.BOLD)), Skin.BOLD, 0xffffffff); room(c);
        if (sure) { ask(c, o, low); return; }
        boolean busy = busy(o), can = !m.busy() && !m.is("checking"); String bad = wrong(o), other = m.busy() ? Words.say("다른 지도 작업 중", "Busy with another map") : "";
        boolean wait = o.next > 0 && !o.have; s.text(c, wait ? about(o) : (o.have ? Shelf.date(o.date) + ", " : "") + Shelf.mb(busy && here(o) ? o.size : o.bytes), PAD, INFO + 38, 22, Skin.MEDIUM, s.title); if (o.near) near(c, w - PAD - near(c, 0, 0, false), INFO + 18, true);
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
            if (can && k.spare < o.size) why(c, new Atlas.Plan(k).add(o.size), o.size, y + 2, low);
        }
        act(c, "erase", Words.say("지우기", "Delete"), Skin.TRASH, true, "", low, s.face, s.rec);
    }
    /** Why a map does not fit: the storage with the map in it, below the bar what is what, and if there is room above low what the striped end is for */
    private void why(Canvas c, Atlas.Plan p, long size, float y, float low) {
        float wide = w - 2 * PAD, right = w - PAD; float[] at = disk(c, s, p, PAD, y, wide, 20);
        String it = Words.say("이 지도 ", "This map ") + Shelf.mb(size), kept = kept(p), maps = Words.say("지도 ", "Maps ") + Shelf.mb(p.maps), rest = Words.say("기타 ", "Other ") + Shelf.mb(p.other);
        float end = right - s.width(kept, 18, Skin.PLAIN), mid = Math.min(at[1], end - 16 - s.width(it, 18, Skin.MEDIUM)), line = y + 42; s.text(c, kept, end, line, 18, Skin.PLAIN, s.line1); s.text(c, it, mid, line, 18, Skin.MEDIUM, s.ink);
        float x = PAD; if (p.maps > 0 && x + s.width(maps, 18, Skin.PLAIN) + 12 <= Math.min(mid, at[0] + 60)) x = s.text(c, maps, x, line, 18, Skin.PLAIN, s.line2) + 12;
        x = Math.max(x, at[0]); if (x + s.width(rest, 18, Skin.PLAIN) + 12 <= mid) s.text(c, rest, x, line, 18, Skin.PLAIN, s.line2);
        if (y + 84 <= low) s.text(c, Words.say("예약된 공간은 차와 다른 앱이 쓰도록 비워 둡니다", "Reserved space is kept for the car and other apps"), PAD, y + 76, 18, Skin.PLAIN, s.line2);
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
