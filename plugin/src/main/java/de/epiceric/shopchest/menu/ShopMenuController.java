package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.catalog.ShopSearchRequest.Category;
import de.epiceric.shopchest.catalog.ShopSearchRequest.Direction;
import de.epiceric.shopchest.display.HologramTextFormatter;
import de.epiceric.shopchest.event.ShopsLoadedEvent;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopDisplayOrientation;
import de.epiceric.shopchest.sql.RecentTransaction;
import de.epiceric.shopchest.sql.RecentTransactionPage;
import de.epiceric.shopchest.utils.Callback;
import de.epiceric.shopchest.utils.ClickType.EditClickType;
import de.epiceric.shopchest.utils.Permissions;
import de.epiceric.shopchest.utils.ShopEditOperation;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Player-facing navigation over existing shop services; menu items never enter player inventories. */
public final class ShopMenuController implements Listener {
    private final ShopChest plugin;
    private final Map<UUID, OpenPage> sessions = new HashMap<>();
    private final ShopMenuSettings settings;
    private final ShopMenuAdvertising advertising;
    private final ShopMenuAdmin admin;
    private final ShopMenuDashboard dashboard;
    private final LowStockReminders reminders;

    public ShopMenuController(ShopChest plugin) {
        this.plugin = plugin;
        this.settings = new ShopMenuSettings(plugin, this);
        this.advertising = new ShopMenuAdvertising(plugin, this);
        this.admin = new ShopMenuAdmin(plugin, this);
        this.dashboard = new ShopMenuDashboard(plugin, this);
        this.reminders = new LowStockReminders(plugin);
    }

    /** /shops menu inspects a nearby targeted shop, otherwise opens the dashboard. */
    public void open(Player player) {
        Block target = player.getTargetBlockExact(5);
        Shop shop = target == null ? null : plugin.getShopUtils().getShop(target.getLocation());
        if (shop == null) openHome(player); else openShop(player, shop);
    }

    public MenuSession page(Player player, String title) {
        settings.cancelInput(player);
        MenuSession page = new MenuSession(player, title, plugin.getConfig().getBoolean("gui.auto-wrap-tooltips"));
        page.playerHead(player, this::openHome);
        page.button(46, Material.ARROW, "Back to your dashboard", List.of(), this::openHome);
        page.button(49, Material.BOOK, "Help and navigation", List.of("Learn about shops and this menu"), this::openHelp);
        page.button(52, Material.NETHER_STAR, "Server menu", List.of("Return to /menu"), viewer -> {
            viewer.closeInventory();
            viewer.performCommand("menu");
        });
        page.button(53, Material.BARRIER, "Close", List.of("Close the shop menu"), Player::closeInventory);
        return page;
    }

    public void show(Player player, MenuSession page) {
        if (!plugin.isEnabled() || !player.isOnline() || !player.getUniqueId().equals(page.ownerId())) return;
        // Publish first: the close event for the previous inventory cannot invalidate its replacement.
        sessions.put(player.getUniqueId(), new OpenPage(player, page));
        player.openInventory(page.getInventory());
        if (player.getOpenInventory().getTopInventory() != page.getInventory()) {
            sessions.remove(player.getUniqueId(), new OpenPage(player, page));
        }
    }

    public boolean isCurrent(Player player, MenuSession page) {
        OpenPage open = sessions.get(player.getUniqueId());
        return plugin.isEnabled() && player.isOnline() && open != null && open.page == page
                && player.getUniqueId().equals(page.ownerId())
                && player.getOpenInventory().getTopInventory() == page.getInventory();
    }

    public void openCreation(Player player) {
        settings.creation.open(player);
    }

