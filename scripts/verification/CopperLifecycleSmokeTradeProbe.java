import com.Zrips.CMI.CMI;
import com.Zrips.CMI.Containers.CMIUser;
import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.event.ShopBuySellEvent;
import de.epiceric.shopchest.language.Message;
import de.epiceric.shopchest.language.ShopMessages;
import de.epiceric.shopchest.listeners.ShopInteractListener;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.utils.Permissions;
import de.epiceric.shopchest.utils.Utils;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Actual ShopChest trade handler and CMI/Vault transactions, with an explicit
 * synthetic Player boundary. This does not emulate a connected Minecraft client,
 * WorldGuard, authentication, permissions providers, or client feedback rendering.
 * No private methods, CraftBukkit/NMS internals, or mocked economy are used.
 */
public final class CopperLifecycleSmokeTradeProbe {
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0009-01faeaf02222");
    private static final UUID BUYER = UUID.fromString("00000000-0000-0000-0009-01faeaf03333");
    private static final String BUYER_NAME = "CopperProbeBuyer";
    private final List<ShopBuySellEvent> events = new ArrayList<>();
    private final List<String> messages = new ArrayList<>();
    private int assertions;

    private JavaPlugin fixture;
    private ShopInteractListener handler;
    private CopperLifecycleSmokeBolt bolt;
    private java.util.function.Consumer<Throwable> failed;
    private Runnable cleanup = () -> {};
    private boolean cancel, revoke, dead, rejectWrite, distant, sneaking;
    private de.epiceric.shopchest.advertising.AdvertisingFeature advertising;
    private boolean ownsAdvertisingLock;

    public static void verify(JavaPlugin fixture, ShopChest plugin, Shop shop, boolean extended,
                              java.util.function.IntConsumer done, java.util.function.Consumer<Throwable> failed) {
        var probe = new CopperLifecycleSmokeTradeProbe();
        probe.fixture = fixture;
        probe.failed = failed;
        probe.guarded(() -> probe.run(plugin, shop, extended, done));
    }

    private void guarded(Runnable next) {
        try {
            next.run();
        } catch (Throwable failure) {
            cleanup.run();
            failed.accept(failure);
        }
    }

    private void settled(Runnable next) {
        require(handler.hasPendingTrade(BUYER), "Confirmed trade reserves its server session");
        poll(240, next);
    }

    private void poll(int attempts, Runnable next) {
        Bukkit.getScheduler().runTaskLater(fixture, () -> guarded(() -> {
            require(attempts > 0, "Asynchronous trade reached a terminal state");
            if (handler.hasPendingTrade(BUYER)) poll(attempts - 1, next);
            else next.run();
        }), 1L);
    }

