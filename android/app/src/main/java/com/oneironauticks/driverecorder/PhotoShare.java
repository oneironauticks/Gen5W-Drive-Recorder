package com.oneironauticks.driverecorder;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Opens one file (photo or GPX) for a short time so that a phone on the car's hotspot can fetch it. Nothing goes over the internet. Does not depend on Android.
 * It listens only on the hotspot address, the URL contains a new 64-bit random number each time, and every other URL gets a 404. It closes on close() or when the time is up.
 */
public final class PhotoShare {
    static final int PORT = 18734;
    private final long openMs;
    private final Runnable seen;             // The phone has fetched the file
    private ServerSocket socket;
    private ExecutorService pool;
    private String url = "";

    public PhotoShare(long openMs, Runnable seen) { this.openMs = openMs; this.seen = seen; }

    /** Address of the car's hotspot. null if it is off. */
    public static InetAddress hotspot() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (InetAddress a : Collections.list(n.getInetAddresses())) if (n.isUp() && ours(n.getName(), a)) return a;
        } catch (IOException e) { /* below */ }
        return null;
    }
    /** the side that opens the hotspot is always no. 1 in its network (192.168.0.1 in this car). wlan1 is left out: a separate USB Wi-Fi adapter uses it to join another Wi-Fi */
    static boolean ours(String name, InetAddress a) { return a instanceof Inet4Address && a.isSiteLocalAddress() && a.getAddress()[3] == 1 && name.matches("(wlan|ap|softap|swlan).*") && !name.equals("wlan1"); }

    /** Opens the file and returns the URL. Closes the one opened before. */
    public synchronized String open(final byte[] file, final String name, InetAddress at) throws IOException {
        close();
        final String key = String.format("%016x", new SecureRandom().nextLong());
        final ServerSocket s = new ServerSocket();
        s.setReuseAddress(true);
        try { s.bind(new InetSocketAddress(at, PORT), 8); } catch (IOException busy) { try { s.bind(new InetSocketAddress(at, 0), 8); } catch (IOException e) { s.close(); throw e; } }
        final ExecutorService p = Executors.newFixedThreadPool(6);
        final long end = System.nanoTime() + openMs * 1000000;
        socket = s; pool = p;
        Thread t = new Thread("photo") {
            @Override public void run() {
                try {
                    for (long left; (left = (end - System.nanoTime()) / 1000000) > 0; ) {
                        s.setSoTimeout((int) left);
                        final Socket c = s.accept();
                        p.execute(new Runnable() { @Override public void run() { serve(c, key, file, name); } });
                    }
                } catch (IOException | RejectedExecutionException done) { /* closed, or the time is up */ }
                finally { try { s.close(); } catch (IOException e) { /* already closed */ } p.shutdown(); }
            }
        };
        t.setDaemon(true); t.start();
        return url = "http://" + at.getHostAddress() + ":" + s.getLocalPort() + "/" + key;
    }

    /** Closes only if it is the one opened at that URL, so that a late close does not close a newer one. */
    public synchronized void close(String only) { if (only.equals(url)) close(); }
    public synchronized void close() {
        if (socket == null) return;
        try { socket.close(); } catch (IOException e) { /* already closed */ }
        pool.shutdown(); socket = null;
    }

    private void serve(Socket c, String key, byte[] file, String name) {
        boolean gpx = name.endsWith(".gpx");
        try {
            c.setSoTimeout(5000);
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "US-ASCII"), 1024);
            StringBuilder first = new StringBuilder();
            for (int ch; (ch = r.read()) >= 0 && ch != '\n' && first.length() < 200; ) first.append((char) ch);
            String[] q = first.toString().trim().split(" ");
            String path = q.length > 1 && q[0].equals("GET") ? q[1] : "";
            for (int n = 0, line = 0, ch; n < 16384 && (ch = r.read()) >= 0; n++) { if (ch == '\n') { if (line == 0) break; line = 0; } else if (ch != '\r') line++; }      // headers are read and thrown away
            byte[] body = path.equals("/" + key) ? page(key, name) : path.equals("/" + key + (gpx ? ".gpx" : ".jpg")) ? file : null;
            OutputStream out = c.getOutputStream();
            out.write(((body == null ? "HTTP/1.1 404 Not Found" : "HTTP/1.1 200 OK\r\nContent-Type: " + (body != file ? "text/html; charset=utf-8" : gpx ? "application/gpx+xml\r\nContent-Disposition: attachment; filename=\"" + name + "\"" : "image/jpeg")) + "\r\nContent-Length: " + (body == null ? 0 : body.length)
                    + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
            if (body != null) out.write(body);
            out.flush();
            if (body == file) seen.run();
        } catch (IOException gone) { /* the phone hung up */ }
        finally { try { c.close(); } catch (IOException e) { /* already closed */ } }
    }

    private static byte[] page(String key, String name) throws IOException {
        boolean ko = Lang.ko();                  // language of the car
        String title = ko ? "주행 기록" : "Drive Recorder";
        return ("<!DOCTYPE html><html lang=\"" + (ko ? "ko" : "en") + "\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>" + title + "</title>"
                + "<style>body{margin:0;background:#10161f;color:#f3f6fa;font:17px/1.6 sans-serif;text-align:center}img{display:block;width:100%;max-width:1600px;margin:0 auto}p{margin:16px 20px}a{display:inline-block;margin-top:20px;padding:14px 32px;border-radius:28px;background:#7fd6cf;color:#10201f;font-weight:600;text-decoration:none}</style>"
                + (name.endsWith(".gpx") ? "<p style=\"margin-top:64px\">" + name + "</p><a href=\"/" + key + ".gpx\" download=\"" + name + "\">" + (ko ? "GPX 저장</a><p>저장한 파일은 지도나 운동 기록 앱에서 불러올 수 있습니다." : "Save GPX</a><p>Open the saved file in a map or workout app.") + "</p></html>"
                : "<img src=\"/" + key + ".jpg\" alt=\"" + title + "\"><a href=\"/" + key + ".jpg\" download=\"" + name + "\">" + (ko ? "사진 저장</a><p>아이폰은 사진을 길게 누르면 사진 앱에 저장할 수 있습니다." : "Save photo</a><p>On an iPhone, press and hold the photo to save it to Photos.") + "</p></html>")).getBytes("UTF-8");
    }
}
