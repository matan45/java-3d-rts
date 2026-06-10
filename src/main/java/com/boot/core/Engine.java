package com.boot.core;

import com.boot.ai.NavGrid;
import com.boot.ai.PathFinder;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.SupplyCash;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.Transform;
import com.boot.ecs.components.UnitKind;
import com.boot.audio.AudioEngine;
import com.boot.combat.CombatStats;
import com.boot.combat.TracerList;
import com.boot.ecs.components.ProductionQueue;
import com.boot.ecs.systems.CollisionSystem;
import com.boot.ecs.systems.CombatSystem;
import com.boot.ecs.systems.DeathSystem;
import com.boot.ecs.systems.DepositSystem;
import com.boot.ecs.systems.HarvestSystem;
import com.boot.ecs.systems.IncomeSystem;
import com.boot.ecs.systems.NavObstacleSync;
import com.boot.ecs.systems.ParticleSystem;
import com.boot.ecs.systems.PathFollowSystem;
import com.boot.ecs.systems.PhysxSyncSystem;
import com.boot.ecs.systems.PowerSystem;
import com.boot.ecs.systems.ProductionSystem;
import com.boot.ecs.systems.ProjectileSystem;
import com.boot.ecs.systems.RenderInterpSystem;
import com.boot.ecs.systems.SelectionSystem;
import com.boot.ecs.systems.TargetAcquireSystem;
import com.boot.ecs.systems.TerrainStickSystem;
import com.boot.ecs.systems.UnitSpawnSystem;
import com.boot.ecs.systems.VisionSystem;
import com.boot.ecs.systems.WreckSystem;
import com.boot.economy.BuildingEconomy;
import com.boot.economy.TeamEconomy;
import com.boot.economy.UpgradeState;
import com.boot.physics.BuildingCollider;
import com.boot.physics.PhysicsWorld;
import com.boot.physics.TerrainCollider;
import com.boot.render.FogTexture;
import com.boot.render.NavDebugMesh;
import com.boot.render.Renderer;
import com.boot.render.TerrainMesh;
import com.boot.ui.Hud;
import com.boot.ui.HudState;
import com.boot.ui.Minimap;
import com.boot.ui.MinimapPings;
import com.boot.units.UnitType;
import com.boot.world.BuildingGhost;
import com.boot.world.Heightmap;
import com.boot.world.PlacementValidator;
import com.boot.world.RtsCamera;
import com.boot.world.VisionGrid;
import dev.dominion.ecs.api.Entity;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.GL_MULTISAMPLE;

public final class Engine {

    private static final float FOOTPRINT_HALF = 3f;
    private static final float SELECTION_HEIGHT = 12f;
    private static final int DEFAULT_HP = 100;
    private static final float PILE_PICK_HALF = 2f;

    public static final int TICK_RATE = 30;
    public static final float TICK_DT = 1f / TICK_RATE;
    private static final int MAX_TICKS_PER_FRAME = 5;
    private static final float[] GAME_SPEEDS = { 1f, 2f, 4f };

    private Window window;
    private Input input;
    private Heightmap heightmap;
    private TerrainMesh terrainMesh;
    private RtsCamera camera;
    private Renderer renderer;
    private Hud hud;
    private Minimap minimap;
    private PhysicsWorld physics;
    private TerrainCollider terrainCollider;
    private BuildingCollider buildingCollider;
    private EcsWorld ecs;
    private VisionGrid visionGrid;
    private FogTexture fogTexture;

    private NavGrid navGrid;
    private PathFinder pathFinder;
    private NavDebugMesh navDebugMesh;
    private boolean showNavDebug = false;
    private final List<Vector3f> debugPath = new ArrayList<>();
    private Vector3f debugPathStart;

    private boolean lmbDragging;
    private float dragStartX, dragStartY;
    private static final float DRAG_THRESHOLD_SQ = 5f * 5f;

    private float tickAccumulator = 0f;
    private int gameSpeedIdx = 0;
    private GameSession session;

