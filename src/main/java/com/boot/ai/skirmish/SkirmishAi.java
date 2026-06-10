package com.boot.ai.skirmish;

import com.boot.ai.NavGrid;
import com.boot.ai.PathFinder;
import com.boot.core.GameSession;
import com.boot.economy.BuildingEconomy;
import com.boot.economy.TeamEconomy;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.Harvester;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.MovementState;
import com.boot.ecs.components.PathFollower;
import com.boot.ecs.components.ProductionQueue;
import com.boot.ecs.components.SupplyCash;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.Transform;
import com.boot.ecs.components.UnitKind;
import com.boot.ecs.components.UnitOrder;
import com.boot.ecs.components.Weapon;
import com.boot.units.UnitType;
import com.boot.world.Heightmap;
import com.boot.world.PlacementValidator;
import com.boot.world.VisionGrid;
import dev.dominion.ecs.api.Entity;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Utility-scored state machine for the skirmish opponent. Acts only through
 * the same paths the player uses (PlacementValidator + GameSession.placeBuilding,
 * UnitSpawnSystem, UnitOrder/PathFollower orders) and targets only what its
 * own VisionGrid has seen — no omniscient picks. The known exception: it knows
 * the player's START position, standard skirmish knowledge.
 */
public final class SkirmishAi {

    private static final int EVAL_PERIOD_TICKS = 30;
    private static final float FOOTPRINT_HALF = 3f;
    private static final String[] BUILD_ORDER = {
            "Power Plant", "Supply Center", "Barracks", "War Factory", "Patriot Battery"
    };
    private static final float[] RING_RADII = { 11f, 16f, 21f, 26f };
    private static final int RING_STEPS = 12;
    private static final int DOZER_TARGET = 2;
    private static final UnitType[] TRAIN_CYCLE = {
            UnitType.RANGER, UnitType.MISSILE_DEFENDER, UnitType.RANGER, UnitType.CRUSADER
    };

    private final EcsWorld ecs;
    private final TeamEconomy economy;
    private final NavGrid navGrid;
    private final PathFinder pathFinder;
    private final Heightmap heightmap;
    private final VisionGrid vision;
    private final float baseX, baseZ;
    private final float playerStartX, playerStartZ;

    private final List<Vector3f> scratch = new ArrayList<>();
    private int evalCounter;
    private int trainCycle;
    private boolean attacking;
    private int waveCooldownTicks;

    public SkirmishAi(EcsWorld ecs, TeamEconomy economy, NavGrid navGrid, PathFinder pathFinder,
                      Heightmap heightmap, VisionGrid vision,
                      float baseX, float baseZ, float playerStartX, float playerStartZ) {
        this.ecs = ecs;
        this.economy = economy;
        this.navGrid = navGrid;
        this.pathFinder = pathFinder;
        this.heightmap = heightmap;
        this.vision = vision;
        this.baseX = baseX;
        this.baseZ = baseZ;
        this.playerStartX = playerStartX;
        this.playerStartZ = playerStartZ;
    }

    public void step(GameSession session) {
        if (waveCooldownTicks > 0) waveCooldownTicks--;
        if (++evalCounter < EVAL_PERIOD_TICKS) return;
        evalCounter = 0;

        GameSession.Difficulty diff = session.difficulty();
        buildNext(session);
        manageDozers();
        trainArmy(diff);
        manageWave(diff);
    }

    private void buildNext(GameSession session) {
        String next = null;
        for (String name : BUILD_ORDER) {
            if (countOwnBuildings(name) == 0) {
                next = name;
                break;
            }
        }
        if (next == null || !economy.canAfford(Team.ENEMY, BuildingEconomy.cost(next))) return;

        for (float r : RING_RADII) {
            for (int i = 0; i < RING_STEPS; i++) {
                double angle = (Math.PI * 2.0 * i) / RING_STEPS + r * 0.31;
                float x = baseX + (float) Math.cos(angle) * r;
                float z = baseZ + (float) Math.sin(angle) * r;
                if (!PlacementValidator.isValid(heightmap, ecs, x, z, FOOTPRINT_HALF)) continue;
                session.placeBuilding(next, Team.ENEMY, x, z, FOOTPRINT_HALF, true);
                return;
            }
        }
    }

