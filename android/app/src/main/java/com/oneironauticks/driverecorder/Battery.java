package com.oneironauticks.driverecorder;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;

/**
 * The recorder's end of BatteryService: has it listen while a drive is recorded and holds the numbers it tells. Everything runs on the recorder's thread, except for the two calls of ServiceConnection.
 * If the service stops telling while it is one of the listeners, its process is ended, so that the stock daemon does not wait for it. The drive goes on with the car's counters alone.
 */
abstract class Battery implements ServiceConnection, Handler.Callback, Runnable {
    private static final long CHECK_MS = 500;
    private static final int QUIET = 3;            // checks in a row without a word. It tells twice a second

    private final Context app;
    private final Handler rec;
    private final Messenger mine;
    private boolean on;
    private int pid, quiet;                        // the process that is listening now, 0 if none is
    private double[] fresh, last;                  // told and not taken yet / the latest in this drive

    Battery(Context c, Looper l) { app = c; rec = new Handler(l, this); mine = new Messenger(rec); }
    /** One line for the log */
    abstract void note(String line);

    void start() {
        if (on) return;
        last = null; quiet = 0;
        on = app.bindService(new Intent(app, BatteryService.class), this, Context.BIND_AUTO_CREATE);
        rec.postDelayed(this, CHECK_MS);
    }
    void stop() {
        rec.removeCallbacks(this);
        if (on) app.unbindService(this);
        on = false; pid = 0; fresh = null;
    }
    /** The numbers (places in BatteryMeter) told since the last call, or null */
    double[] take() { double[] b = fresh; fresh = null; return b; }

    @Override public void onServiceConnected(ComponentName n, IBinder b) {
        Message m = Message.obtain(); m.replyTo = mine;
        try { new Messenger(b).send(m); } catch (RemoteException e) { /* it is gone again: Android calls once more when it is back */ }
    }
    /** Its process went down. Android starts it again and calls onServiceConnected */
    @Override public void onServiceDisconnected(ComponentName n) { rec.post(new Runnable() { @Override public void run() { pid = 0; note("battery: the listener went down"); } }); }

    @Override public boolean handleMessage(Message m) {
        if (!on) return true;
        fresh = m.getData().getDoubleArray("now"); String news = m.getData().getString("news");
        quiet = 0; pid = fresh == null ? 0 : m.arg1;
        if (fresh != null) last = fresh;
        if (news != null) note("battery: " + news); else if (fresh == null) stop();
        return true;
    }
    @Override public void run() {
        if (pid != 0 && ++quiet > QUIET) { note("battery: the listener hangs, ended"); Process.killProcess(pid); stop(); }
        else rec.postDelayed(this, CHECK_MS);
    }

    /** What was heard last in this drive, and how well the stream came in */
    String report() {
        double[] b = last;
        if (b == null) return "battery not heard";
        return "battery " + b[BatteryMeter.VOLTS] + " V " + b[BatteryMeter.AMPS] + " A " + b[BatteryMeter.SOC] + " % " + b[BatteryMeter.TOTAL] + " kWh in all, heard for " + Math.round(b[BatteryMeter.SECONDS]) + " s: current every " + Math.round(b[BatteryMeter.SECONDS] * 1000 / Math.max(1, b[BatteryMeter.TIMES])) + " ms, at most "
                + Math.round(b[BatteryMeter.LONGEST]) + ", " + Math.round(b[BatteryMeter.FRAMES] / Math.max(1, b[BatteryMeter.SECONDS])) + " frames per s, at most " + Math.round(b[BatteryMeter.WAITED]) + " waiting";
    }
}
