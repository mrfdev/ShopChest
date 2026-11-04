package de.epiceric.shopchest.external;

import de.epiceric.shopchest.ShopChest;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.*;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.logging.Logger;

import static de.epiceric.shopchest.external.AutoSellPurchaseGuard.Result.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static com.onemb.cmiapi.lib.RewardDeliveryMode.*;

class AutoSellPurchaseGuardTest {
    public record Decision(boolean allowed, boolean stateChanged, String actionCommand,
                           CompletionStage<Void> readiness) { }
    public interface Api extends Plugin {
        Decision preview(Player player);
        Decision prepare(Player player, com.onemb.cmiapi.lib.RewardDeliveryMode mode, String source);
    }

    private MockedStatic<Bukkit> bukkit;
    private PluginManager plugins;
    private Player player;
    private Api api;
    private AutoSellPurchaseGuard guard;
    private Logger logger;

    @BeforeEach void setup() {
        bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE));
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
        ShopChest plugin = mock(ShopChest.class, withSettings().mockMaker(MockMakers.INLINE));
        Server server = mock(Server.class);
        plugins = mock(PluginManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(plugins);
        logger = mock(Logger.class);
        when(plugin.getLogger()).thenReturn(logger);
        player = mock(Player.class);
        api = mock(Api.class);
        when(api.isEnabled()).thenReturn(true);
        when(plugins.getPlugin("1MB-CMIAPI-AutoSell")).thenReturn(api);
        when(api.preview(player)).thenReturn(new Decision(true, false, "", null));
        when(api.prepare(player, MANUAL_CLAIM, "ShopChest purchase"))
                .thenReturn(new Decision(true, false, "", null));
        guard = new AutoSellPurchaseGuard(plugin);
    }

    @AfterEach void cleanup() { bukkit.close(); }

    @Test void absentProviderAllowsPurchases() {
        when(plugins.getPlugin("1MB-CMIAPI-AutoSell")).thenReturn(null);
        assertEquals(ALLOWED, guard.check(player));
        verifyNoInteractions(api);
    }

    @Test void disabledProviderAllowsPurchases() {
        when(api.isEnabled()).thenReturn(false);
        assertEquals(ALLOWED, guard.check(player));
        verify(api, never()).preview(any());
    }

    @Test void libraryAliasUsesSamePublicContract() {
        when(plugins.getPlugin("1MB-CMIAPI-AutoSell")).thenReturn(null);
        when(plugins.getPlugin("1MB-Lib-AutoSell")).thenReturn(api);
        when(api.preview(player)).thenReturn(new Decision(false, false, "/autosell", null));
        assertEquals(ENABLED, guard.check(player));
    }

    @Test void offRequiresManualPreparationWithTheSamePlayer() {
        assertEquals(ALLOWED, guard.check(player));
        verify(api).preview(player);
        verify(api).prepare(player, MANUAL_CLAIM, "ShopChest purchase");
        verify(api, never()).prepare(any(), eq(AUTOMATIC_DELIVERY), anyString());
    }

    @Test void enabledNeverDisablesAutoSell() {
        when(api.preview(player)).thenReturn(new Decision(false, false, "/autosell", null));
        assertEquals(ENABLED, guard.check(player));
        verify(api, never()).prepare(any(), any(), anyString());
    }

    @Test void savingOrSettlingRequiresFreshCheckEvenWhenFutureCompletes() {
        CompletableFuture<Void> readiness = new CompletableFuture<>();
        when(api.prepare(player, MANUAL_CLAIM, "ShopChest purchase"))
                .thenReturn(new Decision(false, false, "", readiness));
        assertEquals(BUSY, guard.check(player));
        readiness.complete(null);
        assertEquals(BUSY, guard.check(player));
        when(api.prepare(player, MANUAL_CLAIM, "ShopChest purchase"))
                .thenReturn(new Decision(true, false, "", null));
        assertEquals(ALLOWED, guard.check(player));
    }

    @Test void toggleBetweenPreviewAndPrepareStillBlocks() {
        when(api.prepare(player, MANUAL_CLAIM, "ShopChest purchase"))
                .thenReturn(new Decision(false, false, "/autosell toggle", null));
        assertEquals(ENABLED, guard.check(player));
    }

    @Test void missingPublicApiFailsClosedAndLogsOnce() {
        Plugin incompatible = mock(Plugin.class);
        when(incompatible.isEnabled()).thenReturn(true);
        when(plugins.getPlugin("1MB-CMIAPI-AutoSell")).thenReturn(incompatible);
        for (int i = 0; i < 20; i++) assertEquals(UNAVAILABLE, guard.check(player));
        verify(logger).warning(anyString());
        when(plugins.getPlugin("1MB-CMIAPI-AutoSell")).thenReturn(api);
        assertEquals(ALLOWED, guard.check(player));
    }

    @Test void throwingProviderFailsClosedAndCanRecover() {
        when(api.preview(player)).thenThrow(new IllegalStateException("fixture"));
        assertEquals(UNAVAILABLE, guard.check(player));
        doReturn(new Decision(true, false, "", null)).when(api).preview(player);
        assertEquals(ALLOWED, guard.check(player));
    }

    @Test void nullOrMalformedDecisionsFailClosed() {
        when(api.preview(player)).thenReturn(null);
        assertEquals(UNAVAILABLE, guard.check(player));
        when(api.preview(player)).thenReturn(new Decision(true, true, "", null));
        assertEquals(UNAVAILABLE, guard.check(player));
        when(api.preview(player)).thenReturn(new Decision(true, false, "", new CompletableFuture<>()));
        assertEquals(UNAVAILABLE, guard.check(player));
        when(api.preview(player)).thenReturn(new Decision(false, false, "", null));
        assertEquals(UNAVAILABLE, guard.check(player));
    }

    @Test void offThreadFailsClosedWithoutTouchingProvider() {
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(false);
        assertEquals(UNAVAILABLE, guard.check(player));
        verifyNoInteractions(plugins, api);
    }
}
