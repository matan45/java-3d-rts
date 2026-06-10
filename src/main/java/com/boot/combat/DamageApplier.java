package com.boot.combat;

import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.UnitKind;
import dev.dominion.ecs.api.Entity;

/**
 * The single place damage lands: base damage x DamageTable multiplier
 * (never less than 1 on a hit). Fire control decides WHEN to shoot;
 * this decides what a hit is worth.
 */
public final class DamageApplier {

    private DamageApplier() {}

    public static void apply(Entity target, int baseDamage, DamageType type, CombatStats stats) {
        if (target == null || !target.isEnabled()) return;
        HealthState hp = target.get(HealthState.class);
        if (hp == null || hp.hp <= 0) return;
        int dmg = Math.round(baseDamage * stats.multiplier(type, armorOf(target, stats)));
        hp.hp -= Math.max(1, dmg);
    }

    public static ArmorClass armorOf(Entity target, CombatStats stats) {
        if (target.has(BuildingType.class)) return ArmorClass.STRUCTURE;
        UnitKind k = target.get(UnitKind.class);
        return k != null ? stats.armor(k.type()) : ArmorClass.INFANTRY;
    }
}
