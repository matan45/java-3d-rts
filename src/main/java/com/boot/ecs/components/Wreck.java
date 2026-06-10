package com.boot.ecs.components;

/** Fading corpse/rubble left behind by DeathSystem; purely cosmetic. */
public final class Wreck {

    public final int maxTtl;
    public int ttl;
    public final float radius;

    public Wreck(int ttlTicks, float radius) {
        this.maxTtl = ttlTicks;
        this.ttl = ttlTicks;
        this.radius = radius;
    }
}
