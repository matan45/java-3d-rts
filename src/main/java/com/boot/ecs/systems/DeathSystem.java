package com.boot.ecs.systems;

import com.boot.core.ControlGroups;
import com.boot.core.GameEvents;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.AttackTarget;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.Harvester;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.Transform;
import com.boot.ecs.components.UnitKind;
import com.boot.ecs.components.UnitOrder;
import com.boot.physics.BuildingCollider;
import com.boot.ui.HudState;
import dev.dominion.ecs.api.Entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The single authority for entity death. Collects everything at hp <= 0,
 * emits events, releases building colliders, and scrubs every cached Entity
 * reference (attack targets, orders, harvester targets, HUD selection) BEFORE
 * the destroy flush — stale Dominion refs are the recurring failure mode.
 */
public final class DeathSystem {

    private static final int WRECK_TTL_TICKS = 90;

    private final List<Entity> dead = new ArrayList<>();
    private final Set<Entity> deadSet = new HashSet<>();
    private boolean navDirty;

    public boolean consumeNavDirty() {
        boolean was = navDirty;
        navDirty = false;
        return was;
    }

    public void step(EcsWorld ecs, BuildingCollider buildingCollider,
                     HudState hudState, GameEvents events, ControlGroups controlGroups) {
        dead.clear();
        deadSet.clear();
        ecs.dominion().findEntitiesWith(HealthState.class, Transform.class)
                .stream().forEach(r -> {
                    if (r.comp1().hp <= 0) {
                        dead.add(r.entity());
                        deadSet.add(r.entity());
                    }
                });
        if (dead.isEmpty()) return;

        for (Entity e : dead) {
            Transform t = e.get(Transform.class);
            float x = t != null ? t.pos.x : 0f;
            float y = t != null ? t.pos.y : 0f;
            float z = t != null ? t.pos.z : 0f;
            if (e.has(BuildingType.class)) {
                events.emit(GameEvents.Type.BUILDING_DESTROYED, x, y, z);
                if (buildingCollider != null) buildingCollider.removeBuilding(e);
                navDirty = true;
                BuildingType bt = e.get(BuildingType.class);
                ecs.spawnWreck(x, y, z, bt.halfSize() * 0.9f, WRECK_TTL_TICKS);
            } else {
                events.emit(GameEvents.Type.UNIT_DIED, x, y, z);
                UnitKind k = e.get(UnitKind.class);
                if (k != null) ecs.spawnWreck(x, y, z, k.type().radius * 1.1f, WRECK_TTL_TICKS);
            }
            ecs.requestDestroy(e);
        }

        ecs.dominion().findEntitiesWith(AttackTarget.class)
                .stream().forEach(r -> {
                    AttackTarget at = r.comp();
                    if (at.target != null && deadSet.contains(at.target)) at.target = null;
                });
        ecs.dominion().findEntitiesWith(UnitOrder.class)
                .stream().forEach(r -> {
                    UnitOrder order = r.comp();
                    if (order.entity != null && deadSet.contains(order.entity)) {
                        order.entity = null;
                        if (order.kind == UnitOrder.Kind.ATTACK_TARGET) order.kind = UnitOrder.Kind.IDLE;
                    }
                });
        ecs.dominion().findEntitiesWith(Harvester.class)
                .stream().forEach(r -> {
                    Harvester h = r.comp();
                    if (h.targetPile != null && deadSet.contains(h.targetPile)) h.targetPile = null;
                    if (h.dropoff != null && deadSet.contains(h.dropoff)) h.dropoff = null;
                });

        hudState.selectedUnits.removeIf(deadSet::contains);
        if (hudState.selectedBuilding != null && deadSet.contains(hudState.selectedBuilding)) {
            hudState.clearBuildingSelection();
        }
        if (controlGroups != null) controlGroups.scrub(deadSet);
    }
}
