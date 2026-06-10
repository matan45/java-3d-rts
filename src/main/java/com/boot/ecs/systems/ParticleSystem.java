package com.boot.ecs.systems;

import com.boot.core.GameEvents;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.Particle;
import com.boot.ecs.components.Transform;
import com.boot.world.Heightmap;

/**
 * Pure GameEvents consumer: debris bursts for explosions and deaths.
 * Velocities come from an integer hash (tick, index) — no Math.random,
 * the sim stays deterministic.
 */
public final class ParticleSystem {

    private static final float DT = 1f / 30f;
    private static final float GRAVITY = 22f;

    public void spawnFromEvents(EcsWorld ecs, GameEvents events, int tickIndex) {
        int i = 0;
        for (GameEvents.Event e : events.events()) {
            switch (e.type()) {
                case EXPLOSION -> burst(ecs, e, tickIndex, i, 8, 0.30f, 0.85f, 0.55f, 0.20f);
                case UNIT_DIED -> burst(ecs, e, tickIndex, i, 5, 0.22f, 0.45f, 0.42f, 0.40f);
                case BUILDING_DESTROYED -> burst(ecs, e, tickIndex, i, 16, 0.45f, 0.35f, 0.30f, 0.25f);
                default -> {}
            }
            i++;
        }
    }

    public void step(EcsWorld ecs) {
        ecs.dominion().findEntitiesWith(Transform.class, Particle.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    Particle p = r.comp2();
                    if (--p.ttl <= 0) {
                        ecs.requestDestroy(r.entity());
                        return;
                    }
                    t.pos.x += p.vel.x * DT;
                    t.pos.y += p.vel.y * DT;
                    t.pos.z += p.vel.z * DT;
                    p.vel.y -= GRAVITY * DT;
                });
    }

    private static void burst(EcsWorld ecs, GameEvents.Event e, int tick, int eventIdx,
                              int count, float size, float r, float g, float b) {
        for (int i = 0; i < count; i++) {
            float a = rand01(tick * 31 + eventIdx, i) * (float) (Math.PI * 2.0);
            float speed = 3.5f + rand01(tick * 17 + i, eventIdx + 7) * 5.5f;
            float vy = 4f + rand01(tick + i * 13, eventIdx * 3 + 1) * 7f;
            int ttl = 20 + (int) (rand01(tick * 7 + i, eventIdx + 99) * 18);
            ecs.spawnParticle(e.x(), e.y() + 1.0f, e.z(),
                    (float) Math.cos(a) * speed, vy, (float) Math.sin(a) * speed,
                    ttl, size, r, g, b);
        }
    }

    private static float rand01(int a, int b) {
        int h = a * 374761393 + b * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0x7fffffff) / (float) 0x7fffffff;
    }
}
