import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.sql.ShopAuditRecord;
import de.epiceric.shopchest.utils.Callback;
import org.bukkit.Bukkit;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Real world unload/reload regression, included only in the disposable copper fixture JAR. */
public final class CopperLifecycleSmokeWorldReload implements Listener {
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0009-01faeaf06666");
    private static final UUID VIEWER = UUID.fromString("00000000-0000-0000-0009-01faeaf06667");
    private static final int X = 2, Y = -32, Z = 211;
    private final JavaPlugin fixture;
    private final ShopChest shops;
    private final IntConsumer complete;
    private final Consumer<Throwable> failure;
    private final String worldName;
    private final List<Entity> retiredDisplays = new ArrayList<>();
    private final Set<UUID> shown = new HashSet<>();
    private final boolean originalSightMode = Config.onlyShowShopsInSight;
    private World world;
    private Player viewer;
    private Location viewerLocation;
    private ShopAuditRecord persisted;
    private int shopId, assertions, worldCycles, cancelledUnloads, delayedLoads;
    private boolean cancelUnload, active = true;

    private CopperLifecycleSmokeWorldReload(JavaPlugin fixture, ShopChest shops, String mode,
                                           IntConsumer complete, Consumer<Throwable> failure) {
        this.fixture = fixture;
        this.shops = shops;
        this.complete = complete;
        this.failure = failure;
        this.worldName = "shopchest-world-reload-" + mode + "-" + UUID.randomUUID();
    }

    public static void run(JavaPlugin fixture, ShopChest shops, String mode,
                           IntConsumer complete, Consumer<Throwable> failure) {
        CopperLifecycleSmokeWorldReload test = new CopperLifecycleSmokeWorldReload(
                fixture, shops, mode, complete, failure);
        test.guarded(test::start);
    }

    private void start() {
        require(Bukkit.getWorlds().getFirst().getName().equals("stable-fixture"),
                "Only the disposable stable-fixture server is allowed");
        require(Bukkit.getOnlinePlayers().isEmpty(), "No real players occupy the fixture");
        Bukkit.getPluginManager().registerEvents(this, fixture);
        world = loadWorld();
        require(world.setGameRule(GameRules.RANDOM_TICK_SPEED, 0), "Disable random block changes");
        loadShopChunk();
        require(at().getBlock().getType().isAir(), "Fresh fixture anchor starts empty");
        at().getBlock().setType(Material.OXIDIZED_COPPER_CHEST, false);
        ((Container) at().getBlock().getState(false)).getInventory().setItem(0, ItemStack.of(Material.MINECART));
        viewerLocation = viewAt();
        viewer = syntheticViewer();
        Shop shop = new Shop(shops, Bukkit.getOfflinePlayer(OWNER),
                new ShopProduct(ItemStack.of(Material.MINECART)), at(), 15, 0, Shop.ShopType.ADMIN);
        require(shop.create(true), "Create oxidized copper admin minecart shop");
        shops.getShopUtils().addShop(shop, true, callback(id -> {
            require(id > 0, "Shop receives a persistent identity");
            shopId = id;
            await("initial displays", this::displaysReady, 120, () -> verifyPersisted(() -> {
                verifyState();
                verifyDisplayUpdates();
                cancelledUnload(() -> cycle(1));
            }));
        }));
    }

    private World loadWorld() {
        World loaded = new WorldCreator(worldName).type(WorldType.FLAT).generateStructures(false)
                .generatorSettings("{\"layers\":[{\"block\":\"minecraft:bedrock\",\"height\":1}],\"biome\":\"minecraft:plains\"}")
                .createWorld();
        require(loaded != null, "Disposable world loads");
        return loaded;
    }

    private Location at() { return new Location(world, X, Y, Z); }

    private Location viewAt() {
        Location location = at().add(0.5, 0, 1.5);
        location.setYaw(180);
        return location;
    }

    private void loadShopChunk() {
        world.loadChunk(Math.floorDiv(X, 16), Math.floorDiv(Z, 16));
        world.setChunkForceLoaded(Math.floorDiv(X, 16), Math.floorDiv(Z, 16), true);
    }

    private Shop currentShop() {
        Shop shop = shops.getShopUtils().getShop(at());
        require(shop != null, "Shop is registered at the unchanged anchor");
        return shop;
    }

    private List<Entity> displays() {
        return world.getNearbyEntities(at().add(0.5, 2, 0.5), 1.4, 5, 1.4).stream()
                .filter(entity -> entity instanceof TextDisplay || entity instanceof ItemDisplay).toList();
    }

    private boolean displaysReady() {
        Shop shop = shops.getShopUtils().getShop(at());
        return shop != null && shop.hasHologram() && shop.hasItem()
                && shop.getHologram().exists() && shop.getItem().exists();
    }

