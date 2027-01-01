package com.okereke.oaksfurniture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/** Values and messages from config.yml. */
public record Settings(double nearestRadius, int collisionRetryTicks, int maxPerChunk, Map<String, String> messages) {

    /** @param root the file, with the bundled one as its defaults */
    public static Settings parse(ConfigurationSection root) throws InvalidConfigException {
        List<String> problems = new ArrayList<>();
        double radius = number(root, "nearest-radius", 1, 64, problems);
        int retry = (int) number(root, "collision-retry-ticks", 1, 1200, problems);
        int perChunk = (int) number(root, "players.max-per-chunk", 0, 10_000, problems);

        Map<String, String> messages = new HashMap<>();
        ConfigurationSection section = root.getConfigurationSection("messages");
        if (section == null) {
            problems.add("config.yml: messages must be a section");
        } else {
            for (String key : section.getKeys(false)) {
                messages.put(key, section.getString(key, ""));
            }
        }
        if (!problems.isEmpty()) {
            throw new InvalidConfigException(problems);
        }
        return new Settings(radius, retry, perChunk, Map.copyOf(messages));
    }

    private static double number(ConfigurationSection root, String key, double min, double max, List<String> problems) {
        if (root.get(key) instanceof Number number && number.doubleValue() >= min && number.doubleValue() <= max) {
            return number.doubleValue();
        }
        problems.add("config.yml: " + key + " must be a number from " + min + " to " + max);
        return min;
    }
}
