package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

/** The panel on the right of the map screen: version of the map of this place, version on the server, download and update, the other maps here. MapUpdate does all the work on its own thread. */
final class Shelf extends Hud {
    /** width of the panel */
    static int wide(float w) { return w < SLIM ? 500 : 620; }
    private static final int PAD = 30, ROW = 72;
    private Atlas m; private String[] name = {}; private Flow flow;
    private boolean bare;                                      // no map yet in the narrow panel: the line "no map version" is left out so that all buttons fit
    private float top, split, all, at;                         // where the sheet begins, where the other maps begin, full height, how far it is scrolled
    Shelf(Skin s, Live v) { super(s, v); }

    private static String date(long ms) { return Words.full(ms); }
    static String mb(double bytes) { return Math.round(bytes / 1e6) + "MB"; }
    /** One phrase on how it compares with the server */
    private static String verdict(Atlas.One o) { return o.newDate == 0 ? Words.say("아직 확인하지 않음", "Not checked yet") : o.fresh ? Words.say(date(o.newDate) + " 새 버전", "New: " + date(o.newDate)) : Words.say("최신 버전", "Up to date"); }
    private static String when(long ms) { String day = Words.full(ms).equals(Words.full(Deck.now())) ? Words.say("오늘", "today") : Words.day(ms); return Words.say(day + " " + Words.clock(ms) + " 확인", "Checked " + day + " " + Words.clock(ms)); }

    /** Works out the places for the content and returns the height */
    float lay(Atlas m, int wide, float most) {
        this.m = m; name = s.wrap(m.here.name, 50, Skin.BOLD, wide - 2 * PAD); top = 62 + 62.5f * name.length;
        bare = wide < 560 && !m.here.have; flow = new Flow(s, PAD, top + 6 + (busy() ? 62 : 0) + (bare ? 78 : 157) + 12, wide - 2 * PAD, 14, 14, s.raise);
        act(flow);
        if (m.choices.length > 1) {
            flow.line(12); flow.text(Words.say("이곳에 해당하는 지도가 여럿입니다", "More than one map covers this area"), 20, s.line1, 0);
            for (Atlas.One c : m.choices) flow.button("mapRegion:" + c.id, c.name, null, c.id.equals(m.here.id), true);
        }
        if (m.others.length == 0) { flow.line(16); flow.text(Words.say("와이파이에 연결되면 새 버전이 있는지 저절로 확인합니다", "New versions are looked for whenever Wi-Fi connects"), 20, s.line2, 0); }
        split = flow.end() + 20; all = m.others.length == 0 ? split + 8 : split + 14 + 30 + ROW * m.others.length + 14 + 8;
        return Math.min(most, all);
    }
    private boolean busy() { return m.done > 0 && m.total > 0; }
    /** The one thing that can be done in each state, and its description */
    private void act(Flow f) {
        boolean have = m.here.have; int ink = s.line1;
        if (m.is("downloading")) { f.button("mapPause", Words.say("멈추기", "Pause"), null, false, true); f.text(have ? Words.say("받는 동안에도 지금 지도를 쓸 수 있습니다", "You can keep using the current map meanwhile") : Words.say("와이파이가 끊기면 멈췄다가 이어서 받습니다", "Pauses without Wi-Fi and continues later"), 20, ink, 0); return; }
        if (m.is("waiting")) { f.button("mapPause", Words.say("그만 기다리기", "Stop waiting"), null, false, true); f.text(waiting(), 20, ink, 0); return; }
        if (m.is("verifying")) { f.text(verifying(), 20, ink, 0); return; }
        if (m.is("copying")) { f.text(copying(), 20, ink, 0); return; }
        if (m.is("checking")) { f.text(Words.say("새 지도가 있는지 확인하는 중", "Looking for a newer map"), 20, ink, 0); return; }
        boolean get = m.here.fresh || m.done > 0 || !have;
        if (get) f.button("mapStart", m.done > 0 ? resume() : have ? update(m.here.mb) : Words.say("지도 받기", "Get map"), null, true, m.wifi);
        else f.button("mapCheck", Words.say("지금 확인", "Check now"), Skin.REFRESH, false, m.wifi);
        if (m.usb) f.button("mapUsb", usb(), Skin.USB, false, true);
        f.text(m.problem.equals("network") ? Words.say("받지 못했습니다. 연결을 확인하고 다시 해 보세요.", "Download failed. Check the connection and try again.")
                : m.problem.equals("space") ? Words.say("저장 공간이 부족합니다. 약 " + mb(m.total - m.done + 1e8) + "를 비워 주세요.", "Not enough storage. Free up about " + mb(m.total - m.done + 1e8) + ".")
                : !m.wifi ? Words.say("와이파이에 연결하면 받을 수 있습니다", "Connect to Wi-Fi to download")
                : m.metered && get ? metered(mb(Math.max(0, (m.total > 0 ? m.total : m.here.mb * 1e6) - m.done))) : "", 20, ink, 0);
    }
    private static String metered(String mb) { return Words.say("휴대폰 핫스팟이라면 데이터를 약 " + mb + " 씁니다", "Uses about " + mb + " of data on a phone hotspot"); }
    private static String update(int mb) { return Words.say("업데이트 (" + mb + "MB)", "Update (" + mb + "MB)"); }
    static String waiting() { return Words.say("와이파이가 연결되면 이어서 받습니다", "Continues when Wi-Fi is back"); }
    static String verifying() { return Words.say("받은 지도를 검사하는 중", "Checking the downloaded map"); }
    static String copying() { return Words.say("USB에서 지도를 복사하는 중", "Copying the map from USB"); }
    static String resume() { return Words.say("이어서 받기", "Resume download"); }
    static String usb() { return Words.say("USB에서 복사", "Copy from USB"); }