    private void verifyState() {
        Shop shop = currentShop();
        require(shop.getID() == shopId && shop.getVendor().getUniqueId().equals(OWNER), "Original shop identity survives");
        require(shop.getShopType() == Shop.ShopType.ADMIN && shop.getBuyPrice() == 15 && shop.getSellPrice() == 0,
                "Original admin terms survive");
        require(shop.getProduct().getAmount() == 1
                && shop.getProduct().getItemStack().equals(ItemStack.of(Material.MINECART)), "Exact product survives");
        require(shop.getLocation().getWorld() == world && shop.getLocation().equals(at()),
                "Shop binds to the current World object and original coordinates");
        require(shop.getContainerLocations().equals(Set.of(at())), "Physical anchor survives");
        require(at().getBlock().getType() == Material.OXIDIZED_COPPER_CHEST, "Oxidized copper block persists");
        require(shop.getInventory().getItem(0).equals(ItemStack.of(Material.MINECART)), "Physical inventory persists");
        require(shops.getShopUtils().getShopByInventory(shop.getInventory()) == shop, "Reloaded inventory remains protected");
        require(shops.getShopUtils().getShops().stream().filter(s -> s.getID() == shopId).count() == 1,
                "Exactly one registered shop, without old-world duplicates");
        List<Entity> entities = displays();
        require(entities.size() == 2 && entities.stream().allMatch(Entity::isValid), "Exactly two valid native displays");
        require(entities.stream().filter(e -> e instanceof TextDisplay).count() == 1
                && entities.stream().filter(e -> e instanceof ItemDisplay).count() == 1, "One text and one item display");
        require(entities.stream().noneMatch(Entity::isPersistent), "Displays remain transient");
        require(retiredDisplays.stream().noneMatch(Entity::isValid), "No retired display object survives");
        for (Entity retired : retiredDisplays) {
            require(Bukkit.getEntity(retired.getUniqueId()) == null, "No retired display UUID is resurrected");
        }
    }

    private void verifyDisplayUpdates() {
        viewerLocation = viewAt();
        for (boolean sight : List.of(true, false)) {
            Config.onlyShowShopsInSight = sight;
            currentShop().getItem().resetVisible(viewer);
            currentShop().getHologram().resetVisible(viewer);
            shown.clear();
            shops.getShopUtils().updateShops(viewer, true);
            require(currentShop().getItem().isVisible(viewer), "Nearby minecart shown with sight=" + sight);
            require(displays().stream().filter(e -> e instanceof ItemDisplay)
                    .allMatch(e -> shown.contains(e.getUniqueId())), "Actual current item display sent to viewer");
            require(currentShop().getHologram().isVisible(viewer), "Nearby text shown with sight=" + sight);
            shops.getUpdater().updateShops(viewer);
        }
        Config.onlyShowShopsInSight = originalSightMode;
    }

