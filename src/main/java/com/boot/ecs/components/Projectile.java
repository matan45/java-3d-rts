package com.boot.ecs.components;

import com.boot.combat.DamageType;
import com.boot.combat.ProjectileKind;
import dev.dominion.ecs.api.Entity;
import org.joml.Vector3f;

public final class Projectile {

    public static final float GRAVITY = 30f;
    public static final int TICKS_PER_SEC = 30;

    public Team shooterTeam;
    /** For kill credit / veterancy; may be dead by impact time. */
    public Entity shooter;
    public DamageType damageType;
    public int damage;
    public float splash;
    public ProjectileKind kind;
    public float speed;

    /** Homing only: tracked entity and where on it to aim. */
    public Entity target;
    public float aimHeight;

    public final Vector3f vel = new Vector3f();
    /** Ballistic: locked impact point. Homing: last known target position. */
    public final Vector3f targetPos = new Vector3f();
    public int ttl;
}
