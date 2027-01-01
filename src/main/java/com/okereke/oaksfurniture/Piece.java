package com.okereke.oaksfurniture;

import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** One placed piece. Everything needed to restore it is stored in its display entity. */
final class Piece {
    private static final NamespacedKey TYPE = key("type");
    private static final NamespacedKey VARIANT = key("variant");
    private static final NamespacedKey VARIANT_ORDER = key("variant_order");
    private static final NamespacedKey OWNER = key("owner");
    private static final NamespacedKey ORIGIN = key("origin");
    private static final NamespacedKey CELLS = key("cells");
    /** A display this far from its stored origin was moved by something else. */
    private static final double MAX_DRIFT_SQUARED = 64 * 64;

    final ItemDisplay entity;
    final String typeId;
    /** Player who placed it, or null when it belongs to the server. */
    final UUID owner;
    final Cell origin;
    /** Variant chosen for this piece alone, or null. */
    String variant;
    long variantOrder;
    /** Blocks used by the piece, as offsets from the origin along the world axes. */
    List<StoredCell> cells;

    Piece(ItemDisplay entity, String typeId, UUID owner, Cell origin, String variant,
            long variantOrder, List<StoredCell> cells) {
        this.entity = entity;
        this.typeId = typeId;
        this.owner = owner;
        this.origin = origin;
        this.variant = variant;
        this.variantOrder = variantOrder;
        this.cells = List.copyOf(cells);
    }

    private static NamespacedKey key(String name) {
        return new NamespacedKey("oaksfurniture", name);
    }

    /** Reads a piece from an entity; null when the entity is not furniture or cannot be used. */
    static Piece read(Entity candidate, Logger logger) {
        if (!(candidate instanceof ItemDisplay display)) {
            return null;
        }
        PersistentDataContainer data = display.getPersistentDataContainer();
        String type = data.get(TYPE, PersistentDataType.STRING);
        if (type == null) {
            return null;
        }
        int[] at = data.get(ORIGIN, PersistentDataType.INTEGER_ARRAY);
        if (at == null || at.length != 3) {
            logger.warning("Furniture " + display.getUniqueId() + " has no valid origin; ignored.");
            return null;
        }
        Location centre = new Location(display.getWorld(), at[0] + 0.5, at[1], at[2] + 0.5);
        if (centre.distanceSquared(display.getLocation()) > MAX_DRIFT_SQUARED) {
            logger.warning("Furniture " + display.getUniqueId() + " is far from its origin; ignored.");
            return null;
        }
        List<StoredCell> cells = List.of();
        int[] stored = data.get(CELLS, PersistentDataType.INTEGER_ARRAY);
        if (stored != null) {
            try {
                cells = StoredCell.decode(stored);
            } catch (IllegalArgumentException e) {
                logger.warning("Furniture " + display.getUniqueId() + " has damaged block data; ignored: "
                        + e.getMessage());
                return null;
            }
        }
        return new Piece(display, type, readOwner(data, display, logger),
                new Cell(at[0], at[1], at[2]), data.get(VARIANT, PersistentDataType.STRING),
                data.getOrDefault(VARIANT_ORDER, PersistentDataType.LONG, 0L), cells);
    }

    private static UUID readOwner(PersistentDataContainer data, Entity entity, Logger logger) {
        String owner = data.get(OWNER, PersistentDataType.STRING);
        if (owner == null) {
            return null;
        }
        try {
            return UUID.fromString(owner);
        } catch (IllegalArgumentException e) {
            logger.warning("Furniture " + entity.getUniqueId()
                    + " has a damaged owner; treated as server furniture.");
            return null;
        }
    }

    void save() {
        PersistentDataContainer data = entity.getPersistentDataContainer();
        data.set(TYPE, PersistentDataType.STRING, typeId);
        data.set(ORIGIN, PersistentDataType.INTEGER_ARRAY,
                new int[] {origin.x(), origin.y(), origin.z()});
        data.set(CELLS, PersistentDataType.INTEGER_ARRAY, StoredCell.encode(cells));
        if (owner != null) {
            data.set(OWNER, PersistentDataType.STRING, owner.toString());
        }
        if (variant == null) {
            data.remove(VARIANT);
            data.remove(VARIANT_ORDER);
        } else {
            data.set(VARIANT, PersistentDataType.STRING, variant);
            data.set(VARIANT_ORDER, PersistentDataType.LONG, variantOrder);
        }
    }

    UUID id() {
        return entity.getUniqueId();
    }

    World world() {
        return entity.getWorld();
    }

    float yaw() {
        return entity.getLocation().getYaw();
    }

    Location centre() {
        return new Location(world(), origin.x() + 0.5, origin.y(), origin.z() + 0.5);
    }

    Block block(Cell offset) {
        return world().getBlockAt(origin.x() + offset.x(), origin.y() + offset.y(),
                origin.z() + offset.z());
    }

    boolean hasPending() {
        return cells.stream().anyMatch(cell -> cell.kind() == StoredCell.Kind.PENDING);
    }

    boolean hasCollision() {
        return cells.stream().anyMatch(cell -> cell.kind() != StoredCell.Kind.LIGHT);
    }
}
