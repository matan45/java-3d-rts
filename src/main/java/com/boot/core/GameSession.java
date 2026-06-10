package com.boot.core;

import com.boot.ai.NavGrid;
import com.boot.ai.PathFinder;
import com.boot.ai.skirmish.SkirmishAi;
import com.boot.combat.CombatStats;
import com.boot.economy.BuildingEconomy;
import com.boot.economy.TeamEconomy;
import com.boot.economy.UpgradeState;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.Team;
import com.boot.ecs.systems.GameOutcomeSystem;
import com.boot.ecs.systems.UnitSpawnSystem;
import com.boot.ecs.systems.VisionSystem;
import com.boot.physics.BuildingCollider;
import com.boot.ui.HudState;
import com.boot.units.UnitType;
import com.boot.world.Heightmap;
import com.boot.world.SupplyPileScatter;
import com.boot.world.VisionGrid;
import dev.dominion.ecs.api.Entity;

import java.util.List;

/**
 * One skirmish match: starting bases, per-team economy/fog, the AI opponent,
 * and the win/lose state. Engine owns window/GL/input/render; this owns
 * everything that must reset when the player hits Restart — no relaunch.
 */
public final class GameSession {

    public enum Outcome { PLAYING, VICTORY, DEFEAT }

    public enum Difficulty {
        EASY(4, 1350, 2),
        NORMAL(6, 900, 4),
        HARD(9, 600, 8);

        public final int waveSize;
        public final int waveCooldownTicks;
        public final int incomeBonus; // flat enemy $/s on top of building income

        Difficulty(int waveSize, int waveCooldownTicks, int incomeBonus) {
            this.waveSize = waveSize;
            this.waveCooldownTicks = waveCooldownTicks;
            this.incomeBonus = incomeBonus;
        }
    }

    public static final int STARTING_CASH = 3000;
    private static final float FOOTPRINT_HALF = 3f;

    private final EcsWorld ecs;
    private final Heightmap heightmap;
    private final BuildingCollider buildingCollider;
    private final NavGrid navGrid;
    private final PathFinder pathFinder;
    private final VisionGrid playerVision;
    private final VisionGrid aiVision;
    private final TeamEconomy economy;
    private final UpgradeState upgrades;

    private Outcome outcome = Outcome.PLAYING;
    private Difficulty difficulty = Difficulty.NORMAL;
    private SkirmishAi ai;
    private boolean navDirty;
    private long seed;
    private boolean playerLowPower;
    private boolean enemyLowPower;

    public GameSession(EcsWorld ecs, Heightmap heightmap, BuildingCollider buildingCollider,
                       NavGrid navGrid, PathFinder pathFinder, VisionGrid playerVision,
                       TeamEconomy economy, CombatStats stats, UpgradeState upgrades) {
        this.ecs = ecs;
        this.heightmap = heightmap;
        this.buildingCollider = buildingCollider;
        this.navGrid = navGrid;
        this.pathFinder = pathFinder;
        this.playerVision = playerVision;
        this.economy = economy;
        this.upgrades = upgrades;
        this.aiVision = new VisionGrid(heightmap.worldSize(), 2.0f);
    }

    public Outcome outcome() { return outcome; }
    public Difficulty difficulty() { return difficulty; }
    public void setDifficulty(Difficulty difficulty) { this.difficulty = difficulty; }
    public int aiIncomeBonus() { return difficulty.incomeBonus; }
    public VisionGrid aiVision() { return aiVision; }

    public void setPowerState(boolean playerLow, boolean enemyLow) {
        this.playerLowPower = playerLow;
        this.enemyLowPower = enemyLow;
    }

    public boolean lowPower(Team team) {
        if (team == Team.PLAYER) return playerLowPower;
        if (team == Team.ENEMY) return enemyLowPower;
        return false;
    }

