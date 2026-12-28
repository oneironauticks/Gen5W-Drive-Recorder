package com.oneironauticks.driverecorder;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** How much CPU each thread of this app used. One core is 100%, averages since the last call. Kept separate because the recorder's load line names only the top four. */
final class Threads {
    private final File tasks;
    private Map<String, Long> last = new HashMap<>();          // CPU used so far by each thread number (1/100 seconds)
    private long at;
    Threads(File tasks) { this.tasks = tasks; }

    /** null if there is nothing to compare with or it cannot be read */
    String line() { return line(System.nanoTime() / 1000000); }
    String line(long now) {
        File[] all = tasks.listFiles();
        if (all == null) return null;
        Map<String, Long> seen = new HashMap<>(); final Map<String, Long> used = new HashMap<>();
        for (File f : all) {
            String s = first(new File(f, "stat")); int open = s.indexOf('('), close = s.lastIndexOf(')');
            if (open < 0 || close < open) continue;                                 // a thread that ended in between
            String[] a = s.substring(close + 2).split(" "); long ticks = Long.parseLong(a[11]) + Long.parseLong(a[12]);
            Long was = last.get(f.getName()); seen.put(f.getName(), ticks);
            String name = s.substring(open + 1, close).replaceAll("[- :#@0-9]*[0-9][0-9a-f]*$", ""); Long sum = used.get(name);      // "GLThread 1234", "TileLoader-3"
            used.put(name, (sum == null ? 0 : sum) + ticks - (was == null ? 0 : was));
        }
        double core = (now - at) / 1000.0; boolean first = at == 0; last = seen; at = now;
        if (first || core <= 0) return null;
        List<String> names = new ArrayList<>(used.keySet());
        Collections.sort(names, new Comparator<String>() { @Override public int compare(String a, String b) { return Long.compare(used.get(b), used.get(a)); } });
        StringBuilder out = new StringBuilder("threads:");
        for (String n : names) { long tenth = Math.round(used.get(n) / core * 10); if (tenth > 0) out.append(out.length() > 8 ? ", " : " ").append(n).append(' ').append(tenth / 10).append('.').append(tenth % 10).append('%'); }
        return out.toString();
    }
    private static String first(File f) { try (BufferedReader r = new BufferedReader(new FileReader(f))) { String s = r.readLine(); return s == null ? "" : s; } catch (IOException e) { return ""; } }
}
