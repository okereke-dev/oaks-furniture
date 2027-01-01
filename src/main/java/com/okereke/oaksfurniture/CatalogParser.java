package com.okereke.oaksfurniture;

import com.okereke.oaksfurniture.FurnitureType.Display;
import com.okereke.oaksfurniture.FurnitureType.Light;
import com.okereke.oaksfurniture.FurnitureType.Placement;
import com.okereke.oaksfurniture.FurnitureType.Vec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;

/** Reads furniture.yml. Any problem rejects the whole file, so a typo never leaves half a catalog. */
public final class CatalogParser {

    static final int MAX_REACH = 16;
    static final int MAX_CELLS = 512;
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,48}");

    private final Predicate<String> validItem;
    private final List<String> problems = new ArrayList<>();
    private String path = "";

    private CatalogParser(Predicate<String> validItem) {
        this.validItem = validItem;
    }

    public static Map<String, FurnitureType> parse(ConfigurationSection root, Predicate<String> validItem)
            throws InvalidConfigException {
        return new CatalogParser(validItem).parseAll(root);
    }

    private Map<String, FurnitureType> parseAll(ConfigurationSection root) throws InvalidConfigException {
        Map<String, FurnitureType> types = new LinkedHashMap<>();
        ConfigurationSection all = root.getConfigurationSection("furniture");
        if (all == null) {
            throw new InvalidConfigException(List.of("furniture.yml has no \"furniture\" section"));
        }
        for (String id : all.getKeys(false)) {
            path = id;
            ConfigurationSection section = all.getConfigurationSection(id);
            if (!ID.matcher(id).matches()) {
                problem("the id may only use a-z, 0-9 and _");
            } else if (section == null) {
                problem("is not a section");
            } else {
                types.put(id, parseType(id, section));
            }
        }
        if (!problems.isEmpty()) {
            throw new InvalidConfigException(problems);
        }
        return Collections.unmodifiableMap(types);
    }

    private FurnitureType parseType(String id, ConfigurationSection section) {
        String name = section.getString("name", "");
        if (name.isBlank()) {
            problem("name is missing");
        }
        Placement placement = switch (section.getString("placement", "").toLowerCase(Locale.ROOT)) {
            case "staff" -> Placement.STAFF;
            case "players" -> Placement.PLAYERS;
            default -> {
                problem("placement must be staff or players");
                yield Placement.STAFF;
            }
        };

        String material = section.getString("item.material", "paper");
        if (!validItem.test(material)) {
            problem("item.material is not an item: " + material);
        }

        Map<String, String> variants = parseVariants(section.getConfigurationSection("variants"));
        String defaultVariant = section.getString("default-variant", "");
        if (!variants.containsKey(defaultVariant)) {
            problem("default-variant must be one of the variants");
        }
        String itemModel = section.getString("item.model", variants.get(defaultVariant));
        checkKey("item.model", itemModel);

        Set<Cell> space = parseBoxes(section, "space");
        Set<Cell> collision = parseBoxes(section, "collision");
        if (space.isEmpty()) {
            problem("space needs at least one box");
        }
        if (!space.containsAll(collision)) {
            problem("collision must be inside space");
        }
        if (placement == Placement.PLAYERS && collision.isEmpty()) {
            problem("player pieces need collision, or nobody could click them to pick them up");
        }
        List<Light> lights = parseLights(section, space, collision);

        int steps = integer(section, "rotation-steps", 4, 1, 16);
        if (steps != 1 && steps != 4 && steps != 8 && steps != 16) {
            problem("rotation-steps must be 1, 4, 8 or 16");
        } else if (steps > 4 && !space.stream().allMatch(Cell::inCentreColumn)) {
            problem("rotation-steps above 4 only work for pieces one block wide");
        }

        return new FurnitureType(id, name, placement, material, itemModel, parseDisplay(section), space, collision,
                lights, steps, variants, defaultVariant);
    }

    private Display parseDisplay(ConfigurationSection section) {
        return new Display(
                vector(section, "display.offset", new Vec(0, 0.5, 0), -MAX_REACH, MAX_REACH),
                vector(section, "display.translation", new Vec(0, 0, 0), -MAX_REACH, MAX_REACH),
                vector(section, "display.scale", new Vec(1, 1, 1), 0.01, 64),
                (float) number(section, "display.model-yaw", 0, -360, 360),
                (float) number(section, "display.view-range", 1, 0.1, 16),
                integer(section, "display.brightness.sky", 15, 0, 15),
                integer(section, "display.brightness.block", 0, 0, 15));
    }

    private Map<String, String> parseVariants(ConfigurationSection section) {
        Map<String, String> variants = new LinkedHashMap<>();
        if (section == null) {
            problem("variants is missing");
            return variants;
        }
        for (String variant : section.getKeys(false)) {
            if (!ID.matcher(variant).matches()) {
                problem("variant " + variant + " may only use a-z, 0-9 and _");
            }
            String model = section.getString(variant);
            checkKey("variants." + variant, model);
            variants.put(variant, model);
        }
        return Collections.unmodifiableMap(variants);
    }

    private Set<Cell> parseBoxes(ConfigurationSection section, String key) {
        Set<Cell> cells = new LinkedHashSet<>();
        for (Map<?, ?> box : maps(section, key)) {
            Cell from = cell(key + ".from", box.get("from"));
            Cell to = cell(key + ".to", box.get("to"));
            if (from == null || to == null) {
                continue;
            }
            for (int y = Math.min(from.y(), to.y()); y <= Math.max(from.y(), to.y()); y++) {
                for (int x = Math.min(from.x(), to.x()); x <= Math.max(from.x(), to.x()); x++) {
                    for (int z = Math.min(from.z(), to.z()); z <= Math.max(from.z(), to.z()); z++) {
                        cells.add(new Cell(x, y, z));
                    }
                }
            }
        }
        if (cells.size() > MAX_CELLS) {
            problem(key + " covers " + cells.size() + " blocks, the most is " + MAX_CELLS);
        }
        return Collections.unmodifiableSet(cells);
    }

    private List<Light> parseLights(ConfigurationSection section, Set<Cell> space, Set<Cell> collision) {
        List<Light> lights = new ArrayList<>();
        Set<Cell> used = new HashSet<>();
        for (Map<?, ?> entry : maps(section, "lights")) {
            Cell at = cell("lights.at", entry.get("at"));
            if (!(entry.get("level") instanceof Integer level) || level < 1 || level > 15) {
                problem("lights.level must be a whole number from 1 to 15");
                continue;
            }
            if (at == null) {
                continue;
            }
            if (!space.contains(at) || collision.contains(at)) {
                problem("lights must be inside space and outside collision");
            }
            if (!used.add(at)) {
                problem("two lights share the same block");
            }
            lights.add(new Light(at, level));
        }
        return List.copyOf(lights);
    }

    private List<Map<?, ?>> maps(ConfigurationSection section, String key) {
        Object value = section.get(key);
        if (value == null) {
            return List.of();
        }
        List<Map<?, ?>> maps = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object entry : list) {
                if (entry instanceof Map<?, ?> map) {
                    maps.add(map);
                } else {
                    problem(key + " has an entry that is not valid: " + entry);
                }
            }
        } else {
            problem(key + " must be a list");
        }
        return maps;
    }

    private Cell cell(String key, Object value) {
        if (value instanceof List<?> list && list.size() == 3
                && list.get(0) instanceof Integer x && list.get(1) instanceof Integer y
                && list.get(2) instanceof Integer z
                && inReach(x) && inReach(y) && inReach(z)) {
            return new Cell(x, y, z);
        }
        problem(key + " must be three whole numbers from -" + MAX_REACH + " to " + MAX_REACH);
        return null;
    }

    private static boolean inReach(int value) {
        return value >= -MAX_REACH && value <= MAX_REACH;
    }

    private Vec vector(ConfigurationSection section, String key, Vec fallback, double min, double max) {
        Object value = section.get(key);
        if (value == null) {
            return fallback;
        }
        if (value instanceof List<?> list && list.size() == 3
                && list.get(0) instanceof Number x && list.get(1) instanceof Number y
                && list.get(2) instanceof Number z) {
            Vec vec = new Vec(x.doubleValue(), y.doubleValue(), z.doubleValue());
            if (within(vec.x(), min, max) && within(vec.y(), min, max) && within(vec.z(), min, max)) {
                return vec;
            }
        }
        problem(key + " must be three numbers from " + min + " to " + max);
        return fallback;
    }

    private double number(ConfigurationSection section, String key, double fallback, double min, double max) {
        Object value = section.get(key);
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number number && within(number.doubleValue(), min, max)) {
            return number.doubleValue();
        }
        problem(key + " must be a number from " + min + " to " + max);
        return fallback;
    }

    private int integer(ConfigurationSection section, String key, int fallback, int min, int max) {
        Object value = section.get(key);
        if (value == null) {
            return fallback;
        }
        if (value instanceof Integer number && number >= min && number <= max) {
            return number;
        }
        problem(key + " must be a whole number from " + min + " to " + max);
        return fallback;
    }

    /** False for NaN too. */
    private static boolean within(double value, double min, double max) {
        return value >= min && value <= max;
    }

    private void checkKey(String key, String value) {
        if (value == null || value.isBlank() || NamespacedKey.fromString(value) == null) {
            problem(key + " is not a valid model key: " + value);
        }
    }

    private void problem(String text) {
        problems.add(path + ": " + text);
    }
}