    private void run(ShopChest plugin, Shop shop, boolean extended, java.util.function.IntConsumer done) {
        require(Bukkit.isPrimaryThread(), "Trade probe runs on the server thread");
        require(Bukkit.getOnlinePlayers().isEmpty(), "Synthetic trades require no connected players");
        require(shop.getLocation().getWorld().getName().equals("stable-fixture"), "Disposable world only");
        require(shop.getVendor().getUniqueId().equals(OWNER), "Only the fixture's synthetic vendor");
        require(shop.getShopType() == Shop.ShopType.NORMAL, "Normal shop exercises both accounts");
        require(!plugin.hasAuthMe() && !plugin.hasPlotSquared(), "Unsupported external player adapters absent");
        Economy economy = Objects.requireNonNull(plugin.getEconomy());
        require(economy.getName().equals("CMIEconomy"), "Actual CMI economy provider is required");
        cacheAccount(OWNER, "CopperProbeOwner");
        cacheAccount(BUYER, BUYER_NAME);

        Inventory backing = Bukkit.createInventory(null, 45);
        PlayerInventory inventory = playerInventory(backing);
        Player player = player(shop, inventory);
        handler = registeredHandler(plugin);
        if (Bukkit.getPluginManager().isPluginEnabled("Bolt")) bolt = new CopperLifecycleSmokeBolt(shop, handler);
        Listener observer = new Listener() { };
        Bukkit.getPluginManager().registerEvent(ShopBuySellEvent.class, observer, EventPriority.HIGH,
                (listener, event) -> {
                    if (cancel && event instanceof ShopBuySellEvent trade && trade.getPlayer() == player) {
                        trade.setCancelled(true);
                    }
                }, fixture);
        Bukkit.getPluginManager().registerEvent(ShopBuySellEvent.class, observer, EventPriority.MONITOR,
                (listener, event) -> {
                    if (event instanceof ShopBuySellEvent trade && trade.getPlayer() == player) events.add(trade);
                }, fixture);

        advertising = plugin.getAdvertisingFeature();
        boolean partial = Config.autoCalculateItemAmount;
        boolean worldGuard = Config.enableWorldGuardIntegration;
        boolean confirmation = Config.confirmShopping;
        int cooldown = Config.tradeInteractionCooldownMillis;
        cleanup = () -> {
            if (bolt != null) {
                bolt.close();
                bolt = null;
            }
            if (ownsAdvertisingLock) advertising.unlockPurchase(BUYER);
            Config.autoCalculateItemAmount = partial;
            Config.enableWorldGuardIntegration = worldGuard;
            Config.confirmShopping = confirmation;
            Config.tradeInteractionCooldownMillis = cooldown;
            HandlerList.unregisterAll(observer);
        };
        // Isolated fixture only, no connected players. Keep the synthetic permission
        // adapter in force until both JDBC callbacks have completed.
        Config.enableWorldGuardIntegration = false;
        Config.confirmShopping = false;
        Config.tradeInteractionCooldownMillis = 0;
        Inventory stock = Objects.requireNonNull(shop.getInventory());
        ItemStack item = shop.getProduct().getItemStack();
        int amount = shop.getProduct().getAmount();
        ItemStack[] originalStock = snapshot(stock);
        int originalCount = Utils.getAmount(stock, item);
        require(originalCount >= amount, "Enough authoritative stock for the positive trade");
        String world = shop.getLocation().getWorld().getName();
        double originalBuyerBalance = economy.getBalance(player, world);
        double originalOwnerBalance = economy.getBalance(shop.getVendor(), world);
        fund(economy, player, world, shop.getBuyPrice() * 4 + 100);
        fund(economy, shop.getVendor(), world, shop.getSellPrice() * 4 + 100);
        double buyerBefore = economy.getBalance(player, world);
        double ownerBefore = economy.getBalance(shop.getVendor(), world);

        if (extended && bolt != null) {
            Config.confirmShopping = true;
            try {
                privateStockQuotes(plugin, shop, Material.CHEST, false);
                privateStockQuotes(plugin, shop, Material.BARREL, false);
                privateStockQuotes(plugin, shop, Material.CHEST, true);
            } finally {
                Config.confirmShopping = false;
            }
            balance(economy, player, world, buyerBefore, "Quotes never debit the customer");
            balance(economy, shop.getVendor(), world, ownerBefore, "Quotes never credit the vendor");
            fixture.getLogger().info("BOLT_CONTAINER_PASS chest,barrel,both-halves buy,sell quotes");
        }
        interact(handler, player, shop, true);
        interact(handler, player, shop, true); // Rapid duplicate cannot queue a second settlement.
        settled(() -> {
            assertEvent(0, ShopBuySellEvent.Type.BUY, shop, amount, shop.getBuyPrice());
            require(Utils.getAmount(stock, item) == originalCount - amount, "Buy removes exact matching stock");
            require(Utils.getAmount(inventory, item) == amount, "Buy delivers exact component-rich product");
            require(total(inventory) == amount, "Buy does not deliver extra items");
            balance(economy, player, world, buyerBefore - shop.getBuyPrice(), "Buy debits the customer");
            balance(economy, shop.getVendor(), world, ownerBefore + shop.getBuyPrice(), "Buy credits the owner");
            require(economy.getBalance(player, world) + economy.getBalance(shop.getVendor(), world)
                    == buyerBefore + ownerBefore, "Buy conserves combined balances");
            require(nonProductContentsEqual(originalStock, snapshot(stock), item), "Buy preserves unrelated metadata stock");

            interact(handler, player, shop, false);
            settled(() -> {
                assertEvent(1, ShopBuySellEvent.Type.SELL, shop, amount, shop.getSellPrice());
                require(Utils.getAmount(inventory, item) == 0 && total(inventory) == 0, "Sell consumes only delivered items");
                require(Arrays.equals(originalStock, snapshot(stock)), "Buy/sell round trip restores exact stock naturally");
                double buyerAfter = buyerBefore - shop.getBuyPrice() + shop.getSellPrice();
                double ownerAfter = ownerBefore + shop.getBuyPrice() - shop.getSellPrice();
                balance(economy, player, world, buyerAfter, "Sell credits the customer");
                balance(economy, shop.getVendor(), world, ownerAfter, "Sell debits the owner");
                require(economy.getBalance(player, world) + economy.getBalance(shop.getVendor(), world)
                        == buyerBefore + ownerBefore, "Sell conserves combined balances");

                // Full inventory denial must reach the real failure path, with no event,
                // money movement, or item mutation. The offhand is included in capacity.
                for (int i = 0; i < 36; i++) backing.setItem(i, new ItemStack(Material.BARRIER, 64));
                backing.setItem(40, new ItemStack(Material.BARRIER, 64));
                ItemStack[] fullInventory = snapshot(inventory);
                messages.clear();
                interact(handler, player, shop, true);
                require(messages.contains(ShopMessages.shortage(plugin.getLanguageManager().getMessageRegistry(),
                        Message.NOT_ENOUGH_INVENTORY_SPACE, Config.autoCalculateItemAmount ? 1 : amount, 0,
                        shop.getProduct().getLocalizedName())), "Full inventory reaches the intended denial");
                require(events.size() == 2, "Full inventory creates no trade event");
                require(Arrays.equals(fullInventory, snapshot(inventory)), "Full inventory denial leaves customer inventory intact");
                require(Arrays.equals(originalStock, snapshot(stock)), "Full inventory denial leaves stock intact");
                balance(economy, player, world, buyerAfter, "Full inventory denial leaves customer balance intact");
                balance(economy, shop.getVendor(), world, ownerAfter, "Full inventory denial leaves owner balance intact");
                backing.clear();

                // Remove only the fixture's matching stock as negative-test setup.
                // Always undo that setup; never reset a failed positive transaction.
                try {
                    for (int i = 0; i < stock.getSize(); i++) {
                        if (Utils.isItemSimilar(stock.getItem(i), item)) stock.setItem(i, null);
                    }
                    ItemStack[] unavailable = snapshot(stock);
                    messages.clear();
                    interact(handler, player, shop, true);
                    require(messages.contains(ShopMessages.shortage(plugin.getLanguageManager().getMessageRegistry(),
                            Message.OUT_OF_STOCK, Config.autoCalculateItemAmount ? 1 : amount, 0,
                            shop.getProduct().getLocalizedName())), "Empty stock reaches the intended denial");
                    require(events.size() == 2, "Empty stock creates no trade event");
                    require(Arrays.equals(unavailable, snapshot(stock)), "Empty stock denial preserves remaining metadata items");
                    require(total(inventory) == 0, "Empty stock cannot deliver an item");
                    balance(economy, player, world, buyerAfter, "Empty stock denial leaves customer balance intact");
                    balance(economy, shop.getVendor(), world, ownerAfter, "Empty stock denial leaves owner balance intact");
                } finally {
                    stock.setContents(originalStock);
                }
                require(Arrays.equals(originalStock, snapshot(stock)), "Negative stock setup is fully restored");

                Runnable finish = () -> {
                    // Explicit fixture funding/compensation happens only after all trade
                    // assertions pass, and is verified separately from trade correctness.
                    restoreBalance(economy, player, world, originalBuyerBalance);
                    restoreBalance(economy, shop.getVendor(), world, originalOwnerBalance);
                    fixture.getLogger().info("COPPER_TRADE_PASS shopId=" + shop.getID()
                            + " material=" + shop.getLocation().getBlock().getType()
                            + " buy=" + shop.getBuyPrice() + " sell=" + shop.getSellPrice()
                            + " amount=" + amount + " successfulEvents=2 negatives=full-inventory,empty-stock"
                            + " boundary=synthetic-player actual=registered-handler,CMI,Vault,Bukkit-inventories");
                    cleanup.run();
                    done.accept(assertions);
                };
                if (extended) adversarial(player, shop, inventory, stock, originalStock, economy, world,
                        buyerAfter, ownerAfter, 0, finish);
                else finish.run();
            });
        });
    }

