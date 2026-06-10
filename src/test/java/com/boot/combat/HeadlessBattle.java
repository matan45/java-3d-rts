package com.boot.combat;

import com.boot.ai.NavGrid;
import com.boot.ai.PathFinder;
import com.boot.core.GameEvents;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.Team;
import com.boot.ecs.systems.CollisionSystem;
import com.boot.ecs.systems.CombatSystem;
import com.boot.ecs.systems.DeathSystem;
import com.boot.ecs.systems.PathFollowSystem;
import com.boot.ecs.systems.ProjectileSystem;
import com.boot.ecs.systems.RenderInterpSystem;
import com.boot.ecs.systems.TargetAcquireSystem;
import com.boot.ecs.systems.TerrainStickSystem;
import com.boot.ecs.systems.WreckSystem;
import com.boot.ui.HudState;
import com.boot.units.UnitType;
import com.boot.world.Heightmap;
import dev.dominion.ecs.api.Entity;

import java.util.List;

/**
 * The sim system chain without Window/GL/PhysX — same order as Engine.tick()
 * minus rendering, physics, fog, and economy. Scripted battles run here as a
 * combat-balance regression net.
 */
final class HeadlessBattle {

    static final float TICK_DT = 1f / 30f;

    final Heightmap heightmap = new Heightmap(64, 1f, 1f, 42L, List.of());
    final NavGrid grid = new NavGrid(heightmap, 2.0f, -1f);
    final PathFinder pathFinder = new PathFinder(grid);
    final CombatStats stats = CombatStats.load();
    final EcsWorld ecs = new EcsWorld();
    final HudState hud = new HudState();
    final GameEvents events = new GameEvents();
    final TracerList tracers = new TracerList();
    final TargetAcquireSystem acquire = new TargetAcquireSystem();
    final CombatSystem combat = new CombatSystem();
    final DeathSystem death = new DeathSystem();
    final ProjectileSystem projectiles = new ProjectileSystem();

    HeadlessBattle() {
        ecs.attachStats(stats);
    }

    Entity spawn(UnitType type, Team team, float x, float z) {
        return ecs.spawnUnit(type, x, heightmap.heightAt(x, z), z, team);
    }

    void run(int ticks) {
        for (int i = 0; i < ticks; i++) tick();
    }

    void tick() {
        RenderInterpSystem.snapshot(ecs);
        acquire.step(ecs, null, stats);
        combat.step(ecs, grid, pathFinder, tracers, events, stats, null, t -> false);
        PathFollowSystem.step(ecs, TICK_DT);
        projectiles.step(ecs, heightmap, acquire.hash(), events, stats);
        CollisionSystem.step(ecs);
        TerrainStickSystem.step(ecs, heightmap);
        death.step(ecs, null, hud, events, null);
        WreckSystem.step(ecs);
        tracers.tick();
        events.clear();
        RenderInterpSystem.capture(ecs);
        ecs.flushDestroys();
    }

    static boolean alive(Entity e) {
        if (e == null || !e.isEnabled()) return false;
        HealthState hp = e.get(HealthState.class);
        return hp != null && hp.hp > 0;
    }
}
