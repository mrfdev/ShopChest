import com.Zrips.CMI.CMI;
import com.Zrips.CMI.Containers.CMIUser;
import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.config.Placeholder;
import de.epiceric.shopchest.event.ShopCreateEvent;
import de.epiceric.shopchest.event.ShopRemoveEvent;
import de.epiceric.shopchest.listeners.ChestProtectListener;
import de.epiceric.shopchest.trade.InventoryTransfer;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.persistence.PersistentDataType;
import de.epiceric.shopchest.language.Replacement;
import de.epiceric.shopchest.utils.ClickType;
import de.epiceric.shopchest.event.ShopBuySellEvent;
import de.epiceric.shopchest.external.AutoSellPurchaseGuard;
import de.epiceric.shopchest.language.Message;
import de.epiceric.shopchest.listeners.ShopInteractListener;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopContainer;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.utils.Utils;
import net.kyori.adventure.text.Component;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.*;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.*;

/** Actual AutoSell, ShopChest, CMI/Vault and inventories; only the player connection is synthetic. */
public final class AutoSellPurchaseSmoke extends JavaPlugin implements Listener {
    private static final UUID BUYER = UUID.fromString("00000000-0000-0000-0009-01faeaf05555");
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0009-01faeaf06666");
    private final List<String> messages = new ArrayList<>();
    private ShopChest shops;
    private JavaPlugin autoSell;
    private ShopInteractListener handler;
    private AutoSellPurchaseGuard guard;
    private Shop shop;
    private Player player;
    private Inventory backing;
    private PlayerInventory inventory;
    private Economy economy;
    private World world;
    private boolean sneaking, running, oldConfirmation, oldWorldGuard;
    private int oldCooldown, events, assertions, blocked, creations;
    private double oldFee, oldAdminFee;
    private boolean oldRefund, veto;
    private boolean testingAdminCreation;
    private int adminProposals;
    private int removalProposals;

    @Override public void onEnable() {
        Objects.requireNonNull(getCommand("autosellpurchasesmoke")).setExecutor((sender, command, label, args) -> {
            if (!(sender instanceof ConsoleCommandSender) || running) return true;
            try { start(); } catch (Throwable failure) { fail(failure); }
            return true;
        });
    }

    @EventHandler(priority = EventPriority.MONITOR) public void trade(ShopBuySellEvent event) {
        if (event.getPlayer() == player) events++;
    }