    public void openHome(Player player) {
        MenuSession page = page(player, "Your shops");
        page.button(20, Material.WRITABLE_BOOK, "Owner dashboard", List.of(
                "Active shops, bundles and restock needs", "Sales, spending and best-selling item"), dashboard::open);
        page.button(22, Material.CRAFTING_TABLE, "Create a shop", List.of(
                "Hold the product you want to trade.", "Click to choose quantities and prices.",
                "Review the fee before you select a container."), this::openCreation);
        page.button(11, Material.CHEST, "My shops", List.of("Browse all your shops", "Stock, prices and container health"),
                viewer -> openOverview(viewer, 1));
        page.button(13, Material.COMPARATOR, "Needs attention", List.of("Low stock, full or blocked shops", "Unloaded chunks are shown as unchecked"),
                viewer -> openOverview(viewer, 1, true));
        if (player.hasPermission(Permissions.RECENT)) {
            page.button(15, Material.CLOCK, "Recent sales and trades", List.of("Your shop sales and purchases", "Includes your own customer transactions"),
                    viewer -> openRecent(viewer, 1));
        } else {
            page.item(15, Material.CLOCK, "Recent sales and trades", List.of("You do not have access to transaction history"));
        }
        if (player.hasPermission(Permissions.PROFILE)) {
            page.button(29, Material.NAME_TAG, "Storefront settings", List.of("Title, description, advertisement and visibility", "See which settings are already set"), settings::open);
        } else {
            page.item(29, Material.NAME_TAG, "Storefront settings", List.of("You do not have permission to edit your profile"));
        }
        if (player.hasPermission(Permissions.ADVERTISE)) {
            page.button(31, Material.SUNFLOWER, "Advertisements", List.of("Eligibility, passes and pending requests", "Preview before you purchase or queue"), advertising::open);
        } else {
            page.item(31, Material.SUNFLOWER, "Advertisements", List.of("Advertising is not available to your account"));
        }
        page.button(33, Material.COMPASS, "Discover shops", List.of("Buy from or sell to player shops.", "Search a product or browse by category."), this::openDiscovery);
        if (isAdministrator(player)) {
            page.button(40, Material.COMMAND_BLOCK, "Administration", List.of("Staff tools and shop management"), admin::open);
        }
        show(player, page);
    }

    public void openOverview(Player player, int requestedPage) {
        openOverview(player, requestedPage, false);
    }

    void promptStaffLookup(Player player, boolean receipt) {
        settings.promptStaffLookup(player, receipt, () -> admin.open(player));
    }

    public void openSettings(Player player) {
        settings.open(player);
    }

    public void openAttention(Player player) {
        openOverview(player, 1, true);
    }

    public void openDashboard(Player player) {
        dashboard.open(player);
    }

    private void openOverview(Player player, int requestedPage, boolean attentionOnly) {
        MenuSession loading = page(player, attentionOnly ? "Shops needing attention" : "My shops");
        loading.item(22, Material.CLOCK, "Loading your shops", List.of("Reading saved shop records"));
        show(player, loading);
        loadRows(player, loading, rows -> {
            long unchecked = rows.stream().filter(row -> row.stock.state() == ShopMenuStock.State.UNCHECKED).count();
            long attention = rows.stream().filter(ShopRow::needsAttention).count();
            long conflicts = rows.stream().filter(row -> row.stock.state() == ShopMenuStock.State.SHADOWED).count();
            List<ShopRow> filtered = attentionOnly ? rows.stream().filter(ShopRow::needsAttention)
                    .sorted(Comparator.comparingInt(ShopRow::priority)).toList() : rows;
            int pages = Math.max(1, (filtered.size() + 20) / 21);
            int number = Math.max(1, Math.min(requestedPage, pages));
            MenuSession page = page(player, attentionOnly ? "Shops needing attention" : "My shops");
            page.item(13, Material.COMPARATOR, rows.size() + " saved / " + attention + " need attention",
                    List.of(unchecked + " unchecked in unloaded chunks", conflicts + " conflicting records",
                            "Page " + number + " of " + pages, "Click a shop for its details"));
            page.button(10, Material.CLOCK, "Refresh", List.of("Check current stock and saved shops"),
                    viewer -> openOverview(viewer, number, attentionOnly));
            page.button(16, Material.HOPPER, attentionOnly ? "Show all shops" : "Show only needs attention", List.of(),
                    viewer -> openOverview(viewer, 1, !attentionOnly));
            int start = (number - 1) * 21;
            for (int index = start; index < Math.min(start + 21, filtered.size()); index++) {
                ShopRow row = filtered.get(index);
                List<String> lore = shopLore(row.shop, row.stock, true);
                int slot = MenuSession.CONTENT_SLOTS[7 + index - start];
                if (row.stock.state() == ShopMenuStock.State.SHADOWED) {
                    lore.add(0, productName(row.shop));
                    page.item(slot, Material.PAPER, "Record conflict (#" + row.shop.getID() + ")", lore);
                    continue;
                }
                lore.add("Click to view this shop");
                page.button(slot, productMaterial(row.shop),
                        productName(row.shop) + " (#" + row.shop.getID() + ")", lore,
                        viewer -> openShop(viewer, row.shop, back -> openOverview(back, number, attentionOnly)));
            }
            if (rows.isEmpty()) {
                page.button(31, Material.CRAFTING_TABLE, "Create your first shop",
                        List.of("Hold your product.", "Click to choose quantities and prices."), ShopMenuController.this::openCreation);
            } else if (filtered.isEmpty()) {
                page.item(31, Material.PAPER, unchecked > 0 ? "Some shops are still unchecked" : "No shops need attention",
                        unchecked > 0 ? List.of("Visit the shops and use Refresh.", "Unloaded stock is unknown.")
                                : List.of("All saved shops were checked."));
            }
            paginate(page, number, pages, next -> openOverview(player, next, attentionOnly));
            show(player, page);
        });
    }

