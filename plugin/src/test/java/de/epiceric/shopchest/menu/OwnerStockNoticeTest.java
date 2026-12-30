package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.event.ShopsLoadedEvent;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.utils.ShopUtils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OwnerStockNoticeTest {
    private final String previousCommand = Config.mainCommandName;
    private final boolean previousReminders = Config.lowStockReminders;
    private final boolean previousMessages = Config.enableVendorMessages;
    private final int previousThreshold = Config.lowStockBundles;
    private final int previousCooldown = Config.lowStockCooldownMinutes;
    private final ShopChest plugin = mock(ShopChest.class, withSettings().mockMaker(MockMakers.INLINE));
    private final ShopUtils shops = mock(ShopUtils.class);
    private final Player owner = mock(Player.class);
    private final List<Shop> registered = new ArrayList<>();
    private final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
    private final List<String> messages = new ArrayList<>();
    private MockedStatic<Bukkit> bukkit;
    private MockedStatic<ShopMenuStock> stock;
    private final BukkitScheduler scheduler = mock(BukkitScheduler.class);
    private int nextTaskId = 1;
    private ShopMenuController menus;

    @BeforeEach
    void setUp() {
        Config.lowStockReminders = Config.enableVendorMessages = true;
        Config.mainCommandName = "shops";
        Config.lowStockBundles = 2;
        Config.lowStockCooldownMinutes = 60;
        bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE));
        stock = mockStatic(ShopMenuStock.class, withSettings().mockMaker(MockMakers.INLINE));
        var server = mock(Server.class);
        var manager = mock(PluginManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(manager);
        when(server.getScheduler()).thenReturn(scheduler);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong()))
                .thenAnswer(call -> enqueue(call.getArgument(1), false));
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), anyLong(), anyLong()))
                .thenAnswer(call -> enqueue(call.getArgument(1), true));
        UUID id = UUID.randomUUID();
        when(owner.getUniqueId()).thenReturn(id);
        when(owner.isOnline()).thenReturn(true);
        when(server.getPlayer(id)).thenReturn(owner);
        when(plugin.getShopUtils()).thenReturn(shops);
        when(shops.getShops()).thenAnswer(call -> List.copyOf(registered));
        doAnswer(call -> {
            messages.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0)));
            return null;
        }).when(owner).sendMessage(any(Component.class));
        menus = new ShopMenuController(plugin);
    }

    @AfterEach
    void restore() {
        if (stock != null) stock.close();
        if (bukkit != null) bukkit.close();
        Config.mainCommandName = previousCommand;
        Config.lowStockReminders = previousReminders;
        Config.enableVendorMessages = previousMessages;
        Config.lowStockBundles = previousThreshold;
        Config.lowStockCooldownMinutes = previousCooldown;
    }

    private Shop shop(int id, int amount) {
        var shop = mock(Shop.class);
        var product = mock(ShopProduct.class);
        var location = new Location(null, id, 64, 0);
        when(shop.getLocation()).thenReturn(location);
        when(shop.getVendor()).thenReturn(owner);
        when(shop.hasId()).thenReturn(true);
        when(shop.getID()).thenReturn(id);
        when(shop.getShopType()).thenReturn(Shop.ShopType.NORMAL);
        when(shop.getBuyPrice()).thenReturn(1.0);
        when(shop.getProduct()).thenReturn(product);
        when(product.getAmount()).thenReturn(1);
        when(product.getLocalizedName()).thenReturn("Diamond Sword");
        when(shops.getShop(location)).thenReturn(shop);
        stock.when(() -> ShopMenuStock.inspect(plugin, shop)).thenReturn(
                new ShopMenuStock(amount == 0 ? ShopMenuStock.State.OUT_OF_STOCK : ShopMenuStock.State.AVAILABLE,
                        amount, false, false));
        return shop;
    }

    private void loaded(Shop shop) {
        registered.add(shop);
        menus.onShopsLoaded(new ShopsLoadedEvent(List.of(shop)));
    }

    private BukkitTask enqueue(Runnable action, boolean repeat) {
        var task = mock(BukkitTask.class);
        int id = nextTaskId++;
        var cancelled = new AtomicBoolean();
        when(task.getTaskId()).thenReturn(id);
        doAnswer(call -> { cancelled.set(true); return null; }).when(task).cancel();
        doAnswer(call -> { cancelled.set(true); return null; }).when(scheduler).cancelTask(id);
        tasks.add(new Runnable() {
            @Override public void run() {
                if (cancelled.get()) return;
                action.run();
                if (repeat && !cancelled.get()) tasks.add(this);
            }
        });
        return task;
    }

    private void runPending() {
        for (int i = 0; i < 300 && !tasks.isEmpty(); i++) tasks.remove().run();
        assertTrue(tasks.isEmpty(), "A quiet owner must not cause perpetual scans");
    }

    @Test
    void theSameEmptyShopAlreadyLoadedAtJoinSendsOneReminderDuringCooldown() {
        loaded(shop(71, 0));
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        runPending();
        assertEquals(1, messages.size());
        loaded(shop(72, 0));
        menus.requestLowStockReminder(owner.getUniqueId());
        runPending();
        assertEquals(1, messages.size());
    }

    @Test
    void anEmptyShopLoadedAfterTheLoginPassStillReachesItsOwner() {
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        runPending();
        assertTrue(messages.isEmpty());
        loaded(shop(71, 0));
        runPending();
        assertEquals(1, messages.size(), "No reminder when the empty shop arrived after login");
        assertTrue(messages.getFirst().contains("Out of stock"));
        assertTrue(messages.getFirst().contains("Diamond Sword (#71)"));
    }

    @Test
    void aLateLoadDuringABatchedScanIsRecheckedAndLinksToTheConfiguredCommand() {
        Config.mainCommandName = "market";
        Config.lowStockBundles = 0;
        registered.addAll(java.util.Collections.nCopies(101, shop(87, 1)));
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        tasks.remove().run(); // Snapshot of registered shops.
        tasks.remove().run(); // First batch, before the empty shop is registered.
        assertTrue(messages.isEmpty());
        loaded(shop(88, 0));
        runPending();
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().contains("#88"));
        verify(owner).sendMessage(argThat((Component message) -> message.children().stream()
                .anyMatch(child -> ClickEvent.runCommand("/market menu attention").equals(child.clickEvent()))));
    }

    @Test
    void quittingDuringABatchDiscardsTheOldSessionsFallback() {
        registered.addAll(java.util.Collections.nCopies(101, shop(89, 1)));
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        tasks.remove().run();
        tasks.remove().run();
        menus.onQuit(new PlayerQuitEvent(owner, Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        registered.clear();
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        runPending();
        assertTrue(messages.isEmpty());
        loaded(shop(90, 0));
        runPending();
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().contains("#90"));
    }

    @Test
    void lowStockIsNotCalledEmptyAndRepeatedLoadEventsDoNotSendMoreMessages() {
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        runPending();
        var low = shop(72, 1);
        loaded(low);
        menus.onShopsLoaded(new ShopsLoadedEvent(List.of(low, low)));
        runPending();
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().contains("Low stock (1 bundle left)"));
        assertFalse(messages.getFirst().contains("Out of stock"));
        menus.onQuit(new PlayerQuitEvent(owner, Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        loaded(shop(73, 0));
        runPending();
        assertEquals(1, messages.size());
    }

    @Test
    void aPartialBundleShowsTheActualItemsRemainingInsteadOfCallingTheChestEmpty() {
        var partial = shop(86, 7);
        when(partial.getProduct().getAmount()).thenReturn(8);
        stock.when(() -> ShopMenuStock.inspect(plugin, partial))
                .thenReturn(new ShopMenuStock(ShopMenuStock.State.OUT_OF_STOCK, 7, false, false));
        registered.add(partial);
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        runPending();
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().contains("7/8 items"));
        assertTrue(messages.getFirst().contains("#86"));
    }

    @Test
    void anEmptyShopWinsEvenWhenALowShopWasCheckedOnAPreviousTick() {
        var low = shop(82, 2);
        // Repeated entries, as in a double chest, also push the empty shop to a later batch.
        registered.addAll(java.util.Collections.nCopies(101, low));
        registered.add(shop(83, 0));
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        runPending();
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().contains("Out of stock"));
        assertTrue(messages.getFirst().contains("#83"));
        stock.verify(() -> ShopMenuStock.inspect(plugin, low), times(1));
    }

    @Test
    void lowFallbackUsesCurrentStockAndSkipsARefilledCandidate() {
        var refilled = shop(84, 2);
        stock.when(() -> ShopMenuStock.inspect(plugin, refilled)).thenReturn(
                new ShopMenuStock(ShopMenuStock.State.AVAILABLE, 2, false, false),
                new ShopMenuStock(ShopMenuStock.State.AVAILABLE, 12, false, false));
        registered.add(refilled);
        registered.add(shop(85, 1));
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        runPending();
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().contains("#85"));
        stock.verify(() -> ShopMenuStock.inspect(plugin, refilled), times(2));
    }

    @Test
    void aReplacedOrRefilledShopCannotConsumeTheReminder() {
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        runPending();
        Shop old = shop(74, 0);
        loaded(old);
        when(shops.getShop(old.getLocation())).thenReturn(null);
        Shop refilled = shop(75, 0);
        loaded(refilled);
        stock.when(() -> ShopMenuStock.inspect(plugin, refilled))
                .thenReturn(new ShopMenuStock(ShopMenuStock.State.AVAILABLE, 40, false, false));
        runPending();
        assertTrue(messages.isEmpty());
        loaded(shop(76, 0));
        runPending();
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().contains("#76"));
    }

    @Test
    void anUnrelatedOwnerCannotTriggerAScanOrReceiveAnotherOwnersReminder() {
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        runPending();
        Shop foreign = shop(77, 0);
        var other = mock(Player.class);
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        when(foreign.getVendor()).thenReturn(other);
        loaded(foreign);
        assertTrue(tasks.isEmpty());
        assertTrue(messages.isEmpty());
        verify(other, never()).sendMessage(any(Component.class));
    }

    @Test
    void quitAndReloadCancelPendingLoginChecksEvenWhileTheServerStillResolvesThePlayer() {
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        loaded(shop(78, 0));
        menus.onQuit(new PlayerQuitEvent(owner, Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        runPending();
        loaded(shop(79, 0));
        runPending();
        assertTrue(messages.isEmpty());

        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        menus.invalidate();
        runPending();
        loaded(shop(80, 0));
        runPending();
        assertTrue(messages.isEmpty());
    }

    @Test
    void disabledVendorMessagesApplyToBothLoginAndLateLoading() {
        Config.enableVendorMessages = false;
        menus.onJoin(new PlayerJoinEvent(owner, Component.empty()));
        loaded(shop(81, 0));
        runPending();
        assertTrue(messages.isEmpty());
        assertTrue(tasks.isEmpty());
    }
}
