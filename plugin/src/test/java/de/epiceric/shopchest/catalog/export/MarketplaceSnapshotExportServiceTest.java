package de.epiceric.shopchest.catalog.export;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.catalog.RuntimePublicCatalogueService;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.storefront.StorefrontProfile;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.codemc.worldguardwrapper.WorldGuardWrapper;
import org.codemc.worldguardwrapper.region.IWrappedRegion;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockMakers;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MarketplaceSnapshotExportServiceTest {
    private enum Revocation { PROFILE, REGION }

    @ParameterizedTest
    @EnumSource(Revocation.class)
    void revokedAccessDuringInspectionStopsTheExportBeforeWriting(Revocation revocation) {
        ShopChest plugin = mock(ShopChest.class, withSettings().mockMaker(MockMakers.INLINE));
        Server server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.isPrimaryThread()).thenReturn(true);
        var catalogue = mock(RuntimePublicCatalogueService.class, withSettings().mockMaker(MockMakers.INLINE)
                .useConstructor(plugin).defaultAnswer(CALLS_REAL_METHODS));
        when(plugin.getPublicCatalogue()).thenReturn(catalogue);
        doReturn(true).when(catalogue).isReady();
        var scheduler = mock(BukkitScheduler.class);
        var task = mock(BukkitTask.class);
        when(task.getTaskId()).thenReturn(29);
        var tick = ArgumentCaptor.forClass(Runnable.class);
        when(scheduler.runTaskTimer(eq(plugin), tick.capture(), eq(0L), eq(1L))).thenReturn(task);
        var plugins = mock(PluginManager.class);
        var world = mock(World.class);
        var wrapper = mock(WorldGuardWrapper.class);
        var region = mock(IWrappedRegion.class);
        when(server.getPluginManager()).thenReturn(plugins);
        when(plugins.isPluginEnabled("WorldGuard")).thenReturn(true);
        when(server.getWorld("general")).thenReturn(world);
        when(world.getName()).thenReturn("general");
        when(region.getId()).thenReturn("shops");
        when(wrapper.getRegion(world, "shops")).thenReturn(Optional.of(region));
        var previousWorld = Config.storefrontMarketplaceWorld;
        var previousRegion = Config.storefrontMarketplaceRegion;
        try (var bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE));
             var guard = mockStatic(WorldGuardWrapper.class, withSettings().mockMaker(MockMakers.INLINE))) {
            Config.storefrontMarketplaceWorld = "general";
            Config.storefrontMarketplaceRegion = "shops";
            guard.when(WorldGuardWrapper::getInstance).thenReturn(wrapper);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            var service = new MarketplaceSnapshotExportService(plugin);
            var failure = new AtomicReference<Throwable>();
            var status = service.export(result -> fail("Must not export stale storefronts"), failure::set);
            assertEquals(MarketplaceSnapshotExportService.StartResult.STARTED, status);
            assertTrue(service.isExporting());
            if (revocation == Revocation.PROFILE) {
                catalogue.applyProfileUpdate(new StorefrontProfile(UUID.randomUUID(), "Hidden", null, null, null,
                        true, true, 1));
            } else {
                when(wrapper.getRegion(world, "shops")).thenReturn(Optional.empty());
            }
            tick.getValue().run();
            assertInstanceOf(IllegalStateException.class, failure.get());
            assertFalse(service.isExporting());
            verify(scheduler).cancelTask(29);
            verify(plugin, never()).getDataFolder();
            verify(server, never()).getScheduler();
        } finally {
            Config.storefrontMarketplaceWorld = previousWorld;
            Config.storefrontMarketplaceRegion = previousRegion;
        }
    }
}
