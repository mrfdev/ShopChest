import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.listeners.CreativeModeListener;
import de.epiceric.shopchest.listeners.ShopInteractListener;
import de.epiceric.shopchest.utils.Permissions;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.utils.ClickType.SelectClickType;
import de.epiceric.shopchest.menu.ShopMenuController;
import de.epiceric.shopchest.menu.ShopMenuAdvertising;
import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Item;
import org.bukkit.event.Event;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Real Paper inventories and registered handlers with an explicit synthetic client boundary. */
public final class ShopMenuSmoke extends JavaPlugin {
    private static final UUID VIEWER = UUID.fromString("00000000-0000-0000-0009-01faeaf01111");
    private ShopChest shops;
    private ShopMenuController menus;
    private Player player;
    private PlayerProfile profile;
    private Inventory bottom;
    private InventoryView view;
    private ItemStack cursor = ItemStack.of(Material.AIR);
    private boolean admin;
    private int opens;
    private int assertions;
    private boolean running;
    private GameMode mode = GameMode.SURVIVAL;
    private boolean canCreate;
    private boolean canOpenOther;
    private boolean denyRestore;
    private final org.bukkit.persistence.PersistentDataContainer selectionData =
            ItemStack.of(Material.DIAMOND).getItemMeta().getPersistentDataContainer();

    @Override
    public void onEnable() {
        shops = (ShopChest) Bukkit.getPluginManager().getPlugin("ShopChest");
        menus = shops.getShopMenu();
        Objects.requireNonNull(getCommand("shopmenusmoke")).setExecutor((sender, command, label, args) -> {
            if (sender instanceof ConsoleCommandSender && !running) guarded(this::start);
            return true;
        });
    }

