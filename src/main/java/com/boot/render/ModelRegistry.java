package com.boot.render;

import com.boot.render.ProceduralTexture.Tile;
import com.boot.ui.HudState;
import com.boot.units.UnitType;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * Procedurally assembled low-poly models for every unit and building —
 * distinct silhouettes, atlas-textured, team-color patches. Built once at
 * startup, one draw call per entity. Local space: Y up from ground, facing +Z.
 */
public final class ModelRegistry {

    private final Map<UnitType, TexturedMesh> units = new EnumMap<>(UnitType.class);
    private final Map<String, TexturedMesh> buildings = new HashMap<>();
    private final TexturedMesh supplyPile;

    public ModelRegistry() {
        for (UnitType type : UnitType.values()) {
            units.put(type, buildUnit(type));
        }
        for (String name : HudState.STRUCTURES) {
            buildings.put(name, buildBuilding(name));
        }
        supplyPile = new ModelBuilder()
                .box(Tile.CRATE, -0.8f, 0.7f, -0.6f, 0.9f, 0.7f, 0.9f)
                .box(Tile.CRATE, 0.9f, 0.6f, 0.5f, 0.8f, 0.6f, 0.8f)
                .box(Tile.CRATE, 0.0f, 1.7f, -0.1f, 0.7f, 0.5f, 0.7f)
                .build();
    }

    public TexturedMesh unit(UnitType type) { return units.get(type); }
    public TexturedMesh building(String name) { return buildings.get(name); }
    public TexturedMesh pile() { return supplyPile; }

    private static TexturedMesh buildUnit(UnitType type) {
        float r = type.radius;
        float h = type.height;
        ModelBuilder b = new ModelBuilder();
        switch (type) {
            case RANGER -> infantry(b, r, h, false);
            case MISSILE_DEFENDER -> infantry(b, r, h, true);
            case DOZER -> dozer(b, r, h);
            case HUMVEE -> humvee(b, r, h);
            case CRUSADER -> crusader(b, r, h);
        }
        return b.build();
    }

    private static void infantry(ModelBuilder b, float r, float h, boolean rocket) {
        b.box(Tile.DESERT, -0.22f * r, 0.25f * h, 0f, 0.16f * r, 0.25f * h, 0.20f * r);  // legs
        b.box(Tile.DESERT, 0.22f * r, 0.25f * h, 0f, 0.16f * r, 0.25f * h, 0.20f * r);
        b.box(Tile.CAMO, 0f, 0.62f * h, 0f, 0.42f * r, 0.16f * h, 0.26f * r);            // torso
        b.box(Tile.DESERT, 0f, 0.87f * h, 0f, 0.17f * r, 0.10f * h, 0.17f * r);          // head
        b.box(Tile.TEAM, 0f, 0.66f * h, -0.30f * r, 0.20f * r, 0.07f * h, 0.05f * r);    // team pack
        if (rocket) {
            b.boxRotX(Tile.GUNMETAL, 0.42f * r, 0.86f * h, -0.05f * r,
                    0.12f * r, 0.10f * h, 0.55f * r, -0.35f);                            // shoulder tube
        } else {
            b.box(Tile.GUNMETAL, 0.34f * r, 0.60f * h, 0.30f * r, 0.06f * r, 0.045f * h, 0.45f * r); // rifle
        }
    }

    private static void dozer(ModelBuilder b, float r, float h) {
        b.box(Tile.RUBBER, -0.62f * r, 0.18f * h, 0f, 0.22f * r, 0.18f * h, 0.85f * r);  // tracks
        b.box(Tile.RUBBER, 0.62f * r, 0.18f * h, 0f, 0.22f * r, 0.18f * h, 0.85f * r);
        b.box(Tile.DESERT, 0f, 0.45f * h, -0.05f * r, 0.62f * r, 0.20f * h, 0.72f * r);  // hull
        b.box(Tile.WINDOWS, 0f, 0.78f * h, -0.28f * r, 0.40f * r, 0.20f * h, 0.32f * r); // cab
        b.box(Tile.GUNMETAL, 0f, 0.32f * h, 0.92f * r, 0.78f * r, 0.26f * h, 0.08f * r); // blade
        b.box(Tile.TEAM, 0f, 0.50f * h, -0.80f * r, 0.30f * r, 0.10f * h, 0.04f * r);    // team plate
    }

