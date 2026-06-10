package com.boot.core;

import dev.dominion.ecs.api.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Ctrl+1..9 unit groups. DeathSystem scrubs dead entities out so a recall
 * never touches a deleted Dominion entity.
 */
public final class ControlGroups {

    public static final int COUNT = 10; // index 1..9 used

    private final List<List<Entity>> groups = new ArrayList<>(COUNT);

    public ControlGroups() {
        for (int i = 0; i < COUNT; i++) groups.add(new ArrayList<>());
    }

    public void assign(int idx, List<Entity> units) {
        List<Entity> g = groups.get(idx);
        g.clear();
        g.addAll(units);
    }

    /** Live members only; prunes anything that died since the last call. */
    public List<Entity> group(int idx) {
        List<Entity> g = groups.get(idx);
        g.removeIf(e -> e == null || !e.isEnabled());
        return g;
    }

    public void scrub(Set<Entity> dead) {
        for (List<Entity> g : groups) g.removeIf(dead::contains);
    }

    public void clearAll() {
        for (List<Entity> g : groups) g.clear();
    }
}