    private final SelectionSystem selectionSystem = new SelectionSystem();
    private final HarvestSystem harvestSystem = new HarvestSystem();
    private final DepositSystem depositSystem = new DepositSystem();
    private final TargetAcquireSystem targetAcquireSystem = new TargetAcquireSystem();
    private final CombatSystem combatSystem = new CombatSystem();
    private final DeathSystem deathSystem = new DeathSystem();
    private final ProjectileSystem projectileSystem = new ProjectileSystem();
    private final ProductionSystem productionSystem = new ProductionSystem();
    private final ParticleSystem particleSystem = new ParticleSystem();
    private final UpgradeState upgrades = new UpgradeState();
    private final AudioEngine audio = new AudioEngine();
    private CombatStats stats;
    private int tickIndex;
    private final TeamEconomy economy = new TeamEconomy(TICK_RATE);
    private final GameEvents events = new GameEvents();
    private final TracerList tracers = new TracerList();
    private final ControlGroups controlGroups = new ControlGroups();
    private final MinimapPings pings = new MinimapPings();

    private int lastRecallIdx = -1;
    private double lastRecallTime;

    private static final long WORLD_SEED = 0xC0FFEEL;

    public void run() {
        try {
            init();
            loop();
        } finally {
            dispose();
        }
    }

    private void init() {
        window = new Window("Java 3D RTS", 1600, 900);
        input = new Input(window);

        int mapSize = 256;
        float quad = 1.0f;
        float vScale = 30f;
        float worldExtent = (mapSize - 1) * quad;
        float plateauMargin = 40f;
        float plateauInner = 22f;
        float plateauOuter = 42f;
        float plateauHeight = 8f;
        float near = plateauMargin;
        float far = worldExtent - plateauMargin;
        List<Heightmap.Plateau> plateaus = List.of(
                new Heightmap.Plateau(near, near, plateauInner, plateauOuter, plateauHeight),
                new Heightmap.Plateau(far,  near, plateauInner, plateauOuter, plateauHeight),
                new Heightmap.Plateau(near, far,  plateauInner, plateauOuter, plateauHeight),
                new Heightmap.Plateau(far,  far,  plateauInner, plateauOuter, plateauHeight)
        );
        heightmap = new Heightmap(mapSize, quad, vScale, WORLD_SEED, plateaus);
        terrainMesh = new TerrainMesh(heightmap);

        stats = CombatStats.load();
        ecs = new EcsWorld();
        ecs.attachStats(stats);
        ecs.attachUpgrades(upgrades);
        audio.init();

        physics = new PhysicsWorld();
        terrainCollider = new TerrainCollider(physics, heightmap);
        buildingCollider = new BuildingCollider(physics);
        physics.step(0.001f);
        ecs.attachPhysics(physics);

        navGrid = new NavGrid(heightmap, 2.0f, 0.18f * heightmap.maxHeight());
        pathFinder = new PathFinder(navGrid);
        navDebugMesh = new NavDebugMesh(navGrid);

        camera = new RtsCamera();
        if (!heightmap.plateaus().isEmpty()) {
            Heightmap.Plateau home = heightmap.plateaus().get(0);
            camera.target().set(home.worldX(), home.targetHeight(), home.worldZ());
        } else {
            camera.target().set(heightmap.worldSize() * 0.5f, 0f, heightmap.worldSize() * 0.5f);
        }

        renderer = new Renderer();
        hud = new Hud();
        hud.init(window.handle());
        minimap = new Minimap(heightmap);
        hud.attachMinimap(minimap);
        hud.attachEcs(ecs);
        hud.attachWorld(renderer, tracers);

        hud.state().economy = economy;
        hud.state().upgrades = upgrades;
        hud.state().stats = stats;
        hud.attachPings(pings);

        visionGrid = new VisionGrid(heightmap.worldSize(), 2.0f);
        hud.attachVisionGrid(visionGrid);

        session = new GameSession(ecs, heightmap, buildingCollider,
                navGrid, pathFinder, visionGrid, economy, stats, upgrades);
        session.start(WORLD_SEED);
        NavObstacleSync.rebuild(ecs, navGrid);
        navDebugMesh.rebuild(navGrid);

        fogTexture = new FogTexture(visionGrid.width(), visionGrid.height());
        VisionSystem.step(ecs, visionGrid, Team.PLAYER);
        fogTexture.update(visionGrid);
        minimap.update(visionGrid);

        recomputeMapCash(hud.state());

        glEnable(GL_DEPTH_TEST);
        glEnable(GL_MULTISAMPLE);
        glEnable(GL_CULL_FACE);
        glCullFace(GL_BACK);
    }

