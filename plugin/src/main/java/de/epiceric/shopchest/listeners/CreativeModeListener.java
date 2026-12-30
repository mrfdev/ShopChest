package de.epiceric.shopchest.listeners;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Placeholder;
import de.epiceric.shopchest.language.*;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.utils.Permissions;
import de.epiceric.shopchest.utils.Utils;
import de.epiceric.shopchest.utils.ClickType;
import de.epiceric.shopchest.utils.ClickType.SelectClickType;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.*;

public class CreativeModeListener implements Listener {
    private ShopChest plugin;

    public CreativeModeListener(ShopChest plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent e) {
        HumanEntity entity = e.getWhoClicked();
        if (!(entity instanceof Player))
            return;

        Player p = (Player) entity;

        ClickType clickType = ClickType.getPlayerClickType(p);
        if (!(clickType instanceof SelectClickType selection)) return;
        boolean denied = e.isCancelled();
        e.setCancelled(true);
        if (selection.isEnding() || denied || e.getCursor() == null || e.getCursor().getType() == Material.AIR) return;
        switch (e.getClick()) {
            case LEFT, RIGHT, CREATIVE -> { }
            default -> { return; }
        }
        var view = e.getView();
        var item = e.getCursor().clone();
        var world = p.getWorld();
        // Closing the view or changing mode during InventoryClickEvent is unsafe on Paper.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (ClickType.getPlayerClickType(p) != selection || selection.isEnding()) return;
            boolean valid = p.isOnline() && !p.isDead() && p.getWorld() == world && p.getOpenInventory() == view
                    && p.getGameMode() == org.bukkit.GameMode.CREATIVE && Config.creativeSelectItem
                    && Utils.hasPermissionToCreateShop(p, item, selection.getBuyPrice() > 0, selection.getSellPrice() > 0)
                    && (selection.getShopType() != Shop.ShopType.ADMIN || p.hasPermission(Permissions.CREATE_ADMIN));
            ClickType.removePlayerClickType(p);
            if (!valid || ClickType.getPlayerClickType(p) != null || p.getGameMode() != selection.getGameMode()
                    || !p.isOnline() || p.getWorld() != world || p.isDead()) return;
            selection.setItem(item);
            p.closeInventory();
            final LanguageManager languageManager = plugin.getLanguageManager();
            p.sendMessage(languageManager.getMessageRegistry().getMessage(Message.ITEM_SELECTED,
                    new Replacement(Placeholder.ITEM_NAME, languageManager.getItemNameManager().getItemName(item))));
            plugin.getShopCommand().createShopAfterSelected(p, selection);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        ClickType.restoreOnJoin(event.getPlayer());
    }

    @EventHandler
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        ClickType.removePlayerClickType(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(org.bukkit.event.entity.PlayerDeathEvent event) {
        ClickType.removePlayerClickType(event.getEntity());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (ClickType.getPlayerClickType(event.getPlayer()) instanceof SelectClickType) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (ClickType.getPlayerClickType(event.getPlayer()) instanceof SelectClickType) event.setCancelled(true);
    }

    @EventHandler
    public void onPlayerCloseInventory(InventoryCloseEvent e) {
        HumanEntity entity = e.getPlayer();
        if (!(entity instanceof Player))
            return;

        Player p = (Player) entity;

        ClickType clickType = ClickType.getPlayerClickType(p);
        if (!(clickType instanceof SelectClickType))
            return;

        ClickType.removePlayerClickType(p);
        final MessageRegistry messageRegistry = plugin.getLanguageManager().getMessageRegistry();
        p.sendMessage(messageRegistry.getMessage(Message.CREATION_CANCELLED));
    }
    
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        // Reset game mode on quit if SelectClickType is set
        Player p = e.getPlayer();
        ClickType.removePlayerClickType(p);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent e) {
        // Cancel any inventory drags if SelectClickType is set
        HumanEntity entity = e.getWhoClicked();
        if (!(entity instanceof Player))
            return;

        ClickType clickType = ClickType.getPlayerClickType((Player) entity);
        if (clickType instanceof SelectClickType)
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryMove(InventoryMoveItemEvent e) {
        // Cancel any inventory movement if SelectClickType is set
        if (e.getSource().getHolder(false) instanceof Player p) {

            ClickType clickType = ClickType.getPlayerClickType(p);
            if (clickType instanceof SelectClickType)
                e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player player)) {
            return;
        }

        // Cancel any item pickups if SelectClickType is set
        ClickType clickType = ClickType.getPlayerClickType(player);
        if (clickType instanceof SelectClickType)
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockBreak(BlockBreakEvent e) {
        // Cancel any block breaks if SelectClickType is set
        ClickType clickType = ClickType.getPlayerClickType(e.getPlayer());
        if (clickType instanceof SelectClickType)
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockPlace(BlockPlaceEvent e) {
        // Cancel any block places if SelectClickType is set
        ClickType clickType = ClickType.getPlayerClickType(e.getPlayer());
        if (clickType instanceof SelectClickType)
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockMultiPlace(BlockMultiPlaceEvent e) {
        // Cancel any block places if SelectClickType is set
        ClickType clickType = ClickType.getPlayerClickType(e.getPlayer());
        if (clickType instanceof SelectClickType)
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerInteract(PlayerInteractEvent e) {
        // Cancel any interactions if SelectClickType is set
        ClickType clickType = ClickType.getPlayerClickType(e.getPlayer());
        if (clickType instanceof SelectClickType)
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent e) {
        if (ClickType.getPlayerClickType(e.getPlayer()) instanceof SelectClickType) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerInteractAtEntity(PlayerInteractAtEntityEvent e) {
        // Cancel any entity interactions if SelectClickType is set
        ClickType clickType = ClickType.getPlayerClickType(e.getPlayer());
        if (clickType instanceof SelectClickType)
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDamageEntity(EntityDamageByEntityEvent e) {
        // Cancel any entity damaging if SelectClickType is set
        Entity entity = e.getDamager();
        if (!(entity instanceof Player))
            return;

        ClickType clickType = ClickType.getPlayerClickType((Player) entity);
        if (clickType instanceof SelectClickType)
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerMove(PlayerMoveEvent e) {
        // Cancel any player movement if SelectClickType is set
        ClickType clickType = ClickType.getPlayerClickType(e.getPlayer());
        if (clickType instanceof SelectClickType)
            e.setCancelled(true);
    }

}