    private void adversarial(Player player, Shop shop, Inventory bag, Inventory stock, ItemStack[] expected,
                             Economy vault, String world, double buyer, double owner, int step, Runnable finish) {
        if (step == (bolt == null ? 9 : 10)) {
            if (bolt != null) fixture.getLogger().info("BOLT_TRADE_PASS private buy,sell,lock-replacement");
            fixture.getLogger().info("TRADE_PROTECTION_PASS rapid,cancel,permission,death,reload,write-failure,"
                    + "world-change,advertising-lock,reconnect,distance");
            partialTrade(player, shop, bag, stock, expected, vault, world, buyer, owner, finish);
            return;
        }
        int before = events.size();
        interact(handler, player, shop, true);
        switch (step) {
            case 0 -> cancel = true;
            case 1 -> revoke = true;
            case 2 -> dead = true;
            case 3 -> handler.invalidateTradeConfirmations();
            case 4 -> rejectWrite = true;
            case 5 -> handler.onWorldChange(new org.bukkit.event.player.PlayerChangedWorldEvent(player, player.getWorld()));
            case 6 -> {
                ownsAdvertisingLock = advertising.tryLockPurchase(BUYER);
                require(ownsAdvertisingLock, "Use the real advertising escrow lock while the trade is reserved");
            }
            case 7 -> handler.onPlayerQuit(new org.bukkit.event.player.PlayerQuitEvent(player,
                    net.kyori.adventure.text.Component.empty(),
                    org.bukkit.event.player.PlayerQuitEvent.QuitReason.DISCONNECTED));
            case 8 -> distant = true;
            case 9 -> bolt.replaceLock();
        }
        settled(() -> {
            cancel = revoke = dead = rejectWrite = distant = false;
            if (ownsAdvertisingLock) {
                advertising.unlockPurchase(BUYER);
                ownsAdvertisingLock = false;
            }
            require(events.size() == before + (step == 0 || step == 4 ? 1 : 0), "Event count at boundary " + step);
            if (step == 0) require(events.get(before).isCancelled(), "External listener veto was delivered");
            require(Arrays.equals(expected, snapshot(stock)) && total(bag) == 0, "Exact stock and inventory at boundary " + step);
            balance(vault, player, world, buyer, "Customer unchanged at boundary " + step);
            balance(vault, shop.getVendor(), world, owner, "Vendor unchanged at boundary " + step);
            adversarial(player, shop, bag, stock, expected, vault, world, buyer, owner, step + 1, finish);
        });
    }

