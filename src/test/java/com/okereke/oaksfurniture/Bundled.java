package com.okereke.oaksfurniture;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** The files the plugin ships with. */
final class Bundled {

    private Bundled() {
    }

    static YamlConfiguration yaml(String name) {
        try (var reader = new InputStreamReader(
                Bundled.class.getClassLoader().getResourceAsStream(name), StandardCharsets.UTF_8)) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(reader);
            return yaml;
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalStateException(name, e);
        }
    }

    static FurnitureType lamp() {
        try {
            return CatalogParser.parse(yaml("furniture.yml"), item -> true).get("plaza_lamp");
        } catch (InvalidConfigException e) {
            throw new IllegalStateException(e.problems().toString(), e);
        }
    }

    static List<Map<String, Object>> box(List<Integer> from, List<Integer> to) {
        return List.of(Map.of("from", from, "to", to));
    }
}