    private void manageDozers() {
        int dozers = 0;
        List<Entity> idleDozers = new ArrayList<>();
        for (var r : iterate(ecs.dominion().findEntitiesWith(Transform.class, UnitKind.class, PathFollower.class))) {
            if (TeamOwner.teamOf(r.entity()) != Team.ENEMY) continue;
            if (r.comp2().type() != UnitType.DOZER) continue;
            dozers++;
            Harvester h = r.entity().get(Harvester.class);
            if (h != null && r.comp3().state == MovementState.IDLE && h.carriedCash == 0) {
                idleDozers.add(r.entity());
            }
        }

        if (dozers + queuedOf("Dozer") < DOZER_TARGET && hasDropoff()) {
            Entity cc = findOwnBuilding("Command Center");
            ProductionQueue q = cc != null ? cc.get(ProductionQueue.class) : null;
            if (q != null && q.queue.size() < 2
                    && economy.tryDebit(Team.ENEMY, BuildingEconomy.unitCost("Dozer"))) {
                q.queue.add("Dozer");
            }
        }

        for (Entity dozer : idleDozers) sendToNearestPile(dozer);
    }

    /** Trains through the same ProductionQueue + build time the player uses. */
    private void trainArmy(GameSession.Difficulty diff) {
        if (countArmy() + countQueued() >= diff.waveSize) return;
        UnitType pick = TRAIN_CYCLE[trainCycle % TRAIN_CYCLE.length];
        if (pick == UnitType.CRUSADER && countOwnBuildings("War Factory") == 0) pick = UnitType.RANGER;
        Entity source = findOwnBuilding(pick == UnitType.CRUSADER ? "War Factory" : "Barracks");
        if (source == null) return;
        ProductionQueue q = source.get(ProductionQueue.class);
        if (q == null || q.queue.size() >= 3) return;
        if (!economy.tryDebit(Team.ENEMY, BuildingEconomy.unitCost(pick.label))) return;
        q.queue.add(pick.label);
        trainCycle++;
    }

    private void manageWave(GameSession.Difficulty diff) {
        int army = countArmy();
        if (!attacking && army >= diff.waveSize && waveCooldownTicks <= 0) {
            Vector3f target = pickAttackTarget();
            forEachArmyUnit(e -> orderAttackMove(e, target.x, target.z));
            attacking = true;
            return;
        }
        if (attacking && army * 3 <= diff.waveSize) {
            forEachArmyUnit(e -> orderMove(e, baseX, baseZ));
            attacking = false;
            waveCooldownTicks = diff.waveCooldownTicks;
        }
    }

    private int countArmy() {
        int[] count = { 0 };
        ecs.dominion().findEntitiesWith(UnitKind.class, HealthState.class, Weapon.class)
                .stream().forEach(r -> {
                    if (r.comp2().hp <= 0) return;
                    if (TeamOwner.teamOf(r.entity()) != Team.ENEMY) return;
                    count[0]++;
                });
        return count[0];
    }

    private int countQueued() {
        int[] count = { 0 };
        ecs.dominion().findEntitiesWith(BuildingType.class, ProductionQueue.class)
                .stream().forEach(r -> {
                    if (TeamOwner.teamOf(r.entity()) != Team.ENEMY) return;
                    count[0] += r.comp2().queue.size();
                });
        return count[0];
    }

    private int queuedOf(String unitLabel) {
        int[] count = { 0 };
        ecs.dominion().findEntitiesWith(BuildingType.class, ProductionQueue.class)
                .stream().forEach(r -> {
                    if (TeamOwner.teamOf(r.entity()) != Team.ENEMY) return;
                    for (String s : r.comp2().queue) if (s.equals(unitLabel)) count[0]++;
                });
        return count[0];
    }

    private void forEachArmyUnit(java.util.function.Consumer<Entity> action) {
        List<Entity> units = new ArrayList<>();
        ecs.dominion().findEntitiesWith(UnitKind.class, HealthState.class, Weapon.class)
                .stream().forEach(r -> {
                    if (r.comp2().hp <= 0) return;
                    if (TeamOwner.teamOf(r.entity()) != Team.ENEMY) return;
                    units.add(r.entity());
                });
        units.forEach(action);
    }

    /** Nearest player building this AI has actually seen; falls back to the player's start. */
    private Vector3f pickAttackTarget() {
        Vector3f best = new Vector3f(playerStartX, 0f, playerStartZ);
        float[] bestD2 = { Float.MAX_VALUE };
        boolean[] found = { false };
        ecs.dominion().findEntitiesWith(Transform.class, BuildingType.class, HealthState.class)
                .stream().forEach(r -> {
                    if (r.comp3().hp <= 0) return;
                    if (TeamOwner.teamOf(r.entity()) != Team.PLAYER) return;
                    Vector3f p = r.comp1().pos;
                    if (vision.stateAtWorld(p.x, p.z) == VisionGrid.UNEXPLORED) return;
                    float dx = p.x - baseX;
                    float dz = p.z - baseZ;
                    float d2 = dx * dx + dz * dz;
                    if (d2 < bestD2[0]) {
                        bestD2[0] = d2;
                        best.set(p);
                        found[0] = true;
                    }
                });
        if (!found[0]) best.set(playerStartX, 0f, playerStartZ);
        return best;
    }

