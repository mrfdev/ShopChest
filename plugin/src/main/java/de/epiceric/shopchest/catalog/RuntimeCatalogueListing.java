package de.epiceric.shopchest.catalog;

import java.util.Objects;

/** One public listing together with a point-in-time stock inspection. */
public record RuntimeCatalogueListing(
        RuntimeCatalogueEntry entry,
        ListingStock stock,
        ListingCapacity capacity,
        PublicShopCandidate candidate
) {
    /** Capture the material on the server thread before sorting immutable values on a worker. */
    public RuntimeCatalogueListing(RuntimeCatalogueEntry entry, ListingStock stock, ListingCapacity capacity) {
        this(entry, stock, capacity, entry.candidate());
    }

    public RuntimeCatalogueListing {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(stock, "stock");
        Objects.requireNonNull(capacity, "capacity");
        Objects.requireNonNull(candidate, "candidate");
    }

    public RuntimeCatalogueListing(RuntimeCatalogueEntry entry, ListingStock stock) {
        this(entry, stock, ListingCapacity.unavailable());
    }
}
