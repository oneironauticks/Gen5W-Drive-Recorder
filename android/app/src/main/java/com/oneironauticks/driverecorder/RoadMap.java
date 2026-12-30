package com.oneironauticks.driverecorder;

import org.mapsforge.core.model.LatLong;
import org.mapsforge.core.model.Tag;
import org.mapsforge.core.model.Tile;
import org.mapsforge.map.datastore.MapReadResult;
import org.mapsforge.map.datastore.Way;
import org.mapsforge.map.reader.MapFile;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads the shape of drivable roads from the offline map (OpenStreetMap). Opens the file separately from the drawing side (MapTiles), so neither waits for the other. */
abstract class RoadMap implements Road.Source {
    private static final Set<String> CARS = new HashSet<>(Arrays.asList("motorway", "motorway_link", "trunk", "trunk_link", "primary", "primary_link", "secondary", "secondary_link",
            "tertiary", "tertiary_link", "unclassified", "residential"));

    /** The map files that contain this place or begin close to it. */
    abstract List<File> at(double lat, double lon);

    @Override public List<Road.Line> read(double lat, double lon, List<int[]> tiles) {
        List<Road.Line> all = new ArrayList<>();
        Set<Long> have = new HashSet<>();                      // the maps of two countries overlap a little at the border: each road only once
        for (File file : at(lat, lon)) {
            MapFile map = null; List<Road.Line> mine = new ArrayList<>();
            try {
                map = new MapFile(file);
                for (int[] t : tiles) {
                    Tile tile = new Tile(t[0], t[1], (byte) Road.ZOOM, 256);
                    MapReadResult r = map.supportsTile(tile) ? map.readMapData(tile) : null;
                    if (r != null) for (Way w : r.ways) add(w, mine);
                }
            } catch (RuntimeException e) { mine.clear(); }  // broken map: same as none
            finally { if (map != null) map.close(); }
            Set<Long> seen = new HashSet<>();
            for (Road.Line l : mine) { long k = 31L * Arrays.hashCode(l.lat) + Arrays.hashCode(l.lon); seen.add(k); if (!have.contains(k)) all.add(l); }
            have.addAll(seen);
        }
        return all;
    }

    private static void add(Way w, List<Road.Line> all) {
        boolean car = false, tunnel = false; int oneway = 0;
        for (Tag g : w.tags) {
            if (g.key.equals("highway")) car = CARS.contains(g.value);
            else if (g.key.equals("tunnel")) tunnel = !g.value.equals("no");
            else if (g.key.equals("oneway")) oneway = g.value.equals("-1") ? -1 : g.value.equals("yes") ? 1 : 0;
        }
        if (car) for (LatLong[] p : w.latLongs) {
            if (p.length < 2) continue;
            Road.Line l = new Road.Line();
            l.lat = new double[p.length]; l.lon = new double[p.length]; l.tunnel = tunnel; l.oneway = oneway;
            for (int i = 0; i < p.length; i++) { l.lat[i] = p[i].latitude; l.lon[i] = p[i].longitude; }
            all.add(l);
        }
    }
}