    /** Inspect loaded containers in bounded batches. Closing the page immediately stops further work. */
    void loadRows(Player player, MenuSession loading, Consumer<List<ShopRow>> done) {
        plugin.getShopUtils().getShops(player, new Callback<Collection<Shop>>(plugin) {
            @Override public void onResult(Collection<Shop> result) {
                if (!isCurrent(player, loading)) return;
                var shops = result.stream().filter(shop -> player.getUniqueId().equals(shop.getVendor().getUniqueId()))
                        .sorted(Comparator.comparingInt(Shop::getID)).iterator();
                var rows = new ArrayList<ShopRow>();
                new org.bukkit.scheduler.BukkitRunnable() {
                    @Override public void run() {
                        if (!isCurrent(player, loading)) { cancel(); return; }
                        long started = System.nanoTime();
                        int checked = 0;
                        while (shops.hasNext() && checked < 25 && (checked == 0 || System.nanoTime() - started < 3_000_000L)) {
                            Shop shop = shops.next();
                            try {
                                rows.add(new ShopRow(shop, ShopMenuStock.inspect(plugin, shop)));
                            } catch (RuntimeException badShop) {
                                plugin.debug(badShop);
                                rows.add(new ShopRow(shop, ShopMenuStock.unknown(ShopMenuStock.State.UNAVAILABLE)));
                            }
                            checked++;
                        }
                        if (!shops.hasNext()) {
                            cancel();
                            done.accept(List.copyOf(rows));
                        }
                    }
                }.runTaskTimer(plugin, 0L, 1L);
            }

            @Override public void onError(Throwable error) {
                loadError(player, loading, "Your shops could not be loaded.");
            }
        });
    }

    public void openShop(Player player, Shop snapshot) {
        openShop(player, snapshot, null);
    }

