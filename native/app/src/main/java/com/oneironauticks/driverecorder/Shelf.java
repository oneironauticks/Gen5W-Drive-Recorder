package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

/** The panel on the right of the map screen: version of the map of this place, version on the server, download and update, and how full the storages are. Depot shows the other maps. MapUpdate does all the work on its own thread. */
final class Shelf extends Hud {
    /** width of the panel */
    static int wide(float w) { return w < SLIM ? 500 : 620; }
    private static final int PAD = 30, STORED = 148;           // height of the part about the storages
    private Atlas m; private String[] name = {}; private Flow flow;
    private boolean bare;                                      // no map yet in the narrow panel: the line "no map version" is left out so that all buttons fit
    private float top, split, all, at;                         // where the sheet begins, where the storages begin, full height, how far it is scrolled
    Shelf(Skin s, Live v) { super(s, v); }

    static String date(long ms) { return Words.full(ms); }
    static String mb(double bytes) { return Math.round(bytes / 1e6) + "MB"; }
    /** One phrase on how it compares with the server */
    private static String verdict(Atlas.One o) { return o.newDate == 0 ? Words.say("아직 확인하지 않음", "Not checked yet") : o.fresh ? Words.say(date(o.newDate) + " 새 버전", "New: " + date(o.newDate)) : Words.say("최신 버전", "Up to date"); }
    private static String when(long ms) { String day = Words.full(ms).equals(Words.full(Deck.now())) ? Words.say("오늘", "today") : Words.day(ms); return Words.say(day + " " + Words.clock(ms) + " 확인", "Checked " + day + " " + Words.clock(ms)); }

    /** Works out the places for the content and returns the height */
    float lay(Atlas m, int wide, float most) { if (build(m, wide, true) > most) build(m, wide, false); return Math.min(most, all); }
    /** hint = with the line on when new versions are looked for */
    private float build(Atlas m, int wide, boolean hint) {
        this.m = m; name = s.wrap(m.here.name, 50, Skin.BOLD, wide - 2 * PAD); top = 62 + 62.5f * name.length;
        bare = wide < 560 && !m.here.have; flow = new Flow(s, PAD, top + 6 + (busy() ? 62 : 0) + (bare ? 78 : 157) + 12, wide - 2 * PAD, 14, 14, s.raise);
        act(flow);
        if (m.choices.length > 1) {
            flow.line(12); flow.text(Words.say("이 지역이 들어 있는 지도가 여러 장 있습니다", "More than one map covers this area"), 20, s.line1, 0);
            for (Atlas.One c : m.choices) flow.button("mapRegion:" + c.id, c.name, null, c.id.equals(m.here.id), true);
        }
        if (hint) { flow.line(16); flow.text(Words.say("와이파이에 연결되면 새 버전을 자동으로 확인합니다", "Checks for new versions when Wi-Fi connects"), 20, s.line2, 0); }
        split = flow.end() + 20; return all = split + STORED + 8;
    }
    private boolean busy() { return m.done > 0 && m.total > 0; }
    /** The one thing that can be done in each state, and its description */
    private void act(Flow f) {
        boolean have = m.here.have; int ink = s.line1;
        if (m.is("downloading")) { f.button("mapPause", Words.say("멈추기", "Pause"), null, false, true); f.text(have ? Words.say("받는 동안에도 지금 지도를 쓸 수 있습니다", "You can keep using the current map while it downloads") : Words.say("와이파이가 끊기면 멈추고, 다시 연결되면 이어서 받습니다", "Pauses if Wi-Fi drops and continues when it is back"), 20, ink, 0); return; }
        if (m.is("waiting")) { f.button("mapPause", Words.say("그만 기다리기", "Stop waiting"), null, false, true); f.text(waiting(), 20, ink, 0); return; }
        if (m.is("verifying")) { f.text(verifying(), 20, ink, 0); return; }
        if (m.is("copying")) { f.text(copying(), 20, ink, 0); return; }
        if (m.is("moving")) { f.text(Words.say("지도를 다른 저장공간으로 옮기는 중", "Moving the map to the other storage"), 20, ink, 0); return; }
        if (m.is("checking")) { f.text(Words.say("새 버전이 있는지 확인하는 중", "Checking for a new version"), 20, ink, 0); return; }
        boolean get = m.here.fresh || m.done > 0 || !have, spill = m.problem.equals("space") && !m.other.isEmpty();
        if (spill) f.button("mapOther", spill(m.other), null, true, m.wifi || m.usb);
        if (get) f.button("mapStart", m.done > 0 ? resume() : !have ? Words.say("지도 받기", "Get map") : spill ? Words.say("업데이트", "Update") : update(m.here.mb), null, !spill, m.wifi);          // two buttons must fit side by side on a narrow panel
        else f.button("mapCheck", Words.say("지금 확인", "Check now"), Skin.REFRESH, false, m.wifi);
        if (m.usb) f.button("mapUsb", usb(), Skin.USB, false, true);
        f.text(m.problem.equals("usb") ? usbFailed() : m.problem.equals("network") ? Words.say("지도를 받지 못했습니다. 연결을 확인하고 다시 시도하세요.", "Download failed. Check the connection and try again.")
                : spill ? Words.say("고른 저장공간이 약 " + mb(m.lack) + " 부족합니다. " + m.other + "에는 넣을 수 있습니다.", "The storage you chose is about " + mb(m.lack) + " short. The map fits on " + m.other + ".")
                : m.problem.equals("space") ? Words.say("저장공간이 부족합니다. 약 " + mb(m.lack) + "를 비워 주세요.", "Not enough storage. Free up about " + mb(m.lack) + ".")
                : !m.wifi ? Words.say("와이파이에 연결하면 받을 수 있습니다", "Connect to Wi-Fi to download")
                : m.metered && get ? metered(mb(Math.max(0, (m.total > 0 ? m.total : m.here.mb * 1e6) - m.done))) : "", 20, ink, 0);
    }
    static String metered(String mb) { return Words.say("휴대폰 핫스팟이라면 데이터를 약 " + mb + " 씁니다", "Uses about " + mb + " of data on a phone hotspot"); }
    static String update(int mb) { return Words.say("업데이트 (" + mb + "MB)", "Update (" + mb + "MB)"); }
    static String usbFailed() { return Words.say("USB에서 가져오지 못했습니다. USB를 확인하고 다시 시도하세요", "Could not copy from USB. Check the drive and try again"); }
    static String waiting() { return Words.say("와이파이가 연결되면 이어서 받습니다", "Continues when Wi-Fi is back"); }
    static String verifying() { return Words.say("받은 지도를 검사하는 중", "Checking the downloaded map"); }
    static String copying() { return Words.say("USB에서 지도를 가져오는 중", "Copying the map from USB"); }
    static String resume() { return Words.say("이어서 받기", "Resume download"); }
    static String spill(String other) { return Words.say(other + "에 넣기", "Use " + other); }
    static String usb() { return Words.say("USB에서 가져오기", "Copy from USB"); }

