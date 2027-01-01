package com.okereke.oaksfurniture;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/** Furniture with custom models for the server and its players. */
public final class OaksFurniturePlugin extends JavaPlugin {
    static final String ADMIN = "oaksfurniture.admin";
    static final String PLACE = "oaksfurniture.place";
    private static final String STATE_FILE = "state.yml";

    private final Messages messages = new Messages();
    private FurnitureService service;
    private Settings settings;
    private BukkitTask collisionTask;

    @Override
    public void onEnable() {
        for (String name : List.of("config.yml", "furniture.yml")) {
            if (!new File(getDataFolder(), name).exists()) {
                saveResource(name, false);
            }
        }
        VariantState state;
        try {
            settings = Settings.parse(bundled("config.yml"));
            state = loadState();
        } catch (IOException | InvalidConfigurationException | InvalidConfigException
                | IllegalArgumentException e) {
            // Starting with an empty state would overwrite the choices still in the file.
            getLogger().log(Level.SEVERE, "Could not start. Fix or remove " + STATE_FILE + ".", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        messages.use(settings.messages());
        service = new FurnitureService(getLogger(), state, this::saveState);
        List<String> problems = reload();
        if (!problems.isEmpty()) {
            getLogger().severe("The configuration has errors. Fix them and run /furniture reload.");
            problems.forEach(problem -> getLogger().severe("- " + problem));
            scheduleCollision();
        }

        ProtectionListener protection = new ProtectionListener(this, service, messages);
        getServer().getPluginManager().registerEvents(protection, this);
        getServer().getPluginManager().registerEvents(new FurnitureListener(
                this, service, messages, new ClaimsHook(getLogger())), this);
        FurnitureCommand command = new FurnitureCommand(this, service, messages);
        Objects.requireNonNull(getCommand("furniture")).setExecutor(command);
        for (World world : Bukkit.getWorlds()) {
            protection.adopt(world.getEntities());
        }
    }

    Settings settings() {
        return settings;
    }

    /** Reads both files again. On any problem nothing changes and the problems are returned. */
    List<String> reload() {
        List<String> problems = new ArrayList<>();
        Settings newSettings = null;
        Map<String, FurnitureType> newCatalog = null;
        try {
            YamlConfiguration config = read("config.yml");
            config.setDefaults(bundled("config.yml"));
            newSettings = Settings.parse(config);
        } catch (InvalidConfigException e) {
            e.problems().forEach(problem -> problems.add("config.yml: " + problem));
        } catch (IOException | InvalidConfigurationException e) {
            problems.add("config.yml: " + e.getMessage());
        }
        try {
            newCatalog = CatalogParser.parse(read("furniture.yml"), OaksFurniturePlugin::isItem);
        } catch (InvalidConfigException e) {
            e.problems().forEach(problem -> problems.add("furniture.yml: " + problem));
        } catch (IOException | InvalidConfigurationException e) {
            problems.add("furniture.yml: " + e.getMessage());
        }
        if (!problems.isEmpty()) {
            return problems;
        }
        settings = newSettings;
        messages.use(newSettings.messages());
        service.useCatalog(newCatalog);
        scheduleCollision();
        return List.of();
    }

    private static boolean isItem(String name) {
        Material material = Material.matchMaterial(name);
        return material != null && material.isItem() && !material.isAir();
    }

    private void scheduleCollision() {
        if (collisionTask != null) {
            collisionTask.cancel();
        }
        int ticks = settings.collisionRetryTicks();
        collisionTask = Bukkit.getScheduler().runTaskTimer(this, service::retryCollision, ticks, ticks);
    }

    private YamlConfiguration read(String name) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(new File(getDataFolder(), name));
        return yaml;
    }

    private YamlConfiguration bundled(String name) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        try (Reader reader = new InputStreamReader(
                Objects.requireNonNull(getResource(name), name), StandardCharsets.UTF_8)) {
            yaml.load(reader);
        }
        return yaml;
    }

    private VariantState loadState() throws IOException, InvalidConfigurationException {
        return VariantState.load(new File(getDataFolder(), STATE_FILE).exists()
                ? read(STATE_FILE) : new YamlConfiguration());
    }

    private void saveState(VariantState state) throws IOException {
        Path target = getDataFolder().toPath().resolve(STATE_FILE);
        Path temporary = target.resolveSibling(STATE_FILE + ".tmp");
        Files.writeString(temporary, state.save().saveToString(), StandardCharsets.UTF_8);
        Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
    }

    @Override
    public void onDisable() {
        if (service != null) {
            service.clearDeleted();
        }
    }

    void reportSaveFailure(CommandSender sender, IOException error) {
        getLogger().log(Level.SEVERE, "Could not save state.yml", error);
        messages.send(sender, "save-failed");
    }

    void nextTick(Runnable action) {
        if (isEnabled()) {
            Bukkit.getScheduler().runTask(this, action);
        }
    }

    /** Turn that makes a new piece face the player. */
    static float facing(Player player, FurnitureType type) {
        int steps = type.rotationSteps();
        return Rotation.yaw(Rotation.turnFor(player.getYaw() + 180, steps), steps);
    }

    /** Adds the item to the inventory and drops what does not fit. */
    static void give(Player player, ItemStack item) {
        player.getInventory().addItem(item).values().forEach(
                left -> player.getWorld().dropItem(player.getLocation(), left));
    }

    void reportRotation(Player player, Piece piece, FurnitureService.Result result) {
        FurnitureType type = service.catalog().get(piece.typeId);
        String key = switch (result) {
            case DONE, WAITING -> "rotated";
            case NO_SPACE -> "no-space-rotate";
            case CANNOT_ROTATE -> "cannot-rotate";
            case NOT_TURNED -> "not-turned";
            case RETIRED -> "retired";
        };
        messages.send(player, key, "piece", type == null ? piece.typeId : type.name());
    }
}