    private void loop() {
        double lastTime = glfwGetTime();

        while (!window.shouldClose()) {
            double now = glfwGetTime();
            float dt = (float) (now - lastTime);
            lastTime = now;

            input.beginFrame();

            if (input.isKeyPressed(GLFW_KEY_ESCAPE)) {
                window.requestClose();
            }

            camera.update(input, heightmap, window, dt);
            camera.updateMatrices(window.aspect());

            Vector3f hover = renderer.pickTerrain(
                    input.cursorX(), input.cursorY(),
                    window, camera, physics,
                    input.gameWantsMouse());

            if (input.isKeyJustPressed(GLFW_KEY_F3)) {
                showNavDebug = !showNavDebug;
            }
            if (input.isKeyJustPressed(GLFW_KEY_F5)) {
                if (stats.reload()) {
                    System.out.println("[stats] combat.properties reloaded");
                }
            }
            if (input.isKeyJustPressed(GLFW_KEY_F6)) {
                gameSpeedIdx = (gameSpeedIdx + 1) % GAME_SPEEDS.length;
                System.out.println("[speed] " + GAME_SPEEDS[gameSpeedIdx] + "x");
            }
            if (input.isKeyJustPressed(GLFW_KEY_F4) && hover != null) {
                if (debugPathStart == null) {
                    debugPathStart = new Vector3f(hover);
                    debugPath.clear();
                } else {
                    int sx = navGrid.toCellI(debugPathStart.x);
                    int sz = navGrid.toCellJ(debugPathStart.z);
                    int gx = navGrid.toCellI(hover.x);
                    int gz = navGrid.toCellJ(hover.z);
                    pathFinder.findPathToNearest(sx, sz, gx, gz, 24, debugPath);
                    debugPathStart = null;
                }
            }

            HudState state = hud.state();

            if (state.restartRequested) {
                state.restartRequested = false;
                restartMatch(state);
            }

            BuildingGhost ghost = null;
            boolean ghostValid = false;
            if (state.pendingPlacementType != null) {
                ghostValid = isPlacementValid(hover, state);
                if (input.isMousePressed(GLFW_MOUSE_BUTTON_RIGHT)) {
                    state.pendingPlacementType = null;
                } else if (input.isMousePressed(GLFW_MOUSE_BUTTON_LEFT) && ghostValid) {
                    Entity entity = session.placeBuilding(state.pendingPlacementType,
                            Team.PLAYER, hover.x, hover.z, FOOTPRINT_HALF, true);
                    if (entity != null) {
                        navDebugMesh.rebuild(navGrid);
                        state.pendingPlacementType = null;
                    }
                } else if (hover != null) {
                    ghost = new BuildingGhost(
                            state.pendingPlacementType,
                            hover.x, hover.y, hover.z, FOOTPRINT_HALF);
                }
            } else {
                handleSelectionInput(state, hover);
            }

            handleControlGroups(state);

            audio.setListener(camera.target());

            if (session.outcome() == GameSession.Outcome.PLAYING) {
                tickAccumulator += dt * GAME_SPEEDS[gameSpeedIdx];
                int ticksRun = 0;
                while (tickAccumulator >= TICK_DT && ticksRun < MAX_TICKS_PER_FRAME) {
                    tick(state);
                    tickAccumulator -= TICK_DT;
                    ticksRun++;
                }
                if (ticksRun == MAX_TICKS_PER_FRAME && tickAccumulator >= TICK_DT) {
                    tickAccumulator = 0f; // spiral-of-death guard: drop unpayable sim debt
                }
            } else {
                tickAccumulator = 0f; // match over: freeze the sim, keep rendering
            }
            session.syncHud(state);
            float alpha = Math.min(1f, tickAccumulator / TICK_DT);

            renderer.render(window, camera, terrainMesh, ecs,
                    ghost, ghostValid,
                    showNavDebug ? navDebugMesh : null,
                    debugPath,
                    visionGrid, fogTexture, alpha);

            hud.frame(dt, window, camera, hover, alpha);

            input.endFrame();
            window.swapAndPoll();
        }
    }

