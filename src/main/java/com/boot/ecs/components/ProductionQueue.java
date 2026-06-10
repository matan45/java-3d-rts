package com.boot.ecs.components;

import org.joml.Vector3f;

import java.util.ArrayDeque;

/**
 * Build queue on a unit-producing building. Entries are unit display names;
 * the head entry accrues progressTicks until its buildTicks complete.
 */
public final class ProductionQueue {

    public static final int MAX_QUEUE = 5;

    public final ArrayDeque<String> queue = new ArrayDeque<>();
    public int progressTicks;
    public final Vector3f rally = new Vector3f();
    public boolean hasRally;
}