    private void partialTrade(Player player, Shop shop, Inventory bag, Inventory stock, ItemStack[] expected,
                              Economy vault, String world, double buyer, double owner, Runnable finish) {
        Config.autoCalculateItemAmount = true;
        Config.confirmShopping = true;
        sneaking = true;
        bag.setItem(40, ItemStack.of(Material.COPPER_AXE));
        require(Utils.hasAxeInHand(player), "A copper axe in the offhand is recognized");
        bag.setItem(40, null);
        // A single item of a two-item bundle remains. Only the offhand can accept it.
        ItemStack single = expected[0].asQuantity(1);
        stock.setItem(0, single.clone());
        for (int i = 0; i < 36; i++) bag.setItem(i, ItemStack.of(Material.BARRIER, 64));
        ItemStack[] full = snapshot(bag);
        int before = events.size();
        messages.clear();
        interact(handler, player, shop, true);
        require(!handler.hasPendingTrade(BUYER) && events.size() == before, "First partial quote only confirms");
        require(messages.stream().anyMatch(line -> line.contains("1x") && line.contains(vault.format(6.75))
                && line.contains("right-click") && line.contains("60")), "Partial buy quote displays amount, total, control and time");
        interact(handler, player, shop, true);
        settled(() -> {
            assertEvent(before, ShopBuySellEvent.Type.BUY, shop, 1, 6.75);
            require(single.equals(bag.getItem(40)) && stock.getItem(0) == null, "Exact partial delivery to offhand");
            balance(vault, player, world, buyer - 6.75, "Partial debit");
            balance(vault, shop.getVendor(), world, owner + 6.75, "Partial credit");
            messages.clear();
            interact(handler, player, shop, false);
            require(!handler.hasPendingTrade(BUYER), "Partial sale also requires confirmation");
            require(messages.stream().anyMatch(line -> line.contains("1x") && line.contains(vault.format(2.125))
                    && line.contains("left-click") && line.contains("60")), "Partial sale quote uses the final payout");
            interact(handler, player, shop, false);
            settled(() -> {
                assertEvent(before + 1, ShopBuySellEvent.Type.SELL, shop, 1, 2.125);
                balance(vault, player, world, buyer - 4.625, "Exact three-decimal CMI payout");
                balance(vault, shop.getVendor(), world, owner + 4.625, "Exact three-decimal vendor debit");
                require(Arrays.equals(full, snapshot(bag)) && single.equals(stock.getItem(0)),
                        "Offhand sale preserves all other slots");
                for (int i = 0; i < 36; i++) bag.setItem(i, null);
                stock.setItem(0, expected[0].clone());
                require(Arrays.equals(expected, snapshot(stock)), "Partial test setup restored");
                fixture.getLogger().info("PARTIAL_TRADE_PASS stack=true amount=1 buy=6.75 sell=2.125 offhand=true");
                finish.run();
            });
        });
    }

