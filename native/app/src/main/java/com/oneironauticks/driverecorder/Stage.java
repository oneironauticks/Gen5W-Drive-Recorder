package com.oneironauticks.driverecorder;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.OverScroller;

import org.json.JSONException;
import org.json.JSONObject;
import org.oscim.android.MapView;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** The window: the VTM map at the bottom, panels and screens above it (one Card for each Hud). Brings the signals of the recorder (Recorder) and the map downloads (MapUpdate) to the main thread and gives them to Deck. */
public abstract class Stage extends Activity implements Recorder.Listener, Deck.Host, StockNight.Listener {
    private static final String TAG = "Engine";
    private static final long LOOK_MS = 30000;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread worker; private Handler back;        // work that must not block the screen: the math of old routes, the altitude graph
    private final Threads threads = new Threads(new File("/proc/self/task"));
    private Recorder recorder; private SharedPreferences prefs; private StockNight mood;
    private MapView map; private Ground ground; private Deck deck;
    private FrameLayout root; private Card[] cards = {}; private Sender sender;
    /** when the stock right panel opens or closes, fit the screen to the width that is left */
    private final Split split = new Split(new Split.Ear() { @Override public void heard(final boolean open) { ui.post(new Runnable() { @Override public void run() { if (deck != null) deck.split(open); } }); } });
    private final Runnable panel = new Runnable() { @Override public void run() { split.listen(getApplication()); } };
    private long looked = -LOOK_MS;                       // when the recorder thread last looked for the map file
    private boolean seen;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setFormat(PixelFormat.TRANSLUCENT);       // so that the window does not flicker when the surface of the map (SurfaceView) comes in
        RecorderService.start(this);
        recorder = Recorder.get(this); prefs = getSharedPreferences("web", MODE_PRIVATE); mood = new StockNight(this); Units.now = Units.of(saved("unit", 0, 0, 3));
        worker = new HandlerThread("back-work"); worker.start(); back = new Handler(worker.getLooper());
        Ground.prepare();
        map = new MapView(this);
        Skin s = new Skin(getAssets(), mood.now());
        ground = new Ground(map.map(), new Trail.Work() { @Override public void run(Runnable heavy) { work(heavy, null); } }, new Ground.Eye() {
            @Override public void changed() { if (deck != null) deck.changed(); }
            @Override public void drawn() {                                     // Everything is open: from now on use only what the map and the stock apps leave over. This is when the saved drives are read
                Steps.at("first map tile"); calm = Process.THREAD_PRIORITY_BACKGROUND; Process.setThreadPriority(worker.getThreadId(), calm);
                ui.post(new Runnable() { @Override public void run() { deck.fresh(); ready.run(); } });
            }
            @Override public void opened() { if (maps != null) maps.ask("mapLook", ""); }       // a deleted map has given its space back only now
        });
        sender = new Sender(this, ui, new Runnable() { @Override public void run() { deck.leave(); } }, new Runnable() { @Override public void run() { deck.share.taken(); } });
        deck = new Deck(ground, this, s, saved("zoom", 17, Ground.MIN, Ground.MAX), saved("view", Ground.DEEP, 0, 2), prefs.getString("fold", ""), recorder.auto(), saved("trend", Slots.WEEK, 0, 2)); deck.tools.idle = recorder.idling();
        root = new FrameLayout(this) { @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); Log.i(TAG, "window " + w + " x " + h); if (w > 0 && h > 0) deck.size(w, h); } };
        root.addView(map); Card[] c = new Card[deck.all.length]; for (int i = 0; i < c.length; i++) root.addView(c[i] = new Card(this, deck.all[i], deck.all[i] != deck.tools && deck.all[i] != deck.speed && deck.all[i] != deck.state && deck.all[i] != deck.guide && deck.all[i] != deck.power)); cards = c;
        look(s);
        setContentView(root);
        ui.postDelayed(ready, 4000);                          // without a map there is no first map either
        Steps.at("window made");
    }
    private int saved(String key, int normal, int lo, int hi) { try { return Math.max(lo, Math.min(hi, Integer.parseInt(prefs.getString(key, "")))); } catch (NumberFormatException e) { return normal; } }

    @Override protected void onResume() {
        super.onResume();
        map.onResume();
        deck.valet(Privacy.valet(this)); arrange();
        mood.start(this); front = true; if (maps != null) maps.setListener(charts);
        recorder.setListener(this); recorder.resend(); deck.signal("trips", null, 0);       // a drive that ended in the background sent us no signal
        back.post(panel);
        ground.run(); ui.postDelayed(report, 60000);
    }
    @Override protected void onPause() {
        front = false; if (maps != null) maps.setListener(null);        // A running download goes on. Only telling the screen stops
        deck.leave(); recorder.setListener(null); mood.stop(); ui.removeCallbacks(report); report.run(); ui.removeCallbacks(report);
        map.onPause();
        super.onPause();
    }
    @Override protected void onDestroy() { ui.removeCallbacksAndMessages(null); sender.stop(); split.stop(); map.onDestroy(); worker.quit(); super.onDestroy(); }
    /** Language, or day and night, changed. The window is not made again */
    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); mood.onConfig(c); deck.speak(); if (front && maps != null) maps.setListener(charts); }          // the names on the map are fetched again in the new language
    @Override public void onBackPressed() { if (!deck.back()) moveTaskToBack(true); }          // To the background instead of closing: it is there at once when opened again

    // ---- day and night ----
    @Override public void onNight(boolean night) { if (deck.tools.s.night != night) look(new Skin(getAssets(), night)); }
    private void look(Skin s) {
        try { deck.look(s, s.read(s.night ? "map/dark.xml" : "map/light.xml")); }
        catch (IOException e) { throw new RuntimeException(e); }
        root.setBackgroundColor(s.night ? 0xff12111f : 0xffefedfb);           // Shown instead of the map in valet mode
    }

    // ---- from the recorder ----
    /** Called on the recorder thread */
    @Override public void onDrive(final String type, String json) {
        final JSONObject o;
        try { o = new JSONObject(json); } catch (JSONException e) { Log.w(TAG, type + " not read", e); return; }
        final long now = System.nanoTime() / 1000000;
        if (o.has("lat")) {
            spot = new double[] { o.optDouble("lat") / 1e6, o.optDouble("lon") / 1e6 };
            if (now - looked > LOOK_MS) { looked = now; find(spot); }            // now and then, look whether we have crossed a border
        }
        ui.post(new Runnable() { @Override public void run() {
            deck.signal(type, o, System.nanoTime() / 1000000);
            if (!seen && type.equals("pos")) { seen = true; Steps.at("first position"); }
        } });
    }

    /** Finds the map files and gives them to the map. Not called on the screen thread. The recorder thread and the map thread both call it, so one at a time: an answer found earlier must not arrive later */
    private synchronized void find(double[] at) {
        MapTiles t = MapTiles.get(getApplication()); final List<File> all = t.maps(); final boolean here = t.covers(at[0], at[1]);
        StringBuilder b = new StringBuilder(); for (File f : all) b.append(f).append(' ').append(f.lastModified()).append('\n');
        final String made = b.toString(); ui.post(new Runnable() { @Override public void run() { deck.map(all, made, here); } });
    }

    // ---- from the map downloads ----
    private MapUpdate maps; private boolean front, asked; private volatile double[] spot;          // spot = the last position heard
    /** Map downloads are prepared after the first map is shown: no file reading or networking is added while opening. A background thread makes it */
    private final Runnable ready = new Runnable() { @Override public void run() {
        if (asked) return;
        asked = true; final MapUpdate[] made = { null };
        work(new Runnable() { @Override public void run() { made[0] = MapUpdate.get(getApplication()); } }, new Runnable() { @Override public void run() { maps = made[0]; if (front) maps.setListener(charts); } });
    } };
    /** Called on the map thread (on the download thread during a download). Unpacks it there and gives the screen thread only the finished result */
    private final MapUpdate.Listener charts = new MapUpdate.Listener() {
        private String file = "";
        @Override public synchronized void onMap(String json) {
            final Atlas m;
            try { m = new Atlas(new JSONObject(json)); } catch (JSONException e) { Log.w(TAG, "map not read", e); return; }
            if (!m.file().equals(file) && (spot != null || m.placed)) { if (file.isEmpty()) Steps.at("map known"); file = m.file(); find(spot != null ? spot : new double[] { m.lat, m.lon }); }       // a new download or another country: go to that map at once
            ui.post(new Runnable() { @Override public void run() { deck.atlas(m); } });
        }
    };

    // ---- from the screens (Deck) ----
    @Override public void map(String what, String arg) { ready.run(); if (maps != null) maps.ask(what, arg); }
    @Override public World world() { return new World(getApplication()); }
    @Override public void redraw(Hud h) { for (Card c : cards) if (h == null || c.hud == h) c.invalidate(); }
    @Override public void work(final Runnable heavy, final Runnable then) { back.post(new Runnable() { @Override public void run() { heavy.run(); if (then != null) ui.post(then); } }); }
    private volatile int calm = Process.THREAD_PRIORITY_DEFAULT;
    @Override public void soon(final Runnable heavy, Runnable then) { work(new Runnable() { @Override public void run() { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT); try { heavy.run(); } finally { Process.setThreadPriority(calm); } } }, then); }
    private Saved books;                                      // used only on background threads
    @Override public <T> void ask(String what, final String arg, final Deck.Answer<T> a) {
        if (what.equals("trips")) {                           // A background thread reads the list. The recorder does only the work of the drive
            final AtomicReference<T> it = new AtomicReference<>();
            soon(new Runnable() { @Override public void run() { if (books == null) books = new Saved(getApplication()); it.set(a.read(books.book(Integer.parseInt(arg)))); } }, new Runnable() { @Override public void run() { a.got(it.get()); } });
            return;
        }
        if (what.equals("delete")) {                          // "number,start time"
            final String[] one = arg.split(",");
            soon(new Runnable() { @Override public void run() { Saved.forget(getApplication(), Long.parseLong(one[1])); } }, new Runnable() { @Override public void run() { tell("delete", one[0], a); } });
            return;
        }
        tell(what, arg, a);
    }
    private <T> void tell(String what, String arg, final Deck.Answer<T> a) {
        recorder.ask(what, arg, new Recorder.Reply() { @Override public void done(String text) { final T it = a.read(text); ui.post(new Runnable() { @Override public void run() { a.got(it); } }); } });
    }
    @Override public Share.Way way() { return sender; }
    @Override public void save(String key, String value) { prefs.edit().putString(key, value).apply(); }
    private final Runnable later = new Runnable() { @Override public void run() { arrange(); } };
    @Override public void arrange() {
        if (cards.length == 0) return;
        if (root.isInLayout()) { ui.removeCallbacks(later); ui.post(later); return; }       // places cannot be changed while they are being measured
        map.setVisibility(deck.v.valetOn ? View.INVISIBLE : View.VISIBLE);                  // left alone while another screen covers it: hiding it would throw away all the map data on the chip
        for (Card c : cards) {
            Hud h = c.hud; FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) c.getLayoutParams(); int x = Math.round(h.x), y = Math.round(h.y), wide = Math.round(h.w), high = Math.round(h.h);
            if (p.leftMargin != x || p.topMargin != y || p.width != wide || p.height != high) { p = new FrameLayout.LayoutParams(wide, high, Gravity.LEFT | Gravity.TOP); p.setMargins(x, y, 0, 0); c.setLayoutParams(p); }
            c.setVisibility(h.on ? View.VISIBLE : View.GONE);
        }
    }

    private final Runnable report = new Runnable() { @Override public void run() { Log.i(TAG, ground.report()); String s = threads.line(); if (s != null) Log.i(TAG, s); ui.postDelayed(this, 60000); } };

    /** A window for one Hud. Touches outside the buttons go to the map below (blocked if solid). Tells apart pressing, sliding (list) and scrubbing (efficiency graph) */
    private static final class Card extends View {
        private final Hud hud; private final boolean solid; private final int slop, least;
        private final OverScroller roll; private VelocityTracker pace; private float downY, lastY; private int grab, rolled; private boolean sliding;
        Card(Context c, Hud h, boolean solid) { super(c); hud = h; this.solid = solid; slop = ViewConfiguration.get(c).getScaledTouchSlop(); least = ViewConfiguration.get(c).getScaledMinimumFlingVelocity(); roll = new OverScroller(c); setVisibility(GONE); }
        @Override protected void onDraw(Canvas c) { hud.draw(c); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY(); String on = hud.hit(x, y), was = hud.pressed;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (on == null && !solid) return false;
                    grab = hud.grab(x, y); sliding = !roll.isFinished(); roll.abortAnimation(); downY = lastY = y;       // pressing a list that is gliding only stops it
                    if (grab == Hud.SCROLL) pace = VelocityTracker.obtain(); if (grab == Hud.RUB) hud.rub(x);
                    if (!sliding) hud.pressed = on;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (grab == Hud.RUB) { hud.rub(x); break; }
                    if (grab == Hud.SCROLL && !sliding && Math.abs(y - downY) > slop) { sliding = true; lastY = y; }
                    if (sliding) { hud.pressed = null; if (grab == Hud.SCROLL && hud.scroll(lastY - y)) invalidate(); lastY = y; } else if (was != null && !was.equals(on)) hud.pressed = null;
                    break;
                case MotionEvent.ACTION_UP:
                    hud.pressed = null;
                    if (sliding && pace != null) { pace.addMovement(e); pace.computeCurrentVelocity(1000); int v = (int) -pace.getYVelocity(); if (Math.abs(v) > least) { rolled = 0; roll.fling(0, 0, 0, v, 0, 0, -1000000, 1000000); postInvalidateOnAnimation(); } }
                    else if (was != null && was.equals(on)) ((Stage) getContext()).deck.press(on);
                    break;
                case MotionEvent.ACTION_CANCEL: hud.pressed = null; break;
                default: return true;
            }
            if (pace != null) { if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) { pace.recycle(); pace = null; } else pace.addMovement(e); }
            if (was == null ? hud.pressed != null : !was.equals(hud.pressed)) invalidate();
            return true;
        }
        @Override public void computeScroll() {
            if (!roll.computeScrollOffset()) return;
            int now = roll.getCurrY(); if (now != rolled && !hud.scroll(now - rolled)) roll.abortAnimation(); rolled = now;
            postInvalidateOnAnimation();
        }
    }
}
