package com.boot.render;

import com.boot.core.Window;
import com.boot.ecs.EcsWorld;
import com.boot.combat.ProjectileKind;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.MovementState;
import com.boot.ecs.components.Particle;
import com.boot.ecs.components.PathFollower;
import com.boot.ecs.components.Projectile;
import com.boot.ecs.components.RenderTransform;
import com.boot.ecs.components.Wreck;
import com.boot.ecs.components.Selectable;
import com.boot.ecs.components.SupplyCash;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.Transform;
import com.boot.ecs.components.UnitKind;
import com.boot.ecs.systems.SelectionSystem;
import com.boot.physics.PhysicsWorld;
import com.boot.world.BuildingGhost;
import com.boot.world.RtsCamera;
import com.boot.world.VisionGrid;
import dev.dominion.ecs.api.Entity;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.List;

import static org.lwjgl.opengl.GL11.*;

public final class Renderer {

    private final Shader terrainShader;
    private final Shader buildingShader;
    private final Shader modelShader;
    private final ProceduralTexture atlas;
    private final ModelRegistry models;
    private final Mesh cubeMesh;

    private final Matrix4f model = new Matrix4f();
    private final Vector3f lightDir = new Vector3f(-0.45f, -0.85f, -0.30f).normalize().negate();
    private final Vector3f ambient = new Vector3f(0.30f, 0.32f, 0.38f);

    private static final Vector3f TEAM_COLOR_PLAYER  = new Vector3f(0.25f, 0.55f, 1.00f);
    private static final Vector3f TEAM_COLOR_ENEMY   = new Vector3f(1.00f, 0.28f, 0.22f);
    private static final Vector3f TEAM_COLOR_NEUTRAL = new Vector3f(0.60f, 0.60f, 0.60f);

    private static final float[] GHOST_VALID         = { 0.40f, 1.20f, 0.50f, 0.50f };
    private static final float[] GHOST_INVALID       = { 1.40f, 0.35f, 0.35f, 0.50f };
    private static final float[] TEAM_RING_PLAYER    = { 0.25f, 0.55f, 1.00f, 1.00f };
    private static final float[] TEAM_RING_ENEMY     = { 1.00f, 0.30f, 0.30f, 1.00f };

    private final Vector3f rayOrigin = new Vector3f();
    private final Vector3f rayDir = new Vector3f();
    private final Vector3f pickResult = new Vector3f();

    public Renderer() {
        terrainShader = new Shader("/shaders/terrain.vert", "/shaders/terrain.frag");
        buildingShader = new Shader("/shaders/building.vert", "/shaders/building.frag");
        modelShader = new Shader("/shaders/model.vert", "/shaders/model.frag");
        atlas = new ProceduralTexture();
        models = new ModelRegistry();
        cubeMesh = buildUnitCube();
    }

    private static Vector3f teamColor(Team team) {
        if (team == Team.PLAYER) return TEAM_COLOR_PLAYER;
        if (team == Team.ENEMY) return TEAM_COLOR_ENEMY;
        return TEAM_COLOR_NEUTRAL;
    }

    private static Mesh buildUnitCube() {
        float[] verts = {
                -1, -1,  1,   1, -1,  1,   1,  1,  1,  -1,  1,  1,
                 1, -1, -1,  -1, -1, -1,  -1,  1, -1,   1,  1, -1,
                 1, -1,  1,   1, -1, -1,   1,  1, -1,   1,  1,  1,
                -1, -1, -1,  -1, -1,  1,  -1,  1,  1,  -1,  1, -1,
                -1,  1,  1,   1,  1,  1,   1,  1, -1,  -1,  1, -1,
                -1, -1, -1,   1, -1, -1,   1, -1,  1,  -1, -1,  1,
        };
        int[] idx = new int[36];
        for (int f = 0; f < 6; f++) {
            int base = f * 4;
            int o = f * 6;
            idx[o    ] = base;
            idx[o + 1] = base + 1;
            idx[o + 2] = base + 2;
            idx[o + 3] = base;
            idx[o + 4] = base + 2;
            idx[o + 5] = base + 3;
        }
        FloatBuffer vb = BufferUtils.createFloatBuffer(verts.length).put(verts);
        vb.flip();
        IntBuffer ib = BufferUtils.createIntBuffer(idx.length).put(idx);
        ib.flip();
        return new Mesh(vb, ib);
    }

