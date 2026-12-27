package de.epiceric.shopchest.listeners;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.language.LanguageManager;
import de.epiceric.shopchest.language.MessageRegistry;
import de.epiceric.shopchest.language.MessageRegistryLoader;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.sql.Database;
import de.epiceric.shopchest.utils.ShopUtils;
import de.epiceric.shopchest.utils.Utils;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockMakers;

import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Exercises the real container-click path, stopping at the pre-reservation storage check. */
class AutoSellPurchaseTest {
    public record Decision(boolean allowed, boolean stateChanged, String actionCommand,
                           java.util.concurrent.CompletionStage<Void> readiness) { }

    public interface AutoSellApi extends Plugin {
        Decision preview(Player player);
        Decision prepare(Player player, com.onemb.cmiapi.lib.RewardDeliveryMode mode, String source);
    }

    @ParameterizedTest
    @CsvSource({"NORMAL,false", "NORMAL,true", "ADMIN,false", "ADMIN,true"})
    void enabledAutoSellBlocksBeforeAnyMoneyOrItemMovement(Shop.ShopType shopType, boolean stack) {
        try (var bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE));
             var utils = mockStatic(Utils.class, withSettings().mockMaker(MockMakers.INLINE))) {
            ShopChest plugin = mock(ShopChest.class, withSettings().mockMaker(MockMakers.INLINE));
            Server server = mock(Server.class);
            PluginManager plugins = mock(PluginManager.class);
            AutoSellApi autoSell = mock(AutoSellApi.class);
            when(autoSell.isEnabled()).thenReturn(true);
            when(autoSell.preview(any())).thenReturn(new Decision(false, false, "/autosell", null));
            when(plugins.getPlugin("1MB-CMIAPI-AutoSell")).thenReturn(autoSell);
            when(plugin.getServer()).thenReturn(server);
            when(server.getPluginManager()).thenReturn(plugins);
            when(plugin.getLogger()).thenReturn(Logger.getLogger("AutoSellPurchaseTest"));
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            Economy economy = mock(Economy.class);
            Database database = mock(Database.class);
            ShopUtils shops = mock(ShopUtils.class);
            when(plugin.getEconomy()).thenReturn(economy);
            when(plugin.getShopDatabase()).thenReturn(database);
            when(plugin.getShopUtils()).thenReturn(shops);
            LanguageManager language = mock(LanguageManager.class);
            when(plugin.getLanguageManager()).thenReturn(language);
            when(language.getMessageRegistry()).thenReturn(new MessageRegistry(
                    new MessageRegistryLoader(Map.of()).getMessages(), Object::toString));
            Player player = mock(Player.class);
            when(player.getUniqueId()).thenReturn(UUID.fromString("00000000-0000-0000-0000-000000000123"));
            when(player.hasPermission(anyString())).thenReturn(true);
            when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
            when(player.isSneaking()).thenReturn(stack);
            PlayerInventory inventory = mock(PlayerInventory.class);
            when(player.getInventory()).thenReturn(inventory);
            World world = mock(World.class);
            when(world.getName()).thenReturn("test");
            Location location = new Location(world, 0, 64, 0);
            Block block = mock(Block.class);
            when(block.getType()).thenReturn(Material.CHEST);
            when(block.getLocation()).thenReturn(location);
            Shop shop = mock(Shop.class);
            when(shops.getShop(location)).thenReturn(shop);
            when(shops.isShop(location)).thenReturn(true);
            when(shop.getLocation()).thenReturn(location);
            when(shop.hasId()).thenReturn(true);
            when(shop.getShopType()).thenReturn(shopType);
            OfflinePlayer vendor = mock(OfflinePlayer.class);
            when(vendor.getUniqueId()).thenReturn(UUID.fromString("00000000-0000-0000-0000-000000000456"));
            when(shop.getVendor()).thenReturn(vendor);
            when(shop.getBuyPrice()).thenReturn(10.0);
            Inventory stock = mock(Inventory.class);
            when(shop.getInventory()).thenReturn(stock);
            ShopProduct product = mock(ShopProduct.class);
            ItemStack item = new TestItemStack(1);
            when(shop.getProduct()).thenReturn(product);
            when(product.getItemStack()).thenReturn(item);
            when(product.getAmount()).thenReturn(1);
            utils.when(() -> Utils.getAmount(stock, item)).thenReturn(64);
            utils.when(() -> Utils.getFreeSpaceForItem(eq(inventory), any())).thenReturn(64);
            when(economy.getBalance(player, "test")).thenReturn(10000.0);
            when(economy.withdrawPlayer(eq(player), eq("test"), anyDouble()))
                    .thenThrow(new AssertionError("AutoSell-enabled purchase reached money withdrawal"));
            boolean confirmation = Config.confirmShopping;
            boolean inverted = Config.invertMouseButtons;
            int cooldown = Config.tradeInteractionCooldownMillis;
            ItemStack infoItem = Config.shopInfoItem;
            try {
                Config.confirmShopping = false;
                Config.invertMouseButtons = false;
                Config.tradeInteractionCooldownMillis = 0;
                Config.shopInfoItem = null;
                java.util.function.Supplier<PlayerInteractEvent> click = () -> new PlayerInteractEvent(
                        player, Action.RIGHT_CLICK_BLOCK, null, block, BlockFace.UP, EquipmentSlot.HAND);
                ShopInteractListener listener = new ShopInteractListener(plugin);
                PlayerInteractEvent offhand = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK,
                        null, block, BlockFace.UP, EquipmentSlot.OFF_HAND);
                listener.onPlayerInteract(offhand);
                assertEquals(org.bukkit.event.Event.Result.DENY, offhand.useInteractedBlock());
                verify(autoSell, never()).preview(player);
                verifyNoInteractions(economy, database);
                PlayerInteractEvent denied = click.get();
                denied.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
                listener.onPlayerInteract(denied);
                verify(autoSell, never()).preview(player);
                verifyNoInteractions(economy, database);

                var advertising = mock(de.epiceric.shopchest.advertising.AdvertisingFeature.class,
                        withSettings().mockMaker(MockMakers.INLINE));
                when(plugin.getAdvertisingFeature()).thenReturn(advertising);
                when(advertising.isPurchaseLocked(player.getUniqueId())).thenReturn(true);
                PlayerInteractEvent locked = click.get();
                listener.onPlayerInteract(locked);
                assertEquals(org.bukkit.event.Event.Result.DENY, locked.useInteractedBlock());
                verify(autoSell, never()).preview(player);
                verifyNoInteractions(economy, database);
                when(advertising.isPurchaseLocked(player.getUniqueId())).thenReturn(false);
                var event = click.get();
                listener.onPlayerInteract(event);
                assertEquals(org.bukkit.event.Event.Result.DENY, event.useInteractedBlock());
                assertEquals(org.bukkit.event.Event.Result.DENY, event.useItemInHand());
                verify(player).sendMessage(contains("/autosell toggle"));
                verifyNoInteractions(economy, database);
                verify(inventory, never()).setItem(anyInt(), any());
                verify(stock, never()).setItem(anyInt(), any());
                verify(autoSell, never()).prepare(any(), any(), anyString());

                // Start a confirmation while off, then turn AutoSell on before
                // the second click. A denied click must discard that proposal.
                Decision allowed = new Decision(true, false, "", null);
                when(autoSell.preview(player)).thenReturn(allowed);
                when(autoSell.prepare(eq(player), eq(com.onemb.cmiapi.lib.RewardDeliveryMode.MANUAL_CLAIM), anyString()))
                        .thenReturn(allowed);
                Config.confirmShopping = true;
                listener.onPlayerInteract(click.get());
                verify(economy, never()).withdrawPlayer(eq(player), anyString(), anyDouble());
                when(autoSell.preview(player)).thenReturn(new Decision(false, false, "/autosell", null));
                listener.onPlayerInteract(click.get());
                when(autoSell.preview(player)).thenReturn(allowed);
                listener.onPlayerInteract(click.get());
                verify(economy, never()).withdrawPlayer(eq(player), anyString(), anyDouble());
                verifyNoInteractions(database);
                listener.onPlayerInteract(click.get());
                verify(database).isInitialized();
                verify(economy, never()).withdrawPlayer(eq(player), anyString(), anyDouble());
                verify(autoSell, never()).prepare(any(), eq(com.onemb.cmiapi.lib.RewardDeliveryMode.AUTOMATIC_DELIVERY), anyString());
            } finally {
                Config.confirmShopping = confirmation;
                Config.invertMouseButtons = inverted;
                Config.tradeInteractionCooldownMillis = cooldown;
                Config.shopInfoItem = infoItem;
            }
        }
    }

    /** Minimal value semantics for the confirmation identity, without a CraftBukkit server. */
    private static final class TestItemStack extends ItemStack {
        private int amount;
        private TestItemStack(int amount) { this.amount = amount; }
        @Override public Material getType() { return Material.DIAMOND; }
        @Override public int getAmount() { return amount; }
        @Override public void setAmount(int amount) { this.amount = amount; }
        @Override public int getMaxStackSize() { return 64; }
        @Override public ItemStack clone() { return new TestItemStack(amount); }
        @Override public boolean equals(Object other) {
            return other instanceof ItemStack item && item.getType() == getType() && item.getAmount() == amount;
        }
        @Override public int hashCode() { return 31 * getType().hashCode() + amount; }
    }
}
