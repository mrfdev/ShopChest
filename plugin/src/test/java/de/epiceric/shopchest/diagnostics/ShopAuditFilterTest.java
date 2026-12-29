package de.epiceric.shopchest.diagnostics;

import de.epiceric.shopchest.sql.ShopAuditRecord;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ShopAuditFilterTest {
    private static final UUID OWNER = UUID.randomUUID();

    @Test
    void combinesAllFiveFiltersAndCanonicalizesThePageCommandUsingTheResolvedOwner() {
        var query = parse("world:Market", "owner:.Trader", "product:minecraft:stone", "state:blocked", "age:7d", "2");
        assertEquals(2, query.page());
        assertTrue(query.explicitPage());
        var filter = query.filter();
        assertEquals(OWNER, filter.ownerUuid());
        assertTrue(filter.matches(row("market", "stone", 7L, true)));
        assertFalse(filter.matches(row("market", "stone", 6L, true)));
        assertFalse(filter.matches(row("market", "stone", null, true)));
        assertFalse(filter.matches(row("market", "stone", 7L, false)));
        assertFalse(filter.matches(row("world", "stone", 7L, true)));
        assertFalse(filter.matches(row("market", "cobblestone", 7L, true)));
        var replay = parse((filter.pageSelector() + " 1").split(" "));
        assertEquals(filter, replay.filter());
        assertTrue(replay.explicitPage());
        assertFalse(filter.pageSelector().contains(".Trader"));
    }

    @Test
    void neverInventsAgeOrBroadensInvalidFilters() {
        assertTrue(parse("age:unknown").filter().matches(row("world", "stone", null, false)));
        assertFalse(parse("age:newer-3d").filter().matches(row("world", "stone", null, false)));
        assertTrue(parse("age:newer-3d").filter().matches(row("world", "stone", 2L, false)));
        assertTrue(parse("state:ready").filter().matches(row("world", "stone", null, false)));
        assertTrue(parse("all", "2").filter().reviewOnly());
        assertTrue(parse(".Trader").filter().reviewOnly());
        assertFalse(parse("product:stone").filter().reviewOnly());
        for (String invalid : List.of("all 0", "age:0d", "age:-2d", "age:99999999999999d", "world:",
                "world:one world:two", "age:unknown age:2d", "state:typo", "owner:unknown",
                "owner:.Trader owner:.Trader", "product:bad/key", "all 9999999999999", "foo:bar")) {
            assertThrows(IllegalArgumentException.class, () -> parse(invalid.split(" ")), invalid);
        }
    }

    private ShopAuditFilter.Request parse(String... args) {
        return ShopAuditFilter.parse(List.of(args), user ->
                user.equals(".Trader") || user.equals(OWNER.toString()) ? OWNER : null);
    }

    private ShopAuditFinding row(String world, String product, Long age, boolean blocked) {
        var record = new ShopAuditRecord(1,"1",OWNER.toString(),null,"1",world,"0","64","0","2","0","NORMAL");
        return new ShopAuditFinding(record, ShopAuditFinding.Inspection.CHECKED,
                blocked ? Set.of(ShopAuditIssue.BLOCKED_DISPLAY) : Set.of(), product, age);
    }
}