    public void start(long seed) {
        this.seed = seed;
        outcome = Outcome.PLAYING;
        playerLowPower = false;
        enemyLowPower = false;
        if (upgrades != null) upgrades.clear();
        economy.set(Team.PLAYER, STARTING_CASH);
        economy.set(Team.ENEMY, STARTING_CASH);
        SupplyPileScatter.scatter(heightmap, seed, ecs);

        List<Heightmap.Plateau> plateaus = heightmap.plateaus();
        if (plateaus.isEmpty()) return;
        Heightmap.Plateau home = plateaus.get(0);
        Heightmap.Plateau aiBase = plateaus.get(plateaus.size() - 1);

        // player start: Command Center + a dozer
        placeBuilding("Command Center", Team.PLAYER, home.worldX(), home.worldZ(), FOOTPRINT_HALF, false);
        UnitSpawnSystem.spawnNear(ecs, UnitType.DOZER,
                home.worldX() + 8f, home.worldZ() + 4f, navGrid, pathFinder, Team.PLAYER);
        playerVision.revealPermanent(home.worldX(), home.worldZ(), home.outerRadius() + 6f);

        // AI start: Command Center + Barracks + dozer + guards
        placeBuilding("Command Center", Team.ENEMY, aiBase.worldX(), aiBase.worldZ(), FOOTPRINT_HALF, false);
        placeBuilding("Barracks", Team.ENEMY, aiBase.worldX() - 10f, aiBase.worldZ() + 4f, FOOTPRINT_HALF, false);
        UnitSpawnSystem.spawnNear(ecs, UnitType.DOZER,
                aiBase.worldX() + 8f, aiBase.worldZ() + 4f, navGrid, pathFinder, Team.ENEMY);
        UnitSpawnSystem.spawnNear(ecs, UnitType.RANGER,
                aiBase.worldX() + 6f, aiBase.worldZ() - 6f, navGrid, pathFinder, Team.ENEMY);
        UnitSpawnSystem.spawnNear(ecs, UnitType.RANGER,
                aiBase.worldX() - 6f, aiBase.worldZ() - 6f, navGrid, pathFinder, Team.ENEMY);
        aiVision.revealPermanent(aiBase.worldX(), aiBase.worldZ(), aiBase.outerRadius() + 6f);

        ai = new SkirmishAi(ecs, economy, navGrid, pathFinder, heightmap, aiVision,
                aiBase.worldX(), aiBase.worldZ(), home.worldX(), home.worldZ());
        navDirty = true;
    }

    /** Full match restart in-process: wipe entities, colliders, fog — then start fresh. */
    public void reset() {
        ecs.clearAll();
        if (buildingCollider != null) buildingCollider.clearAll();
        playerVision.reset();
        aiVision.reset();
        start(seed);
    }

    /**
     * The one build path for both the HUD and the AI: debit (unless a free
     * starting structure), spawn, collider, navgrid block.
     */
    public Entity placeBuilding(String name, Team team, float cx, float cz, float half, boolean charge) {
        if (charge && !economy.tryDebit(team, BuildingEconomy.cost(name))) return null;
        float cy = heightmap.heightAt(cx, cz);
        Entity e = ecs.spawnBuilding(name, cx, cy, cz, half, team);
        if (buildingCollider != null) buildingCollider.addBuilding(e, cx, cy, cz, half);
        navGrid.blockBuilding(cx, cz, half);
        navDirty = true;
        return e;
    }

    /** AI thinks once per sim tick (internally throttled) with its own fog. */
    public void aiStep() {
        if (outcome != Outcome.PLAYING || ai == null) return;
        VisionSystem.step(ecs, aiVision, Team.ENEMY);
        ai.step(this);
    }

    public void updateOutcome() {
        if (outcome != Outcome.PLAYING) return;
        outcome = GameOutcomeSystem.evaluate(ecs);
    }

    public void syncHud(HudState state) {
        state.outcome = outcome;
    }

    public boolean consumeNavDirty() {
        boolean was = navDirty;
        navDirty = false;
        return was;
    }
}
