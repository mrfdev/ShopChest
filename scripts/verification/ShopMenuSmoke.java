import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.catalog.MaterialKeyResolver;
import de.epiceric.shopchest.catalog.ProductVariant;
import de.epiceric.shopchest.catalog.RuntimeCatalogueEntry;
import de.epiceric.shopchest.catalog.ShopSearchRequestParser;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.utils.ClickType.CreateClickType;
import org.bukkit.inventory.PlayerInventory;
import de.epiceric.shopchest.listeners.CreativeModeListener;
import de.epiceric.shopchest.listeners.ShopInteractListener;
import de.epiceric.shopchest.utils.Permissions;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.utils.Callback;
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
import java.util.List;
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
    private boolean canSearch = true;
    private boolean canReadHistory = true;
    private boolean canCreate;
    private double initialFee;
    private boolean testingDraft;
    private boolean bothOffers;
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
            discovery();
        });
    }

    private void discovery() {
        ItemStack book = ItemStack.of(Material.ENCHANTED_BOOK);
        book.editMeta(org.bukkit.inventory.meta.EnchantmentStorageMeta.class,
                meta -> meta.addStoredEnchant(org.bukkit.enchantments.Enchantment.MENDING, 1, true));
        require(ProductVariant.from(book).summary().equals("Mending I"), "Stored enchantment projection");
        ItemStack potion = ItemStack.of(Material.POTION);
        potion.editMeta(org.bukkit.inventory.meta.PotionMeta.class,
                meta -> meta.setBasePotionType(org.bukkit.potion.PotionType.STRONG_SWIFTNESS));
        ItemStack privatePotion = potion.clone();
        privatePotion.editPersistentDataContainer(data -> data.set(new org.bukkit.NamespacedKey(this, "private"),
                org.bukkit.persistence.PersistentDataType.STRING, "private-synthetic-token"));
        var entry = new RuntimeCatalogueEntry(1, VIEWER, privatePotion, 1, 5, 2, player.getLocation(), true);
        require(entry.variant().summary().equals("Speed II (1:30)"), "Potion summary excludes private data");
        var parser = new ShopSearchRequestParser(new MaterialKeyResolver());
        var held = parser.parse(java.util.List.of("sell", "held")).orElseThrow();
        require(entry.matches(held, privatePotion.clone()) && !entry.matches(held, potion),
                "Exact held item respects third-party metadata");
        require(entry.matches(parser.parse(java.util.List.of("category:potions", "effect:speed:2", "duration:90"))
                .orElseThrow(), null), "Potion filters match the actual effect");
        var before = snapshot(bottom);
        dispatch(left(33));
        later(() -> {
            material(11, Material.LIME_DYE, "Discover defaults to buy");
            material(22, Material.ITEM_FRAME, "Held search available");
            dispatch(left(15));
            later(() -> {
                material(15, Material.LIME_DYE, "Switch to customer sale");
                dispatch(left(24));
                later(() -> {
                    material(19, Material.COMPASS, "All categories");
                    material(24, Material.POTION, "Potions");
                    dispatch(left(46));
                    later(() -> {
                        material(15, Material.LIME_DYE, "Back preserves direction");
                        dispatch(left(22));
                        canSearch = false;
                        later(() -> {
                            material(22, Material.GRAY_DYE, "Held search rechecks access");
                            canSearch = true;
                            require(Arrays.equals(before, snapshot(bottom)), "Discover preserves items");
                            menus.openHome(player);
                            deferredClose();
                        });
                    });
                });
            });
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
        dispatch(left(40));
        later(() -> {
            material(20, Material.CLOCK, "Staff player history is available");
            material(24, Material.WRITABLE_BOOK, "Staff receipt tool is available");
            menus.openHome(player);
            revokedAdmin();
        });
    }

    private void revokedAdmin() {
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
            ownerDashboard();
        });
    }

    private void ownerDashboard() {
        menus.openHome(player);
        material(20, Material.WRITABLE_BOOK, "Dashboard shortcut");
        dispatch(left(20));
        awaitItem(38, Material.WRITABLE_BOOK, 200, () -> {
            material(19, Material.PAPER, "Today summary");
            material(21, Material.LIME_DYE, "Seven days selected by default");
            material(23, Material.PAPER, "Thirty days offered");
            dispatch(left(23));
            later(() -> {
                material(23, Material.LIME_DYE, "Thirty-day period selected");
                material(29, Material.EMERALD, "Sales summary");
                material(31, Material.GOLD_INGOT, "Purchases summary");
                material(33, Material.NAME_TAG, "Top item summary");
                dispatch(left(19));
                canReadHistory = false;
                later(() -> {
                    material(20, Material.WRITABLE_BOOK, "Revoked history permission returns home");
                    menus.openDashboard(player);
                    material(31, Material.GRAY_DYE, "Financial activity stays private");
                    canReadHistory = true;
                    menus.openAttention(player);
                    awaitItem(19, Material.SHULKER_BOX, 200, this::conflictingRecord);
                });
            });
        });
    }

    private void conflictingRecord() {
        var registry = shops.getShopUtils();
        var original = registry.getShops().stream().filter(shop -> VIEWER.equals(shop.getVendor().getUniqueId()))
                .findFirst().orElseThrow();
        Inventory inventory = original.getInventory();
        var before = snapshot(inventory);
        var replacement = new Shop(900001, shops, original.getVendor(), original.getProduct(),
                original.getLocation().clone(), 5, 2, Shop.ShopType.NORMAL);
        // Keep the persisted owner row and temporarily give its block to a different active ID.
        registry.addShop(replacement, false);
        menus.openAttention(player);
        awaitItem(19, Material.PAPER, 200, () -> {
            var meta = view.getTopInventory().getItem(19).getItemMeta();
            var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
            require(plain.serialize(meta.displayName()).equals("Record conflict (#" + original.getID() + ")"),
                    "Inactive ID replaces the product icon");
            var lore = meta.lore().stream().map(plain::serialize).toList();
            require(lore.contains("Shop #900001 uses this container.")
                    && lore.stream().noneMatch(line -> line.contains("Out of stock") || line.contains("Restock")
                    || line.contains("Click to view") || line.contains("Complete bundles")), "No borrowed stock or action");
            int opened = opens;
            var click = left(19);
            dispatch(click);
            later(() -> {
                require(click.isCancelled() && opens == opened && registry.getShop(original.getLocation()) == replacement,
                        "Conflicting saved row cannot open or change the active shop");
                require(Arrays.equals(before, snapshot(inventory)), "Conflicting record left the stock alone");
                registry.addShop(original, false);
                persistedPages();
            });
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
                dispatch(left(10));
                later(() -> {
                    material(32, Material.ARMOR_STAND, "Refresh stays on details");
                    material(40, Material.CLOCK, "Shop history shortcut");
                    dispatch(left(40));
                    awaitItem(13, Material.CLOCK, 200, () -> {
                        material(31, Material.PAPER, "No unrelated transactions in per-shop history");
                        dispatch(left(46));
                        later(() -> {
                            material(32, Material.ARMOR_STAND, "History returns to the same shop");
                            dispatch(left(46));
                            awaitItem(19, Material.SHULKER_BOX, 200, this::settingsAndHistory);
                        });
                    });
                });
            });
        });
    }

    private void settingsAndHistory() {
        menus.openSettings(player);
        awaitItem(10, Material.NAME_TAG, 200, () -> {
            material(12, Material.WRITABLE_BOOK, "Persisted description field appears");
            new FeaturedProbe().begin();
        });
    }

    /** Drive the real deferred menu handler, compare-and-set write and reload with three normal shops. */
    private final class FeaturedProbe {
        private final List<Shop> temporary = new java.util.ArrayList<>();
        private List<Integer> original;
        private List<Integer> ids;

        void begin() {
            shops.getStorefrontRepository().findFeatured(VIEWER, checked(saved -> {
                original = saved;
                add(Material.ENCHANTED_BOOK);
            }));
        }

        void add(Material material) {
            var world = Bukkit.getWorlds().getFirst();
            var at = new org.bukkit.Location(world, 3 + temporary.size() * 3, 101, 12);
            require(world.getName().equals("stable-fixture") && Bukkit.getOnlinePlayers().isEmpty()
                    && world.isChunkLoaded(0, 0) && at.getBlock().getType().isAir(), "Fresh menu fixture only");
            at.getBlock().setType(Material.BARREL, false);
            var product = ItemStack.of(material);
            if (material == Material.ENCHANTED_BOOK) product.editMeta(org.bukkit.inventory.meta.EnchantmentStorageMeta.class,
                    meta -> meta.addStoredEnchant(org.bukkit.enchantments.Enchantment.MENDING, 1, true));
            else product.editMeta(org.bukkit.inventory.meta.PotionMeta.class,
                    meta -> meta.setBasePotionType(org.bukkit.potion.PotionType.STRONG_SWIFTNESS));
            var shop = new Shop(shops, Bukkit.getOfflinePlayer(VIEWER), new ShopProduct(product), at, 5, 2, Shop.ShopType.NORMAL);
            require(shop.create(true), "Create temporary featured shop");
            temporary.add(shop);
            shops.getShopUtils().addShop(shop, true, checked(id -> {
                require(id > 0, "Persisted featured shop");
                if (temporary.size() == 1) add(Material.POTION);
                else {
                    shops.getPublicCatalogue().refresh();
                    awaitCatalogue(200);
                }
            }));
        }

        void awaitCatalogue(int attempts) {
            ids = shops.getPublicCatalogue().ownerEntries(VIEWER).stream()
                    .map(RuntimeCatalogueEntry::shopId).sorted().toList();
            if (ids.size() != 3) {
                require(attempts > 0, "All three owner listings were indexed");
                later(() -> awaitCatalogue(attempts - 1));
                return;
            }
            shops.getStorefrontRepository().replaceFeatured(VIEWER, ids, checked(done -> {
                dispatch(left(22));
                later(() -> awaitItem(16, Material.GOLD_INGOT, 200, this::promoteThird));
            }));
        }

        void promoteThird() {
            material(20, Material.ENCHANTED_BOOK, "Selected book");
            material(21, Material.POTION, "Selected potion");
            for (int slot : List.of(20, 21)) {
                var lore = view.getTopInventory().getItem(slot).getItemMeta().lore();
                require(lore != null && lore.toString().contains(slot == 20 ? "Mending I" : "Speed II (1:30)"),
                        "Featured variant visible without native hover");
            }
            InventoryView previous = view;
            dispatch(left(16));
            dispatch(left(16));
            awaitReopen(previous, 200, () -> {
                var promoted = List.of(ids.get(2), ids.get(0), ids.get(1));
                shops.getStorefrontRepository().findFeatured(VIEWER, checked(saved -> {
                    require(promoted.equals(saved), "Move third to primary once and retain order");
                    // Change the saved order behind the open menu. The stale gold button must not overwrite it.
                    shops.getStorefrontRepository().replaceFeatured(VIEWER, ids, checked(done -> stale()));
                }));
            });
        }

        void stale() {
            InventoryView previous = view;
            dispatch(left(16));
            awaitReopen(previous, 200, () -> shops.getStorefrontRepository().findFeatured(VIEWER, checked(saved -> {
                require(ids.equals(saved), "Stale primary click rejected");
                shops.getStorefrontRepository().replaceFeatured(VIEWER, original, checked(done -> cleanup()));
            })));
        }

        void awaitReopen(InventoryView previous, int attempts, Runnable next) {
            if (previous != view) {
                awaitItem(16, Material.GOLD_INGOT, 200, next);
                return;
            }
            require(attempts > 0, "Featured menu refreshed after save");
            later(() -> awaitReopen(previous, attempts - 1, next));
        }

        void cleanup() {
            if (temporary.isEmpty()) {
                shops.getPublicCatalogue().refresh();
                history();
                return;
            }
            var shop = temporary.removeLast();
            shops.getShopUtils().removeShop(shop, true, checked(done -> {
                shop.getLocation().getBlock().setType(Material.AIR, false);
                cleanup();
            }));
        }

        <T> Callback<T> checked(java.util.function.Consumer<T> next) {
            return new Callback<>(shops) {
                @Override public void onResult(T value) { guarded(() -> next.accept(value)); }
                @Override public void onError(Throwable error) { guarded(() -> { throw new IllegalStateException(error); }); }
            };
        }
    }

    private void history() {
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
                creationDraft();
            });
        });
    }

    private void creationDraft() {
        initialFee = Config.shopCreationPriceNormal;
        testingDraft = true;
        Config.shopCreationPriceNormal = 0;
        canCreate = true;
        menus.openHome(player);
        material(22, Material.CRAFTING_TABLE, "Create from the dashboard");
        dispatch(left(22));
        later(() -> {
            material(13, Material.DIAMOND, "Sample comes from hand");
            material(32, Material.GRAY_DYE, "Two disabled offers cannot continue");
            material(24, Material.GRAY_DYE, "Missing sell permission respected");
            answer(20, "8", () -> answer(22, "NaN", () -> {
                material(32, Material.GRAY_DYE, "Invalid price leaves draft unchanged");
                answer(22, "40", () -> answer(20, "cancel", this::checkFeeChange));
            }));
        });
    }

    @SuppressWarnings("deprecation")
    private void answer(int slot, String value, Runnable done) {
        dispatch(left(slot));
        later(() -> {
            var chat = new org.bukkit.event.player.AsyncPlayerChatEvent(false, player, value, new java.util.HashSet<>());
            dispatchGuard(chat, org.bukkit.event.Listener.class);
            require(chat.isCancelled(), "Menu response stays private");
            later(done);
        });
    }

    private void checkFeeChange() {
        material(32, Material.LIME_DYE, "Valid offer unlocks container selection");
        Config.shopCreationPriceNormal = 1;
        dispatch(left(32));
        later(() -> {
            require(selection() == null, "A changed fee must be reviewed again");
            material(40, Material.PAPER, "Updated fee warning");
            Config.shopCreationPriceNormal = 0;
            dispatch(left(32));
            later(() -> {
                canCreate = false;
                dispatch(left(32));
                later(() -> {
                    require(selection() == null, "Revoked create permission prevents selection");
                    material(32, Material.GRAY_DYE, "Rejected draft remains open for correction");
                    canCreate = true;
                    shops.getShopCommand().executeMenuAction(player, "create");
                    answer(22, "40", this::checkSampleChange);
                });
            });
        });
    }

    private void checkSampleChange() {
        var original = bottom.getItem(0).clone();
        var changed = original.clone();
        changed.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Another variant")));
        bottom.setItem(0, changed);
        dispatch(left(32));
        later(() -> {
            require(selection() == null && changed.equals(bottom.getItem(0)), "A changed exact variant cannot be substituted");
            bottom.setItem(0, null);
            menus.openCreation(player);
            material(22, Material.ITEM_FRAME, "Empty hand gives instructions without entering Creative");
            require(mode == GameMode.SURVIVAL && selection() == null, "No temporary mode or selection");
            bottom.setItem(0, original);
            bothOffers = true;
            menus.openHelp(player);
            dispatch(left(10));
            later(() -> answer(20, "8", () -> answer(22, "40", () -> answer(24, "20", this::confirmDraft))));
        });
    }

    private void confirmDraft() {
        dispatch(left(32));
        dispatch(left(32));
        later(() -> {
            require(selection() instanceof CreateClickType, "One guided creation selected");
            var creation = (CreateClickType) selection();
            require(creation.getProduct().getAmount() == 8 && creation.getBuyPrice() == 40
                    && creation.getSellPrice() == 20 && creation.getShopType() == Shop.ShopType.NORMAL,
                    "Exact two-way draft follows the normal command path");
            require(bottom.getItem(0).getAmount() == 17 && creation.getProduct().getItemStack().isSimilar(bottom.getItem(0)),
                    "Exact sample preserved");
            Config.shopCreationPriceNormal = 1;
            require(!creation.feeUnchanged(), "Stale container selection cannot accept a new fee");
            de.epiceric.shopchest.utils.ClickType.removePlayerClickType(player);
            Config.shopCreationPriceNormal = initialFee;
            testingDraft = false;
            bothOffers = false;
            canCreate = false;
            creativeSelection();
        });
    }

    private de.epiceric.shopchest.utils.ClickType selection() {
        return de.epiceric.shopchest.utils.ClickType.getPlayerClickType(player);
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
                        + " discovery=directions,categories,permission,held,variants"
                        + " owner=dashboard,periods,history,permissions stockConflict=label,inert,unchanged featured=variants,primary,order,stale"
                        + " guided=private,fees,permissions,variant,repeat,back stockAccess=open,revocation,clicks,drag creativeSelection=permission,swap,stale,close,reset-veto,rejoin"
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
        var inventory = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getItemInMainHand" -> Objects.requireNonNullElseGet(bottom.getItem(0), () -> ItemStack.of(Material.AIR));
                    case "getItemInOffHand" -> ItemStack.of(Material.AIR);
                    default -> throw new UnsupportedOperationException("Menu sample inventory: " + method);
                });
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "getInventory" -> inventory;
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
                        yield Set.of("shopchest.profile", "shopchest.advertise").contains(permission)
                                || canReadHistory && permission.equals(Permissions.RECENT)
                                || canSearch && permission.equals(Permissions.SEARCH)
                                || admin && permission.startsWith("shopchest.admin")
                                || canOpenOther && permission.equals(Permissions.OPEN_OTHER)
                                || canCreate && (permission.equals("shopchest.create.buy")
                                    || bothOffers && permission.equals("shopchest.create.sell"));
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
            if (testingDraft) Config.shopCreationPriceNormal = initialFee;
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
