package de.epiceric.shopchest.utils;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.OfflinePlayer;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.shop.Shop.ShopType;
import de.epiceric.shopchest.shop.ShopProduct;

public class ClickType {
    private static Map<UUID, ClickType> playerClickType = new HashMap<>();
    private static Map<UUID, BukkitTask> playerTimers = new HashMap<>();

    private EnumClickType enumClickType;

    public ClickType(EnumClickType enumClickType) {
        this.enumClickType = enumClickType;
    }

    /**
     * Clear click types, cancel timers, and reset game modes
     */
    public static void clear() {
        for (UUID id : new HashMap<>(playerClickType).keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) removePlayerClickType(player);
            else forget(id); // A disconnected selector retains the previous mode on the player.
        }
    }

    private static NamespacedKey originalModeKey() {
        return new NamespacedKey(ShopChest.getInstance(), "selector_origin");
    }

    private static void forget(UUID id) {
        playerClickType.remove(id);
        Optional.ofNullable(playerTimers.remove(id)).ifPresent(BukkitTask::cancel);
    }

    /** Recover only ShopChest's interrupted temporary mode, including a reconnect after a veto. */
    public static void restoreOnJoin(Player player) {
        var data = player.getPersistentDataContainer();
        String saved = data.get(originalModeKey(), PersistentDataType.STRING);
        if (saved == null) return;
        GameMode original;
        try {
            original = GameMode.valueOf(saved);
        } catch (IllegalArgumentException invalid) {
            ShopChest.getInstance().getLogger().warning("Invalid ShopChest selector marker. Verify the player's mode.");
            return;
        }
        if (original == GameMode.CREATIVE || player.getGameMode() != GameMode.CREATIVE) {
            data.remove(originalModeKey());
            forget(player.getUniqueId());
            return;
        }
        var guard = new SelectClickType(original, 0, 0, 0, ShopType.NORMAL);
        guard.ending = true;
        playerClickType.put(player.getUniqueId(), guard);
        removePlayerClickType(player);
    }

    /**
     * Gets the click type of a player
     *
     * @param player Player whose click type should be gotten
     * @return The Player's click type or <b>null</b> if he doesn't have one
     */
    public static ClickType getPlayerClickType(OfflinePlayer player) {
        return playerClickType.get(player.getUniqueId());
    }

    /**
     * Removes the click type from a player and cancels the 15 second timer
     * 
     * @param player Player to remove the click type from
     */
    public static void removePlayerClickType(OfflinePlayer player) {
        UUID uuid = player.getUniqueId();
        if (playerClickType.get(uuid) instanceof SelectClickType selection && player instanceof Player online) {
            if (selection.restoring) return;
            selection.ending = true;
            selection.restoring = true;
            try {
                GameMode original = selection.getGameMode();
                if (original != GameMode.CREATIVE && online.getGameMode() == GameMode.CREATIVE) {
                    online.setGameMode(original);
                    if (online.getGameMode() == GameMode.CREATIVE) {
                        // A veto must never grant unrestricted creative inventory access.
                        keepGuard(online, selection);
                        return;
                    }
                }
                online.getPersistentDataContainer().remove(originalModeKey());
            } finally {
                selection.restoring = false;
            }
        }
        forget(uuid);
    }

    private static void keepGuard(Player player, SelectClickType selection) {
        var plugin = ShopChest.getInstance();
        if (!player.isOnline()) return;
        if (plugin.isEnabled() && !selection.retried) {
            selection.retried = true;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (getPlayerClickType(player) == selection) removePlayerClickType(player);
            });
        } else {
            plugin.getLogger().warning("Creative selector restoration blocked twice. Check game mode integrations.");
            player.kick(Component.text("ShopChest could not restore your previous game mode. Please contact staff."));
        }
    }

    /**
     * Sets the click type of a player and removes it after 15 seconds
     *
     * @param player    Player whose click type should be set
     * @param clickType Click type to set
     */
    public static void setPlayerClickType(OfflinePlayer player, ClickType clickType) {
        UUID uuid = player.getUniqueId();
        removePlayerClickType(player);
        if (playerClickType.containsKey(uuid)) return; // Mode restoration was vetoed.
        if (clickType instanceof SelectClickType selection && player instanceof Player online) {
            selection.ending = false;
            selection.retried = false;
            if (selection.getGameMode() != GameMode.CREATIVE) {
                online.getPersistentDataContainer().set(originalModeKey(), PersistentDataType.STRING,
                        selection.getGameMode().name());
            }
        }
        playerClickType.put(uuid, clickType);

        // The temporary creative selector also expires. Never clear a newer selection.
        playerTimers.put(uuid, new BukkitRunnable() {
            @Override
            public void run() {
                if (playerClickType.get(uuid) == clickType) removePlayerClickType(player);
            }
        }.runTaskLater(ShopChest.getInstance(), 300));
    }

    /**
     * @return Type of the click type
     */
    public EnumClickType getClickType() {
        return enumClickType;
    }

    public enum EnumClickType {
        CREATE, EDIT, REMOVE, INFO, OPEN, SELECT_ITEM
    }

    public static class CreateClickType extends ClickType {
        private ShopProduct product;
        private double buyPrice;
        private double sellPrice;
        private ShopType shopType;
        private final double creationFee;

        public CreateClickType(ShopProduct product, double buyPrice, double sellPrice, ShopType shopType) {
            this(product, buyPrice, sellPrice, shopType, currentFee(shopType));
        }

        public CreateClickType(ShopProduct product, double buyPrice, double sellPrice, ShopType shopType, double creationFee) {
            super(EnumClickType.CREATE);
            this.creationFee = creationFee;
            this.product = product;
            this.sellPrice = sellPrice;
            this.buyPrice = buyPrice;
            this.shopType = shopType;
        }

        public static double currentFee(ShopType type) {
            return type == ShopType.NORMAL ? Config.shopCreationPriceNormal : Config.shopCreationPriceAdmin;
        }

        public boolean feeUnchanged() {
            return Double.isFinite(creationFee) && creationFee >= 0 && creationFee == currentFee(shopType);
        }

        /**
         * Returns the item, the player has hold in his hands
         */
        public ShopProduct getProduct() {
            return product;
        }

        /**
         * Returns the buy price, the player has entered
         */
        public double getBuyPrice() {
            return buyPrice;
        }

        /**
         * Returns the sell price, the player has entered
         */
        public double getSellPrice() {
            return sellPrice;
        }

        /**
         * Returns the shop type, the player has entered
         */
        public ShopType getShopType() {
            return shopType;
        }
    }

    public static class SelectClickType extends ClickType {
        private boolean restoring;
        private boolean ending;
        private boolean retried;
        public boolean isEnding() { return ending; }

        private ItemStack itemStack;
        private GameMode gameMode;
        private int amount;
        private double buyPrice;
        private double sellPrice;
        private ShopType shopType;

        public SelectClickType(GameMode gameMode, int amount, double buyPrice, double sellPrice, ShopType shopType) {
            super(EnumClickType.SELECT_ITEM);
            this.gameMode = gameMode;
            this.amount = amount;
            this.sellPrice = sellPrice;
            this.buyPrice = buyPrice;
            this.shopType = shopType;
        }

        /**
         * Returns the selected item (or {@code null} if no item has been selected)
         */
        public ItemStack getItem() {
            return itemStack;
        }

        /**
         * Sets the selected item
         * @param itemStack The item to set as selected
         */
        public void setItem(ItemStack itemStack) {
            this.itemStack = itemStack;
        }

        /**
         * Returns the gamemode, the player was in before entering creative mode
         */
        public GameMode getGameMode() {
            return gameMode;
        }

        /**
         * Returns the amount, the player has entered
         */
        public int getAmount() {
            return amount;
        }

        /**
         * Returns the buy price, the player has entered
         */
        public double getBuyPrice() {
            return buyPrice;
        }

        /**
         * Returns the sell price, the player has entered
         */
        public double getSellPrice() {
            return sellPrice;
        }

        /**
         * Returns the shop type, the player has entered
         */
        public ShopType getShopType() {
            return shopType;
        }
    }

    public static class EditClickType extends ClickType {
        private final ShopEditOperation operation;

        public EditClickType(ShopEditOperation operation) {
            super(EnumClickType.EDIT);
            this.operation = operation;
        }

        public ShopEditOperation getOperation() {
            return operation;
        }
    }

}
