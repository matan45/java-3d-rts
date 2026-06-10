package com.boot.combat;

import com.boot.economy.BuildingEconomy;
import com.boot.units.UnitType;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * All combat balance numbers, loaded from stats/combat.properties.
 * Reads the source file from disk when running from the repo (so F5 hot-reload
 * works without a rebuild), falling back to the classpath copy.
 * load() fails fast at boot with the offending keys; reload() keeps the
 * previous values if the edited file is invalid.
 */
public final class CombatStats {

    private static final Path DEV_PATH = Path.of("src", "main", "resources", "stats", "combat.properties");
    private static final String CLASSPATH = "/stats/combat.properties";

    private final Map<UnitType, Integer> hp = new EnumMap<>(UnitType.class);
    private final Map<UnitType, Integer> buildTicks = new EnumMap<>(UnitType.class);
    private final Map<UnitType, ArmorClass> armor = new EnumMap<>(UnitType.class);
    private final Map<UnitType, WeaponSpec> weapons = new EnumMap<>(UnitType.class);
    /** Keyed by normalized building name (UPPER_SNAKE of the display name). */
    private final Map<String, WeaponSpec> buildingWeapons = new HashMap<>();
    private final float[][] table = new float[DamageType.values().length][ArmorClass.values().length];
    private int buildingHp = 300;

    private CombatStats() {}

    public static CombatStats load() {
        CombatStats stats = new CombatStats();
        List<String> errors = stats.read();
        if (!errors.isEmpty()) {
            throw new RuntimeException("combat.properties invalid:\n  " + String.join("\n  ", errors));
        }
        return stats;
    }

    /** Re-reads the stats file; on any error keeps the previous values and returns false. */
    public boolean reload() {
        CombatStats fresh = new CombatStats();
        List<String> errors = fresh.read();
        if (!errors.isEmpty()) {
            System.err.println("[stats] reload failed, keeping previous values:");
            errors.forEach(e -> System.err.println("  " + e));
            return false;
        }
        hp.clear();
        hp.putAll(fresh.hp);
        buildTicks.clear();
        buildTicks.putAll(fresh.buildTicks);
        armor.clear();
        armor.putAll(fresh.armor);
        weapons.clear();
        weapons.putAll(fresh.weapons);
        buildingWeapons.clear();
        buildingWeapons.putAll(fresh.buildingWeapons);
        for (int i = 0; i < table.length; i++) {
            System.arraycopy(fresh.table[i], 0, table[i], 0, table[i].length);
        }
        buildingHp = fresh.buildingHp;
        return true;
    }

    public int hp(UnitType type) { return hp.getOrDefault(type, 100); }
    public int buildTicks(UnitType type) { return buildTicks.getOrDefault(type, 150); }
    public ArmorClass armor(UnitType type) { return armor.getOrDefault(type, ArmorClass.INFANTRY); }
    public WeaponSpec weapon(UnitType type) { return weapons.get(type); }
    public WeaponSpec buildingWeapon(String buildingName) {
        return buildingName != null ? buildingWeapons.get(normalize(buildingName)) : null;
    }
    public int buildingHp() { return buildingHp; }

    public static String normalize(String buildingName) {
        return buildingName.trim().toUpperCase().replace(' ', '_');
    }
    public float multiplier(DamageType damage, ArmorClass armorClass) {
        return table[damage.ordinal()][armorClass.ordinal()];
    }

