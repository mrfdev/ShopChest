package de.epiceric.shopchest.listeners;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.config.Placeholder;
import de.epiceric.shopchest.event.*;
import de.epiceric.shopchest.external.AutoSellPurchaseGuard;
import de.epiceric.shopchest.external.PlotSquaredOldShopFlag;
import de.epiceric.shopchest.external.PlotSquaredShopFlag;
import de.epiceric.shopchest.language.Message;
import de.epiceric.shopchest.language.MessageRegistry;
import de.epiceric.shopchest.language.Replacement;
import de.epiceric.shopchest.language.ShopMessages;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopContainer;
import de.epiceric.shopchest.shop.Shop.ShopType;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.sql.Database;
import de.epiceric.shopchest.utils.*;
import de.epiceric.shopchest.utils.ClickType.CreateClickType;
import de.epiceric.shopchest.utils.ClickType.EditClickType;
import fr.xephi.authme.api.v3.AuthMeApi;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import de.epiceric.shopchest.event.ShopBuySellEvent.Type;
import de.epiceric.shopchest.shop.ShopTerms;
import de.epiceric.shopchest.sql.TradeReceipt;
import de.epiceric.shopchest.trade.InventoryTransfer;
import de.epiceric.shopchest.trade.TradeSettlement;
import static de.epiceric.shopchest.trade.TradeSettlement.Status.*;
import org.codemc.worldguardwrapper.WorldGuardWrapper;
import org.codemc.worldguardwrapper.flag.IWrappedFlag;
import org.codemc.worldguardwrapper.flag.WrappedState;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.*;

public class ShopInteractListener implements Listener {

    private final ShopChest plugin;
    private final Economy econ;
    private final Database database;
    private final ShopUtils shopUtils;
    private final BoltTradeBridge bolt;
    private final AutoSellPurchaseGuard autoSellPurchaseGuard;
    private final ShopFees fees;
    private final Map<UUID, Trade> pendingTrades = new HashMap<>();
    private final Set<Integer> pendingShops = new HashSet<>();
    private final ShopInteractionCooldown tradeInteractionCooldown = new ShopInteractionCooldown();
    private final TradeConfirmationGuard<Shop, ItemStack> tradeConfirmations =
            new TradeConfirmationGuard<>();

    public ShopInteractListener(ShopChest plugin) {
        this.plugin = plugin;
        this.econ = plugin.getEconomy();
        this.database = plugin.getShopDatabase();
        this.shopUtils = plugin.getShopUtils();
        var plugins = Bukkit.getPluginManager();
        this.bolt = plugins != null && plugins.isPluginEnabled("Bolt") ? BoltTradeBridge.connect(plugin) : null;
        this.autoSellPurchaseGuard = new AutoSellPurchaseGuard(plugin);
        this.fees = new ShopFees(plugin);
    }

    private boolean stockLocked(Shop shop) {
        return !shop.hasId() || shopUtils.isRemoving(shop) || pendingShops.contains(shop.getID())
                || database.isShopHeld(shop.getID());
    }

    private boolean unauthorized(Player player) {
        return Config.enableAuthMeIntegration && plugin.hasAuthMe() && !AuthMeApi.getInstance().isAuthenticated(player);
    }