    private final Vector3f lerpPos = new Vector3f();

    /** Interpolated render pose: prev/curr sim poses lerped by the tick accumulator alpha. */
    private Vector3f lerpedPos(dev.dominion.ecs.api.Entity e, Transform t, float alpha) {
        RenderTransform rt = e.get(RenderTransform.class);
        if (rt == null) return lerpPos.set(t.pos);
        return lerpPos.set(
                rt.prev.x + (rt.curr.x - rt.prev.x) * alpha,
                rt.prev.y + (rt.curr.y - rt.prev.y) * alpha,
                rt.prev.z + (rt.curr.z - rt.prev.z) * alpha);
    }

    private static float lerpedHeading(dev.dominion.ecs.api.Entity e, Transform t, float alpha) {
        RenderTransform rt = e.get(RenderTransform.class);
        if (rt == null) return t.heading;
        float d = rt.currHeading - rt.prevHeading;
        while (d > Math.PI) d -= (float) (2 * Math.PI);
        while (d < -Math.PI) d += (float) (2 * Math.PI);
        return rt.prevHeading + d * alpha;
    }

    public void render(Window window, RtsCamera camera, TerrainMesh terrain,
                       EcsWorld ecs,
                       BuildingGhost ghost, boolean ghostValid,
                       NavDebugMesh navDebug, List<Vector3f> debugPath,
                       VisionGrid visionGrid, FogTexture fogTexture, float alpha) {
        glViewport(0, 0, window.framebufferWidth(), window.framebufferHeight());
        glClearColor(0.50f, 0.65f, 0.82f, 1f);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);

        fogTexture.bind(0);
        terrainShader.bind();
        terrainShader.setMat4("uProj", camera.projection());
        terrainShader.setMat4("uView", camera.view());
        terrainShader.setMat4("uModel", model.identity());
        terrainShader.setVec3("uLightDir", lightDir);
        terrainShader.setVec3("uAmbient", ambient);
        terrainShader.setFloat("uMaxHeight", terrain.maxHeight());
        terrainShader.setInt("uFogTex", 0);
        terrainShader.setFloat("uWorldExtent", visionGrid.worldExtent());
        terrain.render();
        terrainShader.unbind();

        atlas.bind(1);
        modelShader.bind();
        modelShader.setMat4("uProj", camera.projection());
        modelShader.setMat4("uView", camera.view());
        modelShader.setVec3("uLightDir", lightDir);
        modelShader.setVec3("uAmbient", ambient);
        modelShader.setInt("uTex", 1);
        modelShader.setVec4("uTint", 1f, 1f, 1f, 1f);

        ecs.dominion().findEntitiesWith(Transform.class, BuildingType.class)
                .stream().forEach(r -> {
                    TexturedMesh mesh = models.building(r.comp2().name());
                    if (mesh == null) return;
                    Vector3f p = r.comp1().pos;
                    Team team = TeamOwner.teamOf(r.entity());
                    if (team == Team.ENEMY
                            && visionGrid.stateAtWorld(p.x, p.z) == VisionGrid.UNEXPLORED) return;
                    modelShader.setVec3("uTeamColor", teamColor(team));
                    model.identity().translate(p.x, p.y, p.z);
                    modelShader.setMat4("uModel", model);
                    mesh.render();
                });

        modelShader.setVec3("uTeamColor", TEAM_COLOR_NEUTRAL);
        ecs.dominion().findEntitiesWith(Transform.class, SupplyCash.class)
                .stream().forEach(r -> {
                    Vector3f p = r.comp1().pos;
                    if (visionGrid.stateAtWorld(p.x, p.z) == VisionGrid.UNEXPLORED) return;
                    model.identity().translate(p.x, p.y, p.z);
                    modelShader.setMat4("uModel", model);
                    models.pile().render();
                });

