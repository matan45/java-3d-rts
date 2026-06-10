package com.boot.ecs.components;

/**
 * Kill tracking and rank buffs. Rank thresholds at 3/6/12 kills; each rank
 * adds 15% damage (applied at fire time) and a 20% max-HP increase (granted
 * as a heal on promotion, Generals-style).
 */
public final class Veterancy {

    public static final int MAX_RANK = 3;
    private static final int[] THRESHOLDS = { 3, 6, 12 };
    public static final float DAMAGE_PER_RANK = 0.15f;
    private static final float HP_PER_RANK = 0.20f;

    public int kills;
    public int rank;

    public float damageMultiplier() {
        return 1f + DAMAGE_PER_RANK * rank;
    }

    /** Records a kill and applies promotion buffs to the owner's health. */
    public void recordKill(HealthState health) {
        kills++;
        while (rank < MAX_RANK && kills >= THRESHOLDS[rank]) {
            rank++;
            if (health != null) {
                int bonus = Math.round(health.maxHp * HP_PER_RANK);
                health.maxHp += bonus;
                health.hp = Math.min(health.maxHp, health.hp + bonus);
            }
        }
    }
}
