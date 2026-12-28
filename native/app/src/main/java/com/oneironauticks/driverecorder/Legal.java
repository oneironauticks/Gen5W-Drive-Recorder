package com.oneironauticks.driverecorder;

import android.graphics.Canvas;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Open-source licenses, opened with the button on the map screen. The chosen text on the left, the list of texts on the right. Shows the notices of the repository as the build put them into the app (assets/legal). A background thread reads them and breaks the lines */
final class Legal extends Blank {
    private static final String[] FILE = { "legal/THIRD_PARTY_NOTICES.md", "legal/LICENSE", "legal/licenses/LGPL-3.0.txt", "legal/licenses/GPL-3.0.txt", "legal/licenses/Apache-2.0.txt", "fonts/OFL.txt" };
    private static String[] names() { return new String[] { Words.say("오픈소스 고지", "Notices"), "MIT", "LGPL 3.0", "GPL 3.0", "Apache 2.0", "SIL OFL 1.1" }; }
    private static String[] about() { return Lang.ko() ? new String[] { "전체 목록", "이 앱의 코드", "VTM, Mapsforge", "LGPL의 바탕", "AndroidSVG 등", "글꼴" } : new String[] { "Full list", "This app's code", "VTM, Mapsforge", "Base of the LGPL", "AndroidSVG and others", "Font" }; }
    static String title() { return Words.say("오픈소스 라이선스", "Open-source licenses"); }

    /** body, name in the list, title, blank line */
    static final int BODY = 0, ITEM = 1, HEADING = 2, GAP = 3;
    private static final float[] SIZE = { 20, 22, 28, 0 }, TALL = { 30, 34, 58, 14 }, BASE = { 22, 25, 42, 0 }; private static final int[] WEIGHT = { Skin.PLAIN, Skin.MEDIUM, Skin.BOLD, Skin.PLAIN };
    static final class Line { final int look; final String text; float y; Line(int look, String text) { this.look = look; this.text = text; } }

    private static final int HEAD = 126, PAD = 36, TOP = 18;
    private final Deck.Host host;
    private int doc = -1, asked, laid; private List<Line> lines; private float all, at;        // laid = width the lines were broken for, all = height of the text, at = how far it is scrolled
    Legal(Skin s, Live v, Deck.Host host) { super(s, v); this.host = host; }

    boolean open() { return doc >= 0; }
    void shut() { doc = -1; asked++; lines = null; laid = 0; }
    /** Shows this text from the start */
    void show(int k) { if (k == doc) return; doc = k; lines = null; laid = 0; at = 0; fit(); }
    private int panel() { return w < SLIM ? 500 : 556; }
    private float side() { return w - panel() - edge(w); }
    /** The place is set. If the width changed, the lines are broken again and it stays about where it was being read */
    void fit() {
        final int wide = (int) (side() - 12 - left - 2 * PAD); if (!open() || !on || wide == laid) return;
        laid = wide; final int mine = ++asked, k = doc; final Skin files = s; final List<Line> made = new ArrayList<>(); final float[] end = { 0 };
        host.soon(new Runnable() { @Override public void run() {
            List<Line> parts; try { parts = parts(files.read(FILE[k]), k == 0); } catch (IOException e) { parts = new ArrayList<>(); parts.add(new Line(BODY, Words.say("글을 읽지 못했습니다", "The text could not be read"))); }
            Skin own = new Skin(null, files.night);                                              // does not share a brush with the screen thread
            for (Line p : parts) for (String t : p.look == GAP ? new String[] { "" } : own.wrap(p.text, SIZE[p.look], WEIGHT[p.look], wide)) { Line l = new Line(p.look, t); l.y = end[0]; end[0] += TALL[p.look]; made.add(l); }
        } }, new Runnable() { @Override public void run() {
            if (mine != asked) return;
            if (all > 0 && at > 0) at *= end[0] / all; lines = made; all = end[0]; host.redraw(Legal.this);
        } });
    }

