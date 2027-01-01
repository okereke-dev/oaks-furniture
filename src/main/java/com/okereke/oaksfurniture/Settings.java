package com.okereke.oaksfurniture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/** Values and messages from config.yml. */
public record Settings(double nearestRadius, int collisionRetryTicks, int maxPerChunk, Map<String, String> messages) {

    /** @param root the file, with the bundled one as its defaults */
    public static Settings parse(ConfigurationSection root) throws InvalidConfigException {
        List<String> problems = new ArrayList<>();
        double radius = number(root, "nearest-radius", 1, 64, problems);
        int retry = whole(root, "collision-retry-ticks", 1, 1200, problems);
        int perChunk = whole(root, "players.max-per-chunk", 0, 10_000, problems);

        Map<String, String> messages = new HashMap<>();
        ConfigurationSection section = root.getConfigurationSection("messages");
        if (section == null) {
            problems.add("messages must be a section");
        } else {
            // getKeys skips the defaults, so a message missing from the owner's file needs them read apart.
            Set<String> keys = new HashSet<>(section.getKeys(false));
            if (section.getDefaultSection() != null) {
                keys.addAll(section.getDefaultSection().getKeys(false));
            }
            for (String key : keys) {
                // Passing a fallback here would hide the default text.
                String text = section.getString(key);
                messages.put(key, text == null ? "" : text);
            }
        }
        if (!problems.isEmpty()) {
            throw new InvalidConfigException(problems);
        }
        return new Settings(radius, retry, perChunk, Map.copyOf(messages));
    }

    private static int whole(ConfigurationSection root, String key, int min, int max, List<String> problems) {
        if (root.get(key) instanceof Number number && number.doubleValue() == Math.rint(number.doubleValue())
                && number.doubleValue() >= min && number.doubleValue() <= max) {
            return number.intValue();
        }
        problems.add(key + " must be a whole number from " + min + " to " + max);
        return min;
    }

    private static double number(ConfigurationSection root, String key, double min, double max, List<String> problems) {
        if (root.get(key) instanceof Number number && number.doubleValue() >= min && number.doubleValue() <= max) {
            return number.doubleValue();
        }
        problems.add(key + " must be a number from " + min + " to " + max);
        return min;
    }
}
