package com.oneironauticks.driverecorder;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.IBinder;

/** The service that keeps the recording going while the screen is in the background or the navigation is showing. */
public class RecorderService extends Service {
    public static void start(Context c) { c.startService(new Intent(c, RecorderService.class)); }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        notice();
        Recorder.get(this).start();
        return START_STICKY;
    }
    private void notice() {
        Notification n = new Notification.Builder(this).setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle(getString(R.string.app)).setContentText(getString(R.string.ready)).setOngoing(true).setPriority(Notification.PRIORITY_MIN)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), 0)).build();
        startForeground(1, n);
    }
    /** the language of the car changed: the notification follows */
    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); notice(); }
    @Override public IBinder onBind(Intent i) { return null; }

    /** Gets automatic recording ready when the car is turned on. Does nothing if automatic recording was switched off on the screen. */
    public static class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { if (Recorder.get(c).auto()) RecorderService.start(c); }
    }
}
