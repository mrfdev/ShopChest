package de.epiceric.shopchest.storefront;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.catalog.RuntimePublicCatalogueService;
import de.epiceric.shopchest.catalog.export.MarketplaceSnapshotExportService;
import de.epiceric.shopchest.config.Config;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.plugin.PluginManager;
import org.codemc.worldguardwrapper.WorldGuardWrapper;
import org.codemc.worldguardwrapper.region.IWrappedRegion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;

import java.util.Optional;

import static de.epiceric.shopchest.catalog.export.MarketplaceSnapshotExportService.StartResult.MARKETPLACE_UNAVAILABLE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.*;

class MarketplaceScopeResolverTest {
    private final String previousWorld = Config.storefrontMarketplaceWorld;
    private final String previousRegion = Config.storefrontMarketplaceRegion;
    private final boolean previousScope = Config.storefrontGlobalLocationScope;
    private final boolean previousIntegration = Config.enableWorldGuardIntegration;
    private final ShopChest plugin = mock(ShopChest.class, withSettings().mockMaker(MockMakers.INLINE));
    private final Server server = mock(Server.class);
    private final PluginManager plugins = mock(PluginManager.class);
    private final World world = mock(World.class);
    private final WorldGuardWrapper wrapper = mock(WorldGuardWrapper.class);
    private final IWrappedRegion shops = mock(IWrappedRegion.class);
    private final MarketplaceScopeResolver scope = new MarketplaceScopeResolver(plugin);
    private final Location inside = new Location(world, 12, 64, 15);
    private MockedStatic<WorldGuardWrapper> worldGuard;

    @BeforeEach
    void setUp() {
        Config.storefrontMarketplaceWorld = "general";
        Config.storefrontMarketplaceRegion = "shops";
        Config.storefrontGlobalLocationScope = true;
        Config.enableWorldGuardIntegration = false;
        when(plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(plugins);
        when(plugins.isPluginEnabled("WorldGuard")).thenReturn(true);
        when(server.getWorld("general")).thenReturn(world);
        when(world.getName()).thenReturn("general");
        when(shops.getId()).thenReturn("shops");
        when(shops.contains(inside)).thenReturn(true);
        when(wrapper.getRegion(world, "shops")).thenReturn(Optional.of(shops));
        worldGuard = mockStatic(WorldGuardWrapper.class, withSettings().mockMaker(MockMakers.INLINE));
        worldGuard.when(WorldGuardWrapper::getInstance).thenReturn(wrapper);
    }

    @AfterEach
    void restore() {
        if (worldGuard != null) worldGuard.close();
        Config.storefrontMarketplaceWorld = previousWorld;
        Config.storefrontMarketplaceRegion = previousRegion;
        Config.storefrontGlobalLocationScope = previousScope;
        Config.enableWorldGuardIntegration = previousIntegration;
    }

    @Test
    void disabledProtectionStillRecognizesTheMarketplaceInBothDiscoveryModes() {
        assertFalse(plugin.hasWorldGuard());
        assertTrue(scope.isMarketplace(inside));
        Config.storefrontGlobalLocationScope = false;
        assertTrue(scope.includes(inside));
        assertFalse(Config.enableWorldGuardIntegration);
    }

    @Test
    void globalDiscoveryNeverWidensTheExportEvenWhenProtectionIsEnabled() {
        Config.enableWorldGuardIntegration = true;
        when(plugin.hasWorldGuard()).thenReturn(true);
        Location nextDoor = new Location(world, 13, 64, 15);
        Location otherWorld = new Location(mock(World.class), 12, 64, 15);
        when(shops.contains(otherWorld)).thenReturn(true); // WorldGuard checks only the coordinates.
        assertTrue(scope.includes(nextDoor));
        assertTrue(scope.includes(otherWorld));
        var boundary = scope.marketplaceBoundary().orElseThrow();
        assertTrue(boundary.test(inside));
        assertFalse(boundary.test(nextDoor));
        assertFalse(boundary.test(otherWorld));
        assertFalse(boundary.test(null));
        Config.storefrontGlobalLocationScope = false;
        assertFalse(scope.includes(nextDoor));
        assertFalse(scope.includes(otherWorld));
    }

    @Test
    void aNewCaptureUsesTheCurrentRegionAndRejectsAnUnverifiedBoundary() {
        assertTrue(scope.isMarketplace(inside));
        when(shops.contains(inside)).thenReturn(false);
        assertFalse(scope.marketplaceBoundary().orElseThrow().test(inside));
        when(wrapper.getRegion(world, "shops")).thenReturn(Optional.empty());
        assertTrue(scope.marketplaceBoundary().isEmpty());
        when(wrapper.getRegion(world, "shops")).thenThrow(new IllegalStateException("lookup failed"));
        assertTrue(scope.marketplaceBoundary().isEmpty());
        when(server.getWorld("general")).thenReturn(null);
        assertTrue(scope.marketplaceBoundary().isEmpty());
        Config.storefrontMarketplaceRegion = " ";
        assertTrue(scope.marketplaceBoundary().isEmpty());
    }

    @Test
    void missingProviderStopsBeforeInspectingOrWritingAndAllowsAnotherAttempt() {
        var catalogue = mock(RuntimePublicCatalogueService.class, withSettings().mockMaker(MockMakers.INLINE));
        when(plugin.getPublicCatalogue()).thenReturn(catalogue);
        when(catalogue.isReady()).thenReturn(true);
        when(server.isPrimaryThread()).thenReturn(true);
        when(plugins.isPluginEnabled("WorldGuard")).thenReturn(false);
        assertTrue(scope.includes(inside));
        Config.storefrontGlobalLocationScope = false;
        assertFalse(scope.includes(inside));
        var service = new MarketplaceSnapshotExportService(plugin);
        assertEquals(MARKETPLACE_UNAVAILABLE, service.export(result -> fail(), error -> fail(error)));
        assertFalse(service.isExporting());
        worldGuard.verifyNoInteractions();

        when(plugins.isPluginEnabled("WorldGuard")).thenReturn(true);
        when(wrapper.getRegion(world, "shops")).thenReturn(Optional.empty());
        assertEquals(MARKETPLACE_UNAVAILABLE, service.export(result -> fail(), error -> fail(error)));
        assertFalse(service.isExporting());
        verify(catalogue, never()).entries();
        verify(server, never()).getScheduler();
    }
}
