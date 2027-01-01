package com.okereke.oaksfurniture;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Snow;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Places, turns and removes pieces, and owns the blocks they use. Main thread only. */
final class FurnitureService {
    enum Result { DONE, WAITING, NO_SPACE, CANNOT_ROTATE, NOT_TURNED, RETIRED }

    /** Writes the global variant choices to disk. */
    interface StateStore {
        void save(VariantState state) throws IOException;
    }

    /** Players who only touch a block's edge do not count as standing inside it. */
    private static final double EDGE = 0.001;

    private final Logger logger;
    private final VariantState state;
    private final StateStore store;
    private final Map<UUID, Piece> loaded = new HashMap<>();
    private final Queue<Piece> deleted = new ArrayDeque<>();
    private final Map<BlockKey, UUID> index = new HashMap<>();
    private final Set<UUID> waiting = new HashSet<>();
    private Map<String, FurnitureType> catalog = Map.of();

    FurnitureService(Logger logger, VariantState state, StateStore store) {
        this.logger = logger;
        this.state = state;
        this.store = store;
    }

    Map<String, FurnitureType> catalog() {
        return catalog;
    }

    void useCatalog(Map<String, FurnitureType> newCatalog) {
        catalog = newCatalog;
        loaded.values().forEach(this::refresh);
    }

    // ---- Tracking ----

    /** Starts managing a loaded entity; null when it is not furniture or is already tracked. */
    Piece track(Entity entity) {
        if (loaded.containsKey(entity.getUniqueId())) {
            return null;
        }
        Piece piece = Piece.read(entity, logger);
        if (piece == null) {
            return null;
        }
        state.observe(piece.variantOrder);
        loaded.put(piece.id(), piece);
        claimBlocks(piece);
        if (piece.hasPending()) {
            waiting.add(piece.id());
        }
        return piece;
    }

    /** Stops managing a piece whose entity was unloaded. Its blocks stay in the world. */
    void untrack(UUID id) {
        Piece piece = loaded.remove(id);
        waiting.remove(id);
        if (piece != null) {
            piece.cells.forEach(cell -> index.remove(BlockKey.of(piece.block(cell.cell())), id));
        }
    }

    /** Remembers a piece whose entity was deleted, until {@link #clearDeleted()} removes its blocks. */
    boolean queueDeleted(UUID id) {
        Piece piece = takeDeleted(id);
        return piece != null && deleted.add(piece);
    }

    void clearDeleted() {
        for (Piece piece; (piece = deleted.poll()) != null; ) {
            clearBlocks(piece);
        }
    }

    /** Stops tracking a piece whose entity was deleted, keeping its blocks until they are cleared. */
    Piece takeDeleted(UUID id) {
        waiting.remove(id);
        return loaded.remove(id);
    }

    private void claimBlocks(Piece piece) {
        for (StoredCell cell : piece.cells) {
            Block block = piece.block(cell.cell());
            UUID other = index.putIfAbsent(BlockKey.of(block), piece.id());
            if (other != null && !other.equals(piece.id())) {
                logger.warning("Furniture " + piece.id() + " shares a block with " + other + " at "
                        + block.getX() + " " + block.getY() + " " + block.getZ() + ".");
            }
        }
    }

    Collection<Piece> pieces() {
        return loaded.values();
    }

    /** Piece that uses this block, or null. */
    Piece at(Block block) {
        UUID id = index.get(BlockKey.of(block));
        return id == null ? null : loaded.get(id);
    }

    boolean isProtected(Block block) {
        return index.containsKey(BlockKey.of(block));
    }

    /** Whether the block itself belongs to a piece, and not only the space it is in. */
    boolean isFurnitureBlock(Block block) {
        return isProtected(block) && (block.getType() == Material.BARRIER || block.getType() == Material.LIGHT);
    }

    Piece nearest(Location from, double radius, String typeId) {
        return loaded.values().stream()
                .filter(piece -> typeId == null || piece.typeId.equals(typeId))
                .filter(piece -> piece.world().equals(from.getWorld()))
                .filter(piece -> piece.centre().distanceSquared(from) <= radius * radius)
                .min(Comparator.comparingDouble(piece -> piece.centre().distanceSquared(from)))
                .orElse(null);
    }

