package com.oneironauticks.driverecorder;

import android.graphics.Canvas;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Choosing maps on a USB drive to copy. Everything new that fits is ticked already, so that one press is enough. MapUpdate copies them one after another, without Wi-Fi */
final class Stick extends Picker {
    List<Atlas.Found> rows = new ArrayList<>(); private String made = "";
    Stick(Skin s, Live v) { super(s, v); }

    void show() { open = true; at = 0; made = ""; }
    /** New state. The page closes when the drive is pulled out, and another drive is ticked anew */
    @Override void lay(Atlas now) {
        m = now; if (m.stick.length == 0) { clear(); return; }
        rows = new ArrayList<>(Arrays.asList(m.stick)); final Collator abc = Collator.getInstance(); StringBuilder key = new StringBuilder();
        Collections.sort(rows, new Comparator<Atlas.Found>() { @Override public int compare(Atlas.Found a, Atlas.Found b) { int k = rank(a) - rank(b); return k != 0 ? k : abc.compare(a.name, b.name); } });
        for (Atlas.Found f : m.stick) key.append(f.id).append(f.name).append(f.date).append('/');
        if (key.toString().equals(made)) { for (Atlas.Found f : rows) if (!can(f)) ticked.remove(f.id); return; }
        made = key.toString(); ticked.clear(); for (Atlas.Found f : rows) if (can(f)) { ticked.put(f.id, f.size); if (lack() > 0) ticked.remove(f.id); }
    }
    private boolean can(Atlas.Found f) { Atlas.One o = m.held(f.id); return f.why.isEmpty() && (o == null || o.copy == 0); }
    /** What can be copied comes first, the map of this place on top, then what is here already */
    private int rank(Atlas.Found f) { return (can(f) ? 0 : f.why.equals("cut") || f.why.equals("list") ? 4 : 2) + (m.near.contains(f.id) ? 0 : 1); }
    /** They are copied in the order of the rows, whichever was ticked first: a new version of the map of this place gives back the room of the old one */
    @Override void tick(String id) { Set<String> on = new HashSet<>(ticked.keySet()); if (!on.remove(id)) on.add(id); ticked.clear(); for (Atlas.Found f : rows) if (on.contains(f.id)) ticked.put(f.id, f.size); }

    /** Whether none of the maps left out would still fit */
    private boolean full() {
        boolean some = false; for (Atlas.Found f : rows) if (can(f) && !ticked.containsKey(f.id)) { if (with(f) == 0) return false; some = true; }
        return some;
    }
    /** How many bytes are missing if this map is ticked too */
    private long with(Atlas.Found more) { Map<String, Long> l = new LinkedHashMap<>(); for (Atlas.Found f : rows) if (f == more || ticked.containsKey(f.id)) l.put(f.id, f.size); return m.lack(l); }
    /** Whether this map can go in at all: with the ticked ones, or alone */
    private boolean fits(Atlas.Found f) { return with(f) == 0 || m.lack(Collections.singletonMap(f.id, f.size)) == 0; }

    static String queued() { return Words.say("가져올 예정", "In the queue"); }
    /** In Depot, below the title of the row that opens this page */
    static String news(Atlas m) { int n = m.fresh(); return n > 0 ? Words.say("새로 가져올 지도 " + n + "개", n + (n == 1 ? " new map to copy" : " new maps to copy")) : Words.say("새로 가져올 지도 없음", "Nothing new to copy"); }
    @Override String title() { return Shelf.usb(); }
    @Override String head() { int n = m.stick.length; return Words.say("USB에 지도 " + n + "개", n + (n == 1 ? " map on USB" : " maps on USB")); }
    @Override int count() { return rows.size(); }
    @Override void row(Canvas c, int i, float y) {
        Atlas.Found f = rows.get(i); Atlas.One had = m.held(f.id); boolean on = ticked.containsKey(f.id), cut = f.why.equals("cut"), list = f.why.equals("list");
        String why = f.why.equals("have") ? stored() : cut ? Words.say("덜 복사됨", "Incomplete file") : list ? Words.say("쓸 수 없음", "Can't be used") : had != null && had.copy > 0 ? queued() : ""; boolean full = why.isEmpty() && !fits(f);
        line(c, y, why.isEmpty() ? "tick:" + f.id : "", f.name, m.near.contains(f.id), cut ? Words.say("USB에 다시 담아 주세요", "Copy it to the drive again") : list ? Words.say("이 앱의 지도 목록에 없습니다", "Not on this app's list of maps") : Shelf.date(f.date) + ", " + Shelf.mb(f.size),
                !why.isEmpty() ? why : full ? noRoom() : had != null && had.have ? Words.say("새 버전", "New version") : "", why.isEmpty() || cut ? s.toneIn[3] : s.line2, !why.isEmpty() ? PLAIN : on ? ON : OFF);
    }
    /** No map fits any more (some = but some are ticked) */
    String noMore(boolean some) {
        String in = only(); if (in.isEmpty()) return some ? Words.say("나머지는 넣을 공간이 없습니다", "No room for the rest") : Words.say("넣을 공간이 없습니다. 안 쓰는 지도를 지우세요", "No room. Delete a map you don't need");
        return some ? Words.say("나머지는 " + in + "에 넣을 공간이 없습니다", "No room on " + in + " for the rest") : Words.say(in + "에 넣을 공간이 없습니다", "No room on " + in);
    }
    @Override void foot(Canvas c) {
        int n = ticked.size(); long lack = lack(); String all = Shelf.mb(bytes());
        foot(c, n == 0 ? none() : Words.say("지도 " + n + "개, " + all, n + (n == 1 ? " map, " : " maps, ") + all), lack > 0 ? lacking() : full() ? noMore(n > 0) : n == 0 ? news(m) : Words.say("하나씩 차례로 가져옵니다", "Copies one after another"), lack > 0, Words.say("가져오기", "Copy"), n > 0 && lack == 0);
    }
}