    private List<String> read() {
        List<String> errors = new ArrayList<>();
        Properties props = new Properties();
        try {
            if (Files.isRegularFile(DEV_PATH)) {
                try (InputStream in = Files.newInputStream(DEV_PATH)) {
                    props.load(in);
                }
            } else {
                InputStream in = CombatStats.class.getResourceAsStream(CLASSPATH);
                if (in == null) {
                    errors.add("missing resource " + CLASSPATH);
                    return errors;
                }
                try (in) {
                    props.load(in);
                }
            }
        } catch (IOException e) {
            errors.add("failed to read stats: " + e.getMessage());
            return errors;
        }

        for (DamageType d : DamageType.values()) {
            for (ArmorClass a : ArmorClass.values()) {
                String key = "damage." + d + "." + a;
                Float v = parseFloat(props, key, errors);
                if (v != null) table[d.ordinal()][a.ordinal()] = v;
            }
        }

        for (UnitType type : UnitType.values()) {
            Integer unitHp = parseInt(props, "unit." + type.name() + ".hp", errors);
            if (unitHp != null) hp.put(type, unitHp);
            Integer ticks = parseInt(props, "unit." + type.name() + ".buildTicks", errors);
            if (ticks != null) buildTicks.put(type, ticks);
            String armorKey = "unit." + type.name() + ".armor";
            String armorVal = props.getProperty(armorKey);
            if (armorVal == null) {
                errors.add("missing key " + armorKey);
            } else {
                try {
                    armor.put(type, ArmorClass.valueOf(armorVal.trim()));
                } catch (IllegalArgumentException e) {
                    errors.add(armorKey + ": unknown armor class '" + armorVal + "'");
                }
            }

            String prefix = "weapon." + type.name() + ".";
            if (props.stringPropertyNames().stream().anyMatch(k -> k.startsWith(prefix))) {
                Float range = parseFloat(props, prefix + "range", errors);
                Integer damage = parseInt(props, prefix + "damage", errors);
                Integer cooldown = parseInt(props, prefix + "cooldownTicks", errors);
                Float acquire = parseFloat(props, prefix + "acquireRange", errors);
                DamageType dType = parseEnum(props, prefix + "damageType", DamageType.class, errors);
                ProjectileKind kind = parseEnum(props, prefix + "kind", ProjectileKind.class, errors);
                Float splash = parseFloat(props, prefix + "splash", errors);
                Float speed = parseFloat(props, prefix + "projectileSpeed", errors);
                if (range != null && damage != null && cooldown != null && acquire != null
                        && dType != null && kind != null && splash != null && speed != null) {
                    weapons.put(type, new WeaponSpec(range, damage, cooldown, acquire,
                            dType, kind, splash, speed));
                }
            }
        }

        Set<String> buildingKeys = new HashSet<>();
        for (String name : BuildingEconomy.allBuildings()) buildingKeys.add(normalize(name));
        for (String key : buildingKeys) {
            String prefix = "bweapon." + key + ".";
            if (props.stringPropertyNames().stream().anyMatch(k -> k.startsWith(prefix))) {
                Float range = parseFloat(props, prefix + "range", errors);
                Integer damage = parseInt(props, prefix + "damage", errors);
                Integer cooldown = parseInt(props, prefix + "cooldownTicks", errors);
                Float acquire = parseFloat(props, prefix + "acquireRange", errors);
                DamageType dType = parseEnum(props, prefix + "damageType", DamageType.class, errors);
                ProjectileKind kind = parseEnum(props, prefix + "kind", ProjectileKind.class, errors);
                Float splash = parseFloat(props, prefix + "splash", errors);
                Float speed = parseFloat(props, prefix + "projectileSpeed", errors);
                if (range != null && damage != null && cooldown != null && acquire != null
                        && dType != null && kind != null && splash != null && speed != null) {
                    buildingWeapons.put(key, new WeaponSpec(range, damage, cooldown, acquire,
                            dType, kind, splash, speed));
                }
            }
        }

        Integer bHp = parseInt(props, "building.hp", errors);
        if (bHp != null) buildingHp = bHp;

        validateKeys(props, buildingKeys, errors);
        return errors;
    }

    /** Every key must reference a real unit/building/damage type/armor class — catches typos at boot. */
    private static void validateKeys(Properties props, Set<String> buildingKeys, List<String> errors) {
        for (String key : props.stringPropertyNames()) {
            String[] parts = key.split("\\.");
            boolean ok = switch (parts[0]) {
                case "building" -> parts.length == 2 && parts[1].equals("hp");
                case "damage" -> parts.length == 3
                        && enumExists(DamageType.class, parts[1])
                        && enumExists(ArmorClass.class, parts[2]);
                case "unit", "weapon" -> parts.length == 3 && unitExists(parts[1]);
                case "bweapon" -> parts.length == 3 && buildingKeys.contains(parts[1]);
                default -> false;
            };
            if (!ok) errors.add("unknown key '" + key + "'");
        }
    }

    private static boolean unitExists(String name) {
        for (UnitType t : UnitType.values()) if (t.name().equals(name)) return true;
        return false;
    }

    private static <E extends Enum<E>> boolean enumExists(Class<E> cls, String name) {
        for (E e : cls.getEnumConstants()) if (e.name().equals(name)) return true;
        return false;
    }

    private static Float parseFloat(Properties props, String key, List<String> errors) {
        String v = props.getProperty(key);
        if (v == null) {
            errors.add("missing key " + key);
            return null;
        }
        try {
            return Float.parseFloat(v.trim());
        } catch (NumberFormatException e) {
            errors.add(key + ": not a number '" + v + "'");
            return null;
        }
    }

    private static Integer parseInt(Properties props, String key, List<String> errors) {
        String v = props.getProperty(key);
        if (v == null) {
            errors.add("missing key " + key);
            return null;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            errors.add(key + ": not an integer '" + v + "'");
            return null;
        }
    }

    private static <E extends Enum<E>> E parseEnum(Properties props, String key, Class<E> cls, List<String> errors) {
        String v = props.getProperty(key);
        if (v == null) {
            errors.add("missing key " + key);
            return null;
        }
        try {
            return Enum.valueOf(cls, v.trim());
        } catch (IllegalArgumentException e) {
            errors.add(key + ": unknown value '" + v + "'");
            return null;
        }
    }
}
