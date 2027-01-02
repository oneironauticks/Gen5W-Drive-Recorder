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

/**
 * Measures how much CPU and memory this app uses, from /proc. Covers every process of the app. guide = following the messages to the cluster (ClusterLog), with the logcat it started
 * Percentages count one core as 100%, and whole is the busy share of all cores of the car. All are averages since the last call.
 */
final class Load {
    private static final class Used { final String name, parent; final long ticks; Used(String n, String p, long t) { name = n; parent = p; ticks = t; } }

    private final File proc;
    private final String app;
    private Map<String, Long> last = new HashMap<>();        // CPU used so far by each process and thread
    private long lastAll, lastIdle;
    Load(File proc, String app) { this.proc = proc; this.app = app; }

    /** One line for the log. null if there is nothing to compare with or it cannot be read: recording goes on even if this cannot be measured. */
    String line() { try { return read(); } catch (RuntimeException e) { return null; } }
    private String read() {
        List<String> stat = lines(new File(proc, "stat"));
        File[] dirs = proc.listFiles();
        if (stat.isEmpty() || dirs == null) return null;
        String[] cpu = stat.get(0).split(" +");
        int cores = 0;
        for (String s : stat) if (s.matches("cpu[0-9].*")) cores++;
        long all = 0;
        for (int i = 1; i < 8; i++) all += Long.parseLong(cpu[i]);
        long idle = Long.parseLong(cpu[4]) + Long.parseLong(cpu[5]), passed = all - lastAll, rested = idle - lastIdle;
        boolean first = lastAll == 0;
        double core = passed / (double) Math.max(1, cores) / 100;       // 1% of one core
        Map<String, Long> now = new HashMap<>();
        List<Used> threads = new ArrayList<>();
        StringBuilder out = new StringBuilder(); String me = text(new File(proc, "self/stat")).split(" ")[0]; long guide = 0;
        for (File d : dirs) {
            if (!Character.isDigit(d.getName().charAt(0))) continue;
            String name = text(new File(d, "cmdline")).split("\0")[0].trim();
            boolean log = name.equals("logcat");
            if (!log && !name.equals(app) && !name.startsWith(app + ":")) continue;
            Used u = used(d, d.getName(), now);
            if (u != null && log && u.parent.equals(me)) guide += u.ticks;
            if (u == null || log) continue;
            out.append(name.equals(app) ? "app" : name.substring(app.length() + 1)).append(' ').append(Math.round(u.ticks / core)).append("% ").append(memory(d)).append(" MB, ");
            File[] tasks = new File(d, "task").listFiles();
            if (tasks != null) for (File t : tasks) { Used v = used(t, d.getName() + "/" + t.getName(), now); if (v != null && v.ticks > 0) threads.add(v); if (v != null && v.name.equals("guide")) guide += v.ticks; }
        }
        last = now; lastAll = all; lastIdle = idle;
        if (first || passed <= 0 || out.length() == 0) return null;
        if (guide > 0) out.append("guide ").append(Math.round(guide / core * 10) / 10.0).append("%, ");
        out.append("whole ").append(Math.round(100.0 * (passed - rested) / passed)).append("%, most:");
        Collections.sort(threads, new Comparator<Used>() { @Override public int compare(Used a, Used b) { return Long.compare(b.ticks, a.ticks); } });
        for (Used t : threads.subList(0, Math.min(4, threads.size()))) out.append(' ').append(t.name).append(' ').append(Math.round(t.ticks / core)).append('%');
        return out.toString();
    }

    /** CPU used since last time. Anything new since then is counted from its start. null if it has already ended. */
    private Used used(File dir, String key, Map<String, Long> now) {
        String s = text(new File(dir, "stat"));
        int open = s.indexOf('('), close = s.lastIndexOf(')');       // the name may contain spaces and brackets
        if (open < 0 || close < open) return null;
        String[] a = s.substring(close + 2).split(" ");
        long ticks = Long.parseLong(a[11]) + Long.parseLong(a[12]);
        now.put(key, ticks);
        Long before = last.get(key);
        return new Used(s.substring(open + 1, close).replace(' ', '_'), a[1], ticks - (before == null ? 0 : before));
    }
    /** size in RAM (MB). Includes what is shared with other apps */
    private static long memory(File dir) {
        String[] a = text(new File(dir, "statm")).trim().split(" ");
        return a.length < 2 ? 0 : Long.parseLong(a[1]) * 4096 / 1000000;
    }
    private static String text(File f) { List<String> l = lines(f); return l.isEmpty() ? "" : l.get(0); }
    private static List<String> lines(File f) {
        List<String> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new FileReader(f))) { for (String s; (s = r.readLine()) != null; ) out.add(s); }
        catch (IOException e) { /* a process that has just ended */ }
        return out;
    }
}
