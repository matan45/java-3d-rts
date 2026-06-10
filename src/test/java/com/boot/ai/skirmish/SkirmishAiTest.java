package com.boot.ai.skirmish;

import com.boot.ai.NavGrid;
import com.boot.ai.PathFinder;
import com.boot.combat.CombatStats;
import com.boot.combat.TracerList;
import com.boot.core.GameEvents;
import com.boot.core.GameSession;
import com.boot.economy.TeamEconomy;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.UnitKind;
import com.boot.ecs.systems.CollisionSystem;
import com.boot.ecs.systems.CombatSystem;
import com.boot.ecs.systems.DeathSystem;
import com.boot.ecs.systems.DepositSystem;
import com.boot.ecs.systems.HarvestSystem;
import com.boot.ecs.systems.IncomeSystem;
import com.boot.ecs.systems.NavObstacleSync;
import com.boot.ecs.systems.PathFollowSystem;
import com.boot.ecs.systems.ProductionSystem;
import com.boot.ecs.systems.ProjectileSystem;
import com.boot.ecs.systems.RenderInterpSystem;
import com.boot.ecs.systems.TargetAcquireSystem;
import com.boot.ecs.systems.TerrainStickSystem;
import com.boot.ecs.systems.WreckSystem;
import com.boot.ui.HudState;
import com.boot.units.UnitType;
import com.boot.world.Heightmap;
import com.boot.world.VisionGrid;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Full headless skirmish: the AI must bootstrap economy, base, and army on its own. */
class SkirmishAiTest {

    private static final float TICK_DT = 1f / 30f;

    @Test
    void aiBootstrapsBaseAndArmy() {
        Heightmap heightmap = new Heightmap(96, 1f, 5f, 7L, List.of(
                new Heightmap.Plateau(24f, 24f, 14f, 24f, 3f),
                new Heightmap.Plateau(72f, 72f, 14f, 24f, 3f)));
        NavGrid grid = new NavGrid(heightmap, 2.0f, -1f);
        PathFinder pathFinder = new PathFinder(grid);
        CombatStats stats = CombatStats.load();
        EcsWorld ecs = new EcsWorld();
        ecs.attachStats(stats);
        VisionGrid playerVision = new VisionGrid(heightmap.worldSize(), 2.0f);
        TeamEconomy economy = new TeamEconomy(30);
        GameSession session = new GameSession(ecs, heightmap, null,
                grid, pathFinder, playerVision, economy, stats, null);

        HudState hud = new HudState();
        hud.economy = economy;
        GameEvents events = new GameEvents();
        TracerList tracers = new TracerList();
        TargetAcquireSystem acquire = new TargetAcquireSystem();
        CombatSystem combat = new CombatSystem();
        DeathSystem death = new DeathSystem();
        ProjectileSystem projectiles = new ProjectileSystem();
        ProductionSystem production = new ProductionSystem();
        HarvestSystem harvest = new HarvestSystem();
        DepositSystem deposit = new DepositSystem();

        session.start(7L);
        NavObstacleSync.rebuild(ecs, grid);

        int startBuildings = countEnemy(ecs, true);
        for (int i = 0; i < 2700; i++) { // 90 sim-seconds
            RenderInterpSystem.snapshot(ecs);
            economy.tickIncome(Team.PLAYER, IncomeSystem.totalRate(ecs, Team.PLAYER));
            economy.tickIncome(Team.ENEMY,
                    IncomeSystem.totalRate(ecs, Team.ENEMY) + session.aiIncomeBonus());
            session.aiStep();
            production.step(ecs, stats, grid, pathFinder, t -> false, (i & 1) == 1);
            acquire.step(ecs, playerVision, stats);
            combat.step(ecs, grid, pathFinder, tracers, events, stats, null, t -> false);
            PathFollowSystem.step(ecs, TICK_DT);
            projectiles.step(ecs, heightmap, acquire.hash(), events, stats);
            harvest.step(ecs, TICK_DT, hud, grid, pathFinder);
            deposit.step(ecs, economy, events, grid, pathFinder);
            CollisionSystem.step(ecs);
            TerrainStickSystem.step(ecs, heightmap);
            death.step(ecs, null, hud, events, null);
            WreckSystem.step(ecs);
            tracers.tick();
            events.clear();
            RenderInterpSystem.capture(ecs);
            ecs.flushDestroys();
            if (harvest.consumeNavDirty() | death.consumeNavDirty() | session.consumeNavDirty()) {
                NavObstacleSync.rebuild(ecs, grid);
            }
            session.updateOutcome();
        }

        int buildings = countEnemy(ecs, true);
        int combatUnits = countEnemy(ecs, false);
        assertTrue(buildings > startBuildings,
                "AI should expand its base (started " + startBuildings + ", has " + buildings + ")");
        assertTrue(combatUnits >= 2,
                "AI should field an army, has " + combatUnits + " combat units");
        assertNotEquals(GameSession.Outcome.VICTORY, session.outcome(),
                "AI base must still stand after 90s");
    }

    private static int countEnemy(EcsWorld ecs, boolean buildings) {
        int[] count = { 0 };
        if (buildings) {
            ecs.dominion().findEntitiesWith(BuildingType.class, HealthState.class)
                    .stream().forEach(r -> {
                        if (r.comp2().hp > 0 && TeamOwner.teamOf(r.entity()) == Team.ENEMY) count[0]++;
                    });
        } else {
            ecs.dominion().findEntitiesWith(UnitKind.class, HealthState.class)
                    .stream().forEach(r -> {
                        if (r.comp2().hp <= 0) return;
                        if (TeamOwner.teamOf(r.entity()) != Team.ENEMY) return;
                        if (r.comp1().type() == UnitType.DOZER) return;
                        count[0]++;
                    });
        }
        return count[0];
    }
}