    private static void humvee(ModelBuilder b, float r, float h) {
        float wy = 0.16f * h;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                b.box(Tile.RUBBER, sx * 0.58f * r, wy, sz * 0.55f * r,
                        0.14f * r, 0.16f * h, 0.22f * r);                                 // wheels
            }
        }
        b.box(Tile.DESERT, 0f, 0.42f * h, 0f, 0.60f * r, 0.16f * h, 0.85f * r);          // hull
        b.box(Tile.WINDOWS, 0f, 0.68f * h, 0.05f * r, 0.48f * r, 0.14f * h, 0.48f * r);  // cabin
        b.box(Tile.GUNMETAL, 0f, 0.88f * h, -0.10f * r, 0.10f * r, 0.08f * h, 0.10f * r); // turret base
        b.prismZ(Tile.GUNMETAL, 0f, 0.92f * h, 0.18f * r, 0.035f * r, 0.30f * r, 6);     // MG barrel
        b.box(Tile.TEAM, 0f, 0.52f * h, 0.78f * r, 0.28f * r, 0.06f * h, 0.05f * r);     // hood patch
    }

    private static void crusader(ModelBuilder b, float r, float h) {
        b.box(Tile.RUBBER, -0.66f * r, 0.18f * h, 0f, 0.24f * r, 0.18f * h, 0.92f * r);  // tracks
        b.box(Tile.RUBBER, 0.66f * r, 0.18f * h, 0f, 0.24f * r, 0.18f * h, 0.92f * r);
        b.box(Tile.CAMO, 0f, 0.44f * h, 0f, 0.64f * r, 0.16f * h, 0.88f * r);            // hull
        b.box(Tile.CAMO, 0f, 0.74f * h, -0.10f * r, 0.42f * r, 0.16f * h, 0.46f * r);    // turret
        b.prismZ(Tile.GUNMETAL, 0f, 0.76f * h, 0.62f * r, 0.06f * r, 0.62f * r, 8);      // cannon
        b.box(Tile.TEAM, 0f, 0.92f * h, -0.26f * r, 0.16f * r, 0.035f * h, 0.12f * r);   // hatch
    }

    private static TexturedMesh buildBuilding(String name) {
        ModelBuilder b = new ModelBuilder();
        switch (name) {
            case "Command Center" -> {
                b.box(Tile.CONCRETE, 0f, 1.1f, 0f, 3.0f, 1.1f, 2.6f);
                b.box(Tile.WINDOWS, 0f, 1.2f, 2.62f, 2.2f, 0.5f, 0.05f);
                b.box(Tile.CONCRETE, -0.9f, 3.2f, -0.6f, 1.3f, 1.2f, 1.3f);
                b.box(Tile.ROOF, -0.9f, 4.5f, -0.6f, 1.5f, 0.15f, 1.5f);
                b.prismY(Tile.GUNMETAL, 1.6f, 3.6f, -1.4f, 0.10f, 1.5f, 6);
                b.box(Tile.TEAM, -0.9f, 3.4f, 0.72f, 0.9f, 0.6f, 0.05f);
            }
            case "Power Plant" -> {
                b.box(Tile.CONCRETE, 0f, 1.0f, 0f, 2.7f, 1.0f, 2.3f);
                b.box(Tile.ROOF, 0f, 2.1f, 0f, 2.8f, 0.15f, 2.4f);
                b.prismY(Tile.CONCRETE, -1.1f, 3.4f, -0.7f, 0.75f, 1.6f, 8);
                b.prismY(Tile.CONCRETE, 1.1f, 3.4f, -0.7f, 0.75f, 1.6f, 8);
                b.box(Tile.HAZARD, 0f, 0.7f, 2.32f, 1.4f, 0.5f, 0.05f);
                b.box(Tile.TEAM, 0f, 1.8f, 2.32f, 0.6f, 0.3f, 0.05f);
            }
            case "Supply Center" -> {
                b.box(Tile.ROOF, 0f, 1.6f, -0.4f, 2.9f, 1.6f, 2.2f);
                b.box(Tile.CONCRETE, 0f, 0.4f, 2.2f, 2.9f, 0.4f, 0.8f);
                b.box(Tile.HAZARD, 0f, 1.4f, 1.82f, 1.6f, 1.0f, 0.05f);
                b.box(Tile.TEAM, 2.3f, 2.6f, -0.4f, 0.05f, 0.5f, 0.9f);
            }
            case "Barracks" -> {
                b.box(Tile.CAMO, 0f, 1.1f, 0f, 2.9f, 1.1f, 1.9f);
                b.box(Tile.ROOF, 0f, 2.35f, 0f, 3.05f, 0.18f, 2.05f);
                b.box(Tile.GUNMETAL, 0.9f, 0.8f, 1.92f, 0.7f, 0.8f, 0.05f);
                b.prismY(Tile.GUNMETAL, -2.4f, 2.8f, -1.3f, 0.07f, 1.4f, 6);
                b.box(Tile.TEAM, -2.05f, 3.7f, -1.3f, 0.35f, 0.25f, 0.04f);
            }
            case "War Factory" -> {
                b.box(Tile.ROOF, 0f, 2.0f, 0f, 3.0f, 2.0f, 2.7f);
                b.box(Tile.HAZARD, 0f, 1.5f, 2.72f, 1.9f, 1.5f, 0.05f);
                b.prismY(Tile.GUNMETAL, -2.2f, 4.7f, -1.8f, 0.4f, 1.0f, 8);
                b.box(Tile.TEAM, 0f, 3.6f, 2.72f, 1.0f, 0.35f, 0.05f);
            }
            case "Patriot Battery" -> {
                b.box(Tile.CONCRETE, 0f, 0.7f, 0f, 2.2f, 0.7f, 2.2f);
                b.boxRotX(Tile.GUNMETAL, -0.6f, 2.2f, 0f, 0.45f, 0.45f, 1.5f, -0.65f);
                b.boxRotX(Tile.GUNMETAL, 0.6f, 2.2f, 0f, 0.45f, 0.45f, 1.5f, -0.65f);
                b.box(Tile.TEAM, 0f, 1.5f, -1.6f, 0.5f, 0.3f, 0.05f);
            }
            case "Airfield" -> {
                b.box(Tile.CONCRETE, 0f, 0.25f, 0f, 3.0f, 0.25f, 2.8f);
                b.box(Tile.HAZARD, 0f, 0.52f, 0f, 0.4f, 0.02f, 2.6f);
                b.box(Tile.CONCRETE, 2.2f, 1.6f, -2.0f, 0.7f, 1.1f, 0.7f);
                b.box(Tile.WINDOWS, 2.2f, 2.9f, -2.0f, 0.85f, 0.35f, 0.85f);
                b.box(Tile.TEAM, 2.2f, 3.4f, -2.0f, 0.4f, 0.12f, 0.4f);
            }
            case "Strategy Center" -> {
                b.box(Tile.CONCRETE, 0f, 1.2f, 0f, 2.7f, 1.2f, 2.4f);
                b.box(Tile.ROOF, 0f, 2.9f, 0f, 2.0f, 0.6f, 1.8f);
                b.box(Tile.ROOF, 0f, 3.9f, 0f, 1.2f, 0.5f, 1.1f);
                b.prismY(Tile.GUNMETAL, 1.5f, 4.4f, 1.2f, 0.08f, 1.6f, 6);
                b.prismY(Tile.GUNMETAL, -1.5f, 4.0f, 1.2f, 0.08f, 1.2f, 6);
                b.box(Tile.TEAM, 0f, 2.9f, 1.85f, 0.8f, 0.35f, 0.05f);
            }
            case "Detention Camp" -> {
                b.box(Tile.CONCRETE, 0f, 0.9f, 2.5f, 2.6f, 0.9f, 0.18f);
                b.box(Tile.CONCRETE, 0f, 0.9f, -2.5f, 2.6f, 0.9f, 0.18f);
                b.box(Tile.CONCRETE, 2.5f, 0.9f, 0f, 0.18f, 0.9f, 2.6f);
                b.box(Tile.CONCRETE, -2.5f, 0.9f, 0f, 0.18f, 0.9f, 2.6f);
                b.box(Tile.GUNMETAL, 1.6f, 2.4f, -1.6f, 0.45f, 0.9f, 0.45f);
                b.box(Tile.ROOF, 1.6f, 3.5f, -1.6f, 0.65f, 0.12f, 0.65f);
                b.box(Tile.TEAM, 0f, 1.5f, 2.52f, 0.6f, 0.25f, 0.05f);
            }
            case "Black Market" -> {
                b.box(Tile.DESERT, 0f, 1.0f, 0f, 2.3f, 1.0f, 1.9f);
                b.boxRotX(Tile.CAMO, 0f, 2.4f, 0f, 2.6f, 0.10f, 2.3f, 0.18f);
                b.box(Tile.CRATE, 1.9f, 0.5f, 1.6f, 0.5f, 0.5f, 0.5f);
                b.box(Tile.CRATE, 1.4f, 0.4f, 2.3f, 0.4f, 0.4f, 0.4f);
                b.box(Tile.TEAM, -1.6f, 1.7f, 1.92f, 0.5f, 0.25f, 0.04f);
            }
            default -> {
                b.box(Tile.CONCRETE, 0f, 1.2f, 0f, 2.6f, 1.2f, 2.4f);
                b.box(Tile.ROOF, 0f, 2.55f, 0f, 2.75f, 0.18f, 2.55f);
            }
        }
        return b.build();
    }

    public void dispose() {
        for (TexturedMesh m : units.values()) m.dispose();
        for (TexturedMesh m : buildings.values()) m.dispose();
        supplyPile.dispose();
    }
}
