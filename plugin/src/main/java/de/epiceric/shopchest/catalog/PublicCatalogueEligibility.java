package de.epiceric.shopchest.catalog;

/** Shared public-discovery eligibility policy. Featured and exported offers remain Customer-Buy only. */
public final class PublicCatalogueEligibility {

    private PublicCatalogueEligibility() {
    }

    public static boolean isEligible(PublicShopCandidate candidate) {
        return isEligible(candidate, ShopSearchRequest.Direction.BUY);
    }

    public static boolean isEligible(PublicShopCandidate candidate, ShopSearchRequest.Direction direction) {
        return candidate != null
                && candidate.kind() == PublicShopKind.NORMAL
                && !candidate.storefrontSuspended()
                && candidate.bundleAmount() > 0
                && candidate.price(direction) > 0.0D
                && Double.isFinite(candidate.price(direction));
    }
}
