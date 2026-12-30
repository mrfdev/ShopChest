package de.epiceric.shopchest.command;

import de.epiceric.shopchest.catalog.ListingAvailability;
import de.epiceric.shopchest.catalog.ListingCapacity;
import de.epiceric.shopchest.catalog.ListingCapacityState;
import de.epiceric.shopchest.catalog.ListingStock;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Builds availability-aware rows for {@code /shops search}. */
final class ShopSearchListingCard {

    static final TextColor VERIFIED = TextColor.color(0x7DDB9A);
    static final TextColor WARNING = TextColor.color(0xFFD166);
    static final TextColor PRIMARY = TextColor.color(0xF1F5F9);
    static final TextColor MUTED = TextColor.color(0x8796A5);
    static final TextColor DIVIDER = TextColor.color(0x355766);

    private ShopSearchListingCard() {
    }

    static List<Component> render(
            int bundleAmount,
            Component itemName,
            String formattedBundlePrice,
            String formattedUnitPrice,
            Component storefront,
            ListingStock stock
    ) {
        Objects.requireNonNull(stock, "stock");
        if (stock.availability() != ListingAvailability.IN_STOCK
                && stock.availability() != ListingAvailability.UNCHECKED)
            throw new IllegalArgumentException("Expected an in-stock or unchecked listing");
        return card(bundleAmount, itemName, formattedBundlePrice, formattedUnitPrice, storefront,
                false, stock.availability() == ListingAvailability.UNCHECKED, stock.completeBundles());
    }

    static List<Component> renderSale(int bundleAmount, Component itemName, String formattedBundlePrice,
                                      String formattedUnitPrice, Component storefront, ListingCapacity capacity) {
        if (capacity.state() != ListingCapacityState.CAN_ACCEPT && capacity.state() != ListingCapacityState.UNCHECKED)
            throw new IllegalArgumentException("Expected available or unchecked capacity");
        return card(bundleAmount, itemName, formattedBundlePrice, formattedUnitPrice, storefront,
                true, capacity.state() == ListingCapacityState.UNCHECKED, capacity.completeBundles());
    }

    private static List<Component> card(int bundleAmount, Component itemName, String formattedBundlePrice,
                                        String formattedUnitPrice, Component storefront, boolean selling,
                                        boolean unchecked, int bundles) {
        Objects.requireNonNull(itemName, "itemName");
        Objects.requireNonNull(formattedBundlePrice, "formattedBundlePrice");
        Objects.requireNonNull(formattedUnitPrice, "formattedUnitPrice");
        Objects.requireNonNull(storefront, "storefront");
        if (bundleAmount <= 0) {
            throw new IllegalArgumentException("bundleAmount must be positive");
        }
        final TextColor accent = unchecked ? WARNING : VERIFIED;
        final List<Component> lines = new ArrayList<>(unchecked ? 3 : 2);
        lines.add(Component.text(unchecked ? "◇ " : "◆ ", accent)
                .append(Component.text((selling ? "Sell " : "") + bundleAmount + "x ", PRIMARY))
                .append(itemName.color(PRIMARY))
                .append(Component.text(" for ", MUTED))
                .append(Component.text(
                        formattedBundlePrice,
                        accent,
                        TextDecoration.BOLD))
                .append(Component.text(
                        " (" + formattedUnitPrice + " each)",
                        MUTED)));

        Component status = Component.text("  ", MUTED)
                .append(storefront)
                .append(Component.text("  •  ", DIVIDER));
        if (unchecked) {
            status = status.append(Component.text(
                            selling ? "⚠ CAPACITY UNCHECKED" : "⚠ STOCK UNCHECKED",
                            WARNING,
                            TextDecoration.BOLD)
                    .hoverEvent(HoverEvent.showText(Component.text(
                            "The database confirms this offer and its terms, but the chest "
                                    + "cannot be inspected until its chunk is loaded.",
                            PRIMARY))));
        } else {
            status = status.append(Component.text(
                    (selling ? "✓ Room for " : "✓ ") + bundles + " full "
                            + plural(bundles, "bundle", "bundles") + (selling ? "" : " available"),
                    VERIFIED));
        }
        lines.add(status);

        if (unchecked) {
            lines.add(Component.text(
                    selling ? "  ↳ Visit the shop to check room for your items"
                            : "  ↳ Registered offer; visit to load its chunk and verify stock",
                    MUTED));
        }
        return List.copyOf(lines);
    }

    private static String plural(int amount, String singular, String plural) {
        return amount == 1 ? singular : plural;
    }
}
