package de.epiceric.shopchest.language;

import de.epiceric.shopchest.config.Placeholder;
import de.epiceric.shopchest.display.HologramTextFormatter;
import de.epiceric.shopchest.shop.ShopTerms;
import de.epiceric.shopchest.utils.TradeConfirmationGuard;

import java.math.BigDecimal;

/** Player-facing summaries of already validated terms. No balance or inventory lookups. */
public final class ShopMessages {
    private ShopMessages() {}

    public static String terms(MessageRegistry messages, ShopTerms terms, String itemName) {
        String disabled = messages.getMessage(Message.SHOP_INFO_DISABLED);
        return messages.getMessage(Message.SHOP_TERMS,
                new Replacement(Placeholder.AMOUNT, terms.amount()),
                new Replacement(Placeholder.BUY_PRICE, terms.buyPrice() > 0 ? terms.buyPrice() : disabled),
                new Replacement(Placeholder.SELL_PRICE, terms.sellPrice() > 0 ? terms.sellPrice() : disabled),
                product(itemName));
    }

    public static Message stockHint(ShopTerms terms) {
        if (terms.buyPrice() <= 0) return Message.SHOP_LEAVE_ROOM;
        return terms.sellPrice() > 0 ? Message.SHOP_STOCK_AND_ROOM : Message.SHOP_RESTOCK;
    }

    public static String confirmation(MessageRegistry messages, TradeConfirmationGuard.Proposal<?, ?> quote,
                                      boolean inverted, String itemName) {
        boolean buying = quote.direction() == TradeConfirmationGuard.Direction.BUY;
        boolean right = buying != inverted;
        Message control = quote.stack()
                ? (right ? Message.SNEAK_RIGHT_CLICK : Message.SNEAK_LEFT_CLICK)
                : (right ? Message.RIGHT_CLICK : Message.LEFT_CLICK);
        String question = messages.getMessage(buying ? Message.CONFIRM_BUY : Message.CONFIRM_SELL,
                new Replacement(Placeholder.AMOUNT, quote.amount()),
                new Replacement(buying ? Placeholder.BUY_PRICE : Placeholder.SELL_PRICE, quote.price()),
                product(itemName));
        String instruction = messages.getMessage(Message.CLICK_TO_CONFIRM,
                new Replacement(Placeholder.TIME, TradeConfirmationGuard.DEFAULT_TTL_SECONDS),
                new Replacement(Placeholder.VALUE, messages.getMessage(control)));
        return question + " " + instruction;
    }

    public static String shortage(MessageRegistry messages, Message reason, int required, int available, String itemName) {
        boolean space = reason == Message.NOT_ENOUGH_INVENTORY_SPACE || reason == Message.CHEST_NOT_ENOUGH_INVENTORY_SPACE;
        return messages.getMessage(reason,
                new Replacement(Placeholder.AMOUNT, required),
                new Replacement(space ? Placeholder.CHEST_SPACE : Placeholder.STOCK, available),
                new Replacement(Placeholder.VALUE, required - available),
                product(itemName));
    }

    public static String insufficientFunds(MessageRegistry messages, double total, double customerBalance) {
        BigDecimal missing = BigDecimal.valueOf(total).subtract(BigDecimal.valueOf(customerBalance));
        return messages.getMessage(Message.NOT_ENOUGH_MONEY,
                new Replacement(Placeholder.BUY_PRICE, total),
                new Replacement(Placeholder.SHORTFALL, missing));
    }

    // Always replace player-controlled text last so names cannot expand placeholders.
    private static Replacement product(String name) {
        return new Replacement(Placeholder.ITEM_NAME, HologramTextFormatter.sanitizeItemName(name, 48));
    }
}
