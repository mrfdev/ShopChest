package de.epiceric.shopchest.utils;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.shop.Shop;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.nio.charset.StandardCharsets;
import java.util.*;

public class Utils {

    public static final String SHULKER_SHOP_HINT =
            "Shulker boxes cannot nest. Use a chest or barrel.";

    private Utils() {}

    /**
     * Check if two items are similar to each other
     * @param itemStack1 The first item
     * @param itemStack2 The second item
     * @return {@code true} if the given items are similar or {@code false} if not
     */
    public static boolean isItemSimilar(ItemStack itemStack1, ItemStack itemStack2) {
        if (itemStack1 == null || itemStack2 == null) {
            return false;
        }

        if (itemStack1.isSimilar(itemStack2)) return true;
        if (itemStack1.getType() != Material.WRITTEN_BOOK || itemStack2.getType() != Material.WRITTEN_BOOK) {
            return false;
        }
        // Older shop records omit ORIGINAL. Normalize copies only, keeping all other components.
        ItemStack first = itemStack1.clone();
        ItemStack second = itemStack2.clone();
        for (ItemStack book : List.of(first, second)) {
            if (book.getItemMeta() instanceof BookMeta meta && meta.getGeneration() == null) {
                meta.setGeneration(BookMeta.Generation.ORIGINAL);
                book.setItemMeta(meta);
            }
        }
        return first.isSimilar(second);
    }

    /**
     * Gets the amount of items in an inventory
     *
     * @param inventory The inventory, in which the items are counted
     * @param itemStack The items to count
     * @return Amount of given items in the given inventory
     */
    public static int getAmount(Inventory inventory, ItemStack itemStack) {
        int amount = 0;

        ArrayList<ItemStack> inventoryItems = new ArrayList<>();

        if (inventory instanceof PlayerInventory) {
            inventoryItems.addAll(Arrays.asList(((PlayerInventory) inventory).getStorageContents()));
            inventoryItems.add(((PlayerInventory) inventory).getItemInOffHand());
        } else {
            for (int i = 0; i < inventory.getSize(); i++) {
                inventoryItems.add(inventory.getItem(i));
            }
        }

        for (ItemStack item : inventoryItems) {
            if (isItemSimilar(item, itemStack)) {
                amount += item.getAmount();
            }
        }

        return amount;
    }

    /**
     * Get the amount of the given item, that fits in the given inventory
     *
     * @param inventory Inventory, where to search for free space
     * @param itemStack Item, of which the amount that fits in the inventory should be returned
     * @return Amount of the given item, that fits in the given inventory
     */
    public static int getFreeSpaceForItem(Inventory inventory, ItemStack itemStack) {
        if (!acceptsProduct(inventory, itemStack)) return 0;
        HashMap<Integer, Integer> slotFree = new HashMap<>();

        if (inventory instanceof PlayerInventory) {
            final ItemStack[] contents = ((PlayerInventory) inventory).getStorageContents();
            for (int i = 0; i < contents.length; i++) {
                addFreeSpace(slotFree, i, contents[i], itemStack);
            }
            addFreeSpace(slotFree, 40, ((PlayerInventory) inventory).getItemInOffHand(), itemStack);
        } else {
            for (int i = 0; i < inventory.getSize(); i++) {
                addFreeSpace(slotFree, i, inventory.getItem(i), itemStack);
            }
        }

        int freeAmount = 0;
        for (int value : slotFree.values()) {
            freeAmount += value;
        }

        return freeAmount;
    }

    /** Direct slot writes bypass the normal shulker-in-shulker placement check. */
    public static boolean acceptsProduct(Inventory inventory, ItemStack item) {
        return inventory instanceof PlayerInventory || !(inventory.getHolder(false) instanceof org.bukkit.block.ShulkerBox)
                || !org.bukkit.Tag.ITEMS_SHULKER_BOXES.isTagged(item.getType());
    }

    public record InventoryHealth(boolean compatible, int stock, int freeSpace) {}

    /** One read-only pass for both the owner's menu and the player/staff shop lists. */
    public static InventoryHealth inspectShopInventory(Inventory inventory, ItemStack product) {
        if (!acceptsProduct(inventory, product)) return new InventoryHealth(false, 0, 0);
        int stock = 0;
        int space = 0;
        int maxStack = Math.max(1, product.getMaxStackSize());
        for (ItemStack current : inventory.getStorageContents()) {
            if (current == null || current.getType().isAir()) {
                space += maxStack;
            } else if (isItemSimilar(current, product)) {
                stock += Math.max(0, current.getAmount());
                space += Math.max(0, maxStack - current.getAmount());
            }
        }
        return new InventoryHealth(true, stock, space);
    }