    private void start() {
        require(Bukkit.isPrimaryThread(), "Server thread");
        require(Bukkit.getOnlinePlayers().isEmpty(), "No connected players in disposable fixture");
        require(Bukkit.getWorlds().getFirst().getName().equals("stable-fixture"), "Disposable world only");
        running = true;
        admin = false;
        bottom = Bukkit.createInventory(null, 36);
        bottom.setItem(0, ItemStack.of(Material.DIAMOND, 17));
        profile = Bukkit.createProfile(VIEWER, ".MenuProbe");
        player = player(VIEWER);
        stockAccess();
        view = view(Bukkit.createInventory(null, 9));
        menus.openHome(player);
        require(view.getTopInventory().getSize() == 54, "Six-row menu");
        require(view.getTopInventory().getHolder(false) != null, "Server-side holder identity");
        material(0, Material.LIGHT_BLUE_STAINED_GLASS_PANE, "Blue outside border");
        material(8, Material.LIGHT_BLUE_STAINED_GLASS_PANE, "Blue top right border");
        material(18, Material.LIGHT_BLUE_STAINED_GLASS_PANE, "Blue left border");
        material(26, Material.LIGHT_BLUE_STAINED_GLASS_PANE, "Blue right border");
        material(45, Material.PLAYER_HEAD, "Player footer");
        require(((SkullMeta) view.getTopInventory().getItem(45).getItemMeta()).getPlayerProfile() == null,
                "Missing cached skin leaves head without a resolvable owner profile");
        String textures = Base64.getEncoder().encodeToString(("{\"textures\":{\"SKIN\":{\"url\":"
                + "\"https://textures.minecraft.net/texture/" + "1".repeat(64) + "\"}}}")
                .getBytes(StandardCharsets.UTF_8));
        ProfileProperty skin = new ProfileProperty("textures", textures);
        profile.setProperty(skin);
        menus.openHome(player);
        PlayerProfile attached = ((SkullMeta) view.getTopInventory().getItem(45).getItemMeta()).getPlayerProfile();
        require(attached != null && VIEWER.equals(attached.getId()) && attached.hasTextures()
                        && attached.getProperties().contains(skin),
                "Locally cached skin and actual Bedrock UUID are preserved on the footer");
        var authoredLore = view.getTopInventory().getItem(49).lore();
        tooltipWrapping(45, false);
        tooltipWrapping(49, false);
        shops.getConfig().set("gui.auto-wrap-tooltips", true);
        try {
            menus.openHome(player);
            tooltipWrapping(45, true);
            tooltipWrapping(49, true);
            require(authoredLore.equals(view.getTopInventory().getItem(49).lore()),
                    "Changing the display mode preserves the authored lore");
            PlayerProfile wrappedHead = ((SkullMeta) view.getTopInventory().getItem(45).getItemMeta()).getPlayerProfile();
            require(wrappedHead != null && VIEWER.equals(wrappedHead.getId()) && wrappedHead.getProperties().contains(skin),
                    "Changing the display mode preserves the cached head profile");
        } finally {
            shops.getConfig().set("gui.auto-wrap-tooltips", null);
        }
        profile.clearProperties();
        menus.openHome(player);
        require(((SkullMeta) view.getTopInventory().getItem(45).getItemMeta()).getPlayerProfile() == null,
                "A later page without cached skin returns to the generic head");
        tooltipWrapping(49, false);
        material(49, Material.BOOK, "Help footer");
        material(52, Material.NETHER_STAR, "Server menu footer");
        material(53, Material.BARRIER, "Close footer");
        require(view.getTopInventory().getItem(40) == null
                || view.getTopInventory().getItem(40).getType() != Material.COMMAND_BLOCK,
                "Admin entry hidden from ordinary players");
        ItemStack[] before = snapshot(bottom);
        Inventory top = view.getTopInventory();
        ItemStack[] topBefore = snapshot(top);
        for (ClickType type : ClickType.values()) {
            for (int slot : new int[]{0, 54, -999}) {
                InventoryClickEvent click = new InventoryClickEvent(view,
                        slot == -999 ? InventoryType.SlotType.OUTSIDE : InventoryType.SlotType.CONTAINER,
                        slot, type, InventoryAction.UNKNOWN, type == ClickType.NUMBER_KEY ? 0 : -1);
                dispatch(click);
                require(click.isCancelled(), "Cancel " + type + " at " + slot);
            }
        }
        InventoryDragEvent drag = new InventoryDragEvent(view, ItemStack.of(Material.DIAMOND),
                ItemStack.of(Material.DIAMOND, 3), false,
                Map.of(10, ItemStack.of(Material.DIAMOND), 54, ItemStack.of(Material.DIAMOND)));
        dispatch(drag);
        require(drag.isCancelled(), "Cancel cross-inventory drag");
        InventoryDragEvent bottomDrag = new InventoryDragEvent(view, ItemStack.of(Material.DIAMOND),
                ItemStack.of(Material.DIAMOND, 3), true, Map.of(55, ItemStack.of(Material.DIAMOND)));
        dispatch(bottomDrag);
        require(bottomDrag.isCancelled(), "Cancel bottom-only drag during menu");
        InventoryCreativeEvent creative = new InventoryCreativeEvent(view,
                InventoryType.SlotType.CONTAINER, 10, ItemStack.of(Material.DIAMOND, 64));
        dispatch(creative);
        require(creative.isCancelled(), "Cancel creative insertion");
        PlayerSwapHandItemsEvent swap = new PlayerSwapHandItemsEvent(player,
                ItemStack.of(Material.DIAMOND), ItemStack.of(Material.EMERALD));
        dispatch(swap);
        require(swap.isCancelled(), "Cancel offhand swap while menu is open");
        Item dropped = (Item) Proxy.newProxyInstance(Item.class.getClassLoader(), new Class<?>[]{Item.class},
                (proxy, method, args) -> { throw new UnsupportedOperationException("Drop item not accessed"); });
        PlayerDropItemEvent drop = new PlayerDropItemEvent(player, dropped);
        dispatch(drop);
        require(drop.isCancelled(), "Cancel player item drop while menu is open");
        require(Arrays.equals(before, snapshot(bottom)), "Player contents preserved by handlers");
        require(Arrays.equals(topBefore, snapshot(top)), "Menu icons preserved by handlers");
        int opened = opens;
        cursor = ItemStack.of(Material.DIAMOND);
        dispatch(left(49));
        cursor = ItemStack.of(Material.AIR);
        InventoryView originalView = view;
        view = view(top, player(UUID.fromString("10000000-0000-0000-0000-000000004444")));
        dispatch(left(49));
        view = originalView;
        InventoryClickEvent cancelled = left(49);
        cancelled.setCancelled(true);
        dispatch(cancelled);
        later(() -> {
            require(opens == opened, "Cancelled, filled-cursor and foreign-viewer clicks do not act");
            deferredClose();
        });
    }

