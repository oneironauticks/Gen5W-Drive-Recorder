package com.oneironauticks.driverecorder;

import org.json.JSONObject;
import org.oscim.android.canvas.AndroidBitmap;
import org.oscim.backend.canvas.Bitmap;
import org.oscim.theme.IRenderTheme;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The four screens (this drive, history, efficiency, maps) plus sharing and licenses: passes signals on to the map and the panels, handles presses, and decides what is shown where. Host (Stage) does the Android window and service. Everything on the main thread. */
final class Deck {
    static final int DRIVE = 0, PAST = 1, TREND = 2, MAP = 3;
    interface Host {
        /** Draw again. null means everything */
        void redraw(Hud h);
        /** heavy on a thread that does not block the screen, then on the main thread afterwards */
        void work(Runnable heavy, Runnable then);
        /** a person is waiting for this, so it is done sooner than work */
        void soon(Runnable heavy, Runnable then);
        /** Ask the recorder: Recorder.ask. Saved.book answers trips (the list), and delete takes "number,start time" */
        <T> void ask(String what, String arg, Answer<T> a);
        void save(String key, String value);
        /** the place of the panels or what is visible has changed */
        void arrange();
        Share.Way way();
        /** download, stop, choose a country: MapUpdate.ask */
        void map(String what, String arg);
        /** The list of all maps. Reads files the first time, so not on the main thread */
        World world();
    }
    abstract static class Answer<T> {
        /** Unpacks the answer. On the recorder thread */
        abstract T read(String text);
        abstract void got(T it);
    }
    /** The time now, fixed by tests */
    static long fixed;
    static long now() { return fixed > 0 ? fixed : System.currentTimeMillis(); }

    final Live v = new Live();
    final Hud.Speed speed; final Hud.State state; final Hud.Numbers numbers; final Hud.Power power; final Hud.Tools tools; final Rail rail; final Trips list; final Trend trend; final Blank blank; final Share share; final Legal legal; final Shelf shelf; final Depot depot; final Order order; final Stick stick; final Shelf.Offer offer; final Guide guide;
    /** from the bottom up */
    final Hud[] all;
    int page;
    private Atlas atlas;                                      // State of the maps. null if not received yet
    private final Ground ground; private final Host host;
    /** Width left when the stock right panel is open. The screen is 1920, the panel 640 */
    static final int SPLIT = 1280;
    private float full = 1, w = 1, h = 1;                     // width of the window, and how much of it we use
    private boolean side, more, chose;                        // the stock panel is open / in the narrow history the numbers panel is unfolded instead of the list / a person has chosen something since the history was opened
    private boolean foldL, foldR, stale = true;
    private long counted;                                      // distance the efficiency was worked out for (in steps of 100 m)

    Deck(Ground g, final Host host, Skin s, int zoom, int mode, String folded, boolean auto, int period) {
        ground = g; this.host = host; foldL = folded.contains("l"); foldR = folded.contains("r");
        speed = new Hud.Speed(s, v); state = new Hud.State(s, v); numbers = new Hud.Numbers(s, v, host); power = new Hud.Power(s, v); tools = new Hud.Tools(s, v); rail = new Rail(s, v); list = new Trips(s, v); trend = new Trend(s, v, host); blank = new Blank(s, v); share = new Share(s, v, host); legal = new Legal(s, v, host); shelf = new Shelf(s, v); depot = new Depot(s, v); order = new Order(s, v); stick = new Stick(s, v); offer = new Shelf.Offer(s, v); guide = new Guide(s, v);
        all = new Hud[] { blank, trend, share, legal, guide, state, tools, speed, offer, shelf, depot, order, stick, numbers, power, list, rail };
        tools.mode = mode; tools.map = false; rail.auto = numbers.auto = auto; trend.period = period;
        g.zoom(zoom); g.mode(mode);
        changed();
    }
    void size(float w, float h) { full = w; this.h = h; layout(); }
    /** The stock right panel opened or closed. This car does not shrink our window but covers it. In a car that shrinks the window, size reports it first, so it is not narrowed twice */
    void split(boolean open) { if (side == open) return; side = open; layout(); }
    /** Narrow history: with both the list and the numbers panel there would be no map left. Only one is unfolded at a time, and folded numbers become one line on the map */
    private boolean swap() { return w < Hud.SLIM && page == PAST; }