    private static void addFreeSpace(Map<Integer, Integer> slotFree, int slot, ItemStack currentItem, ItemStack targetItem) {
        if (currentItem == null || currentItem.getType() == Material.AIR) {
            slotFree.put(slot, targetItem.getMaxStackSize());
        } else if (isItemSimilar(currentItem, targetItem)) {
            int amountToFullStack = targetItem.getMaxStackSize() - currentItem.getAmount();
            slotFree.put(slot, amountToFullStack);
        }
    }

    /**
     * @param p Player whose item in his main hand should be returned
     * @return {@link ItemStack} in his main hand, or {@code null} if he doesn't hold one
     */
    public static ItemStack getItemInMainHand(Player p) {
        if (p.getInventory().getItemInMainHand().getType() == Material.AIR)
            return null;
        else
            return p.getInventory().getItemInMainHand();
    }

    /**
     * @param p Player whose item in his off hand should be returned
     * @return {@link ItemStack} in his off hand, or {@code null} if he doesn't hold one
     */
    public static ItemStack getItemInOffHand(Player p) {
        if (p.getInventory().getItemInOffHand().getType() == Material.AIR)
            return null;
        else
            return p.getInventory().getItemInOffHand();
    }

    /**
     * @param p Player whose item in his hand should be returned
     * @return Item in his main hand, or the item in his off if he doesn't have one in this main hand, or {@code null}
     *         if he doesn't have one in both hands
     */
    public static ItemStack getPreferredItemInHand(Player p) {
        if (getItemInMainHand(p) != null)
            return getItemInMainHand(p);
        else
            return getItemInOffHand(p);
    }

    /**
     * @param p Player to check if he has an axe in one of his hands
     * @return Whether a player has an axe in one of his hands
     */
    public static boolean hasAxeInHand(Player p) {
        ItemStack main = getItemInMainHand(p);
        if (main != null && org.bukkit.Tag.ITEMS_AXES.isTagged(main.getType())) return true;
        ItemStack off = getItemInOffHand(p);
        return off != null && org.bukkit.Tag.ITEMS_AXES.isTagged(off.getType());
    }

    /**
     * <p>Check if a player is allowed to create a shop that sells or buys the given item.</p>
     * @param player Player to check
     * @param item Item to be sold or bought
     * @param buy Whether buying should be enabled
     * @param sell Whether selling should be enabled
     * @return Whether the player is allowed
     */
    public static boolean hasPermissionToCreateShop(Player player, ItemStack item, boolean buy, boolean sell) {
        if (hasPermissionToCreateShop(player, item, Permissions.CREATE)) {
            return true;
        } else if (!sell && buy && hasPermissionToCreateShop(player, item,Permissions.CREATE_BUY)) {
            return true;
        } else if (!buy && sell && hasPermissionToCreateShop(player, item, Permissions.CREATE_SELL)) {
            return true;
        } else if (buy && sell && hasPermissionToCreateShop(player, item, Permissions.CREATE_BUY, Permissions.CREATE_SELL)) {
            return true;
        }

        return false;
    }

    private static boolean hasPermissionToCreateShop(Player player, ItemStack item, String... permissions) {
        for (String permission : permissions) {
            boolean b1 = false;
            boolean b2 = false;
            boolean b3 = false;

            if (player.hasPermission(permission)) {
                b1 = true;
            }

            if (item != null) {
                if (ItemUtils.getDamage(item) == 0) {
                    String perm1 = permission + "." + item.getType().toString();
                    String perm2 = permission + "." + item.getType().toString() + ".0";

                    if (player.hasPermission(perm1) || player.hasPermission(perm2)) {
                        b2 = true;
                    }
                }

                if (player.hasPermission(permission + "." + item.getType().toString() + "." + ItemUtils.getDamage(item))) {
                    b3 = true;
                }
            }

            if (!(b1 || b2 || b3)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Get the physical location(s) of the shop's supported container.
     * @param shop The shop
     * @return A set of one or more container block locations
     */
    public static Set<Location> getContainerLocations(Shop shop) {
        return shop.getContainerLocations();
    }

    /**
     * Backwards-compatible alias for integrations built around the original chest-only API.
     *
     * @param shop The shop
     * @return A set of one or more container block locations
     */
    public static Set<Location> getChestLocations(Shop shop) {
        return getContainerLocations(shop);
    }

    /**
     * Encodes an {@link ItemStack} in a Base64 String
     * @param itemStack {@link ItemStack} to encode
     * @return Base64 encoded String
     */
    public static String encode(ItemStack itemStack) {
        YamlConfiguration config = new YamlConfiguration();
        config.set("i", itemStack);
        return Base64.getEncoder().encodeToString(config.saveToString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Decodes an {@link ItemStack} from a Base64 String
     * @param string Base64 encoded String to decode
     * @return Decoded {@link ItemStack}
     */
    public static ItemStack decode(String string) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(new String(Base64.getDecoder().decode(string), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException | InvalidConfigurationException e) {
            e.printStackTrace();
            return null;
        }
        return config.getItemStack("i", null);
    }


}
