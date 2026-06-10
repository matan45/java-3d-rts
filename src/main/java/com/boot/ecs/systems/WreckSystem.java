package com.boot.ecs.systems;

import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.Wreck;

public final class WreckSystem {

    private WreckSystem() {}

    public static void step(EcsWorld ecs) {
        ecs.dominion().findEntitiesWith(Wreck.class)
                .stream().forEach(r -> {
                    if (--r.comp().ttl <= 0) ecs.requestDestroy(r.entity());
                });
    }
}