    private void openShop(Player player, Shop snapshot, Consumer<Player> returnToList) {
        Shop active = snapshot.getLocation() == null ? null : plugin.getShopUtils().getShop(snapshot.getLocation());
        if (active != null && active.getID() != snapshot.getID()) {
            player.sendMessage(Component.text("This shop has changed. Refresh your shop list.", NamedTextColor.RED));
            if (returnToList == null) openHome(player); else returnToList.accept(player);
            return;
        }
        Shop shop = active == null ? snapshot : active;
        boolean owner = player.getUniqueId().equals(shop.getVendor().getUniqueId());
        // An unloaded private snapshot is only returned by the owner's own database query.
        if (active == null && !owner) {
            openHome(player);
            return;
        }
        ShopMenuStock stock = ShopMenuStock.inspect(plugin, shop);
        MenuSession page = page(player, owner ? "Your shop details" : "Shop details");
        if (returnToList != null) {
            page.button(46, Material.ARROW, "Back to your shop list", List.of("Return to the same page and filter."), returnToList);
        }
        Consumer<Player> reopen = viewer -> openShop(viewer, shop, returnToList);
        page.item(13, productMaterial(shop), productName(shop), shopLore(shop, stock, owner));
        page.item(11, Material.EMERALD, "Customers pay", List.of(price(shop.getBuyPrice()), "Per bundle of " + shop.getProduct().getAmount()));
        page.item(15, Material.GOLD_INGOT, "Customers receive", List.of(price(shop.getSellPrice()), "Per bundle of " + shop.getProduct().getAmount()));
        page.button(10, Material.CLOCK, "Refresh", List.of("Check this shop again"), reopen);
        if (player.hasPermission(Permissions.PROFILE)) {
            page.button(22, Material.NAME_TAG, owner ? "Your storefront settings" : "View owner's storefront",
                    List.of("Title, description and public shop listings"), viewer -> {
                        if (owner) settings.open(viewer); else {
                            viewer.closeInventory();
                            plugin.getShopCommand().showStorefrontProfile(viewer, shop.getVendor().getUniqueId());
                        }
                    });
        }
        boolean editable = owner && active != null && (shop.getShopType() != Shop.ShopType.ADMIN || player.hasPermission(Permissions.CREATE_ADMIN));
        if (editable) {
            page.button(28, Material.EMERALD, "Set what customers pay", List.of("Current: " + price(shop.getBuyPrice()), "Enter 0 to disable this direction"),
                    viewer -> settings.editShopTerms(viewer, shop, "buy", () -> reopen.accept(viewer)));
            page.button(29, Material.GOLD_INGOT, "Set what customers receive", List.of("Current: " + price(shop.getSellPrice()), "Enter 0 to disable this direction"),
                    viewer -> settings.editShopTerms(viewer, shop, "sell", () -> reopen.accept(viewer)));
            page.button(30, Material.CHEST, "Set bundle amount", List.of("Current: " + shop.getProduct().getAmount(), "Existing trade rules and permissions apply"),
                    viewer -> settings.editShopTerms(viewer, shop, "amount", () -> reopen.accept(viewer)));
            page.button(32, Material.ARMOR_STAND, "Hologram orientation", List.of("Face you, choose a direction or reset"),
                    viewer -> openOrientation(viewer, shop, reopen));
            if (player.hasPermission(Permissions.PROFILE)) page.button(33, Material.NETHER_STAR, "Manage featured listings",
                    List.of("Choose up to three shops for your storefront"), viewer -> settings.openFeatured(viewer, 1));
        } else if (owner) {
            page.item(31, Material.GRAY_DYE, "Shop controls unavailable",
                    List.of("Visit this shop's loaded chunk to edit it.", "Admin shops also require admin creation permission."));
        } else {
            page.item(31, Material.BOOK, "Shopping at this container", List.of("Close this menu to trade at the shop.", "Only the owner can change its settings."));
        }
        if (owner && shop.getShopType() == Shop.ShopType.NORMAL && shop.getID() > 0
                && player.hasPermission(Permissions.RECENT)) {
            page.button(40, Material.CLOCK, "History for shop #" + shop.getID(),
                    List.of("View customer purchases and sales here."), viewer -> openRecent(viewer, 1, shop.getID(), reopen));
        }
        show(player, page);
    }

    private void openOrientation(Player player, Shop shop, Consumer<Player> reopen) {
        if (editableShop(player, shop) == null) return;
        MenuSession page = page(player, "Hologram orientation");
        ShopDisplayOrientation[] directions = ShopDisplayOrientation.values();
        String[] labels = {"Automatic / reset", "Face me", "North", "South", "East", "West"};
        int[] slots = {20, 22, 24, 29, 31, 33};
        for (int index = 0; index < directions.length; index++) {
            ShopDisplayOrientation direction = directions[index];
            page.button(slots[index], Material.COMPASS, labels[index], List.of("Applies to this shop's display"), viewer -> {
                Shop current = editableShop(viewer, shop);
                if (current == null) return;
                if (direction == ShopDisplayOrientation.FACE_ME
                        && !viewer.getWorld().equals(current.getLocation().getWorld())) {
                    viewer.sendMessage(Component.text("Visit this shop's world before choosing Face me.", NamedTextColor.RED));
                    return;
                }
                plugin.getShopCommand().editShopAfterSelected(viewer, current,
                        new EditClickType(new ShopEditOperation.Holograms(direction)));
                reopen.accept(viewer);
            });
        }
        page.button(46, Material.ARROW, "Back to shop details", List.of(), reopen);
        show(player, page);
    }

