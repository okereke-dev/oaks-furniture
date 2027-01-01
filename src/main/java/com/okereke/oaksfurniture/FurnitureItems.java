package com.okereke.oaksfurniture;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Builds and recognises the items that place furniture. */
final class FurnitureItems {
    private static final NamespacedKey PIECE = new NamespacedKey("oaksfurniture", "piece");

    private FurnitureItems() {
    }

    /** Item shown by a display, with the model of the given variant. */
    static ItemStack model(FurnitureType type, String variant) {
        ItemStack item = new ItemStack(Material.matchMaterial(type.itemMaterial()));
        item.editMeta(meta -> meta.setItemModel(
                NamespacedKey.fromString(type.variants().get(variant))));
        return item;
    }

    /** Item a player holds to place the piece. */
    static ItemStack create(FurnitureType type, int amount) {
        ItemStack item = new ItemStack(Material.matchMaterial(type.itemMaterial()), amount);
        item.editMeta(meta -> {
            meta.itemName(Component.text(type.name()));
            meta.setItemModel(NamespacedKey.fromString(type.itemModel()));
            meta.getPersistentDataContainer().set(PIECE, PersistentDataType.STRING, type.id());
        });
        return item;
    }

    /** Catalog id carried by the item, or null when it is not furniture. */
    static String pieceId(ItemStack item) {
        if (item == null || item.isEmpty()) {
            return null;
        }
        return item.getPersistentDataContainer().get(PIECE, PersistentDataType.STRING);
    }

    static boolean anyFurniture(ItemStack... items) {
        for (ItemStack item : items) {
            if (pieceId(item) != null) {
                return true;
            }
        }
        return false;
    }
}
