package de.epiceric.shopchest.storefront;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import org.bukkit.Location;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MarketplaceScopeResolverTest {
    @Test
    void diagnosticsNeverDiscloseWorldOrRegionAndMissingHookFailsClosedForMarketplace() {
        var world = mock(World.class);
        when(world.getName()).thenReturn("private_world");
        var location = new Location(world, 32, 80, 90);
        ShopChest plugin = mock(ShopChest.class, withSettings().mockMaker(org.mockito.MockMakers.INLINE));
        var server = mock(org.bukkit.Server.class);
        var plugins = mock(org.bukkit.plugin.PluginManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(plugins);
        var scope = new MarketplaceScopeResolver(plugin);
        String previousWorld = Config.storefrontMarketplaceWorld, previousRegion = Config.storefrontMarketplaceRegion;
        boolean global = Config.storefrontGlobalLocationScope;
        try {
            Config.storefrontMarketplaceWorld = "private_world";
            Config.storefrontMarketplaceRegion = "private_region";
            Config.storefrontGlobalLocationScope = false;
            assertFalse(scope.includes(location));
            assertTrue(scope.diagnostics().contains("WorldGuard unavailable"));
            assertFalse(scope.diagnostics().contains("private"));
            Config.storefrontGlobalLocationScope = true;
            assertTrue(scope.includes(location));
            assertTrue(scope.diagnostics().contains("GLOBAL"));
            assertFalse(scope.isMarketplace(location));
            Config.storefrontGlobalLocationScope = false;
            Config.storefrontMarketplaceRegion = " ";
            assertFalse(scope.includes(location));
            assertTrue(scope.diagnostics().contains("incomplete"));
        } finally {
            Config.storefrontMarketplaceWorld = previousWorld;
            Config.storefrontMarketplaceRegion = previousRegion;
            Config.storefrontGlobalLocationScope = global;
        }
    }
}
