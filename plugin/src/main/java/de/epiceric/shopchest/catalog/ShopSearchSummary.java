package de.epiceric.shopchest.catalog;

/** Player-safe aggregate counts for one immutable search snapshot. */
public record ShopSearchSummary(
        int readyShops,
        int readyStorefronts,
        int insufficientShops,
        int uncheckedShops) {

    public ShopSearchSummary {
        if (readyShops < 0
                || readyStorefronts < 0
                || insufficientShops < 0
                || uncheckedShops < 0) {
            throw new IllegalArgumentException("Search summary counts cannot be negative");
        }
        if (readyStorefronts > readyShops) {
            throw new IllegalArgumentException("Storefront count cannot exceed shop count");
        }
    }
}