    private void cancelledUnload(Runnable next) {
        Shop before = currentShop();
        List<Entity> oldDisplays = displays();
        cancelUnload = true;
        try {
            require(!Bukkit.unloadWorld(world, true), "Actual world unload is rejected by cancellation");
        } finally {
            cancelUnload = false;
        }
        require(cancelledUnloads == 1 && Bukkit.getWorld(worldName) == world, "Cancelled unload retains the same World");
        later(2, () -> {
            require(currentShop() == before && oldDisplays.stream().allMatch(Entity::isValid),
                    "Cancelled unload preserves registered shop and display objects across ticks");
            verifyState();
            verifyPersisted(next);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void cancelRequestedUnload(WorldUnloadEvent event) {
        if (active && cancelUnload && event.getWorld() == world) {
            event.setCancelled(true);
            cancelledUnloads++;
        }
    }

    private void cycle(int number) {
        World previousWorld = world;
        Shop previousShop = currentShop();
        UUID worldId = world.getUID();
        retiredDisplays.addAll(displays());
        int previousCallbacks = delayedLoads;
        // Query while this world is current, then unload on the same tick. Hydration runs later.
        shops.getShopUtils().loadShops(world.getChunkAt(Math.floorDiv(X, 16), Math.floorDiv(Z, 16)), callback(count -> {
            require(count == 0, "Load requested for retired world cannot register shops later");
            delayedLoads++;
        }));
        shops.getUpdater().updateShops(viewer);
        world.setChunkForceLoaded(Math.floorDiv(X, 16), Math.floorDiv(Z, 16), false);
        require(Bukkit.unloadWorld(world, true), "World unload actually succeeds");
        require(Bukkit.getWorld(worldName) == null, "World is absent from Bukkit's registry");
        require(shops.getShopUtils().getShops().stream().noneMatch(s -> s.getLocation().getWorld() == previousWorld),
                "World unload retires all old-world shop registrations");
        require(retiredDisplays.stream().noneMatch(Entity::isValid), "World unload retires all native displays");
        for (boolean sight : List.of(true, false)) {
            Config.onlyShowShopsInSight = sight;
            shops.getShopUtils().updateShops(viewer, true);
        }
        Config.onlyShowShopsInSight = originalSightMode;
        // Keep the world absent while the queued display update and database callback complete.
        await("retired-world callback", () -> delayedLoads > previousCallbacks, 120, () -> verifyPersisted(() -> {
            require(Bukkit.getWorld(worldName) == null, "Pending updates did not reload the retired world");
            world = loadWorld();
            require(world != previousWorld && world.getUID().equals(worldId)
                    && world.getName().equals(previousWorld.getName()), "Same UUID/name reload uses a new World object");
            loadShopChunk();
            viewerLocation = viewAt();
            // Exercise movement immediately, before chunk-load hydration has necessarily completed.
            for (boolean sight : List.of(true, false)) {
                Config.onlyShowShopsInSight = sight;
                shops.getShopUtils().updateShops(viewer, true);
            }
            Config.onlyShowShopsInSight = originalSightMode;
            await("automatic reloaded-world displays", this::displaysReady, 160, () -> {
                require(currentShop() != previousShop, "Old shop object is replaced from authoritative storage");
                verifyState();
                verifyDisplayUpdates();
                verifyPersisted(() -> {
                    worldCycles++;
                    fixture.getLogger().info("COPPER_WORLD_RELOAD_CYCLE_PASS cycle=" + number + " shopId=" + shopId
                            + " material=OXIDIZED_COPPER_CHEST sightModes=2 delayedCallback=discarded");
                    if (number == 2) finish(); else later(2, () -> cycle(number + 1));
                });
            });
        }));
    }

    private void verifyPersisted(Runnable next) {
        shops.getShopDatabase().getShopAuditRecords(callback(rows -> {
            List<ShopAuditRecord> own = rows.stream().filter(row -> row.vendor().equals(OWNER.toString())).toList();
            require(own.size() == 1, "Exactly one authoritative row, even while the world is unloaded");
            ShopAuditRecord row = own.getFirst();
            require(Objects.equals(row.parsedId(), shopId) && row.world().equals(worldName), "Persistent row identity matches");
            if (persisted == null) persisted = row;
            else require(persisted.equals(row), "Entire database row survives unload/reload unchanged");
            next.run();
        }));
    }

    private void finish() {
        require(worldCycles == 2 && cancelledUnloads == 1 && delayedLoads == 2, "All world lifecycle cases complete");
        shops.getShopUtils().removeShop(currentShop(), true, callback(ignored -> {
            shops.getShopDatabase().getShopAuditRecords(callback(rows -> {
                require(rows.stream().noneMatch(row -> row.vendor().equals(OWNER.toString())),
                        "Remove only the disposable fixture row before the broader suite continues");
                shops.getShopUtils().resetPlayerLocation(viewer);
                world.setChunkForceLoaded(Math.floorDiv(X, 16), Math.floorDiv(Z, 16), false);
                require(Bukkit.unloadWorld(world, true), "Disposable world closes after verification");
                active = false;
                Config.onlyShowShopsInSight = originalSightMode;
                HandlerList.unregisterAll(this);
                fixture.getLogger().info("COPPER_WORLD_RELOAD_PASS assertions=" + assertions
                        + " cycles=" + worldCycles + " cancelledUnloads=" + cancelledUnloads
                        + " delayedLoads=" + delayedLoads + " displayBoundary=synthetic-player");
                complete.accept(assertions);
            }));
        }));
    }

    private Player syntheticViewer() {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> VIEWER;
                    case "getName" -> "WorldReloadProbe";
                    case "getWorld" -> viewerLocation.getWorld();
                    case "getLocation" -> viewerLocation.clone();
                    case "getEyeLocation" -> viewerLocation.clone().add(0, 1.62, 0);
                    case "isOnline" -> true;
                    case "showEntity" -> {
                        Entity display = (Entity) args[1];
                        require(display.getWorld() == viewerLocation.getWorld() && display.isValid(),
                                "Viewer only receives valid entities from its exact current World");
                        shown.add(display.getUniqueId());
                        yield null;
                    }
                    case "hideEntity" -> { shown.remove(((Entity) args[1]).getUniqueId()); yield null; }
                    case "hashCode" -> VIEWER.hashCode();
                    case "equals" -> proxy == args[0];
                    case "toString" -> "Disposable world reload synthetic Player [" + VIEWER + "]";
                    default -> throw new UnsupportedOperationException("Unmodelled viewer boundary: " + method);
                });
    }

    private <T> Callback<T> callback(Consumer<T> next) {
        return new Callback<>(shops) {
            @Override public void onResult(T value) {
                if (active) guarded(() -> {
                    require(Bukkit.isPrimaryThread(), "Persistence callback runs on server thread");
                    next.accept(value);
                });
            }
            @Override public void onError(Throwable error) { failed(error); }
        };
    }

    private void await(String label, BooleanSupplier condition, int attempts, Runnable next) {
        guarded(() -> {
            if (condition.getAsBoolean()) { next.run(); return; }
            require(attempts > 0, "Timed out waiting for " + label);
            later(2, () -> await(label, condition, attempts - 1, next));
        });
    }

    private void later(long ticks, Runnable task) {
        Bukkit.getScheduler().runTaskLater(fixture, () -> { if (active) guarded(task); }, ticks);
    }

    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError("World reload: " + message);
    }

    private void guarded(Runnable task) {
        try { task.run(); } catch (Throwable error) { failed(error); }
    }

    private void failed(Throwable error) {
        if (!active) return;
        active = false;
        Config.onlyShowShopsInSight = originalSightMode;
        HandlerList.unregisterAll(this);
        failure.accept(error);
    }
}
