package com.boot.ecs.components;

import org.joml.Vector3f;

/**
 * Previous/current sim-tick pose, lerped by the renderer with the tick
 * accumulator alpha so fixed-tick movement stays smooth at any frame rate.
 */
public final class RenderTransform {

    public final Vector3f prev = new Vector3f();
    public final Vector3f curr = new Vector3f();
    public float prevHeading;
    public float currHeading;

    public RenderTransform(float x, float y, float z) {
        prev.set(x, y, z);
        curr.set(x, y, z);
    }
}