    private void start() {
        require(Bukkit.getOnlinePlayers().isEmpty(), "No connected players in this isolated fixture");
        shops = (ShopChest) Bukkit.getPluginManager().getPlugin("ShopChest");
        autoSell = (JavaPlugin) Bukkit.getPluginManager().getPlugin("1MB-CMIAPI-AutoSell");
        require(autoSell != null && autoSell.isEnabled(), "Actual 1MB AutoSell enabled");
        guard = new AutoSellPurchaseGuard(shops);
        economy = shops.getEconomy();
        require(economy.getName().equals("CMIEconomy"), "Real CMI/Vault economy");
        world = Bukkit.getWorld("stable-fixture");
        require(world != null, "Disposable world only");
        Set<ShopInteractListener> handlers = new HashSet<>();
        for (var registration : HandlerList.getRegisteredListeners(shops)) {
            if (registration.getListener() instanceof ShopInteractListener value) handlers.add(value);
        }
        require(handlers.size() == 1, "Actual registered interaction handler");
        handler = handlers.iterator().next();
        oldConfirmation = Config.confirmShopping;
        oldWorldGuard = Config.enableWorldGuardIntegration;
        oldCooldown = Config.tradeInteractionCooldownMillis;
        oldFee = Config.shopCreationPriceNormal;
        oldAdminFee = Config.shopCreationPriceAdmin;
        oldRefund = Config.refundShopCreation;
        running = true;
        Config.confirmShopping = false;
        Config.enableWorldGuardIntegration = false;
        Config.tradeInteractionCooldownMillis = 0;
        Bukkit.getPluginManager().registerEvents(this, this);
        cacheAccount(BUYER, "AutoSellProbe");
        cacheAccount(OWNER, "AutoSellOwner");
        backing = Bukkit.createInventory(null, 45);
        inventory = inventory();
        player = player();
        require(economy.depositPlayer(player, world.getName(), 10000).transactionSuccess(), "Fund synthetic customer");
        require(economy.depositPlayer(Bukkit.getOfflinePlayer(OWNER), world.getName(), 10000).transactionSuccess(), "Fund synthetic owner");
        require(guard.check(player) == AutoSellPurchaseGuard.Result.ENABLED, "Fresh fixture profile starts with AutoSell on");

        for (Material material : ShopContainer.supportedMaterials()) {
            for (Shop.ShopType type : Shop.ShopType.values()) {
                if (type != Shop.ShopType.NORMAL && type != Shop.ShopType.ADMIN) continue;
                createShop(material, type);
                for (boolean stack : List.of(false, true)) {
                    sneaking = stack;
                    denied();
                }
                removeShop();
            }
        }
        createShop(Material.CHEST, Shop.ShopType.NORMAL);
        sneaking = false;
        for (int i = 0; i < 20; i++) denied();
        for (int i = 0; i < 36; i++) backing.setItem(i, new ItemStack(Material.BARRIER, 64));
        backing.setItem(40, new ItemStack(Material.BARRIER, 64));
        denied();
        backing.clear();

        // Customer-sell offers remain available with AutoSell on.
        backing.setItem(0, new ItemStack(Material.DIAMOND, 1));
        double beforeSell = economy.getBalance(player, world.getName());
        click(false);
        awaitTrade(0, () -> {
            require(inventory.getItem(0) == null, "Selling consumes the offered item while AutoSell is on");
            require(events == 1 && economy.getBalance(player, world.getName()) == beforeSell + 2,
                    "Selling still pays the customer");
            require(guard.check(player) == AutoSellPurchaseGuard.Result.ENABLED, "Purchases never toggle AutoSell off");

            // Execute the real documented command, then wait for its durable safe-off save.
            require(Objects.requireNonNull(autoSell.getCommand("autosell")).execute(player, "autosell", new String[]{"toggle"}),
                    "Real /autosell toggle accepted");
            waitForOff(0);
        });
    }

