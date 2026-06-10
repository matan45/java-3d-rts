package com.boot.ecs;

import com.boot.combat.ArmorClass;
import com.boot.combat.CombatStats;
import com.boot.combat.ProjectileKind;
import com.boot.combat.WeaponSpec;
import com.boot.economy.UpgradeState;
import com.boot.ecs.components.AttackTarget;
import com.boot.ecs.components.BuildingTag;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.Harvester;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.IncomeSource;
import com.boot.ecs.components.Particle;
import com.boot.ecs.components.PathFollower;
import com.boot.ecs.components.PhysicsBody;
import com.boot.ecs.components.ProductionQueue;
import com.boot.ecs.components.Renderable;
import com.boot.ecs.components.RenderTransform;
import com.boot.ecs.components.Selectable;
import com.boot.ecs.components.SupplyCash;
import com.boot.ecs.components.SupplyPileTag;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.Transform;
import com.boot.ecs.components.UnitKind;
import com.boot.ecs.components.Projectile;
import com.boot.ecs.components.UnitOrder;
import com.boot.ecs.components.UnitTag;
import com.boot.ecs.components.Veterancy;
import com.boot.ecs.components.Weapon;
import com.boot.ecs.components.Wreck;
import com.boot.economy.BuildingEconomy;
import com.boot.physics.PhysicsWorld;
import com.boot.units.UnitType;
import dev.dominion.ecs.api.Dominion;
import dev.dominion.ecs.api.Entity;
import physx.physics.PxRigidDynamic;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class EcsWorld {

    private static final float SUPPLY_TINT_R = 0.20f;
    private static final float SUPPLY_TINT_G = 0.85f;
    private static final float SUPPLY_TINT_B = 0.30f;
    private static final float SUPPLY_HALF = 2f;

    private static final float BUILDING_TINT_R = 0.78f;
    private static final float BUILDING_TINT_G = 0.74f;
    private static final float BUILDING_TINT_B = 0.65f;
    private static final int FALLBACK_HP = 100;

    private final Dominion dominion = Dominion.create("rts");
    private final Set<Entity> pendingDestroy = new LinkedHashSet<>();

    private PhysicsWorld physics;
    private CombatStats stats;
    private UpgradeState upgrades;

    public Dominion dominion() {
        return dominion;
    }

    public void attachPhysics(PhysicsWorld physics) {
        this.physics = physics;
    }

    public void attachStats(CombatStats stats) {
        this.stats = stats;
    }

    public void attachUpgrades(UpgradeState upgrades) {
        this.upgrades = upgrades;
    }

    public Entity spawnPile(float cx, float cy, float cz, int cash) {
        return dominion.createEntity(
                new Transform(cx, cy, cz),
                new SupplyCash(cash),
                new Renderable(Renderable.Kind.SUPPLY_CUBE,
                        SUPPLY_TINT_R, SUPPLY_TINT_G, SUPPLY_TINT_B, 1f,
                        SUPPLY_HALF, SUPPLY_HALF, SUPPLY_HALF, null),
                SupplyPileTag.INSTANCE
        );
    }

    public Entity spawnBuilding(String name, float cx, float cy, float cz, float halfSize, Team team) {
        List<Object> comps = new ArrayList<>(11);
        comps.add(new Transform(cx, cy, cz));
        comps.add(new BuildingType(name, halfSize));
        comps.add(new Renderable(Renderable.Kind.BUILDING_MESH,
                BUILDING_TINT_R, BUILDING_TINT_G, BUILDING_TINT_B, 1f,
                halfSize, halfSize, halfSize, name));
        comps.add(new HealthState(buildingHp(), buildingHp()));
        comps.add(new IncomeSource(BuildingEconomy.income(name)));
        comps.add(new TeamOwner(team));
        comps.add(BuildingTag.INSTANCE);
        if (stats != null && stats.buildingWeapon(name) != null) {
            // base defenses run through the same CombatSystem path as units;
            // GUARD stance keeps the (pathless) chase branch off
            comps.add(new Weapon());
            comps.add(new AttackTarget());
            UnitOrder order = new UnitOrder();
            order.stance = UnitOrder.Stance.GUARD;
            comps.add(order);
            comps.add(new PathFollower());
        }
        if (BuildingEconomy.unitsFor(name).length > 0) {
            comps.add(new ProductionQueue());
        }
        return dominion.createEntity(comps.toArray());
    }

    public Entity spawnUnit(UnitType type, float x, float y, float z, Team team) {
        PxRigidDynamic actor = physics != null
                ? physics.createKinematicSphere(x, y + type.radius, z, type.radius)
                : null;
        int hp = stats != null ? stats.hp(type) : FALLBACK_HP;
        if (upgrades != null && stats != null
                && stats.armor(type) == ArmorClass.VEHICLE
                && upgrades.has(team, UpgradeState.COMPOSITE_ARMOR)) {
            hp = Math.round(hp * UpgradeState.COMPOSITE_ARMOR_HP_MULT);
        }
        List<Object> comps = new ArrayList<>(13);
        comps.add(new Transform(x, y, z));
        comps.add(new UnitKind(type));
        comps.add(new PathFollower());
        comps.add(new UnitOrder());
        comps.add(new Selectable());
        comps.add(new HealthState(hp, hp));
        comps.add(new PhysicsBody(actor));
        comps.add(new Renderable(Renderable.Kind.UNIT_CUBE,
                type.r, type.g, type.b, 1f,
                type.radius, type.height * 0.5f, type.radius, null));
        comps.add(new RenderTransform(x, y, z));
        comps.add(new TeamOwner(team));
        comps.add(UnitTag.INSTANCE);
        if (type.isWorker()) comps.add(new Harvester());
        if (stats != null && stats.weapon(type) != null) {
            comps.add(new Weapon());
            comps.add(new AttackTarget());
            comps.add(new Veterancy());
        }
        return dominion.createEntity(comps.toArray());
    }

    /** Spawns a shell/missile. Ballistic velocity is precomputed to land on targetPos. */
    public Entity spawnProjectile(Team team, WeaponSpec spec, int damage, Entity shooter,
                                  float x, float y, float z,
                                  Entity homingTarget,
                                  float tx, float ty, float tz, float aimHeight) {
        Projectile p = new Projectile();
        p.shooterTeam = team;
        p.shooter = shooter;
        p.damageType = spec.damageType();
        p.damage = damage;
        p.splash = spec.splashRadius();
        p.kind = spec.kind();
        p.speed = spec.projectileSpeed();
        p.target = homingTarget;
        p.aimHeight = aimHeight;
        p.targetPos.set(tx, ty, tz);
        if (spec.kind() == ProjectileKind.BALLISTIC) {
            float dx = tx - x;
            float dz = tz - z;
            float dist = (float) Math.sqrt(dx * dx + dz * dz);
            float flightSecs = Math.max(0.2f, dist / spec.projectileSpeed());
            p.vel.set(dx / flightSecs,
                    (ty - y) / flightSecs + 0.5f * Projectile.GRAVITY * flightSecs,
                    dz / flightSecs);
            p.ttl = (int) (flightSecs * Projectile.TICKS_PER_SEC) + Projectile.TICKS_PER_SEC;
        } else {
            p.ttl = 5 * Projectile.TICKS_PER_SEC;
        }
        return dominion.createEntity(new Transform(x, y, z), p, new RenderTransform(x, y, z));
    }

    public Entity spawnWreck(float x, float y, float z, float radius, int ttlTicks) {
        return dominion.createEntity(new Transform(x, y, z), new Wreck(ttlTicks, radius));
    }

    public Entity spawnParticle(float x, float y, float z,
                                float vx, float vy, float vz,
                                int ttl, float size, float r, float g, float b) {
        Particle p = new Particle();
        p.vel.set(vx, vy, vz);
        p.ttl = ttl;
        p.size = size;
        p.r = r;
        p.g = g;
        p.b = b;
        return dominion.createEntity(new Transform(x, y, z), p);
    }

    private int buildingHp() {
        return stats != null ? stats.buildingHp() : 300;
    }

    public void requestDestroy(Entity e) {
        if (e != null) pendingDestroy.add(e);
    }

    /** Deletes every entity (all carry Transform) — used when a match restarts. */
    public void clearAll() {
        pendingDestroy.clear();
        List<Entity> all = new ArrayList<>();
        dominion.findEntitiesWith(Transform.class).stream().forEach(r -> all.add(r.entity()));
        for (Entity e : all) {
            releasePhysicsIfPresent(e);
            dominion.deleteEntity(e);
        }
    }

    public void flushDestroys() {
        if (pendingDestroy.isEmpty()) return;
        for (Entity e : pendingDestroy) {
            releasePhysicsIfPresent(e);
            dominion.deleteEntity(e);
        }
        pendingDestroy.clear();
    }

    public void shutdown() {
        flushDestroys();
        if (physics != null) {
            dominion.findEntitiesWith(PhysicsBody.class).stream().forEach(r -> releaseBody(r.comp()));
        }
    }

    private void releasePhysicsIfPresent(Entity e) {
        if (physics == null) return;
        if (!e.has(PhysicsBody.class)) return;
        releaseBody(e.get(PhysicsBody.class));
    }

    private void releaseBody(PhysicsBody body) {
        if (body == null || body.released || body.actor == null) return;
        physics.releaseActor(body.actor);
        body.actor = null;
        body.released = true;
    }
}
