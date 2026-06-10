package com.boot.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-tick gameplay event queue. Sim systems emit; presentation systems
 * (particles, audio — later milestones) consume. Cleared at the end of every tick.
 */
public final class GameEvents {

    public enum Type { UNIT_FIRED, UNIT_DIED, UNIT_DAMAGED, BUILDING_DESTROYED, CASH_DEPOSITED, EXPLOSION }

    public record Event(Type type, float x, float y, float z) {}

    private final List<Event> events = new ArrayList<>();

    public void emit(Type type, float x, float y, float z) {
        events.add(new Event(type, x, y, z));
    }

    public List<Event> events() {
        return events;
    }

    public void clear() {
        events.clear();
    }
}
