package de.epiceric.shopchest.catalog;

import de.epiceric.shopchest.sql.ShopAuditRecord;

import java.util.List;

/** Only keep the bounds of the omitted tail of the database's ordered, auto-incrementing shop IDs. */
record CatalogueCoverage(int omitted, Integer firstId, Integer lastId) {
    static final CatalogueCoverage COMPLETE = new CatalogueCoverage(0, null, null);

    static CatalogueCoverage from(List<ShopAuditRecord> records, int limit) {
        if (records.size() <= limit) return COMPLETE;
        return new CatalogueCoverage(records.size() - limit, records.get(limit).parsedId(),
                records.getLast().parsedId());
    }

    boolean excluded(int shopId) {
        return firstId != null && lastId != null && shopId >= firstId && shopId <= lastId;
    }
}
