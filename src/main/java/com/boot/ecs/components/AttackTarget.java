package com.boot.ecs.components;

import dev.dominion.ecs.api.Entity;

/**
 * Current engagement target (explicit order or auto-acquired).
 * Always attached to armed units; {@code target == null} means disengaged.
 */
public final class AttackTarget {

    public Entity target;
    public int repathCooldown;
}
