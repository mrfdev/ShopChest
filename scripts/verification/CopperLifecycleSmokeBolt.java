import de.epiceric.shopchest.listeners.ShopInteractListener;
import de.epiceric.shopchest.shop.Shop;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEvent;
import org.popcraft.bolt.BoltAPI;
import org.popcraft.bolt.listeners.BlockListener;
import org.popcraft.bolt.protection.BlockProtection;

import java.util.Objects;
import java.util.UUID;

/** This helper lives only in the disposable CopperLifecycleSmoke JAR. */
final class CopperLifecycleSmokeBolt {
    private final BoltAPI bolt;
    private final Block block;
    private final UUID vendor;
    private final ShopInteractListener handler;
    private BlockProtection lock;

    CopperLifecycleSmokeBolt(Shop shop, ShopInteractListener handler) {
        this.handler = handler;
        bolt = Objects.requireNonNull(Bukkit.getServicesManager().load(BoltAPI.class));
        block = shop.getLocation().getBlock();
        vendor = shop.getVendor().getUniqueId();
        if (!block.getWorld().getName().equals("stable-fixture") || !Bukkit.getOnlinePlayers().isEmpty()
                || !vendor.equals(UUID.fromString("00000000-0000-0000-0009-01faeaf02222"))
                || bolt.findProtection(block) != null) throw new AssertionError("Expected unprotected synthetic stock");
        lock = bolt.createProtection(block, vendor, "private");
        bolt.saveProtection(lock);
    }

    void click(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (bolt.findProtection(block) != lock || bolt.canAccess(lock, player, "interact")
                || bolt.canAccess(lock, player, "open")) throw new AssertionError("Fixture customer has Bolt access");
        int denials = 0;
        // These are the installed listeners in their actual Paper order. Unrelated
        // plugins may require a network-backed player, so do not feed them the proxy.
        for (var registration : event.getHandlers().getRegisteredListeners()) {
            boolean boltHandler = registration.getListener() instanceof BlockListener
                    && registration.getPriority() == EventPriority.NORMAL;
            if (!boltHandler && registration.getListener() != handler) continue;
            boolean previouslyDenied = event.useInteractedBlock() == Event.Result.DENY;
            try {
                registration.callEvent(event);
            } catch (EventException failure) {
                throw new AssertionError(failure);
            }
            // Bolt also registers a physical-pressure-plate handler at NORMAL.
            if (boltHandler && !previouslyDenied && event.useInteractedBlock() == Event.Result.DENY) {
                denials++;
                denied(event);
            }
        }
        if (denials != 1 || bolt.loadProtection(block) != lock || !vendor.equals(lock.getOwner()))
            throw new AssertionError("Expected the same private Bolt lock and one denial, got " + denials);
        denied(event);
    }

    private void denied(PlayerInteractEvent e) {
        if (e.useInteractedBlock() != Event.Result.DENY || e.useItemInHand() != Event.Result.DENY)
            throw new AssertionError("The block and the item must stay denied");
    }

    void replaceLock() {
        close();
        lock = bolt.createProtection(block, vendor, "private");
        bolt.saveProtection(lock);
    }

    void close() {
        if (bolt.loadProtection(block) != lock) throw new AssertionError("Fixture lock changed");
        bolt.removeProtection(lock);
    }
}