    /** What is visible where. Folded panels are folded only while the map is showing */
    private void layout() {
        w = side ? Math.min(full, SPLIT) : full; boolean slim = w < Hud.SLIM; if (!swap() || list.marked != null) more = false;
        boolean none = none(), chart = page == MAP, over = share.t != null || legal.open(), map = page != TREND && !none; float tall = h - 2 * Hud.EDGE;
        boolean foldL = this.foldL && !chart && list.marked == null, foldR = swap() ? !more : this.foldR, listed = page == PAST && !none && !foldL && !(slim && (more || over)); int panel = slim ? Hud.Numbers.THIN : 556;
        float left = foldL ? Hud.EDGE : listed ? Hud.LIST : Hud.DOCK, edge = Hud.edge(w), right = chart ? Shelf.wide(w) + 12 + edge : foldR ? Hud.EDGE : panel + 12 + edge;
        rail.place(!foldL || page == TREND, Hud.EDGE, Hud.EDGE, 112, tall); rail.page = page;
        list.place(listed, Hud.DOCK, Hud.EDGE, 312, tall);
        blank.place(none, 0, 0, w, h); blank.left = foldL ? Hud.EDGE : Hud.DOCK; blank.foldL = foldL; blank.fixed = chart; blank.right = chart && depot.open ? right : Hud.EDGE; blank.maps = chart && !depot.open && atlas != null; if (none) blank.text = why();
        trend.place(page == TREND, 0, 0, w, h); share.place(share.t != null, 0, 0, w, h); share.left = left; legal.place(legal.open(), 0, 0, w, h); legal.left = left; legal.fit();
        tools.place(map && !over, 0, 0, w, h); tools.left = left; tools.right = right; tools.foldL = foldL; tools.foldR = foldR; tools.past = page == PAST; tools.chart = chart; tools.brief = swap() && !more && list.marked == null ? list.picked : null;
        numbers.place(map && !over && !foldR && !chart, w - panel - edge, Hud.EDGE, panel, tall);
        power.place(numbers.on && page == DRIVE, numbers.x + 30, Hud.EDGE + numbers.energy(), slim ? Hud.Power.THIN : Hud.Power.WIDE, slim ? Hud.Power.THICK : Hud.Power.TALL);
        speed.place(page == DRIVE, tools.side() - 12 - Hud.Speed.WIDE, Hud.Tools.BELOW, Hud.Speed.WIDE, Hud.Speed.TALL);
        if (page == TREND && trend.turned()) count();
        lead(); maps(); ground.size((int) full, (int) h, (int) left, (int) (right + full - w), tools.brief == null ? 0 : Hud.Tools.BRIEF); ground.sleep(!map || over);       // the window of the map stays and only its center moves: making it again would leave it black for a while
        host.arrange(); changed(); host.redraw(null);
    }

    /** When to show one line of text instead of the map, and that text */
    private boolean none() { return page == PAST ? v.valetOn || list.picked == null : page == MAP && (atlas == null || !atlas.known()); }
    private String why() {
        if (page == PAST) return v.valetOn ? Words.say("발레 모드에서는 지난 기록을 표시하지 않습니다", "Past drives are hidden in valet mode") : list.all == null ? "" : Words.say("아직 저장된 주행이 없습니다", "No saved drives yet");
        return atlas == null ? Words.say("지도 정보를 읽는 중", "Reading map information") : atlas.problem.isEmpty() ? Words.say("현재 위치를 찾으면 이 지역의 지도가 나옵니다", "The map for this area appears once the app finds your location") : Words.say("이 지역은 아직 지도가 없습니다. 주행은 지도 없이도 기록됩니다", "There is no map for this area. Your drives are still recorded");
    }

