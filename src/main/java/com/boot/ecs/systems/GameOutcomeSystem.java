package com.boot.ecs.systems;

import com.boot.core.GameSession;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;

/** Generals elimination rule: a side with no standing structures has lost. */
public final class GameOutcomeSystem {

    private GameOutcomeSystem() {}

    public static GameSession.Outcome evaluate(EcsWorld ecs) {
        int[] player = { 0 };
        int[] enemy = { 0 };
        ecs.dominion().findEntitiesWith(BuildingType.class, HealthState.class)
                .stream().forEach(r -> {
                    if (r.comp2().hp <= 0) return;
                    Team team = TeamOwner.teamOf(r.entity());
                    if (team == Team.PLAYER) player[0]++;
                    else if (team == Team.ENEMY) enemy[0]++;
                });
        if (player[0] == 0) return GameSession.Outcome.DEFEAT;
        if (enemy[0] == 0) return GameSession.Outcome.VICTORY;
        return GameSession.Outcome.PLAYING;
    }
}
