package de.epiceric.shopchest.sql;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class OwnerStatisticsTest {
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0009-01faeaf01111");
    private static final UUID CUSTOMER = UUID.fromString("8652f547-caa0-432a-abaa-c04c71a372c2");
    private static final Instant NOW = Instant.parse("2026-03-30T09:00:00Z");
    private static final ZoneId ZONE = ZoneId.of("Europe/Amsterdam");

    @Test
    void countsOnlyRecordedNormalOwnerTradesInLocalCalendarDaysIncludingTheDstChange() throws Exception {
        try (var db = database()) {
            insert(db, "2026-03-29T22:00:00Z", "BUY", "Apple", 3, 0.1);
            insert(db, "2026-03-29T21:59:59Z", "BUY", "Apple", 1, 0.2);
            insert(db, "2026-03-23T23:00:00Z", "SELL", "Diamond", 2, 6);
            insert(db, "2026-03-23T22:59:59Z", "BUY", "Pear", 30, 7);
            insert(db, "2026-02-28T22:59:59Z", "BUY", "Outside", 50, 900);
            insert(db, "2026-03-30T09:00:01Z", "BUY", "Future", 80, 900);
            for (String change : new String[]{"admin=1", "player_uuid=vendor_uuid", "vendor_uuid=player_uuid"}) {
                insert(db, NOW.toString(), "BUY", "Excluded", 200, 999);
                db.createStatement().executeUpdate("UPDATE logs SET " + change + " WHERE id=last_insert_rowid()");
            }
            var report = OwnerStatistics.query(db, "logs", OWNER, NOW, ZONE, 3);
            assertEquals(1, report.period(1).sales());
            assertEquals(2, report.period(3).sales());
            assertEquals(0, report.period(3).purchases());
            var week = report.period(7);
            assertEquals(2, week.sales());
            assertEquals(1, week.purchases());
            assertEquals(0, new BigDecimal("0.30").compareTo(week.earned()));
            assertEquals(0, new BigDecimal("6").compareTo(week.spent()));
            assertEquals("Apple", week.bestSeller());
            assertEquals(4, week.unitsSold());
            assertEquals("Pear", report.period(30).bestSeller());
            assertEquals(30, report.period(30).bestSellerUnits());
            assertFalse(report.partial());
            assertThrows(IllegalArgumentException.class, () -> OwnerStatistics.query(db, "logs", OWNER, NOW, ZONE, 31));
        }
    }

    @Test
    void indexesAreRepeatableAndMalformedRowsProduceANoticeInsteadOfRevenue() throws Exception {
        try (var db = database()) {
            for (int i = 0; i < 2; i++) OwnerStatistics.ensureIndexes(db, "logs", true);
            try (var rows = db.createStatement().executeQuery(
                    "SELECT count(*) FROM sqlite_master WHERE type='index' AND tbl_name='logs'")) {
                assertTrue(rows.next());
                assertEquals(3, rows.getInt(1));
            }
            insert(db, NOW.toString(), "BAD", "Unknown", 2, 4);
            insert(db, NOW.toString(), "BUY", "Unknown", 0, 4);
            var report = OwnerStatistics.query(db, "logs", OWNER, NOW, ZONE, 7);
            assertTrue(report.partial());
            assertEquals(BigDecimal.ZERO, report.period(7).earned());
            assertEquals("", report.period(30).bestSeller());
        }
    }

    @Test
    void aDamagedHistoricalValueCannotHideValidTradesOrInflateEarnings() throws Exception {
        try (var db = database(); var sql = db.createStatement()) {
            insert(db, NOW.toString(), "BUY", "Bread", 12, 4.25);
            for (String invalid : new String[]{"price='NaN'", "price=1e500", "amount=4294967297", "amount=2.5"}) {
                insert(db, NOW.toString(), "BUY", "Damaged", 1, 900);
                sql.executeUpdate("UPDATE logs SET " + invalid + " WHERE id=last_insert_rowid()");
            }
            var report = OwnerStatistics.query(db, "logs", OWNER, NOW, ZONE, 7);
            assertTrue(report.partial());
            assertEquals(1, report.period(7).sales());
            assertEquals(12, report.period(7).unitsSold());
            assertEquals(0, new BigDecimal("4.25").compareTo(report.period(7).earned()));
        }
    }

    private static Connection database() throws SQLException {
        var db = DriverManager.getConnection("jdbc:sqlite::memory:");
        db.createStatement().executeUpdate("CREATE TABLE logs (id INTEGER PRIMARY KEY,shop_id INTEGER,"
                + "time INTEGER,player_uuid TEXT, vendor_uuid TEXT,admin INTEGER,type TEXT,product_name TEXT,"
                + "amount INTEGER,price REAL)");
        return db;
    }

    private static void insert(Connection db, String when, String direction, String name, int items, double price)
            throws SQLException {
        try (var ps = db.prepareStatement("INSERT INTO logs VALUES(NULL,2,?,?,?,0,?,?,?,?)")) {
            ps.setLong(1, Instant.parse(when).toEpochMilli());
            ps.setString(2, CUSTOMER.toString());
            ps.setString(3, OWNER.toString());
            ps.setString(4, direction);
            ps.setString(5, name);
            ps.setInt(6, items);
            ps.setDouble(7, price);
            ps.executeUpdate();
        }
    }
}
