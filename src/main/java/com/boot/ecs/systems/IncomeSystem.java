package com.boot.ecs.systems;

import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.IncomeSource;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;

public final class IncomeSystem {

    private IncomeSystem() {}

    public static int totalRate(EcsWorld ecs, Team team) {
        int[] sum = { 0 };
        ecs.dominion().findEntitiesWith(IncomeSource.class)
                .stream().forEach(r -> {
                    if (TeamOwner.teamOf(r.entity()) != team) return;
                    sum[0] += r.comp().ratePerSec();
                });
        return sum[0];
    }
}
