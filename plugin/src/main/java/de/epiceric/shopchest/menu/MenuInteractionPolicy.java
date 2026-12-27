package de.epiceric.shopchest.menu;

import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;

/** Allow only a plain left click on a top-page icon, with an empty cursor. */
final class MenuInteractionPolicy {
    private MenuInteractionPolicy() { }

    static boolean mayActivate(int rawSlot, int topSize, ClickType click,
                               InventoryAction action, boolean emptyCursor,
                               boolean previouslyCancelled) {
        return !previouslyCancelled && emptyCursor && rawSlot >= 0 && rawSlot < topSize
                && click == ClickType.LEFT && action == InventoryAction.PICKUP_ALL;
    }
}
