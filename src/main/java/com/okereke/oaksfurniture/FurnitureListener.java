package com.okereke.oaksfurniture;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Lets players place, turn and pick up furniture by hand. */
final class FurnitureListener implements Listener {
    private final OaksFurniturePlugin plugin;
    private final FurnitureService service;
    private final Messages messages;
    private final ClaimsHook claims;
    /** Tick of each player's last main hand action, so the same click does not use the other hand. */
    private final Map<UUID, Integer> handled = new HashMap<>();

    FurnitureListener(OaksFurniturePlugin plugin, FurnitureService service, Messages messages,
            ClaimsHook claims) {
        this.plugin = plugin;
        this.service = service;
        this.messages = messages;
        this.claims = claims;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        handled.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        switch (event.getAction()) {
            case LEFT_CLICK_BLOCK -> pickUp(event);
            case RIGHT_CLICK_BLOCK, RIGHT_CLICK_AIR -> rightClick(event);
            default -> { }
        }
    }

    private static boolean canWork(Player player) {
        return player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.CREATIVE;
    }

    private static boolean isAdmin(Player player) {
        return player.hasPermission(OaksFurniturePlugin.ADMIN);
    }

    private void rightClick(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (event.getHand() == EquipmentSlot.OFF_HAND) {
            Integer last = handled.get(player.getUniqueId());
            if (FurnitureItems.pieceId(player.getInventory().getItemInMainHand()) != null
                    || last != null && Bukkit.getCurrentTick() - last <= 1) {
                event.setCancelled(true);
            } else if (FurnitureItems.pieceId(event.getItem()) != null) {
                event.setUseItemInHand(Event.Result.DENY);
            }
            return;
        }
        String id = FurnitureItems.pieceId(event.getItem());
        if (id != null) {
            boolean denied = event.useItemInHand() == Event.Result.DENY;
            event.setUseItemInHand(Event.Result.DENY);
            if (event.getAction() == Action.RIGHT_CLICK_BLOCK && !denied && canWork(player)) {
                placeFromHand(event, id);
            }
        } else if (event.getAction() == Action.RIGHT_CLICK_BLOCK && player.isSneaking()
                && canWork(player) && player.getInventory().getItemInMainHand().isEmpty()) {
            rotate(event);
        }
    }

    private void placeFromHand(PlayerInteractEvent event, String id) {
        Player player = event.getPlayer();
        Block clicked = event.getClickedBlock();
        if (clicked.getType().isInteractable() && !player.isSneaking()) {
            return;
        }
        claimClick(event);
        Block base = baseFor(clicked, event.getBlockFace());
        if (base == null) {
            return;
        }
        FurnitureType type = service.catalog().get(id);
        if (type == null) {
            messages.send(player, "retired");
            return;
        }
        boolean admin = isAdmin(player);
        if (type.placement() == FurnitureType.Placement.STAFF && !admin) {
            messages.send(player, "staff-only", "piece", type.name());
            return;
        }
        if (!admin && !player.hasPermission(OaksFurniturePlugin.PLACE)) {
            messages.send(player, "no-permission");
            return;
        }
        float yaw = OaksFurniturePlugin.facing(player, type);
        Cell origin = new Cell(base.getX(), base.getY(), base.getZ());
        if (!admin && !claims.canBuild(player,
                FurnitureService.footprint(type, base.getWorld(), origin, yaw))) {
            messages.send(player, "no-build");
            return;
        }
        boolean server = type.placement() == FurnitureType.Placement.STAFF;
        if (!server && !withinLimit(player, base)) {
            return;
        }
        try {
            switch (service.place(type, base, yaw, server ? null : player.getUniqueId(), null)) {
                case DONE -> messages.send(player, "placed", "piece", type.name());
                case WAITING -> messages.send(player, "placed-waiting", "piece", type.name());
                default -> {
                    messages.send(player, "no-space", "piece", type.name());
                    return;
                }
            }
        } catch (IOException e) {
            plugin.reportSaveFailure(player, e);
            return;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            ItemStack held = player.getInventory().getItemInMainHand();
            held.subtract();
        }
        player.swingMainHand();
    }

    private boolean withinLimit(Player player, Block base) {
        int limit = plugin.settings().maxPerChunk();
        if (limit == 0) {
            return true;
        }
        if (!base.getChunk().isEntitiesLoaded()) {
            messages.send(player, "not-ready");
            return false;
        }
        if (service.playerPiecesInChunk(base) >= limit) {
            messages.send(player, "chunk-limit", "amount", Integer.toString(limit));
            return false;
        }
        return true;
    }

    private static Block baseFor(Block clicked, BlockFace face) {
        if (clicked.getType() == Material.SNOW || clicked.isReplaceable()) {
            return clicked;
        }
        return face == BlockFace.DOWN ? null : clicked.getRelative(face);
    }

    /** Takes over the click so neither the block nor the other hand reacts to it. */
    private void claimClick(PlayerInteractEvent event) {
        event.setCancelled(true);
        handled.put(event.getPlayer().getUniqueId(), Bukkit.getCurrentTick());
    }

    private boolean mayChange(Player player, Piece piece) {
        return isAdmin(player) || player.getUniqueId().equals(piece.owner)
                || claims.ownsLand(player, piece.centre());
    }

    private void rotate(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Piece piece = service.at(event.getClickedBlock());
        if (piece == null || piece.owner == null) {
            return;
        }
        claimClick(event);
        if (!mayChange(player, piece)) {
            messages.send(player, "not-yours");
            return;
        }
        FurnitureType type = service.catalog().get(piece.typeId);
        if (type != null && !isAdmin(player) && !claims.canBuild(player, FurnitureService.footprint(
                type, piece.world(), piece.origin, service.nextYaw(piece, type, 1)))) {
            messages.send(player, "no-build");
            return;
        }
        plugin.reportRotation(player, piece, service.rotate(piece, 1));
    }

    private void pickUp(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!player.isSneaking() || !canWork(player)) {
            return;
        }
        Piece piece = service.at(event.getClickedBlock());
        if (piece == null || piece.owner == null) {
            return;
        }
        event.setCancelled(true);
        if (!mayChange(player, piece)) {
            messages.send(player, "not-yours");
            return;
        }
        FurnitureType type = service.catalog().get(piece.typeId);
        if (type == null) {
            messages.send(player, "retired");
            return;
        }
        service.remove(piece);
        OaksFurniturePlugin.give(player, FurnitureItems.create(type, 1));
        messages.send(player, "picked-up", "piece", type.name());
    }
}
