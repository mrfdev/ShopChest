package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.utils.ShopUtils;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockMakers;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LowStockRemindersTest {
    @Test
    void sendsOnceOnTheVerifiedTickInsteadOfUsingACountFromAnEarlierTick() {
        boolean enabled = Config.lowStockReminders;
        boolean messages = Config.enableVendorMessages;
        try (var bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE));
             var stock = mockStatic(ShopMenuStock.class, withSettings().mockMaker(MockMakers.INLINE))) {
            Config.lowStockReminders = Config.enableVendorMessages = true;
            var plugin = mock(ShopChest.class, withSettings().mockMaker(MockMakers.INLINE));
            var server = mock(Server.class);
            var scheduler = mock(BukkitScheduler.class);
            when(plugin.getServer()).thenReturn(server);
            when(server.getScheduler()).thenReturn(scheduler);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            var delayed = ArgumentCaptor.forClass(Runnable.class);
            var tick = ArgumentCaptor.forClass(Runnable.class);
            var task = mock(BukkitTask.class);
            when(scheduler.runTaskLater(eq(plugin), delayed.capture(), eq(100L))).thenReturn(task);
            when(scheduler.runTaskTimer(eq(plugin), tick.capture(), eq(1L), eq(1L))).thenReturn(task);
            var owner = mock(Player.class);
            UUID id = UUID.randomUUID();
            when(server.getPlayer(id)).thenReturn(owner);
            when(owner.getUniqueId()).thenReturn(id);
            when(owner.isOnline()).thenReturn(true);
            var shops = mock(ShopUtils.class);
            var shop = mock(Shop.class);
            var location = new Location(null, 0, 0, 0);
            when(plugin.getShopUtils()).thenReturn(shops);
            when(shops.getShops()).thenReturn(java.util.Collections.nCopies(250, shop));
            when(shops.getShop(location)).thenReturn(shop);
            when(shop.getLocation()).thenReturn(location);
            when(shop.getVendor()).thenReturn(owner);
            when(shop.getShopType()).thenReturn(Shop.ShopType.NORMAL);
            when(shop.hasId()).thenReturn(true);
            when(shop.getID()).thenReturn(1);
            when(shop.getBuyPrice()).thenReturn(2.0);
            var product = mock(ShopProduct.class);
            when(shop.getProduct()).thenReturn(product);
            when(product.getAmount()).thenReturn(1);
            var unchecked = new ShopMenuStock(ShopMenuStock.State.UNCHECKED, 0, false, false);
            var low = new ShopMenuStock(ShopMenuStock.State.OUT_OF_STOCK, 0, false, false);
            stock.when(() -> ShopMenuStock.inspect(plugin, shop)).thenReturn(unchecked, low, unchecked);
            var reminders = new LowStockReminders(plugin);
            reminders.request(id);
            delayed.getValue().run();
            tick.getValue().run();
            verify(owner, never()).sendMessage(any(Component.class));
            reminders.invalidate();
            reminders.request(id);
            delayed.getValue().run();
            tick.getValue().run();
            verify(owner).sendMessage(any(Component.class));
            reminders.request(id);
            assertEquals(2, delayed.getAllValues().size());
            reminders.invalidate();
        } finally {
            Config.lowStockReminders = enabled;
            Config.enableVendorMessages = messages;
        }
    }

    @Test
    void burstsMergeAndOnlyDeliveredNoticesConsumeTheOwnersCooldown() {
        var queue = new LowStockReminders.Queue();
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        assertTrue(queue.add(owner, 1));
        assertFalse(queue.add(owner, 2));
        assertTrue(queue.add(other, 3));
        assertEquals(java.util.Set.of(owner, other), queue.drain());
        queue.sent(owner, 1000, 60);
        assertFalse(queue.add(owner, 1001));
        assertTrue(queue.add(other, 1001));
        assertTrue(queue.add(owner, 1000 + 60 * 60_000L));
        assertEquals(2, queue.drain().size());
    }
}
