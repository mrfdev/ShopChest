package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopContainer;
import de.epiceric.shopchest.utils.Utils;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Chest;

import java.util.ArrayList;
import java.util.List;

/** Read-only inventory observation, never loading a world or a container partner chunk. */
record ShopMenuStock(State state, int amount, boolean full, boolean blocked, Integer activeShopId) {
    ShopMenuStock(State state, int amount, boolean full, boolean blocked) {
        this(state, amount, full, blocked, null);
    }

    enum State { AVAILABLE, OUT_OF_STOCK, NOT_SOLD, UNLIMITED, UNCHECKED, UNAVAILABLE, INCOMPATIBLE, HELD, SHADOWED }

    static ShopMenuStock inspect(ShopChest plugin, Shop shop) {
        Location location = shop.getLocation();
        if (location == null || !location.isWorldLoaded()) return unknown(State.UNAVAILABLE);
        World world = location.getWorld();
        if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
            return unknown(State.UNCHECKED);
        }
        if (shop.hasId() && plugin.getShopDatabase().isShopHeld(shop.getID())) return unknown(State.HELD);
        if (shop.hasId()) {
            Shop active = plugin.getShopUtils().getShop(location);
            if (active == null || !active.hasId()) return unknown(State.UNAVAILABLE);
            if (active.getID() != shop.getID()) {
                // A saved record can share an anchor or one half of a double chest with a different shop.
                boolean sameOwner = shop.getVendor().getUniqueId().equals(active.getVendor().getUniqueId());
                return new ShopMenuStock(State.SHADOWED, 0, false, false, sameOwner ? active.getID() : null);
            }
        }
        Block block = world.getBlockAt(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        if (block.getBlockData() instanceof Chest chest && chest.getType() != Chest.Type.SINGLE) {
            BlockFace partner = switch (chest.getFacing()) {
                case NORTH -> chest.getType() == Chest.Type.LEFT ? BlockFace.EAST : BlockFace.WEST;
                case EAST -> chest.getType() == Chest.Type.LEFT ? BlockFace.SOUTH : BlockFace.NORTH;
                case SOUTH -> chest.getType() == Chest.Type.LEFT ? BlockFace.WEST : BlockFace.EAST;
                case WEST -> chest.getType() == Chest.Type.LEFT ? BlockFace.NORTH : BlockFace.SOUTH;
                default -> null;
            };
            if (partner == null || !world.isChunkLoaded(
                    (block.getX() + partner.getModX()) >> 4, (block.getZ() + partner.getModZ()) >> 4)) {
                return unknown(State.UNCHECKED);
            }
        }
        ShopContainer container = ShopContainer.resolve(plugin, block);
        if (container == null || (block.getBlockData() instanceof Chest chest
                && chest.getType() != Chest.Type.SINGLE && container.getLocations().size() != 2)) {
            return unknown(State.UNAVAILABLE);
        }
        boolean blocked = !container.hasDisplaySpace();
        if (shop.getShopType() == Shop.ShopType.ADMIN) {
            return new ShopMenuStock(State.UNLIMITED, 0, false, blocked);
        }
        return classify(shop.getBuyPrice(), shop.getSellPrice(), shop.getProduct().getAmount(),
                Utils.inspectShopInventory(container.getInventory(), shop.getProduct().getItemStack()), blocked);
    }

    static ShopMenuStock classify(double buy, double sell, int bundle, Utils.InventoryHealth inventory, boolean blocked) {
        if (!inventory.compatible()) return new ShopMenuStock(State.INCOMPATIBLE, 0, false, blocked);
        int required = Math.max(1, bundle);
        State state = buy <= 0 ? State.NOT_SOLD : inventory.stock() < required ? State.OUT_OF_STOCK : State.AVAILABLE;
        return new ShopMenuStock(state, Math.max(0, inventory.stock()), sell > 0 && inventory.freeSpace() < required, blocked);
    }

    static ShopMenuStock unknown(State state) {
        return new ShopMenuStock(state, 0, false, false);
    }

    int completeBundles(int bundleSize) {
        return bundleSize > 0 && state == State.AVAILABLE ? amount / bundleSize : 0;
    }

    boolean lowStock(int bundleSize, int threshold) {
        return !blocked && bundleSize > 0 && (state == State.AVAILABLE || state == State.OUT_OF_STOCK)
                && completeBundles(bundleSize) <= threshold;
    }

    boolean active(boolean buysFromCustomers) {
        return !blocked && (state == State.AVAILABLE || buysFromCustomers && !full
                && (state == State.OUT_OF_STOCK || state == State.NOT_SOLD));
    }

    boolean needsAttention() {
        return state == State.OUT_OF_STOCK || state == State.UNAVAILABLE || state == State.SHADOWED
                || state == State.INCOMPATIBLE || state == State.HELD || full || blocked;
    }

    List<String> lines() {
        List<String> lines = new ArrayList<>();
        lines.add(switch (state) {
            case AVAILABLE -> "In stock: " + amount + " items";
            case OUT_OF_STOCK -> "Out of stock for a full bundle (" + amount + " items)";
            case NOT_SOLD -> "Customer buying is disabled";
            case UNLIMITED -> "Admin shop: unlimited stock";
            case UNCHECKED -> "Stock unchecked: chunk is unloaded";
            case UNAVAILABLE -> "Shop container is unavailable";
            case SHADOWED -> activeShopId == null ? "Another shop uses this container."
                    : "Shop #" + activeShopId + " uses this container.";
            case INCOMPATIBLE -> Utils.SHULKER_SHOP_HINT;
            case HELD -> "Trade on hold. Ask staff to review the receipt.";
        });
        if (state == State.SHADOWED) {
            lines.add("This record has no separate stock.");
            lines.add("Ask staff to review the saved records.");
            return lines;
        }
        if (full) lines.add("Full: no space for a customer-sell bundle");
        if (blocked) lines.add("Display space is blocked");
        lines.add("Stock is checked when this page opens");
        return lines;
    }
}