    long playerPiecesInChunk(Block origin) {
        int x = origin.getX() >> 4;
        int z = origin.getZ() >> 4;
        return loaded.values().stream()
                .filter(piece -> piece.owner != null && piece.world().equals(origin.getWorld()))
                .filter(piece -> piece.origin.x() >> 4 == x && piece.origin.z() >> 4 == z)
                .count();
    }

    // ---- Placing, turning, removing ----

    /** Every block the piece needs, for land permission checks. */
    static List<Location> footprint(FurnitureType type, World world, Cell origin, float yaw) {
        int quarters = Rotation.quarters(yaw);
        List<Location> result = new ArrayList<>();
        for (Cell cell : type.space()) {
            Cell turned = cell.rotate(quarters);
            result.add(new Location(world, origin.x() + turned.x(), origin.y() + turned.y(),
                    origin.z() + turned.z()));
        }
        return result;
    }

    Result place(FurnitureType type, Block base, float yaw, UUID owner, String variant) throws IOException {
        Cell origin = new Cell(base.getX(), base.getY(), base.getZ());
        World world = base.getWorld();
        if (!fits(type, world, origin, yaw, null)) {
            return Result.NO_SPACE;
        }
        long order = variant == null ? 0 : state.next(System.currentTimeMillis());
        if (variant != null) {
            store.save(state);
        }
        List<StoredCell> cells = newCells(type, yaw);
        ItemDisplay display = world.spawn(position(type, world, origin, yaw), ItemDisplay.class,
                created -> {
                    created.setPersistent(true);
                    new Piece(created, type.id(), owner, origin, variant, order, cells).save();
                });
        if (!display.isValid()) {
            return Result.NO_SPACE;
        }
        track(display);
        Piece piece = loaded.get(display.getUniqueId());
        refresh(piece);
        return build(piece, type);
    }

    float nextYaw(Piece piece, FurnitureType type, int steps) {
        int turn = Rotation.turnFor(piece.yaw(), type.rotationSteps());
        return Rotation.yaw(Math.floorMod(turn + steps, type.rotationSteps()), type.rotationSteps());
    }

    Result rotate(Piece piece, int steps) {
        FurnitureType type = catalog.get(piece.typeId);
        if (type == null) {
            return Result.RETIRED;
        }
        if (type.rotationSteps() == 1) {
            return Result.CANNOT_ROTATE;
        }
        float yaw = nextYaw(piece, type, steps);
        List<StoredCell> turned = newCells(type, yaw);
        if (sameBlocks(type, piece.cells, piece.yaw(), turned, yaw)) {
            if (!piece.entity.teleport(position(type, piece.world(), piece.origin, yaw))) {
                return Result.NOT_TURNED;
            }
            return piece.hasPending() ? Result.WAITING : Result.DONE;
        }
        if (!fits(type, piece.world(), piece.origin, yaw, piece.id())) {
            return Result.NO_SPACE;
        }
        if (!piece.entity.teleport(position(type, piece.world(), piece.origin, yaw))) {
            return Result.NOT_TURNED;
        }
        clearBlocks(piece);
        piece.cells = List.copyOf(turned);
        piece.save();
        claimBlocks(piece);
        return build(piece, type);
    }

    void remove(Piece piece) {
        takeDeleted(piece.id());
        clearBlocks(piece);
        piece.entity.remove();
    }

    /** Puts the world back as it was, touching only blocks this piece still owns. */
    void clearBlocks(Piece piece) {
        for (StoredCell cell : piece.cells) {
            Block block = piece.block(cell.cell());
            if (!index.remove(BlockKey.of(block), piece.id())) {
                continue;
            }
            Material expected = switch (cell.kind()) {
                case PENDING -> null;
                case BARRIER -> Material.BARRIER;
                case LIGHT -> Material.LIGHT;
            };
            if (block.getType() == expected) {
                block.setBlockData(before(block, cell.snow()));
            }
        }
    }

    private static BlockData before(Block block, int snowLayers) {
        if (isWaterlogged(block)) {
            return Material.WATER.createBlockData();
        }
        if (snowLayers > 0) {
            Snow snow = (Snow) Material.SNOW.createBlockData();
            snow.setLayers(Math.min(snowLayers, snow.getMaximumLayers()));
            if (snow.isSupported(block)) {
                return snow;
            }
        }
        return Material.AIR.createBlockData();
    }

