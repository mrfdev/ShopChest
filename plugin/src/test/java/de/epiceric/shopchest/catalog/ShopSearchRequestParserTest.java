package de.epiceric.shopchest.catalog;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopSearchRequestParserTest {

    private final ShopSearchRequestParser parser = new ShopSearchRequestParser(
            new MaterialKeyResolver(key -> Map.of(
                    NamespacedKey.minecraft("stone_bricks"), Material.STONE_BRICKS,
                    NamespacedKey.minecraft("music_disc_5"), Material.MUSIC_DISC_5)
                    .get(key),
                    material -> true));

    @Test
    void resolvesTheCompleteJoinedMaterialBeforeTreatingANumberAsAPage() {
        final ShopSearchRequest request = parser.parse(List.of("music", "disc", "5"))
                .orElseThrow();

        assertEquals(Material.MUSIC_DISC_5, request.material().material());
        assertEquals(1, request.requestedPage());
    }

    @Test
    void usesATrailingPositiveIntegerAsThePageOnlyAfterFullResolutionFails() {
        final ShopSearchRequest request = parser.parse(List.of("music_disc_5", "2"))
                .orElseThrow();

        assertEquals(Material.MUSIC_DISC_5, request.material().material());
        assertEquals("minecraft:music_disc_5", request.material().canonicalKey());
        assertEquals(2, request.requestedPage());
    }

    @Test
    void explicitCustomerSaleStillResolvesNumberedMaterialsAndPages() {
        var request = parser.parse(List.of("sell", "music", "disc", "5", "2")).orElseThrow();
        assertEquals(Material.MUSIC_DISC_5, request.material().material());
        assertEquals(2, request.requestedPage());
        assertEquals(ShopSearchRequest.Direction.SELL, request.direction());
        assertEquals(ShopSearchRequest.Direction.BUY, parser.parse(List.of("stone", "bricks")).orElseThrow().direction());
    }

    @Test
    void structuredFiltersAndSpecialTargetsAreExplicitAndFailClosed() {
        assertTrue(parser.parse(List.of("buy", "category:books", "enchant:mending:1")).isPresent());
        assertTrue(parser.parse(List.of("sell", "held", "2")).isPresent());
        assertTrue(parser.parse(List.of("stone", "bricks", "effect:speed:2", "duration:60", "4")).isPresent());
        var request = parser.parse(List.of("SELL", "category:potions", "duration:60", "effect:speed:2", "3")).orElseThrow();
        assertEquals("sell category:potions effect:speed:2 duration:60", request.canonicalQuery());
        assertEquals(3, request.requestedPage());
        assertTrue(request.paginating());
        for (String invalid : List.of("category:unknown", "stone_bricks effect:speed:0",
                "held effect:speed", "stone_bricks duration:60", "stone_bricks duration:-1",
                "stone_bricks effect:speed effect:haste", "stone_bricks enchant:x:2:3",
                "stone_bricks lore:foo", "category:all 0", "held stone_bricks", "sell", "sell sell held")) {
            assertTrue(parser.parse(List.of(invalid.split(" "))).isEmpty(), invalid);
        }
    }

    @Test
    void rejectsMissingMaterialsAndNonPositiveOrOverflowingPages() {
        assertTrue(parser.parse(List.of()).isEmpty());
        assertTrue(parser.parse(List.of("stone_bricks", "0")).isEmpty());
        assertTrue(parser.parse(List.of("stone_bricks", "-1")).isEmpty());
        assertTrue(parser.parse(List.of("stone_bricks", "999999999999999999999")).isEmpty());
        assertTrue(parser.parse(List.of("not_a_material", "2")).isEmpty());
    }
}
