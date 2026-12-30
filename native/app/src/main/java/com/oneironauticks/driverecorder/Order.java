package com.oneironauticks.driverecorder;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Choosing maps of any place to download, in the place of Depot, which opens it. Areas lead to more areas or to maps. The ticks stay while walking through them. MapUpdate downloads the maps one after another */
final class Order extends Hud {
    private static final int HEAD = 126, PAD = 30, ROW = 72, FOOT = 92;
    boolean open;
    /** null until it has been read */
    World world;
    private Atlas m; private float at;                         // how far the list is scrolled
    private final List<World.Area> way = new ArrayList<>(); private final List<Float> were = new ArrayList<>();         // the areas opened one inside the other, and how far each list before was scrolled
    private final Map<String, Region> ticked = new LinkedHashMap<>();
    private List<Object> rows = new ArrayList<>(); private String made = "";
    Order(Skin s, Live v) { super(s, v); }

    void show() { open = true; at = 0; way.clear(); were.clear(); }
    void shut() { open = false; }
    void clear() { shut(); ticked.clear(); }
    void enter(String path) { way.add(world.area(path)); were.add(at); at = 0; list(); }
    /** One page back. false on the first page */
    boolean up() { if (way.isEmpty()) return false; way.remove(way.size() - 1); at = were.remove(were.size() - 1); list(); return true; }
    void tick(String id) { if (ticked.remove(id) == null) for (Object o : rows) if (o instanceof Region && ((Region) o).id.equals(id)) ticked.put(id, (Region) o); }
    /** The ids of the ticked maps for MapUpdate. Then nothing is ticked any more */
    String take() { StringBuilder b = new StringBuilder(); for (String id : ticked.keySet()) b.append(b.length() > 0 ? "," : "").append(id); clear(); return b.toString(); }
    private World.Area in() { return way.isEmpty() ? null : way.get(way.size() - 1); }

    /** New state. A map that arrived or waits already cannot be chosen any more */
    void lay(Atlas now) { m = now; for (Atlas.One o : m.held) if (o.have || o.next > 0) ticked.remove(o.id); list(); }
    /** The page is made again only for another area, language or country, so that nothing moves under the finger */
    private void list() {
        if (world == null || m == null) return;
        String key = (in() == null ? "" : in().path) + "/" + Lang.ko() + "/" + m.near; if (key.equals(made)) return;
        made = key; rows = world.page(in(), m.near, m.spot);
    }

    @Override int grab(float x, float y) { return y > HEAD && y < low() && end() > 0 ? SCROLL : TAP; }
    private float low() { return h - 8 - FOOT; }
    private float end() { return Math.max(0, ROW * rows.size() + 12 - (low() - HEAD)); }
    @Override boolean scroll(float d) { float was = at; at = Math.max(0, Math.min(end(), at + d)); return at != was; }