    /** The guidance box in the top left corner of the map, and below it what is going on (State), clear of the handle. The height of the box goes by what came. true if it appeared, went or changed its height */
    private boolean lead() {
        boolean on = page == DRIVE && tools.on && v.turn != null && !v.valetOn, was = guide.on; float tall = guide.h, wide = w < Hud.SLIM ? Guide.THIN : Guide.WIDE;
        guide.place(on, tools.left, Hud.EDGE, wide, on ? guide.lay(wide) : tall);
        float y = on ? Hud.EDGE + guide.h + 10 : Hud.EDGE; state.place(page == DRIVE, tools.left + (y + Hud.State.TALL > h / 2 - 56 ? 36 : 0), y, w < Hud.SLIM ? wide : Hud.State.WIDE, Hud.State.TALL);
        return on != was || tall != guide.h;
    }

    // ---- managing maps ----
    /** Brings the panel of the map screen and the notice on the drive screen up to date. true if a place or size changed */
    private boolean maps() {
        boolean chart = page == MAP && !legal.open(), ask = page == DRIVE && share.t == null && !v.valetOn && !guide.on && v.fix && Shelf.Offer.wanted(atlas); float was = shelf.h + (shelf.on ? 10000 : 0) + (offer.on ? 20000 : 0) + offer.w * 7 + offer.h * 13;
        int wide = Shelf.wide(w); boolean kept = chart && depot.open && atlas != null; if (chart) chart = !none() && !kept;
        shelf.place(chart, w - wide - Hud.edge(w), Hud.EDGE, wide, chart ? shelf.lay(atlas, wide, h - 2 * Hud.EDGE) : shelf.h); if (kept) { depot.lay(atlas); order.lay(atlas); if (stick.open) stick.lay(atlas); }
        Hud top = order.open ? order : stick.open ? stick : depot; for (Hud x : new Hud[] { depot, order, stick }) x.place(kept && x == top, w - wide - Hud.edge(w), Hud.EDGE, wide, h - 2 * Hud.EDGE);
        float[] box = ask ? offer.lay(atlas, w - tools.left - tools.right - 190) : new float[] { offer.w, offer.h }; offer.place(ask, tools.left, h - (tools.tight() ? 160 : 88) - box[1], box[0], box[1]);
        boolean told = ask || page == MAP; if (told != tools.told) { tools.told = told; host.redraw(tools); }
        return was != shelf.h + (shelf.on ? 10000 : 0) + (offer.on ? 20000 : 0) + offer.w * 7 + offer.h * 13;
    }
    private void remap() { if (maps()) host.arrange(); if (shelf.on) host.redraw(shelf); if (depot.on) host.redraw(depot); if (order.on) host.redraw(order); if (stick.on) host.redraw(stick); if (offer.on) host.redraw(offer); }
    /** The state of the maps came in. During a download it comes once per 1 second: only visible panels are drawn again */
    void atlas(Atlas m) {
        boolean was = none(); atlas = m;
        if (rail.news != m.news()) { rail.news = m.news(); host.redraw(rail); }
        if (page == MAP && (was || none())) layout(); else remap();
        stand();
    }
    /** while the position is unknown, show the middle of this country */
    private void stand() { if (page == MAP && !v.placed && !none() && atlas.placed && !atlas.away && !stood.equals(atlas.here.id)) { stood = atlas.here.id; ground.stand(atlas.lat, atlas.lon); } }
    private String stood = "";
    /** The car shows its efficiency in another unit: every number changes, and the scale and the speed colors with it */
    private void units(Units u) {
        if (u == Units.now) return;
        Units.now = u; Trip t = numbers.past;
        ground.path(v, true); if (t != null) ground.past(t);
        if (share.t != null) { t = share.t; share.shut(); share.open(t); }
        if (page == TREND) count();
        layout();
    }
    /** The language of the car changed */
    void speak() { layout(); }

