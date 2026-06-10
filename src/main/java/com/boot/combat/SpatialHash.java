package com.boot.combat;

import com.boot.ecs.components.Team;
import dev.dominion.ecs.api.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Uniform-grid hash over damageable entities, rebuilt once per sim tick.
 * Entries are inserted at their center; range tests subtract the entry radius,
 * so buildings (radius = halfSize) are still acquirable from their edge.
 */
public final class SpatialHash {

    public record Entry(Entity entity, float x, float z, float radius, Team team,
                        boolean building, boolean armed) {}

    private final float cellSize;
    private final Map<Long, List<Entry>> cells = new HashMap<>();

    public SpatialHash(float cellSize) {
        this.cellSize = cellSize;
    }

    public void clear() {
        cells.clear();
    }

    public void insert(Entity entity, float x, float z, float radius, Team team,
                       boolean building, boolean armed) {
        long k = key((int) Math.floor(x / cellSize), (int) Math.floor(z / cellSize));
        cells.computeIfAbsent(k, unused -> new ArrayList<>())
                .add(new Entry(entity, x, z, radius, team, building, armed));
    }

    /**
     * Best enemy within radius by effective distance; armed entries get
     * armedBonus subtracted so threats win ties against bystanders.
     */
    public Entry nearestEnemy(float x, float z, float radius, Team myTeam,
                              float armedBonus, Predicate<Entry> filter) {
        int cx0 = (int) Math.floor((x - radius) / cellSize);
        int cx1 = (int) Math.floor((x + radius) / cellSize);
        int cz0 = (int) Math.floor((z - radius) / cellSize);
        int cz1 = (int) Math.floor((z + radius) / cellSize);
        Entry best = null;
        float bestScore = Float.MAX_VALUE;
        for (int cz = cz0; cz <= cz1; cz++) {
            for (int cx = cx0; cx <= cx1; cx++) {
                List<Entry> list = cells.get(key(cx, cz));
                if (list == null) continue;
                for (Entry e : list) {
                    if (e.team == myTeam || e.team == Team.NEUTRAL) continue;
                    float dx = e.x - x;
                    float dz = e.z - z;
                    float dist = (float) Math.sqrt(dx * dx + dz * dz) - e.radius;
                    if (dist > radius) continue;
                    float score = dist - (e.armed ? armedBonus : 0f);
                    if (score >= bestScore) continue;
                    if (filter != null && !filter.test(e)) continue;
                    best = e;
                    bestScore = score;
                }
            }
        }
        return best;
    }

    /** Visits every enemy of myTeam whose edge is within radius of (x, z). */
    public void forEachEnemyInCircle(float x, float z, float radius, Team myTeam, Consumer<Entry> visitor) {
        int cx0 = (int) Math.floor((x - radius) / cellSize);
        int cx1 = (int) Math.floor((x + radius) / cellSize);
        int cz0 = (int) Math.floor((z - radius) / cellSize);
        int cz1 = (int) Math.floor((z + radius) / cellSize);
        for (int cz = cz0; cz <= cz1; cz++) {
            for (int cx = cx0; cx <= cx1; cx++) {
                List<Entry> list = cells.get(key(cx, cz));
                if (list == null) continue;
                for (Entry e : list) {
                    if (e.team == myTeam || e.team == Team.NEUTRAL) continue;
                    float dx = e.x - x;
                    float dz = e.z - z;
                    float dist = (float) Math.sqrt(dx * dx + dz * dz) - e.radius;
                    if (dist <= radius) visitor.accept(e);
                }
            }
        }
    }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xffffffffL);
    }
}