    // A view can outlive a permission grant, or be open before the container becomes a shop.
    private boolean stockDenied(Shop shop, HumanEntity viewer) {
        return !(viewer instanceof Player player) || stockLocked(shop) || unauthorized(player)
                || (!shop.getVendor().getUniqueId().equals(player.getUniqueId())
                    && !player.hasPermission(Permissions.OPEN_OTHER));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void guardOpen(InventoryOpenEvent event) {
        Shop shop = shopUtils.getShopByInventory(event.getInventory());
        if (shop != null && stockDenied(shop, event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void guardStock(InventoryClickEvent event) {
        Shop shop = shopUtils.getShopByInventory(event.getView().getTopInventory());
        if (shop != null && stockDenied(shop, event.getWhoClicked())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void guardStock(InventoryDragEvent event) {
        Shop shop = shopUtils.getShopByInventory(event.getView().getTopInventory());
        if (shop != null && stockDenied(shop, event.getWhoClicked())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent e) {
        scheduleShopInventoryRefresh(e.getView().getTopInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent e) {
        scheduleShopInventoryRefresh(e.getView().getTopInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent e) {
        scheduleShopInventoryRefresh(e.getView().getTopInventory());
    }

    private void scheduleShopInventoryRefresh(Inventory inventory) {
        if (!plugin.getHologramFormat().isDynamic()) return;

        final Shop shop = shopUtils.getShopByInventory(inventory);
        if (shop == null) return;

        Bukkit.getScheduler().runTask(plugin, shop::updateHologramText);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteractCreate(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();

        final MessageRegistry messageRegistry = plugin.getLanguageManager().getMessageRegistry();

        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND)
            return;

        if (!(ClickType.getPlayerClickType(p) instanceof CreateClickType))
            return;

        ShopContainer container = ShopContainer.resolve(plugin, b);
        if (container == null)
            return;

        if (ClickType.getPlayerClickType(p).getClickType() != ClickType.EnumClickType.CREATE)
            return;

        if (Config.enableAuthMeIntegration && plugin.hasAuthMe() && !AuthMeApi.getInstance().isAuthenticated(p))
            return;

        if (e.useInteractedBlock() == Event.Result.DENY && !p.hasPermission(Permissions.CREATE_PROTECTED)) {
            p.sendMessage(messageRegistry.getMessage(Message.NO_PERMISSION_CREATE_PROTECTED));
            plugin.debug(p.getName() + " is not allowed to create a shop on the selected chest");
        } else if (container.getLocations().stream().anyMatch(shopUtils::isShop)) {
            p.sendMessage(messageRegistry.getMessage(Message.CHEST_ALREADY_SHOP));
            plugin.debug("Chest is already a shop");
        } else if (!container.hasDisplaySpace()) {
            p.sendMessage(messageRegistry.getMessage(Message.CHEST_BLOCKED));
            plugin.debug("Chest is blocked");
        } else {
            CreateClickType clickType = (CreateClickType) ClickType.getPlayerClickType(p);
            ShopProduct product = clickType.getProduct();
            double buyPrice = clickType.getBuyPrice();
            double sellPrice = clickType.getSellPrice();
            ShopType shopType = clickType.getShopType();
    
            if (clickType.feeUnchanged()) {
                create(p, b.getLocation(), product, buyPrice, sellPrice, shopType);
            } else {
                p.sendMessage("The creation fee changed. Start again to review the new fee. Nothing was charged.");
            }
        }

        e.setCancelled(true);
        ClickType.removePlayerClickType(p);
    }

    private boolean confirmTrade(
            Player player,
            Shop shop,
            TradeConfirmationGuard.Direction direction,
            boolean stack,
            int amount,
            double price
    ) {
        final UUID playerId = player.getUniqueId();
        if (!Config.confirmShopping) {
            tradeConfirmations.clear(playerId);
            return true;
        }

        final ItemStack productIdentity = shop.getProduct().getItemStack().clone();
        productIdentity.setAmount(1);

        final TradeConfirmationGuard.Proposal<Shop, ItemStack> proposal =
                new TradeConfirmationGuard.Proposal<>(
                        shop,
                        direction,
                        stack,
                        amount,
                        price,
                        productIdentity);

        if (tradeConfirmations.confirmOrRemember(playerId, proposal)) {
            return true;
        }

        plugin.debug("Needs confirmation");
        try {
            player.sendMessage(ShopMessages.confirmation(plugin.getLanguageManager().getMessageRegistry(),
                    proposal, Config.invertMouseButtons, shop.getProduct().getLocalizedName()));
        } catch (RuntimeException | LinkageError failure) {
            // A failed quote must never turn the next click into an unseen confirmation.
            tradeConfirmations.clear(playerId);
            throw failure;
        }
        return false;
    }

    private void handleInteractEvent(PlayerInteractEvent e, BoltTradeBridge.Ticket ticket) {
        final MessageRegistry messageRegistry = plugin.getLanguageManager().getMessageRegistry();

        Block b = e.getClickedBlock();
        Player p = e.getPlayer();
        boolean inverted = Config.invertMouseButtons;

        if (e.getHand() != EquipmentSlot.HAND)
            return;

        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.LEFT_CLICK_BLOCK)
            return;
        
        if (b == null || !ShopContainer.isSupported(b.getType()))
            return;
        
        ClickType clickType = ClickType.getPlayerClickType(p);
        if (clickType != null) {
            if (ticket != null) return;
            if (e.getAction() != Action.RIGHT_CLICK_BLOCK)
                return;

            Shop shop = shopUtils.getShop(b.getLocation());
            switch (clickType.getClickType()) {
                case CREATE:
                case SELECT_ITEM:
                    break;
                default: 
                    if (shop == null) {
                        p.sendMessage(messageRegistry.getMessage(Message.CHEST_NO_SHOP));
                        plugin.debug("Chest is not a shop");
                        return;
                    }
            }

            switch (clickType.getClickType()) {
                case INFO:
                    plugin.getShopCommand().inspectShop(p, shop);
                    break;
                case EDIT:
                    plugin.getShopCommand().editShopAfterSelected(
                            p, shop, (EditClickType) clickType);
                    break;
                case REMOVE:
                    remove(p, shop);
                    break;
                case OPEN:
                    open(p, shop, true);
                    break;
                default: return;
            }

            e.setCancelled(true);
            ClickType.removePlayerClickType(p);
        } else {
            Shop shop = shopUtils.getShop(b.getLocation());

            if (shop == null || (ticket != null && ticket.shop() != shop))
                return;

            if (advertisingLocked(p.getUniqueId())) {
                tradeConfirmations.clear(p.getUniqueId());
                e.setCancelled(true);
                return;
            }

            if (e.getAction() == Action.LEFT_CLICK_BLOCK && p.isSneaking() && Utils.hasAxeInHand(p)) {
                return;
            }

            ItemStack infoItem = Config.shopInfoItem;
            if (infoItem != null) {
                if (e.getAction() == Action.RIGHT_CLICK_BLOCK || e.getAction() == Action.LEFT_CLICK_BLOCK) {
                    ItemStack item = Utils.getItemInMainHand(p);

                    if (!ItemUtils.isSameTypeAndDamage(infoItem, item)) {
                        item = Utils.getItemInOffHand(p);

                        if (ItemUtils.isSameTypeAndDamage(infoItem, item)) {
                            if (ticket != null) return;
                            e.setCancelled(true);
                            plugin.getShopCommand().inspectShop(p, shop);
                            return;
                        }
                    } else {
                        if (ticket != null) return;
                        e.setCancelled(true);
                        plugin.getShopCommand().inspectShop(p, shop);
                        return;
                    }
                }
            }

            if (e.getAction() == Action.RIGHT_CLICK_BLOCK && p.getUniqueId().equals(shop.getVendor().getUniqueId()) && shop.getShopType() != ShopType.ADMIN) {
                return;
            }

            if ((shop.getShopType() == ShopType.ADMIN || !p.getUniqueId().equals(shop.getVendor().getUniqueId()))
                    && !tradeInteractionCooldown.tryAcquire(
                            p.getUniqueId(), Config.tradeInteractionCooldownMillis)) {
                e.setCancelled(true);
                return;
            }

            if (p.getGameMode() == GameMode.CREATIVE) {
                e.setCancelled(true);
                p.sendMessage(messageRegistry.getMessage(Message.USE_IN_CREATIVE));
                TradeFeedback.failure(p, shop);
                return;
            }

            e.setCancelled(true);
            if (shop.getShopType() == ShopType.NORMAL && shop.getVendor().getUniqueId().equals(p.getUniqueId())) return;
            boolean buying = (e.getAction() == Action.RIGHT_CLICK_BLOCK) != inverted;
            boolean stack = p.isSneaking() && (buying || !Utils.hasAxeInHand(p));
            try {
                requestTrade(p, shop, b, buying, stack, ticket);
            } catch (RuntimeException | LinkageError error) {
                plugin.debug(error);
                error(p, "Trade could not be prepared");
            }
        }
    }

    private boolean allowedAt(Player p, Shop shop, Block b) {
        boolean externalPluginsAllowed = true;

        if (plugin.hasPlotSquared() && Config.enablePlotsquaredIntegration) {
            try {
                Class.forName("com.plotsquared.core.PlotSquared");
                com.plotsquared.core.location.Location plotLocation =
                        com.plotsquared.core.location.Location.at(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
                com.plotsquared.core.plot.Plot plot = plotLocation.getOwnedPlot();
                externalPluginsAllowed = PlotSquaredShopFlag.isFlagAllowedOnPlot(plot, PlotSquaredShopFlag.USE_SHOP, p);
            } catch (ClassNotFoundException ex) {
                com.github.intellectualsites.plotsquared.plot.object.Location plotLocation =
                        new com.github.intellectualsites.plotsquared.plot.object.Location(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
                com.github.intellectualsites.plotsquared.plot.object.Plot plot = plotLocation.getOwnedPlot();
                externalPluginsAllowed = PlotSquaredOldShopFlag.isFlagAllowedOnPlot(plot, PlotSquaredOldShopFlag.USE_SHOP, p);
            }
        }

        if (externalPluginsAllowed && plugin.hasWorldGuard() && Config.enableWorldGuardIntegration) {
            String flagName = (shop.getShopType() == ShopType.ADMIN ? "use-admin-shop" : "use-shop");
            WorldGuardWrapper wgWrapper = WorldGuardWrapper.getInstance();
            Optional<IWrappedFlag<WrappedState>> flag = wgWrapper.getFlag(flagName, WrappedState.class);
            if (!flag.isPresent()) plugin.debug("WorldGuard flag '" + flagName + "' is not present!");
            WrappedState state = flag.map(f -> wgWrapper.queryFlag(p, b.getLocation(), f).orElse(WrappedState.DENY)).orElse(WrappedState.DENY);
            externalPluginsAllowed = state == WrappedState.ALLOW;
        }
        return externalPluginsAllowed || p.hasPermission(Permissions.BYPASS_EXTERNAL_PLUGIN);
    }

    private boolean advertisingLocked(UUID customer) {
        var advertising = plugin.getAdvertisingFeature();
        return advertising != null && advertising.isPurchaseLocked(customer);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beforeBolt(PlayerInteractEvent e) {
        if (bolt == null || e.getHand() != EquipmentSlot.HAND
                || (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.LEFT_CLICK_BLOCK)) return;
        var block = e.getClickedBlock();
        if (block == null || !ShopContainer.isSupported(block.getType())) return;
        var shop = shopUtils.getShop(block.getLocation());
        if (shop != null && !unauthorized(e.getPlayer())) bolt.beforeBolt(e, shop);
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void afterBolt(PlayerInteractEvent e) {
        if (bolt != null) bolt.afterBolt(e);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerInteract(PlayerInteractEvent e) {
        // Never allow physical access on a blocked click. A matched Bolt lock may
        // start only the ordinary, permission-checked shop interaction.
        var ticket = bolt == null ? null : bolt.consume(e);
        if (e.useInteractedBlock() == Event.Result.DENY && ticket == null) {
            if (e.getHand() == EquipmentSlot.HAND) tradeConfirmations.clear(e.getPlayer().getUniqueId());
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND || unauthorized(e.getPlayer())) {
            if (e.getClickedBlock() != null && shopUtils.isShop(e.getClickedBlock().getLocation())) e.setCancelled(true);
            return;
        }
        handleInteractEvent(e, ticket);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        final UUID playerId = e.getPlayer().getUniqueId();
        tradeInteractionCooldown.clear(playerId);
        invalidate(playerId);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        invalidate(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        invalidate(event.getEntity().getUniqueId());
    }

    private void invalidate(UUID playerId) {
        fees.invalidate(playerId);
        tradeConfirmations.clear(playerId);
        Trade trade = pendingTrades.get(playerId);
        if (trade != null) trade.invalidated = true;
    }

    public boolean isShopBusy(Shop shop) {
        var owner = shop.getVendor().getUniqueId();
        return stockLocked(shop) || pendingTrades.containsKey(owner)
                || pendingTrades.values().stream().anyMatch(t -> !t.receipt.admin() && t.receipt.vendor().equals(owner));
    }

    public boolean hasPendingTrade(UUID playerId) {
        return pendingTrades.containsKey(playerId);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShopReload(ShopReloadEvent e) {
        invalidateTradeConfirmations();
    }

    public void invalidateTradeConfirmations() {
        fees.invalidateAll();
        tradeConfirmations.clearAll();
        pendingTrades.values().forEach(trade -> trade.invalidated = true);
    }

    /**
     * Create a new shop
     *
     * @param executor  Player, who executed the command, will receive the message and become the vendor of the shop
     * @param location  Where the shop will be located
     * @param product   Product of the Shop
     * @param buyPrice  Buy price
     * @param sellPrice Sell price
     * @param shopType  Type of the shop
     */
    private void create(final Player executor, final Location location, final ShopProduct product, final double buyPrice, final double sellPrice, final ShopType shopType) {
        plugin.debug(executor.getName() + " is creating new shop...");

        final MessageRegistry messageRegistry = plugin.getLanguageManager().getMessageRegistry();

        if ((shopType == ShopType.ADMIN && !executor.hasPermission(Permissions.CREATE_ADMIN))
                || !Utils.hasPermissionToCreateShop(executor, product.getItemStack(), buyPrice > 0, sellPrice > 0)) {
            executor.sendMessage(messageRegistry.getMessage(Message.NO_PERMISSION_CREATE));
            plugin.debug(executor.getName() + " is not permitted to create the shop");
            return;
        }

        fees.create(executor, new Shop(plugin, executor, product, location, buyPrice, sellPrice, shopType));
    }

    /**
     * Remove a shop
     * @param executor Player, who executed the command and will receive the message
     * @param shop Shop to be removed
     */
    private void remove(Player executor, Shop shop) {
        final MessageRegistry messageRegistry = plugin.getLanguageManager().getMessageRegistry();

        if (shop.getShopType() == ShopType.ADMIN && !executor.hasPermission(Permissions.REMOVE_ADMIN)) {
            executor.sendMessage(messageRegistry.getMessage(Message.NO_PERMISSION_REMOVE_ADMIN));
            return;
        }

        if (shop.getShopType() == ShopType.NORMAL && !executor.getUniqueId().equals(shop.getVendor().getUniqueId())
                && !executor.hasPermission(Permissions.REMOVE_OTHER)) {
            executor.sendMessage(messageRegistry.getMessage(Message.NO_PERMISSION_REMOVE_OTHERS));
            return;
        }

        ShopFees.remove(plugin, executor, shop);
    }

    private Inventory getShopInventory(Player executor, Shop shop) {
        Inventory inventory = shop.getInventory();
        if (inventory != null) {
            return inventory;
        }

        plugin.debug("Shop container is unavailable (#" + shop.getID() + ")");
        executor.sendMessage(plugin.getLanguageManager().getMessageRegistry().getMessage(
                Message.ERROR_OCCURRED,
                new Replacement(Placeholder.ERROR, "Shop container is unavailable")));
        return null;
    }

    /**
     * Open a shop
     * @param executor Player, who executed the command and will receive the message
     * @param shop Shop to be opened
     * @param message Whether the player should receive the {@link Message#OPENED_SHOP} message
     */
    private void open(Player executor, Shop shop, boolean message) {
        final MessageRegistry messageRegistry = plugin.getLanguageManager().getMessageRegistry();

        if (!executor.getUniqueId().equals(shop.getVendor().getUniqueId()) && !executor.hasPermission(Permissions.OPEN_OTHER)) {
            executor.sendMessage(messageRegistry.getMessage(Message.NO_PERMISSION_OPEN_OTHERS));
            return;
        }

        plugin.debug(executor.getName() + " is opening " + shop.getVendor().getName() + "'s shop (#" + shop.getID() + ")");
        ShopOpenEvent event = new ShopOpenEvent(executor, shop);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            plugin.debug("Open event cancelled (#" + shop.getID() + ")");
            return;
        }

        Inventory inventory = getShopInventory(executor, shop);
        if (inventory == null) {
            return;
        }
        if (shopUtils.getShopByInventory(inventory) != shop || stockDenied(shop, executor)
                || executor.openInventory(inventory) == null) return;
        plugin.debug("Opened shop (#" + shop.getID() + ")");
        if (message) executor.sendMessage(messageRegistry.getMessage(Message.OPENED_SHOP,
                new Replacement(Placeholder.VENDOR, shop.getVendor().getName())));
    }

    private void requestTrade(Player player, Shop shop, Block block, boolean buying, boolean stack,
                              BoltTradeBridge.Ticket ticket) {
        if (hasPendingTrade(player.getUniqueId()) || pendingShops.contains(shop.getID()) || shopUtils.isRemoving(shop)) {
            error(player, "Trade in progress");
            return;
        }
        double unitOffer = buying ? shop.getBuyPrice() : shop.getSellPrice();
        int bundle = shop.getProduct().getAmount();
        if (!Double.isFinite(unitOffer) || unitOffer <= 0 || bundle <= 0) {
            deny(player, shop, buying ? Message.BUYING_DISABLED : Message.SELLING_DISABLED);
            return;
        }
        if (!player.hasPermission(buying ? Permissions.BUY : Permissions.SELL)) {
            deny(player, shop, buying ? Message.NO_PERMISSION_BUY : Message.NO_PERMISSION_SELL);
            return;
        }
        if (!allowedAt(player, shop, block)) {
            deny(player, shop, buying ? Message.NO_PERMISSION_BUY_HERE : Message.NO_PERMISSION_SELL_HERE);
            return;
        }
        if (buying && !purchaseAllowed(player, shop)) return;
        Inventory stock = getShopInventory(player, shop);
        if (stock == null) return;
        boolean admin = shop.getShopType() == ShopType.ADMIN;
        ItemStack item = shop.getProduct().getItemStack();
        int requested = stack ? item.getMaxStackSize() : bundle;
        int available = buying && admin ? requested : Utils.getAmount(buying ? stock : player.getInventory(), item);
        int minimum = Config.autoCalculateItemAmount ? 1 : requested;
        if (available < minimum) {
            deny(player, shop, ShopMessages.shortage(plugin.getLanguageManager().getMessageRegistry(),
                    buying ? Message.OUT_OF_STOCK : Message.NOT_ENOUGH_ITEMS,
                    minimum, available, shop.getProduct().getLocalizedName()));
            // A failed full-stack request can still leave ordinary bundles for sale.
            if (buying && available < bundle) notifyVendor(shop, null, Message.VENDOR_OUT_OF_STOCK,
                    new Replacement(Placeholder.AMOUNT, String.valueOf(bundle)),
                    new Replacement(Placeholder.ITEM_NAME, shop.getProduct().getLocalizedName()));
            return;
        }
        if (!buying && !admin && !Utils.acceptsProduct(stock, item)) {
            deny(player, shop, LegacyColorUtils.color('c', Utils.SHULKER_SHOP_HINT));
            return;
        }
        int capacity = !buying && admin ? requested : Utils.getFreeSpaceForItem(buying ? player.getInventory() : stock, item);
        if (capacity < minimum) {
            deny(player, shop, ShopMessages.shortage(plugin.getLanguageManager().getMessageRegistry(),
                    buying ? Message.NOT_ENOUGH_INVENTORY_SPACE : Message.CHEST_NOT_ENOUGH_INVENTORY_SPACE,
                    minimum, capacity, shop.getProduct().getLocalizedName()));
            return;
        }

        int amount = Math.min(requested, Math.min(available, capacity));
        OfflinePlayer payer = buying ? player : admin ? null : shop.getVendor();
        if (payer != null) {
            double balance = econ.getBalance(payer, shop.getLocation().getWorld().getName());
            if (!Double.isFinite(balance) || balance < 0) {
                deny(player, shop, Message.BALANCE_UNAVAILABLE);
                return;
            }
            if (Config.autoCalculateItemAmount && balance < priceFor(unitOffer, bundle, amount)) {
                amount = BigDecimal.valueOf(balance).multiply(BigDecimal.valueOf(bundle))
                        .divideToIntegralValue(BigDecimal.valueOf(unitOffer))
                        .min(BigDecimal.valueOf(amount)).intValueExact();
            }
            if (amount < minimum || balance < priceFor(unitOffer, bundle, amount)) {
                double required = priceFor(unitOffer, bundle, minimum);
                if (!buying) {
                    deny(player, shop, Message.VENDOR_NOT_ENOUGH_MONEY);
                } else if (Double.isFinite(required) && required > 0 && balance < required) {
                    deny(player, shop, ShopMessages.insufficientFunds(
                            plugin.getLanguageManager().getMessageRegistry(), required, balance));
                } else {
                    deny(player, shop, Message.BALANCE_UNAVAILABLE);
                }
                return;
            }
        }
        double price = priceFor(unitOffer, bundle, amount);
        if (amount <= 0 || !Double.isFinite(price) || price <= 0) {
            error(player, "Invalid trade amount or price");
            return;
        }
        if (!confirmTrade(player, shop, buying ? TradeConfirmationGuard.Direction.BUY
                : TradeConfirmationGuard.Direction.SELL, stack, amount, price)) return;
        if (!shop.hasId() || !database.isInitialized() || database.isShopHeld(shop.getID())) {
            error(player, "Shop storage is unavailable");
            return;
        }
        var product = new ShopProduct(item, amount);
        var receipt = TradeReceipt.capture(plugin, player, shop, product, price, buying ? Type.BUY : Type.SELL);
        new Trade(player, shop, block.getLocation(), stock, product, receipt, ticket).start();
    }

    private static double priceFor(double price, int bundle, int amount) {
        // A decimal quote such as 0.30 for three items must stay 0.20 for two.
        return bundle == amount ? price : BigDecimal.valueOf(price).multiply(BigDecimal.valueOf(amount))
                .divide(BigDecimal.valueOf(bundle), MathContext.DECIMAL128).doubleValue();
    }

    private boolean purchaseAllowed(Player player, Shop shop) {
        var decision = autoSellPurchaseGuard.check(player);
        if (decision == AutoSellPurchaseGuard.Result.ALLOWED) return true;
        tradeConfirmations.clear(player.getUniqueId());
        deny(player, shop, switch (decision) {
            case ENABLED -> Message.AUTOSELL_BUY_BLOCKED;
            case BUSY -> Message.AUTOSELL_BUY_BUSY;
            default -> Message.AUTOSELL_BUY_UNAVAILABLE;
        });
        return false;
    }

    private void deny(Player player, Shop shop, Message message) {
        deny(player, shop, plugin.getLanguageManager().getMessageRegistry().getMessage(message));
    }

    private void deny(Player player, Shop shop, String reason) {
        player.sendMessage(reason);
        TradeFeedback.failure(player, shop);
    }

    private void error(Player player, String reason) {
        player.sendMessage(plugin.getLanguageManager().getMessageRegistry().getMessage(
                Message.ERROR_OCCURRED, new Replacement(Placeholder.ERROR, reason)));
    }

    static boolean sameInventory(Inventory first, Inventory second) {
        if (first instanceof DoubleChestInventory a && second instanceof DoubleChestInventory b) {
            return a.getLeftSide().equals(b.getLeftSide()) && a.getRightSide().equals(b.getRightSide());
        }
        return first != null && first.equals(second);
    }

    /** The receipt is the only part sent to JDBC. Every continuation here runs on the server thread. */
    private final class Trade {
        private final Player player;
        private final Shop shop;
        private final Location clicked;
        private final Location anchor;
        private final ShopTerms terms;
        private final Inventory quotedStock;
        private final Inventory quotedBag;
        private final ShopProduct product;
        private final TradeReceipt receipt;
        private final BoltTradeBridge.Ticket ticket;
        private final boolean buying;
        private final long started = System.nanoTime();
        private boolean invalidated;
        private boolean consumed;

        Trade(Player player, Shop shop, Location clicked, Inventory stock, ShopProduct product, TradeReceipt receipt,
              BoltTradeBridge.Ticket ticket) {
            this.ticket = ticket;
            this.player = player;
            quotedStock = stock;
            quotedBag = player.getInventory();
            this.shop = shop;
            this.clicked = clicked;
            this.product = product;
            this.receipt = receipt;
            buying = receipt.type() == TradeReceipt.Action.BUY;
            anchor = shop.getLocation().clone();
            terms = ShopTerms.from(shop);
        }

        void start() {
            pendingTrades.put(receipt.customer(), this);
            pendingShops.add(receipt.shopId());
            try {
                database.reserveTrade(receipt, new Callback<>(plugin) {
                    @Override public void onResult(Boolean reserved) {
                        if (consumed || pendingTrades.get(receipt.customer()) != Trade.this) return;
                        consumed = true;
                        if (!reserved) {
                            release();
                            if (player.isOnline()) error(player, "Shop or account has a pending trade");
                            return;
                        }
                        complete();
                    }

                    @Override public void onError(Throwable cause) { storageFailure("reservation", cause); }
                });
            } catch (RuntimeException failure) {
                storageFailure("reservation", failure);
            }
        }

        private boolean valid() {
            if (invalidated || System.nanoTime() - started > 10_000_000_000L
                    || !ShopFees.current(plugin, econ, database)
                    || !player.isOnline() || player.isDead() || !player.getUniqueId().equals(receipt.customer())
                    || player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR
                    || !player.hasPermission(buying ? Permissions.BUY : Permissions.SELL)
                    || !clicked.isWorldLoaded() || player.getWorld() != clicked.getWorld()
                    || player.getLocation().distanceSquared(clicked) > 64
                    || !clicked.getWorld().isChunkLoaded(clicked.getBlockX() >> 4, clicked.getBlockZ() >> 4)
                    || !anchor.getWorld().isChunkLoaded(anchor.getBlockX() >> 4, anchor.getBlockZ() >> 4)
                    || shopUtils.isRemoving(shop) || shopUtils.getShop(clicked) != shop || shopUtils.getShop(anchor) != shop
                    || !anchor.equals(shop.getLocation()) || !shop.hasId() || shop.getID() != receipt.shopId()
                    || !sameInventory(quotedStock, shop.getInventory()) || !sameInventory(quotedBag, player.getInventory())
                    || !shop.getVendor().getUniqueId().equals(receipt.vendor())
                    || (shop.getShopType() == ShopType.ADMIN) != receipt.admin()
                    || !terms.equals(ShopTerms.from(shop))
                    || !shop.getProduct().getItemStack().equals(product.getItemStack())
                    || advertisingLocked(receipt.customer()) || ClickType.getPlayerClickType(player) != null) return false;
            if (unauthorized(player) || (ticket != null && !bolt.current(ticket, clicked.getBlock(), player))) return false;
            return allowedAt(player, shop, clicked.getBlock()) && (!buying || purchaseAllowed(player, shop));
        }

        private TradeSettlement.Result execute() {
            if (!valid()) return new TradeSettlement.Result(FAILED, "stale");
            Inventory stock = quotedStock;
            if (shopUtils.getShopByInventory(stock) != shop) {
                return new TradeSettlement.Result(FAILED, "container");
            }
            Inventory chest = receipt.admin() ? null : stock;
            Inventory bag = quotedBag;
            var items = InventoryTransfer.plan(buying ? chest : bag, buying ? bag : chest,
                    product.getItemStack(), receipt.amount());
            if (items.isEmpty()) return new TradeSettlement.Result(FAILED, "inventory");
            OfflinePlayer vendor = receipt.admin() ? null : shop.getVendor();
            OfflinePlayer payer = buying ? player : vendor;
            if (payer != null && !(econ.getBalance(payer, receipt.world()) >= receipt.price())) {
                return new TradeSettlement.Result(FAILED, "balance");
            }
            // Give integrations a veto before the first payment or item write.
            var event = new ShopBuySellEvent(player, shop, buying ? Type.BUY : Type.SELL, receipt.amount(), receipt.price());
            Bukkit.getPluginManager().callEvent(event);
            if (event.isCancelled()) return new TradeSettlement.Result(FAILED, "cancelled");
            return TradeSettlement.settle(econ, payer, buying ? vendor : player, receipt.world(),
                    receipt.price(), items.get(), this::valid);
        }

        private void complete() {
            TradeSettlement.Result result;
            try {
                result = execute();
            } catch (RuntimeException | LinkageError failure) {
                plugin.debug(failure);
                result = new TradeSettlement.Result(REVIEW, "exception");
            }
            persist(result);
        }

        private void persist(TradeSettlement.Result result) {
            if (result.status() == REVIEW) {
                plugin.getLogger().severe("Trade " + receipt.id() + " requires review at " + result.stage()
                        + ". The shop and accounts remain held. Do not retry automatically.");
            }
            try {
                database.finishTrade(receipt, result, new Callback<>(plugin) {
                    @Override public void onResult(Void ignored) {
                        release();
                        if (result.status() == FINALIZED) {
                            success();
                        } else if (player.isOnline() && !invalidated) {
                            error(player, switch (result.status()) {
                                case REFUNDED -> "Trade reversed and payment refunded";
                                case REVIEW -> "Ask staff to review trade " + receipt.id();
                                default -> "Trade cancelled";
                            });
                            TradeFeedback.failure(player, shop);
                        }
                    }

                    @Override public void onError(Throwable cause) { storageFailure(result.toString(), cause); }
                });
            } catch (RuntimeException failure) {
                storageFailure(result.toString(), failure);
            }
        }

        private void release() {
            if (pendingTrades.remove(receipt.customer(), this)) pendingShops.remove(receipt.shopId());
        }

        private void storageFailure(String stage, Throwable error) {
            release();
            plugin.debug(error);
            plugin.getLogger().severe("Verify trade " + receipt.id() + " after storage failure at " + stage
                    + ". Check the journal before any manual recovery.");
            if (player.isOnline()) error(player, "Storage error. Ask staff to check trade " + receipt.id());
        }

        private void success() {
            if (shopUtils.getShop(anchor) == shop && plugin.getHologramFormat().isDynamic()) {
                shop.updateHologramText();
            }
            var quantity = new Replacement(Placeholder.AMOUNT, String.valueOf(receipt.amount()));
            var item = new Replacement(Placeholder.ITEM_NAME, receipt.productName());
            var price = new Replacement(buying ? Placeholder.BUY_PRICE : Placeholder.SELL_PRICE,
                    String.valueOf(receipt.price()));
            if (player.isOnline() && !invalidated) {
                player.updateInventory();
                Message message = buying
                        ? receipt.admin() ? Message.BUY_SUCCESS_ADMIN : Message.BUY_SUCCESS
                        : receipt.admin() ? Message.SELL_SUCCESS_ADMIN : Message.SELL_SUCCESS;
                player.sendMessage(plugin.getLanguageManager().getMessageRegistry().getMessage(message,
                        quantity, item, price, new Replacement(Placeholder.VENDOR, receipt.vendorName())));
                TradeFeedback.success(player, shop);
            }
            if (!receipt.admin()) {
                if (buying) plugin.getShopMenu().requestLowStockReminder(receipt.vendor());
                notifyVendor(shop, receipt.vendorName(), buying ? Message.SOMEONE_BOUGHT : Message.SOMEONE_SOLD,
                        quantity, item, price, new Replacement(Placeholder.PLAYER, receipt.customerName()));
            }
        }
    }

    private void notifyVendor(Shop shop, String name, Message key, Replacement... replacements) {
        var owner = shop.getVendor();
        var online = owner.getPlayer();
        if (online != null && Config.enableVendorMessages) {
            online.sendMessage(plugin.getLanguageManager().getMessageRegistry().getMessage(key, replacements));
        } else if (online == null && Config.enableVendorBungeeMessages) {
            if (name == null) name = new LocalOwnerNames(plugin).apply(owner.getUniqueId());
            if (name != null && !name.equals(owner.getUniqueId().toString())) {
                sendBungeeMessage(name, plugin.getLanguageManager().getMessageRegistry().getMessage(key, replacements));
            }
        }
    }

    public void sendBungeeMessage(String player, String message) {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(b);

            out.writeUTF("Message");
            out.writeUTF(player);
            out.writeUTF(message);

            if (!plugin.getServer().getOnlinePlayers().isEmpty()) {
                Player p = plugin.getServer().getOnlinePlayers().iterator().next();
                p.sendPluginMessage(plugin, "BungeeCord", b.toByteArray());
            }
        } catch (Exception e) {
            plugin.debug("Failed to send bungee message");
            plugin.debug(e);
            plugin.getLogger().warning("Failed to send BungeeCord message");
        }
    }
}
