package de.epiceric.shopchest.utils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.util.Vector;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.event.ShopsLoadedEvent;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.Shop.ShopType;
import de.epiceric.shopchest.shop.ShopContainer;
import de.epiceric.shopchest.sql.TradeReceipt;

public class ShopUtils {

    private final Map<UUID, Integer> playerShopAmount = new HashMap<>();
    private final Set<Integer> pendingRemovals = new HashSet<>();
    // Only outstanding reads need to know about a deletion that raced their result.
    private final Set<Set<Integer>> pendingLoads = Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    // concurrent since it is updated in async task
    private final Map<UUID, Location> playerLocation = new ConcurrentHashMap<>();
    private final Map<Location, Shop> shopLocation = new ConcurrentHashMap<>();
    private final Collection<Shop> shopLocationValues = Collections.unmodifiableCollection(shopLocation.values());
    private final ShopChest plugin;

    public ShopUtils(ShopChest plugin) {
        this.plugin = plugin;
    }

    /**
     * Get the shop at a given location
     *
     * @param location Location of the shop
     * @return Shop at the given location or <b>null</b> if no shop is found there
     */
    public Shop getShop(Location location) {
        if (location == null || !location.isWorldLoaded()
                || Bukkit.getWorld(location.getWorld().getUID()) != location.getWorld()) {
            return null;
        }
        Location newLocation = new Location(location.getWorld(), location.getBlockX(),
                location.getBlockY(), location.getBlockZ());

        Shop shop = shopLocation.get(newLocation);
        // World.equals (and therefore Location.equals) can match a reloaded
        // world's UUID while the shop still refers to its previous instance.
        return shop != null && shop.getLocation().getWorld() == location.getWorld() ? shop : null;
    }

    /**
     * Checks whether there is a shop at a given location
     * @param location Location to check
     * @return Whether there is a shop at the given location
     */
    public boolean isShop(Location location) {
        return getShop(location) != null;
    }

    /**
     * Server-thread inventory membership check without copying block states or items.
     * Paper's double inventory location is a midpoint: use its two inventory sides,
     * not DoubleChest#getLeftSide/getRightSide, which obtain snapshot holders.
     * Ordinary transfers need at most two coordinate lookups per endpoint.
     */
    public Shop getShopByInventory(Inventory inventory) {
        if (inventory instanceof DoubleChestInventory doubleChest) {
            Shop left = getShop(doubleChest.getLeftSide().getLocation());
            return left != null ? left : getShop(doubleChest.getRightSide().getLocation());
        }
        Shop shop = getShop(inventory.getLocation());
        // A minecart/player inventory can occupy a shop's coordinates without being
        // its block inventory. Only positive matches need this snapshot-free check.
        return shop != null && inventory.getHolder(false) instanceof BlockInventoryHolder ? shop : null;
    }

    /**
     * Get a collection of all loaded shops
     * <p>
     * This collection is safe to use for looping over and removing shops.
     *
     * @return Read-only collection of all shops, may contain duplicates for multi-block containers
     */
    public Collection<Shop> getShops() {
        return Collections.unmodifiableCollection(new ArrayList<>(shopLocationValues));
    }

    /** Read-only, weakly consistent view for the bounded server-thread display sweep. */
    Collection<Shop> getShopsForRefresh() {
        return shopLocationValues;
    }

    /**
     * Get all shops
     *
     * @see #getShops()
     * @return Copy of collection of all shops, may contain duplicates
     * @deprecated Use {@link #getShops()} instead
     */
    @Deprecated
    public Collection<Shop> getShopsCopy() {
        return new ArrayList<>(getShops());
    }

    /**
     * Add a shop
     * @param shop Shop to add
     * @param addToDatabase Whether the shop should also be added to the database
     * @param callback Callback that - if succeeded - returns the ID the shop had or was given (as {@code int})
     */
    public void addShop(Shop shop, boolean addToDatabase, Callback<Integer> callback) {
        register(shop, addToDatabase, null, callback);
    }

    public void createShop(Shop shop, TradeReceipt charge, Callback<Integer> callback) {
        register(shop, true, charge, callback);
    }