    private void sendToNearestPile(Entity dozer) {
        Transform t = dozer.get(Transform.class);
        PathFollower pf = dozer.get(PathFollower.class);
        Harvester h = dozer.get(Harvester.class);
        if (t == null || pf == null || h == null) return;

        Entity[] bestPile = { null };
        float[] bestD2 = { Float.MAX_VALUE };
        ecs.dominion().findEntitiesWith(Transform.class, SupplyCash.class)
                .stream().forEach(r -> {
                    if (r.comp2().cash <= 0) return;
                    float dx = r.comp1().pos.x - t.pos.x;
                    float dz = r.comp1().pos.z - t.pos.z;
                    float d2 = dx * dx + dz * dz;
                    if (d2 < bestD2[0]) {
                        bestD2[0] = d2;
                        bestPile[0] = r.entity();
                    }
                });
        if (bestPile[0] == null) return;
        Transform pileT = bestPile[0].get(Transform.class);
        if (!pathTo(t, pf, pileT.pos.x, pileT.pos.z)) return;
        h.targetPile = bestPile[0];
        h.dropoff = null;
        pf.state = MovementState.MOVING_TO_PILE;
        UnitOrder order = dozer.get(UnitOrder.class);
        if (order != null) order.kind = UnitOrder.Kind.HARVEST;
    }

    private void orderAttackMove(Entity e, float x, float z) {
        Transform t = e.get(Transform.class);
        PathFollower pf = e.get(PathFollower.class);
        UnitOrder order = e.get(UnitOrder.class);
        if (t == null || pf == null || order == null) return;
        if (!pathTo(t, pf, x, z)) return;
        pf.state = MovementState.MOVING;
        order.entity = null;
        if (e.has(Weapon.class)) {
            order.kind = UnitOrder.Kind.ATTACK_MOVE;
            order.point.set(x, 0f, z);
        } else {
            order.kind = UnitOrder.Kind.MOVE;
        }
    }

    private void orderMove(Entity e, float x, float z) {
        Transform t = e.get(Transform.class);
        PathFollower pf = e.get(PathFollower.class);
        UnitOrder order = e.get(UnitOrder.class);
        if (t == null || pf == null || order == null) return;
        if (!pathTo(t, pf, x, z)) return;
        pf.state = MovementState.MOVING;
        order.kind = UnitOrder.Kind.MOVE;
        order.entity = null;
    }

    private boolean pathTo(Transform t, PathFollower pf, float gx, float gz) {
        int sx = navGrid.toCellI(t.pos.x);
        int sz = navGrid.toCellJ(t.pos.z);
        int gi = navGrid.toCellI(gx);
        int gj = navGrid.toCellJ(gz);
        scratch.clear();
        if (!pathFinder.findPathToNearest(sx, sz, gi, gj, 24, scratch)) return false;
        pf.path.clear();
        for (int i = 1; i < scratch.size(); i++) {
            pf.path.add(new Vector3f(scratch.get(i)));
        }
        return !pf.path.isEmpty();
    }

    private int countOwnBuildings(String name) {
        int[] count = { 0 };
        ecs.dominion().findEntitiesWith(BuildingType.class, HealthState.class)
                .stream().forEach(r -> {
                    if (r.comp2().hp <= 0) return;
                    if (!r.comp1().name().equals(name)) return;
                    if (TeamOwner.teamOf(r.entity()) != Team.ENEMY) return;
                    count[0]++;
                });
        return count[0];
    }

    private Entity findOwnBuilding(String name) {
        Entity[] found = { null };
        ecs.dominion().findEntitiesWith(Transform.class, BuildingType.class)
                .stream().forEach(r -> {
                    if (found[0] != null) return;
                    if (!r.comp2().name().equals(name)) return;
                    if (TeamOwner.teamOf(r.entity()) != Team.ENEMY) return;
                    found[0] = r.entity();
                });
        return found[0];
    }

    private boolean hasDropoff() {
        return countOwnBuildings("Command Center") > 0 || countOwnBuildings("Supply Center") > 0;
    }

    private static boolean alive(Entity e) {
        if (e == null || !e.isEnabled()) return false;
        HealthState hp = e.get(HealthState.class);
        return hp != null && hp.hp > 0;
    }

    /** Dominion Results are stream-only; tiny adapter so loops can collect with locals. */
    private static <T> List<T> iterate(dev.dominion.ecs.api.Results<T> results) {
        List<T> out = new ArrayList<>();
        results.stream().forEach(out::add);
        return out;
    }
}
