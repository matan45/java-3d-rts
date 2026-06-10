package com.boot.ecs.components;

/**
 * Marks a unit as armed and carries per-unit fire state. The actual
 * WeaponSpec is resolved live from CombatStats by UnitType so F5
 * stat hot-reload affects units already in the field.
 */
public final class Weapon {

    public int cooldown;
}
