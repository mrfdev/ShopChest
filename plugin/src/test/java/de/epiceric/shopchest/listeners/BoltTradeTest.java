package de.epiceric.shopchest.listeners;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.language.LanguageManager;
import de.epiceric.shopchest.language.Message;
import de.epiceric.shopchest.language.MessageRegistry;
import de.epiceric.shopchest.language.MessageRegistryLoader;
import de.epiceric.shopchest.language.ShopMessages;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.utils.ShopUtils;
import de.epiceric.shopchest.utils.TradeConfirmationGuard;
import de.epiceric.shopchest.utils.Utils;
import io.papermc.paper.plugin.configuration.PluginMeta;
import net.kyori.adventure.text.Component;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.codemc.worldguardwrapper.WorldGuardWrapper;
import org.codemc.worldguardwrapper.flag.IWrappedFlag;
import org.codemc.worldguardwrapper.flag.WrappedState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.popcraft.bolt.Bolt;
import org.popcraft.bolt.BoltAPI;
import org.popcraft.bolt.BoltPlugin;
import org.popcraft.bolt.data.MemoryStore;
import org.popcraft.bolt.data.SimpleProtectionCache;
import org.popcraft.bolt.listeners.BlockListener;
import org.popcraft.bolt.protection.BlockProtection;
import org.popcraft.bolt.util.BoltComponents;
import org.popcraft.bolt.util.Protections;
import org.popcraft.bolt.util.SchedulerUtil;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Run the real Bolt and ShopChest event handlers in Paper priority order. */
class BoltTradeTest {
    private final UUID vendor = new UUID(0, 451);
    private final UUID customer = new UUID(0, 452);
    private final Bolt core = new Bolt(new SimpleProtectionCache(new MemoryStore()));
    private final MessageRegistry messages = new MessageRegistry(
            new MessageRegistryLoader(Map.of()).getMessages(), Object::toString);
    private final boolean confirm = Config.confirmShopping;
    private final boolean inverted = Config.invertMouseButtons;
    private final ItemStack info = Config.shopInfoItem;
    private final java.util.Deque<MockedStatic<?>> statics = new java.util.ArrayDeque<>();
    private boolean locked;
    private Block block;
    private Player player;
    private Shop shop;
    private BoltPlugin bolt;
    private BlockProtection lock;
    private BlockListener locks;
    private ShopInteractListener trades;
    private Economy economy;
    private ShopUtils shopIndex;
    private ShopChest shopsPlugin;

    private <T> MockedStatic<T> stub(Class<T> type) {
        var stub = mockStatic(type, withSettings().mockMaker(MockMakers.INLINE));
        statics.push(stub);
        return stub;
    }