    @Override int grab(float x, float y) { return y > top && all > h ? SCROLL : TAP; }
    /** what is scrolled below the title cannot be pressed */
    @Override String hit(float x, float y) { return y < top ? null : super.hit(x, y + at); }
    @Override boolean scroll(float d) { float was = at; at = Math.max(0, Math.min(Math.max(0, all - h), at + d)); return at != was; }

    @Override void stamp(Canvas c, float w, float h) { panel(c, w, h, top); }
    @Override void paint(Canvas c) {
        if (m == null) return;
        plate(c, 0, 0, (int) w, (int) h, String.valueOf(top));
        s.text(c, Words.say("지도", "Maps"), 28, 37, 20, Skin.MEDIUM, 0xffffffff); s.right(c, m.wifi ? Words.say("와이파이 연결됨", "Wi-Fi connected") : Words.say("와이파이 연결 안 됨", "No Wi-Fi"), w - 28, 37, 20, Skin.PLAIN, s.onBrand2);
        for (int i = 0; i < name.length; i++) s.text(c, name[i], 28, 97 + 62.5f * i, 50, Skin.BOLD, 0xffffffff);
        at = Math.max(0, Math.min(at, all - h)); Path sheet = new Path(); sheet.addRoundRect(new RectF(8, top, w - 8, h - 8), 32, 32, Path.Direction.CW); c.save(); c.clipPath(sheet); c.translate(0, -at);
        s.box(c, 8, split, w - 16, STORED + 40, 0, s.raise); if (!bare) s.box(c, PAD, top + (busy() ? 68 : 6) + 78, w - 2 * PAD, 1, 0, s.track);
        float y = top + 6, right = w - PAD;
        if (busy()) {
            float wide = w - 2 * PAD, part = Math.max(14, wide * Math.min(1, m.done / (float) m.total)); s.box(c, PAD, y + 14, wide, 14, 7, s.track); s.box(c, PAD, y + 14, part, 14, 7, s.brand);
            s.text(c, mb(m.done), PAD, y + 55, 20, Skin.PLAIN, s.line1); s.right(c, mb(m.total), right, y + 55, 20, Skin.PLAIN, s.line1); y += 62;
        }
        Atlas.One o = m.here;
        if (bare) y -= 79; else row(c, y, Words.say("지도 버전", "Map version"), o.have ? date(o.date) + ", " + mb(o.size) : Words.say("없음", "None"), Skin.PLAIN, s.line1,
                o.at == 0 ? "" : (o.usb ? Words.say(Words.day(o.at) + " USB로 넣음", "From USB on " + Words.day(o.at)) : Words.say(Words.day(o.at) + " 와이파이로 받음", "Downloaded on " + Words.day(o.at))) + (o.prev == 0 || w < 560 ? "" : ", " + Words.say("이전 버전 ", "previous ") + date(o.prev)));
        boolean first = o.fresh && !o.have, newer = o.fresh && o.have, same = o.newDate > 0 && !o.fresh;
        row(c, y + 79, Words.say("서버의 버전", "On the server"), first ? date(o.newDate) + ", " + Words.say("약 ", "about ") + o.mb + "MB" : verdict(o), newer || same ? Skin.MEDIUM : Skin.PLAIN, newer ? s.toneIn[3] : same ? s.ink : s.line1, o.checked == 0 ? "" : when(o.checked));
        flow.paint(c, this); stored(c, split);
        c.restore();
    }
    private void row(Canvas c, float y, String what, String value, int weight, int color, String more) {
        s.text(c, what, PAD, y + 47, 22, Skin.MEDIUM, s.title); s.right(c, value, w - PAD, y + (more.isEmpty() ? 47 : 34), 22, weight, color); s.right(c, more, w - PAD, y + 59, 18, Skin.PLAIN, s.line2);
    }
    /** How full the storages are, and the way to Depot */
    private void stored(Canvas c, float y) {
        int n = m.stored(), fresh = 0; for (Atlas.One o : m.held) if (o.have && o.fresh && !o.id.equals(m.here.id)) fresh++;
        String t = n == 0 ? Words.say("저장된 지도 없음", "No maps stored") : Words.say("저장된 지도 " + n + "개", n + (n == 1 ? " map stored" : " maps stored")), go = manage(); float wide = s.width(go, 22, Skin.MEDIUM) + 56;
        s.text(c, t, PAD, y + (fresh > 0 ? 38 : 51), 22, Skin.MEDIUM, s.title); if (fresh > 0) s.text(c, Words.say("새 버전 " + fresh + "개", fresh + (fresh == 1 ? " has a new version" : " have new versions")), PAD, y + 64, 18, Skin.MEDIUM, s.toneIn[3]);
        boolean full = m.problem.equals("space") && m.other.isEmpty(); Flow.button(c, this, s, "store", go, null, w - PAD - wide, y + 14, wide, full ? s.brand : s.face, full ? 0xffffffff : s.title, true);
        Depot.gauges(c, s, m.plan(), y + 88, w);
    }
    static String manage() { return Words.say("지도 관리", "Manage maps"); }

