package com.oneironauticks.driverecorder;

import android.content.Context;
import android.util.Log;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Listens for the stock right panel (energy, music and so on; 640 of the 1920 wide screen). This car only lays the panel over the app: it neither shrinks the window nor tells the app.
 * Looks up com.hkmc.split.manager.SplitScreenManager of the framework, used by the stock apps, by name (confirmed on V040). It only listens and asks: request, set and add...Screen are never called.
 * In a car without it, or with changed firmware, it quietly counts as closed. In a car that shrinks the window, the window size tells (Stage).
 */
final class Split implements InvocationHandler {
    interface Ear { /** Called on any thread */ void heard(boolean open); }
    private static final String TAG = "Engine", STOCK = "com.hkmc.split.manager.SplitScreenManager";
    private final Ear ear;
    private Object manager, listener;                          // the stock manager holds it only weakly: if we let go, it disappears and the news stops
    private volatile int turns; private Boolean last;
    Split(Ear ear) { this.ear = ear; }

    /** Starts listening the first time, and after that asks for the current state (it may have changed while in the background). It asks another process, so call it on a background thread */
    synchronized void listen(Context c) {
        try {
            Class<?> stock = Class.forName(STOCK);
            if (manager == null) manager = stock.getMethod("getInstance", Context.class).invoke(null, c.getApplicationContext());
            if (manager == null) return;                       // the service is not there yet. Try again the next time the screen is visible
            if (listener == null) {
                Class<?> type = Class.forName(STOCK + "$SplitListener");
                Object l = Proxy.newProxyInstance(Split.class.getClassLoader(), new Class<?>[] { type }, this); stock.getMethod("addSplitListener", type).invoke(manager, l); listener = l;
            }
            int before = turns; boolean open = Boolean.TRUE.equals(stock.getMethod("isSplitScreenOn").invoke(manager));
            if (before == turns) tell(open);                   // if news came while asking, the news is right
        } catch (Throwable e) { if (last == null) { last = false; Log.i(TAG, "stock panel not known: " + (e.getCause() != null ? e.getCause() : e)); } }
    }
    synchronized void stop() {
        if (listener == null) return;
        try { Class<?> stock = Class.forName(STOCK); stock.getMethod("removeSplitListener", Class.forName(STOCK + "$SplitListener")).invoke(manager, listener); } catch (Throwable e) { Log.i(TAG, "stock panel listener not removed: " + e); }
        listener = manager = null;
    }
    private void tell(boolean open) {
        if (last == null || last != open) { last = open; Log.i(TAG, "stock panel " + (open ? "open" : "closed")); }
        ear.heard(open);
    }
    /** SplitListener: onChangeOnOff (opened), onChangePage, onChangeButton. The stock side compares it in a list, so it must answer equals too */
    @Override public Object invoke(Object me, Method m, Object[] a) {
        String n = m.getName();
        if (n.equals("onChangeOnOff") && a != null && a[0] instanceof Boolean) { turns++; tell((Boolean) a[0]); }
        return n.equals("equals") ? (Object) (me == a[0]) : n.equals("hashCode") ? (Object) System.identityHashCode(me) : n.equals("toString") ? "drive split listener" : null;
    }
}