    // ---- day and night, valet mode, map ----
    private int looks;
    /** numbers and buttons change at once, the map when the theme has been unpacked */
    void look(final Skin s, final String xml) {
        for (Hud x : all) x.s = s;
        ground.marks(new Bitmap[] { new AndroidBitmap(s.me(true, false)), new AndroidBitmap(s.me(false, false)), new AndroidBitmap(s.me(false, true)) }, new AndroidBitmap(s.end(true)), new AndroidBitmap(s.end(false)));
        ground.dawn(s.night); maps(); host.redraw(null);
        final int mine = ++looks; final IRenderTheme[] made = { null };
        host.work(new Runnable() { @Override public void run() { made[0] = Ground.theme(xml, s.night); } }, new Runnable() { @Override public void run() { if (mine == looks) ground.look(made[0], s.night, s.speeds); } });
    }
    void valet(boolean on) { if (v.valetOn == on) return; v.valetOn = on; share.shut(); show(list.picked); }
    /** All maps in the car, and whether one of them covers this place */
    void map(List<File> all, String made, boolean here) { ground.open(all, made); if (tools.map != here) { tools.map = here; host.redraw(tools); } }

    // ---- signals from the recorder ----
    void signal(String type, JSONObject o, long now) {
        if (type.equals("trips")) { stale = true; if (page != DRIVE) fresh(); return; }
        if (type.equals("unit")) { units(Units.of(o.optInt("unit"))); return; }
        if (type.equals("road")) { placed(o.optLong("id")); return; }
        boolean wasOn = v.on, wasFix = v.fix; long was = v.id;
        boolean again = v.take(type, o);
        if (type.equals("trip")) {
            if (v.id != was) ground.path(v, true);
            if (v.on != wasOn) host.redraw(null); live();
            if (page == TREND && (long) (v.distance / 100) != counted) count();
        } else if (type.equals("pos")) {
            if (v.placed) ground.move(v.lat, v.lon, v.fix ? v.dir : -1, !v.fix, now);
            if (v.on) ground.path(v, false);
            if (!v.on || again) live();                         // while recording, trip comes every 0.4 seconds
            if (v.fix != wasFix) { remap(); host.redraw(tools); }
            if (v.note != null) { if (noted == 0) noted = now; else if (v.on || now - noted > NOTE_MS) v.note = null; }
        }
        if (type.equals("guide") && lead()) { maps(); host.arrange(); guide.shown = null; }
        tell(power); tell(speed); tell(state); tell(guide);
        if (again) { final long id = v.id; host.ask("track", String.valueOf(id), new Answer<int[]>() { @Override int[] read(String t) { return Trip.points(t); } @Override void got(int[] a) { merged(id, a); } }); }
        if (page == DRIVE && (v.n > 1) != tools.whole) changed();
    }
    private static final int NOTE_MS = 6000; private long noted;
    /** The numbers of this drive changed. On other screens there is nothing to draw */
    private void live() { if (numbers.on && numbers.past == null) { numbers.grow(); tell(numbers); } }
    /** Draws again only if the visible text changed. Signals come every 0.4 seconds, but the text mostly stays the same */
    private void tell(Hud h) { if (!h.on) return; String s = h.said(); if (!s.equals(h.shown)) { h.shown = s; host.redraw(h); } }
    void merged(long trip, int[] points) { v.merge(trip, points); ground.path(v, true); changed(); live(); }

    /** The view or the scale changed */
    void changed() {
        double[] r = ground.ruler(); boolean in = ground.canStep(1), out = ground.canStep(-1), away = ground.away(), whole = ground.canSeeWhole();
        if (Math.abs(r[1] - tools.ruler[1]) < 0.5 && r[0] == tools.ruler[0] && in == tools.in && out == tools.out && away == tools.away && whole == tools.whole) return;       // in a bend, while the map turns, this is called 30 times a second
        tools.ruler = r; tools.in = in; tools.out = out; tools.away = away; tools.whole = whole;
        host.redraw(tools);
    }