    @Override int grab(float x, float y) { return y > split && all > h ? SCROLL : TAP; }
    @Override boolean scroll(float d) { float was = at; at = Math.max(0, Math.min(Math.max(0, all - h), at + d)); return at != was; }

    @Override void stamp(Canvas c, float w, float h) {
        panel(c, w, h, top);
        if (m.others.length > 0 && split < h - 8) { s.box(c, 8, split, w - 16, h - 8 - split, 32, s.raise); s.box(c, 8, split, w - 16, Math.min(32, h - 40 - split), 0, s.raise); }
        if (!bare) s.box(c, PAD, top + (busy() ? 68 : 6) + 78, w - 2 * PAD, 1, 0, s.track);
    }
    @Override void paint(Canvas c) {
        if (m == null) return;
        plate(c, 0, 0, (int) w, (int) h, top + "/" + split + "/" + m.others.length + busy() + bare);
        s.text(c, Words.say("지도 관리", "Maps"), 28, 37, 20, Skin.MEDIUM, 0xffffffff); s.right(c, m.wifi ? Words.say("와이파이 연결됨", "Wi-Fi connected") : Words.say("와이파이 연결 안 됨", "No Wi-Fi"), w - 28, 37, 20, Skin.PLAIN, s.onBrand2);
        for (int i = 0; i < name.length; i++) s.text(c, name[i], 28, 97 + 62.5f * i, 50, Skin.BOLD, 0xffffffff);
        float y = top + 6, right = w - PAD;
        if (busy()) {
            float wide = w - 2 * PAD, part = Math.max(14, wide * Math.min(1, m.done / (float) m.total)); s.box(c, PAD, y + 14, wide, 14, 7, s.track); s.box(c, PAD, y + 14, part, 14, 7, s.brand);
            s.text(c, mb(m.done), PAD, y + 55, 20, Skin.PLAIN, s.line1); s.right(c, mb(m.total), right, y + 55, 20, Skin.PLAIN, s.line1); y += 62;
        }
        Atlas.One o = m.here;
        if (bare) y -= 79; else row(c, y, Words.say("지도 버전", "Map version"), o.have ? date(o.date) + ", " + mb(o.size) : Words.say("없음", "None"), Skin.PLAIN, s.line1,
                o.at == 0 ? "" : Words.day(o.at) + " " + (o.usb ? Words.say("USB로 넣음", "copied from USB") : Words.say("와이파이로 받음", "downloaded")) + (o.prev == 0 || w < 560 ? "" : ", " + Words.say("이전 버전 ", "previous ") + date(o.prev)));
        boolean first = o.fresh && !o.have, newer = o.fresh && o.have, same = o.newDate > 0 && !o.fresh;
        row(c, y + 79, Words.say("서버의 버전", "On the server"), first ? date(o.newDate) + ", " + Words.say("약 ", "about ") + o.mb + "MB" : verdict(o), newer || same ? Skin.MEDIUM : Skin.PLAIN, newer ? s.toneIn[3] : same ? s.ink : s.line1, o.checked == 0 ? "" : when(o.checked));
        flow.paint(c, this);
        if (m.others.length > 0 && split < h - 8) others(c, right);
    }
    private void row(Canvas c, float y, String what, String value, int weight, int color, String more) {
        s.text(c, what, PAD, y + 47, 22, Skin.MEDIUM, s.title); s.right(c, value, w - PAD, y + (more.isEmpty() ? 47 : 34), 22, weight, color); s.right(c, more, w - PAD, y + 59, 18, Skin.PLAIN, s.line2);
    }
    /** The maps here besides the one of this place. A new version can be installed right here */
    private void others(Canvas c, float right) {
        at = Math.max(0, Math.min(at, all - h)); boolean can = m.wifi && !m.is("downloading", "verifying", "copying", "checking");
        Path sheet = new Path(); sheet.addRoundRect(new RectF(8, top, w - 8, h - 8), 32, 32, Path.Direction.CW); c.save(); c.clipPath(sheet); c.clipRect(0, split, w, h);
        float y = split + 14 - at; s.text(c, Words.say("다른 지도 " + m.others.length + "개", "Other maps: " + m.others.length), PAD, y + 22, 20, Skin.MEDIUM, s.title); y += 30;
        for (Atlas.One o : m.others) {
            if (y > h) break;
            s.text(c, o.name, PAD, y + 31, 22, Skin.MEDIUM, s.title); s.text(c, (o.have ? date(o.date) : Words.say("읽을 수 없음", "Unreadable")) + ", " + mb(o.size), PAD, y + 56, 18, Skin.PLAIN, s.line2);
            if (!o.fresh) s.right(c, verdict(o), right, y + 43, 20, Skin.MEDIUM, s.ink);
            else { String t = o.part > 0 ? resume() : update(o.mb); float wide = s.width(t, 22, Skin.MEDIUM) + 56; Flow.button(c, this, s, "mapUpdate:" + o.id, t, null, right - wide, y + 6, wide, s.face, s.title, can && y + 36 > split); }       // buttons scrolled out of sight cannot be pressed
            y += ROW;
        }
        c.restore();
    }

