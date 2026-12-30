package de.epiceric.shopchest.storefront;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import org.bukkit.Location;
import org.codemc.worldguardwrapper.WorldGuardWrapper;

import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/** Evaluates the configured discovery scope without ever loading a world or chunk. */
public final class MarketplaceScopeResolver {

    private final ShopChest plugin;

    public MarketplaceScopeResolver(ShopChest plugin) {
        this.plugin = plugin;
    }

    public boolean includes(Location location) {
        return location != null && location.getWorld() != null
                && (Config.storefrontGlobalLocationScope || isMarketplace(location));
    }

    private boolean worldGuardEnabled() {
        return plugin.getServer().getPluginManager().isPluginEnabled("WorldGuard");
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
        if (!worldGuardEnabled()) return status + "WorldGuard unavailable";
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
        if (location == null || location.getWorld() == null) {
            return false;
        }
        try {
            return marketplaceBoundary().map(boundary -> boundary.test(location)).orElse(false);
        } catch (RuntimeException exception) {
            plugin.debug(exception);
            return false;
        }
    }

    /**
     * Resolve the named region for a single capture on the server thread.
     * ShopChest's protection switch controls flags and listeners, not this read-only lookup.
     * An unavailable boundary is different from a verified region with no listings.
     */
    public Optional<Predicate<Location>> marketplaceBoundary() {
        if (!configured() || !worldGuardEnabled()) {
            return Optional.empty();
        }
        try {
            final MarketplaceScopePolicy policy = MarketplaceScopePolicy.marketplace(
                    Config.storefrontMarketplaceWorld, Config.storefrontMarketplaceRegion);
            final var world = plugin.getServer().getWorld(Config.storefrontMarketplaceWorld.strip());
            if (world == null || "__global__".equals(policy.marketplaceRegion())) {
                return Optional.empty();
            }
            return WorldGuardWrapper.getInstance().getRegion(world, policy.marketplaceRegion())
                    .filter(region -> policy.includes(world.getName(), Set.of(region.getId())))
                    // WorldGuard contains() tests block coordinates only. Match the loaded world too.
                    .map(region -> location -> location != null && location.getWorld() == world
                            && region.contains(location));
        } catch (RuntimeException exception) {
            plugin.debug(exception);
            return Optional.empty();
        }
    }
}