    // ---- saved drives ----
    /** Reads the saved drives again if they changed. The first time after the map is fully open, or when that screen is opened */
    void fresh() {
        if (!stale) return;
        stale = false;
        host.ask("trips", String.valueOf(limit), new Answer<Trips.Book>() { @Override Trips.Book read(String t) { return Trips.Book.read(t); } @Override void got(Trips.Book b) {
            if (b.all == null) { stale = true; if (list.all != null) return; b.all = new Trip[0]; }       // if it could not be read, keep the list on the screen and read again the next time this screen is opened
            Trip on = list.picked; List<Trip> a = new ArrayList<>(); for (Trip t : b.all) if (!going.containsKey(t.id)) a.add(on != null && t.id == on.id ? on : t);       // a route already received is not read again
            for (Trip t : b.all) if (on != null && t.id == on.id && t.car && !on.car) { on.car = on.idle = true; on.used = t.used; host.redraw(numbers); host.redraw(tools); }       // the only thing that changes in a finished drive: the number of the cluster has come
            list.count = b.count - going.size(); list.bytes = b.bytes; fill(a);
        } });
        host.ask("usage", String.valueOf(now() - 740L * 86400000), new Answer<List<Slots.Use>>() { @Override List<Slots.Use> read(String t) { return Slots.uses(t); } @Override void got(List<Slots.Use> u) { trend.uses = u; if (page == TREND) count(); } });        // the past two years: the year view and the twelve months before it
    }
    private void count() { counted = (long) (v.distance / 100); trend.count(now()); }
    private void fill(List<Trip> all) {
        long top = list.all == null || list.all.length == 0 ? Long.MAX_VALUE : list.all[0].start;
        Trip[] a = list.all = all.toArray(new Trip[0]); Trip t = list.picked; boolean still = false; for (Trip x : a) still |= x == t;
        boolean fresh = a.length > 0 && a[0].start > top && list.marked == null && share.t == null && !(page == PAST && chose);          // a drive that has just ended: go to the top of the list and show it. If a person is looking at another one, only add it to the list
        if (!still || fresh) { share.shut(); if (fresh) list.top(); show(a.length > 0 ? a[0] : null); } else if (list.marked != null) mark(list.marked); else host.redraw(list);
    }
    private int limit = Trips.PAGE;