    private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)\\]\\(([^)]*)\\)"), POINT = Pattern.compile("(\\d{1,2}\\.|\\(?[a-z]\\)|\\*) .*"), RULE = Pattern.compile("[-=]{4,}");
    /** The text as paragraphs. The notices (marked) are markdown, so titles, tables and links are unpacked; in the full licenses, lines broken by hand are joined again */
    static List<Line> parts(String text, boolean marked) {
        List<Line> a = new ArrayList<>(); String[] l = text.replace("\r", "").split("\n"); boolean raw = !marked, more = false;           // more = the line before was broken because it was long
        for (int i = 0; i < l.length; i++) {
            String t = l[i].trim().replaceAll("\\s+", " "); boolean on = more; more = false;
            if (marked && t.startsWith("```")) { raw = !raw; continue; }
            int last = a.size() - 1;
            if (t.isEmpty() || RULE.matcher(t).matches()) { if (last >= 0 && a.get(last).look != GAP && a.get(last).look != HEADING) a.add(new Line(GAP, "")); continue; }
            if (raw) { more = t.length() >= 50; if (on && !POINT.matcher(t).matches()) a.set(last, new Line(BODY, a.get(last).text + " " + t)); else a.add(new Line(BODY, t)); continue; }
            if (t.startsWith("#")) { a.add(new Line(HEADING, t.substring(t.indexOf(' ') + 1))); continue; }
            if (!t.startsWith("|")) { a.add(new Line(BODY, plain(t.startsWith("- ") ? t.substring(2) : t, "$1 ($2)"))); continue; }
            if (t.startsWith("|--") || i + 1 < l.length && l[i + 1].startsWith("|--")) continue;                // head of the table
            String[] cell = t.substring(1).split("\\|"); Matcher m = LINK.matcher(cell[0]); StringBuilder b = new StringBuilder();
            for (int k = 1; k < cell.length; k++) if (!cell[k].trim().isEmpty()) b.append(b.length() > 0 ? ", " : "").append(plain(cell[k].trim(), "$2"));
            if (m.find()) b.append(", ").append(m.group(2));
            a.add(new Line(ITEM, plain(cell[0].trim(), "$1"))); a.add(new Line(BODY, b.toString())); a.add(new Line(GAP, ""));
        }
        return a;
    }
    /** Links as text. Only outside addresses stay, in the form web: they cannot be pressed in the car, so they must be readable */
    private static String plain(String t, String web) {
        Matcher m = LINK.matcher(t.replace("`", "")); StringBuffer b = new StringBuffer(); while (m.find()) m.appendReplacement(b, m.group(2).startsWith("http") ? web : "$1"); return m.appendTail(b).toString();
    }

    @Override int grab(float x, float y) { return x < side() - 12 ? SCROLL : TAP; }
    private float end() { return lines == null ? 0 : Math.max(0, all + 2 * TOP - (h - 2 * EDGE)); }
    @Override boolean scroll(float d) { float was = at; at = Math.max(0, Math.min(end(), at + d)); return at != was; }

    @Override void stamp(Canvas c, float w, float h) { panel(c, w, h, HEAD); }
    @Override void paint(Canvas c) {
        back(c); if (!open()) return;
        float x = side(), tall = h - 2 * EDGE, wide = x - 12 - left; int panel = panel(); s.sheet(c, left, EDGE, wide, tall, 36);
        if (lines != null) {
            at = Math.min(at, end()); c.save(); c.clipRect(left, EDGE + 8, left + wide, h - EDGE - 8);
            for (Line l : lines) { float y = EDGE + TOP + l.y - at; if (y > h) break; if (y > -60 && l.look != GAP) s.text(c, l.text, left + PAD, y + BASE[l.look], SIZE[l.look], WEIGHT[l.look], l.look == BODY ? s.line1 : s.title); }
            c.restore();
            if (end() > 0) { float room = tall - 48, thumb = Math.max(48, room * tall / (all + 2 * TOP)); s.box(c, left + wide - 16, EDGE + 24 + (room - thumb) * at / end(), 6, thumb, 3, s.track); }
        }
        plate(c, x, EDGE, panel, (int) tall, ""); String[] name = names(), about = about();
        s.text(c, title(), x + 28, EDGE + 37, 20, Skin.MEDIUM, 0xffffffff); s.text(c, name[doc], x + 28, EDGE + 96, 36, Skin.BOLD, 0xffffffff);
        pill(c, "close", Words.say("닫기", "Close"), x + panel - 28, EDGE + 54, 0x2bffffff, 0xffffffff);
        float y = EDGE + HEAD + 12, row = (tall - HEAD - 32) / name.length;
        for (int i = 0; i < name.length; i++, y += row) {
            String key = "text" + i; if (i == doc || key.equals(pressed)) s.box(c, x + 20, y + 3, panel - 40, row - 6, 22, i == doc ? s.raise : s.track);
            s.text(c, name[i], x + 40, y + row / 2 + 8, 22, i == doc ? Skin.BOLD : Skin.MEDIUM, i == doc ? s.ink : s.title); s.right(c, about[i], x + panel - 40, y + row / 2 + 7, 20, Skin.PLAIN, s.line2); spot(key, x + 20, y, panel - 40, row, 0);
        }
    }
}
