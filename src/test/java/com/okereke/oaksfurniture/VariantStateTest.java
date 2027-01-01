package com.okereke.oaksfurniture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class VariantStateTest {

    @Test
    void theNewestChangeWins() {
        VariantState state = new VariantState();
        assertEquals("normal", state.resolve("lamp", "normal", 5));
        state.set("lamp", new VariantState.Order("winter", 10));
        assertEquals("winter", state.resolve("lamp", "normal", 9));
        assertEquals("normal", state.resolve("lamp", "normal", 10));
        assertEquals("normal", state.resolve("lamp", "normal", 11));
        assertEquals("normal", state.resolve("bench", "normal", 0));
    }

    @Test
    void numbersAlwaysGrowEvenIfTheClockGoesBack() {
        VariantState state = new VariantState();
        assertEquals(1000, state.next(1000));
        assertEquals(1001, state.next(1000));
        assertEquals(1002, state.next(5));
        state.observe(5000);
        assertEquals(5001, state.next(2000));
    }

    @Test
    void settingReturnsThePreviousOrderSoItCanBeUndone() {
        VariantState state = new VariantState();
        VariantState.Order first = new VariantState.Order("winter", 1);
        assertNull(state.set("lamp", first));
        assertEquals(first, state.set("lamp", null));
        assertEquals("normal", state.resolve("lamp", "normal", 0));
    }

    @Test
    void survivesARestart() throws InvalidConfigurationException {
        VariantState state = new VariantState();
        state.set("lamp", new VariantState.Order("winter", 1_798_000_000_000L));
        YamlConfiguration file = new YamlConfiguration();
        file.loadFromString(state.save().saveToString());
        VariantState loaded = VariantState.load(file);
        assertEquals("winter", loaded.resolve("lamp", "normal", 1_797_999_999_999L));
        assertEquals(1_798_000_000_001L, loaded.next(0));
    }
}