    private void cacheAccount(UUID uuid, String name) {
        // Read the local cache directly, so a missing fixture record never triggers
        // username resolution, network identity lookups, or offline player loading.
        var manager = CMI.getInstance().getPlayerManager();
        CMIUser user = manager.getAllUsers().get(uuid);
        if (user == null) {
            user = new CMIUser(uuid);
            user.setName(name);
            user.setFakeAccount(true);
            manager.addUser(user);
        }
        require(user.getUniqueId().equals(uuid) && user.getName(false).equals(name)
                && user.isFakeAccount(), "The real CMI cache contains the expected synthetic UUID account");
        require(manager.getAllUsers().get(uuid) == user, "CMI account is cached before Vault access");
    }

    /** Extra quote-only shops in two empty blocks of the loaded disposable fixture chunk. */
    private void privateStockQuotes(ShopChest plugin, Shop original, Material material, boolean paired) {
        Block first = original.getLocation().clone().add(2, 0, 3).getBlock();
        Block second = first.getRelative(BlockFace.EAST);
        var index = plugin.getShopUtils();
        for (Block block : List.of(first, second)) {
            require(block.getType() == Material.AIR && index.getShop(block.getLocation()) == null,
                    "Quote fixture uses only empty blocks");
        }
        var shop = new Shop(Integer.MAX_VALUE, plugin, original.getVendor(),
                new ShopProduct(ItemStack.of(Material.DIAMOND), 1), first.getLocation(), 5, 2, Shop.ShopType.NORMAL);
        var inventory = playerInventory(Bukkit.createInventory(null, 45));
        inventory.setItem(0, ItemStack.of(Material.DIAMOND, 2));
        var player = player(shop, inventory);
        try {
            if (paired) {
                half(first, Chest.Type.LEFT);
                half(second, Chest.Type.RIGHT);
            } else {
                first.setType(material, false);
            }
            var stock = Objects.requireNonNull(shop.getInventory());
            require(stock.getSize() == (paired ? 54 : 27), "Expected actual container size");
            stock.setItem(0, ItemStack.of(Material.DIAMOND, 3));
            index.addShop(shop, false);
            var privateLock = new CopperLifecycleSmokeBolt(shop, handler);
            try {
                var before = snapshot(stock);
                var bag = snapshot(inventory);
                for (Block clicked : paired ? List.of(first, second) : List.of(first)) {
                    require(index.getShop(clicked.getLocation()) == shop, "Both halves identify the same shop");
                    for (Action action : List.of(Action.RIGHT_CLICK_BLOCK, Action.LEFT_CLICK_BLOCK)) {
                        messages.clear();
                        privateLock.click(new PlayerInteractEvent(player, action, null, clicked, BlockFace.UP,
                                EquipmentSlot.HAND));
                        String control = action == Action.RIGHT_CLICK_BLOCK ? "right-click" : "left-click";
                        require(messages.size() == 1 && messages.get(0).toLowerCase(java.util.Locale.ROOT).contains(control)
                                && messages.get(0).contains("60"), "Expected one private " + material + " quote " + control);
                        require(!handler.hasPendingTrade(BUYER) && events.isEmpty()
                                && Arrays.equals(before, snapshot(stock)) && Arrays.equals(bag, snapshot(inventory)),
                                "Quotes cannot initiate delivery or move stock");
                    }
                }
            } finally {
                privateLock.close();
                stock.clear();
            }
        } finally {
            index.removeShop(shop, false);
            first.setType(Material.AIR, false);
            if (paired) second.setType(Material.AIR, false);
            messages.clear();
        }
    }

