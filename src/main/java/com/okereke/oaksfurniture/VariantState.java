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
        ConfigurationSection section = root.getConfigurationSection("variants");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                String variant = section.getString(id + ".variant");
                long number = section.getLong(id + ".order");
                if (variant != null && number > 0) {
                    state.orders.put(id, new Order(variant, number));
                    state.observe(number);
                }
            }
        }
        return state;
    }

    public YamlConfiguration save() {
        YamlConfiguration yaml = new YamlConfiguration();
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
