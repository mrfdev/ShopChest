package de.epiceric.shopchest.catalog;

import de.epiceric.shopchest.sql.ShopAuditRecord;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CatalogueCoverageTest {
    @Test
    void distinguishesStoredRowsOverTheLimitFromNewRowsAwaitingRefresh() {
        var rows = List.of(row(1, 3), row(2, 19), row(3, 42), row(4, 58));
        var coverage = CatalogueCoverage.from(rows, 2);
        assertEquals(2, coverage.omitted());
        assertFalse(coverage.excluded(19));
        assertTrue(coverage.excluded(42));
        assertTrue(coverage.excluded(58));
        assertFalse(coverage.excluded(59));
        assertFalse(CatalogueCoverage.from(rows, 4).excluded(58));
        assertEquals(0, CatalogueCoverage.from(List.of(), 2).omitted());
    }

    private static ShopAuditRecord row(int number, int id) {
        return new ShopAuditRecord(number, Integer.toString(id), "owner", "product",
                "1", "fixture", "0", "0", "0", "1", "0", "NORMAL");
    }
}
