package com.okereke.oaksfurniture;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/** The /furniture command, for staff and the console. */
final class FurnitureCommand implements TabExecutor {
    private static final List<String> ACTIONS =
            List.of("give", "place", "rotate", "remove", "variant", "info", "list", "reload");
    private static final int MAX_GIVE = 64;

    private final OaksFurniturePlugin plugin;
    private final FurnitureService service;
    private final Messages messages;

    FurnitureCommand(OaksFurniturePlugin plugin, FurnitureService service, Messages messages) {
        this.plugin = plugin;
        this.service = service;
        this.messages = messages;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(OaksFurniturePlugin.ADMIN)) {
            messages.send(sender, "no-permission");
            return true;
        }
        switch (args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT)) {
            case "give" -> give(sender, args);
            case "place" -> place(sender, args);
            case "rotate" -> rotate(sender, args);
            case "remove" -> remove(sender);
            case "variant" -> variant(sender, args);
            case "info" -> info(sender);
            case "list" -> list(sender);
            case "reload" -> reload(sender);
            default -> usage(sender, "");
        }
        return true;
    }

    private void usage(CommandSender sender, String action) {
        messages.send(sender, "usage", "input", switch (action.toLowerCase(Locale.ROOT)) {
            case "give" -> "/furniture give <piece> [player] [amount]";
            case "place" -> "/furniture place <piece> [variant]";
            case "variant" -> "/furniture variant <piece> <variant> [all|nearest]";
            default -> "/furniture <give|place|rotate|remove|variant|info|list|reload>";
        });
    }

    private FurnitureType type(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender, args[0]);
            return null;
        }
        FurnitureType type = service.catalog().get(args[1].toLowerCase(Locale.ROOT));
        if (type == null) {
            messages.send(sender, "unknown-piece", "input", args[1]);
        }
        return type;
    }

    /** Variant named in the arguments, or null after telling the sender it does not exist. */
    private String variantName(CommandSender sender, FurnitureType type, String input) {
        String name = input.toLowerCase(Locale.ROOT);
        if (type.variants().containsKey(name)) {
            return name;
        }
        messages.send(sender, "unknown-variant", "piece", type.name(), "input", input);
        return null;
    }

    private Player player(CommandSender sender) {
        if (sender instanceof Player player) {
            return player;
        }
        messages.send(sender, "players-only");
        return null;
    }

    private Piece nearest(Player player, String typeId) {
        double radius = plugin.settings().nearestRadius();
        Piece piece = service.nearest(player.getLocation(), radius, typeId);
        if (piece == null) {
            String shown = radius == Math.rint(radius)
                    ? Long.toString((long) radius) : Double.toString(radius);
            messages.send(player, "none-near", "radius", shown);
        }
        return piece;
    }

    private String name(Piece piece) {
        FurnitureType type = service.catalog().get(piece.typeId);
        return type == null ? piece.typeId : type.name();
    }

    /** Whole number between the limits, or null after telling the sender it is not valid. */
    private Integer number(CommandSender sender, String input, int min, int max) {
        try {
            int value = Integer.parseInt(input);
            if (value >= min && value <= max) {
                return value;
            }
        } catch (NumberFormatException e) {
            // Reported below, like a number out of range.
        }
        messages.send(sender, "bad-number", "input", input);
        return null;
    }

    private void give(CommandSender sender, String[] args) {
        FurnitureType type = type(sender, args);
        if (type == null) {
            return;
        }
        Player target = args.length > 2 ? Bukkit.getPlayerExact(args[2]) : player(sender);
        if (target == null) {
            if (args.length > 2) {
                messages.send(sender, "unknown-player", "input", args[2]);
            }
            return;
        }
        Integer amount = args.length > 3 ? number(sender, args[3], 1, MAX_GIVE) : Integer.valueOf(1);
        if (amount == null) {
            return;
        }
        OaksFurniturePlugin.give(target, FurnitureItems.create(type, amount));
        messages.send(sender, "given", "amount", amount.toString(), "piece", type.name(),
                "player", target.getName());
    }

    private void place(CommandSender sender, String[] args) {
        Player player = player(sender);
        FurnitureType type = player == null ? null : type(sender, args);
        if (type == null) {
            return;
        }
        String variant = null;
        if (args.length > 2) {
            variant = variantName(sender, type, args[2]);
            if (variant == null) {
                return;
            }
        }
        float yaw = OaksFurniturePlugin.facing(player, type);
        try {
            String key = switch (service.place(type, player.getLocation().getBlock(), yaw, null, variant)) {
                case DONE -> "placed";
                case WAITING -> "placed-waiting";
                default -> "no-space";
            };
            messages.send(player, key, "piece", type.name());
        } catch (IOException e) {
            plugin.reportSaveFailure(player, e);
        }
    }

    private void rotate(CommandSender sender, String[] args) {
        Player player = player(sender);
        Integer steps = player == null ? null
                : args.length > 1 ? number(sender, args[1], -16, 16) : Integer.valueOf(1);
        Piece piece = steps == null ? null : nearest(player, null);
        if (piece != null) {
            plugin.reportRotation(player, piece, service.rotate(piece, steps));
        }
    }

    private void remove(CommandSender sender) {
        Player player = player(sender);
        Piece piece = player == null ? null : nearest(player, null);
        if (piece == null) {
            return;
        }
        FurnitureType type = service.catalog().get(piece.typeId);
        if (piece.owner != null && type == null) {
            messages.send(player, "retired");
            return;
        }
        String name = name(piece);
        service.remove(piece);
        if (piece.owner != null) {
            piece.centre().getWorld().dropItemNaturally(piece.centre(), FurnitureItems.create(type, 1));
        }
        messages.send(player, "removed", "piece", name);
    }

    private void variant(CommandSender sender, String[] args) {
        FurnitureType type = type(sender, args);
        if (type == null) {
            return;
        }
        String scope = args.length > 3 ? args[3].toLowerCase(Locale.ROOT) : "all";
        if (args.length < 3 || !List.of("all", "nearest").contains(scope)) {
            usage(sender, args[0]);
            return;
        }
        String variant = variantName(sender, type, args[2]);
        if (variant == null) {
            return;
        }
        if (scope.equals("nearest")) {
            Player player = player(sender);
            Piece piece = player == null ? null : nearest(player, type.id());
            if (piece != null) {
                try {
                    service.setVariant(piece, variant);
                    messages.send(sender, "variant-nearest", "piece", type.name(), "variant", variant);
                } catch (IOException e) {
                    plugin.reportSaveFailure(sender, e);
                }
            }
            return;
        }
        try {
            service.setVariantForAll(type, variant);
            messages.send(sender, "variant-all", "piece", type.name(), "variant", variant);
        } catch (IOException e) {
            plugin.reportSaveFailure(sender, e);
        }
    }

    private void info(CommandSender sender) {
        Player player = player(sender);
        Piece piece = player == null ? null : nearest(player, null);
        if (piece == null) {
            return;
        }
        FurnitureType type = service.catalog().get(piece.typeId);
        messages.send(player, "info", "piece", name(piece), "id", piece.typeId,
                "position", piece.origin.x() + " " + piece.origin.y() + " " + piece.origin.z(),
                "variant", type == null ? "retired" : service.shownVariant(piece, type),
                "owner", ownerName(piece),
                "collision", !piece.hasCollision() ? "none" : piece.hasPending() ? "waiting" : "on");
    }

    private static String ownerName(Piece piece) {
        if (piece.owner == null) {
            return "server";
        }
        OfflinePlayer owner = Bukkit.getOfflinePlayer(piece.owner);
        return owner.getName() == null ? piece.owner.toString() : owner.getName();
    }

    private void list(CommandSender sender) {
        for (FurnitureType type : service.catalog().values()) {
            long amount = service.pieces().stream()
                    .filter(piece -> piece.typeId.equals(type.id())).count();
            messages.send(sender, "list", "id", type.id(),
                    "placement", type.placement().name().toLowerCase(Locale.ROOT),
                    "variant", service.globalVariant(type), "amount", Long.toString(amount));
        }
    }

    private void reload(CommandSender sender) {
        List<String> problems = plugin.reload();
        if (problems.isEmpty()) {
            messages.send(sender, "reloaded", "amount", Integer.toString(service.catalog().size()));
            return;
        }
        messages.send(sender, "reload-failed");
        problems.forEach(problem -> messages.send(sender, "reload-problem", "input", problem));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label,
            String[] args) {
        if (!sender.hasPermission(OaksFurniturePlugin.ADMIN)) {
            return List.of();
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options(args).stream()
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }

    private Collection<String> options(String[] args) {
        if (args.length == 1) {
            return ACTIONS;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        boolean usesVariant = action.equals("place") || action.equals("variant");
        if (args.length == 2 && (usesVariant || action.equals("give"))) {
            return service.catalog().keySet();
        }
        if (args.length == 3 && action.equals("give")) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        }
        if (args.length == 3 && usesVariant) {
            FurnitureType type = service.catalog().get(args[1].toLowerCase(Locale.ROOT));
            return type == null ? List.of() : Map.copyOf(type.variants()).keySet();
        }
        return args.length == 4 && action.equals("variant") ? List.of("all", "nearest") : List.of();
    }
}
