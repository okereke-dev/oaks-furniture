package com.okereke.oaksfurniture;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** One piece of the catalog. */
public record FurnitureType(
        String id,
        String name,
        Placement placement,
        String itemMaterial,
        String itemModel,
        Display display,
        Set<Cell> space,
        Set<Cell> collision,
        List<Light> lights,
        int rotationSteps,
        Map<String, String> variants,
        String defaultVariant) {

    public enum Placement { STAFF, PLAYERS }

    public record Vec(double x, double y, double z) {
    }

    public record Display(Vec offset, Vec translation, Vec scale, float modelYaw, float viewRange,
                          int skyLight, int blockLight) {
    }

    public record Light(Cell at, int level) {
    }

    /** The variant itself if the piece still has it, or the default one. */
    public String variantOrDefault(String variant) {
        return variant != null && variants.containsKey(variant) ? variant : defaultVariant;
    }
}
