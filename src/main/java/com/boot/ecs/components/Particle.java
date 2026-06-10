package com.boot.ecs.components;

import org.joml.Vector3f;

/** Cosmetic debris cube: ballistic flight, fixed lifetime, no gameplay effect. */
public final class Particle {

    public final Vector3f vel = new Vector3f();
    public int ttl;
    public float size;
    public float r, g, b;
}