    /** Whether turning leaves every collision block and every light, with its level, where it was. */
    static boolean sameBlocks(FurnitureType type, List<StoredCell> now, float yaw, List<StoredCell> turned, float newYaw) {
        return positions(now, false).equals(positions(turned, false))
                && positions(now, true).equals(positions(turned, true))
                && levels(type, yaw).equals(levels(type, newYaw));
    }

    private static Set<Cell> positions(List<StoredCell> cells, boolean lights) {
        Set<Cell> result = new HashSet<>();
        for (StoredCell cell : cells) {
            if (lights == (cell.kind() == StoredCell.Kind.LIGHT)) {
                result.add(cell.cell());
            }
        }
        return result;
    }

    private static Map<Cell, Integer> levels(FurnitureType type, float yaw) {
        Map<Cell, Integer> result = new HashMap<>();
        type.lights().forEach(light -> result.put(light.at().rotate(Rotation.quarters(yaw)), light.level()));
        return result;
    }

    static List<StoredCell> newCells(FurnitureType type, float yaw) {
        int quarters = Rotation.quarters(yaw);
        List<StoredCell> cells = new ArrayList<>();
        type.collision().forEach(cell ->
                cells.add(new StoredCell(cell.rotate(quarters), StoredCell.Kind.PENDING, 0)));
        type.lights().forEach(light ->
                cells.add(new StoredCell(light.at().rotate(quarters), StoredCell.Kind.LIGHT, 0)));
        return cells;
    }

    private static Location position(FurnitureType type, World world, Cell origin, float yaw) {
        FurnitureType.Vec offset = type.display().offset();
        double[] turned = Rotation.offset(offset.x(), offset.z(), yaw);
        return new Location(world, origin.x() + 0.5 + turned[0], origin.y() + offset.y(),
                origin.z() + 0.5 + turned[1], yaw, 0);
    }

    private boolean fits(FurnitureType type, World world, Cell origin, float yaw, UUID self) {
        for (Location at : footprint(type, world, origin, yaw)) {
            if (at.getBlockY() < world.getMinHeight() || at.getBlockY() >= world.getMaxHeight()
                    || !isFree(at.getBlock(), at.getBlockY() == origin.y(), self)) {
                return false;
            }
        }
        return true;
    }

    private boolean isFree(Block block, boolean onGround, UUID self) {
        UUID user = index.get(BlockKey.of(block));
        if (user != null && !user.equals(self)) {
            return false;
        }
        Material type = block.getType();
        if (user != null && (type == Material.BARRIER || type == Material.LIGHT)) {
            return !isWaterlogged(block);
        }
        return type.isAir() || onGround && type == Material.SNOW;
    }

    private static boolean isWaterlogged(Block block) {
        return block.getBlockData() instanceof Waterlogged data && data.isWaterlogged();
    }

    private static int snowLayers(Block block) {
        return block.getBlockData() instanceof Snow snow ? snow.getLayers() : 0;
    }

    // ---- Blocks ----

    /** Lights appear at once; collision waits until nobody stands inside. */
    private Result build(Piece piece, FurnitureType type) {
        int quarters = Rotation.quarters(piece.yaw());
        Map<Cell, Integer> levels = new HashMap<>();
        type.lights().forEach(light -> levels.put(light.at().rotate(quarters), light.level()));
        List<StoredCell> cells = new ArrayList<>();
        for (StoredCell cell : piece.cells) {
            if (cell.kind() != StoredCell.Kind.LIGHT) {
                cells.add(cell);
                continue;
            }
            Block block = piece.block(cell.cell());
            cells.add(new StoredCell(cell.cell(), cell.kind(), snowLayers(block)));
            Levelled light = (Levelled) Material.LIGHT.createBlockData();
            light.setLevel(levels.get(cell.cell()));
            block.setBlockData(light);
        }
        piece.cells = List.copyOf(cells);
        piece.save();
        if (solidify(piece)) {
            waiting.remove(piece.id());
            return Result.DONE;
        }
        waiting.add(piece.id());
        return Result.WAITING;
    }

