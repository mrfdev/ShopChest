package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.shop.Shop;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** One delayed, bounded pass over loaded shops for a burst of logins or completed sales. */
final class LowStockReminders {
    private final ShopChest plugin;
    private final Queue queue = new Queue();
    private BukkitTask task;

    LowStockReminders(ShopChest plugin) {
        this.plugin = plugin;
    }

    private static boolean enabled() {
        return Config.lowStockReminders && Config.enableVendorMessages;
    }

    void request(UUID owner) {
        if (!enabled() || plugin.getServer().getPlayer(owner) == null
                || !queue.add(owner, System.currentTimeMillis())) return;
        schedule();
    }

    private void schedule() {
        if (task == null && !queue.pending.isEmpty())
            task = plugin.getServer().getScheduler().runTaskLater(plugin, this::scan, 100L);
    }

    private void scan() {
        var owners = new HashSet<>(queue.drain());
        if (!enabled()) { task = null; return; }
        var shops = plugin.getShopUtils().getShops().iterator();
        var seen = new HashSet<Integer>();
        int threshold = Config.lowStockBundles;
        task = new BukkitRunnable() {
            @Override public void run() {
                long start = System.nanoTime();
                int checked = 0;
                if (!enabled() || threshold != Config.lowStockBundles) owners.clear();
                while (!owners.isEmpty() && shops.hasNext() && checked < 100
                        && (checked == 0 || System.nanoTime() - start < 2_000_000L)) {
                    checked++;
                    Shop shop = shops.next();
                    UUID owner = shop.getVendor().getUniqueId();
                    if (!owners.contains(owner) || !shop.hasId() || shop.getShopType() != Shop.ShopType.NORMAL
                            || shop.getBuyPrice() <= 0 || !seen.add(shop.getID())) continue;
                    try {
                        if (plugin.getShopUtils().getShop(shop.getLocation()) == shop
                                && ShopMenuStock.inspect(plugin, shop).lowStock(shop.getProduct().getAmount(), threshold)) {
                            // Deliver once on the same tick as the verified observation. A final tally
                            // across ticks could include removed shops or stock already replenished.
                            owners.remove(owner);
                            notifyOwner(owner);
                        }
                    } catch (RuntimeException unavailable) {
                        plugin.debug(unavailable);
                    }
                }
                if (owners.isEmpty() || !shops.hasNext()) {
                    cancel();
                    task = null;
                    schedule();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void notifyOwner(UUID owner) {
        var player = plugin.getServer().getPlayer(owner);
        long now = System.currentTimeMillis();
        if (player == null || !player.isOnline() || !queue.due(owner, now)) return;
        player.sendMessage(Component.text("One or more shops need restocking. ", NamedTextColor.YELLOW)
                .append(Component.text("[View needs attention]", NamedTextColor.AQUA)
                        .clickEvent(ClickEvent.runCommand("/" + Config.mainCommandName + " menu attention"))));
        queue.sent(owner, now, Config.lowStockCooldownMinutes);
    }

    void invalidate() {
        if (task != null) task.cancel();
        task = null;
        queue.pending.clear();
    }

    static final class Queue {
        private final Set<UUID> pending = new HashSet<>();
        private final Map<UUID, Long> next = new HashMap<>();

        boolean due(UUID owner, long now) {
            return next.getOrDefault(owner, 0L) <= now;
        }

        boolean add(UUID owner, long now) {
            return due(owner, now) && pending.add(owner);
        }

        Set<UUID> drain() {
            var owners = Set.copyOf(pending);
            pending.clear();
            return owners;
        }

        void sent(UUID owner, long now, int minutes) {
            pending.remove(owner);
            next.values().removeIf(until -> until <= now);
            next.put(owner, now + TimeUnit.MINUTES.toMillis(minutes));
        }
    }
}
