package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.display.HologramTextFormatter;
import de.epiceric.shopchest.shop.ShopTerms;
import de.epiceric.shopchest.shop.ShopTermsValidator;
import de.epiceric.shopchest.utils.ClickType;
import de.epiceric.shopchest.utils.ShopEditRequest;
import de.epiceric.shopchest.utils.Utils;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** A draft belongs only to the current page or its private prompt. It never holds player inventory. */
final class ShopMenuCreation {
    private final ShopChest plugin;
    private final ShopMenuController menus;
    private final ShopMenuTextInput input;

    ShopMenuCreation(ShopChest plugin, ShopMenuController menus, ShopMenuTextInput input) {
        this.plugin = plugin;
        this.menus = menus;
        this.input = input;
    }

    void open(Player player) {
        if (ClickType.getPlayerClickType(player) instanceof ClickType.SelectClickType) {
            player.sendMessage("Finish selecting your item before starting another shop.");
            return;
        }
        ClickType.removePlayerClickType(player);
        ItemStack held = Utils.getPreferredItemInHand(player);
        if (held == null) {
            MenuSession page = menus.page(player, "Choose a product");
            page.button(22, Material.ITEM_FRAME, "Hold the product first", List.of(
                    "Choose the exact item you want to trade.",
                    "Click to close, then hold it and run",
                    "/" + Config.mainCommandName + " create"), Player::closeInventory);
            menus.show(player, page);
            return;
        }
        show(player, held.asQuantity(1), new ShopTerms(1, 0, 0), null);
    }

    private void show(Player player, ItemStack product, ShopTerms terms, String warning) {
        if (!player.isOnline() || player.isDead() || !plugin.isEnabled()) return;
        MenuSession page = menus.page(player, "Create a shop");
        if (!product.isSimilar(Utils.getPreferredItemInHand(player))) {
            page.button(22, Material.BARRIER, "Your held item changed", List.of(
                    "Nothing was charged.", "Click to start again with your current item."), this::open);
            menus.show(player, page);
            return;
        }

        final int used = plugin.getShopUtils().getShopAmount(player);
        final int limit = plugin.getShopUtils().getShopLimit(player);
        final double fee = Config.shopCreationPriceNormal;
        final boolean canBuy = Utils.hasPermissionToCreateShop(player, product, true, false);
        final boolean canSell = Utils.hasPermissionToCreateShop(player, product, false, true);
        String name = HologramTextFormatter.sanitizeItemName(
                plugin.getLanguageManager().getItemNameManager().getItemName(product), 42);
        page.item(13, product.getType(), name, List.of("Your held item sets the exact variant.",
                "The sample stays in your hand.", "Shop slots used: " + used + " / " + (limit < 0 ? "Unlimited" : limit)));
        page.button(20, Material.CHEST, "Items per trade: " + terms.amount(), List.of(
                "Both prices are for this many items.", "Click to enter a whole number."),
                viewer -> edit(viewer, product, terms, "amount", "the number of items per trade"));
        priceButton(page, 22, product, terms, true, canBuy);
        priceButton(page, 24, product, terms, false, canSell);
        String issue = problem(terms, canBuy, canSell, used, limit, fee);
        List<String> review = new ArrayList<>();
        review.add("Bundle: " + terms.amount() + " x " + name);
        review.add("Customers pay: " + menus.price(terms.buyPrice()));
        review.add("Customers receive: " + menus.price(terms.sellPrice()));
        if (Double.isFinite(fee) && fee >= 0) review.add("Creation fee: " + menus.money(fee));
        if (issue == null) {
            review.add("Click to select a container.");
            review.add("Right-click it within 15 seconds.");
            review.add("You pay only when creating the shop.");
            page.button(32, Material.LIME_DYE, "Choose a container", review,
                    viewer -> submit(viewer, page, product, terms, fee));
        } else {
            review.addAll(ShopMenuText.wrap(issue));
            page.item(32, Material.GRAY_DYE, "Check your shop", review);
        }
        page.button(30, Material.RED_DYE, "Cancel creation", List.of("Discard this draft without paying."), menus::openHome);
        if (warning != null || issue != null) {
            String hint = warning != null ? warning : issue;
            page.item(40, Material.PAPER, hint, List.of("Review the current settings above."));
        }
        menus.show(player, page);
    }

