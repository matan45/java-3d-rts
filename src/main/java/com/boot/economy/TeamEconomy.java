package com.boot.economy;

import com.boot.ecs.components.Team;

/**
 * Authoritative per-team cash, stored in integer milli-dollars and accrued on the
 * fixed sim tick (Bresenham-style remainder so income is exact over a full second).
 * The HUD is a read-only view of this; production paths debit it directly.
 */
public final class TeamEconomy {

    private final long[] milliCash = new long[Team.values().length];
    private final long[] tickRemainder = new long[Team.values().length];
    private final int tickRate;

    public TeamEconomy(int tickRate) {
        this.tickRate = tickRate;
    }

    public void set(Team team, int dollars) {
        milliCash[team.ordinal()] = dollars * 1000L;
        tickRemainder[team.ordinal()] = 0;
    }

    public int cash(Team team) {
        return (int) (milliCash[team.ordinal()] / 1000L);
    }

    public boolean canAfford(Team team, int dollars) {
        return cash(team) >= dollars;
    }

    public boolean tryDebit(Team team, int dollars) {
        if (!canAfford(team, dollars)) return false;
        milliCash[team.ordinal()] -= dollars * 1000L;
        return true;
    }

    public void credit(Team team, int dollars) {
        milliCash[team.ordinal()] += dollars * 1000L;
    }

    public void tickIncome(Team team, int ratePerSec) {
        int i = team.ordinal();
        tickRemainder[i] += ratePerSec * 1000L;
        milliCash[i] += tickRemainder[i] / tickRate;
        tickRemainder[i] %= tickRate;
    }
}
