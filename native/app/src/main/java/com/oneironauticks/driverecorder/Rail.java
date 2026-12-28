package com.oneironauticks.driverecorder;

import android.graphics.Canvas;

/** The menu on the left: four screens and automatic recording. A red dot marks this drive while recording, an orange dot marks the maps while there is a new map or a download is running */
final class Rail extends Hud {
    private static final String[] ICONS = { Skin.AHEAD, Skin.LIST, Skin.EV, Skin.MAPFOLD };
    int page; boolean auto = true, news;
    Rail(Skin s, Live v) { super(s, v); }

    @Override void paint(Canvas c) {
        s.sheet(c, 0, 0, w, h, 36);
        String[] names = { Words.say("이번 주행", "Drive"), Words.say("지난 기록", "History"), Words.say("전비", "Efficiency"), Words.say("지도", "Map") };
        for (int i = 0; i < 4; i++) {
            float y = 8 + i * 114; boolean on = i == page, down = ("tab" + i).equals(pressed);
            if (on || down) s.box(c, 26, y + 11, 60, 60, 21, on ? s.brand : s.track);
            s.icon(c, ICONS[i], 39, y + 24, 34, 1.5f, on ? 0xffffffff : s.line1);
            s.center(c, names[i], w / 2, y + 97, 20, on ? Skin.BOLD : Skin.PLAIN, on ? s.title : s.line1);
            if (i == 0 && v.on || i == 3 && news) { s.dot(c, 78.5f, y + 17.5f, 9.5f, s.face); s.dot(c, 78.5f, y + 17.5f, 6.5f, i == 0 ? s.rec : s.warmer); }
            spot("tab" + i, 0, y, w, 114, 0);
        }
        float y = h - 122;
        s.toggle(c, 22, y + 21, auto); s.center(c, Words.say("자동 기록", "Auto start"), w / 2, y + 87, 20, Skin.PLAIN, s.line1);
        spot("auto", 0, y, w, 122, 0);
    }
}