    private void half(Block block, Chest.Type type) {
        Chest data = (Chest) Material.CHEST.createBlockData();
        data.setFacing(BlockFace.NORTH);
        data.setType(type);
        block.setBlockData(data, false);
    }

    private ShopInteractListener registeredHandler(ShopChest plugin) {
        Set<ShopInteractListener> handlers = new LinkedHashSet<>();
        for (RegisteredListener registration : HandlerList.getRegisteredListeners(plugin)) {
            if (registration.getListener() instanceof ShopInteractListener handler) handlers.add(handler);
        }
        require(handlers.size() == 1, "Use the one registered ShopChest interaction listener");
        return handlers.iterator().next();
    }

    private void interact(ShopInteractListener handler, Player player, Shop shop, boolean buy) {
        boolean rightClick = buy != Config.invertMouseButtons;
        PlayerInteractEvent event = new PlayerInteractEvent(player,
                rightClick ? Action.RIGHT_CLICK_BLOCK : Action.LEFT_CLICK_BLOCK,
                null, shop.getLocation().getBlock(), BlockFace.UP, EquipmentSlot.HAND);
        if (bolt == null) handler.onPlayerInteract(event);
        else bolt.click(event);
        require(event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY, "ShopChest consumed the interaction");
    }

    private void assertEvent(int index, ShopBuySellEvent.Type type, Shop shop, int amount, double price) {
        require(events.size() == index + 1, "Exactly one real trade event for " + type);
        ShopBuySellEvent event = events.get(index);
        require(event.getType() == type && event.getShop() == shop && !event.isCancelled(),
                "Trade event references this same live shop and succeeds");
        require(event.getPlayer().getUniqueId().equals(BUYER), "Trade event retains authoritative customer UUID");
        require(event.getNewAmount() == amount && event.getNewPrice() == price, "Trade event uses unchanged quantity and price");
    }

    private void fund(Economy economy, OfflinePlayer player, String world, double minimum) {
        double balance = economy.getBalance(player, world);
        require(Double.isFinite(balance) && balance >= 0, "Synthetic account starts with a valid balance");
        if (balance < minimum) {
            require(economy.depositPlayer(player, world, minimum - balance).transactionSuccess(), "Fund synthetic account through Vault");
            balance(economy, player, world, minimum, "Funding amount is exact");
        }
    }

