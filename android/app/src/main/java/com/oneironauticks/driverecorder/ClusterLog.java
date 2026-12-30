package com.oneironauticks.driverecorder;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * Follows what the instrument cluster is told (Cluster) in the car's system log, and tells when the guidance changed. logcat hands over the lines of one stock program only, the one that sends these messages.
 * It goes on while the screen is away, only less often: a phone may say nothing for minutes while the car stands, and the guidance has to be there when the screen opens.
 * Needs the permission READ_LOGS, which is given when the app is installed (post.sh).
 */
abstract class ClusterLog extends Thread {
    private static final long SHOWN_MS = 200, AWAY_MS = 2000, AGAIN_MS = 60000;
    private static final long BURST_MS = 50;             // one update is several messages within a few hundredths of a second. They are shown together

    private final Cluster cluster = new Cluster();
    private String told = Cluster.OFF;
    ClusterLog() { super("guide"); }

    // All called on this thread
    abstract boolean shown();
    abstract int odometer();
    abstract void told(String json);
    abstract void note(String line);
    Process open() throws IOException { return new ProcessBuilder("logcat", "-b", "system", "-v", "raw", "-s", "MicomD:D").redirectErrorStream(true).start(); }

    @Override public void run() {
        try {
            for (boolean first = true; ; first = false) {
                String why;
                try { why = follow(open()); } catch (IOException | RuntimeException e) { why = e.toString(); }
                cluster.over(); tell();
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
                cluster.drove(odometer()); tell();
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
    private void tell() {
        String s = cluster.now(), news = cluster.news();
        if (!s.equals(told)) told(told = s);
        if (news != null) note("guide: " + news);
    }
}
