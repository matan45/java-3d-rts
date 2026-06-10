package com.boot.ecs.systems;

import com.boot.combat.CombatStats;
import com.boot.combat.DamageApplier;
import com.boot.combat.ProjectileKind;
import com.boot.combat.SpatialHash;
import com.boot.core.GameEvents;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.Projectile;
import com.boot.ecs.components.Transform;
import com.boot.world.Heightmap;
import dev.dominion.ecs.api.Entity;

/**
 * Moves ballistic shells (gravity arc toward a locked point) and homing
 * missiles (track a live target, fly to last-known position if it dies),
 * then applies impact + splash damage through the DamageTable.
 * Splash hits enemies of the shooter only, with linear falloff.
 */
public final class ProjectileSystem {

    private static final float DT = 1f / Projectile.TICKS_PER_SEC;
    private static final float GROUND_EPS = 0.15f;
    private static final float SPLASH_FALLOFF = 0.7f;

    public void step(EcsWorld ecs, Heightmap heightmap, SpatialHash hash,
                     GameEvents events, CombatStats stats) {
        ecs.dominion().findEntitiesWith(Transform.class, Projectile.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    Projectile p = r.comp2();
                    if (--p.ttl <= 0) {
                        explode(ecs, r.entity(), t, p, hash, events, stats, null);
                        return;
                    }
                    if (p.kind == ProjectileKind.HOMING) {
                        stepHoming(ecs, r.entity(), t, p, hash, events, stats);
                    } else {
                        stepBallistic(ecs, r.entity(), t, p, heightmap, hash, events, stats);
                    }
                });
    }

    private void stepHoming(EcsWorld ecs, Entity self, Transform t, Projectile p,
                            SpatialHash hash, GameEvents events, CombatStats stats) {
        boolean targetLive = CombatSystem.alive(p.target);
        if (targetLive) {
            Transform tt = p.target.get(Transform.class);
            p.targetPos.set(tt.pos.x, tt.pos.y + p.aimHeight, tt.pos.z);
        }
        float dx = p.targetPos.x - t.pos.x;
        float dy = p.targetPos.y - t.pos.y;
        float dz = p.targetPos.z - t.pos.z;
        float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float step = p.speed * DT;
        if (dist <= step * 1.5f) {
            t.pos.set(p.targetPos);
            explode(ecs, self, t, p, hash, events, stats, targetLive ? p.target : null);
            return;
        }
        t.pos.add(dx / dist * step, dy / dist * step, dz / dist * step);
    }

    private void stepBallistic(EcsWorld ecs, Entity self, Transform t, Projectile p,
                               Heightmap heightmap, SpatialHash hash,
                               GameEvents events, CombatStats stats) {
        t.pos.x += p.vel.x * DT;
        t.pos.y += p.vel.y * DT;
        t.pos.z += p.vel.z * DT;
        p.vel.y -= Projectile.GRAVITY * DT;
        if (p.vel.y < 0 && t.pos.y <= heightmap.heightAt(t.pos.x, t.pos.z) + GROUND_EPS) {
            explode(ecs, self, t, p, hash, events, stats, null);
        }
    }

    private void explode(EcsWorld ecs, Entity self, Transform t, Projectile p,
                         SpatialHash hash, GameEvents events, CombatStats stats,
                         Entity directHit) {
        ecs.requestDestroy(self);
        events.emit(GameEvents.Type.EXPLOSION, t.pos.x, t.pos.y, t.pos.z);
        if (directHit != null) {
            if (DamageApplier.apply(directHit, p.damage, p.damageType, stats, events)) {
                CombatSystem.creditKill(p.shooter);
            }
        }
        if (p.splash > 0 && hash != null) {
            hash.forEachEnemyInCircle(t.pos.x, t.pos.z, p.splash, p.shooterTeam, entry -> {
                if (entry.entity() == directHit) return;
                float ex = entry.x() - t.pos.x;
                float ez = entry.z() - t.pos.z;
                float d = Math.max(0f, (float) Math.sqrt(ex * ex + ez * ez) - entry.radius());
                float falloff = 1f - SPLASH_FALLOFF * Math.min(1f, d / p.splash);
                if (DamageApplier.apply(entry.entity(), Math.round(p.damage * falloff), p.damageType, stats, events)) {
                    CombatSystem.creditKill(p.shooter);
                }
            });
        }
    }
}