    private void register(Shop shop, boolean addToDatabase, TradeReceipt charge, Callback<Integer> callback) {
        plugin.debug("Adding shop... (#" + shop.getID() + ")");

        Set<Location> locations = shop.getContainerLocations();
        if (addToDatabase && !shop.hasId() && locations.stream().anyMatch(this::isShop)) {
            var occupied = new IllegalStateException("Shop site already registered");
            if (callback == null) throw occupied;
            callback.onError(occupied);
            return;
        }
        plugin.debug("Added shop using " + locations.size() + " container block(s). (#" + shop.getID() + ")");
        locations.forEach(location -> shopLocation.put(location, shop));

        if (addToDatabase) {
            if (shop.getShopType() != ShopType.ADMIN) {
                playerShopAmount.compute(shop.getVendor().getUniqueId(), (uuid, amount) -> amount == null ? 1 : amount + 1);
            }
            if (charge == null) plugin.getShopDatabase().addShop(shop, refreshCatalogueAfter(callback));
            else plugin.getShopDatabase().addShop(shop, charge, refreshCatalogueAfter(callback));
        } else {
            if (callback != null) callback.callSyncResult(shop.getID());
        }

    }

    /**
     * Add a shop
     * @param shop Shop to add
     * @param addToDatabase Whether the shop should also be added to the database
     */
    public void addShop(Shop shop, boolean addToDatabase) {
        addShop(shop, addToDatabase, null);
    }

