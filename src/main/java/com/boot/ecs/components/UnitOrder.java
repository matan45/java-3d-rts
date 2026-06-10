package com.boot.ecs.components;

import dev.dominion.ecs.api.Entity;
import org.joml.Vector3f;

/**
 * Player/AI intent, separate from raw movement. PathFollower stays a dumb mover;
 * combat and harvest systems own what the path is for.
 */
public final class UnitOrder {

    public enum Kind { IDLE, MOVE, ATTACK_TARGET, ATTACK_MOVE, HARVEST }

    public Kind kind = Kind.IDLE;
    public Entity entity;
    public final Vector3f point = new Vector3f();
}