    @BeforeEach void setup() {
        var bukkit = stub(Bukkit.class);
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
        stub(SchedulerUtil.class);
        var names = stub(Protections.class);
        statics.push(mockStatic(BoltComponents.class, withSettings().mockMaker(MockMakers.INLINE)
                .defaultAnswer(call -> {
                    if (call.getMethod().getName().equals("sendMessage") && "locked".equals(call.getArgument(1)))
                        locked = true;
                    return RETURNS_DEFAULTS.answer(call);
                })));
        Config.confirmShopping = true;
        Config.invertMouseButtons = false;
        Config.shopInfoItem = null;
        Server server = mock(Server.class);
        PluginManager plugins = mock(PluginManager.class);
        ServicesManager services = mock(ServicesManager.class);
        when(server.getPluginManager()).thenReturn(plugins);
        when(server.getServicesManager()).thenReturn(services);
        bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
        bukkit.when(Bukkit::getServicesManager).thenReturn(services);
        ShopChest plugin = mock(ShopChest.class, withSettings().mockMaker(MockMakers.INLINE));
        shopsPlugin = plugin;
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("BoltTradeTest"));
        ShopUtils shops = mock(ShopUtils.class);
        shopIndex = shops;
        when(plugin.getShopUtils()).thenReturn(shops);
        LanguageManager language = mock(LanguageManager.class);
        when(plugin.getLanguageManager()).thenReturn(language);
        when(language.getMessageRegistry()).thenReturn(messages);
        economy = mock(Economy.class);
        when(plugin.getEconomy()).thenReturn(economy);
        World world = mock(World.class);
        when(world.getName()).thenReturn("test");
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        block = mock(Block.class);
        Location location = new Location(world, 0, 64, 0);
        when(block.getWorld()).thenReturn(world);
        when(block.getY()).thenReturn(64);
        when(block.getType()).thenReturn(Material.CHEST);
        when(block.getLocation()).thenReturn(location);
        when(world.getBlockAt(0, 64, 0)).thenReturn(block);
        when(world.getBlockAt(location)).thenReturn(block);
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(customer);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.isOnline()).thenReturn(true);
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(location);
        when(player.hasPermission("shopchest.buy")).thenReturn(true);
        when(player.hasPermission("shopchest.sell")).thenReturn(true);
        OfflinePlayer owner = mock(OfflinePlayer.class);
        when(owner.getUniqueId()).thenReturn(vendor);
        shop = mock(Shop.class);
        when(shops.getShop(location)).thenReturn(shop);
        when(shops.isShop(location)).thenReturn(true);
        when(shop.getLocation()).thenReturn(location);
        when(shop.getContainerLocations()).thenReturn(Set.of(location));
        when(shop.hasId()).thenReturn(true);
        when(shop.getID()).thenReturn(25);
        when(shop.getShopType()).thenReturn(Shop.ShopType.NORMAL);
        when(shop.getVendor()).thenReturn(owner);
        when(shop.getBuyPrice()).thenReturn(2.0);
        when(shop.getSellPrice()).thenReturn(1.0);
        ShopProduct product = mock(ShopProduct.class);
        ItemStack item = mock(ItemStack.class, withSettings().mockMaker(MockMakers.INLINE));
        when(item.clone()).thenReturn(item);
        when(product.getItemStack()).thenReturn(item);
        when(product.getAmount()).thenReturn(1);
        when(product.getLocalizedName()).thenReturn("Stone");
        when(shop.getProduct()).thenReturn(product);
        Inventory stock = mock(Inventory.class);
        PlayerInventory bag = mock(PlayerInventory.class);
        when(shop.getInventory()).thenReturn(stock);
        when(player.getInventory()).thenReturn(bag);
        var utils = stub(Utils.class);
        utils.when(() -> Utils.acceptsProduct(stock, item)).thenReturn(true);
        utils.when(() -> Utils.getAmount(any(Inventory.class), eq(item))).thenReturn(8);
        utils.when(() -> Utils.getFreeSpaceForItem(any(Inventory.class), any())).thenReturn(8);
        when(economy.getBalance(player, "test")).thenReturn(20.0);
        when(economy.getBalance(owner, "test")).thenReturn(20.0);

        bolt = mock(BoltPlugin.class, withSettings().mockMaker(MockMakers.INLINE));
        PluginMeta meta = mock(PluginMeta.class);
        when(meta.getVersion()).thenReturn("1.2.37");
        when(bolt.getPluginMeta()).thenReturn(meta);
        when(bolt.getName()).thenReturn("Bolt");
        when(bolt.isEnabled()).thenReturn(true);
        when(plugins.isPluginEnabled("Bolt")).thenReturn(true);
        when(plugins.getPlugin("Bolt")).thenReturn(bolt);
        when(services.load(BoltAPI.class)).thenReturn(bolt);
        when(bolt.getBolt()).thenReturn(core);
        when(bolt.player(player)).thenReturn(core.getBoltPlayer(customer));
        when(bolt.isProtectable(block)).thenReturn(true);
        lock = new BlockProtection(new UUID(0, 453), vendor, "private", 0, 0, Map.of(), "test", 0, 64, 0, "CHEST");
        when(bolt.loadProtection(block)).thenReturn(lock);
        when(bolt.findProtection(block)).thenReturn(lock);
        names.when(() -> Protections.displayType(lock, player)).thenReturn(Component.text("Chest"));
        names.when(() -> Protections.displayType(block, player)).thenReturn(Component.text("Chest"));
        locks = new BlockListener(bolt);
        trades = new ShopInteractListener(plugin);
    }

    @AfterEach void restore() {
        while (!statics.isEmpty()) statics.pop().close();
        Config.confirmShopping = confirm;
        Config.invertMouseButtons = inverted;
        Config.shopInfoItem = info;
    }

    private void click(PlayerInteractEvent event) throws Exception {
        for (EventPriority priority : EventPriority.values()) {
            if (priority == EventPriority.NORMAL) locks.onPlayerInteract(event);
            for (var method : ShopInteractListener.class.getMethods()) {
                var handler = method.getAnnotation(EventHandler.class);
                if (handler != null && handler.priority() == priority && method.getParameterCount() == 1
                        && method.getParameterTypes()[0] == PlayerInteractEvent.class
                        && !(handler.ignoreCancelled() && event.useInteractedBlock() == Event.Result.DENY))
                    method.invoke(trades, event);
            }
        }
        assertEquals(Event.Result.DENY, event.useInteractedBlock());
        assertEquals(Event.Result.DENY, event.useItemInHand());
        verify(player, never()).openInventory(any(Inventory.class));
        assertFalse(trades.hasPendingTrade(customer));
    }

    private String expectedQuote(boolean buying) {
        var direction = buying ? TradeConfirmationGuard.Direction.BUY : TradeConfirmationGuard.Direction.SELL;
        var proposal = new TradeConfirmationGuard.Proposal<>(shop, direction, false, 1, buying ? 2.0 : 1.0, "stone");
        return ShopMessages.confirmation(messages, proposal, false, "Stone");
    }

    @ParameterizedTest
    @EnumSource(value = Action.class, names = {"LEFT_CLICK_BLOCK", "RIGHT_CLICK_BLOCK"})
    void customerGetsTradeConfirmationWithoutOpeningTheLockedChest(Action action) throws Exception {
        click(new PlayerInteractEvent(player, action, null, block, BlockFace.UP, EquipmentSlot.HAND));
        verify(player).sendMessage(expectedQuote(action == Action.RIGHT_CLICK_BLOCK));
        assertFalse(locked, "Bolt should not send the misleading locked message on a trade");
        verify(bolt, never()).saveProtection(any());
        verify(bolt, never()).removeProtection(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 8, 9})
    void aFailedStackRequestOnlyWarnsTheOwnerBelowOneRegularBundle(int bundle) throws Exception {
        boolean automatic = Config.autoCalculateItemAmount;
        boolean notices = Config.enableVendorMessages;
        try {
            Config.autoCalculateItemAmount = false;
            Config.enableVendorMessages = true;
            Player owner = mock(Player.class);
            when(shop.getVendor().getPlayer()).thenReturn(owner);
            when(shop.getProduct().getItemStack().getMaxStackSize()).thenReturn(64);
            when(shop.getProduct().getAmount()).thenReturn(bundle);
            when(player.isSneaking()).thenReturn(true);

            click(right()); // The shop contains eight matching items.

            verify(player).sendMessage(contains("Only"));
            if (bundle > 8) verify(owner).sendMessage(contains("out of stock"));
            else verify(owner, never()).sendMessage(anyString());
            verifyNoInteractions(economy);
        } finally {
            Config.autoCalculateItemAmount = automatic;
            Config.enableVendorMessages = notices;
        }
    }

    @Test void existingChestAccessStillUsesOrdinaryTradeChecks() throws Exception {
        when(bolt.canAccess(lock, player, "interact")).thenReturn(true);
        click(right());
        verify(player).sendMessage(expectedQuote(true));
    }

    private PlayerInteractEvent right() {
        return new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, null, block, BlockFace.UP, EquipmentSlot.HAND);
    }

    @Test void preDeniedClickRemainsSilentEvenWhenBoltAlsoDeniesIt() throws Exception {
        var event = right();
        event.setUseInteractedBlock(Event.Result.DENY);
        click(event);
        assertTrue(locked);
        verify(player, never()).sendMessage(anyString());
        verifyNoInteractions(economy);
    }

    @Test void differentLockOwnerIsNeverTreatedAsVendorConsent() throws Exception {
        lock.setOwner(new UUID(0, 999));
        click(right());
        assertTrue(locked);
        verifyNoInteractions(economy);
    }

    @Test void heldBoltActionDoesNotTurnIntoATrade() throws Exception {
        core.getBoltPlayer(customer).setAction(new org.popcraft.bolt.util.Action(
                org.popcraft.bolt.util.Action.Type.INFO, "bolt.command.info"));
        click(right());
        verifyNoInteractions(economy);
    }

    @Test void offHandNeverConfirmsOrStartsATrade() throws Exception {
        click(new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, null, block, BlockFace.UP, EquipmentSlot.OFF_HAND));
        verifyNoInteractions(economy);
    }

    @Test void unverifiedBoltVersionFailsClosed() throws Exception {
        when(bolt.getPluginMeta().getVersion()).thenReturn("untested");
        trades = new ShopInteractListener(shopsPlugin);
        click(right());
        assertTrue(locked);
        verifyNoInteractions(economy);
    }

    @ParameterizedTest
    @EnumSource(value = Action.class, names = {"LEFT_CLICK_BLOCK", "RIGHT_CLICK_BLOCK"})
    @SuppressWarnings("unchecked")
    void boltNeverOverridesAnEnabledWorldGuardShopVeto(Action action) throws Exception {
        boolean enabled = Config.enableWorldGuardIntegration;
        try {
            Config.enableWorldGuardIntegration = true;
            when(shopsPlugin.hasWorldGuard()).thenReturn(true);
            var wrapper = mock(WorldGuardWrapper.class);
            IWrappedFlag<WrappedState> useShop = mock(IWrappedFlag.class);
            stub(WorldGuardWrapper.class).when(WorldGuardWrapper::getInstance).thenReturn(wrapper);
            when(wrapper.getFlag("use-shop", WrappedState.class)).thenReturn(Optional.of(useShop));
            var location = block.getLocation();
            when(wrapper.queryFlag(player, location, useShop)).thenReturn(Optional.of(WrappedState.DENY));
            click(new PlayerInteractEvent(player, action, null, block, BlockFace.UP, EquipmentSlot.HAND));
            verify(wrapper).queryFlag(player, location, useShop);
            verify(player).sendMessage(messages.getMessage(action == Action.RIGHT_CLICK_BLOCK
                    ? Message.NO_PERMISSION_BUY_HERE : Message.NO_PERMISSION_SELL_HERE));
            verifyNoInteractions(economy);
            verify(bolt, never()).removeProtection(any());
            verify(bolt, never()).saveProtection(any());
        } finally {
            Config.enableWorldGuardIntegration = enabled;
        }
    }

    @Test void tradePermissionStillRequired() throws Exception {
        when(player.hasPermission("shopchest.buy")).thenReturn(false);
        click(right());
        verify(player).sendMessage(messages.getMessage(Message.NO_PERMISSION_BUY));
        verifyNoInteractions(economy);
    }

    @Test void aMissingLockDuringDispatchCannotTurnIntoAnOrdinaryClickOrSwallowTheNextCommand() {
        var event = right();
        trades.beforeBolt(event);
        assertTrue(core.getBoltPlayer(customer).hasInteracted());
        when(bolt.findProtection(block)).thenReturn(null);
        when(bolt.loadProtection(block)).thenReturn(null);
        locks.onPlayerInteract(event);
        trades.afterBolt(event);
        trades.onPlayerInteract(event);
        assertFalse(core.getBoltPlayer(customer).hasInteracted());
        assertBlocked(event);
    }

    @ParameterizedTest
    @EnumSource(value = EventPriority.class, names = {"NORMAL", "HIGH"})
    void restoredBlockUseNeverFallsThroughToAnUncheckedTrade(EventPriority whenChanged) {
        var event = right();
        trades.beforeBolt(event);
        locks.onPlayerInteract(event);
        if (whenChanged == EventPriority.NORMAL) event.setUseInteractedBlock(Event.Result.ALLOW);
        trades.afterBolt(event);
        if (whenChanged == EventPriority.HIGH) event.setUseInteractedBlock(Event.Result.ALLOW);
        trades.onPlayerInteract(event);
        assertBlocked(event);
    }

    @Test void restoredHandUseIsDeniedAsWell() {
        var event = right();
        trades.beforeBolt(event);
        locks.onPlayerInteract(event);
        event.setUseItemInHand(Event.Result.DEFAULT);
        trades.afterBolt(event);
        trades.onPlayerInteract(event);
        assertBlocked(event);
    }

    private void assertBlocked(PlayerInteractEvent event) {
        assertEquals(Event.Result.DENY, event.useInteractedBlock());
        assertEquals(Event.Result.DENY, event.useItemInHand());
        verify(player, never()).sendMessage(anyString());
        verify(player, never()).openInventory(any(Inventory.class));
        verifyNoInteractions(economy);
    }

    private BlockProtection secondHalf(UUID owner) {
        World world = block.getWorld();
        Block other = mock(Block.class);
        Location position = new Location(world, 1, 64, 0);
        when(world.getBlockAt(position)).thenReturn(other);
        when(world.getBlockAt(1, 64, 0)).thenReturn(other);
        when(other.getWorld()).thenReturn(world);
        when(other.getType()).thenReturn(Material.CHEST);
        when(other.getX()).thenReturn(1);
        when(other.getY()).thenReturn(64);
        when(other.getLocation()).thenReturn(position);
        when(shopIndex.getShop(position)).thenReturn(shop);
        var pair = Set.of(block.getLocation(), position);
        when(shop.getContainerLocations()).thenReturn(pair);
        var otherLock = new BlockProtection(new UUID(0, 454), owner, "private", 0, 0, Map.of(), "test", 1, 64, 0, "CHEST");
        when(bolt.loadProtection(other)).thenReturn(otherLock);
        return otherLock;
    }

    @Test void oneVendorLockOnTheOtherRegisteredHalfIsSufficient() throws Exception {
        var other = secondHalf(vendor);
        when(bolt.loadProtection(block)).thenReturn(null);
        when(bolt.findProtection(block)).thenReturn(other);
        click(right());
        verify(player).sendMessage(expectedQuote(true));
        assertFalse(locked);
    }

    @Test void doubleChestWithTwoOwnersCannotTrade() throws Exception {
        secondHalf(new UUID(0, 765));
        var event = right();
        click(event);
        assertBlocked(event);
        assertTrue(locked);
    }

    @Test void replacementOnTheOtherHalfFailsClosed() {
        secondHalf(vendor);
        var event = right();
        trades.beforeBolt(event);
        locks.onPlayerInteract(event);
        trades.afterBolt(event);
        var other = new Location(block.getWorld(), 1, 64, 0).getBlock();
        when(bolt.loadProtection(other)).thenReturn(new BlockProtection(
                new UUID(0, 455), vendor, "private", 0, 0, Map.of(), "test", 1, 64, 0, "CHEST"));
        trades.onPlayerInteract(event);
        assertBlocked(event);
    }
}