    // ---- deleting ----
    private final Map<Long, Long> going = new LinkedHashMap<>();       // gone from the screen but still in the file: number and start time
    /** nothing is deleted until this long after asking: the bin and the second delete button are in the same place, so quick taps would delete before the question is read */
    static long CALM = 700;
    private long asked;
    private boolean calm() { return System.nanoTime() / 1000000 - asked >= CALM; }
    /** Choose what to delete. null to stop */
    private void mark(Set<Long> m) {
        boolean turned = (m == null) != (list.marked == null);
        list.marked = m; tools.marks = m == null ? -1 : m.size(); tools.every = m != null && m.size() == list.all.length; tools.sure = false;
        if (turned) asked = System.nanoTime() / 1000000;
        if (turned && (foldL || swap())) layout(); else { host.redraw(list); host.redraw(tools); }       // a folded list is unfolded only while choosing
    }
    private void remove() {
        List<Trip> left = new ArrayList<>(); boolean idle = going.isEmpty(); int n = going.size();
        for (Trip t : list.all) if (list.marked.contains(t.id)) going.put(t.id, t.start); else left.add(t);
        list.count -= going.size() - n; mark(null); fill(left);
        if (idle) next();
    }
    /** Asks for the next one after each is deleted: handed over all at once, hundreds of deletes would hold up GPS and car signals for several seconds */
    private void next() {
        if (going.isEmpty()) { stale = true; fresh(); return; }
        final Map.Entry<Long, Long> one = going.entrySet().iterator().next(); final Long id = one.getKey();
        host.ask("delete", id + "," + one.getValue(), new Answer<String>() { @Override String read(String t) { return t; } @Override void got(String t) { going.remove(id); next(); } });
    }
    /** Selects this drive. On the history screen the map goes to its route as well */
    private void show(final Trip t) {
        list.picked = t; unmark();
        boolean past = page == PAST && t != null && !v.valetOn;
        numbers.past = past ? t : null; tools.ready = past && t.n > 0;
        if (past) {
            ground.past(t);
            if (t.n == 0) host.ask("track", String.valueOf(t.id), new Answer<int[]>() { @Override int[] read(String s) { return Trip.points(s); } @Override void got(int[] a) {
                if (a.length == 0) return;
                t.empty(); t.add(a, 0);
                if (list.picked == t && page == PAST) { tools.ready = true; ground.past(t); changed(); host.redraw(tools); host.redraw(numbers); }
            } });
        } else if (page != TREND) ground.now();
        layout();
    }
    /** The recorder has put a finished drive on its roads as a whole (Recorder.again). Its route is read again if it is here already */
    private void placed(long id) {
        if (list.all != null) for (final Trip t : list.all) if (t.id == id && t.n > 0) {
            if (t != numbers.past) t.empty();
            else host.ask("track", String.valueOf(id), new Answer<int[]>() { @Override int[] read(String s) { return Trip.points(s); } @Override void got(int[] a) {
                if (a.length == 0) return;
                t.empty(); t.add(a, 0); if (t == numbers.past) { ground.again(t); host.redraw(numbers); }
            } });
        }
    }
    /** Stops choosing. The caller lays out the screen again */
    private void unmark() { list.marked = null; tools.marks = -1; tools.sure = false; }
    private void go(int to) {
        if (to == page && share.t == null && !legal.open() && !depot.open) return;
        page = to; more = chose = false; share.shut(); legal.shut(); depot.shut(); order.clear(); stick.clear(); fresh();
        if (to == TREND) { unmark(); layout(); count(); }          // the graph is worked out for its width after the layout is set
        else show(list.picked != null || list.all == null || list.all.length == 0 ? list.picked : list.all[0]);
        if (to == MAP) { stood = ""; stand(); host.map("mapLook", ""); }          // MapUpdate ignores words it does not know. If it is not ready yet because the app is opening, this gets it ready
    }

