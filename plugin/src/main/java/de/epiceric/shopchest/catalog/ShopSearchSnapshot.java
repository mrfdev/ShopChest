package de.epiceric.shopchest.catalog;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable candidate ordering and summary reused while a player paginates. */
public final class ShopSearchSnapshot {

    public static final int PAGE_SIZE = 4;

    private final ShopSearchRequest request;
    private final Instant capturedAt;
    private final List<PublicShopListing> orderedListings;
    private final ShopSearchSummary summary;

    private ShopSearchSnapshot(
            ShopSearchRequest request,
            Instant capturedAt,
            List<PublicShopListing> orderedListings,
            ShopSearchSummary summary) {
        this.request = request;
        this.capturedAt = capturedAt;
        this.orderedListings = List.copyOf(orderedListings);
        this.summary = summary;
    }

    public static ShopSearchSnapshot capture(
            ResolvedMaterial material,
            Instant capturedAt,
            Collection<PublicShopListing> candidateListings) {
        return capture(new ShopSearchRequest(material, 1), capturedAt, candidateListings);
    }

    /** Product filters run against the scoped catalogue before any inventory inspection. */
    public static ShopSearchSnapshot capture(
            ShopSearchRequest request, Instant capturedAt, Collection<PublicShopListing> candidateListings) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(capturedAt, "capturedAt");
        Objects.requireNonNull(candidateListings, "candidateListings");

        final List<PublicShopListing> ready = new ArrayList<>();
        final List<PublicShopListing> uncheckedListings = new ArrayList<>();
        final Set<UUID> readyOwners = new HashSet<>();
        int insufficient = 0;
        int unchecked = 0;

        for (PublicShopListing listing : candidateListings) {
            Objects.requireNonNull(listing, "candidateListings cannot contain null");
            final PublicShopCandidate candidate = listing.candidate();
            if (!PublicCatalogueEligibility.isEligible(candidate, request.direction())
                    || request.material() != null && candidate.baseMaterial() != request.material().material()) {
                continue;
            }

            switch (listing.status(request.direction())) {
                case READY -> {
                    ready.add(listing);
                    readyOwners.add(candidate.ownerId());
                }
                case INSUFFICIENT -> insufficient++;
                case UNCHECKED -> {
                    uncheckedListings.add(listing);
                    unchecked++;
                }
                case UNAVAILABLE -> {
                    // Unavailable records are intentionally omitted from public totals.
                }
            }
        }

        final List<PublicShopListing> ordered = new ArrayList<>(
                ready.size() + uncheckedListings.size());
        ordered.addAll(OwnerListingInterleaver.interleave(ready, request.direction()));
        ordered.addAll(OwnerListingInterleaver.interleave(uncheckedListings, request.direction()));
        return new ShopSearchSnapshot(
                request,
                capturedAt,
                ordered,
                new ShopSearchSummary(
                        ready.size(),
                        readyOwners.size(),
                        insufficient,
                        unchecked));
    }

    public ResolvedMaterial material() {
        return request.material();
    }

    public Instant capturedAt() {
        return capturedAt;
    }

    public List<PublicShopListing> orderedInStockListings() {
        return orderedListings.stream()
                .filter(listing -> listing.status(request.direction()) == PublicShopListing.Status.READY)
                .toList();
    }

    public List<PublicShopListing> orderedListings() {
        return orderedListings;
    }

    public ShopSearchSummary summary() {
        return summary;
    }

    public ShopSearchPage page(int requestedPage) {
        if (requestedPage < 1) {
            throw new IllegalArgumentException("requestedPage must be positive");
        }

        final int pageCount = Math.max(
                1,
                (orderedListings.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        final int page = Math.min(requestedPage, pageCount);
        final int fromIndex = Math.min((page - 1) * PAGE_SIZE, orderedListings.size());
        final int toIndex = Math.min(fromIndex + PAGE_SIZE, orderedListings.size());
        return new ShopSearchPage(
                request,
                capturedAt,
                orderedListings.subList(fromIndex, toIndex),
                page,
                pageCount,
                summary);
    }
}
