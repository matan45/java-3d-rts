package com.boot.economy;

import com.boot.combat.ArmorClass;
import com.boot.combat.CombatStats;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.UnitKind;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Per-team purchased upgrades and their gameplay effects.
 * Flashbangs: +25% Ranger damage. TOW Missile: +50% Humvee damage.
 * Composite Armor: +25% vehicle max HP (retroactive and on new spawns).
 * Other upgrades are purchasable but inert for now.
 */
public final class UpgradeState {

    public static final String FLASHBANGS = "Flashbangs";
    public static final String TOW_MISSILE = "TOW Missile";
    public static final String COMPOSITE_ARMOR = "Composite Armor";
    public static final float COMPOSITE_ARMOR_HP_MULT = 1.25f;

    private final Map<Team, Set<String>> owned = new EnumMap<>(Team.class);

    public UpgradeState() {
        for (Team t : Team.values()) owned.put(t, new HashSet<>());
    }

    public boolean has(Team team, String upgrade) {
        return owned.get(team).contains(upgrade);
    }

    public void grant(Team team, String upgrade) {
        owned.get(team).add(upgrade);
    }

    public void clear() {
        for (Set<String> s : owned.values()) s.clear();
    }

    public float damageMultiplier(Team team, com.boot.units.UnitType shooter) {
        float m = 1f;
        if (shooter == com.boot.units.UnitType.RANGER && has(team, FLASHBANGS)) m *= 1.25f;
        if (shooter == com.boot.units.UnitType.HUMVEE && has(team, TOW_MISSILE)) m *= 1.5f;
        return m;
    }

    /** Retroactive Composite Armor: buff every live vehicle of the team. */
    public static void applyCompositeArmor(EcsWorld ecs, CombatStats stats, Team team) {
        ecs.dominion().findEntitiesWith(UnitKind.class, HealthState.class)
                .stream().forEach(r -> {
                    if (TeamOwner.teamOf(r.entity()) != team) return;
                    if (stats.armor(r.comp1().type()) != ArmorClass.VEHICLE) return;
                    HealthState hp = r.comp2();
                    int bonus = Math.round(hp.maxHp * (COMPOSITE_ARMOR_HP_MULT - 1f));
                    hp.maxHp += bonus;
                    hp.hp += bonus;
                });
    }
}
