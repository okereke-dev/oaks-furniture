package com.okereke.oaksfurniture;

import java.util.HashMap;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Variant orders given to every piece of a type. Each order has a growing number, and the newest order wins,
 * so pieces in unloaded chunks catch up when they load.
 */
public final class VariantState {

    public record Order(String variant, long number) {
    }

    private final Map<String, Order> orders = new HashMap<>();
    private long last;

    public static VariantState load(ConfigurationSection root) {
        VariantState state = new VariantState();
        if (root.contains("last")) {
            state.observe(positive(root, "last"));
        }
        ConfigurationSection section = root.getConfigurationSection("variants");
        if (section == null) {
            if (root.contains("variants")) {
                throw new IllegalArgumentException("state.yml: variants must be a section");
            }
            return state;
        }
        for (String id : section.getKeys(false)) {
            if (!(section.get(id + ".variant") instanceof String variant)) {
                throw new IllegalArgumentException("state.yml: variants." + id + ".variant must be a text");
            }
            long number = positive(section, id + ".order");
            state.orders.put(id, new Order(variant, number));
            state.observe(number);
        }
        return state;
    }

    private static long positive(ConfigurationSection section, String key) {
        Object value = section.get(key);
        if ((value instanceof Integer || value instanceof Long) && ((Number) value).longValue() > 0) {
            return ((Number) value).longValue();
        }
        throw new IllegalArgumentException("state.yml: " + key + " must be a whole number above 0");
    }

    public YamlConfiguration save() {
        YamlConfiguration yaml = new YamlConfiguration();
        if (last > 0) {
            yaml.set("last", last);
        }
        orders.forEach((id, order) -> {
            yaml.set("variants." + id + ".variant", order.variant());
            yaml.set("variants." + id + ".order", order.number());
        });
        return yaml;
    }

    /** Keeps new orders above any number already saved on a piece, even if the clock went back. */
    public void observe(long number) {
        last = Math.max(last, number);
    }

    public long next(long now) {
        last = Math.max(last + 1, now);
        return last;
    }

    /** @return the previous order, or null */
    public Order set(String id, Order order) {
        return order == null ? orders.remove(id) : orders.put(id, order);
    }

    /** The variant a piece should show, before checking that it still exists. Null means the default. */
    public String resolve(String id, String own, long ownNumber) {
        Order order = orders.get(id);
        return order != null && order.number() > ownNumber ? order.variant() : own;
    }
}