    private Shop editableShop(Player player, Shop snapshot) {
        Shop current = plugin.getShopUtils().getShop(snapshot.getLocation());
        if (current == null || current.getID() != snapshot.getID()
                || !player.getUniqueId().equals(current.getVendor().getUniqueId())
                || (current.getShopType() == Shop.ShopType.ADMIN && !player.hasPermission(Permissions.CREATE_ADMIN))) {
            player.sendMessage(Component.text("This shop can no longer be edited here. Refresh your shops.", NamedTextColor.RED));
            openHome(player);
            return null;
        }
        return current;
    }

    public void openRecent(Player player, int requestedPage) {
        openRecent(player, requestedPage, null, this::openHome);
    }

    private void openRecent(Player player, int requestedPage, Integer shopId, Consumer<Player> back) {
        if (!player.hasPermission(Permissions.RECENT)) { openHome(player); return; }
        String title = shopId == null ? "Recent sales and trades" : "History for shop #" + shopId;
        MenuSession loading = page(player, title);
        loading.item(22, Material.CLOCK, "Loading transactions", List.of(title));
        show(player, loading);
        plugin.getShopDatabase().getRecentTransactions(player.getUniqueId(), shopId, requestedPage, 21,
                new Callback<RecentTransactionPage>(plugin) {
                    @Override public void onResult(RecentTransactionPage result) {
                        if (!isCurrent(player, loading) || !player.hasPermission(Permissions.RECENT)) return;
                        MenuSession page = page(player, title);
                        if (shopId != null) page.button(46, Material.ARROW, "Back to shop details", List.of(), back);
                        page.item(13, Material.CLOCK, result.totalEntries() + " recorded transactions", List.of(
                                "Page " + result.page() + " of " + result.pageCount(),
                                Config.enableEconomyLog ? "Newest transactions first" : "Logging is disabled; only older records appear"));
                        for (int index = 0; index < result.entries().size(); index++) {
                            RecentTransaction transaction = result.entries().get(index);
                            double delta = transaction.moneyDelta(player.getUniqueId());
                            String perspective = switch (transaction.perspective(player.getUniqueId())) {
                                case SHOP_SOLD -> "Your shop sold";
                                case SHOP_BOUGHT -> "Your shop bought";
                                case PLAYER_BOUGHT -> "You bought";
                                case PLAYER_SOLD -> "You sold";
                                case UNRELATED -> "Transaction";
                            };
                            page.item(MenuSession.CONTENT_SLOTS[7 + index], delta >= 0 ? Material.EMERALD : Material.GOLD_NUGGET,
                                    perspective + " " + transaction.amount() + "x " + clean(transaction.productName(), 36),
                                    List.of("With: " + clean(transaction.counterparty(player.getUniqueId()), 24),
                                            "Total: " + (delta >= 0 ? "+" : "-") + money(Math.abs(delta)),
                                            "Shop #" + transaction.shopId(), clean(transaction.timestamp(), 40)));
                        }
                        if (result.entries().isEmpty()) page.item(31, Material.PAPER, "No transactions recorded", List.of("Completed trades will appear here when logging is enabled."));
                        page.button(10, Material.CLOCK, "Refresh", List.of(), viewer -> openRecent(viewer, result.page(), shopId, back));
                        paginate(page, result.page(), result.pageCount(), next -> openRecent(player, next, shopId, back));
                        show(player, page);
                    }
                    @Override public void onError(Throwable error) { loadError(player, loading, "Transaction history could not be loaded."); }
                });
    }

