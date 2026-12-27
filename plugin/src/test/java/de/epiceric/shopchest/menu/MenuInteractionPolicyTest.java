package de.epiceric.shopchest.menu;

import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MenuInteractionPolicyTest {
    @Test
    void onlyOrdinaryLeftClicksOnThePageCanActivateButtons() {
        for (ClickType click : ClickType.values()) {
            assertEquals(click == ClickType.LEFT,
                    MenuInteractionPolicy.mayActivate(10, 54, click, InventoryAction.PICKUP_ALL, true, false),
                    "gesture " + click);
        }
        for (InventoryAction action : InventoryAction.values()) {
            assertEquals(action == InventoryAction.PICKUP_ALL,
                    MenuInteractionPolicy.mayActivate(10, 54, ClickType.LEFT, action, true, false),
                    "action " + action);
        }
    }

    @Test
    void playerInventoryOutsideAndCursorClicksNeverActivateButtons() {
        for (int slot : new int[]{-999, -1, 54, 55, 89, Integer.MAX_VALUE}) {
            assertFalse(MenuInteractionPolicy.mayActivate(slot, 54, ClickType.LEFT, InventoryAction.PICKUP_ALL, true, false));
        }
        assertFalse(MenuInteractionPolicy.mayActivate(10, 54, ClickType.LEFT, InventoryAction.PICKUP_ALL, false, false));
        assertFalse(MenuInteractionPolicy.mayActivate(10, 54, ClickType.LEFT, InventoryAction.PICKUP_ALL, true, true));
    }
}