    // ---- presses ----
    /** The back button. false if there is nothing to do: the app goes to the background */
    boolean back() {
        if (share.t != null || legal.open()) press("close"); else if (order.open || stick.open) press("up"); else if (depot.open) press(depot.sure ? "keep" : depot.one != null ? "up" : "close"); else if (list.marked != null) press("cancel"); else if (more) press("foldr"); else if (page != DRIVE) go(DRIVE); else return false;
        return true;
    }
    /** The app was left, or the share has been open for long */
    void leave() { if (share.t != null) press("close"); }
    void press(String name) {
        if (name.startsWith("map")) { int k = name.indexOf(':'); host.map(k < 0 ? name : name.substring(0, k), k < 0 ? "" : name.substring(k + 1)); return; }
        if (name.startsWith("open:")) { depot.pick(name.substring(5)); host.map("mapLook", ""); host.redraw(depot); return; }
        if (name.startsWith("area:")) { order.enter(name.substring(5)); host.redraw(order); return; }
        if (name.startsWith("tick:")) { Picker p = stick.open ? stick : order; p.tick(name.substring(5)); host.redraw(p); return; }
        int number = name.charAt(name.length() - 1) - '0';
        if (name.startsWith("tab")) { go(number); return; }
        if (name.startsWith("row")) {
            Trip t = list.all[Integer.parseInt(name.substring(3))]; if (list.marked == null) { chose = true; show(t); return; }
            Set<Long> m = new HashSet<>(list.marked); if (!m.remove(t.id)) m.add(t.id); mark(m); return;
        }
        if (name.startsWith("period")) { host.save("trend", String.valueOf(number)); trend.choose(number, now()); host.redraw(trend); return; }
        if (name.startsWith("into")) { host.map("mapInto", number == 0 ? "" : atlas.storages[number - 1].name); return; }
        if (name.startsWith("kind")) { share.kind(number); return; }
        if (name.startsWith("text")) { legal.show(number); host.redraw(legal); return; }
        switch (name) {
            case "in": case "out": host.save("zoom", String.valueOf(ground.step(name.equals("in") ? 1 : -1))); break;
            case "view": tools.mode = (tools.mode + 1) % 3; ground.mode(tools.mode); host.save("view", String.valueOf(tools.mode)); remap(); break;
            case "me": ground.follow(); break;
            case "whole": ground.seeWhole(); break;
            case "foldl": case "foldr": if (swap() && name.equals("foldr")) { more = !more; layout(); return; }          // this belongs to the time the panel is open, so it is not saved
                if (name.equals("foldl")) foldL = !foldL; else foldR = !foldR; host.save("fold", (foldL ? "l" : "") + (foldR ? "r" : "")); layout(); break;
            case "trip": { final boolean stop = v.on; host.ask(stop ? "stopTrip" : "startTrip", "", new Answer<String>() { @Override String read(String t) { return t; } @Override void got(String t) { if (stop && t.equals("1")) { v.note = Words.say("지난 기록에 저장했습니다", "Saved to History"); noted = 0; tell(state); } } }); break; }
            case "auto": rail.auto = numbers.auto = !rail.auto; host.save("auto", rail.auto ? "1" : "0"); host.redraw(rail); live(); break;
            case "idle": tools.idle = !tools.idle; host.save("idle", tools.idle ? "1" : "0"); break;
            case "trash": mark(new HashSet<>(Collections.singleton(list.picked.id))); return;                // starting with the one on the screen. More can be chosen in the list
            case "cancel": if (tools.sure) { tools.sure = false; break; } mark(null); return;
            case "every": { Set<Long> m = new HashSet<>(); if (!tools.every) for (Trip t : list.all) m.add(t.id); mark(m); return; }
            case "remove": if (!calm() || tools.marks < 1) return; if (tools.marks > 1 && !tools.sure) { tools.sure = true; asked = System.nanoTime() / 1000000; break; } remove(); return;
            case "more": limit += Trips.PAGE; stale = true; fresh(); return;
            case "share": share.open(list.picked); layout(); return;
            case "legal": legal.show(0); layout(); return;
            case "close": if (share.t == null && !legal.open()) depot.shut(); share.shut(); legal.shut(); layout(); return;
            case "store": if (page != MAP) go(MAP); depot.show(); layout(); host.map("mapLook", ""); return;
            case "stick": stick.show(); layout(); host.map("mapLook", ""); return;
            case "up": if (stick.open) { stick.clear(); layout(); return; } if (order.open) { if (order.up()) { host.redraw(order); return; } order.shut(); layout(); return; } depot.list(); host.redraw(depot); return;
            case "order": {
                order.show(); layout(); if (order.world != null) return;
                final World[] read = { null }; host.soon(new Runnable() { @Override public void run() { read[0] = host.world(); } }, new Runnable() { @Override public void run() { order.world = read[0]; remap(); } }); return;
            }
            case "get": host.map(stick.open ? "mapCopies" : "mapGets", (stick.open ? stick : order).take()); layout(); return;
            case "keep": depot.sure = false; host.redraw(depot); return;
            case "erase":
                if (!depot.sure) { depot.sure = true; asked = System.nanoTime() / 1000000; host.redraw(depot); return; }
                if (!calm()) return;
                String id = depot.one; depot.list(); host.map("mapDelete", id); host.redraw(depot); return;
            case "cover": share.cover(); return;
            case "again": share.start(); return;
            default: return;
        }
        changed(); host.redraw(tools);
    }
}
