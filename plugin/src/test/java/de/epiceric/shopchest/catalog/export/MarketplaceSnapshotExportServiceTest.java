package de.epiceric.shopchest.catalog.export;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.catalog.RuntimeCatalogueListing;
import de.epiceric.shopchest.catalog.RuntimePublicCatalogueService;
import de.epiceric.shopchest.storefront.StorefrontProfile;
import org.bukkit.Server;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MarketplaceSnapshotExportServiceTest {
    @Test
    void aModerationEditDuringInspectionStopsTheExportBeforeWriting() {
        ShopChest plugin = mock(ShopChest.class, withSettings().mockMaker(MockMakers.INLINE));
        Server server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.isPrimaryThread()).thenReturn(true);
        var catalogue = mock(RuntimePublicCatalogueService.class, withSettings().mockMaker(MockMakers.INLINE)
                .useConstructor(plugin).defaultAnswer(CALLS_REAL_METHODS));
        when(plugin.getPublicCatalogue()).thenReturn(catalogue);
        doReturn(true).when(catalogue).isReady();
        var finish = new AtomicReference<Consumer<List<RuntimeCatalogueListing>>>();
        doAnswer(call -> {
            finish.set(call.getArgument(1));
            return null;
        }).when(catalogue).inspectAll(anyList(), any());
        var service = new MarketplaceSnapshotExportService(plugin);
        var failure = new AtomicReference<Throwable>();
        var status = service.export(result -> fail("Must not export stale storefronts"), failure::set);
        assertEquals(MarketplaceSnapshotExportService.StartResult.STARTED, status);
        assertTrue(service.isExporting());
        catalogue.applyProfileUpdate(new StorefrontProfile(UUID.randomUUID(), "Hidden", null, null, null,
                true, true, 1));
        finish.get().accept(List.of());
        assertInstanceOf(IllegalStateException.class, failure.get());
        assertFalse(service.isExporting());
        verify(server, never()).getScheduler();
    }
}
