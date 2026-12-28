package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.utils.Utils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShopMenuStockTest {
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