    /** On the drive screen, only while there is no map of this place yet: download over Wi-Fi or copy from a USB drive. Where two countries overlap, one button for each */
    static final class Offer extends Hud {
        private Flow flow;
        Offer(Skin s, Live v) { super(s, v); }
        static boolean wanted(Atlas m) { return m != null && m.known() && !m.here.have && !m.is("checking"); }
        /** Works out width and height. most = width available */
        float[] lay(Atlas m, float most) {
            boolean busy = m.is("downloading", "verifying", "copying", "waiting"); String n = m.here.name;
            String text = m.is("downloading") ? Words.say(n + " 지도 받는 중 " + mb(m.done) + " / " + (m.total > 0 ? mb(m.total) : m.here.mb + "MB"), "Downloading " + n + ", " + mb(m.done) + " / " + (m.total > 0 ? mb(m.total) : m.here.mb + "MB"))
                    : m.is("verifying") ? verifying() : m.is("copying") ? copying() : m.is("waiting") ? waiting()
                    : m.problem.equals("space") ? Words.say("저장 공간이 부족해 지도를 받지 못했습니다", "Not enough storage to download the map") : m.problem.equals("network") ? Words.say("지도를 받지 못했습니다", "The map could not be downloaded")
                    : m.usb || m.wifi ? Words.say("이곳의 지도가 아직 없습니다", "No map for this area yet") : Words.say("와이파이에 연결하면 이곳의 지도를 받을 수 있습니다", "Connect to Wi-Fi to download the map for this area");
            boolean tap = !busy && (m.usb || m.wifi); flow = new Flow(s, 26, tap ? 10 : 20, most - 36, 10, 14, s.raise); flow.text(text, 22, s.title, 16);
            if (tap && m.usb) flow.button("mapUsb", usb(), null, true, true);
            else if (tap) for (Atlas.One c : m.choices) flow.button("mapGet:" + c.id, c.id.equals(m.here.id) && m.done > 0 ? resume() : Words.say(c.name + " 받기 (" + c.mb + "MB)", "Get " + c.name + " (" + c.mb + "MB)"), null, true, true);
            float tall = Math.max(70, flow.end() + (tap ? 10 : 20)); return new float[] { (float) Math.ceil((flow.far + 10) / 24) * 24, tall };       // in steps of 24, so that the window does not change size with every number during a download
        }
        @Override void paint(Canvas c) { if (flow == null) return; s.sheet(c, 0, 0, w, h, 36); flow.paint(c, this); }
    }
}
