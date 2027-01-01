package com.okereke.oaksfurniture;

import java.util.Collection;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * Asks FriendlyOaksClaims who may build. Without that plugin nothing is claimed.
 * If it is installed but does not answer, the answer is no.
 */
public final class ClaimsHook {

    private static final String PLUGIN = "FriendlyOaksClaims";
    private static final String API = "com.okereke.friendlyoaks.claims.api.ClaimsApi";

    private final Logger logger;
    private boolean warned;

    public ClaimsHook(Logger logger) {
        this.logger = logger;
    }

    public boolean canBuild(Player player, Collection<Location> blocks) {
        if (!installed()) {
            return true;
        }
        try {
            Api api = find();
            var allows = api.type.getMethod("allows", Player.class, Location.class, String.class);
            for (Location block : blocks) {
                if (!Boolean.TRUE.equals(allows.invoke(api.provider, player, block, "build"))) {
                    return false;
                }
            }
            warned = false;
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            warn(e);
            return false;
        }
    }

    public boolean ownsLand(Player player, Location block) {
        if (!installed()) {
            return false;
        }
        try {
            Api api = find();
            Object owner = api.type.getMethod("landOwnerAt", Location.class).invoke(api.provider, block);
            return owner instanceof UUID uuid && uuid.equals(player.getUniqueId());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            warn(e);
            return false;
        }
    }

    private static boolean installed() {
        return Bukkit.getPluginManager().getPlugin(PLUGIN) != null;
    }

    private record Api(Class<?> type, Object provider) {
    }

    private static Api find() throws ReflectiveOperationException {
        for (Class<?> service : Bukkit.getServicesManager().getKnownServices()) {
            if (service.getName().equals(API)) {
                RegisteredServiceProvider<?> registration = Bukkit.getServicesManager().getRegistration(service);
                if (registration != null) {
                    return new Api(service, registration.getProvider());
                }
            }
        }
        throw new ClassNotFoundException(API + " is not registered");
    }

    private void warn(Throwable cause) {
        if (!warned) {
            warned = true;
            logger.log(Level.WARNING, PLUGIN + " does not answer. Player furniture stays blocked until it does.", cause);
        }
    }
}