    /**
     * Change membership before another server tick can transfer items. Block events
     * still expose the old inventory shape, so the caller supplies the new shape.
     */
    public void replaceShopContainer(Shop previous, Shop replacement, Set<Location> locations) {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Shop containers must change on the server thread");
        }
        removeShop(previous, false);
        locations.forEach(location -> shopLocation.put(location, replacement));
        Bukkit.getScheduler().runTask(plugin, () -> {
            Location anchor = replacement.getLocation();
            if (getShop(anchor) == replacement && anchor.getWorld().isChunkLoaded(
                    ChunkCoordinates.fromBlock(anchor.getBlockX()), ChunkCoordinates.fromBlock(anchor.getBlockZ()))) {
                replacement.create(true);
            }
        });
        // Extension preserves the anchor. Splitting may move it, but must never
        // delete/reinsert the row or overwrite newer prices, ownership or terms.
        if (!previous.getLocation().equals(replacement.getLocation())) {
            plugin.getShopDatabase().moveShop(replacement.getID(), replacement.getLocation(),
                    refreshCatalogueAfter(null));
        }
    }

    /**
     * Removes (i.e. unloads) all currently loaded shops
     */
    public void removeShops() {
        shopLocation.forEach((location, shop) -> {
            if (!shop.isCreated()) return;

            plugin.debug("Removing shop " + shop.getID());
            shop.removeItem();
            shop.removeHologram();
        });
        shopLocation.clear();
    }

    /**
     * Retires transient displays before their chunk is discarded. The shop
     * record remains registered and restores its displays on the next load.
     */
    public void unloadDisplays(Chunk chunk) {
        final Set<Shop> shops = shopLocation.entrySet().stream()
                .filter(entry -> entry.getKey().getWorld() == chunk.getWorld())
                .filter(entry -> ChunkCoordinates.fromBlock(entry.getKey().getBlockX()) == chunk.getX())
                .filter(entry -> ChunkCoordinates.fromBlock(entry.getKey().getBlockZ()) == chunk.getZ())
                .map(Map.Entry::getValue)
                .collect(Collectors.toSet());
        shops.forEach(Shop::unloadDisplays);
    }

    /** Retire one world instance without deleting its persistent shops or owner counts. */
    public void unloadWorld(World world) {
        final Set<Shop> retired = new HashSet<>();
        shopLocation.entrySet().removeIf(entry -> {
            if (entry.getKey().getWorld() != world) return false;
            retired.add(entry.getValue());
            return true;
        });
        retired.forEach(Shop::unloadDisplays);
        playerLocation.values().removeIf(location -> location.getWorld() == world);
    }

    /** Remove a shop.
     * @param shop Shop to remove
     * @param removeFromDatabase Whether the shop should also be removed from the database
     * @param callback Callback that - if succeeded - returns null
     * @see ShopUtils#removeShopById(int, boolean, Callback)
     */
    public void removeShop(Shop shop, boolean removeFromDatabase, Callback<Void> callback) {
        if (removeFromDatabase) {
            Shop loaded = getShop(shop.getLocation());
            retireShop(loaded != null && loaded.getID() == shop.getID() ? loaded : shop, null, callback);
        } else {
            unregister(shop);
            if (callback != null) callback.callSyncResult(null);
        }
    }

    public boolean isRemoving(Shop shop) { return pendingRemovals.contains(shop.getID()); }

    /** Keep owner and hopper protection in place until the requested deletion commits. */
    public void retireShop(Shop shop, TradeReceipt refund, Callback<Void> callback) {
        int id = shop.getID();
        if (refund != null && (refund.type() != TradeReceipt.Action.REFUND || refund.shopId() != id
                || !refund.vendor().equals(shop.getVendor().getUniqueId()))) {
            throw new IllegalArgumentException("Invalid refund reservation");
        }
        Shop registered = getShop(shop.getLocation());
        if (!shop.hasId() || ((refund != null || registered != null) && registered != shop)
                || plugin.isShopBusy(shop) || plugin.getShopDatabase().isShopHeld(id) || !pendingRemovals.add(id)) {
            if (callback != null) callback.onError(new IllegalStateException("Shop is unavailable or already being removed"));
            return;
        }
        Callback<Void> after = refreshCatalogueAfter(callback);
        Callback<Void> deletion = new Callback<>(plugin) {
            private boolean finished;
            private boolean firstResult() {
                if (finished) return false;
                finished = true;
                return pendingRemovals.remove(id);
            }

            @Override public void onResult(Void ignored) {
                if (!firstResult()) return;
                Shop current = getShop(shop.getLocation());
                if (current != null && current.getID() == id) unregister(current);
                removed(shop);
                after.onResult(null);
            }

            @Override public void onError(Throwable failure) {
                if (firstResult()) after.onError(failure);
            }
        };
        try {
            if (refund == null) {
                plugin.getShopDatabase().removeShop(shop, deletion);
            } else {
                plugin.getShopDatabase().reserveTrade(refund, new Callback<Boolean>(plugin) {
                    @Override public void onResult(Boolean reserved) {
                        if (reserved) deletion.onResult(null);
                        else deletion.onError(new IllegalStateException("Shop or owner held for another transaction"));
                    }
                    @Override public void onError(Throwable failure) { deletion.onError(failure); }
                });
            }
        } catch (RuntimeException failure) {
            deletion.onError(failure);
        }
    }

    public void discardUnsavedShop(Shop shop) {
        if (shop.hasId() || getShop(shop.getLocation()) != shop) return;
        unregister(shop);
        removed(shop);
    }

    private void removed(Shop shop) {
        if (shop.hasId()) pendingLoads.forEach(ids -> ids.add(shop.getID()));
        Location at = shop.getLocation();
        if (at.isWorldLoaded() && at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)
                && getShop(at) == null) clearDisplayFacing(shop);
        if (shop.getShopType() != ShopType.ADMIN) {
            playerShopAmount.computeIfPresent(shop.getVendor().getUniqueId(), (uuid, count) -> Math.max(0, count - 1));
        }
    }

    private void unregister(Shop shop) {
        plugin.debug("Removing shop (#" + shop.getID() + ")");
        shopLocation.entrySet().removeIf(entry -> entry.getValue() == shop);
        if (shop.isCreated()) {
            shop.removeItem();
            shop.removeHologram();
        }
    }

    /**
     * Remove a shop.
     * @param shop Shop to remove
     * @param removeFromDatabase Whether the shop should also be removed from the database
     * @see ShopUtils#removeShopById(int, boolean)
     */
    public void removeShop(Shop shop, boolean removeFromDatabase) {
        removeShop(shop, removeFromDatabase, null);
    }

    /**
     * Remove a shop by its ID
     * @param shopId ID of the shop to remove
     * @param removeFromDatabase Whether the shop should also be removed from the database
     * @param callback Callback that - if succeeded - returns null
     */
    public void removeShopById(int shopId, boolean removeFromDatabase, Callback<Void> callback) {
        Map<Location, Shop> toRemove = shopLocation.entrySet().stream()
                .filter(e -> e.getValue().getID() == shopId)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        plugin.debug(String.format("Removing %d shop(s) with ID %d", toRemove.size(), shopId));

        if (toRemove.isEmpty()) {
            if (callback != null) callback.callSyncResult(null);
            return;
        }

        if (removeFromDatabase) {
            retireShop(toRemove.values().iterator().next(), null, callback);
            return;
        }
        toRemove.forEach((loc, shop) -> {
            shopLocation.remove(loc);

            shop.removeItem();
            shop.removeHologram();
        });

        if (callback != null) callback.callSyncResult(null);
    }

    /**
     * Remove a shop by its ID
     * @param shopId ID of the shop to remove
     * @param removeFromDatabase Whether the shop should also be removed from the database
     */
    public void removeShopById(int shopId, boolean removeFromDatabase) {
        removeShopById(shopId, removeFromDatabase, null);
    }

    private void clearDisplayFacing(Shop shop) {
        final ShopContainer container = shop.getContainer();
        if (container != null) {
            container.setShopDisplayFacing(plugin, null);
        }
    }

    /** Rebuilds the derived public projection only after the authoritative write commits. */
    private <T> Callback<T> refreshCatalogueAfter(Callback<T> delegate) {
        return new Callback<T>(plugin) {
            @Override
            public void onResult(T result) {
                if (plugin.getPublicCatalogue() != null) {
                    plugin.getPublicCatalogue().requestRefresh();
                }
                if (delegate != null) {
                    delegate.onResult(result);
                }
            }

            @Override
            public void onError(Throwable throwable) {
                if (delegate != null) {
                    delegate.onError(throwable);
                }
            }
        };
    }

    /**
     * Get the shop limits of a player
     * @param p Player, whose shop limits should be returned
     * @return The shop limits of the given player
     */
    public int getShopLimit(Player p) {
        int limit = 0;
        boolean useDefault = true;

        for (PermissionAttachmentInfo permInfo : p.getEffectivePermissions()) {
            if (permInfo.getPermission().startsWith("shopchest.limit.") && p.hasPermission(permInfo.getPermission())) {
                if (permInfo.getPermission().equalsIgnoreCase(Permissions.NO_LIMIT)) {
                    limit = -1;
                    useDefault = false;
                    break;
                } else {
                    String[] spl = permInfo.getPermission().split("shopchest.limit.");

                    if (spl.length > 1) {
                        try {
                            int newLimit = Integer.valueOf(spl[1]);

                            if (newLimit < 0) return -1;

                            limit = Math.max(limit, newLimit);
                            useDefault = false;
                        } catch (NumberFormatException ignored) {
                            /* Ignore and continue */
                        }
                    }
                }
            }
        }

        if (limit < -1) limit = -1;
        return (useDefault ?Config.defaultLimit : limit);
    }

    /**
     * Get the amount of shops of a player
     * @param p Player, whose shops should be counted
     * @return The amount of a shops a player has (admin shops won't be counted)
     */
    public int getShopAmount(OfflinePlayer p) {
        return playerShopAmount.getOrDefault(p.getUniqueId(), 0);
    }

    /**
     * Get all shops of a player from the database without loading them
     * @param p Player, whose shops should be get
     * @param callback Callback that returns a collection of the given player's shops
     */
    public void getShops(OfflinePlayer p, Callback<Collection<Shop>> callback) {
        plugin.getShopDatabase().getShops(p.getUniqueId(), new Callback<Collection<Shop>>(plugin) {
            @Override
            public void onResult(Collection<Shop> result) {
                Set<Shop> shops = new HashSet<>();
                for (Shop playerShop : result) {
                    Shop loadedShop = getShop(playerShop.getLocation());
                    if (loadedShop != null && loadedShop.equals(playerShop)) {
                        shops.add(loadedShop);
                    } else {
                        shops.add(playerShop);
                    }
                }
                if (callback != null) callback.onResult(shops);
            }

            @Override
            public void onError(Throwable throwable) {
                if (callback != null) callback.onError(throwable);
            }
        });
    }

    /**
     * Loads the amount of shops for each player
     * @param callback Callback that returns the amount of shops for each player
     */
    public void loadShopAmounts(final Callback<Map<UUID, Integer>> callback) {
        plugin.getShopDatabase().getShopAmounts(new Callback<Map<UUID,Integer>>(plugin) {
            @Override
            public void onResult(Map<UUID, Integer> result) {
                playerShopAmount.clear();
                result.forEach((uuid, amount) -> playerShopAmount.put(uuid, Math.max(0, amount)));
                if (callback != null) callback.onResult(result);
            }

            @Override
            public void onError(Throwable throwable) {
                if (callback != null) callback.onError(throwable);
            }
        });
    }

    /**
     * Gets all shops in the given chunk from the database and adds them to the server
     * @param chunk The chunk to load shops from
     * @param callback Callback that returns the amount of shops added if succeeded
     * @see ShopUtils#loadShops(Chunk[], Callback)
     */
    public void loadShops(final Chunk chunk, final Callback<Integer> callback) {
        loadShops(new Chunk[] {chunk}, callback);
    }

    /**
     * Gets all shops in the given chunks from the database and adds them to the server
     * @param chunks The chunks to load shops from
     * @param callback Callback that returns the amount of shops added if succeeded
     */
    public void loadShops(final Chunk[] chunks, final Callback<Integer> callback) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> loadShops(chunks, callback));
            return;
        }
        // Snapshot lifecycle identity before the async query. Hydration resolves
        // worlds by name, so an old query could otherwise populate a new instance.
        final Map<String, World> requestedWorlds = new HashMap<>();
        final Collection<Chunk> currentChunks = new ArrayList<>();
        for (Chunk chunk : chunks) {
            if (chunk != null && Bukkit.getWorld(chunk.getWorld().getUID()) == chunk.getWorld()) {
                requestedWorlds.put(chunk.getWorld().getName(), chunk.getWorld());
                currentChunks.add(chunk);
            }
        }
        Set<Integer> retired = new HashSet<>();
        pendingLoads.add(retired);
        plugin.getShopDatabase().getShopsInChunks(currentChunks.toArray(Chunk[]::new), new Callback<Collection<Shop>>(plugin) {
            @Override
            public void onResult(Collection<Shop> result) {
                if (!pendingLoads.remove(retired)) return;
                Collection<Shop> loadedShops = new HashSet<>();

                for (Shop shop : result) {
                    if (retired.contains(shop.getID()) || isRemoving(shop)) continue;
                    Location loc = shop.getLocation();

                    if (!loc.isWorldLoaded()) continue;
                    World world = loc.getWorld();
                    if (requestedWorlds.get(world.getName()) != world
                            || Bukkit.getWorld(world.getUID()) != world) continue;

                    int x = ChunkCoordinates.fromBlock(loc.getBlockX());
                    int z = ChunkCoordinates.fromBlock(loc.getBlockZ());
                    
                    // Don't add shop if chunk is no longer loaded
                    if (!world.isChunkLoaded(x, z)) {
                        continue;
                    }

                    final Shop existingShop = shopLocation.get(loc);
                    if (existingShop != null && existingShop.getLocation().getWorld() == world) {
                        if (existingShop.isCreated() ? existingShop.restoreDisplays() : existingShop.create(true)) {
                            loadedShops.add(existingShop);
                        }
                        continue;
                    }

                    if (existingShop != null) {
                        // Defensive recovery for a stale, equal-UUID map entry.
                        removeShop(existingShop, false);
                    }

                    if (shop.create(true)) {
                        addShop(shop, false);
                        loadedShops.add(shop);
                    }
                }

                if (callback != null) callback.onResult(loadedShops.size());

                Bukkit.getPluginManager().callEvent(new ShopsLoadedEvent(Collections.unmodifiableCollection(loadedShops)));
            }

            @Override
            public void onError(Throwable throwable) {
                pendingLoads.remove(retired);
                if (callback != null) callback.onError(throwable);
            }
        });
    }

    /**
     * Update hologram and item of all shops for a player
     * @param player Player to show the updates
     */
    public void updateShops(Player player) {
        updateShops(player, false);
    }

    /**
     * Update hologram and item of all shops for a player
     * @param player Player to show the updates
     * @param force Whether update should be forced even if player has not moved
     */
    public void updateShops(Player player, boolean force) {
        Location currentLocation = player.getLocation();
        if (!currentLocation.isWorldLoaded()
                || Bukkit.getWorld(currentLocation.getWorld().getUID()) != currentLocation.getWorld()) {
            resetPlayerLocation(player);
            return;
        }
        Location previousLocation = playerLocation.get(player.getUniqueId());
        if (!force && previousLocation != null
                && currentLocation.getWorld() == previousLocation.getWorld()
                && currentLocation.equals(previousLocation)) {
            // Player has not moved, so don't calculate shops again.
            return;
        }

        if (Config.onlyShowShopsInSight) {
            updateVisibleShops(player);
        } else {
            updateNearestShops(player);
        }

        playerLocation.put(player.getUniqueId(), currentLocation);
    }

    /**
     * Remove a saved location of a player to force a recalculation
     * of whether the hologram should be visible.
     * This should only be called when really needed
     * @param player Player whose saved location will be reset
     */
    public void resetPlayerLocation(Player player) {
        playerLocation.remove(player.getUniqueId());
    }

    private void updateVisibleShops(Player player) {
        double itemDistSquared = Math.pow(Config.maximalItemDistance, 2);
        double maxDist = Config.maximalDistance;

        double nearestDistSquared = Double.MAX_VALUE;
        Shop nearestShop = null;

        Location pLoc = player.getEyeLocation();
        Vector pDir = pLoc.getDirection();

        // Display holograms based on sight
        for (double i = 0; i <= maxDist; i++) {
            Location loc = pLoc.clone();
            Vector dir = pDir.clone();
            double factor = Math.min(i, maxDist);
            
            loc.add(dir.multiply(factor));
            Location locBelow = loc.clone().subtract(0, 1, 0);

            // Check block below as player may look at hologram
            Shop shop = getShop(loc);
            if (shop == null) {
                shop = getShop(locBelow);
            }

            if (shop != null && shop.hasHologram()) {
                double distSquared = pLoc.distanceSquared(loc);
                if (distSquared < nearestDistSquared) {
                    nearestDistSquared = distSquared;
                    nearestShop = shop;
                }
            }
        }

        for (Shop shop : getShops()) {
            if (!shop.equals(nearestShop) && shop.hasHologram()) {
                shop.getHologram().hidePlayer(player);
            }

            // Display item based on distance
            Location shopLocation = shop.getLocation();
            if (shopLocation.getWorld() == player.getWorld()) {
                double distSquared = shop.getLocation().distanceSquared(player.getLocation());

                if (shop.hasItem()) {
                    if (distSquared <= itemDistSquared) {
                        shop.getItem().showPlayer(player);
                    } else {
                        shop.getItem().hidePlayer(player);
                    }
                }
            }
        }

        if (nearestShop != null) {
            nearestShop.getHologram().showPlayer(player);
        }
    }

    private void updateNearestShops(Player p) {
        double holoDistSqr = Math.pow(Config.maximalDistance, 2);
        double itemDistSqr = Math.pow(Config.maximalItemDistance, 2);

        Location playerLocation = p.getLocation();

        for (Shop shop : getShops()) {
            if (playerLocation.getWorld() == shop.getLocation().getWorld()) {
                double distSqr = shop.getLocation().distanceSquared(playerLocation);

                if (shop.hasHologram()) {
                    if (distSqr <= holoDistSqr) {
                        shop.getHologram().showPlayer(p);
                    } else {
                        shop.getHologram().hidePlayer(p);
                    }
                }

                if (shop.hasItem()) {
                    if (distSqr <= itemDistSqr) {
                        shop.getItem().showPlayer(p);
                    } else {
                        shop.getItem().hidePlayer(p);
                    }
                }
            }
        }
    }
}