    private void awaitTrade(int attempt, Runnable next) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                require(attempt < 240, "Trade journal completion");
                if (handler.hasPendingTrade(BUYER)) awaitTrade(attempt + 1, next);
                else next.run();
            } catch (Throwable failure) { fail(failure); }
        }, 1L);
    }

    private void waitForOff(int attempt) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                AutoSellPurchaseGuard.Result state = guard.check(player);
                if (state == AutoSellPurchaseGuard.Result.BUSY && attempt < 100) { waitForOff(attempt + 1); return; }
                require(state == AutoSellPurchaseGuard.Result.ALLOWED, "Toggle completed and authoritative preparation allows delivery");
                int stockBefore = Utils.getAmount(shop.getInventory(), new ItemStack(Material.DIAMOND));
                double buyerBefore = economy.getBalance(player, world.getName());
                double ownerBefore = economy.getBalance(shop.getVendor(), world.getName());
                click(true);
                awaitTrade(0, () -> {
                    require(events == 2 && Utils.getAmount(inventory, new ItemStack(Material.DIAMOND)) == 1,
                            "AutoSell off delivers the purchased item exactly once");
                    require(Utils.getAmount(shop.getInventory(), new ItemStack(Material.DIAMOND)) == stockBefore - 1,
                            "Successful purchase consumes one stock item");
                    require(economy.getBalance(player, world.getName()) == buyerBefore - 10
                            && economy.getBalance(shop.getVendor(), world.getName()) == ownerBefore + 10,
                            "Successful purchase moves exactly the agreed price");
                    adminStack();
                });
            } catch (Throwable failure) { fail(failure); }
        }, 1L);
    }

    private void adminStack() {
        removeShop();
        createShop(Material.CHEST, Shop.ShopType.ADMIN);
        sneaking = true;
        ItemStack[] unchanged = snapshot(shop.getInventory());
        var item = ItemStack.of(Material.DIAMOND);
        var name = world.getName();
        double customer = economy.getBalance(player, name);
        double vendor = economy.getBalance(shop.getVendor(), name);
        click(true);
        awaitTrade(0, () -> {
            require(events == 3 && Utils.getAmount(inventory, item) == 65,
                    "Admin stack fills the existing stack and one free slot");
            require(economy.getBalance(player, name) == customer - 640, "Admin customer pays for a full stack");
            require(economy.getBalance(shop.getVendor(), name) == vendor
                    && Arrays.equals(unchanged, snapshot(shop.getInventory())), "Admin source is unlimited");
            click(false);
            awaitTrade(0, () -> {
                require(events == 4 && Utils.getAmount(inventory, item) == 1, "Admin sale consumes exactly one stack");
                require(economy.getBalance(player, name) == customer - 512, "Admin payout equals 64 times 2");
                require(economy.getBalance(shop.getVendor(), name) == vendor
                        && Arrays.equals(unchanged, snapshot(shop.getInventory())), "Admin vendor and stock unchanged");
                containerSafety();
            });
        });
    }

    private void containerSafety() {
        removeShop();
        sneaking = false;
        backing.clear();
        Location at = new Location(world, 20, 100, 20);
        ItemStack boxed = ItemStack.of(Material.BLUE_SHULKER_BOX);
        boxed.editMeta(BlockStateMeta.class, meta -> {
            var box = (org.bukkit.block.ShulkerBox) meta.getBlockState();
            ItemStack nested = ItemStack.of(Material.GOLD_INGOT, 7);
            nested.editMeta(inner -> inner.getPersistentDataContainer().set(
                    new NamespacedKey("foreign_plugin", "receipt"), PersistentDataType.STRING, "preserve"));
            box.getInventory().setItem(3, nested);
            meta.setBlockState(box);
        });
        backing.setItem(0, boxed.clone());
        double buyer = economy.getBalance(player, world.getName());
        var owner = Bukkit.getOfflinePlayer(OWNER);
        double vendor = economy.getBalance(owner, world.getName());
        at.getBlock().setType(Material.RED_SHULKER_BOX, false);
        shulkerCreation(at, boxed, buyer, () -> verifyShulker(at, boxed, buyer, owner, vendor));
    }

    private void verifyShulker(Location at, ItemStack boxed, double buyer, org.bukkit.OfflinePlayer owner, double vendor) {
        shop = new Shop(-30001, shops, owner, new ShopProduct(boxed), at, 10, 2, Shop.ShopType.NORMAL);
        shops.getShopUtils().addShop(shop, false);
        var health = Utils.inspectShopInventory(shop.getInventory(), boxed);
        require(!health.compatible() && health.freeSpace() == 0 && Utils.getFreeSpaceForItem(shop.getInventory(), boxed) == 0,
                "The empty shulker has no capacity for another box in either shop view");
        messages.clear();
        shops.getShopCommand().inspectShop(player, shop);
        require(messages.contains(Utils.SHULKER_SHOP_HINT), "Legacy shop inspection suggests a chest or barrel");
        require(InventoryTransfer.plan(inventory, shop.getInventory(), boxed, 1).isEmpty(), "Direct writes cannot nest shulkers");
        messages.clear();
        click(false);
        require(messages.stream().anyMatch(text -> text.contains(Utils.SHULKER_SHOP_HINT)),
                "Attempted sale explains the incompatible container");
        require(!handler.hasPendingTrade(BUYER) && events == 4 && boxed.equals(backing.getItem(0))
                && shop.getInventory().isEmpty() && economy.getBalance(player, world.getName()) == buyer
                && economy.getBalance(owner, world.getName()) == vendor, "No nested box sale or payment");
        removeShop();
        at.getBlock().setType(Material.CHEST, false);
        shop = new Shop(-30002, shops, owner, new ShopProduct(boxed), at, 10, 2, Shop.ShopType.NORMAL);
        shops.getShopUtils().addShop(shop, false);
        require(Utils.inspectShopInventory(shop.getInventory(), boxed).freeSpace() == 27, "An empty single chest accepts boxes");
        var off = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, null, at.getBlock(),
                BlockFace.UP, EquipmentSlot.OFF_HAND);
        handler.onPlayerInteract(off);
        require(off.useInteractedBlock() == Event.Result.DENY && !handler.hasPendingTrade(BUYER), "Offhand use cannot open a shop");
        click(false);
        require(handler.hasPendingTrade(BUYER), "Sale awaits durable hold");
        at.getBlock().setType(Material.AIR, false);
        at.getBlock().setType(Material.CHEST, false);
        awaitTrade(0, () -> {
            require(events == 4 && boxed.equals(backing.getItem(0)) && shop.getInventory().isEmpty()
                    && economy.getBalance(player, world.getName()) == buyer && economy.getBalance(owner, world.getName()) == vendor,
                    "Replacement chest at same coordinates invalidates the quote");
            click(false);
            awaitTrade(0, () -> {
                require(events == 5 && backing.getItem(0) == null && boxed.equals(shop.getInventory().getItem(0))
                        && economy.getBalance(player, world.getName()) == buyer + 2, "Box with nested PDC delivered to ordinary chest");
                click(true);
                awaitTrade(0, () -> {
                    require(events == 6 && boxed.equals(backing.getItem(0)) && shop.getInventory().isEmpty()
                            && economy.getBalance(player, world.getName()) == buyer - 8
                            && economy.getBalance(owner, world.getName()) == vendor + 8, "Nested PDC returned intact on purchase");
                    getLogger().info("CONTAINER_SAFETY_PASS offhand replacement no-nesting nested-pdc-roundtrip"
                            + " shulker-preflight free-and-paid admin-exception capacity-inspection");
                    creationAndRefund();
                });
            });
        });
    }

    private void shulkerCreation(Location at, ItemStack boxed, double balance, Runnable next) {
        double normalFee = Config.shopCreationPriceNormal;
        double adminFee = Config.shopCreationPriceAdmin;
        try {
            for (double fee : new double[]{0, 5}) {
                Config.shopCreationPriceNormal = fee;
                messages.clear();
                ClickType.setPlayerClickType(player, new ClickType.CreateClickType(
                        new ShopProduct(boxed), 0, 2, Shop.ShopType.NORMAL));
                handler.onPlayerInteractCreate(interact(at));
                require(messages.stream().anyMatch(text -> text.contains(Utils.SHULKER_SHOP_HINT))
                        && creations == 0 && shops.getShopUtils().getShop(at) == null
                        && economy.getBalance(player, world.getName()) == balance && boxed.equals(backing.getItem(0)),
                        "Incompatible normal shop rejected before proposal or payment, fee=" + fee);
            }
        } finally {
            Config.shopCreationPriceNormal = normalFee;
        }
        // Free proposals now also wait for the persistent occupancy check.
        Config.shopCreationPriceAdmin = 0;
        testingAdminCreation = true;
        messages.clear();
        ClickType.setPlayerClickType(player, new ClickType.CreateClickType(
                new ShopProduct(boxed), 10, 2, Shop.ShopType.ADMIN));
        handler.onPlayerInteractCreate(interact(at));
        require(adminProposals == 0, "Free shops also check the site before firing the create event");
        awaitMessage(shops.getLanguageManager().getMessageRegistry().getMessage(Message.NO_PERMISSION_CREATE_PROTECTED), 0, () -> {
            testingAdminCreation = false;
            Config.shopCreationPriceAdmin = adminFee;
            require(adminProposals == 1 && shops.getShopUtils().getShop(at) == null,
                    "Admin shulker shop reaches the create event without using physical storage");
            next.run();
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void remove(ShopRemoveEvent event) {
        if (event.getPlayer() != player) return;
        removalProposals++;
        if (veto) event.setCancelled(true);
    }

    private void axe(Location at) {
        sneaking = true;
        backing.setItem(0, ItemStack.of(Material.COPPER_AXE));
        var event = new BlockBreakEvent(at.getBlock(), player);
        var listener = HandlerList.getRegisteredListeners(shops).stream()
                .map(registration -> registration.getListener())
                .filter(ChestProtectListener.class::isInstance).map(ChestProtectListener.class::cast)
                .findFirst().orElseThrow();
        listener.onBlockBreak(event);
        require(event.isCancelled() && at.getBlock().getType() == Material.CHEST, "Final chest stays until removal commits");
        sneaking = false;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void create(ShopCreateEvent event) {
        if (event.getPlayer() != player) return;
        if (testingAdminCreation && event.getShop().getShopType() == Shop.ShopType.ADMIN) {
            adminProposals++;
            event.setCancelled(true);
            return;
        }
        creations++;
        if (veto) event.setCancelled(true);
    }

    private void creationAndRefund() {
        removeShop();
        sneaking = false;
        Config.shopCreationPriceNormal = 5;
        Config.refundShopCreation = true;
        Location at = new Location(world, 20, 100, 20);
        at.getBlock().setBlockData(Bukkit.createBlockData("minecraft:chest[facing=north,type=left]"), false);
        at.clone().add(1, 0, 0).getBlock().setBlockData(Bukkit.createBlockData("minecraft:chest[facing=north,type=right]"), false);
        double initial = economy.getBalance(player, world.getName());
        var language = shops.getLanguageManager().getMessageRegistry();
        var fee = new Replacement(Placeholder.CREATION_PRICE, 5.0);
        String created = language.getMessage(Message.SHOP_CREATED, fee);
        String refunded = language.getMessage(Message.SHOP_REMOVED_REFUND, fee);
        veto = true;
        messages.clear();
        createClick(at);
        awaitMessage(language.getMessage(Message.NO_PERMISSION_CREATE_PROTECTED), 0, () -> {
            require(creations == 1 && shops.getShopUtils().getShop(at) == null
                    && economy.getBalance(player, world.getName()) == initial, "Veto cannot debit the owner");
            veto = false;
            messages.clear();
            createClick(at);
            createClick(at);
            require(!messages.contains(created) && economy.getBalance(player, world.getName()) == initial,
                    "No debit or success before the reservation");
            awaitMessage(created, 0, () -> {
                var saved = shops.getShopUtils().getShop(at);
                require(creations == 2 && Collections.frequency(messages, created) == 1
                        && saved != null && saved.hasId() && saved.getID() > 0
                        && economy.getBalance(player, world.getName()) == initial - 5, "Exactly one paid and saved shop");
                duplicateCreation(saved, initial - 5, () -> verifyRemoval(at, saved, initial, refunded));
            });
        });
    }

    private void duplicateCreation(Shop saved, double balance, Runnable next) {
        var registry = shops.getShopUtils();
        var at = saved.getLocation();
        var other = at.clone().add(1, 0, 0);
        String occupied = shops.getLanguageManager().getMessageRegistry().getMessage(Message.CHEST_ALREADY_SHOP);
        require(saved.getInventory().getSize() == 54 && registry.getShop(other) == saved, "One double shop");
        messages.clear();
        createClick(at);
        createClick(other);
        require(Collections.frequency(messages, occupied) == 2, "Both registered halves reject repeat clicks");

        // Model the join/chunk-load window. Only remove the runtime mapping, never the saved row.
        registry.removeShop(saved, false);
        messages.clear();
        createClick(at);
        awaitMessage(occupied, 0, () -> {
            require(creations == 2 && registry.getShop(at) == null && economy.getBalance(player, world.getName()) == balance,
                    "Saved anchor rejects paid creation before event or debit");
            Config.shopCreationPriceNormal = 0;
            messages.clear();
            createClick(other);
            awaitMessage(occupied, 0, () -> {
                require(creations == 2 && registry.getShop(other) == null && economy.getBalance(player, world.getName()) == balance,
                        "Saved partner rejects free creation before event or save");
                Config.shopCreationPriceNormal = 5;
                // The axe test below covers removal of the last block. Breaking one half only splits a shop.
                other.getBlock().setType(Material.AIR, false);
                at.getBlock().setBlockData(Bukkit.createBlockData("minecraft:chest[facing=north,type=single]"), false);
                registry.addShop(saved, false);
                require(saved.getInventory().getSize() == 27 && registry.getShop(other) == null, "Single chest restored");
                getLogger().info("SHOP_SITE_PASS registered-both persisted-paid persisted-free-partner");
                next.run();
            });
        });
    }

    private void verifyRemoval(Location at, Shop saved, double initial, String refunded) {
        messages.clear();
        veto = true;
        axe(at);
        require(removalProposals == 1 && !shops.isShopBusy(saved), "A veto also blocks an axe removal");
        veto = false;
        axe(at);
        require(removalProposals == 2 && shops.isShopBusy(saved) && shops.getShopUtils().getShop(at) == saved,
                "Authorized axe removal preserves protection during SQL");
        for (int i = 0; i < 2; i++) {
            ClickType.setPlayerClickType(player, new ClickType(ClickType.EnumClickType.REMOVE));
            handler.onPlayerInteract(interact(at));
        }
        require(!messages.contains(refunded) && economy.getBalance(player, world.getName()) == initial - 5,
                "No refund before the conditional delete");
        awaitMessage(refunded, 0, () -> {
            require(removalProposals == 2 && Collections.frequency(messages, refunded) == 1
                    && shops.getShopUtils().getShop(at) == null
                    && economy.getBalance(player, world.getName()) == initial, "Exactly one owner refund");
            at.getBlock().setType(Material.AIR, false);
            cleanup();
            getLogger().info("SHOP_FEES_PASS veto axe-veto duplicate-create duplicate-removal charge=5 refund=5");
            getLogger().info("AUTOSELL_PURCHASE_SMOKE_PASS assertions=" + assertions + " blocked=" + blocked
                    + " containers=28 normal-and-admin bundle-and-stack rapid-and-full-inventory sell-on buy-after-toggle"
                    + " admin-stack-roundtrip boundary=synthetic-player actual=AutoSell,ShopChest,CMI,Vault,Bukkit-inventories");
        });
    }

    private PlayerInteractEvent interact(Location at) {
        return new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, null, at.getBlock(), BlockFace.UP, EquipmentSlot.HAND);
    }

    private void createClick(Location at) {
        ClickType.setPlayerClickType(player, new ClickType.CreateClickType(
                new ShopProduct(ItemStack.of(Material.DIAMOND)), 10, 2, Shop.ShopType.NORMAL));
        handler.onPlayerInteractCreate(interact(at));
    }

    private void awaitMessage(String expected, int ticks, Runnable next) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                require(ticks < 200, "Shop fee completion, received " + messages + " after " + creations + " events");
                if (messages.contains(expected)) next.run();
                else awaitMessage(expected, ticks + 1, next);
            } catch (Throwable failure) { fail(failure); }
        }, 1L);
    }

    private void denied() {
        ItemStack[] stock = snapshot(shop.getInventory()), items = snapshot(inventory);
        double buyer = economy.getBalance(player, world.getName()), owner = economy.getBalance(shop.getVendor(), world.getName());
        int priorEvents = events;
        messages.clear();
        click(true);
        require(messages.contains(shops.getLanguageManager().getMessageRegistry().getMessage(Message.AUTOSELL_BUY_BLOCKED)),
                "Purchase explicitly instructs /autosell toggle");
        require(Arrays.equals(stock, snapshot(shop.getInventory())) && Arrays.equals(items, snapshot(inventory)),
                "Blocked purchase leaves stock and player items unchanged");
        require(economy.getBalance(player, world.getName()) == buyer && economy.getBalance(shop.getVendor(), world.getName()) == owner,
                "Blocked purchase leaves both balances unchanged");
        require(events == priorEvents, "No trade event for blocked purchase");
        blocked++;
    }

    private void createShop(Material material, Shop.ShopType type) {
        Location at = new Location(world, 20, 100, 20);
        at.getBlock().setType(material, false);
        ((Container) at.getBlock().getState(false)).getInventory().setItem(0, new ItemStack(Material.DIAMOND, 64));
        shop = new Shop(-30000, shops, Bukkit.getOfflinePlayer(OWNER), new ShopProduct(new ItemStack(Material.DIAMOND)), at, 10, 2, type);
        shops.getShopUtils().addShop(shop, false);
    }

    private void removeShop() {
        if (shop == null) return;
        shops.getShopUtils().removeShop(shop, false);
        shop.getLocation().getBlock().setType(Material.AIR, false);
        shop = null;
    }

    private void click(boolean buy) {
        PlayerInteractEvent event = new PlayerInteractEvent(player,
                buy != Config.invertMouseButtons ? Action.RIGHT_CLICK_BLOCK : Action.LEFT_CLICK_BLOCK,
                null, shop.getLocation().getBlock(), BlockFace.UP, EquipmentSlot.HAND);
        handler.onPlayerInteract(event);
        require(event.useInteractedBlock() == Event.Result.DENY, "Container interaction consumed");
    }

    private void cacheAccount(UUID uuid, String name) {
        var manager = CMI.getInstance().getPlayerManager();
        CMIUser user = manager.getAllUsers().get(uuid);
        if (user == null) { user = new CMIUser(uuid); user.setName(name); user.setFakeAccount(true); manager.addUser(user); }
        require(user.isFakeAccount() && user.getUniqueId().equals(uuid), "Locally cached synthetic UUID account");
    }

    private Player player() {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getUniqueId" -> BUYER;
            case "getName" -> "AutoSellProbe";
            case "getPlayer" -> proxy;
            case "getEffectivePermissions" -> Set.of();
            case "getFacing" -> BlockFace.NORTH;
            case "getInventory" -> inventory;
            case "getWorld" -> world;
            case "getLocation" -> new Location(world, 20.5, 101, 21.5);
            case "getGameMode" -> GameMode.SURVIVAL;
            case "isSneaking" -> sneaking;
            case "isOnline" -> true;
            case "isOp", "isDead" -> false;
            case "hasPermission" -> {
                String permission = args[0] instanceof Permission p ? p.getName() : (String) args[0];
                if (testingAdminCreation && permission.equals("shopchest.create.admin")) yield true;
                yield Set.of("shopchest.buy", "shopchest.sell", "shopchest.create.buy", "shopchest.create.sell",
                        "onembcmi.autosell.use", "onembcmi.autosell.toggle").contains(permission);
            }
            case "sendMessage" -> { if (args[args.length - 1] instanceof String text) messages.add(text); yield null; }
            case "sendActionBar", "updateInventory", "spawnParticle", "playSound" -> null;
            case "hashCode" -> BUYER.hashCode();
            case "equals" -> proxy == args[0];
            case "toString" -> "AutoSell synthetic Player";
            default -> throw new UnsupportedOperationException("Synthetic player: " + method);
        });
    }

    private PlayerInventory inventory() {
        return (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(), new Class<?>[]{PlayerInventory.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getItem" -> backing.getItem((int) args[0]);
            case "setItem" -> { backing.setItem((int) args[0], (ItemStack) args[1]); yield null; }
            case "getStorageContents" -> Arrays.copyOf(backing.getContents(), 36);
            case "getContents" -> Arrays.copyOf(backing.getContents(), 41);
            case "getSize" -> 41;
            case "getMaxStackSize" -> backing.getMaxStackSize();
            case "getItemInMainHand" -> Objects.requireNonNullElseGet(backing.getItem(0), () -> new ItemStack(Material.AIR));
            case "getItemInOffHand" -> Objects.requireNonNullElseGet(backing.getItem(40), () -> new ItemStack(Material.AIR));
            case "getHeldItemSlot" -> 0;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "AutoSell synthetic inventory";
            default -> throw new UnsupportedOperationException("Synthetic inventory: " + method);
        });
    }

    private ItemStack[] snapshot(Inventory inventory) { return Arrays.stream(inventory.getContents()).map(i -> i == null ? null : i.clone()).toArray(ItemStack[]::new); }
    private void require(boolean value, String description) { assertions++; if (!value) throw new AssertionError(description); }
    private void fail(Throwable failure) { getLogger().log(java.util.logging.Level.SEVERE, "AUTOSELL_PURCHASE_SMOKE_FAIL", failure); cleanup(); }
    private void cleanup() {
        if (!running) return;
        removeShop();
        Config.confirmShopping = oldConfirmation;
        Config.enableWorldGuardIntegration = oldWorldGuard;
        Config.tradeInteractionCooldownMillis = oldCooldown;
        Config.shopCreationPriceNormal = oldFee;
        Config.shopCreationPriceAdmin = oldAdminFee;
        Config.refundShopCreation = oldRefund;
        if (player != null) ClickType.removePlayerClickType(player);
        HandlerList.unregisterAll((Listener) this);
        running = false;
    }
    @Override public void onDisable() { cleanup(); }
}
