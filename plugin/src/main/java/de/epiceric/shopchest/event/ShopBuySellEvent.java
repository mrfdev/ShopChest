package de.epiceric.shopchest.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;

import de.epiceric.shopchest.shop.Shop;

/**
 * Cancellable proposal on the server thread after reserving a trade and before
 * moving money or items. Cancellation has no financial effect. This event does
 * not guarantee settlement. Completed sales are recorded in the economy log
 * when that feature is enabled.
 */
public class ShopBuySellEvent extends ShopEvent implements Cancellable {
    private Type type;
    private int newAmount;
    private double newPrice;
    private boolean cancelled;

    public ShopBuySellEvent(Player player, Shop shop, Type type, int newAmount, double newPrice) {
        super(player, shop);
        this.type = type;
        this.newAmount = newAmount;
        this.newPrice = newPrice;
    }

    /**
     * @return Whether the player buys or sells something
     */
    public Type getType() {
        return type;
    }

    /**
     * @return The amount which might be modified because of automatic item amount calculation
     */
    public int getNewAmount() {
        return newAmount;
    }

    /**
     * @return The price which might be modified because of automatic item amount calculation
     */
    public double getNewPrice() {
        return newPrice;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        cancelled = cancel;
    }

    public enum Type {
        BUY,
        SELL;
    }
}
