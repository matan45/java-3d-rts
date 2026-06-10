package com.boot.combat;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Short-lived hitscan tracer segments, ticked by the sim and drawn by the HUD overlay.
 */
public final class TracerList {

    public static final class Tracer {
        public float x0, y0, z0;
        public float x1, y1, z1;
        public int ttl;
    }

    private final List<Tracer> tracers = new ArrayList<>();

    public void add(float x0, float y0, float z0, float x1, float y1, float z1, int ttlTicks) {
        Tracer t = new Tracer();
        t.x0 = x0; t.y0 = y0; t.z0 = z0;
        t.x1 = x1; t.y1 = y1; t.z1 = z1;
        t.ttl = ttlTicks;
        tracers.add(t);
    }

    public void tick() {
        Iterator<Tracer> it = tracers.iterator();
        while (it.hasNext()) {
            if (--it.next().ttl <= 0) it.remove();
        }
    }

    public List<Tracer> tracers() {
        return tracers;
    }

    public void clear() {
        tracers.clear();
    }
}
