package de.epiceric.shopchest.utils;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.config.hologram.HologramFormat;
import de.epiceric.shopchest.shop.ShopItem;
import de.epiceric.shopchest.listeners.ShopUpdateListener;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.sql.Database;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShopWorldLifecycleTest {
    private static final UUID WORLD_ID = UUID.fromString("1132a995-e429-4ff4-89db-3726e326c011");
    private final boolean originalSight = Config.onlyShowShopsInSight;
    private final double originalDistance = Config.maximalDistance;
    private final double originalItemDistance = Config.maximalItemDistance;
    private MockedStatic<Bukkit> bukkit;
    private ShopChest plugin;
    private ShopUtils shops;
    private Database database;
    private ShopUpdateListener listener;
    private BukkitScheduler scheduler;
    private final List<Runnable> scheduled = new ArrayList<>();
    private final List<Callback<Collection<Shop>>> queries = new ArrayList<>();
    private final List<Chunk[]> queriedChunks = new ArrayList<>();
    private final Map<World, World> worldBoundaries = new IdentityHashMap<>();
    private Runnable updaterTick;
    private ShopUpdater updater;
    private Logger logger;

    @BeforeEach
    void setUp() {
        bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(org.mockito.MockMakers.INLINE));
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
        plugin = mock(ShopChest.class);
        shops = new ShopUtils(plugin);
        when(plugin.getShopUtils()).thenReturn(shops);
        database = mock(Database.class);
        when(plugin.getShopDatabase()).thenReturn(database);
        when(database.isInitialized()).thenReturn(true);
        doAnswer(call -> {
            queriedChunks.add(call.getArgument(0));
            queries.add(call.getArgument(1));
            return null;
        }).when(database).getShopsInChunks(any(Chunk[].class), any());
        scheduler = mock(BukkitScheduler.class);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(call -> {
            scheduled.add(call.getArgument(1));
            return mock(BukkitTask.class);
        });
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenAnswer(call -> {
            scheduled.add(call.getArgument(1));
            return mock(BukkitTask.class);
        });
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), eq(1L), eq(1L))).thenAnswer(call -> {
            updaterTick = call.getArgument(1);
            return mock(BukkitTask.class);
        });
        logger = mock(Logger.class);
        when(plugin.getLogger()).thenReturn(logger);
        when(plugin.getHologramFormat()).thenReturn(mock(HologramFormat.class));
        updater = new ShopUpdater(plugin);
        when(plugin.getUpdater()).thenReturn(updater);
        updater.start();
        listener = new ShopUpdateListener(plugin);
        Config.maximalDistance = 0;
        Config.maximalItemDistance = 8;
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
        Config.onlyShowShopsInSight = originalSight;
        Config.maximalDistance = originalDistance;
        Config.maximalItemDistance = originalItemDistance;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void displayUpdatesIgnoreAnOldInstanceOfTheSameNamedWorld(boolean sight) {
        Config.onlyShowShopsInSight = sight;
        World oldWorld = world("santa", WORLD_ID);
        World currentWorld = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(currentWorld);
        Shop stale = shop(oldWorld, 1967);
        shops.addShop(stale, false);
        Player viewer = player(currentWorld);

        // Real Paper Location must distinguish old/new instances even with identical names and UUIDs.
        IllegalArgumentException original = assertThrows(IllegalArgumentException.class,
                () -> stale.getLocation().distanceSquared(viewer.getLocation()));
        assertEquals("Cannot measure distance between minecraft:santa and minecraft:santa", original.getMessage());
        assertDoesNotThrow(() -> shops.updateShops(viewer, true));
        assertDoesNotThrow(() -> shops.updateShops(viewer, true));
        shops.resetPlayerLocation(viewer);
        updater.updateShops(viewer);
        updaterTick.run();
        verify(logger, never()).severe(anyString());
        assertNull(shops.getShop(new Location(currentWorld, 2, -32, 211)));
        assertNull(shops.getShop(stale.getLocation()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void sameCoordinatesInReplacementWorldRecalculateVisibility(boolean sight) {
        Config.onlyShowShopsInSight = sight;
        World oldWorld = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(oldWorld);
        Player viewer = player(oldWorld);
        shops.updateShops(viewer);
        World current = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(current);
        when(viewer.getWorld()).thenReturn(current);
        when(viewer.getLocation()).thenAnswer(call -> new Location(current, 2, -30, 211));
        when(viewer.getEyeLocation()).thenAnswer(call -> new Location(current, 2, -30, 211));
        Shop fresh = shop(current, 1968);
        ShopItem item = mock(ShopItem.class);
        when(fresh.hasItem()).thenReturn(true);
        when(fresh.getItem()).thenReturn(item);
        shops.addShop(fresh, false);
        shops.updateShops(viewer);
        verify(item).showPlayer(viewer);
    }

    @Test
    void successfulWorldUnloadRetiresAllContainerKeysWithoutDeletingData() throws Exception {
        World world = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(world);
        World other = world("other", UUID.randomUUID());
        Shop retired = shop(world, 1967);
        Set<Location> doubleChest = Set.of(retired.getLocation(), new Location(world, 3, -32, 211));
        when(retired.getContainerLocations()).thenReturn(doubleChest);
        Shop untouched = shop(other, 2000);
        shops.addShop(retired, false);
        shops.addShop(untouched, false);

        WorldUnloadEvent cancelled = new WorldUnloadEvent(world);
        cancelled.setCancelled(true);
        dispatch(cancelled);
        assertEquals(3, shops.getShops().size());
        verify(retired, never()).unloadDisplays();

        dispatch(new WorldUnloadEvent(world));
        assertEquals(List.of(untouched), List.copyOf(shops.getShops()));
        verify(retired, times(1)).unloadDisplays();
        verify(untouched, never()).unloadDisplays();
        verifyNoInteractions(database);
    }

    @Test
    void staleQueriesCannotPopulateReplacementWorldButOtherWorldsStillLoad() throws Exception {
        World old = world("santa", WORLD_ID);
        World other = world("other", UUID.randomUUID());
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(old);
        bukkit.when(() -> Bukkit.getWorld(other.getUID())).thenReturn(other);
        shops.loadShops(new Chunk[]{chunk(old), chunk(other)}, null);
        dispatch(new WorldUnloadEvent(old));
        World current = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(current);
        Shop oldResult = shop(old, 1967);
        Shop rehydratedResult = shop(current, 1967);
        Shop unaffected = shop(other, 2000);
        queries.getFirst().onResult(List.of(oldResult, rehydratedResult, unaffected));
        verify(oldResult, never()).create(anyBoolean());
        verify(rehydratedResult, never()).create(anyBoolean());
        assertEquals(List.of(unaffected), List.copyOf(shops.getShops()));

        shops.loadShops(chunk(current), null);
        queries.getLast().onResult(List.of(rehydratedResult));
        assertSame(rehydratedResult, shops.getShop(rehydratedResult.getLocation()));
        verify(rehydratedResult, times(1)).create(true);
        verify(database, never()).removeShop(any(), any());
    }

    @Test
    void delayedReadCannotResurrectAnAlreadyDeletedShop() {
        World world = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(world);
        Shop original = shop(world, 1967);
        when(original.hasId()).thenReturn(true);
        when(original.getShopType()).thenReturn(Shop.ShopType.ADMIN);
        shops.addShop(original, false);
        shops.loadShops(chunk(world), null);
        var delete = new ArrayList<Callback<Void>>();
        doAnswer(call -> { delete.add(call.getArgument(1)); return null; })
                .when(database).removeShop(eq(original), any());
        shops.retireShop(original, null, new Callback<Void>(plugin) {});
        delete.getFirst().onResult(null);
        Shop stale = shop(world, 1967);
        queries.getFirst().onResult(List.of(stale));
        assertNull(shops.getShop(original.getLocation()));
        verify(stale, never()).create(anyBoolean());
        shops.loadShops(chunk(world), null);
        Shop replacement = shop(world, 2001);
        queries.getLast().onResult(List.of(replacement));
        assertSame(replacement, shops.getShop(replacement.getLocation()));
    }

    @Test
    void callbacksAfterWorldOrChunkUnloadDoNotCreateDisplays() {
        World world = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(world);
        shops.loadShops(chunk(world), null);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(null);
        Shop result = shop(world, 1967);
        queries.getFirst().onResult(List.of(result, shop(null, 1968)));
        verify(result, never()).create(anyBoolean());

        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(world);
        when(worldBoundaries.get(world).isChunkLoaded(0, 13)).thenReturn(false);
        queries.getFirst().onResult(List.of(result));
        verify(result, never()).create(anyBoolean());
        assertTrue(shops.getShops().isEmpty());
    }

    @Test
    void ordinaryChunkUnloadRetainsMembershipAndRestoresExistingDisplays() throws Exception {
        World world = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(world);
        Shop existing = shop(world, 1967);
        when(existing.isCreated()).thenReturn(true);
        when(existing.restoreDisplays()).thenReturn(true);
        shops.addShop(existing, false);
        dispatch(new ChunkUnloadEvent(chunk(world), true));
        assertSame(existing, shops.getShop(existing.getLocation()));
        verify(existing).unloadDisplays();
        shops.loadShops(chunk(world), null);
        Shop row = shop(world, 1967);
        queries.getFirst().onResult(List.of(row));
        verify(existing).restoreDisplays();
        verify(row, never()).create(anyBoolean());
        assertEquals(1, shops.getShops().size());
    }

    @Test
    void unloadClearsPendingChunksAndWorldLoadQueriesOnlyCurrentInstance() throws Exception {
        World old = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(old);
        dispatch(new ChunkLoadEvent(chunk(old), false));
        dispatch(new WorldLoadEvent(old));
        dispatch(new WorldUnloadEvent(old));
        World current = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(current);
        Chunk currentChunk = chunk(current);
        when(worldBoundaries.get(current).getLoadedChunks()).thenReturn(new Chunk[]{currentChunk});
        dispatch(new WorldLoadEvent(current));
        List.copyOf(scheduled).forEach(Runnable::run);
        assertTrue(queriedChunks.stream().flatMap(Arrays::stream).allMatch(c -> c.getWorld() == current));
        assertTrue(queriedChunks.stream().flatMap(Arrays::stream).anyMatch(c -> c == currentChunk));
        verify(worldBoundaries.get(old), never()).getLoadedChunks();
    }

    @Test
    void queuedWorkAndStaleViewerCannotAccessAnUnloadedWorld() {
        World old = world("santa", WORLD_ID);
        bukkit.when(() -> Bukkit.getWorld(WORLD_ID)).thenReturn(null);
        updater.updateShops(old);
        Player viewer = player(old);
        updater.updateShops(viewer);
        updaterTick.run();
        verify(worldBoundaries.get(old), never()).getPlayers();
        verify(viewer, never()).getEyeLocation();
        verify(logger, never()).severe(anyString());
    }

    private World world(String name, UUID id) {
        World boundary = mock(World.class);
        when(boundary.getName()).thenReturn(name);
        when(boundary.getUID()).thenReturn(id);
        when(boundary.key()).thenReturn(Key.key("minecraft", name));
        when(boundary.isChunkLoaded(0, 13)).thenReturn(true);
        // CraftWorld equality is UUID-based; Location equality alone cannot
        // distinguish two instances created by unloading/reloading the same world.
        World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "equals" -> args[0] instanceof World other && id.equals(other.getUID());
                    case "hashCode" -> id.hashCode();
                    default -> method.invoke(boundary, args);
                });
        worldBoundaries.put(world, boundary);
        return world;
    }

    private Shop shop(World world, int id) {
        Shop shop = mock(Shop.class);
        Location location = new Location(world, 2, -32, 211);
        when(shop.getID()).thenReturn(id);
        when(shop.getLocation()).thenReturn(location);
        when(shop.getContainerLocations()).thenReturn(Set.of(location));
        when(shop.create(true)).thenReturn(true);
        return shop;
    }

    private Chunk chunk(World world) {
        Chunk chunk = mock(Chunk.class);
        when(chunk.getWorld()).thenReturn(world);
        when(chunk.getX()).thenReturn(0);
        when(chunk.getZ()).thenReturn(13);
        return chunk;
    }

    private void dispatch(Event event) throws Exception {
        for (var method : ShopUpdateListener.class.getMethods()) {
            EventHandler handler = method.getAnnotation(EventHandler.class);
            if (handler == null || !method.getParameterTypes()[0].isInstance(event)) continue;
            if (handler.ignoreCancelled() && event instanceof Cancellable cancellable && cancellable.isCancelled()) continue;
            method.invoke(listener, event);
        }
    }

    private Player player(World world) {
        Player player = mock(Player.class);
        Location location = new Location(world, 2, -30, 211);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenAnswer(call -> location.clone());
        when(player.getEyeLocation()).thenAnswer(call -> location.clone());
        return player;
    }
}