    private void deferredClose() {
        int opened = opens;
        InventoryClickEvent click = left(49);
        dispatch(click);
        require(click.isCancelled(), "Navigation cancels item movement");
        require(opens == opened, "Navigation deferred until after event");
        player.closeInventory();
        later(() -> {
            require(opens == opened, "Close invalidates deferred navigation");
            menus.openHome(player);
            int start = opens;
            dispatch(left(49));
            dispatch(left(49));
            later(() -> {
                require(opens == start + 1, "Rapid clicks execute one navigation");
                adminAndQuit();
            });
        });
    }

    private void adminAndQuit() {
        admin = true;
        menus.openHome(player);
        material(40, Material.COMMAND_BLOCK, "Admin entry visible with staff permission");
        admin = false;
        int beforeRevocationClick = opens;
        dispatch(left(40));
        later(() -> {
            require(opens == beforeRevocationClick, "Revoked permission cannot open staff page");
            menus.openHome(player);
            int opened = opens;
            dispatch(left(49));
            dispatch(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
            later(() -> {
                require(opens == opened, "Quit invalidates deferred navigation");
                menus.openHome(player);
                dispatch(left(49));
                int worldChangeOpens = opens;
                dispatch(new PlayerChangedWorldEvent(player, Bukkit.getWorlds().getFirst()));
                later(() -> {
                    require(opens == worldChangeOpens, "World change invalidates deferred navigation");
                    reloadInvalidation();
                });
            });
        });
    }

    private void reloadInvalidation() {
        menus.openHome(player);
        InventoryView stale = view;
        menus.invalidate();
        require(view != stale, "Reload invalidation closes menu");
        InventoryClickEvent click = new InventoryClickEvent(stale,
                InventoryType.SlotType.CONTAINER, 49, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        dispatch(click);
        require(click.isCancelled(), "Retired menu stays read-only");
        int after = opens;
        later(() -> {
            require(opens == after, "Retired session cannot reopen");
            persistedPages();
        });
    }

    private void persistedPages() {
        menus.openOverview(player, 1);
        awaitItem(19, Material.SHULKER_BOX, 200, () -> {
            material(13, Material.COMPARATOR, "Persisted owner shop overview populated");
            dispatch(left(19));
            later(() -> {
                material(13, Material.SHULKER_BOX, "Owner details show actual product material");
                material(32, Material.ARMOR_STAND, "Owner orientation control appears");
                menus.openSettings(player);
                awaitItem(10, Material.NAME_TAG, 200, () -> {
                    material(12, Material.WRITABLE_BOOK, "Persisted description field appears");
                    menus.openRecent(player, 1);
                    awaitItem(13, Material.CLOCK, 200, () -> {
                        ItemStack refresh = view.getTopInventory().getItem(10);
                        require(refresh != null, "Transaction query completed with refresh control");
                        var tooltip = refresh.getData(DataComponentTypes.TOOLTIP_DISPLAY);
                        require(tooltip != null && !tooltip.splitLines() && !tooltip.hideTooltip(),
                                "ShopChest menu keeps authored tooltip lines visible");
                        new ShopMenuAdvertising(shops, menus).open(player);
                        awaitItem(10, Material.PAPER, 200, () -> {
                            material(12, Material.CLOCK, "Advertising queue state loaded");
                            require(view.getTopInventory().getItem(14) != null, "Advertising eligibility state loaded");
                            menus.invalidate();
                            creativeSelection();
                        });
                    });
                });
            });
        });
    }

    private void stockAccess() {
        Shop shop = shops.getShopUtils().getShops().stream()
                .filter(s -> !VIEWER.equals(s.getVendor().getUniqueId())).findFirst().orElseThrow();
        Inventory top = Objects.requireNonNull(shop.getInventory());
        var before = snapshot(top);
        view = view(top);
        canOpenOther = true;
        var allowed = new InventoryOpenEvent(view);
        dispatchGuard(allowed, ShopInteractListener.class);
        require(!allowed.isCancelled(), "Authorized staff can open a saved shop");
        canOpenOther = false;
        var denied = new InventoryOpenEvent(view);
        dispatchGuard(denied, ShopInteractListener.class);
        require(denied.isCancelled(), "Revoked staff cannot reopen stock");
        for (ClickType type : new ClickType[]{ClickType.LEFT, ClickType.SHIFT_LEFT,
                ClickType.NUMBER_KEY, ClickType.SWAP_OFFHAND, ClickType.DOUBLE_CLICK, ClickType.DROP}) {
            var click = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, 0,
                    type, InventoryAction.UNKNOWN, type == ClickType.NUMBER_KEY ? 0 : -1);
            dispatchGuard(click, ShopInteractListener.class);
            require(click.isCancelled(), "Existing shop view must reject " + type + " after revocation");
        }
        var drag = new InventoryDragEvent(view, ItemStack.of(Material.DIAMOND),
                ItemStack.of(Material.DIAMOND, 2), false, Map.of(0, ItemStack.of(Material.DIAMOND)));
        dispatchGuard(drag, ShopInteractListener.class);
        require(drag.isCancelled() && Arrays.equals(before, snapshot(top)), "Revoked viewer cannot drag into stock");
    }

    private void creativeSelection() {
        ItemStack[] unchanged = snapshot(bottom);
        view = view(Bukkit.createInventory(null, 9));
        var selection = new SelectClickType(GameMode.SURVIVAL, 1, 5, 0, Shop.ShopType.NORMAL);
        de.epiceric.shopchest.utils.ClickType.setPlayerClickType(player, selection);
        mode = GameMode.CREATIVE;
        canCreate = true;
        PlayerSwapHandItemsEvent swap = new PlayerSwapHandItemsEvent(player,
                ItemStack.of(Material.DIAMOND), ItemStack.of(Material.EMERALD));
        dispatchCreative(swap);
        require(swap.isCancelled(), "Selection blocks offhand swaps");
        InventoryCreativeEvent click = new InventoryCreativeEvent(view,
                InventoryType.SlotType.CONTAINER, 0, ItemStack.of(Material.DIAMOND));
        dispatchCreative(click);
        require(click.isCancelled() && mode == GameMode.CREATIVE && selection.getItem() == null,
                "Selection cancels insertion and waits until the next tick");
        canCreate = false;
        later(() -> {
            require(mode == GameMode.SURVIVAL && selection.getItem() == null
                    && de.epiceric.shopchest.utils.ClickType.getPlayerClickType(player) == null,
                    "Lost permission restores mode without accepting an item");
            canCreate = true;
            mode = GameMode.CREATIVE;
            de.epiceric.shopchest.utils.ClickType.setPlayerClickType(player, selection);
            dispatchCreative(new InventoryCreativeEvent(view, InventoryType.SlotType.CONTAINER, 0,
                    ItemStack.of(Material.DIAMOND)));
            view = view(Bukkit.createInventory(null, 9));
            later(() -> {
                require(mode == GameMode.SURVIVAL && selection.getItem() == null, "A stale view cannot select a product");
                mode = GameMode.CREATIVE;
                de.epiceric.shopchest.utils.ClickType.setPlayerClickType(player, selection);
                dispatchCreative(new InventoryCloseEvent(view));
                require(mode == GameMode.SURVIVAL && de.epiceric.shopchest.utils.ClickType.getPlayerClickType(player) == null,
                        "Closing the selector restores the original mode");
                var origin = new org.bukkit.NamespacedKey(shops, "selector_origin");
                var string = org.bukkit.persistence.PersistentDataType.STRING;
                de.epiceric.shopchest.utils.ClickType.setPlayerClickType(player, selection);
                mode = GameMode.CREATIVE;
                denyRestore = true;
                dispatchCreative(new InventoryCloseEvent(view));
                require(mode == GameMode.CREATIVE && selection.isEnding()
                        && de.epiceric.shopchest.utils.ClickType.getPlayerClickType(player) == selection
                        && "SURVIVAL".equals(selectionData.get(origin, string)), "Veto preserves the guard and original mode");
                var blockedSwap = new PlayerSwapHandItemsEvent(player, ItemStack.of(Material.DIAMOND), ItemStack.of(Material.EMERALD));
                dispatchCreative(blockedSwap);
                require(blockedSwap.isCancelled(), "Vetoed reset cannot allow inventory changes");
                denyRestore = false;
                de.epiceric.shopchest.utils.ClickType.restoreOnJoin(player);
                require(mode == GameMode.SURVIVAL && !selectionData.has(origin)
                        && de.epiceric.shopchest.utils.ClickType.getPlayerClickType(player) == null, "Rejoin restores guarded mode");
                require(Arrays.equals(unchanged, snapshot(bottom)), "No items created while selecting");
                canCreate = false;
                running = false;
                getLogger().info("SHOP_MENU_SMOKE_PASS assertions=" + assertions
                        + " stockAccess=open,revocation,clicks,drag creativeSelection=permission,swap,stale,close,reset-veto,rejoin"
                        + " real=Paper-inventories-events-and-repositories synthetic=Player-and-InventoryView");
            });
        });
    }

    private void dispatchCreative(Event event) {
        dispatchGuard(event, CreativeModeListener.class);
    }

    private void dispatchGuard(Event event, Class<? extends org.bukkit.event.Listener> listener) {
        for (var registration : event.getHandlers().getRegisteredListeners()) {
            if (registration.getPlugin() == shops && listener.isInstance(registration.getListener())) {
                try { registration.callEvent(event); }
                catch (Exception failure) { throw new IllegalStateException(failure); }
            }
        }
    }

    private void awaitItem(int slot, Material expected, int ticks, Runnable completion) {
        ItemStack item = view.getTopInventory().getItem(slot);
        if (item != null && item.getType() == expected) {
            completion.run();
            return;
        }
        require(ticks > 0, "Timed out waiting for populated menu slot " + slot + " " + expected);
        Bukkit.getScheduler().runTaskLater(this,
                () -> guarded(() -> awaitItem(slot, expected, ticks - 1, completion)), 1L);
    }

    private InventoryClickEvent left(int slot) {
        return new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, slot,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
    }

    private void dispatch(Event event) {
        for (var registration : event.getHandlers().getRegisteredListeners()) {
            if (registration.getPlugin() == shops && registration.getListener() == menus) {
                try { registration.callEvent(event); }
                catch (Exception failure) { throw new IllegalStateException(failure); }
            }
        }
    }

    private Player player(UUID id) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "getName" -> ".MenuProbe";
                    case "getPlayer" -> proxy;
                    case "getServer" -> Bukkit.getServer();
                    case "getPlayerProfile" -> id.equals(VIEWER) ? profile.clone() : Bukkit.createProfile(id, ".MenuProbe");
                    case "getWorld" -> Bukkit.getWorlds().getFirst();
                    case "getLocation" -> Bukkit.getWorlds().getFirst().getSpawnLocation();
                    case "getGameMode" -> mode;
                    case "setGameMode" -> { if (!denyRestore) mode = (GameMode) args[0]; yield null; }
                    case "getPersistentDataContainer" -> selectionData;
                    case "isOnline", "isValid" -> true;
                    case "isDead", "isOp" -> false;
                    case "getEffectivePermissions" -> Set.of();
                    case "hasPermission" -> {
                        String permission = args[0] instanceof Permission p ? p.getName() : (String) args[0];
                        yield Set.of("shopchest.profile", "shopchest.recent", "shopchest.search", "shopchest.advertise").contains(permission)
                                || admin && permission.startsWith("shopchest.admin")
                                || canOpenOther && permission.equals(Permissions.OPEN_OTHER)
                                || canCreate && permission.equals("shopchest.create.buy");
                    }
                    case "getItemOnCursor" -> cursor;
                    case "getOpenInventory" -> view;
                    case "openInventory" -> {
                        if (view != null) dispatch(new InventoryCloseEvent(view));
                        view = view((Inventory) args[0]);
                        opens++;
                        yield view;
                    }
                    case "closeInventory" -> {
                        if (view != null) dispatch(new InventoryCloseEvent(view));
                        view = view(Bukkit.createInventory(null, 9));
                        yield null;
                    }
                    case "sendMessage", "sendActionBar", "updateInventory", "playSound" -> null;
                    case "hashCode" -> id.hashCode();
                    case "equals" -> proxy == args[0];
                    case "toString" -> "Synthetic menu player";
                    default -> throw new UnsupportedOperationException("Synthetic menu player: " + method);
                });
    }

    private InventoryView view(Inventory top) {
        return view(top, player);
    }

    private InventoryView view(Inventory top, Player viewer) {
        return (InventoryView) Proxy.newProxyInstance(InventoryView.class.getClassLoader(),
                new Class<?>[]{InventoryView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getTopInventory" -> top;
                    case "getBottomInventory" -> bottom;
                    case "getPlayer" -> viewer;
                    case "getType" -> InventoryType.CHEST;
                    case "getTitle", "getOriginalTitle" -> "Synthetic view";
                    case "getCursor" -> cursor;
                    case "countSlots" -> top.getSize() + bottom.getSize();
                    case "convertSlot" -> (int) args[0] < top.getSize() ? (int) args[0] : (int) args[0] - top.getSize();
                    case "getInventory" -> (int) args[0] < 0 ? null : (int) args[0] < top.getSize() ? top : bottom;
                    case "getSlotType" -> (int) args[0] < 0 ? InventoryType.SlotType.OUTSIDE : InventoryType.SlotType.CONTAINER;
                    case "getItem" -> (int) args[0] < 0 ? null : (int) args[0] < top.getSize()
                            ? top.getItem((int) args[0]) : bottom.getItem((int) args[0] - top.getSize());
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "Synthetic menu view";
                    default -> throw new UnsupportedOperationException("Synthetic menu view: " + method);
                });
    }

    private void tooltipWrapping(int slot, boolean wraps) {
        var item = Objects.requireNonNull(view.getTopInventory().getItem(slot));
        var tooltip = item.getData(DataComponentTypes.TOOLTIP_DISPLAY);
        require((tooltip == null || tooltip.splitLines()) == wraps && (tooltip == null || !tooltip.hideTooltip()),
                "Menu tooltip remains visible with auto-wrap=" + wraps + " in slot " + slot);
    }

    private void material(int slot, Material material, String message) {
        ItemStack item = view.getTopInventory().getItem(slot);
        require(item != null && item.getType() == material, message);
    }
    private ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
    }
    private void later(Runnable action) { Bukkit.getScheduler().runTaskLater(this, () -> guarded(action), 2L); }
    private void guarded(Runnable action) {
        try { action.run(); }
        catch (Throwable failure) {
            running = false;
            menus.invalidate();
            getLogger().log(java.util.logging.Level.SEVERE, "SHOP_MENU_SMOKE_FAIL", failure);
        }
    }
    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
}
