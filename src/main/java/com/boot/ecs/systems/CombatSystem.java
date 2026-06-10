package com.boot.ecs.systems;

import com.boot.ai.NavGrid;
import com.boot.ai.PathFinder;
import com.boot.combat.CombatStats;
import com.boot.combat.DamageApplier;
import com.boot.combat.TracerList;
import com.boot.combat.WeaponSpec;
import com.boot.core.GameEvents;
import com.boot.economy.UpgradeState;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.AttackTarget;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.MovementState;
import com.boot.ecs.components.PathFollower;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.Transform;
import com.boot.ecs.components.UnitKind;
import com.boot.ecs.components.UnitOrder;
import com.boot.ecs.components.Veterancy;
import com.boot.ecs.components.Weapon;
import dev.dominion.ecs.api.Entity;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Fire control on the fixed tick: in range — stop, face the target, fire on
 * cooldown; out of range — chase with throttled repathing. WHAT a hit is worth
 * is DamageApplier's job; shells/missiles are spawned as projectile entities.
 */
public final class CombatSystem {

    private static final int CHASE_REPATH_TICKS = 15;
    private static final int TRACER_TTL_TICKS = 3;
    private static final float BUILDING_AIM_HEIGHT = 4f;
    private static final float RESUME_ARRIVE_DIST_SQ = 4f;

    private final List<Vector3f> scratch = new ArrayList<>();