    /** On the drive screen, only while there is no map of this place yet: download over Wi-Fi or copy from a USB drive. Where two countries overlap, one button for each */
    static final class Offer extends Hud {
        private Flow flow;
        Offer(Skin s, Live v) { super(s, v); }
        static boolean wanted(Atlas m) { return m != null && m.known() && !m.away && !m.here.have && !m.is("checking"); }
        /** Works out width and height. most = width available */
        float[] lay(Atlas m, float most) {
            boolean busy = m.busy() || m.is("waiting"); String n = m.here.name;
            String text = m.is("downloading") ? Words.say(n + " 지도 받는 중 " + mb(m.done) + " / " + (m.total > 0 ? mb(m.total) : m.here.mb + "MB"), "Downloading " + n + ", " + mb(m.done) + " / " + (m.total > 0 ? mb(m.total) : m.here.mb + "MB"))
                    : m.is("verifying") ? verifying() : m.is("copying") ? copying() : m.is("waiting") ? waiting()
                    : m.problem.equals("space") ? Words.say("저장공간이 부족해 지도를 받지 못했습니다", "Not enough storage to download the map") : m.problem.equals("usb") ? usbFailed() : m.problem.equals("network") ? Words.say("지도를 받지 못했습니다", "The map could not be downloaded")
                    : m.usb || m.wifi ? Words.say("이곳의 지도가 아직 없습니다", "No map for this area yet") : Words.say("와이파이에 연결하면 이곳의 지도를 받을 수 있습니다", "Connect to Wi-Fi to download the map for this area");
            boolean full = m.problem.equals("space") && !busy, tap = !busy && (m.usb || m.wifi || full); flow = new Flow(s, 26, tap ? 10 : 20, most - 36, 10, 14, s.raise); flow.text(text, 22, s.title, 16);
            if (full && !m.other.isEmpty()) flow.button("mapOther", spill(m.other), null, true, m.wifi || m.usb);
            if (full) flow.button("store", manage(), null, m.other.isEmpty(), true);
            else if (tap && m.usb) flow.button("mapUsb", usb(), null, true, true);
            else if (tap) for (Atlas.One c : m.choices) flow.button("mapGet:" + c.id, c.id.equals(m.here.id) && m.done > 0 ? resume() : Words.say(c.name + " 받기 (" + c.mb + "MB)", "Get " + c.name + " (" + c.mb + "MB)"), null, true, true);
            float tall = Math.max(70, flow.end() + (tap ? 10 : 20)); return new float[] { (float) Math.ceil((flow.far + 10) / 24) * 24, tall };       // in steps of 24, so that the window does not change size with every number during a download
        }
        @Override void paint(Canvas c) { if (flow == null) return; s.sheet(c, 0, 0, w, h, 36); flow.paint(c, this); }
    }
}
