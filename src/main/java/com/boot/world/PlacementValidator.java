package com.boot.world;

import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.Transform;
import org.joml.Vector3f;

/**
 * Terrain + overlap rules for building placement — the single validator the
 * HUD ghost AND the skirmish AI go through. Affordability is the caller's
 * concern (each team debits its own economy).
 */
public final class PlacementValidator {

    public static final float MAX_SLOPE_DELTA = 1.5f;

    private PlacementValidator() {}

    public static boolean isValid(Heightmap heightmap, EcsWorld ecs, float cx, float cz, float half) {
        float a = heightmap.heightAt(cx - half, cz - half);
        float b = heightmap.heightAt(cx + half, cz - half);
        float c = heightmap.heightAt(cx - half, cz + half);
        float d = heightmap.heightAt(cx + half, cz + half);
        float min = Math.min(Math.min(a, b), Math.min(c, d));
        float max = Math.max(Math.max(a, b), Math.max(c, d));
        if (max - min > MAX_SLOPE_DELTA) return false;

        boolean[] overlap = { false };
        ecs.dominion().findEntitiesWith(Transform.class, BuildingType.class)
                .stream().forEach(r -> {
                    if (overlap[0]) return;
                    Vector3f p = r.comp1().pos;
                    float bh = r.comp2().halfSize();
                    if (Math.abs(p.x - cx) < (bh + half) && Math.abs(p.z - cz) < (bh + half)) {
                        overlap[0] = true;
                    }
                });
        return !overlap[0];
    }
}