    /** One fixed 30 Hz simulation step. All sim durations count in ticks, not seconds. */
    private void tick(HudState state) {
        RenderInterpSystem.snapshot(ecs);

        state.cashPerSecond = IncomeSystem.totalRate(ecs, Team.PLAYER);
        economy.tickIncome(Team.PLAYER, state.cashPerSecond);
        economy.tickIncome(Team.ENEMY,
                IncomeSystem.totalRate(ecs, Team.ENEMY) + session.aiIncomeBonus());

        int[] playerPower = PowerSystem.compute(ecs, Team.PLAYER);
        int[] enemyPower = PowerSystem.compute(ecs, Team.ENEMY);
        state.powerProduced = playerPower[0];
        state.powerConsumed = playerPower[1];
        session.setPowerState(playerPower[1] > playerPower[0], enemyPower[1] > enemyPower[0]);

        session.aiStep();
        productionSystem.step(ecs, stats, navGrid, pathFinder,
                session::lowPower, (tickIndex & 1) == 1);
        targetAcquireSystem.step(ecs, visionGrid, stats);
        combatSystem.step(ecs, navGrid, pathFinder, tracers, events, stats,
                upgrades, session::lowPower);
        PathFollowSystem.step(ecs, TICK_DT);
        projectileSystem.step(ecs, heightmap, targetAcquireSystem.hash(), events, stats);
        harvestSystem.step(ecs, TICK_DT, state, navGrid, pathFinder);
        depositSystem.step(ecs, economy, events, navGrid, pathFinder);
        CollisionSystem.step(ecs);
        TerrainStickSystem.step(ecs, heightmap);
        deathSystem.step(ecs, buildingCollider, state, events, controlGroups);
        WreckSystem.step(ecs);
        particleSystem.step(ecs);
        PhysxSyncSystem.step(ecs, physics);
        physics.step(TICK_DT);
        VisionSystem.step(ecs, visionGrid, Team.PLAYER);
        fogTexture.update(visionGrid);
        minimap.update(visionGrid);
        tracers.tick();
        for (GameEvents.Event e : events.events()) {
            if (e.type() == GameEvents.Type.UNIT_DAMAGED) pings.add(e.x(), e.z());
        }
        pings.tick();
        particleSystem.spawnFromEvents(ecs, events, tickIndex);
        audio.consume(events);
        events.clear();
        tickIndex++;

        RenderInterpSystem.capture(ecs);
        ecs.flushDestroys();

        boolean navDirty = harvestSystem.consumeNavDirty()
                | deathSystem.consumeNavDirty()
                | session.consumeNavDirty();
        if (navDirty) {
            NavObstacleSync.rebuild(ecs, navGrid);
            navDebugMesh.rebuild(navGrid);
        }
        session.updateOutcome();
    }

    private void handleSelectionInput(HudState state, Vector3f hover) {
        boolean lmbHeld = input.isMouseHeldAny(GLFW_MOUSE_BUTTON_LEFT);
        boolean lmbPressed = input.isMousePressed(GLFW_MOUSE_BUTTON_LEFT);

        if (lmbPressed && hover != null) {
            lmbDragging = true;
            dragStartX = (float) input.cursorX();
            dragStartY = (float) input.cursorY();
            state.dragActive = false;
        }

        if (lmbDragging && lmbHeld) {
            float cx = (float) input.cursorX();
            float cy = (float) input.cursorY();
            float dx = cx - dragStartX;
            float dy = cy - dragStartY;
            if (dx * dx + dy * dy > DRAG_THRESHOLD_SQ) {
                state.dragActive = true;
                state.dragX0 = Math.min(dragStartX, cx);
                state.dragY0 = Math.min(dragStartY, cy);
                state.dragX1 = Math.max(dragStartX, cx);
                state.dragY1 = Math.max(dragStartY, cy);
            }
        }

        if (lmbDragging && !lmbHeld) {
            boolean shift = input.isKeyPressed(GLFW_KEY_LEFT_SHIFT)
                    || input.isKeyPressed(GLFW_KEY_RIGHT_SHIFT);
            if (state.dragActive) {
                selectUnitsInRect(state, shift);
            } else {
                handleSingleClickSelect(state, hover, shift);
            }
            lmbDragging = false;
            state.dragActive = false;
        }

        // RMB with only a production building selected sets its rally point
        if (!lmbDragging
                && input.isMousePressed(GLFW_MOUSE_BUTTON_RIGHT)
                && !selectionSystem.anySelected(ecs)
                && state.selectedBuilding != null
                && state.selectedBuilding.isEnabled()
                && TeamOwner.isPlayer(state.selectedBuilding)
                && hover != null) {
            ProductionQueue q = state.selectedBuilding.get(ProductionQueue.class);
            if (q != null) {
                q.rally.set(hover);
                q.hasRally = true;
            }
        }

        if (!lmbDragging
                && input.isMousePressed(GLFW_MOUSE_BUTTON_RIGHT)
                && selectionSystem.anySelected(ecs)) {
            boolean ctrl = input.isKeyPressed(GLFW_KEY_LEFT_CONTROL)
                    || input.isKeyPressed(GLFW_KEY_RIGHT_CONTROL);
            if (ctrl && hover != null) {
                selectionSystem.issueAttackMove(ecs, hover, navGrid, pathFinder);
                return;
            }
            Entity attackTarget = pickAttackTarget();
            if (attackTarget != null) {
                selectionSystem.issueAttack(ecs, attackTarget);
                return;
            }
            if (hover == null) return;
            boolean queue = input.isKeyPressed(GLFW_KEY_LEFT_SHIFT)
                    || input.isKeyPressed(GLFW_KEY_RIGHT_SHIFT);
            Entity pile = pileAt(hover);
            if (pile != null && selectionSystem.anyWorkerSelected(ecs)) {
                selectionSystem.issueHarvest(ecs, pile, navGrid, pathFinder);
            } else {
                selectionSystem.issueMove(ecs, hover, queue, navGrid, pathFinder);
            }
        }
    }

