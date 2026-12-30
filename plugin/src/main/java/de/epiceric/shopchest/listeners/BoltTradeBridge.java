package de.epiceric.shopchest.listeners;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.utils.ClickType;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.player.PlayerInteractEvent;
import org.popcraft.bolt.BoltAPI;
import org.popcraft.bolt.BoltPlugin;
import org.popcraft.bolt.data.SimpleProtectionCache;
import org.popcraft.bolt.protection.BlockProtection;
import org.popcraft.bolt.util.BoltPlayer;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Bolt owns physical access. Only the vendor's exact private stock lock can
 * coexist with a customer trade. Never change event results, access lists or
 * permissions. Bolt 1.2.37 handles both hands at NORMAL, including cancelled
 * events. Its public interaction marker and cache are version-specific.
 */
final class BoltTradeBridge {
    private static final UUID NIL = new UUID(0, 0);
    private final ShopChest plugin;
    private final BoltPlugin bolt;
    private final Map<PlayerInteractEvent, Click> pending = new IdentityHashMap<>();

    private BoltTradeBridge(ShopChest plugin, BoltPlugin bolt) {
        this.plugin = plugin;
        this.bolt = bolt;
    }

    static BoltTradeBridge connect(ShopChest plugin) {
        try {
            var service = Bukkit.getServicesManager().load(BoltAPI.class);
            if (service instanceof BoltPlugin bolt && bolt == Bukkit.getPluginManager().getPlugin("Bolt")
                    && "1.2.37".equals(bolt.getPluginMeta().getVersion()) && bolt.isEnabled()) {
                plugin.getLogger().info("Bolt 1.2.37 private shop trade support enabled");
                return new BoltTradeBridge(plugin, bolt);
            }
        } catch (RuntimeException | LinkageError unavailable) {
            plugin.debug(unavailable);
        }
        plugin.getLogger().warning("Unrecognized Bolt provider. Blocked shop clicks will stay blocked.");
        return null;
    }

    // Snapshot IDs, not mutable protection objects. A replacement lock invalidates a delayed trade.
    record Ticket(Shop shop, Map<Location, UUID> locks) { }
    private record Click(Ticket ticket, BoltPlayer marked, boolean sawDenial) { }

    void beforeBolt(PlayerInteractEvent event, Shop shop) {
        if (event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY
                || shop == null || !shop.hasId()) return;
        try {
            var player = event.getPlayer();
            var ticket = inspect(shop, event.getClickedBlock(), player);
            if (ticket == null) return;
            var state = bolt.player(player);
            // Bolt still denies use and schedules its normal next-tick reset.
            // Suppress only the duplicate lock notification, never a pending Bolt command.
            var marked = state.hasInteracted() ? null : state;
            if (marked != null) marked.setInteracted();
            pending.put(event, new Click(ticket, marked, false));
        } catch (RuntimeException | LinkageError unavailable) {
            plugin.debug(unavailable);
        }
    }

    // softdepend places us after Bolt at NORMAL. A later denial alone is insufficient.
    void afterBolt(PlayerInteractEvent event) {
        var click = pending.get(event);
        if (click != null && denied(event)) {
            pending.put(event, new Click(click.ticket(), click.marked(), true));
        }
    }

    Ticket consume(PlayerInteractEvent event) {
        var click = pending.remove(event);
        if (click == null) return null;
        if (click.sawDenial() && denied(event)
                && current(click.ticket(), event.getClickedBlock(), event.getPlayer())) return click.ticket();

        // Never fall through to an ordinary trade if another listener changed a
        // result or the lock disappeared. Bolt skips its own reset if it found
        // no protection. Clear only a marker we set, preserving Bolt commands.
        event.setCancelled(true);
        var marked = click.marked();
        if (marked != null && !marked.triggeredAction()) marked.clearInteraction();
        return null;
    }

    private static boolean denied(PlayerInteractEvent event) {
        return event.useInteractedBlock() == Event.Result.DENY && event.useItemInHand() == Event.Result.DENY;
    }

    boolean current(Ticket ticket, Block clicked, Player player) {
        try {
            return ticket.equals(inspect(ticket.shop(), clicked, player));
        } catch (RuntimeException | LinkageError unavailable) {
            plugin.debug(unavailable);
            return false;
        }
    }

    private Ticket inspect(Shop shop, Block clicked, Player player) {
        if (!bolt.isEnabled() || BoltPlugin.DEBUG || Bukkit.getServicesManager().load(BoltAPI.class) != bolt
                || bolt.getBolt().getStore().getClass() != SimpleProtectionCache.class
                || !player.isOnline() || player.isDead() || player.getWorld() != clicked.getWorld()
                || player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR
                || ClickType.getPlayerClickType(player) != null || !bolt.isProtectable(clicked)) return null;
        var state = bolt.player(player);
        if (state.getAction() != null || state.triggeredAction()) return null;

        var vendor = shop.getVendor().getUniqueId();
        if (vendor == null || vendor.equals(player.getUniqueId()) || vendor.equals(NIL)) return null;
        var anchor = shop.getLocation();
        if (anchor.getWorld() != clicked.getWorld()
                || !clicked.getWorld().isChunkLoaded(anchor.getBlockX() >> 4, anchor.getBlockZ() >> 4)) return null;
        var positions = shop.getContainerLocations();
        if (positions.size() > 2 || !positions.contains(clicked.getLocation())
                || !positions.contains(anchor)) return null;
        var ids = new HashMap<Location, UUID>();
        BlockProtection direct = null;
        BlockProtection other = null;
        for (Location position : positions) {
            if (position.getWorld() != clicked.getWorld()
                    || !clicked.getWorld().isChunkLoaded(position.getBlockX() >> 4, position.getBlockZ() >> 4)
                    || plugin.getShopUtils().getShop(position) != shop) return null;
            Block block = position.getBlock();
            if (block.getType() != clicked.getType()) return null;
            BlockProtection lock = bolt.loadProtection(block);
            if (lock == null) continue;
            if (!"private".equals(lock.getType()) || !vendor.equals(lock.getOwner())
                    || !block.getType().name().equals(lock.getBlock()) || lock.getId() == null
                    || !block.getWorld().getName().equals(lock.getWorld()) || block.getX() != lock.getX()
                    || block.getY() != lock.getY() || block.getZ() != lock.getZ()) return null;
            if (lock.getId().equals(NIL) || ids.containsValue(lock.getId())) return null;
            ids.put(position.clone(), lock.getId());
            if (position.equals(clicked.getLocation())) direct = lock;
            else other = lock;
        }
        // A matched door, sign or adjacent support is never a stock lock.
        if (direct == null && (other == null || bolt.findProtection(clicked) != other)) return null;
        if (bolt.canAccess(direct != null ? direct : other, player, "interact")) return null;
        return new Ticket(shop, Map.copyOf(ids));
    }
}
