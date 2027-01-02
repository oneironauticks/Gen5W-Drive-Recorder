package com.oneironauticks.driverecorder;

import android.app.Service;
import android.content.Intent;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Handler;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

/**
 * Listens to the battery (BatteryMeter) while a drive is recorded and tells the recorder (Battery) what it hears.
 * It has a process of its own (AndroidManifest): the stock daemon waits for a slow listener, and here no map and no recording can hold this one up. When the process ends, the system closes the socket.
 */
public class BatteryService extends Service implements Handler.Callback {
    private static final File DAEMON = new File("/system/bin/hscand");
    /** SHA-256 of the daemon this is written for. It hands the whole stream to every listener and reads nothing from them. Another one may not, so that one is left alone */
    private static final String KNOWN = "04ad3867bfc4a7382c5c5fb5430916bcaa1646ab5cb78eacfdef6a3c72116f0f";
    private Thread ear;

    @Override public IBinder onBind(Intent i) { return new Messenger(new Handler(this)).getBinder(); }

    /** The recorder's first message says where to send the numbers. Listening begins with it */
    @Override public boolean handleMessage(Message m) {
        if (ear != null || m.replyTo == null) return true;
        final Messenger to = m.replyTo;
        final BatteryMeter meter = new BatteryMeter() {
            @Override InputStream join() throws IOException {
                if (!KNOWN.equals(hash(DAEMON))) { tell(null, "not listening: another daemon"); return null; }
                LocalSocket s = new LocalSocket();
                s.connect(new LocalSocketAddress("hscan_mux"));
                return s.getInputStream();
            }
            @Override void tell(double[] now, String news) {
                Message m = Message.obtain();
                m.arg1 = Process.myPid(); m.getData().putDoubleArray("now", now); m.getData().putString("news", news);
                try { to.send(m); } catch (RemoteException e) { Process.killProcess(Process.myPid()); }         // the recorder is gone
            }
            @Override long clock() { return SystemClock.elapsedRealtime(); }
            @Override void nap(long ms) throws InterruptedException { Thread.sleep(ms); }
        };
        ear = new Thread("listen") { @Override public void run() { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY); meter.run(); } };
        ear.start();
        return true;
    }

    /** The recording ended, or the recorder is gone */
    @Override public void onDestroy() { Process.killProcess(Process.myPid()); }

    static String hash(File f) throws IOException {
        byte[] b = new byte[(int) f.length()];
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) { in.readFully(b); }
        try { return String.format("%064x", new BigInteger(1, MessageDigest.getInstance("SHA-256").digest(b))); } catch (GeneralSecurityException e) { throw new IOException(e); }
    }
}