    private void priceButton(MenuSession page, int slot, ItemStack product, ShopTerms terms, boolean buy, boolean allowed) {
        String label = buy ? "Customers pay" : "Customers receive";
        double price = buy ? terms.buyPrice() : terms.sellPrice();
        if (!allowed && price == 0) {
            page.item(slot, Material.GRAY_DYE, label, List.of("You cannot enable this offer for this product."));
            return;
        }
        page.button(slot, buy ? Material.EMERALD : Material.GOLD_INGOT, label + ": " + menus.price(price),
                List.of(buy ? "You give items and earn money." : "You receive items and pay money.",
                        "Click to set the price per bundle.", "Enter 0 to disable this offer."),
                viewer -> edit(viewer, product, terms, buy ? "buy" : "sell",
                        buy ? "what customers pay per bundle (0 disables)" : "what customers receive per bundle (0 disables)"));
    }

    private void edit(Player player, ItemStack product, ShopTerms terms, String field, String label) {
        input.begin(player, label, 24, text -> {
            ShopTerms edited;
            try {
                edited = editTerms(terms, field, text);
            } catch (IllegalArgumentException invalid) {
                show(player, product, terms, field.equals("amount")
                        ? "Invalid amount. Kept " + terms.amount() + " items."
                        : "Invalid price. Previous price kept.");
                return;
            }
            show(player, product, edited, null);
        }, () -> show(player, product, terms, null));
    }

    static ShopTerms editTerms(ShopTerms terms, String field, String value) {
        ShopEditRequest request = ShopEditRequest.parse(field, value);
        if (!Double.isFinite(request.value()) || request.value() < 0
                || request.field() == ShopEditRequest.Field.AMOUNT && request.value() == 0) {
            throw new IllegalArgumentException("Invalid shop setting");
        }
        return request.applyTo(terms);
    }

    static String problem(ShopTerms terms, boolean canBuy, boolean canSell, int used, int limit, double fee) {
        if (!Double.isFinite(fee) || fee < 0) return "Ask staff to check the creation fee.";
        if (limit >= 0 && used >= limit) return "You have reached your shop limit.";
        if (!canBuy && !canSell) return "You cannot trade this product.";
        if ((terms.buyPrice() > 0 && !canBuy) || (terms.sellPrice() > 0 && !canSell))
            return "Disable the offer you cannot create.";
        return ShopTermsValidator.validate(terms, Config.allowDecimalsInPrice, Config.buyGreaterOrEqualSell)
                .map(failure -> switch (failure) {
                    case AMOUNT_NOT_POSITIVE -> "Enter a positive bundle amount.";
                    case NO_TRADE_DIRECTION -> "Set at least one price above zero.";
                    case INVALID_PRICE -> "Enter a valid price of 0 or more.";
                    case DECIMALS_NOT_ALLOWED -> "Use whole numbers for both prices.";
                    case BUY_BELOW_SELL -> "Customers must pay at least as much as they receive.";
                }).orElse(null);
    }

    private void submit(Player player, MenuSession page, ItemStack product, ShopTerms terms, double fee) {
        if (fee != Config.shopCreationPriceNormal) {
            show(player, product, terms, "The fee changed. Review it again.");
            return;
        }
        if (player.isDead()) return;
        if (!product.isSimilar(Utils.getPreferredItemInHand(player)) || ClickType.getPlayerClickType(player) != null) {
            player.closeInventory();
            player.sendMessage("The product or selection changed. Start again. Nothing was charged.");
            return;
        }
        // The normal command owns material permissions, bounds, slots, funds, event vetoes and selection.
        plugin.getShopCommand().executeMenuAction(player, "create", Integer.toString(terms.amount()),
                Double.toString(terms.buyPrice()), Double.toString(terms.sellPrice()));
        if (!menus.isCurrent(player, page)) return;
        if (ClickType.getPlayerClickType(player) instanceof ClickType.CreateClickType) {
            player.closeInventory();
        } else {
            show(player, product, terms, "Could not continue. Check chat. Draft kept.");
        }
    }
}