    @Override void stamp(Canvas c, float w, float h) { panel(c, w, h, HEAD); s.box(c, 8, low(), w - 16, FOOT, 32, s.raise); s.box(c, 8, low(), w - 16, 32, 0, s.raise); }
    @Override void paint(Canvas c) {
        if (m == null) return;
        plate(c, 0, 0, (int) w, (int) h, ""); s.text(c, title(), 28, 37, 20, Skin.MEDIUM, 0xffffffff);
        float edge = pill(c, "up", Words.say("뒤로", "Back"), w - 28, 54, 0x2bffffff, 0xffffffff); String t = in() == null ? Words.say("지역을 고르세요", "Choose a region") : in().name(); s.text(c, t, 28, 96, 36 * Math.min(1, (edge - 44) / s.width(t, 36, Skin.BOLD)), Skin.BOLD, 0xffffffff);
        foot(c);
        at = Math.max(0, Math.min(at, end())); Path sheet = new Path(); sheet.addRoundRect(new RectF(8, HEAD, w - 8, h - 8), 32, 32, Path.Direction.CW); c.save(); c.clipPath(sheet); c.clipRect(0, HEAD, w, low());
        float y = HEAD + 6 - at; for (Object o : rows) { if (y > low()) break; if (y + ROW > HEAD) row(c, o, y); y += ROW; }
        c.restore(); thumb(c, HEAD + 12, low(), at, end());
    }
    static String title() { return Words.say("지도 더 받기", "More maps"); }
    private void row(Canvas c, Object o, float y) {
        boolean here = World.here(o, m.near); String key, more, end = ""; int ink = s.line2; float right = w - PAD; boolean tick = false;
        if (o instanceof World.Area) {
            World.Area a = (World.Area) o; int n = 0, all = a.all().size(); for (Region r : a.all()) if (ticked.containsKey(r.id)) n++;
            key = "area:" + a.path; more = Words.say("지도 " + all + "개", all + " maps"); if (n > 0) { end = Words.say(n + "개 고름", n + " chosen"); ink = s.ink; } right -= 30;
        } else {
            Region r = (Region) o; Atlas.One had = m.held(r.id); more = Words.say("약 " + r.mb + "MB", "about " + r.mb + "MB"); key = "";
            if (had != null && had.have) end = Words.say("저장됨", "Stored"); else if (had != null && had.next > 0) end = Words.say("받을 예정", "In the queue"); else if (r.mb * 1e6 > m.most() && !ticked.containsKey(r.id)) { end = Words.say("공간 부족", "No room"); ink = s.toneIn[3]; } else { key = "tick:" + r.id; tick = true; }
        }
        if (!key.isEmpty() && key.equals(pressed)) s.box(c, 16, y + 2, w - 32, ROW - 4, 22, s.track);
        if (tick) { float x = right - 17, mid = y + ROW / 2f; if (ticked.containsKey(((Region) o).id)) { s.dot(c, x, mid, 17, s.brand); s.icon(c, Skin.CHECK, x - 12, mid - 12, 24, 2.6f, 0xffffffff); } else { s.dot(c, x, mid, 17, s.line2); s.dot(c, x, mid, 15, s.face); } right -= 34; }
        else if (o instanceof World.Area) s.icon(c, Skin.NEXT, right + 6, y + 25, 22, 2.2f, s.line2);
        float edge = right - s.width(end, 20, Skin.MEDIUM), tag = here ? near(c, 0, 0, false) + 10 : 0; s.text(c, end, edge, y + 43, 20, Skin.MEDIUM, ink);
        float name = fit(c, World.name(o, in()), PAD, y + 31, edge - 14 - PAD - tag, s.title); if (here) near(c, name + 10, y + 10, true);
        s.text(c, more, PAD, y + 56, 18, Skin.PLAIN, s.line2);
        float a = Math.max(y, HEAD), b = Math.min(y + ROW, low()); if (!key.isEmpty() && b > a) spot(key, 8, a, w - 16, b - a, 0);
    }
    /** How much was chosen, whether it fits, and the button */
    private void foot(Canvas c) {
        int n = ticked.size(); long mb = 0; for (Region r : ticked.values()) mb += r.mb; long lack = lack(ticked.values()); String go = Words.say("받기", "Download"); float wide = s.width(go, 22, Skin.MEDIUM) + 56, y = low(), most = w - 2 * PAD - wide - 16;
        String all = mb + "MB", line = n == 0 ? Words.say("고른 지도 없음", "No maps chosen") : Words.say("지도 " + n + "개, 약 " + all, n + (n == 1 ? " map, about " : " maps, about ") + all);
        String more = lack > 0 ? Words.say("공간 " + Shelf.mb(Math.max(1e6, lack)) + " 부족", Shelf.mb(Math.max(1e6, lack)) + " short of room") : n == 0 ? Words.say("지도 하나는 " + Shelf.mb(m.most()) + "까지 받을 수 있습니다", "Up to " + Shelf.mb(m.most()) + " for one map")
                : !m.wifi ? Words.say("와이파이에 연결하면 받을 수 있습니다", "Connect to Wi-Fi to download") : m.metered ? Words.say("휴대폰 핫스팟이라면 데이터를 씁니다", "Uses data on a phone hotspot") : Words.say("하나씩 차례로 받습니다", "Downloads one after another");
        s.text(c, line, PAD, y + 40, 22 * Math.min(1, most / s.width(line, 22, Skin.MEDIUM)), Skin.MEDIUM, s.title); s.text(c, more, PAD, y + 67, 18 * Math.min(1, most / s.width(more, 18, Skin.PLAIN)), Skin.PLAIN, lack > 0 ? s.toneIn[3] : s.line1);
        Flow.button(c, this, s, "get", go, null, w - PAD - wide, y + 16, wide, s.brand, 0xffffffff, n > 0 && lack == 0 && m.wifi);
    }
    private long lack(Collection<Region> maps) { List<Long> l = new ArrayList<>(); for (Region r : maps) l.add(r.mb * 1000000L); return m.lack(l); }
}
