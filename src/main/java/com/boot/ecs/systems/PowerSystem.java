package com.boot.ecs.systems;

import com.boot.economy.BuildingEconomy;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;

/**
 * Sums power per team from standing buildings. Low power (used > provided)
 * halves production speed and disables base defenses.
 */
public final class PowerSystem {

    private PowerSystem() {}

    /** [provided, used] for the team. */
    public static int[] compute(EcsWorld ecs, Team team) {
        int[] out = new int[2];
        ecs.dominion().findEntitiesWith(BuildingType.class, HealthState.class)
                .stream().forEach(r -> {
                    if (r.comp2().hp <= 0) return;
                    if (TeamOwner.teamOf(r.entity()) != team) return;
                    out[0] += BuildingEconomy.powerProvided(r.comp1().name());
                    out[1] += BuildingEconomy.powerUsed(r.comp1().name());
                });
        return out;
    }
}
