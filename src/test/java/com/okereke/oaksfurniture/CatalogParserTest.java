package com.okereke.oaksfurniture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CatalogParserTest {

    @Test
    void readsTheBundledLamp() {
        FurnitureType lamp = Bundled.lamp();
        assertEquals("Plaza Lamp", lamp.name());
        assertEquals(6, lamp.space().size());
        assertEquals(4, lamp.collision().size());
        assertEquals(1, lamp.lights().size());
        assertEquals(15, lamp.lights().get(0).level());
        assertEquals(new Cell(0, 4, 0), lamp.lights().get(0).at());
        assertEquals(8, lamp.rotationSteps());
        assertEquals(Set.of("normal", "winter", "christmas"), lamp.variants().keySet());
        assertEquals("normal", lamp.variantOrDefault("gone"));
        assertEquals("winter", lamp.variantOrDefault("winter"));
    }

    static List<Arguments> mistakes() {
        List<Integer> zero = List.of(0, 0, 0);
        return List.of(
                Arguments.of("name", null, "name is missing"),
                Arguments.of("placement", "everyone", "placement must be staff or players"),
                Arguments.of("placement", "players", null),
                Arguments.of("default-variant", "autumn", "default-variant must be one of the variants"),
                Arguments.of("space", null, "space needs at least one box"),
                Arguments.of("space", Bundled.box(zero, List.of(8, 8, 8)), "the most is 512"),
                Arguments.of("space", Bundled.box(zero, List.of(0, 17, 0)), "whole numbers from -16 to 16"),
                Arguments.of("collision", Bundled.box(zero, List.of(0, 6, 0)), "collision must be inside space"),
                Arguments.of("lights", List.of(Map.of("at", List.of(0, 4, 0), "level", 16)), "from 1 to 15"),
                Arguments.of("lights", List.of(Map.of("at", List.of(0, 2, 0), "level", 15)), "outside collision"),
                Arguments.of("lights", List.of(
                        Map.of("at", List.of(0, 4, 0), "level", 15),
                        Map.of("at", List.of(0, 4, 0), "level", 3)), "two lights share the same block"),
                Arguments.of("rotation-steps", 5, "rotation-steps must be 1, 4, 8 or 16"),
                Arguments.of("variants", null, "variants is missing"),
                Arguments.of("variants.normal", "Not A Key", "is not a valid model key"));
    }

    @ParameterizedTest
    @MethodSource("mistakes")
    void explainsEachMistake(String key, Object value, String expected) throws InvalidConfigException {
        YamlConfiguration yaml = Bundled.yaml("furniture.yml");
        yaml.set("furniture.plaza_lamp." + key, value);
        if (expected == null) {
            assertEquals(1, CatalogParser.parse(yaml, item -> true).size());
            return;
        }
        assertProblem(yaml, expected);
    }

    @Test
    void playerPiecesNeedCollision() {
        YamlConfiguration yaml = Bundled.yaml("furniture.yml");
        yaml.set("furniture.plaza_lamp.placement", "players");
        yaml.set("furniture.plaza_lamp.collision", null);
        assertProblem(yaml, "player pieces need collision");
    }

    @Test
    void widePiecesOnlyTurnInQuarters() {
        YamlConfiguration yaml = Bundled.yaml("furniture.yml");
        yaml.set("furniture.plaza_lamp.space", Bundled.box(List.of(0, 0, 0), List.of(1, 5, 0)));
        assertProblem(yaml, "rotation-steps above 4");
    }

    @Test
    void rejectsUnknownItemsBadIdsAndMissingSection() {
        InvalidConfigException item = assertThrows(InvalidConfigException.class,
                () -> CatalogParser.parse(Bundled.yaml("furniture.yml"), name -> false));
        assertTrue(item.problems().toString().contains("item.material is not an item"), item.problems().toString());

        YamlConfiguration yaml = Bundled.yaml("furniture.yml");
        yaml.set("furniture.Plaza-Lamp", yaml.getConfigurationSection("furniture.plaza_lamp"));
        assertProblem(yaml, "the id may only use");
        assertProblem(new YamlConfiguration(), "there is no \"furniture\" section");
    }

    private static void assertProblem(YamlConfiguration yaml, String expected) {
        InvalidConfigException error = assertThrows(InvalidConfigException.class,
                () -> CatalogParser.parse(yaml, item -> true));
        assertTrue(error.problems().stream().anyMatch(problem -> problem.contains(expected)),
                expected + " not in " + error.problems());
    }
}
