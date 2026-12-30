package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.shop.Shop;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Coalesce logins, natural shop loads and completed sales into bounded server-thread checks. */
final class LowStockReminders {
    private final ShopChest plugin;
    private final Queue queue = new Queue();
    // A login can precede the asynchronous shop load. Only watch until the first notice or quit.
    private final Set<UUID> awaitingNotice = new HashSet<>();
    private final Set<UUID> scanning = new HashSet<>();
    private BukkitTask task;

    LowStockReminders(ShopChest plugin) {
        this.plugin = plugin;
    }

    private static boolean enabled() {
        return Config.lowStockReminders && Config.enableVendorMessages;
    }

    void joined(UUID owner) {
        if (!enabled() || !queue.due(owner, System.currentTimeMillis())) return;
        awaitingNotice.add(owner);
        request(owner);
    }

    void loaded(Collection<Shop> shops) {
        if (awaitingNotice.isEmpty() || !enabled()) return;
        for (Shop shop : shops) {
            if (!shop.hasId() || shop.getShopType() != Shop.ShopType.NORMAL || shop.getBuyPrice() <= 0) continue;
            UUID owner = shop.getVendor().getUniqueId();
            if (awaitingNotice.contains(owner)) request(owner);
        }
    }

    void quit(UUID owner) {
        awaitingNotice.remove(owner);
        queue.pending.remove(owner);
        scanning.remove(owner);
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
        scanning.addAll(queue.drain());
        if (!enabled() || scanning.isEmpty()) {
            scanning.clear();
            task = null;
            return;
        }
        var shops = plugin.getShopUtils().getShops().iterator();
        var seen = new HashSet<Integer>();
        // An empty shop takes priority over a shop with a few bundles left. Keep no stock across ticks.
        var low = new ArrayDeque<Shop>();
        int threshold = Config.lowStockBundles;
        task = new BukkitRunnable() {
            @Override public void run() {
                long start = System.nanoTime();
                int checked = 0;
                if (!enabled() || threshold != Config.lowStockBundles) scanning.clear();
                while (!scanning.isEmpty() && (shops.hasNext() || !low.isEmpty()) && checked < 100
                        && (checked == 0 || System.nanoTime() - start < 2_000_000L)) {
                    checked++;
                    boolean fallback = !shops.hasNext();
                    Shop shop = fallback ? low.remove() : shops.next();
                    UUID owner = shop.getVendor().getUniqueId();
                    if (!scanning.contains(owner) || !shop.hasId() || shop.getShopType() != Shop.ShopType.NORMAL
                            || shop.getBuyPrice() <= 0 || (!fallback && !seen.add(shop.getID()))) continue;
                    try {
                        if (plugin.getShopUtils().getShop(shop.getLocation()) != shop) continue;
                        var stock = ShopMenuStock.inspect(plugin, shop);
                        int bundle = shop.getProduct().getAmount();
                        if (!stock.lowStock(bundle, threshold)) continue;
                        if (!fallback && stock.state() == ShopMenuStock.State.AVAILABLE) {
                            low.add(shop);
                            continue;
                        }
                        notifyOwner(owner, shop, stock, bundle);
                        scanning.remove(owner);
                    } catch (RuntimeException unavailable) {
                        plugin.debug(unavailable);
                    }
                }
                if (scanning.isEmpty() || (!shops.hasNext() && low.isEmpty())) {
                    cancel();
                    scanning.clear();
                    task = null;
                    schedule();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void notifyOwner(UUID owner, Shop shop, ShopMenuStock stock, int bundle) {
        var player = plugin.getServer().getPlayer(owner);
        long now = System.currentTimeMillis();
        if (player == null || !player.isOnline() || !queue.due(owner, now)) return;
        int bundles = stock.completeBundles(bundle);
        String status;
        if (stock.amount() == 0) status = "Out of stock";
        else if (bundles == 0) status = "Below one bundle (" + stock.amount() + "/" + bundle + " items)";
        else status = "Low stock (" + bundles + (bundles == 1 ? " bundle left)" : " bundles left)");
        String name = ShopMenuController.productName(shop);
        player.sendMessage(Component.text(status + " • " + name + " (#" + shop.getID() + ") ", NamedTextColor.YELLOW)
                .append(Component.text("[Shops needing attention]", NamedTextColor.AQUA)
                        .clickEvent(ClickEvent.runCommand("/" + Config.mainCommandName + " menu attention"))));
        awaitingNotice.remove(owner);
        queue.sent(owner, now, Config.lowStockCooldownMinutes);
    }

    void invalidate() {
        if (task != null) task.cancel();
        task = null;
        queue.pending.clear();
        awaitingNotice.clear();
        scanning.clear();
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