    public void openHelp(Player player) {
        MenuSession page = page(player, "Shop menu help");
        page.button(10, Material.CHEST, "Create a shop", List.of("Hold the product and set bundle prices.",
                "Click for guided creation, or use", "/" + Config.mainCommandName + " create <amount> <buy> <sell>",
                "A price of 0 disables that offer."), this::openCreation);
        page.item(12, Material.EMERALD, "Trade and restock", List.of("Buy: the customer pays and receives items.", "Sell: the customer supplies items and gets paid.", "Keep a full bundle of matching items in stock.", "Leave space when buying items from customers."));
        page.item(14, Material.NAME_TAG, "Storefront settings", List.of("A storefront describes all of your shops.", "Set its title, description and advertisement.", "Visibility and featured listings affect discovery.", "Shop prices and stock remain authoritative."));
        page.item(16, Material.SUNFLOWER, "Advertisements", List.of("Open Advertisements to check eligibility.", "A pass permits a limited number of requests.", "Buying a pass does not itself broadcast an ad.", "Review the preview, price and queue status."));
        page.item(28, Material.COMPARATOR, "Stock and health", List.of("Out of stock means less than one full bundle.", "Full means no room for a customer-sell bundle.", "Unchecked means its chunk is unloaded.", "Use Refresh to check loaded shops again."));
        page.item(30, Material.COMPASS, "Navigation", List.of("Left-click an icon with an empty cursor.", "Your head returns to the dashboard.", "Arrows turn pages; the book opens help.", "The star returns to /menu; the barrier closes."));
        page.item(32, Material.ARMOR_STAND, "Inspect and edit", List.of("Look at a shop and use /" + Config.mainCommandName + " menu.", "Owners can edit prices, bundles and orientation.", "Other players get a read-only details page.", "Existing permissions and trade rules still apply."));
        page.button(34, Material.WRITABLE_BOOK, "All command help", List.of("Show the complete command reference in chat"), viewer -> {
            viewer.closeInventory(); viewer.performCommand(Config.mainCommandName + " help");
        });
        show(player, page);
    }

    private void openDiscovery(Player player) {
        openDiscovery(player, Direction.BUY);
    }

    void openDiscovery(Player player, Direction direction) {
        MenuSession page = page(player, "Find player shops");
        if (!player.hasPermission(Permissions.SEARCH)) {
            page.item(22, Material.GRAY_DYE, "Search unavailable", List.of("You do not have permission to search shops."));
            show(player, page);
            return;
        }
        boolean sell = direction == Direction.SELL;
        page.button(11, sell ? Material.CHEST : Material.LIME_DYE, "I want to buy",
                List.of(sell ? "Select to compare prices." : "Selected. Lowest unit prices first.",
                        "You pay the shop and receive items."), viewer -> openDiscovery(viewer, Direction.BUY));
        page.button(15, sell ? Material.LIME_DYE : Material.EMERALD, "I want to sell",
                List.of(sell ? "Selected. Highest payouts first." : "Select to compare payouts.",
                        "You supply the items. Funds are checked at trade time."), viewer -> openDiscovery(viewer, Direction.SELL));
        page.button(20, Material.SPYGLASS, "Search by name", List.of("Type the product privately in chat.",
                "Examples below show optional filters."), viewer -> settings.promptSearch(viewer, direction));
        page.button(22, Material.ITEM_FRAME, "Search held item", List.of("Match the exact item in your main hand,",
                "or off hand if your main hand is empty.", "Your sample stays with you."),
                viewer -> search(viewer, direction, "held"));
        page.button(24, Material.COMPASS, "Browse marketplace", List.of("See all categories or choose one.",
                "Only eligible public offers are listed."), viewer -> openCategories(viewer, direction));
        page.item(31, Material.BOOK, "Search examples", List.of("oak log", "enchanted_book enchant:mending",
                "potion effect:speed:2 duration:60", "Duration is the minimum in seconds.", "Results open privately in chat."));
        show(player, page);
    }

