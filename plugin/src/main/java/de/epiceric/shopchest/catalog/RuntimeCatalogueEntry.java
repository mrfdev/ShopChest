package de.epiceric.shopchest.catalog;

import de.epiceric.shopchest.utils.Utils;
import de.epiceric.shopchest.catalog.ShopSearchRequest.Category;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.UUID;

/** Immutable decoded projection of one persisted shop row used for discovery. */
public record RuntimeCatalogueEntry(
        int shopId,
        UUID ownerId,
        ItemStack productTemplate,
        int bundleAmount,
        double customerBuyPrice,
        double customerSellPrice,
        Location location,
        boolean marketplaceLocation,
        Category category,
        ProductVariant variant
) {
    public RuntimeCatalogueEntry(int shopId, UUID ownerId, ItemStack productTemplate, int bundleAmount,
                                 double customerBuyPrice, double customerSellPrice, Location location,
                                 boolean marketplaceLocation) {
        this(shopId, ownerId, productTemplate, bundleAmount, customerBuyPrice, customerSellPrice, location,
                marketplaceLocation, categoryFor(productTemplate.getType()), ProductVariant.from(productTemplate));
    }

    private static Category categoryFor(Material material) {
        return switch (material) {
            case BOOK, ENCHANTED_BOOK, WRITTEN_BOOK, WRITABLE_BOOK, KNOWLEDGE_BOOK -> Category.BOOKS;
            case POTION, SPLASH_POTION, LINGERING_POTION, TIPPED_ARROW -> Category.POTIONS;
            default -> {
                var item = material.asItemType();
                if (item == null) yield Category.OTHER;
                if (item.isEdible()) yield Category.FOOD;
                if (item.getMaxDurability() > 0) yield Category.GEAR;
                yield item.hasBlockType() ? Category.BLOCKS : Category.OTHER;
            }
        };
    }

    public Material material() { return productTemplate.getType(); }

    public boolean matches(ShopSearchRequest request, ItemStack heldSample) {
        if (!PublicCatalogueEligibility.isEligible(candidate(), request.direction())) return false;
        if (request.held()) return Utils.isItemSimilar(productTemplate, heldSample);
        if (request.material() != null && request.material().material() != material()) return false;
        if (request.category() != null && request.category() != Category.ALL && request.category() != category)
            return false;
        return variant.matches(request);
    }

    public RuntimeCatalogueEntry {
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(productTemplate, "productTemplate");
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(variant, "variant");
        productTemplate = productTemplate.clone();
        productTemplate.setAmount(1);
        location = location.clone();
    }

    @Override
    public ItemStack productTemplate() {
        return productTemplate.clone();
    }

    @Override
    public Location location() {
        return location.clone();
    }

    public PublicShopCandidate candidate() {
        return new PublicShopCandidate(
                shopId,
                ownerId,
                productTemplate.getType(),
                bundleAmount,
                customerBuyPrice,
                customerSellPrice,
                PublicShopKind.NORMAL,
                false);
    }
}
