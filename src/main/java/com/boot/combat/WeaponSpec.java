package com.boot.combat;

/**
 * Static weapon stats. All durations are in sim ticks (30 Hz), never seconds.
 * Loaded from stats/combat.properties via {@link CombatStats}.
 */
public record WeaponSpec(float range, int damage, int cooldownTicks, float acquireRange,
                         DamageType damageType, ProjectileKind kind,
                         float splashRadius, float projectileSpeed) {
}
