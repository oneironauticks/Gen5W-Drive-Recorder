package com.oneironauticks.driverecorder;

import android.graphics.Canvas;

import java.util.ArrayList;
import java.util.List;

/** Choosing maps of any place to download. Areas lead to more areas or to maps. The ticks stay while walking through them. MapUpdate downloads the maps one after another */
final class Order extends Picker {
    /** null until it has been read */
    World world;
    private final List<World.Area> way = new ArrayList<>(); private final List<Float> were = new ArrayList<>();         // the areas opened one inside the other, and how far each list before was scrolled
    private List<Object> rows = new ArrayList<>(); private String made = "";
    Order(Skin s, Live v) { super(s, v); }

    void show() { open = true; at = 0; way.clear(); were.clear(); }
    void enter(String path) { way.add(world.area(path)); were.add(at); at = 0; list(); }
    /** One page back. false on the first page */
    boolean up() { if (way.isEmpty()) return false; way.remove(way.size() - 1); at = were.remove(were.size() - 1); list(); return true; }
    @Override void tick(String id) { if (ticked.remove(id) == null) for (Object o : rows) if (o instanceof Region && ((Region) o).id.equals(id)) ticked.put(id, ((Region) o).mb * 1000000L); }
    private World.Area in() { return way.isEmpty() ? null : way.get(way.size() - 1); }

    /** New state. A map that arrived or waits already cannot be chosen any more */
    @Override void lay(Atlas now) { m = now; for (Atlas.One o : m.held) if (o.have || o.next > 0 || o.copy > 0) ticked.remove(o.id); list(); }
    /** The page is made again only for another area, language or country, so that nothing moves under the finger */
    private void list() {
        if (world == null || m == null) return;
        String key = (in() == null ? "" : in().path) + "/" + Lang.ko() + "/" + m.near; if (key.equals(made)) return;
        made = key; rows = world.page(in(), m.near, m.spot);
    }

    static String more() { return Words.say("지도 더 받기", "More maps"); }
    @Override String title() { return more(); }
    @Override String head() { return in() == null ? Words.say("지역을 고르세요", "Choose a region") : in().name(); }
    @Override int count() { return rows.size(); }
    @Override void row(Canvas c, int i, float y) {
        Object o = rows.get(i); boolean here = World.here(o, m.near); String name = World.name(o, in());
        if (o instanceof World.Area) {
            World.Area a = (World.Area) o; int n = 0, all = a.all().size(); for (Region r : a.all()) if (ticked.containsKey(r.id)) n++;
            line(c, y, "area:" + a.path, name, here, Words.say("지도 " + all + "개", all + " maps"), n > 0 ? Words.say(n + "개 고름", n + " chosen") : "", s.ink, LEADS); return;
        }
        Region r = (Region) o; Atlas.One had = m.held(r.id); boolean on = ticked.containsKey(r.id), full = r.mb * 1e6 > m.most(); String why = had != null && had.have ? stored() : had != null && had.copy > 0 ? Stick.queued() : had != null && had.next > 0 ? queued() : "";
        line(c, y, why.isEmpty() ? "tick:" + r.id : "", name, here, Words.say("약 " + r.mb + "MB", "about " + r.mb + "MB"), !why.isEmpty() ? why : full ? noRoom() : "", why.isEmpty() ? s.toneIn[3] : s.line2, !why.isEmpty() ? PLAIN : on ? ON : OFF);
    }
    /** How large one map may be */
    String most() { String in = only(), t = Shelf.mb(m.most()); return Words.say((in.isEmpty() ? "지도 하나는 " : in + "에 ") + t + "까지 받을 수 있습니다", "Up to " + t + " for one map" + (in.isEmpty() ? "" : " on " + in)); }
    /** How much was chosen and whether it fits */
    @Override void foot(Canvas c) {
        int n = ticked.size(); long lack = lack(); String all = bytes() / 1000000 + "MB";
        foot(c, n == 0 ? none() : Words.say("지도 " + n + "개, 약 " + all, n + (n == 1 ? " map, about " : " maps, about ") + all),
                lack > 0 ? lacking() : n == 0 ? most()
                : !m.wifi ? Words.say("와이파이에 연결하면 받을 수 있습니다", "Connect to Wi-Fi to download") : m.metered ? Words.say("휴대폰 핫스팟이라면 데이터를 씁니다", "Uses data on a phone hotspot") : Words.say("하나씩 차례로 받습니다", "Downloads one after another"),
                lack > 0, Words.say("받기", "Download"), n > 0 && lack == 0 && m.wifi);
    }
}