    public void step(EcsWorld ecs, NavGrid grid, PathFinder pathFinder,
                     TracerList tracers, GameEvents events, CombatStats stats,
                     UpgradeState upgrades, Predicate<Team> lowPower) {
        ecs.dominion().findEntitiesWith(Transform.class, Weapon.class, UnitOrder.class,
                        AttackTarget.class, PathFollower.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    Weapon w = r.comp2();
                    UnitOrder order = r.comp3();
                    AttackTarget at = r.comp4();
                    PathFollower pf = r.comp5();
                    WeaponSpec spec = specOf(r.entity(), stats);

                    if (w.cooldown > 0) w.cooldown--;
                    if (order.kind == UnitOrder.Kind.MOVE && pf.path.isEmpty()) {
                        order.kind = UnitOrder.Kind.IDLE;
                    }
                    if (spec == null) return;
                    // unpowered base defenses go dark
                    if (!r.entity().has(UnitKind.class) && lowPower != null
                            && lowPower.test(TeamOwner.teamOf(r.entity()))) {
                        return;
                    }

                    Entity target = at.target;
                    if (!alive(target)) {
                        at.target = null;
                        disengage(t, order, pf, grid, pathFinder);
                        return;
                    }

                    Transform tt = target.get(Transform.class);
                    if (tt == null) return;
                    float targetRadius = targetRadius(target);
                    float dx = tt.pos.x - t.pos.x;
                    float dz = tt.pos.z - t.pos.z;
                    float d2 = dx * dx + dz * dz;
                    float eff = spec.range() + targetRadius;
                    if (d2 <= eff * eff) {
                        if (!pf.path.isEmpty()) pf.path.clear();
                        pf.state = MovementState.IDLE;
                        t.heading = (float) Math.atan2(dx, dz);
                        if (w.cooldown <= 0) {
                            w.cooldown = spec.cooldownTicks();
                            fire(ecs, r.entity(), t, spec, target, tt, tracers, events, stats, upgrades);
                        }
                    } else if (order.stance == UnitOrder.Stance.AGGRESSIVE
                            && at.repathCooldown-- <= 0) {
                        // GUARD/buildings hold position; only aggressive units chase
                        at.repathCooldown = CHASE_REPATH_TICKS;
                        if (UnitAi.pathfindTo(t, pf, grid, pathFinder, tt.pos.x, tt.pos.z, scratch)) {
                            pf.state = MovementState.MOVING;
                        }
                    }
                });
    }

    /** Live weapon spec for any shooter — unit (by UnitType) or armed building (by name). */
    static WeaponSpec specOf(Entity shooter, CombatStats stats) {
        UnitKind kind = shooter.get(UnitKind.class);
        if (kind != null) return stats.weapon(kind.type());
        BuildingType bt = shooter.get(BuildingType.class);
        return bt != null ? stats.buildingWeapon(bt.name()) : null;
    }

    private void disengage(Transform t, UnitOrder order, PathFollower pf,
                           NavGrid grid, PathFinder pathFinder) {
        if (order.kind == UnitOrder.Kind.ATTACK_TARGET) {
            order.kind = UnitOrder.Kind.IDLE;
            order.entity = null;
            return;
        }
        if (order.kind == UnitOrder.Kind.ATTACK_MOVE && pf.path.isEmpty()) {
            float dx = order.point.x - t.pos.x;
            float dz = order.point.z - t.pos.z;
            if (dx * dx + dz * dz > RESUME_ARRIVE_DIST_SQ
                    && UnitAi.pathfindTo(t, pf, grid, pathFinder, order.point.x, order.point.z, scratch)) {
                pf.state = MovementState.MOVING;
            } else {
                order.kind = UnitOrder.Kind.IDLE;
            }
        }
    }

    private static void fire(EcsWorld ecs, Entity shooter, Transform t,
                             WeaponSpec spec, Entity target, Transform tt,
                             TracerList tracers, GameEvents events, CombatStats stats,
                             UpgradeState upgrades) {
        Team team = TeamOwner.teamOf(shooter);
        UnitKind shooterKind = shooter.get(UnitKind.class);
        float muzzleY = t.pos.y + (shooterKind != null
                ? shooterKind.type().height * 0.75f
                : 6f); // armed buildings fire from their roofline
        float aimH = targetAimHeight(target);
        Veterancy vet = shooter.get(Veterancy.class);
        float mult = vet != null ? vet.damageMultiplier() : 1f;
        if (upgrades != null && shooterKind != null) {
            mult *= upgrades.damageMultiplier(team, shooterKind.type());
        }
        int damage = Math.round(spec.damage() * mult);
        switch (spec.kind()) {
            case HITSCAN -> {
                boolean killed = DamageApplier.apply(target, damage, spec.damageType(), stats, events);
                if (killed) creditKill(shooter);
                tracers.add(t.pos.x, muzzleY, t.pos.z,
                        tt.pos.x, tt.pos.y + aimH, tt.pos.z, TRACER_TTL_TICKS);
            }
            case BALLISTIC -> ecs.spawnProjectile(team, spec, damage, shooter,
                    t.pos.x, muzzleY, t.pos.z,
                    null, tt.pos.x, tt.pos.y, tt.pos.z, aimH);
            case HOMING -> ecs.spawnProjectile(team, spec, damage, shooter,
                    t.pos.x, muzzleY, t.pos.z,
                    target, tt.pos.x, tt.pos.y + aimH, tt.pos.z, aimH);
        }
        events.emit(GameEvents.Type.UNIT_FIRED, t.pos.x, t.pos.y, t.pos.z);
    }

    static void creditKill(Entity shooter) {
        if (shooter == null || !shooter.isEnabled()) return;
        Veterancy vet = shooter.get(Veterancy.class);
        if (vet != null) vet.recordKill(shooter.get(HealthState.class));
    }

    static boolean alive(Entity e) {
        if (e == null || !e.isEnabled()) return false;
        HealthState hp = e.get(HealthState.class);
        return hp != null && hp.hp > 0;
    }

    private static float targetRadius(Entity target) {
        BuildingType bt = target.get(BuildingType.class);
        if (bt != null) return bt.halfSize();
        UnitKind k = target.get(UnitKind.class);
        return k != null ? k.type().radius : 1f;
    }

    private static float targetAimHeight(Entity target) {
        if (target.has(BuildingType.class)) return BUILDING_AIM_HEIGHT;
        UnitKind k = target.get(UnitKind.class);
        return k != null ? k.type().height * 0.5f : 0.8f;
    }
}
