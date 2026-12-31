package com.oneironauticks.driverecorder;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * Follows what the instrument cluster is told (Cluster) in the car's system log, and tells when the guidance changed. logcat hands over the lines of one stock program only, the one that sends these messages.
 * With limits also the lines of the stock map, for the way to the camera ahead. All its other lines are dropped at once.
 * It goes on while the screen is away, only less often: a phone may say nothing for minutes while the car stands, and the guidance has to be there when the screen opens.
 * Needs the permission READ_LOGS, which is given when the app is installed (post.sh).
 * While the box is on the screen, it also asks the package that guides for the turns after this one (Ahead). Most packages do not answer, and then nothing changes.
 */
abstract class ClusterLog extends Thread {
    private static final long SHOWN_MS = 200, AWAY_MS = 2000, AGAIN_MS = 60000;
    private static final long BURST_MS = 50;             // one update is several messages within a few hundredths of a second. They are shown together
    private static final long ASK_MS = 5000, WAIT_MS = 300, KNOWN_MS = 3 * ASK_MS;

    private final Cluster cluster = new Cluster();
    private String told = Cluster.OFF, limit = Cluster.FREE;
    private volatile Ahead ahead; private long asked, heard; private int calls;        // asked, heard = when, 0 = not yet
    ClusterLog(boolean limits) { super("guide"); cluster.limits = limits; }

    // All called on this thread
    abstract boolean shown();
    abstract int odometer();
    abstract boolean moving();
    abstract void told(String json);
    abstract void limit(String json);
    abstract void note(String line);
    abstract void ask();
    Process open() throws IOException { return new ProcessBuilder(command(cluster.limits)).redirectErrorStream(true).start(); }
    static String[] command(boolean limits) { return (limits ? "logcat -b system -b main -v raw -s MicomD:D ExSL:I" : "logcat -b system -v raw -s MicomD:D").split(" "); }

    @Override public void run() {
        try {
            for (boolean first = true; ; first = false) {
                String why;
                try { why = follow(open()); } catch (IOException | RuntimeException e) { why = e.toString(); }
                cluster.lost(); tell();
                if (first) note("guide: the log ended: " + why);
                sleep(AGAIN_MS);                         // logcat begins with the last minutes, so what is shown now comes back at once
            }
        } catch (InterruptedException e) { /* nobody interrupts it */ }
    }
    private String follow(Process p) throws IOException, InterruptedException {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"), 8192);
            for (String s; (s = r.readLine()) != null; ) {
                cluster.line(s); sleep(shown() ? SHOWN_MS : AWAY_MS);
                for (int i = 0; i < 4 && more(r); i++) sleep(BURST_MS);
                cluster.drove(odometer()); look(); tell();
            }
        } finally { p.destroy(); }
        return "logcat " + p.waitFor();
    }
    /** Reads what is there. true if some of it was about the route: the rest of that update may still be on its way */
    private boolean more(BufferedReader r) throws IOException {
        boolean route = false;
        for (String s; r.ready() && (s = r.readLine()) != null; ) route |= cluster.line(s);
        return route;
    }
    /** Asks at every new turn, and now and then because the route can change. A package that has just answered gets a moment to answer again, so that the box changes once and not twice */
    private synchronized void look() throws InterruptedException {
        long now = now(); if (cluster.fresh()) { ahead = null; asked = 0; }
        if (!shown() || !cluster.on() || asked != 0 && now - asked < ASK_MS) return;
        boolean known = heard != 0 && now - heard < KNOWN_MS; if (!known) ahead = null;
        asked = now; ask(); if (heard == 0 && ++calls == 5) note("guide: nobody tells the turns after this one");
        for (long left; known && ahead == null && (left = asked + WAIT_MS - now()) > 0; ) wait(left);
    }
    /** The answer to ask. Comes on another thread. null = it could not be read */
    final synchronized void answer(Ahead a) {
        if (a == null) return;
        if (heard == 0) note("guide: a package tells the turns after this one");
        ahead = a; heard = now(); notifyAll();
    }
    private static long now() { return System.nanoTime() / 1000000; }
    private void tell() {
        String s = cluster.now(ahead), l = cluster.limit(now(), moving()), news = cluster.news();
        if (!s.equals(told)) told(told = s);
        if (!l.equals(limit)) limit(limit = l);
        if (news != null) note("guide: " + news);
    }
}