    /** Adds the collision of pieces that were waiting for someone to step away. */
    void retryCollision() {
        waiting.removeIf(id -> {
            Piece piece = loaded.get(id);
            return piece == null || solidify(piece);
        });
    }

    private boolean solidify(Piece piece) {
        if (!piece.hasPending()) {
            return true;
        }
        World world = piece.world();
        List<BoundingBox> players = new ArrayList<>();
        for (Player player : world.getPlayers()) {
            if (player.getGameMode() != GameMode.SPECTATOR && !player.isDead()) {
                players.add(player.getBoundingBox().expand(-EDGE));
            }
        }
        for (StoredCell cell : piece.cells) {
            if (cell.kind() != StoredCell.Kind.PENDING) {
                continue;
            }
            int x = piece.origin.x() + cell.cell().x();
            int y = piece.origin.y() + cell.cell().y();
            int z = piece.origin.z() + cell.cell().z();
            BoundingBox box = new BoundingBox(x, y, z, x + 1, y + 1, z + 1);
            if (!world.isChunkLoaded(x >> 4, z >> 4) || players.stream().anyMatch(box::overlaps)) {
                return false;
            }
        }
        List<StoredCell> cells = new ArrayList<>();
        boolean complete = true;
        for (StoredCell cell : piece.cells) {
            if (cell.kind() != StoredCell.Kind.PENDING) {
                cells.add(cell);
                continue;
            }
            Block block = piece.block(cell.cell());
            if (piece.id().equals(index.get(BlockKey.of(block)))
                    && isFree(block, cell.cell().y() == 0, piece.id())) {
                cells.add(new StoredCell(cell.cell(), StoredCell.Kind.BARRIER, snowLayers(block)));
                block.setBlockData(Material.BARRIER.createBlockData());
            } else {
                cells.add(cell);
                complete = false;
            }
        }
        piece.cells = List.copyOf(cells);
        piece.save();
        return complete;
    }

    // ---- Look ----

    /** Variant shown now: the newest order between the piece's own and the one for all. */
    String shownVariant(Piece piece, FurnitureType type) {
        return type.variantOrDefault(state.resolve(piece.typeId, piece.variant, piece.variantOrder));
    }

    String globalVariant(FurnitureType type) {
        return type.variantOrDefault(state.resolve(type.id(), null, 0));
    }

    /** Applies the catalog's look to a placed piece. Blocks already placed do not change. */
    void refresh(Piece piece) {
        FurnitureType type = catalog.get(piece.typeId);
        if (type == null || !piece.entity.isValid()) {
            return;
        }
        ItemDisplay entity = piece.entity;
        FurnitureType.Display look = type.display();
        entity.setItemStack(FurnitureItems.model(type, shownVariant(piece, type)));
        entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
        entity.setTransformation(new Transformation(vector(look.translation()),
                new Quaternionf().rotationY((float) Math.toRadians(look.modelYaw())),
                vector(look.scale()), new Quaternionf()));
        entity.setViewRange(look.viewRange());
        entity.setBrightness(new Display.Brightness(look.blockLight(), look.skyLight()));
        Location wanted = position(type, piece.world(), piece.origin, piece.yaw());
        if (wanted.distanceSquared(entity.getLocation()) > 1e-6) {
            entity.teleport(wanted);
        }
    }

    private static Vector3f vector(FurnitureType.Vec vec) {
        return new Vector3f((float) vec.x(), (float) vec.y(), (float) vec.z());
    }

    /** Changes every piece of a type, including the ones in unloaded chunks. */
    void setVariantForAll(FurnitureType type, String variant) throws IOException {
        VariantState.Order order =
                new VariantState.Order(variant, state.next(System.currentTimeMillis()));
        VariantState.Order previous = state.set(type.id(), order);
        try {
            store.save(state);
        } catch (IOException e) {
            state.set(type.id(), previous);
            throw e;
        }
        loaded.values().stream().filter(piece -> piece.typeId.equals(type.id()))
                .forEach(this::refresh);
    }

    void setVariant(Piece piece, String variant) throws IOException {
        long order = state.next(System.currentTimeMillis());
        store.save(state);
        piece.variant = variant;
        piece.variantOrder = order;
        piece.save();
        refresh(piece);
    }
}
