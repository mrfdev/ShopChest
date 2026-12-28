package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.shop.ShopTerms;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShopMenuCreationTest {
    private final ShopTerms empty = new ShopTerms(1, 0, 0);

    @Test void editableInEitherOrderAndZeroDisablesOneOffer() {
        ShopTerms sell = ShopMenuCreation.editTerms(empty, "sell", "20");
        ShopTerms both = ShopMenuCreation.editTerms(sell, "buy", "40");
        ShopTerms eight = ShopMenuCreation.editTerms(both, "amount", "8");
        assertEquals(new ShopTerms(8, 40, 20), eight);
        assertEquals(new ShopTerms(8, 40, 0), ShopMenuCreation.editTerms(eight, "sell", "0"));
        assertNotNull(ShopMenuCreation.problem(empty, true, true, 0, 5, 5));
        assertNull(ShopMenuCreation.problem(sell, false, true, 0, 5, 5));
        assertNull(ShopMenuCreation.problem(eight, true, true, 20, -1, 0));
    }

    @Test void invalidInputNeverBecomesAnOffer() {
        for (String value : new String[]{"-1", "NaN", "Infinity", "1e400", "", "2 diamonds"}) {
            assertThrows(IllegalArgumentException.class, () -> ShopMenuCreation.editTerms(empty, "buy", value));
            assertThrows(IllegalArgumentException.class, () -> ShopMenuCreation.editTerms(empty, "sell", value));
        }
        for (String value : new String[]{"0", "-1", "1.5", "2147483648"}) {
            assertThrows(IllegalArgumentException.class, () -> ShopMenuCreation.editTerms(empty, "amount", value));
        }
    }

    @Test void accessSlotsAndFeeMustRemainValid() {
        var both = new ShopTerms(8, 40, 20);
        assertNotNull(ShopMenuCreation.problem(both, false, true, 0, 5, 5));
        assertNotNull(ShopMenuCreation.problem(both, true, false, 0, 5, 5));
        assertNotNull(ShopMenuCreation.problem(both, true, true, 5, 5, 5));
        assertNotNull(ShopMenuCreation.problem(both, true, true, 0, 0, 5));
        assertNotNull(ShopMenuCreation.problem(both, true, true, 0, 5, Double.NaN));
        assertNotNull(ShopMenuCreation.problem(both, true, true, 0, 5, -1));
    }

    @Test void draftFollowsDecimalAndResaleSettings() {
        boolean decimals = Config.allowDecimalsInPrice;
        boolean priceOrder = Config.buyGreaterOrEqualSell;
        try {
            var terms = new ShopTerms(1, 1.5, 2);
            Config.allowDecimalsInPrice = false;
            Config.buyGreaterOrEqualSell = false;
            assertNotNull(ShopMenuCreation.problem(terms, true, true, 0, 1, 5));
            var whole = ShopMenuCreation.editTerms(empty, "buy", "2147483648");
            assertNull(ShopMenuCreation.problem(whole, true, false, 0, 1, 5));
            Config.allowDecimalsInPrice = true;
            Config.buyGreaterOrEqualSell = true;
            assertNotNull(ShopMenuCreation.problem(terms, true, true, 0, 1, 5));
            Config.buyGreaterOrEqualSell = false;
            assertNull(ShopMenuCreation.problem(terms, true, true, 0, 1, 5));
        } finally {
            Config.allowDecimalsInPrice = decimals;
            Config.buyGreaterOrEqualSell = priceOrder;
        }
    }
}
