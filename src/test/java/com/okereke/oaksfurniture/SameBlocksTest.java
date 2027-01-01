package com.okereke.oaksfurniture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class SameBlocksTest {

    @Test
    void aLampTurnsWithoutTouchingItsBlocks() {
        FurnitureType lamp = Bundled.lamp();
        List<StoredCell> now = FurnitureService.newCells(lamp, 0);
        assertEquals(5, now.size());
        for (int turn = 0; turn < 8; turn++) {
            float yaw = Rotation.yaw(turn, 8);
            assertTrue(FurnitureService.sameBlocks(lamp, now, 0, FurnitureService.newCells(lamp, yaw), yaw));
        }
    }

    @Test
    void collisionAndLightSwappingPlacesIsAChange() throws InvalidConfigException {
        FurnitureType piece = wide(Bundled.box(List.of(-1, 0, 0), List.of(-1, 0, 0)),
                List.of(Map.of("at", List.of(1, 0, 0), "level", 15)));
        assertHalfTurnChanges(piece);
    }

    @Test
    void lightsOfDifferentStrengthSwappingPlacesIsAChange() throws InvalidConfigException {
        FurnitureType piece = wide(Bundled.box(List.of(0, 0, 0), List.of(0, 0, 0)), List.of(
                Map.of("at", List.of(-1, 0, 0), "level", 15),
                Map.of("at", List.of(1, 0, 0), "level", 4)));
        assertHalfTurnChanges(piece);
    }

    private static void assertHalfTurnChanges(FurnitureType piece) {
        assertFalse(FurnitureService.sameBlocks(piece, FurnitureService.newCells(piece, 0), 0,
                FurnitureService.newCells(piece, 180), 180));
    }

    private static FurnitureType wide(Object collision, Object lights) throws InvalidConfigException {
        YamlConfiguration yaml = Bundled.yaml("furniture.yml");
        String path = "furniture.plaza_lamp.";
        yaml.set(path + "space", Bundled.box(List.of(-1, 0, 0), List.of(1, 0, 0)));
        yaml.set(path + "collision", collision);
        yaml.set(path + "lights", lights);
        yaml.set(path + "rotation-steps", 4);
        return CatalogParser.parse(yaml, item -> true).get("plaza_lamp");
    }
}
