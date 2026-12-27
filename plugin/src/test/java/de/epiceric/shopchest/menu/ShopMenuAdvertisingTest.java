package de.epiceric.shopchest.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShopMenuAdvertisingTest {
    @Test void optionalTitleAndDescriptionAreNotInventedAsEligibilityRequirements() {
        assertTrue(ShopMenuAdvertising.eligibility(true, false, true, true, true).isEmpty());
    }

    @Test void differentiatesMissingProfileSelectionModerationAndStock() {
        assertEquals(2, ShopMenuAdvertising.eligibility(false, false, false, false, false).size());
        assertEquals("Your storefront is suspended; contact staff.",
                ShopMenuAdvertising.eligibility(true, true, true, false, false).getFirst());
        assertEquals("Your selected shops are no longer eligible.",
                ShopMenuAdvertising.eligibility(true, false, true, false, false).getFirst());
        assertEquals("Stock one complete bundle in your primary shop.",
                ShopMenuAdvertising.eligibility(true, false, true, true, false).getFirst());
    }
}
