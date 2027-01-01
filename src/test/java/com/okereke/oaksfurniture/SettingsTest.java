package com.okereke.oaksfurniture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class SettingsTest {


    @Test
    void readsTheBundledFile() throws InvalidConfigException {
        Settings settings = Settings.parse(Bundled.yaml("config.yml"));
        assertEquals(6, settings.nearestRadius());
        assertEquals(20, settings.collisionRetryTicks());
        assertEquals(24, settings.maxPerChunk());
    }

    @Test
    void anOlderFileKeepsItsTextsAndGetsTheNewOnes() throws InvalidConfigException {
        YamlConfiguration bundled = Bundled.yaml("config.yml");
        YamlConfiguration owner = new YamlConfiguration();
        owner.set("messages.placed", "mine");
        owner.setDefaults(bundled);
        Settings settings = Settings.parse(owner);
        assertEquals("mine", settings.messages().get("placed"));
        assertEquals(bundled.getString("messages.usage"), settings.messages().get("usage"));
    }

    @Test
    void rejectsNumbersOutOfRange() {
        for (String key : new String[] {"nearest-radius", "collision-retry-ticks", "players.max-per-chunk"}) {
            YamlConfiguration yaml = Bundled.yaml("config.yml");
            yaml.set(key, -1);
            InvalidConfigException error = assertThrows(InvalidConfigException.class, () -> Settings.parse(yaml));
            assertTrue(error.problems().get(0).startsWith(key + " must be a "), error.problems().toString());
        }
    }

    @Test
    void rejectsFractionsWhereAWholeNumberIsNeeded() {
        for (String key : new String[] {"collision-retry-ticks", "players.max-per-chunk"}) {
            YamlConfiguration yaml = Bundled.yaml("config.yml");
            yaml.set(key, 1.5);
            InvalidConfigException error = assertThrows(InvalidConfigException.class, () -> Settings.parse(yaml));
            assertTrue(error.problems().get(0).startsWith(key + " must be a whole number"), error.problems().toString());
        }
    }

    @Test
    void everyMessageTheCodeSendsExists() throws IOException, InvalidConfigException {
        Set<String> sent = new TreeSet<>(Set.of("rotated", "cannot-rotate", "no-space-rotate", "not-turned"));
        try (var files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher call = Pattern.compile("send\\(\\s*[^,\";]+,\\s*\"([a-z-]+)\"").matcher(Files.readString(file));
                while (call.find()) {
                    sent.add(call.group(1));
                }
            }
        }
        assertTrue(sent.size() > 20, sent.toString());
        Set<String> missing = new TreeSet<>(sent);
        missing.removeAll(Settings.parse(Bundled.yaml("config.yml")).messages().keySet());
        assertEquals(Set.of(), missing);
    }
}
