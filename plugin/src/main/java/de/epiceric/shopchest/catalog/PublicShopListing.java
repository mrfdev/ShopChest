package de.epiceric.shopchest.catalog;

import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.function.Supplier;

/** Immutable product and point-in-time evidence for both offer directions. */
public final class PublicShopListing {
    public enum Status { READY, INSUFFICIENT, UNCHECKED, UNAVAILABLE }

    private final PublicShopCandidate candidate;
    private final Supplier<ItemStack> product;
    private final ListingStock stock;
    private final ListingCapacity capacity;

    public PublicShopListing(PublicShopCandidate candidate, ItemStack productTemplate, ListingStock stock) {
        this(candidate, productTemplate, stock, ListingCapacity.unavailable());
    }

    public PublicShopListing(PublicShopCandidate candidate, ItemStack productTemplate,
                             ListingStock stock, ListingCapacity capacity) {
        this(candidate, copyOf(productTemplate), stock, capacity);
        if (productTemplate.getType() != candidate.baseMaterial())
            throw new IllegalArgumentException("Product material must match its candidate");
    }

    /** Reuse the immutable catalogue template instead of cloning every item again for every viewer. */
    public PublicShopListing(RuntimeCatalogueListing current) {
        this(current.candidate(), current.entry()::productTemplate, current.stock(), current.capacity());
    }

    private PublicShopListing(PublicShopCandidate candidate, Supplier<ItemStack> product,
                              ListingStock stock, ListingCapacity capacity) {
        this.candidate = Objects.requireNonNull(candidate);
        this.product = product;
        this.stock = Objects.requireNonNull(stock);
        this.capacity = Objects.requireNonNull(capacity);
    }

    private static Supplier<ItemStack> copyOf(ItemStack item) {
        ItemStack snapshot = item.clone();
        snapshot.setAmount(1);
        return snapshot::clone;
    }

    public PublicShopCandidate candidate() { return candidate; }
    public ItemStack productTemplate() { return product.get(); }
    public ListingStock stock() { return stock; }
    public ListingCapacity capacity() { return capacity; }

    public Status status(ShopSearchRequest.Direction direction) {
        if (direction == ShopSearchRequest.Direction.SELL) {
            return switch (capacity.state()) {
                case CAN_ACCEPT -> Status.READY;
                case FULL -> Status.INSUFFICIENT;
                case UNCHECKED -> Status.UNCHECKED;
                case UNAVAILABLE -> Status.UNAVAILABLE;
            };
        }
        return switch (stock.availability()) {
            case IN_STOCK -> Status.READY;
            case OUT_OF_STOCK -> Status.INSUFFICIENT;
            case UNCHECKED -> Status.UNCHECKED;
            case UNAVAILABLE -> Status.UNAVAILABLE;
        };
    }
}