    private void restoreBalance(Economy economy, OfflinePlayer player, String world, double original) {
        double difference = original - economy.getBalance(player, world);
        EconomyResponse response = difference >= 0
                ? economy.depositPlayer(player, world, difference)
                : economy.withdrawPlayer(player, world, -difference);
        require(response.transactionSuccess(), "Explicit fixture balance compensation succeeds");
        balance(economy, player, world, original, "Fixture balance restored after successful assertions");
    }

    private void balance(Economy economy, OfflinePlayer player, String world, double expected, String context) {
        require(Math.abs(economy.getBalance(player, world) - expected) < 0.000001, context);
    }

    private Player player(Shop shop, PlayerInventory inventory) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> BUYER;
                    case "getName" -> BUYER_NAME;
                    case "getInventory" -> inventory;
                    case "getWorld" -> shop.getLocation().getWorld();
                    case "getLocation" -> {
                        if (args != null && args.length != 0) throw unsupported(method.toString());
                        yield shop.getLocation().clone().add(distant ? 40 : 0.5, 1, 1.5);
                    }
                    case "getGameMode" -> GameMode.SURVIVAL;
                    case "isSneaking" -> sneaking;
                    case "isOp" -> false;
                    case "isOnline" -> true;
                    case "isDead" -> dead;
                    case "hasPermission" -> {
                        String permission = args[0] instanceof Permission p ? p.getName() : (String) args[0];
                        yield !revoke && (permission.equals(Permissions.BUY) || permission.equals(Permissions.SELL));
                    }
                    case "sendMessage" -> {
                        if (args.length == 1 && args[0] instanceof String message) messages.add(message);
                        else throw unsupported(method.toString());
                        yield null;
                    }
                    case "updateInventory", "spawnParticle", "playSound" -> null; // Client-only feedback boundary.
                    case "hashCode" -> BUYER.hashCode();
                    case "equals" -> proxy == args[0];
                    case "toString" -> "Copper lifecycle synthetic Player [" + BUYER + "]";
                    default -> throw unsupported(method.toString());
                });
    }

    private PlayerInventory playerInventory(Inventory backing) {
        return (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getItem" -> {
                        if (!(args[0] instanceof Integer slot)) throw unsupported(method.toString());
                        yield backing.getItem(slot);
                    }
                    case "setItem" -> {
                        if (!(args[0] instanceof Integer slot)) throw unsupported(method.toString());
                        if (!rejectWrite) backing.setItem(slot, (ItemStack) args[1]);
                        yield null;
                    }
                    case "getStorageContents" -> Arrays.copyOf(backing.getContents(), 36);
                    case "getContents" -> Arrays.copyOf(backing.getContents(), 41);
                    case "getSize" -> 41;
                    case "getMaxStackSize" -> backing.getMaxStackSize();
                    case "getItemInMainHand" -> airIfEmpty(backing.getItem(0));
                    case "getItemInOffHand" -> airIfEmpty(backing.getItem(40));
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "Copper lifecycle PlayerInventory backed by Bukkit Inventory";
                    default -> throw unsupported(method.toString());
                });
    }

    private static UnsupportedOperationException unsupported(String method) {
        return new UnsupportedOperationException("Unmodelled synthetic player boundary: " + method);
    }

    private static ItemStack airIfEmpty(ItemStack item) {
        return item == null ? new ItemStack(Material.AIR) : item;
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(item -> item == null ? null : item.clone())
                .toArray(ItemStack[]::new);
    }

    private static boolean nonProductContentsEqual(ItemStack[] before, ItemStack[] after, ItemStack product) {
        for (int i = 0; i < before.length; i++) {
            if (!Utils.isItemSimilar(before[i], product) && !Objects.equals(before[i], after[i])) return false;
        }
        return true;
    }

    private static int total(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).filter(Objects::nonNull).mapToInt(ItemStack::getAmount).sum();
    }

    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new IllegalStateException("Copper trade probe: " + message);
    }
}
