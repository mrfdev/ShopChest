package de.epiceric.shopchest.storefront;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import org.bukkit.Location;
import org.codemc.worldguardwrapper.WorldGuardWrapper;

import java.util.Set;
import java.util.stream.Collectors;

/** Evaluates the configured discovery scope without ever loading a world or chunk. */
public final class MarketplaceScopeResolver {

    private final ShopChest plugin;

    public MarketplaceScopeResolver(ShopChest plugin) {
        this.plugin = plugin;
    }

    public boolean includes(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        return Config.storefrontGlobalLocationScope || isMarketplace(location);
    }

    private boolean configured() {
        return Config.storefrontMarketplaceWorld != null && !Config.storefrontMarketplaceWorld.isBlank()
                && Config.storefrontMarketplaceRegion != null && !Config.storefrontMarketplaceRegion.isBlank();
    }

    /** Suitable for a copied support report. Never print the configured world or region. */
    public String diagnostics() {
        String mode = Config.storefrontGlobalLocationScope ? "GLOBAL" : "MARKETPLACE";
        String status = "Discovery scope: " + mode + " | ";
        if (!configured()) return status + "WorldGuard marketplace settings incomplete";
        if (!plugin.hasWorldGuard()) return status + "WorldGuard unavailable or disabled";
        try {
            var world = plugin.getServer().getWorld(Config.storefrontMarketplaceWorld.strip());
            if (world == null) return status + "WorldGuard active, marketplace world unloaded or missing";
            boolean found = WorldGuardWrapper.getInstance()
                    .getRegion(world, Config.storefrontMarketplaceRegion.strip()).isPresent();
            return status + (found ? "WorldGuard region available" : "WorldGuard region missing");
        } catch (RuntimeException error) {
            plugin.debug(error);
            return status + "WorldGuard region check failed";
        }
    }

    public boolean isMarketplace(Location location) {
        if (location == null || location.getWorld() == null || !configured() || !plugin.hasWorldGuard()) {
            return false;
        }
        try {
            final Set<String> regions = WorldGuardWrapper.getInstance()
                    .getRegions(location)
                    .stream()
                    .map(region -> region.getId())
                    .collect(Collectors.toUnmodifiableSet());
            return marketplacePolicy().includes(location.getWorld().getName(), regions);
        } catch (RuntimeException exception) {
            plugin.debug(exception);
            return false;
        }
    }

    private MarketplaceScopePolicy marketplacePolicy() {
        return MarketplaceScopePolicy.marketplace(
                Config.storefrontMarketplaceWorld,
                Config.storefrontMarketplaceRegion);
    }
}