        ecs.dominion().findEntitiesWith(Transform.class, UnitKind.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    UnitKind k = r.comp2();
                    Team team = TeamOwner.teamOf(r.entity());
                    Vector3f p = lerpedPos(r.entity(), t, alpha);
                    if (team == Team.ENEMY
                            && visionGrid.stateAtWorld(p.x, p.z) != VisionGrid.VISIBLE) return;
                    modelShader.setVec3("uTeamColor", teamColor(team));
                    model.identity()
                            .translate(p.x, p.y, p.z)
                            .rotateY(lerpedHeading(r.entity(), t, alpha));
                    modelShader.setMat4("uModel", model);
                    models.unit(k.type()).render();
                });
        modelShader.unbind();

        buildingShader.bind();
        buildingShader.setMat4("uProj", camera.projection());
        buildingShader.setMat4("uView", camera.view());
        buildingShader.setVec3("uLightDir", lightDir);
        buildingShader.setVec3("uAmbient", ambient);

        ecs.dominion().findEntitiesWith(Transform.class, UnitKind.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    UnitKind k = r.comp2();
                    Team team = TeamOwner.teamOf(r.entity());
                    Vector3f p = lerpedPos(r.entity(), t, alpha);
                    if (team == Team.ENEMY
                            && visionGrid.stateAtWorld(p.x, p.z) != VisionGrid.VISIBLE) return;
                    float[] ring = team == Team.ENEMY ? TEAM_RING_ENEMY : TEAM_RING_PLAYER;
                    buildingShader.setVec4("uTint", ring[0], ring[1], ring[2], ring[3]);
                    float rad = k.type().radius * 1.4f;
                    model.identity()
                            .translate(p.x, p.y + 0.04f, p.z)
                            .scale(rad, 0.03f, rad);
                    buildingShader.setMat4("uModel", model);
                    cubeMesh.render();
                });
        ecs.dominion().findEntitiesWith(Transform.class, UnitKind.class, Selectable.class, PathFollower.class)
                .stream().forEach(r -> {
                    if (!TeamOwner.isPlayer(r.entity())) return;
                    if (!r.comp3().selected) return;
                    Transform t = r.comp1();
                    UnitKind k = r.comp2();
                    Vector3f p = lerpedPos(r.entity(), t, alpha);
                    float[] ringColor = selectionRingColor(r.comp4().state);
                    buildingShader.setVec4("uTint", ringColor[0], ringColor[1], ringColor[2], 1f);
                    float rad = k.type().radius * 1.6f;
                    model.identity()
                            .translate(p.x, p.y + 0.08f, p.z)
                            .scale(rad, 0.06f, rad);
                    buildingShader.setMat4("uModel", model);
                    cubeMesh.render();
                });

        ecs.dominion().findEntitiesWith(Transform.class, Projectile.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    Projectile p = r.comp2();
                    Vector3f pos = lerpedPos(r.entity(), t, alpha);
                    if (p.kind == ProjectileKind.HOMING) {
                        buildingShader.setVec4("uTint", 0.95f, 0.95f, 0.90f, 1f);
                        model.identity().translate(pos.x, pos.y, pos.z).scale(0.18f, 0.18f, 0.45f);
                    } else {
                        buildingShader.setVec4("uTint", 0.25f, 0.25f, 0.28f, 1f);
                        model.identity().translate(pos.x, pos.y, pos.z).scale(0.25f);
                    }
                    buildingShader.setMat4("uModel", model);
                    cubeMesh.render();
                });

        ecs.dominion().findEntitiesWith(Transform.class, Particle.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    Particle p = r.comp2();
                    buildingShader.setVec4("uTint", p.r, p.g, p.b, 1f);
                    model.identity().translate(t.pos.x, t.pos.y, t.pos.z).scale(p.size);
                    buildingShader.setMat4("uModel", model);
                    cubeMesh.render();
                });

        boolean hasWrecks = ecs.dominion().findEntitiesWith(Wreck.class).iterator().hasNext();
        if (hasWrecks) {
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            ecs.dominion().findEntitiesWith(Transform.class, Wreck.class)
                    .stream().forEach(r -> {
                        Transform t = r.comp1();
                        Wreck w = r.comp2();
                        float fade = w.ttl / (float) w.maxTtl;
                        buildingShader.setVec4("uTint", 0.12f, 0.11f, 0.10f, 0.75f * fade);
                        model.identity()
                                .translate(t.pos.x, t.pos.y + 0.15f, t.pos.z)
                                .scale(w.radius, 0.3f, w.radius);
                        buildingShader.setMat4("uModel", model);
                        cubeMesh.render();
                    });
            glDepthMask(true);
            glDisable(GL_BLEND);
        }

        if (ghost != null) {
            TexturedMesh mesh = models.building(ghost.name());
            if (mesh != null) {
                modelShader.bind();
                float[] tint = ghostValid ? GHOST_VALID : GHOST_INVALID;
                modelShader.setVec4("uTint", tint[0], tint[1], tint[2], tint[3]);
                modelShader.setVec3("uTeamColor", TEAM_COLOR_PLAYER);
                model.identity().translate(ghost.cx(), ghost.cy(), ghost.cz());
                modelShader.setMat4("uModel", model);

                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                glDepthMask(false);
                mesh.render();
                glDepthMask(true);
                glDisable(GL_BLEND);
                modelShader.setVec4("uTint", 1f, 1f, 1f, 1f);
                buildingShader.bind();
            }
        }

        if (navDebug != null) {
            buildingShader.setVec4("uTint", 0.20f, 0.95f, 0.30f, 0.55f);
            model.identity();
            buildingShader.setMat4("uModel", model);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            navDebug.render();
            glDepthMask(true);
            glDisable(GL_BLEND);
        }

        if (debugPath != null && !debugPath.isEmpty()) {
            buildingShader.setVec4("uTint", 1.00f, 0.90f, 0.10f, 1f);
            for (Vector3f wp : debugPath) {
                model.identity()
                        .translate(wp.x, wp.y + 0.6f, wp.z)
                        .scale(0.35f, 0.6f, 0.35f);
                buildingShader.setMat4("uModel", model);
                cubeMesh.render();
            }
        }

        buildingShader.unbind();
    }

    public Vector3f pickTerrain(double cursorX, double cursorY,
                                Window window, RtsCamera camera, PhysicsWorld physics,
                                boolean enabled) {
        if (!buildCursorRay(cursorX, cursorY, window, camera, enabled)) return null;

        return physics.raycastTerrain(
                rayOrigin.x, rayOrigin.y, rayOrigin.z,
                rayDir.x, rayDir.y, rayDir.z,
                3000f, pickResult);
    }

    public Entity pickUnit(double cursorX, double cursorY,
                           Window window, RtsCamera camera,
                           EcsWorld ecs, SelectionSystem selection, boolean enabled,
                           boolean playerOnly) {
        if (!buildCursorRay(cursorX, cursorY, window, camera, enabled)) return null;
        return selection.pickUnit(ecs, rayOrigin, rayDir, 3000f, playerOnly);
    }

    private final Matrix4f tmpVP = new Matrix4f();
    private final Vector4f tmpClip = new Vector4f();

    public boolean projectToScreen(float wx, float wy, float wz,
                                   RtsCamera camera, Window window,
                                   float[] outXY) {
        tmpVP.set(camera.projection()).mul(camera.view());
        tmpClip.set(wx, wy, wz, 1f);
        tmpVP.transform(tmpClip);
        if (tmpClip.w <= 0.0001f) return false;
        float ndcX = tmpClip.x / tmpClip.w;
        float ndcY = tmpClip.y / tmpClip.w;
        outXY[0] = (ndcX * 0.5f + 0.5f) * window.width();
        outXY[1] = (1f - (ndcY * 0.5f + 0.5f)) * window.height();
        return ndcX >= -1f && ndcX <= 1f && ndcY >= -1f && ndcY <= 1f;
    }

    public Entity pickBuilding(double cursorX, double cursorY,
                               Window window, RtsCamera camera,
                               EcsWorld ecs, float selectionHeight,
                               boolean enabled, boolean wantPlayer) {
        if (!buildCursorRay(cursorX, cursorY, window, camera, enabled)) return null;

        Entity[] best = { null };
        float[] bestT = { Float.MAX_VALUE };
        ecs.dominion().findEntitiesWith(Transform.class, BuildingType.class)
                .stream().forEach(r -> {
                    if (TeamOwner.isPlayer(r.entity()) != wantPlayer) return;
                    Vector3f p = r.comp1().pos;
                    float h = r.comp2().halfSize();
                    float t = intersectAABB(
                            rayOrigin.x, rayOrigin.y, rayOrigin.z,
                            rayDir.x, rayDir.y, rayDir.z,
                            p.x - h, p.y, p.z - h,
                            p.x + h, p.y + selectionHeight, p.z + h);
                    if (t >= 0 && t < bestT[0]) {
                        bestT[0] = t;
                        best[0] = r.entity();
                    }
                });
        return best[0];
    }

    private boolean buildCursorRay(double cursorX, double cursorY,
                                   Window window, RtsCamera camera, boolean enabled) {
        if (!enabled) return false;

        int fbw = window.framebufferWidth();
        int fbh = window.framebufferHeight();
        double scaleX = (double) fbw / Math.max(1, window.width());
        double scaleY = (double) fbh / Math.max(1, window.height());
        float px = (float) (cursorX * scaleX);
        float py = (float) (fbh - cursorY * scaleY);

        if (px < 0 || px > fbw || py < 0 || py > fbh) return false;

        Matrix4f viewProj = new Matrix4f(camera.projection()).mul(camera.view());
        int[] viewport = {0, 0, fbw, fbh};
        viewProj.unprojectRay(px, py, viewport, rayOrigin, rayDir);
        return true;
    }

    private static final float[] RING_IDLE     = { 0.25f, 0.95f, 1.00f };
    private static final float[] RING_MOVING   = { 0.30f, 1.00f, 0.40f };
    private static final float[] RING_HARVEST  = { 1.00f, 0.85f, 0.20f };
    private static final float[] RING_DEPOSIT  = { 1.00f, 1.00f, 0.50f };

    private static float[] selectionRingColor(MovementState s) {
        return switch (s) {
            case MOVING, MOVING_TO_PILE, MOVING_TO_BASE -> RING_MOVING;
            case HARVESTING -> RING_HARVEST;
            case DEPOSITING -> RING_DEPOSIT;
            default -> RING_IDLE;
        };
    }

    private static float intersectAABB(float ox, float oy, float oz,
                                       float dx, float dy, float dz,
                                       float minX, float minY, float minZ,
                                       float maxX, float maxY, float maxZ) {
        float invDx = 1f / dx, invDy = 1f / dy, invDz = 1f / dz;
        float tx1 = (minX - ox) * invDx, tx2 = (maxX - ox) * invDx;
        float ty1 = (minY - oy) * invDy, ty2 = (maxY - oy) * invDy;
        float tz1 = (minZ - oz) * invDz, tz2 = (maxZ - oz) * invDz;
        float tmin = Math.max(Math.max(Math.min(tx1, tx2), Math.min(ty1, ty2)), Math.min(tz1, tz2));
        float tmax = Math.min(Math.min(Math.max(tx1, tx2), Math.max(ty1, ty2)), Math.max(tz1, tz2));
        if (tmax < 0 || tmax < tmin) return -1f;
        return tmin > 0 ? tmin : tmax;
    }

    public void dispose() {
        models.dispose();
        atlas.dispose();
        cubeMesh.dispose();
        modelShader.dispose();
        buildingShader.dispose();
        terrainShader.dispose();
    }
}
