package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.utils.Utils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShopMenuStockTest {
    @Test
    void remindersCountCompleteBundlesAndExcludeUnknownBlockedUnlimitedAndSellOnlyContainers() {
        var stock = new ShopMenuStock(ShopMenuStock.State.AVAILABLE, 47, false, false);
        assertEquals(2, stock.completeBundles(16));
        assertTrue(stock.lowStock(16, 2));
        assertFalse(stock.lowStock(16, 1));
        assertFalse(stock.lowStock(0, 2));
        assertTrue(new ShopMenuStock(ShopMenuStock.State.OUT_OF_STOCK, 0, true, false).lowStock(16, 0));
        assertFalse(new ShopMenuStock(ShopMenuStock.State.AVAILABLE, 16, false, true).lowStock(16, 2));
        for (ShopMenuStock.State state : ShopMenuStock.State.values()) {
            if (state == ShopMenuStock.State.AVAILABLE || state == ShopMenuStock.State.OUT_OF_STOCK) continue;
            assertFalse(new ShopMenuStock(state, 0, false, false).lowStock(16, 2));
        }
    }

    @Test
    void activeMeansAtLeastOneLoadedUsableDirection() {
        var empty = new ShopMenuStock(ShopMenuStock.State.OUT_OF_STOCK, 0, false, false);
        assertFalse(empty.active(false));
        assertTrue(empty.active(true));
        assertFalse(new ShopMenuStock(ShopMenuStock.State.NOT_SOLD, 0, true, false).active(true));
        assertFalse(new ShopMenuStock(ShopMenuStock.State.UNCHECKED, 0, false, false).active(true));
        assertTrue(new ShopMenuStock(ShopMenuStock.State.AVAILABLE, 18, true, false).active(true));
    }

    @Test
    void partialBundlesAreOutOfStockAndFullCustomerSellBundlesNeedSpace() {
        ShopMenuStock result = ShopMenuStock.classify(10, 5, 16, new Utils.InventoryHealth(true, 15, 15), false);
        assertEquals(ShopMenuStock.State.OUT_OF_STOCK, result.state());
        assertTrue(result.full());
        assertTrue(result.needsAttention());
        assertEquals(15, result.amount());
        result = ShopMenuStock.classify(10, 5, 16, new Utils.InventoryHealth(true, 16, 16), false);
        assertEquals(ShopMenuStock.State.AVAILABLE, result.state());
        assertFalse(result.full());
        assertFalse(result.needsAttention());
    }

    @Test
    void disabledTradeDirectionsDoNotReportFalseProblems() {
        Utils.InventoryHealth empty = new Utils.InventoryHealth(true, 0, 0);
        ShopMenuStock result = ShopMenuStock.classify(0, 0, 16, empty, false);
        assertEquals(ShopMenuStock.State.NOT_SOLD, result.state());
        assertFalse(result.needsAttention());
        assertFalse(result.full());
        assertTrue(ShopMenuStock.classify(0, 0, 16, empty, true).needsAttention());
    }

    @Test
    void incompatibleShopsExplainHowToFixTheContainerEvenWhenOnlyBuyingFromCustomers() {
        ShopMenuStock result = ShopMenuStock.classify(0, 5, 1, new Utils.InventoryHealth(false, 0, 0), false);
        assertEquals(ShopMenuStock.State.INCOMPATIBLE, result.state());
        assertTrue(result.needsAttention());
        assertFalse(result.full());
        assertTrue(result.lines().stream().anyMatch(line -> line.contains("chest or barrel")));
    }
}