    private void handleControlGroups(HudState state) {
        boolean ctrl = input.isKeyPressed(GLFW_KEY_LEFT_CONTROL)
                || input.isKeyPressed(GLFW_KEY_RIGHT_CONTROL);
        for (int i = 1; i <= 9; i++) {
            if (!input.isKeyJustPressed(GLFW_KEY_0 + i)) continue;
            if (ctrl) {
                controlGroups.assign(i, selectionSystem.selectedUnits(ecs));
                continue;
            }
            List<Entity> group = controlGroups.group(i);
            if (group.isEmpty()) continue;
            selectionSystem.deselectAll(ecs);
            for (Entity e : group) selectionSystem.addToSelection(e);
            clearBuildingSelection(state);
            syncUnitSelection(state);

            double now = glfwGetTime();
            if (i == lastRecallIdx && now - lastRecallTime < 0.4) {
                centerCameraOn(group);
            }
            lastRecallIdx = i;
            lastRecallTime = now;
        }
    }

    private void centerCameraOn(List<Entity> group) {
        float cx = 0f, cz = 0f;
        int n = 0;
        for (Entity e : group) {
            Transform t = e.get(Transform.class);
            if (t == null) continue;
            cx += t.pos.x;
            cz += t.pos.z;
            n++;
        }
        if (n == 0) return;
        cx /= n;
        cz /= n;
        camera.target().set(cx, heightmap.heightAt(cx, cz), cz);
    }

    /** Enemy unit (must be currently visible) or enemy building (must be explored) under the cursor. */
    private Entity pickAttackTarget() {
        Entity enemyUnit = renderer.pickUnit(
                input.cursorX(), input.cursorY(),
                window, camera, ecs, selectionSystem, input.gameWantsMouse(), false);
        if (enemyUnit != null) {
            Transform t = enemyUnit.get(Transform.class);
            if (t != null && visionGrid.stateAtWorld(t.pos.x, t.pos.z) == VisionGrid.VISIBLE) {
                return enemyUnit;
            }
        }
        Entity enemyBuilding = renderer.pickBuilding(
                input.cursorX(), input.cursorY(),
                window, camera, ecs, SELECTION_HEIGHT,
                input.gameWantsMouse(), false);
        if (enemyBuilding != null) {
            Transform t = enemyBuilding.get(Transform.class);
            if (t != null && visionGrid.stateAtWorld(t.pos.x, t.pos.z) != VisionGrid.UNEXPLORED) {
                return enemyBuilding;
            }
        }
        return null;
    }

    private void handleSingleClickSelect(HudState state, Vector3f hover, boolean shift) {
        Entity hitUnit = renderer.pickUnit(
                input.cursorX(), input.cursorY(),
                window, camera, ecs, selectionSystem, input.gameWantsMouse(), true);
        if (hitUnit != null) {
            clearBuildingSelection(state);
            if (shift) {
                selectionSystem.addToSelection(hitUnit);
            } else {
                selectionSystem.selectSingle(ecs, hitUnit);
            }
            syncUnitSelection(state);
            return;
        }
        Entity hitBuilding = renderer.pickBuilding(
                input.cursorX(), input.cursorY(),
                window, camera, ecs, SELECTION_HEIGHT,
                input.gameWantsMouse(), true);
        if (hitBuilding != null) {
            selectionSystem.deselectAll(ecs);
            syncUnitSelection(state);
            BuildingType bt = hitBuilding.get(BuildingType.class);
            HealthState hp = hitBuilding.get(HealthState.class);
            state.selectedBuilding = hitBuilding;
            state.selectionName = bt != null ? bt.name() : "";
            state.selectionType = "Structure";
            state.selectionHp = hp != null ? hp.hp : DEFAULT_HP;
            state.selectionMaxHp = hp != null ? hp.maxHp : DEFAULT_HP;
            state.selectionVeterancy = 0;
            return;
        }
        if (hover != null) {
            selectionSystem.deselectAll(ecs);
            syncUnitSelection(state);
            clearBuildingSelection(state);
        }
    }

