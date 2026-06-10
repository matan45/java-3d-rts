package com.boot.ecs.systems;

import com.boot.combat.CombatStats;
import com.boot.combat.SpatialHash;
import com.boot.combat.WeaponSpec;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.AttackTarget;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.Transform;
import com.boot.ecs.components.UnitKind;
import com.boot.ecs.components.UnitOrder;
import com.boot.ecs.components.Weapon;
import com.boot.world.VisionGrid;
import dev.dominion.ecs.api.Entity;

public final class TargetAcquireSystem {

    /** Auto-acquired targets are dropped once they get this far beyond acquire range. */
    private static final float DROP_RANGE_FACTOR = 1.5f;
    /** Armed enemies win target selection over bystanders within this distance edge. */
    private static final float THREAT_BONUS = 8f;

    private final SpatialHash hash = new SpatialHash(8f);

    /** The hash built this tick — shared with ProjectileSystem for splash queries. */
    public SpatialHash hash() {
        return hash;
    }

    public void step(EcsWorld ecs, VisionGrid vision, CombatStats stats) {
        hash.clear();
        ecs.dominion().findEntitiesWith(Transform.class, UnitKind.class, HealthState.class)
                .stream().forEach(r -> {
                    if (r.comp3().hp <= 0) return;
                    Transform t = r.comp1();
                    boolean armed = stats.weapon(r.comp2().type()) != null;
                    hash.insert(r.entity(), t.pos.x, t.pos.z, r.comp2().type().radius,
                            TeamOwner.teamOf(r.entity()), false, armed);
                });
        ecs.dominion().findEntitiesWith(Transform.class, BuildingType.class, HealthState.class)
                .stream().forEach(r -> {
                    if (r.comp3().hp <= 0) return;
                    Transform t = r.comp1();
                    boolean armed = stats.buildingWeapon(r.comp2().name()) != null;
                    hash.insert(r.entity(), t.pos.x, t.pos.z, r.comp2().halfSize(),
                            TeamOwner.teamOf(r.entity()), true, armed);
                });

        ecs.dominion().findEntitiesWith(Transform.class, Weapon.class, UnitOrder.class, AttackTarget.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    UnitOrder order = r.comp3();
                    AttackTarget at = r.comp4();
                    WeaponSpec spec = CombatSystem.specOf(r.entity(), stats);
                    if (spec == null) return;
                    Team team = TeamOwner.teamOf(r.entity());
                    switch (order.kind) {
                        case ATTACK_TARGET -> {
                            if (CombatSystem.alive(order.entity)) {
                                at.target = order.entity;
                            } else {
                                order.entity = null;
                                order.kind = UnitOrder.Kind.IDLE;
                                at.target = null;
                            }
                        }
                        case IDLE, ATTACK_MOVE -> {
                            if (order.stance == UnitOrder.Stance.HOLD_FIRE) {
                                at.target = null;
                                return;
                            }
                            float dropRange = spec.acquireRange() * DROP_RANGE_FACTOR;
                            if (!keepTarget(at.target, t, dropRange)) at.target = null;
                            if (at.target == null) {
                                at.target = acquire(t, spec, team, vision);
                                if (at.target != null) at.repathCooldown = 0;
                            }
                        }
                        case MOVE, HARVEST -> at.target = null;
                    }
                });
    }

    private Entity acquire(Transform t, WeaponSpec spec, Team team, VisionGrid vision) {
        float range = spec.acquireRange();
        SpatialHash.Entry e = hash.nearestEnemy(t.pos.x, t.pos.z, range, team, THREAT_BONUS,
                en -> !en.building() && unitVisibleTo(team, en, vision));
        if (e == null) {
            e = hash.nearestEnemy(t.pos.x, t.pos.z, range, team, THREAT_BONUS,
                    en -> en.building() && buildingKnownTo(team, en, vision));
        }
        return e != null ? e.entity() : null;
    }

    private static boolean unitVisibleTo(Team team, SpatialHash.Entry e, VisionGrid vision) {
        if (team != Team.PLAYER || vision == null) return true;
        return vision.stateAtWorld(e.x(), e.z()) == VisionGrid.VISIBLE;
    }

    private static boolean buildingKnownTo(Team team, SpatialHash.Entry e, VisionGrid vision) {
        if (team != Team.PLAYER || vision == null) return true;
        return vision.stateAtWorld(e.x(), e.z()) != VisionGrid.UNEXPLORED;
    }

    private static boolean keepTarget(Entity target, Transform t, float dropRange) {
        if (!CombatSystem.alive(target)) return false;
        Transform tt = target.get(Transform.class);
        if (tt == null) return false;
        float dx = tt.pos.x - t.pos.x;
        float dz = tt.pos.z - t.pos.z;
        return dx * dx + dz * dz <= dropRange * dropRange;
    }
}
