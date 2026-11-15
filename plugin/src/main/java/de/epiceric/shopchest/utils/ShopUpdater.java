package de.epiceric.shopchest.utils;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.shop.Shop;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class ShopUpdater {

    private final static int MAX_QUEUE_SIZE = 10_000;
    private static final int MAX_TASKS_PER_TICK = 1_000;
    private static final int DYNAMIC_TEXT_REFRESH_INTERVAL_TICKS = 40;
    private static final int MAX_DYNAMIC_TEXT_REFRESHES_PER_TICK = 32;

    private final ShopChest plugin;
    private final Queue<Runnable> queue = new ConcurrentLinkedQueue<>();
    private final PeriodicRefreshSweep<Shop> dynamicTextRefreshSweep =
            new PeriodicRefreshSweep<>(DYNAMIC_TEXT_REFRESH_INTERVAL_TICKS,
                    MAX_DYNAMIC_TEXT_REFRESHES_PER_TICK);

    private BukkitTask task;

    public ShopUpdater(ShopChest plugin) {
        this.plugin = plugin;
    }

    /**
     * Start task, except if it is already
     */
    public void start() {
        if (!isRunning()) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::runTick, 1L, 1L);
        }
    }

    /**
     * Stop any running task then start it again
     */
    public void restart() {
        stop();
        start();
    }

    /**
     * Stop task properly
     */
    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        queue.clear();
        dynamicTextRefreshSweep.reset();
    }

    /**
     * @return whether task is running or not
     */
    public boolean isRunning() {
        return task != null && !task.isCancelled();
    }

    /**
     * Queue a task to update shops for the given player
     *
     * @param player Player to show updates
     */
    public void updateShops(Player player) {
        queue(() -> plugin.getShopUtils().updateShops(player));
    }

    /**
     * Queue a task to update shops for players in the given world
     *
     * @param world World in whose players to show updates
     */
    public void updateShops(World world) {
        queue(() -> {
            if (Bukkit.getWorld(world.getUID()) != world) return;
            for (Player player : world.getPlayers()) {
                plugin.getShopUtils().updateShops(player);
            }
        });
    }

    /**
     * Queue a task to update shops for all players
     */
    public void updateShops() {
        queue(() -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                plugin.getShopUtils().updateShops(player);
            }
        });
    }

    /**
     * Register a task to run before next loop
     *
     * @param runnable task to run
     */
    public void queue(Runnable runnable) {
        queue.add(runnable);
    }

    private void runQueuedTasks() {
        if (queue.size() > MAX_QUEUE_SIZE) {
            plugin.getLogger().warning("Discarding an excessive ShopChest display-update backlog.");
            queue.clear();
            return;
        }

        int processed = 0;
        Runnable runnable;
        while (processed < MAX_TASKS_PER_TICK && (runnable = queue.poll()) != null) {
            try {
                runnable.run();
            } catch (RuntimeException exception) {
                plugin.getLogger().severe("A queued ShopChest display update failed: "
                        + exception.getMessage());
                plugin.debug(exception);
            }
            processed++;
        }
    }

    private void runTick() {
        runQueuedTasks();
        dynamicTextRefreshSweep.tick(
                true,
                () -> plugin.getShopUtils().getShopsForRefresh(),
                this::refreshDynamicShopText);
    }

    private void refreshDynamicShopText(Shop shop) {
        try {
            if (plugin.getHologramFormat().isDynamic() || shop.hasOwnerNameChange()) {
                shop.updateHologramText();
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().severe("A periodic ShopChest stock display refresh failed for shop #"
                    + shop.getID() + ": " + exception.getMessage());
            plugin.debug(exception);
        }
    }
}
