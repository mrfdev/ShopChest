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
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Read-only inventory observation, never loading a world or a container partner chunk. */
record ShopMenuStock(State state, int amount, boolean full, boolean blocked) {
    enum State { AVAILABLE, OUT_OF_STOCK, NOT_SOLD, UNLIMITED, UNCHECKED, UNAVAILABLE }

    static ShopMenuStock inspect(ShopChest plugin, Shop shop) {
        Location location = shop.getLocation();
        if (location == null || !location.isWorldLoaded()) return unknown(State.UNAVAILABLE);
        World world = location.getWorld();
        if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
            return unknown(State.UNCHECKED);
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
        ItemStack product = shop.getProduct().getItemStack();
        int stock = 0;
        int space = 0;
        int maxStack = Math.max(1, product.getMaxStackSize());
        for (ItemStack current : container.getInventory().getStorageContents()) {
            if (current == null || current.getType().isAir()) {
                space += maxStack;
            } else if (Utils.isItemSimilar(current.clone(), product.clone())) {
                stock += Math.max(0, current.getAmount());
                space += Math.max(0, maxStack - current.getAmount());
            }
        }
        return classify(shop.getBuyPrice(), shop.getSellPrice(), shop.getProduct().getAmount(),
                stock, space, blocked);
    }

    static ShopMenuStock classify(double buy, double sell, int bundle, int stock, int space, boolean blocked) {
        int required = Math.max(1, bundle);
        State state = buy <= 0 ? State.NOT_SOLD : stock < required ? State.OUT_OF_STOCK : State.AVAILABLE;
        return new ShopMenuStock(state, Math.max(0, stock), sell > 0 && space < required, blocked);
    }

    private static ShopMenuStock unknown(State state) {
        return new ShopMenuStock(state, 0, false, false);
    }

    boolean needsAttention() {
        return state == State.OUT_OF_STOCK || state == State.UNAVAILABLE || full || blocked;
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
        });
        if (full) lines.add("Full: no space for a customer-sell bundle");
        if (blocked) lines.add("Display space is blocked");
        lines.add("Stock is checked when this page opens");
        return lines;
    }
}
