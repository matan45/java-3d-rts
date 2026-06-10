package com.boot.ecs.systems;

import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.RenderTransform;
import com.boot.ecs.components.Transform;

/**
 * snapshot() at the start of each sim tick (curr becomes prev),
 * capture() at the end (sim result becomes curr). The renderer lerps prev→curr.
 */
public final class RenderInterpSystem {

    private RenderInterpSystem() {}

    public static void snapshot(EcsWorld ecs) {
        ecs.dominion().findEntitiesWith(RenderTransform.class)
                .stream().forEach(r -> {
                    RenderTransform rt = r.comp();
                    rt.prev.set(rt.curr);
                    rt.prevHeading = rt.currHeading;
                });
    }

    public static void capture(EcsWorld ecs) {
        ecs.dominion().findEntitiesWith(Transform.class, RenderTransform.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    RenderTransform rt = r.comp2();
                    rt.curr.set(t.pos);
                    rt.currHeading = t.heading;
                });
    }
}
