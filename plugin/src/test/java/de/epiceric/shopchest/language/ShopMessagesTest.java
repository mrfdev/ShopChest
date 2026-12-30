package de.epiceric.shopchest.language;

import de.epiceric.shopchest.config.LanguageConfigurationLoader;
import de.epiceric.shopchest.config.Placeholder;
import de.epiceric.shopchest.shop.ShopTerms;
import de.epiceric.shopchest.utils.TradeConfirmationGuard.Direction;
import de.epiceric.shopchest.utils.TradeConfirmationGuard.Proposal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class ShopMessagesTest {
    private static MessageRegistry messages(Map<String, String> stored, Map<String, String> bundled) {
        return new MessageRegistry(new MessageRegistryLoader(stored, bundled).getMessages(),
                value -> "$" + value);
    }

    private final MessageRegistry defaults = messages(Map.of(), Map.of());

    @ParameterizedTest
    @CsvSource({
            "BUY, false, false, Right-click", "BUY, true, false, Left-click",
            "SELL, false, false, Left-click", "SELL, true, false, Right-click",
            "BUY, false, true, Sneak and right-click", "BUY, true, true, Sneak and left-click",
            "SELL, false, true, Sneak and left-click", "SELL, true, true, Sneak and right-click"
    })
    void confirmsTheExactPartialQuoteAndConfiguredGesture(Direction direction, boolean inverted,
                                                         boolean stack, String gesture) {
        var proposal = new Proposal<>(17, direction, stack, 1, 2.125, "stone");
        String verb = direction == Direction.BUY ? "Buy" : "Sell";
        assertEquals(verb + " 1x Stone for $2.125? " + gesture + " again within 60 seconds to confirm.",
                plain(ShopMessages.confirmation(defaults, proposal, inverted, "Stone")));
    }

    @Test
    void creationShowsRealFeeDisabledOffersAndApplicableStockAdvice() {
        var both = new ShopTerms(8, 40, 20);
        var sellOnly = new ShopTerms(8, 0, 20);
        var buyOnly = new ShopTerms(8, 40, 0);
        assertEquals("8x Stone | Customer pays $40.0 | Customer receives $20.0",
                plain(ShopMessages.terms(defaults, both, "Stone")));
        assertTrue(plain(ShopMessages.terms(defaults, sellOnly, "Stone")).contains("Customer pays Disabled"));
        assertTrue(plain(ShopMessages.terms(defaults, buyOnly, "Stone")).contains("Customer receives Disabled"));
        assertEquals(Message.SHOP_LEAVE_ROOM, ShopMessages.stockHint(sellOnly));
        assertEquals(Message.SHOP_RESTOCK, ShopMessages.stockHint(buyOnly));
        assertEquals(Message.SHOP_STOCK_AND_ROOM, ShopMessages.stockHint(both));
        var fee = new Replacement(Placeholder.CREATION_PRICE, 4.5);
        assertEquals("Creation fee $4.5", plain(defaults.getMessage(Message.SHOP_CREATION_FEE, fee)));
        assertEquals("Shop saved. Creation fee $4.5", plain(defaults.getMessage(Message.SHOP_CREATED, fee)));
        assertTrue(defaults.getMessage(Message.CLICK_CHEST_CREATE).contains("Right-click"));
    }

    @Test
    void shortagesUseMatchingQuantitySpaceAndCustomerMoneyOnly() {
        String customerSpace = plain(ShopMessages.shortage(defaults, Message.NOT_ENOUGH_INVENTORY_SPACE, 8, 3, "Stone"));
        assertTrue(customerSpace.contains("8x Stone"));
        assertTrue(customerSpace.contains("room for 5 more"));
        assertTrue(customerSpace.contains("space for 3"));
        assertTrue(plain(ShopMessages.shortage(defaults, Message.CHEST_NOT_ENOUGH_INVENTORY_SPACE, 8, 3, "Stone"))
                .contains("shop has room for 3"));
        assertTrue(plain(ShopMessages.shortage(defaults, Message.NOT_ENOUGH_ITEMS, 8, 3, "Stone"))
                .contains("bring 5 more"));
        assertTrue(plain(ShopMessages.shortage(defaults, Message.OUT_OF_STOCK, 8, 0, "Stone"))
                .contains("Only 0 in stock"));
        assertEquals("You need $0.3 to buy. You are short by $0.1.",
                plain(ShopMessages.insufficientFunds(defaults, 0.3, 0.2)));
        assertEquals("This shop cannot pay for your items right now. Try another shop.",
                plain(defaults.getMessage(Message.VENDOR_NOT_ENOUGH_MONEY)));
    }

    @Test
    void namesCannotSubstituteTheQuoteOrAddLines() {
        var proposal = new Proposal<>(17, Direction.BUY, true, 64, 320, "stone");
        String line = plain(ShopMessages.confirmation(defaults, proposal, false, "Stone\n%BUY-PRICE%"));
        assertTrue(line.startsWith("Buy 64x Stone %BUY-PRICE% for $320.0?"));
    }

    @Test
    void onlyOldDefaultsAreUpgradedAndMissingGermanKeysUseBundledGerman() throws IOException {
        var old = messages(Map.of("message.click-to-confirm", "&aClick again to confirm.",
                "message.not-enough-items", "Custom %AMOUNT% %ITEMNAME%",
                "message.shop-created", "Saved for %CREATION-PRICE%"), Map.of());
        assertEquals(defaults.getMessage(Message.CLICK_TO_CONFIRM), old.getMessage(Message.CLICK_TO_CONFIRM));
        assertEquals("Custom 8 Stone", ShopMessages.shortage(old, Message.NOT_ENOUGH_ITEMS, 8, 3, "Stone"));
        assertEquals("Saved for $5.0", old.getMessage(Message.SHOP_CREATED, new Replacement(Placeholder.CREATION_PRICE, 5)));
        try (var stream = getClass().getResourceAsStream("/lang/messages-de_DE.lang")) {
            assertNotNull(stream);
            var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var german = new LanguageConfigurationLoader().getTranslations(reader.lines().toList(), Logger.getGlobal());
            var upgraded = messages(Map.of("message.click-to-confirm", "&aKlicke noch einmal zum Bestätigen."), german);
            var proposal = new Proposal<>(17, Direction.SELL, true, 2, 4.5, "stone");
            assertEquals("2x Stein für $4.5 verkaufen? Zum Bestätigen innerhalb von 60 Sekunden erneut schleichen und mit links klicken.",
                    plain(ShopMessages.confirmation(upgraded, proposal, false, "Stein")));
        }
    }

    private static String plain(String line) {
        return line.replaceAll("§.", "");
    }
}
