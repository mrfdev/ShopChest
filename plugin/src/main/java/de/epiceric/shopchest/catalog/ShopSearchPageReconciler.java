package de.epiceric.shopchest.catalog;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** Revalidate only this page, preserving captured order and never replacing one product with another. */
public final class ShopSearchPageReconciler {
    private ShopSearchPageReconciler() {}

    public static ReconciledSearchPage reconcile(ShopSearchPage captured, Map<Integer, ListingStock> currentStock) {
        Map<Integer, PublicShopListing> updated = new HashMap<>();
        for (PublicShopListing listing : captured.listings()) {
            int id = listing.candidate().shopId();
            if (currentStock.get(id) != null) {
                updated.put(id, new PublicShopListing(listing.candidate(), listing.productTemplate(), currentStock.get(id)));
            }
        }
        return reconcileOffers(captured, updated);
    }

    public static ReconciledSearchPage reconcileOffers(ShopSearchPage captured, Map<Integer, PublicShopListing> current) {
        var retained = new ArrayList<PublicShopListing>();
        int transitions = 0;
        var direction = captured.request().direction();
        for (var previous : captured.listings()) {
            var now = current.get(previous.candidate().shopId());
            if (now == null || !previous.candidate().equals(now.candidate())
                    || !previous.productTemplate().isSimilar(now.productTemplate())) continue;
            var status = now.status(direction);
            if (status == PublicShopListing.Status.READY || status == PublicShopListing.Status.UNCHECKED) {
                if (previous.status(direction) != status) transitions++;
                retained.add(now);
            }
        }
        return new ReconciledSearchPage(retained, captured.listings().size() - retained.size() + transitions);
    }
}