    private void openCategories(Player player, Direction direction) {
        if (!player.hasPermission(Permissions.SEARCH)) {
            openDiscovery(player, direction);
            return;
        }
        MenuSession page = page(player, direction == Direction.BUY ? "Browse to buy" : "Browse to sell");
        int slot = 19;
        for (Category category : Category.values()) {
            Material icon = switch (category) {
                case ALL -> Material.COMPASS;
                case BLOCKS -> Material.BRICKS;
                case GEAR -> Material.DIAMOND_PICKAXE;
                case FOOD -> Material.APPLE;
                case BOOKS -> Material.BOOK;
                case POTIONS -> Material.POTION;
                case OTHER -> Material.BUNDLE;
            };
            String label = category.name().charAt(0) + category.name().substring(1).toLowerCase(java.util.Locale.ROOT);
            page.button(slot++, icon, label, List.of(direction == Direction.BUY
                    ? "Compare the prices you pay." : "Compare the payouts you receive."),
                    viewer -> search(viewer, direction, category.key()));
        }
        page.button(46, Material.ARROW, "Back to Discover shops", List.of(), viewer -> openDiscovery(viewer, direction));
        show(player, page);
    }

    private void search(Player player, Direction direction, String product) {
        if (!player.hasPermission(Permissions.SEARCH)) {
            openDiscovery(player, direction);
            return;
        }
        player.closeInventory();
        plugin.getShopCommand().executeMenuAction(player, "search", direction.name(), product);
    }

    private List<String> shopLore(Shop shop, ShopMenuStock stock, boolean owner) {
        List<String> lore = new ArrayList<>();
        lore.add("Owner: " + clean(shop.getVendor().getName() == null ? "Unknown" : shop.getVendor().getName(), 24));
        lore.add("Bundle: " + shop.getProduct().getAmount() + " items");
        lore.add("Customers pay: " + price(shop.getBuyPrice()));
        lore.add("Customers receive: " + price(shop.getSellPrice()));
        lore.addAll(stock.lines());
        if (owner) {
            int bundle = shop.getProduct().getAmount();
            if (stock.state() == ShopMenuStock.State.AVAILABLE || stock.state() == ShopMenuStock.State.OUT_OF_STOCK) {
                lore.add("Complete bundles left: " + stock.completeBundles(bundle));
                if (stock.lowStock(bundle, Config.lowStockBundles)) lore.add("Restock with matching items.");
            }
            String excluded = stock.state() == ShopMenuStock.State.SHADOWED
                    ? "inactive record." : plugin.getPublicCatalogue().exclusionReason(shop);
            if (excluded != null) lore.addAll(ShopMenuText.wrap("Discovery: " + excluded));
            else if (stock.state() == ShopMenuStock.State.UNCHECKED) lore.add("Discovery: listed as unchecked.");
            else if (stock.state() == ShopMenuStock.State.UNAVAILABLE || stock.state() == ShopMenuStock.State.INCOMPATIBLE)
                lore.add("Discovery: container unavailable.");
            else {
                if (shop.getBuyPrice() <= 0) lore.add("Buy search: no customer-buy price.");
                else if (stock.state() == ShopMenuStock.State.OUT_OF_STOCK) lore.add("Buy search: restock one complete bundle.");
                if (shop.getSellPrice() <= 0) lore.add("Sell search: no payout set.");
                else if (stock.full()) lore.add("Sell search: make room for a full bundle.");
                if (stock.active(shop.getSellPrice() > 0)) lore.add("Listed for available trade directions.");
            }
            Location location = shop.getLocation();
            if (location != null) lore.add((location.isWorldLoaded() ? location.getWorld().getName() : "Unloaded world")
                    + " " + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ());
        }
        return lore;
    }

    private void paginate(MenuSession page, int number, int pages, Consumer<Integer> openPage) {
        if (number > 1) page.button(48, Material.PAPER, "Previous page", List.of("Page " + (number - 1) + " of " + pages), viewer -> openPage.accept(number - 1));
        page.button(49, Material.BOOK, "Page " + number + " of " + Math.max(1, pages), List.of("Click for menu help"), this::openHelp);
        if (number < pages) page.button(50, Material.PAPER, "Next page", List.of("Page " + (number + 1) + " of " + pages), viewer -> openPage.accept(number + 1));
    }

    private void loadError(Player player, MenuSession loading, String message) {
        if (!isCurrent(player, loading)) return;
        loading.item(22, Material.REDSTONE_BLOCK, "Unable to load", List.of(message, "Return home and try again."));
    }

