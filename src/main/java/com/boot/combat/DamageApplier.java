package com.boot.combat;

import com.boot.core.GameEvents;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.Transform;
import com.boot.ecs.components.UnitKind;
import dev.dominion.ecs.api.Entity;

/**
 * The single place damage lands: base damage x DamageTable multiplier
 * (never less than 1 on a hit). Fire control decides WHEN to shoot;
 * this decides what a hit is worth. Returns true if this hit was the kill,
 * so callers can credit veterancy. Emits UNIT_DAMAGED for player-owned
 * victims (minimap pings).
 */
public final class DamageApplier {

    private DamageApplier() {}

    public static boolean apply(Entity target, int baseDamage, DamageType type,
                                CombatStats stats, GameEvents events) {
        if (target == null || !target.isEnabled()) return false;
        HealthState hp = target.get(HealthState.class);
        if (hp == null || hp.hp <= 0) return false;
        int dmg = Math.round(baseDamage * stats.multiplier(type, armorOf(target, stats)));
        hp.hp -= Math.max(1, dmg);
        if (events != null && TeamOwner.teamOf(target) == Team.PLAYER) {
            Transform t = target.get(Transform.class);
            if (t != null) events.emit(GameEvents.Type.UNIT_DAMAGED, t.pos.x, t.pos.y, t.pos.z);
        }
        return hp.hp <= 0;
    }

    public static ArmorClass armorOf(Entity target, CombatStats stats) {
        if (target.has(BuildingType.class)) return ArmorClass.STRUCTURE;
        UnitKind k = target.get(UnitKind.class);
        return k != null ? stats.armor(k.type()) : ArmorClass.INFANTRY;
    }
}
