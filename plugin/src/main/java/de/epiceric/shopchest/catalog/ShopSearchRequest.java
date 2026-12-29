package de.epiceric.shopchest.catalog;

import java.util.Locale;
import java.util.Objects;

/** A single direction and product selection. A held product is resolved privately by the player handler. */
public record ShopSearchRequest(
        ResolvedMaterial material, Direction direction, Category category, boolean held,
        Criterion enchantment, Criterion effect, int minimumSeconds, int requestedPage, boolean paginating) {

    public enum Direction { BUY, SELL }

    public enum Category {
        ALL, BLOCKS, GEAR, FOOD, BOOKS, POTIONS, OTHER;

        public String key() {
            return "category:" + name().toLowerCase(Locale.ROOT);
        }
    }

    /** Level zero means any level. Only vanilla registry paths are public. */
    public record Criterion(String key, int level) {
        public Criterion {
            if (!key.matches("[a-z0-9_]{1,48}") || level < 0 || level > 256)
                throw new IllegalArgumentException("Invalid product filter");
        }

        public boolean matches(String id, int actualLevel) {
            return key.equals(id) && (level == 0 || actualLevel == level);
        }

        String token() {
            return key + (level == 0 ? "" : ":" + level);
        }
    }

    public ShopSearchRequest(ResolvedMaterial material, int requestedPage) {
        this(material, Direction.BUY, null, false, null, null, 0, requestedPage, requestedPage > 1);
    }

    public ShopSearchRequest {
        Objects.requireNonNull(direction, "direction");
        if ((material == null ? 0 : 1) + (category == null ? 0 : 1) + (held ? 1 : 0) != 1
                || held && (enchantment != null || effect != null)
                || minimumSeconds < 0 || minimumSeconds > 0 && effect == null
                || requestedPage < 1) {
            throw new IllegalArgumentException("Invalid search");
        }
    }

    public boolean selling() {
        return direction == Direction.SELL;
    }

    /** Safe to put in a click event. Never serialize the held item, its name or its metadata. */
    public String canonicalQuery() {
        String target = held ? "held" : category != null ? category.key() : material.canonicalKey();
        return (selling() ? "sell " : "buy ") + target + filterArguments();
    }

    public String filterArguments() {
        return (enchantment == null ? "" : " enchant:" + enchantment.token())
                + (effect == null ? "" : " effect:" + effect.token())
                + (minimumSeconds == 0 ? "" : " duration:" + minimumSeconds);
    }
}
