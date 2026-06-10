package com.boot.ui;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Fading "under attack" markers fed from UNIT_DAMAGED events, drawn on the minimap. */
public final class MinimapPings {

    public static final int MAX_TTL = 75; // 2.5 s at 30 Hz

    public static final class Ping {
        public float x, z;
        public int ttl;
    }

    private static final float MERGE_DIST = 8f;

    private final List<Ping> pings = new ArrayList<>();

    public void add(float x, float z) {
        for (Ping p : pings) {
            if (Math.abs(p.x - x) < MERGE_DIST && Math.abs(p.z - z) < MERGE_DIST) {
                p.ttl = MAX_TTL;
                return;
            }
        }
        Ping p = new Ping();
        p.x = x;
        p.z = z;
        p.ttl = MAX_TTL;
        pings.add(p);
    }

    public void tick() {
        Iterator<Ping> it = pings.iterator();
        while (it.hasNext()) {
            if (--it.next().ttl <= 0) it.remove();
        }
    }

    public List<Ping> pings() {
        return pings;
    }

    public void clear() {
        pings.clear();
    }
}