    private final float[] projScratch = new float[2];

    private void selectUnitsInRect(HudState state, boolean shift) {
        if (!shift) selectionSystem.deselectAll(ecs);
        ecs.dominion().findEntitiesWith(Transform.class, UnitKind.class)
                .stream().forEach(r -> {
                    if (!TeamOwner.isPlayer(r.entity())) return;
                    Transform t = r.comp1();
                    UnitKind k = r.comp2();
                    float cx = t.pos.x;
                    float cy = t.pos.y + k.type().height * 0.5f;
                    float cz = t.pos.z;
                    if (!renderer.projectToScreen(cx, cy, cz, camera, window, projScratch)) return;
                    float sx = projScratch[0];
                    float sy = projScratch[1];
                    if (sx >= state.dragX0 && sx <= state.dragX1
                            && sy >= state.dragY0 && sy <= state.dragY1) {
                        selectionSystem.addToSelection(r.entity());
                    }
                });
        clearBuildingSelection(state);
        syncUnitSelection(state);
    }

    private void recomputeMapCash(HudState state) {
        int[] total = { 0 };
        ecs.dominion().findEntitiesWith(SupplyCash.class)
                .stream().forEach(r -> total[0] += r.comp().cash);
        state.mapCashAvailable = total[0];
    }

    private void restartMatch(HudState state) {
        session.setDifficulty(state.pendingDifficulty);
        session.reset();
        NavObstacleSync.rebuild(ecs, navGrid);
        navDebugMesh.rebuild(navGrid);
        controlGroups.clearAll();
        tracers.clear();
        pings.clear();
        events.clear();
        state.selectedUnits.clear();
        state.clearBuildingSelection();
        state.pendingPlacementType = null;
        state.dragActive = false;
        state.gameTimeSeconds = 0;
        recomputeMapCash(state);
        lmbDragging = false;
        tickAccumulator = 0f;
        if (!heightmap.plateaus().isEmpty()) {
            Heightmap.Plateau home = heightmap.plateaus().get(0);
            camera.target().set(home.worldX(), home.targetHeight(), home.worldZ());
        }
    }

    private Entity pileAt(Vector3f world) {
        Entity[] best = { null };
        ecs.dominion().findEntitiesWith(Transform.class, SupplyCash.class)
                .stream().forEach(r -> {
                    if (r.comp2().cash <= 0) return;
                    Transform t = r.comp1();
                    if (Math.abs(t.pos.x - world.x) <= PILE_PICK_HALF
                            && Math.abs(t.pos.z - world.z) <= PILE_PICK_HALF) {
                        best[0] = r.entity();
                    }
                });
        return best[0];
    }

    private void clearBuildingSelection(HudState state) {
        state.clearBuildingSelection();
    }

    private void syncUnitSelection(HudState state) {
        state.selectedUnits.clear();
        state.selectedUnits.addAll(selectionSystem.selectedUnits(ecs));
    }

    private boolean isPlacementValid(Vector3f hover, HudState state) {
        if (hover == null) return false;
        if (!economy.canAfford(Team.PLAYER, BuildingEconomy.cost(state.pendingPlacementType))) return false;
        return PlacementValidator.isValid(heightmap, ecs, hover.x, hover.z, FOOTPRINT_HALF);
    }

    private void dispose() {
        audio.dispose();
        if (hud != null) hud.dispose();
        if (navDebugMesh != null) navDebugMesh.dispose();
        if (renderer != null) renderer.dispose();
        if (fogTexture != null) fogTexture.dispose();
        if (minimap != null) minimap.dispose();
        if (terrainMesh != null) terrainMesh.dispose();
        if (ecs != null) ecs.shutdown();
        if (buildingCollider != null) buildingCollider.dispose();
        if (terrainCollider != null) terrainCollider.dispose();
        if (physics != null) physics.dispose();
        if (input != null) input.dispose();
        if (window != null) window.dispose();
    }
}
