import com.Zrips.CMI.CMI;
import com.Zrips.CMI.Containers.CMIUser;
import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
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
    private int oldCooldown, events, assertions, blocked;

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
        require(inventory.getItem(0) == null, "Selling consumes the offered item while AutoSell is on");
        require(events == 1 && economy.getBalance(player, world.getName()) == beforeSell + 2,
                "Selling still pays the customer");
        require(guard.check(player) == AutoSellPurchaseGuard.Result.ENABLED, "Purchases never toggle AutoSell off");

        // Execute the real documented command, then wait for its durable safe-off save.
        require(Objects.requireNonNull(autoSell.getCommand("autosell")).execute(player, "autosell", new String[]{"toggle"}),
                "Real /autosell toggle accepted");
        waitForOff(0);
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
                require(events == 2 && Utils.getAmount(inventory, new ItemStack(Material.DIAMOND)) == 1,
                        "AutoSell off delivers the purchased item exactly once");
                require(Utils.getAmount(shop.getInventory(), new ItemStack(Material.DIAMOND)) == stockBefore - 1,
                        "Successful purchase consumes one stock item");
                require(economy.getBalance(player, world.getName()) == buyerBefore - 10
                        && economy.getBalance(shop.getVendor(), world.getName()) == ownerBefore + 10,
                        "Successful purchase moves exactly the agreed price");
                cleanup();
                getLogger().info("AUTOSELL_PURCHASE_SMOKE_PASS assertions=" + assertions + " blocked=" + blocked
                        + " containers=28 normal-and-admin bundle-and-stack rapid-and-full-inventory sell-on buy-after-toggle"
                        + " boundary=synthetic-player actual=AutoSell,ShopChest,CMI,Vault,Bukkit-inventories");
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
            case "getInventory" -> inventory;
            case "getWorld" -> world;
            case "getLocation" -> new Location(world, 20.5, 101, 21.5);
            case "getGameMode" -> GameMode.SURVIVAL;
            case "isSneaking" -> sneaking;
            case "isOnline" -> true;
            case "isOp", "isDead" -> false;
            case "hasPermission" -> {
                String permission = args[0] instanceof Permission p ? p.getName() : (String) args[0];
                yield Set.of("shopchest.buy", "shopchest.sell", "onembcmi.autosell.use", "onembcmi.autosell.toggle").contains(permission);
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
        HandlerList.unregisterAll((Listener) this);
        running = false;
    }
    @Override public void onDisable() { cleanup(); }
}