    String price(double value) { return value <= 0 ? "Disabled" : money(value); }
    String money(double value) { return plugin.getEconomy() == null ? String.format(java.util.Locale.ROOT, "%.2f", value) : plugin.getEconomy().format(value); }
    private static String clean(String text, int limit) { return HologramTextFormatter.sanitizeItemName(text == null ? "" : text, limit); }
    static String productName(Shop shop) { return clean(shop.getProduct().getLocalizedName(), 48); }
    private static Material productMaterial(Shop shop) { return shop.getProduct().getItemStack().getType(); }

    public static boolean isAdministrator(Player player) {
        return player.hasPermission(Permissions.ADMIN_LIST) || player.hasPermission(Permissions.ADMIN_AUDIT)
                || player.hasPermission(Permissions.ADMIN_RECENT) || player.hasPermission(Permissions.ADMIN_TRADE)
                || player.hasPermission(Permissions.ADMIN_DEBUG) || player.hasPermission(Permissions.ADMIN_STOREFRONT)
                || player.hasPermission(Permissions.ADMIN_ADVERTISE) || player.hasPermission(Permissions.ADMIN_EXPORT)
                || player.hasPermission(Permissions.CONFIG);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof MenuSession page)) return;
        boolean cancelled = event.isCancelled();
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !isCurrent(player, page)) return;
        ItemStack cursor = event.getCursor();
        if (!MenuInteractionPolicy.mayActivate(event.getRawSlot(), top.getSize(), event.getClick(), event.getAction(),
                cursor == null || cursor.getType().isAir(), cancelled)) return;
        Consumer<Player> action = page.queueAction(event.getRawSlot());
        if (action == null) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                if (isCurrent(player, page) && player.getItemOnCursor().getType().isAir()) action.accept(player);
            } finally {
                page.finishAction();
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof MenuSession) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder(false) instanceof MenuSession page) {
            OpenPage open = sessions.get(event.getPlayer().getUniqueId());
            if (open != null && open.page == page) sessions.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (event.getPlayer().getOpenInventory().getTopInventory().getHolder(false) instanceof MenuSession) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (event.getPlayer().getOpenInventory().getTopInventory().getHolder(false) instanceof MenuSession) event.setCancelled(true);
    }

    public void requestLowStockReminder(UUID owner) {
        reminders.request(owner);
    }

    @EventHandler public void onJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        reminders.joined(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onShopsLoaded(ShopsLoadedEvent event) {
        reminders.loaded(event.getShops());
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        reminders.quit(event.getPlayer().getUniqueId());
        forget(event.getPlayer(), false);
    }
    @EventHandler public void onDeath(PlayerDeathEvent event) { forget(event.getEntity(), true); }
    @EventHandler public void onWorldChange(PlayerChangedWorldEvent event) { forget(event.getPlayer(), true); }

    private void forget(Player player, boolean close) {
        OpenPage open = sessions.remove(player.getUniqueId());
        settings.cancelInput(player);
        if (close && open != null && player.getOpenInventory().getTopInventory() == open.page.getInventory()) player.closeInventory();
    }

    public void invalidate() {
        settings.invalidate();
        reminders.invalidate();
        List<OpenPage> current = List.copyOf(sessions.values());
        sessions.clear();
        for (OpenPage open : current) {
            settings.cancelInput(open.player);
            if (open.player.getOpenInventory().getTopInventory() == open.page.getInventory()) open.player.closeInventory();
        }
    }

    public void shutdown() {
        invalidate();
        settings.shutdown();
    }

    private record OpenPage(Player player, MenuSession page) { }
    record ShopRow(Shop shop, ShopMenuStock stock) {
        int priority() {
            if (stock.state() == ShopMenuStock.State.SHADOWED) return 3;
            if (!stock.lowStock(shop.getProduct().getAmount(), Config.lowStockBundles)) return 2;
            return stock.state() == ShopMenuStock.State.OUT_OF_STOCK ? 0 : 1;
        }

        boolean needsAttention() {
            return stock.needsAttention() || stock.lowStock(shop.getProduct().getAmount(), Config.lowStockBundles);
        }
    }
}
