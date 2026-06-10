package com.boot.combat;

import com.boot.ecs.components.Team;
import com.boot.units.UnitType;
import dev.dominion.ecs.api.Entity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptedBattleTest {

    @Test
    void statsFileIsValidAndComplete() {
        CombatStats stats = CombatStats.load();
        assertNotNull(stats.weapon(UnitType.RANGER), "Ranger must be armed");
        assertNotNull(stats.weapon(UnitType.CRUSADER), "Crusader must be armed");
        assertNotNull(stats.weapon(UnitType.MISSILE_DEFENDER), "Missile Defender must be armed");
        assertNull(stats.weapon(UnitType.DOZER), "Dozer must be unarmed");
        for (UnitType type : UnitType.values()) {
            assertTrue(stats.hp(type) > 0, type + " hp must be positive");
        }
        assertTrue(stats.buildingHp() > 0);
        assertEquals(ProjectileKind.BALLISTIC, stats.weapon(UnitType.CRUSADER).kind());
        assertEquals(ProjectileKind.HOMING, stats.weapon(UnitType.MISSILE_DEFENDER).kind());
    }

    @Test
    void damageTableShapesTheCounters() {
        CombatStats stats = CombatStats.load();
        // small arms barely scratch vehicles/buildings
        assertTrue(stats.multiplier(DamageType.SMALL_ARMS, ArmorClass.INFANTRY)
                > stats.multiplier(DamageType.SMALL_ARMS, ArmorClass.VEHICLE));
        assertTrue(stats.multiplier(DamageType.SMALL_ARMS, ArmorClass.VEHICLE) <= 0.5f);
        // rockets are the anti-vehicle answer
        assertTrue(stats.multiplier(DamageType.EXPLOSIVE, ArmorClass.VEHICLE)
                > stats.multiplier(DamageType.EXPLOSIVE, ArmorClass.INFANTRY));
        // cannons crush infantry and hurt structures
        assertTrue(stats.multiplier(DamageType.CANNON, ArmorClass.INFANTRY) >= 1.0f);
        assertTrue(stats.multiplier(DamageType.CANNON, ArmorClass.STRUCTURE)
                > stats.multiplier(DamageType.SMALL_ARMS, ArmorClass.STRUCTURE));
    }

    @Test
    void threeRangersBeatOneRanger() {
        HeadlessBattle battle = new HeadlessBattle();
        Entity a = battle.spawn(UnitType.RANGER, Team.PLAYER, 20f, 20f);
        Entity b = battle.spawn(UnitType.RANGER, Team.PLAYER, 23f, 20f);
        Entity c = battle.spawn(UnitType.RANGER, Team.PLAYER, 26f, 20f);
        Entity enemy = battle.spawn(UnitType.RANGER, Team.ENEMY, 23f, 30f);

        battle.run(300); // 10 s

        assertFalse(HeadlessBattle.alive(enemy), "lone enemy ranger should die");
        assertTrue(HeadlessBattle.alive(a) && HeadlessBattle.alive(b) && HeadlessBattle.alive(c),
                "3v1 should not cost any player ranger");
    }

    @Test
    void missileDefendersCounterCrusader() {
        HeadlessBattle battle = new HeadlessBattle();
        Entity md1 = battle.spawn(UnitType.MISSILE_DEFENDER, Team.PLAYER, 20f, 20f);
        Entity md2 = battle.spawn(UnitType.MISSILE_DEFENDER, Team.PLAYER, 26f, 20f);
        Entity tank = battle.spawn(UnitType.CRUSADER, Team.ENEMY, 23f, 32f);

        battle.run(1200); // 40 s

        assertFalse(HeadlessBattle.alive(tank),
                "two Missile Defenders ($600) must beat one Crusader ($800)");
        assertTrue(HeadlessBattle.alive(md1) || HeadlessBattle.alive(md2),
                "at least one Missile Defender should survive");
    }

    @Test
    void patriotBatteryDefendsItself() {
        HeadlessBattle battle = new HeadlessBattle();
        Entity patriot = battle.ecs.spawnBuilding("Patriot Battery",
                30f, battle.heightmap.heightAt(30f, 30f), 30f, 3f, Team.PLAYER);
        Entity raider = battle.spawn(UnitType.RANGER, Team.ENEMY, 30f, 44f);

        battle.run(600); // 20 s

        assertFalse(HeadlessBattle.alive(raider), "Patriot must kill an approaching rifleman");
        assertTrue(HeadlessBattle.alive(patriot), "small arms can't take down a Patriot alone");
    }

    @Test
    void veterancyRanksUpAfterThreeKills() {
        HeadlessBattle battle = new HeadlessBattle();
        Entity tank = battle.spawn(UnitType.CRUSADER, Team.PLAYER, 30f, 20f);
        battle.spawn(UnitType.RANGER, Team.ENEMY, 25f, 31f);
        battle.spawn(UnitType.RANGER, Team.ENEMY, 30f, 32f);
        battle.spawn(UnitType.RANGER, Team.ENEMY, 35f, 31f);

        battle.run(900); // 30 s

        assertTrue(HeadlessBattle.alive(tank), "tank should survive rifle fire");
        com.boot.ecs.components.Veterancy vet = tank.get(com.boot.ecs.components.Veterancy.class);
        assertNotNull(vet);
        assertEquals(3, vet.kills, "every kill must be credited, including splash");
        assertEquals(1, vet.rank, "3 kills = first rank");
    }

    @Test
    void smallArmsAloneStruggleAgainstVehicles() {
        HeadlessBattle battle = new HeadlessBattle();
        Entity ranger = battle.spawn(UnitType.RANGER, Team.PLAYER, 20f, 20f);
        Entity tank = battle.spawn(UnitType.CRUSADER, Team.ENEMY, 23f, 30f);

        battle.run(900); // 30 s

        assertFalse(HeadlessBattle.alive(ranger), "a lone rifleman should lose to a tank");
        assertTrue(HeadlessBattle.alive(tank), "the tank should shrug off small arms");
    }
}
