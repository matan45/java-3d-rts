package com.boot.ecs.systems;

import com.boot.ai.NavGrid;
import com.boot.ai.PathFinder;
import com.boot.combat.CombatStats;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.MovementState;
import com.boot.ecs.components.PathFollower;
import com.boot.ecs.components.ProductionQueue;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.Transform;
import com.boot.ecs.components.UnitOrder;
import com.boot.units.UnitType;
import dev.dominion.ecs.api.Entity;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Advances build queues on the fixed tick. Low-power teams progress only on
 * even ticks (half speed). Finished units spawn beside the factory and walk
 * to its rally point if one is set.
 */
public final class ProductionSystem {

    private final List<Vector3f> scratch = new ArrayList<>();

    private record Ready(Entity building, Transform t, BuildingType bt, ProductionQueue q,
                         Team team, UnitType type) {}

    public void step(EcsWorld ecs, CombatStats stats, NavGrid grid, PathFinder pathFinder,
                     Predicate<Team> lowPower, boolean slowTick) {
        List<Ready> ready = new ArrayList<>();
        ecs.dominion().findEntitiesWith(Transform.class, BuildingType.class, ProductionQueue.class)
                .stream().forEach(r -> {
                    ProductionQueue q = r.comp3();
                    if (q.queue.isEmpty()) {
                        q.progressTicks = 0;
                        return;
                    }
                    Team team = TeamOwner.teamOf(r.entity());
                    if (lowPower.test(team) && slowTick) return;
                    UnitType type = UnitType.byName(q.queue.peek());
                    if (type == null) {
                        q.queue.poll();
                        q.progressTicks = 0;
                        return;
                    }
                    q.progressTicks++;
                    if (q.progressTicks >= stats.buildTicks(type)) {
                        ready.add(new Ready(r.entity(), r.comp1(), r.comp2(), q, team, type));
                    }
                });

        // spawn outside the query iteration — Dominion dislikes mid-iteration creates
        for (Ready r : ready) {
            r.q.queue.poll();
            r.q.progressTicks = 0;
            Entity unit = UnitSpawnSystem.spawnNear(ecs, r.type,
                    r.t.pos.x + r.bt.halfSize() + 3f, r.t.pos.z + 2f,
                    grid, pathFinder, r.team);
            if (unit == null) continue;
            if (r.q.hasRally) {
                Transform ut = unit.get(Transform.class);
                PathFollower pf = unit.get(PathFollower.class);
                UnitOrder order = unit.get(UnitOrder.class);
                if (ut != null && pf != null && order != null
                        && UnitAi.pathfindTo(ut, pf, grid, pathFinder, r.q.rally.x, r.q.rally.z, scratch)) {
                    pf.state = MovementState.MOVING;
                    order.kind = UnitOrder.Kind.MOVE;
                }
            }
        }
    }
}
