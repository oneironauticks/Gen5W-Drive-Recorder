package com.oneironauticks.driverecorder;

import java.util.Calendar;

/** The text on the screen. Everything except Korean is English. */
final class Words {
    private Words() { }
    static String say(String ko, String en) { return Lang.ko() ? ko : en; }

    static String time(double sec) {
        long s = Math.max(0, Math.round(sec)), h = s / 3600, m = s / 60 % 60;
        if (Lang.ko()) return h > 0 ? h + "시간 " + m + "분" : m > 0 ? m + "분" : s + "초";
        return h > 0 ? h + " h " + m + " min" : m > 0 ? m + " min" : s + " s";
    }
    /** "excluding 44 s stopped, 5 min parked". If idling counts, the time in P is still not driving time, but it is in the efficiency */
    static String rests(Trip v) {
        double parked = Math.max(0, v.sec - v.driving); StringBuilder b = new StringBuilder();
        if (v.driving > 0) b.append(say("정차 ", "Stopped ")).append(time(Math.max(0, v.driving - v.moving)));
        if (v.idle) b.append(b.length() > 0 ? ", " : "").append(v.gear && parked >= 60 ? say("공회전 " + time(parked) + "(전비에 포함)", (b.length() > 0 ? "e" : "E") + "fficiency includes " + time(parked) + " of idling") : say("전비에 공회전 포함", (b.length() > 0 ? "e" : "E") + "fficiency includes idling"));
        else if (v.gear && parked >= 60) b.append(b.length() > 0 ? ", " : "").append(say("주차 " + time(parked) + " 제외", "parked " + time(parked) + " (not counted)"));
        else if (!v.gear && v.driving > 0) b.append(b.length() > 0 ? ", " : "").append(say("기어 정보 없음", "no gear signal"));
        return b.toString();
    }
    /** The title over the efficiency of a past drive: the number of the cluster, or the one worked out here. t = null for this drive */
    static String efficiency(Trip t) { return t == null || Double.isNaN(t.efficiency()) ? say("전비", "Efficiency") : t.car ? say("계기판 전비", "From cluster") : say("앱 계산 전비", "From app"); }
    /** The same on the shared photo, where there is room and whoever gets it does not know the screen */
    static String shared(Trip t) { return Lang.ko() || Double.isNaN(t.efficiency()) ? efficiency(t) : t.car ? "Efficiency (cluster)" : "Efficiency (app)"; }
    /** "22:41 arrival", or how long it still takes. "" if the guidance does not say */
    static String arrival(Turn t) {
        if (t.arrive >= 0) { String at = t.arrive / 60 + (t.arrive % 60 < 10 ? ":0" : ":") + t.arrive % 60; return say(at + " 도착", "ETA " + at); }
        return t.left < 0 ? "" : say(time(t.left * 60) + " 남음", time(t.left * 60) + " left");
    }
    // ---- dates ----
    private static final String WEEK = "일월화수목금토"; private static final String[] DAYS = { "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday" }, MONTHS = { "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec" };
    private static Calendar at(long ms) { Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms); return c; }
    private static int date(Calendar c) { return c.get(Calendar.DAY_OF_MONTH); }
    private static char week(Calendar c) { return WEEK.charAt(c.get(Calendar.DAY_OF_WEEK) - 1); }
    private static String day3(Calendar c) { return DAYS[c.get(Calendar.DAY_OF_WEEK) - 1].substring(0, 3); }
    private static String month(Calendar c) { return Lang.ko() ? c.get(Calendar.MONTH) + 1 + "월" : MONTHS[c.get(Calendar.MONTH)]; }
    static String clock(long ms) { Calendar c = at(ms); int m = c.get(Calendar.MINUTE); return c.get(Calendar.HOUR_OF_DAY) + (m < 10 ? ":0" : ":") + m; }
    static String month(long ms) { return month(at(ms)); }
    static String date(long ms) { return String.valueOf(date(at(ms))); }
    /** "Mon, Aug 3" (month 8, day 3) */
    static String day(long ms) { Calendar c = at(ms); return Lang.ko() ? month(c) + " " + date(c) + "일 (" + week(c) + ")" : day3(c) + ", " + month(c) + " " + date(c); }
    static String weekday(long ms) { Calendar c = at(ms); return Lang.ko() ? week(c) + "요일" : DAYS[c.get(Calendar.DAY_OF_WEEK) - 1]; }
    /** "Aug 3, 2026" (month 8) */
    static String full(long ms) { Calendar c = at(ms); return Lang.ko() ? c.get(Calendar.YEAR) + "년 " + month(c) + " " + date(c) + "일" : month(c) + " " + date(c) + ", " + c.get(Calendar.YEAR); }
    static String monthYear(long ms) { Calendar c = at(ms); return Lang.ko() ? c.get(Calendar.YEAR) + "년 " + month(c) : month(c) + " " + c.get(Calendar.YEAR); }
    /** dates below the graph */
    static String tick(long ms, int period) { Calendar c = at(ms); return period == Slots.YEAR ? month(c) : period == Slots.MONTH ? c.get(Calendar.MONTH) + 1 + "/" + date(c) : Lang.ko() ? date(c) + "일 (" + week(c) + ")" : day3(c) + " " + date(c); }

    // ---- efficiency ----
    static String[] periods() { return Lang.ko() ? new String[] { "주간", "월간", "연간" } : new String[] { "Week", "Month", "Year" }; }
    static String span(int period) { return Lang.ko() ? new String[] { "7일", "30일", "12달" }[period] : new String[] { "7 days", "30 days", "12 months" }[period]; }
    /** by = in steps of 0.1 of the unit shown. With kWh/100km a higher number is not better, so it says more or less used */
    static String than(int period, long by) {
        String s = span(period), n = Hud.fixed(Math.abs(by) / 10.0, 1);
        if (by != 0 && Units.now == Units.PER_100) return say("그 전 " + s + "보다 " + n + (by > 0 ? " 더 씀" : " 덜 씀"), n + (by > 0 ? " more" : " less") + " than previous " + s);
        return by == 0 ? say("그 전 " + s + "과 같음", "Same as the previous " + s) : say("그 전 " + s + "보다 " + n + (by > 0 ? " 높음" : " 낮음"), n + (by > 0 ? " above" : " below") + " previous " + s);
    }

    /** What is going on now. "" if there is nothing to tell */
    static String state(Live v) {
        if (v.note != null && !v.on) return v.note;
        if (v.unsaved) return say("저장공간이 부족해 저장하지 못하는 중", "Storage full, not saving");
        if (!Double.isNaN(v.charge)) return say("충전 중", "Charging");
        if (!v.heard) return say("연결 중", "Connecting");
        if (!v.fix) return say("GPS 신호를 기다리는 중", "Waiting for GPS");
        if (v.guess) return say("GPS 없음, 위치를 계산해 기록 중", "No GPS, estimating position");
        return v.on && v.parked ? say("주차 중", "Parked") : "";          // that it is recording is on the record button and on the menu
    }
    /** The camera ahead. What the stock map means by the other kinds is not known, so they are just a camera */
    static String camera(int kind) { return kind == Cluster.SECTION || kind == Cluster.INSIDE ? say("구간단속", "Avg. speed check") : kind == Live.SPEED ? say("과속 단속", "Speed camera") : kind == Live.BOTH ? say("신호·과속", "Red light and speed") : kind == Live.LIGHT ? say("신호 단속", "Red light camera") : say("단속", "Camera"); }
    /** How far the camera is, or what is left of the section */
    static String away(Live v) { return v.camera == Cluster.INSIDE && !v.away.isEmpty() ? v.away + say(" 남음", " left") : v.away; }
    static String[] uses() { return Lang.ko() ? new String[] { "구동계", "공조", "전장", "배터리 케어" } : new String[] { "Drive", "Climate", "Devices", "Battery" }; }
    static String view(int mode) { return mode == Ground.NORTH ? say("북쪽 위", "North up") : mode == Ground.AHEAD ? say("진행 방향", "Heading up") : "3D"; }
}
