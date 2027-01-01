package com.okereke.oaksfurniture;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Crafter;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.inventory.PrepareInventoryResultEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.world.EntitiesLoadEvent;

/** Follows pieces as chunks load, and keeps their blocks and items from other uses. */
final class ProtectionListener implements Listener {
    private final OaksFurniturePlugin plugin;
    private final FurnitureService service;
    private final Messages messages;

    ProtectionListener(OaksFurniturePlugin plugin, FurnitureService service, Messages messages) {
        this.plugin = plugin;
        this.service = service;
        this.messages = messages;
    }

    // ---- Loading ----

    @EventHandler
    public void onLoad(EntitiesLoadEvent event) {
        adopt(event.getEntities());
    }

    /** Tracks the furniture among these entities and updates its look on the next tick. */
    void adopt(Iterable<Entity> entities) {
        for (Entity entity : entities) {
            Piece piece = service.track(entity);
            if (piece != null) {
                plugin.nextTick(() -> service.refresh(piece));
            }
        }
    }

    @EventHandler
    public void onRemove(EntityRemoveEvent event) {
        if (event.getCause() == EntityRemoveEvent.Cause.UNLOAD) {
            service.untrack(event.getEntity().getUniqueId());
            return;
        }
        if (service.queueDeleted(event.getEntity().getUniqueId())) {
            plugin.nextTick(service::clearDeleted);
        }
    }

    // ---- Blocks ----

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!service.isFurnitureBlock(event.getBlock())) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        Piece piece = service.at(event.getBlock());
        if (player.hasPermission(OaksFurniturePlugin.ADMIN)) {
            messages.send(player, "protected");
        } else if (piece != null && piece.owner != null) {
            messages.send(player, "protected-player");
        } else {
            messages.send(player, "protected-server");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        boolean blocked = service.isProtected(event.getBlockPlaced())
                || FurnitureItems.pieceId(event.getItemInHand()) != null;
        if (event instanceof BlockMultiPlaceEvent multi) {
            for (BlockState state : multi.getReplacedBlockStates()) {
                blocked |= service.isProtected(state.getBlock());
            }
        }
        if (blocked) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent event) {
        if (service.isProtected(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    /** Stops a dispenser from filling a cell that is still waiting for its collision block. */
    @EventHandler(ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        Block source = event.getBlock();
        if (source.getType() == Material.DISPENSER && fillsBlock(event.getItem().getType())
                && source.getBlockData() instanceof Directional facing
                && service.isProtected(source.getRelative(facing.getFacing()))) {
            event.setCancelled(true);
        }
    }

    private static boolean fillsBlock(Material item) {
        return item.name().endsWith("BUCKET") || item == Material.FLINT_AND_STEEL
                || Tag.SHULKER_BOXES.isTagged(item);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (service.isProtected(event.getToBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent event) {
        if (service.isProtected(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent event) {
        BlockFace face = event.getDirection();
        if (service.isProtected(event.getBlock().getRelative(face))
                || touches(event.getBlocks(), face)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent event) {
        BlockFace face = event.getDirection();
        if (touches(event.getBlocks(), face) || touches(event.getBlocks(), face.getOppositeFace())) {
            event.setCancelled(true);
        }
    }

    private boolean touches(List<Block> moved, BlockFace face) {
        return moved.stream().anyMatch(block -> service.isProtected(block)
                || service.isProtected(block.getRelative(face)));
    }

    // ---- Items ----

    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        if (FurnitureItems.anyFurniture(event.getInventory().getMatrix())) {
            event.getInventory().setResult(null);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        if (event.getBlock().getState() instanceof Crafter crafter
                && FurnitureItems.anyFurniture(crafter.getInventory().getContents())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPrepareResult(PrepareInventoryResultEvent event) {
        if (FurnitureItems.anyFurniture(event.getInventory().getContents())) {
            event.setResult(null);
        }
    }
}
