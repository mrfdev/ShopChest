package de.epiceric.shopchest.sql;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Normal-shop receipts from the owner's perspective. Never reads encoded products or customer names. */
public record OwnerStatistics(Map<Integer, Period> periods, boolean partial) {
    private static final int MAX_ROWS = 100_000;

    public OwnerStatistics {
        periods = Map.copyOf(periods);
    }

    public record Period(int sales, int purchases, long unitsSold, long unitsBought, BigDecimal earned,
                         BigDecimal spent, String bestSeller, long bestSellerUnits) {}

    public Period period(int days) {
        if (!periods.containsKey(days)) throw new IllegalArgumentException("Unrequested statistics period");
        return periods.get(days);
    }

    /** Additive indexes only. Historical MySQL UUID fields are TINYTEXT and need a prefix length. */
    static void ensureIndexes(Connection db, String table, boolean sqlite) throws SQLException {
        if (!table.matches("[a-zA-Z0-9_-]+")) throw new IllegalArgumentException("Invalid log table");
        var existing = new java.util.HashSet<String>();
        try (var statement = db.createStatement()) {
            if (!sqlite) {
                try (var rows = statement.executeQuery("SHOW INDEX FROM `" + table + "`")) {
                    while (rows.next()) existing.add(rows.getString("Key_name"));
                }
            }
            for (String column : new String[]{"vendor_uuid", "player_uuid", "shop_id"}) {
                String name = (sqlite ? table : "shopchest") + "_" + column + "_idx";
                if (existing.contains(name)) continue;
                // Older MySQL databases store time as text. Avoid an unsupported index on that field.
                String fields = sqlite ? column + ",time,id" : column + (column.endsWith("_uuid") ? "(36)" : "");
                statement.executeUpdate("CREATE INDEX " + (sqlite ? "IF NOT EXISTS " : "")
                        + "`" + name + "` ON `" + table + "` (" + fields + ")");
            }
        }
    }

    static OwnerStatistics query(Connection connection, String table, UUID owner, Instant now, ZoneId zone,
                                 int defaultDays) throws SQLException {
        if (defaultDays < 1 || defaultDays > 30) throw new IllegalArgumentException("Expected 1 to 30 days");
        var today = now.atZone(zone).toLocalDate();
        Map<Integer, Totals> windows = new HashMap<>();
        for (int days : new int[]{1, 7, 30, defaultDays}) {
            long start = today.minusDays(days - 1L).atStartOfDay(zone).toInstant().toEpochMilli();
            windows.put(days, new Totals(start));
        }
        // Keep the most recent records if a very busy owner exceeds the per-report read budget.
        String query = "SELECT time,type,product_name,amount,price FROM `" + table + "`"
                + " WHERE vendor_uuid=? AND admin=? AND vendor_uuid<>player_uuid AND time>=? AND time<=?"
                + " ORDER BY time DESC,id DESC LIMIT ?";
        boolean incomplete = false;
        try (var ps = connection.prepareStatement(query)) {
            ps.setString(1, owner.toString());
            ps.setBoolean(2, false);
            ps.setLong(3, windows.get(30).since);
            ps.setLong(4, now.toEpochMilli());
            ps.setInt(5, MAX_ROWS + 1);
            try (var rows = ps.executeQuery()) {
                int count = 0;
                while (rows.next()) {
                    if (++count > MAX_ROWS) {
                        incomplete = true;
                        break;
                    }
                    String type = rows.getString(2);
                    String product = rows.getString(3);
                    // SQLite's numeric affinity can keep text or silently truncate an invalid quantity.
                    // Parse legacy values explicitly so one damaged receipt cannot corrupt the totals.
                    long time;
                    int items;
                    BigDecimal price;
                    try {
                        time = Long.parseLong(rows.getString(1));
                        items = Integer.parseInt(rows.getString(4));
                        String raw = rows.getString(5);
                        if (raw == null || raw.length() > 64) throw new NumberFormatException();
                        price = new BigDecimal(raw);
                    } catch (NumberFormatException malformed) {
                        incomplete = true;
                        continue;
                    }
                    if (items <= 0 || !Double.isFinite(price.doubleValue()) || price.doubleValue() <= 0
                            || product == null || product.isBlank() || !("BUY".equals(type) || "SELL".equals(type))) {
                        incomplete = true;
                        continue;
                    }
                    for (Totals totals : windows.values()) {
                        if (time >= totals.since) totals.record(type.equals("BUY"), product, items, price);
                    }
                }
            }
        }
        Map<Integer, Period> result = new HashMap<>();
        windows.forEach((days, totals) -> result.put(days, totals.summary()));
        return new OwnerStatistics(result, incomplete);
    }

    private static final class Totals {
        final long since;
        final Map<String, Long> sold = new HashMap<>();
        BigDecimal earned = BigDecimal.ZERO, spent = BigDecimal.ZERO;
        int sales, purchases;
        long unitsSold, unitsBought;

        Totals(long since) {
            this.since = since;
        }

        void record(boolean customerBought, String product, int amount, BigDecimal price) {
            if (customerBought) {
                sales++;
                unitsSold += amount;
                earned = earned.add(price);
                sold.merge(product, (long) amount, Long::sum);
            } else {
                purchases++;
                unitsBought += amount;
                spent = spent.add(price);
            }
        }

        Period summary() {
            var best = sold.entrySet().stream().min(Map.Entry.<String, Long>comparingByValue().reversed()
                    .thenComparing(Map.Entry.comparingByKey())).orElse(null);
            return new Period(sales, purchases, unitsSold, unitsBought, earned, spent,
                    best == null ? "" : best.getKey(), best == null ? 0 : best.getValue());
        }
    }
}
