package de.epiceric.shopchest.command;

import de.epiceric.shopchest.advertising.AdvertisingPassTerms;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdvertisingMenuQuoteTest {
    @Test void savedCreditsNeverRefillAWholePassOrSpendBeyondItsLimit() {
        var one = new AdvertisingCommandHandler.CreditQuote(1, AdvertisingPassTerms.STANDARD);
        assertEquals(1, one.balance());
        assertEquals(1, one.broadcasts());
        var many = new AdvertisingCommandHandler.CreditQuote(5, AdvertisingPassTerms.STANDARD);
        assertEquals(5, many.balance());
        assertEquals(3, many.broadcasts());
        assertEquals(2, many.balance() - many.broadcasts());
        assertThrows(IllegalArgumentException.class,
                () -> new AdvertisingCommandHandler.CreditQuote(0, AdvertisingPassTerms.STANDARD));
        assertThrows(IllegalArgumentException.class,
                () -> new AdvertisingCommandHandler.CreditQuote(-1, AdvertisingPassTerms.STANDARD));
    }

    @Test void quoteRejectsPriceTermsAndCurrencyChangesBeforePurchase() {
        ItemStack currency = mock(ItemStack.class);
        when(currency.clone()).thenReturn(currency);
        var terms = AdvertisingPassTerms.STANDARD;
        var quote = new AdvertisingCommandHandler.MenuPassQuote(5, terms, currency);
        assertTrue(quote.matches(5, terms, currency));
        assertFalse(quote.matches(6, terms, currency));
        assertFalse(quote.matches(5, new AdvertisingPassTerms(Duration.ofDays(14), 3, Duration.ofHours(24)), currency));
        assertFalse(quote.matches(5, new AdvertisingPassTerms(Duration.ofDays(7), 4, Duration.ofHours(24)), currency));
        assertFalse(quote.matches(5, new AdvertisingPassTerms(Duration.ofDays(7), 3, Duration.ofHours(48)), currency));
        assertFalse(quote.matches(5, terms, mock(ItemStack.class)));
        assertFalse(quote.matches(5, terms, null));
    }
}
