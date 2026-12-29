package de.epiceric.shopchest.catalog;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProductVariantTest {
    private final ShopSearchRequestParser parser = new ShopSearchRequestParser(
            new MaterialKeyResolver(key -> key.getKey().equals("potion") ? Material.POTION : null, material -> true));

    @Test
    void levelsAndDurationsMustDescribeTheSameEffect() {
        var variant = new ProductVariant(Map.of("mending", 1), List.of(
                new ProductVariant.Effect("speed", 2, 1800),
                new ProductVariant.Effect("strength", 1, 9600)));
        assertEquals("Mending I, Speed II (1:30), Strength I (8:00)", variant.summary());
        assertTrue(variant.matches(query("potion effect:speed:2 duration:90 enchant:mending")));
        assertFalse(variant.matches(query("potion effect:speed:2 duration:91")));
        assertFalse(variant.matches(query("potion effect:strength:2")));
        assertFalse(variant.matches(query("potion enchant:sharpness")));
        assertTrue(variant.matches(query("potion")));
    }

    @Test
    void publicLabelsExcludeArbitraryMetadataAndBoundLongLists() {
        var variant = new ProductVariant(Map.of("silk_touch", 1, "mending", 1, "efficiency", 5, "unbreaking", 3),
                List.of());
        assertEquals("Efficiency V, Mending I, Silk touch I +1", variant.summary());
        assertTrue(ProductVariant.NONE.summary().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new ProductVariant(Map.of("private:tag", 1), List.of()));
        var infinity = new ProductVariant(Map.of(), List.of(new ProductVariant.Effect("speed", 1, -1)));
        assertTrue(infinity.matches(query("potion effect:speed duration:999999")));
        assertEquals("Speed I (∞)", infinity.summary());
    }

    @Test
    void heldSearchKeepsPrivateComponentsSignificantAndIgnoresStackAmount() {
        var entry = new RuntimeCatalogueEntry(1, java.util.UUID.randomUUID(),
                new TestItemStack(Material.POTION, 8, "one"), 8, 0, 20,
                new org.bukkit.Location(null, 4, 5, 6), true, ShopSearchRequest.Category.POTIONS, ProductVariant.NONE);
        assertTrue(entry.matches(query("sell held"), new TestItemStack(Material.POTION, 2, "one")));
        assertFalse(entry.matches(query("sell held"), new TestItemStack(Material.POTION, 8, "two")));
        assertFalse(entry.matches(query("sell held"), null));
        assertFalse(entry.matches(query("buy held"), new TestItemStack(Material.POTION, 2, "one")));
        assertTrue(entry.matches(query("sell category:potions"), null));
        assertFalse(entry.matches(query("sell category:food"), null));
        assertFalse(entry.matches(query("sell category:potions effect:speed"), null));
        assertTrue(entry.matches(query("sell potion"), null));
    }

    private ShopSearchRequest query(String text) {
        return parser.parse(List.of(text.split(" "))).orElseThrow();
    }
}
