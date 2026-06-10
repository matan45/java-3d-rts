package com.boot.ui;

import com.boot.combat.CombatStats;
import com.boot.core.GameSession;
import com.boot.economy.BuildingEconomy;
import com.boot.economy.TeamEconomy;
import com.boot.economy.UpgradeState;
import com.boot.ecs.components.Team;
import dev.dominion.ecs.api.Entity;

import java.util.ArrayList;
import java.util.List;

public final class HudState {

    public enum Tab { STRUCTURES, UNITS, UPGRADES }

    /** Authoritative cash lives in TeamEconomy; the HUD only reads/debits through it. */
    public TeamEconomy economy;
    public UpgradeState upgrades;
    public CombatStats stats;
    public int cashPerSecond = 0;

    public int powerProduced = 5;
    public int powerConsumed = 0;

    public double gameTimeSeconds = 0;

    public String selectionName = "";
    public String selectionType = "";
    public int selectionHp;
    public int selectionMaxHp;
    public int selectionVeterancy = 0;
    public Entity selectedBuilding;
    public final List<Entity> selectedUnits = new ArrayList<>();

    public Tab activeTab = Tab.STRUCTURES;

    public String pendingPlacementType;

    public boolean dragActive;
    public float dragX0, dragY0, dragX1, dragY1;

    public GameSession.Outcome outcome = GameSession.Outcome.PLAYING;
    public GameSession.Difficulty pendingDifficulty = GameSession.Difficulty.NORMAL;
    public boolean restartRequested;

    public int mapCashAvailable = 0;

    public int cash() {
        return economy != null ? economy.cash(Team.PLAYER) : 0;
    }

    public void clearBuildingSelection() {
        selectedBuilding = null;
        selectionName = "";
        selectionType = "";
        selectionHp = 0;
        selectionMaxHp = 0;
        selectionVeterancy = 0;
    }

    public boolean hasSelection() { return !selectionName.isEmpty(); }
    public boolean hasUnitsSelected() { return !selectedUnits.isEmpty(); }
    public int powerSurplus() { return powerProduced - powerConsumed; }
    public boolean lowPower() { return powerSurplus() < 0; }

    public void tick(double dt) {
        gameTimeSeconds += dt;
    }

    public String formattedGameTime() {
        int t = (int) gameTimeSeconds;
        return String.format("%02d:%02d", t / 60, t % 60);
    }

    public static final String[] STRUCTURES = {
            "Command Center", "Power Plant", "Supply Center",
            "Barracks", "War Factory", "Airfield",
            "Strategy Center", "Detention Camp", "Patriot Battery",
            "Black Market",
    };

    private static final String[] NONE = new String[0];

    public String[] currentTabItems() {
        return switch (activeTab) {
            case STRUCTURES -> STRUCTURES;
            case UNITS -> selectionName.isEmpty() ? NONE : BuildingEconomy.unitsFor(selectionName);
            case UPGRADES -> selectionName.isEmpty() ? NONE : BuildingEconomy.upgradesFor(selectionName);
        };
    }
}
