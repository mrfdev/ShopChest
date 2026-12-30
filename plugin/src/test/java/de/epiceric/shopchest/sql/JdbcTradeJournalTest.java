package de.epiceric.shopchest.sql;

import de.epiceric.shopchest.sql.TradeReceipt.Action;
import de.epiceric.shopchest.trade.TradeSettlement.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static de.epiceric.shopchest.trade.TradeSettlement.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class JdbcTradeJournalTest {
    @TempDir Path temp;
    private final UUID customer = UUID.randomUUID();
    private final UUID vendor = UUID.randomUUID();
    private final JdbcTradeJournal journal = new JdbcTradeJournal("fixture_");
    private final TradeReceipt offer = offer(9, customer, vendor);
    private static final Result SUCCESS = new Result(FINALIZED, "verified");

    private TradeReceipt offer(int shop, UUID buyer, UUID seller) {
        return new TradeReceipt(UUID.randomUUID(), shop, buyer, ".bedrock", seller, "owner",
                false, "world", 1, 2, 3, Action.BUY, 2, 3.75, "custom", "item_bytes", true);
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + temp.resolve("recovery.db"));
    }

    @BeforeEach void create() throws SQLException {
        try (var db = connect(); var stmt = db.createStatement()) {
            var schema = new SQLite(null);
            schema.tableShops = "fixture_shops";
            stmt.execute(schema.getQueryCreateTableShops());
            schema.tableLogs = "fixture_economy_logs";
            stmt.execute(schema.getQueryCreateTableLog());
            assertEquals(0, journal.initialize(db));
        }
    }

    @Test
    void receiptLookupWorksOnQueryOnlyConnectionWithoutReleasingHoldsOrShowingPrivateItems() throws Exception {
        try (var db = connect(); var stmt = db.createStatement()) {
            assertTrue(journal.reserve(db, offer));
            stmt.execute("PRAGMA query_only=ON");
            assertTrue(journal.inspect(db, UUID.randomUUID()).isEmpty());
            var inspection = journal.inspect(db, offer.id()).orElseThrow();
            assertEquals("PENDING", inspection.state());
            assertEquals("reserved", inspection.stage());
            assertTrue(inspection.holds().contains("account:" + customer));
            assertTrue(inspection.holds().contains("shop:9"));
            assertEquals(3, inspection.holds().size());
            assertFalse(inspection.toString().contains("item_bytes"));
            assertEquals(inspection, journal.inspect(db, offer.id()).orElseThrow());
            assertTrue(journal.isHeld(9));
            stmt.execute("PRAGMA query_only=OFF");
            journal.finish(db, offer, SUCCESS);
            stmt.execute("PRAGMA query_only=ON");
            var terminal = journal.inspect(db, offer.id()).orElseThrow();
            assertEquals("FINALIZED", terminal.state());
            assertTrue(terminal.holds().isEmpty());
            assertFalse(terminal.updated().isBefore(inspection.created()));
        }
    }

    private TradeReceipt fee(Action action, int shopId) {
        return new TradeReceipt(UUID.randomUUID(), shopId, customer, ".bedrock", customer, ".bedrock",
                false, "world", 1, 2, 3, action, 2, 5, "custom", "item_bytes", false);
    }

    private Database.PersistedShopRow shopRow() {
        return shopRow("world", 1, 2, 3);
    }

    private Database.PersistedShopRow shopRow(String world, int x, int y, int z) {
        return new Database.PersistedShopRow(-1, customer.toString(), "item_bytes", 2, world, x, y, z, 10, 4, "NORMAL");
    }

    @Test void coldCreationChecksBothPhysicalBlocksWithoutParsingOrReservingExistingShops() throws SQLException {
        var single = ShopSite.single(shopRow());
        var other = new ShopSite("world", 2, 2, 3, 1, 3);
        var charge = fee(Action.CREATE, -1);
        try (var db = connect(); var sql = db.createStatement()) {
            int id = Database.saveShop(db, "fixture_shops", shopRow(), true);
            sql.executeUpdate("UPDATE fixture_shops SET product='unreadable',vendor='unknown',shoptype='ADMIN'");
            sql.execute("PRAGMA query_only=ON");
            assertEquals(Database.CreationCheck.OCCUPIED, journal.prepareCreation(db, single, null));
            assertEquals(Database.CreationCheck.OCCUPIED, journal.prepareCreation(db, single, charge));
            assertEquals(Database.CreationCheck.OCCUPIED, journal.prepareCreation(db, other, null));
            assertTrue(journal.inspect(db, charge.id()).isEmpty());
            sql.execute("PRAGMA query_only=OFF");
            assertThrows(SQLException.class, () -> Database.saveShop(db, "fixture_shops", shopRow(), true));
            var neighbor = shopRow("world", 2, 2, 3);
            assertThrows(SQLException.class, () -> Database.saveShop(db, "fixture_shops", neighbor, true, other));
            assertTrue(Database.saveShop(db, "fixture_shops", neighbor, true) > id);
            assertTrue(Database.saveShop(db, "fixture_shops", shopRow("world", 1, 3, 3), true) > id);
            assertTrue(Database.saveShop(db, "fixture_shops", shopRow("other", 1, 2, 3), true) > id);
            try (var result = sql.executeQuery("SELECT COUNT(*),MIN(id) FROM fixture_shops")) {
                assertTrue(result.next());
                assertEquals(4, result.getInt(1));
                assertEquals(id, result.getInt(2));
            }
        }
    }

    @Test void oppositeSidesRacingToInsertCanOnlyCreateOneShop() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var results = java.util.stream.IntStream.range(1, 3)
                    .mapToObj(x -> pool.submit(() -> {
                        try (var db = connect()) {
                            var site = new ShopSite("world", x, 2, 3, 3 - x, 3);
                            start.await();
                            try {
                                return Database.saveShop(db, "fixture_shops", shopRow("world", x, 2, 3), true, site) > 0;
                            } catch (SQLException conflict) {
                                if (!conflict.getMessage().contains("already occupied")) throw conflict;
                                return false;
                            }
                        }
                    })).toList();
            start.countDown();
            assertNotEquals(results.get(0).get(10, TimeUnit.SECONDS), results.get(1).get(10, TimeUnit.SECONDS));
        }
        try (var db = connect(); var sql = db.createStatement(); var rows = sql.executeQuery("SELECT COUNT(*) FROM fixture_shops")) {
            assertTrue(rows.next());
            assertEquals(1, rows.getInt(1));
        }
    }

    @Test void legacyConflictsBlockNewRowsAndRemainAvailableToAudit() throws SQLException {
        try (var db = connect(); var sql = db.createStatement()) {
            Database.saveShop(db, "fixture_shops", shopRow(), true);
            sql.executeUpdate("INSERT INTO fixture_shops (vendor,product,amount,world,x,y,z,buyprice,sellprice,shoptype) "
                    + "SELECT vendor,product,amount,world,x,y,z,buyprice,sellprice,shoptype FROM fixture_shops");
            var before = Database.queryShopAuditRecords(db, "fixture_shops");
            assertEquals(2, before.size());
            assertEquals(Database.CreationCheck.OCCUPIED, journal.prepareCreation(db, ShopSite.single(shopRow()), null));
            assertThrows(SQLException.class, () -> Database.saveShop(db, "fixture_shops", shopRow(), true));
            assertEquals(before, Database.queryShopAuditRecords(db, "fixture_shops"));
        }
    }

    @Test void oppositeHalfHonorsUnresolvedSiteAndLateConflictPreservesPaymentForReview() throws SQLException {
        var charge = fee(Action.CREATE, -1);
        var pair = new ShopSite("world", 1, 2, 3, 1, 4);
        var flipped = new ShopSite("world", 1, 2, 4, 1, 3);
        try (var db = connect()) {
            assertEquals(Database.CreationCheck.READY, journal.prepareCreation(db, pair, charge));
        }
        try (var db = connect()) {
            var reopened = new JdbcTradeJournal("fixture_");
            assertEquals(1, reopened.initialize(db));
            assertEquals(Database.CreationCheck.HELD, reopened.prepareCreation(db, flipped, null));
            // Simulate an independent write after preflight. The receipt and holds must roll back together.
            Database.saveShop(db, "fixture_shops", shopRow("world", 1, 2, 4), true);
            assertThrows(SQLException.class, () -> reopened.createShop(db, charge, shopRow(), true, pair));
            var evidence = reopened.inspect(db, charge.id()).orElseThrow();
            assertEquals("PENDING", evidence.state());
            assertEquals(2, evidence.holds().size());
            assertEquals(Database.CreationCheck.OCCUPIED, reopened.prepareCreation(db, pair, null));
        }
    }

    @Test void paidCreationCommitsExactlyOneShopAndRemovalReservesOneRefund() throws SQLException {
        var charge = fee(Action.CREATE, -1);
        int id;
        try (var db = connect()) {
            assertTrue(journal.reserve(db, charge));
            assertFalse(journal.reserve(db, fee(Action.CREATE, -1)));
            assertFalse(journal.reserve(db, offer));
            id = journal.createShop(db, charge, shopRow(), true, ShopSite.single(shopRow()));
            assertTrue(id > 0);
            assertThrows(SQLException.class, () -> journal.createShop(db, charge, shopRow(), true, ShopSite.single(shopRow())));
            assertEquals(0, journal.initialize(db));
        }
        var refund = fee(Action.REFUND, id);
        try (var db = connect(); var stmt = db.createStatement()) {
            try (var row = stmt.executeQuery("SELECT COUNT(*) FROM fixture_shops")) {
                assertTrue(row.next());
                assertEquals(1, row.getInt(1));
            }
            assertTrue(journal.reserve(db, refund));
            assertFalse(journal.reserve(db, fee(Action.REFUND, id)));
            try (var row = stmt.executeQuery("SELECT COUNT(*) FROM fixture_shops")) {
                assertTrue(row.next());
                assertEquals(0, row.getInt(1));
            }
        }
        try (var db = connect(); var stmt = db.createStatement()) {
            assertEquals(1, journal.initialize(db));
            assertFalse(journal.reserve(db, refund));
            journal.finish(db, refund, new Result(REFUNDED, "paid"));
            assertThrows(SQLException.class, () -> journal.reserve(db, fee(Action.REFUND, id)));
            assertEquals(0, journal.initialize(db));
            try (var row = stmt.executeQuery("SELECT COUNT(*) FROM fixture_economy_logs")) {
                assertTrue(row.next());
                assertEquals(0, row.getInt(1));
            }
        }
    }

    @Test void failedCreationLeavesEvidenceAndFailedDeletionCannotAuthorizeAPayout() throws SQLException {
        try (var db = connect(); var stmt = db.createStatement()) {
            var charge = fee(Action.CREATE, -1);
            assertTrue(journal.reserve(db, charge));
            stmt.execute("CREATE TRIGGER blocked BEFORE INSERT ON fixture_shops BEGIN SELECT RAISE(FAIL,'blocked'); END");
            assertThrows(SQLException.class, () -> journal.createShop(db, charge, shopRow(), true, ShopSite.single(shopRow())));
            assertEquals(1, journal.initialize(db));
            assertFalse(journal.reserve(db, offer));
            journal.finish(db, charge, new Result(REFUNDED, "test-reconciled"));
            stmt.execute("DROP TRIGGER blocked");
            int id = Database.saveShop(db, "fixture_shops", shopRow(), true);
            stmt.execute("CREATE TRIGGER keep BEFORE DELETE ON fixture_shops BEGIN SELECT RAISE(FAIL,'keep'); END");
            assertThrows(SQLException.class, () -> journal.reserve(db, fee(Action.REFUND, id)));
            assertEquals(0, journal.initialize(db));
            try (var rows = stmt.executeQuery("SELECT COUNT(*) FROM fixture_shops")) {
                assertTrue(rows.next());
                assertEquals(1, rows.getInt(1));
            }
        }
    }

    @Test void holdSurvivesReopenAndBlocksUnrefundedDeletionUntilReconciled() throws SQLException {
        UUID owner = customer;
        int shopId;
        TradeReceipt ticket;
        try (var db = connect()) {
            shopId = Database.saveShop(db, "fixture_shops", shopRow(), true);
            ticket = offer(shopId, vendor, owner);
            assertTrue(journal.reserve(db, ticket));
            assertTrue(journal.isHeld(shopId));
        }
        try (var db = connect()) {
            var reopened = new JdbcTradeJournal("fixture_");
            assertEquals(1, reopened.initialize(db));
            assertTrue(reopened.isHeld(shopId));
            assertThrows(SQLException.class, () -> reopened.deleteUnheld(db, shopId));
            reopened.finish(db, ticket, new Result(REVIEW, "unknown-credit"));
            assertTrue(reopened.isHeld(shopId));
            assertThrows(SQLException.class, () -> reopened.deleteUnheld(db, shopId));
            var later = new JdbcTradeJournal("fixture_");
            assertEquals(1, later.initialize(db));
            assertTrue(later.isHeld(shopId));
            int anotherId = Database.saveShop(db, "fixture_shops", shopRow("world", 4, 2, 3), true);
            TradeReceipt aborted = offer(anotherId, UUID.randomUUID(), UUID.randomUUID());
            assertTrue(later.reserve(db, aborted));
            later.finish(db, aborted, new Result(FAILED, "cancelled"));
            assertFalse(later.isHeld(anotherId));
            later.deleteUnheld(db, anotherId);
            assertThrows(SQLException.class, () -> later.deleteUnheld(db, anotherId));
        }
    }

    @Test void restartNeverReplaysAndHoldsShopAndBothAccounts() throws SQLException {
        try (var first = connect()) {
            assertTrue(journal.reserve(first, offer));
        }
        try (var afterCrash = connect()) {
            assertEquals(1, journal.initialize(afterCrash));
            assertFalse(journal.reserve(afterCrash, offer));
            assertFalse(journal.reserve(afterCrash, offer(10, vendor, UUID.randomUUID())));
            assertFalse(journal.reserve(afterCrash, offer(11, customer, UUID.randomUUID())));
            assertFalse(journal.reserve(afterCrash, offer(9, UUID.randomUUID(), UUID.randomUUID())));
            assertEquals(1, journal.initialize(afterCrash));
            journal.finish(afterCrash, offer, new Result(REVIEW, "debit"));
            assertThrows(SQLException.class, () -> journal.finish(afterCrash, offer, SUCCESS));
        }
        try (var next = connect()) {
            assertEquals(1, journal.initialize(next));
            assertFalse(journal.reserve(next, offer(9, UUID.randomUUID(), UUID.randomUUID())));
            assertTrue(journal.reserve(next, offer(12, UUID.randomUUID(), UUID.randomUUID())));
        }
    }

    @Test void concurrentReservationsHaveOneWinner() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var results = java.util.stream.IntStream.range(0, 2)
                    .mapToObj(i -> pool.submit(() -> {
                        try (var db = connect()) {
                            start.await();
                            return journal.reserve(db, offer(9, UUID.randomUUID(), UUID.randomUUID()));
                        }
                    })).toList();
            start.countDown();
            assertNotEquals(results.get(0).get(10, TimeUnit.SECONDS), results.get(1).get(10, TimeUnit.SECONDS));
        }
        try (var db = connect()) { assertEquals(1, journal.initialize(db)); }
    }

    @Test void completionIsConditionalWithOneHistoryRowAndNoSensitiveDuplicate() throws SQLException {
        try (var db = connect(); var stmt = db.createStatement()) {
            assertTrue(journal.reserve(db, offer));
            journal.finish(db, offer, SUCCESS);
            assertThrows(SQLException.class, () -> journal.finish(db, offer, SUCCESS));
            assertFalse(journal.reserve(db, offer));
            assertEquals(0, journal.initialize(db));
            assertTrue(journal.reserve(db, offer(9, customer, vendor)));
            try (var rows = stmt.executeQuery("SELECT * FROM fixture_economy_logs")) {
                assertTrue(rows.next());
                assertEquals(".bedrock", rows.getString("player_name"));
                assertEquals(customer.toString(), rows.getString("player_uuid"));
                assertEquals(vendor.toString(), rows.getString("vendor_uuid"));
                assertEquals("item_bytes", rows.getString("product"));
                assertEquals(3.75, rows.getDouble("price"));
                assertFalse(rows.next());
            }
            try (var rows = stmt.executeQuery("SELECT * FROM fixture_trade_receipts WHERE status='FINALIZED'")) {
                assertTrue(rows.next());
                assertNull(rows.getString("product"));
                assertNull(rows.getString("customer"));
            }
        }
    }

    @Test void logFailureCannotReleaseHoldsOrLoseRecoveryDetails() throws SQLException {
        try (var db = connect(); var stmt = db.createStatement()) {
            assertTrue(journal.reserve(db, offer));
            stmt.execute("CREATE TRIGGER blocked BEFORE INSERT ON fixture_economy_logs BEGIN SELECT RAISE(FAIL,'blocked'); END");
            assertThrows(SQLException.class, () -> journal.finish(db, offer, SUCCESS));
            assertTrue(db.getAutoCommit());
            assertEquals(1, journal.initialize(db));
            try (var rows = stmt.executeQuery("SELECT * FROM fixture_trade_receipts")) {
                assertTrue(rows.next());
                assertEquals("PENDING", rows.getString("status"));
                assertEquals("item_bytes", rows.getString("product"));
                assertEquals(customer.toString(), rows.getString("customer"));
            }
            assertFalse(journal.reserve(db, offer(9, customer, vendor)));
            assertThrows(SQLException.class, () -> journal.finish(db, offer(9, customer, vendor), SUCCESS));
        }
    }

    @Test void aReusedIdCannotChangeProductOrTermsAndLoggingCanStayDisabled() throws SQLException {
        var noHistory = new TradeReceipt(offer.id(), 9, customer, ".bedrock", vendor, "owner",
                false, "world", 1, 2, 3, Action.BUY, 2, 3.75, "custom", "item_bytes", false);
        var changed = new TradeReceipt(offer.id(), 9, customer, ".bedrock", vendor, "owner",
                false, "world", 1, 2, 3, Action.SELL, 3, 5, "changed", "different", false);
        try (var db = connect(); var stmt = db.createStatement()) {
            assertTrue(journal.reserve(db, noHistory));
            assertThrows(SQLException.class, () -> journal.finish(db, changed, SUCCESS));
            assertFalse(journal.reserve(db, changed));
            journal.finish(db, noHistory, SUCCESS);
            assertEquals(0, journal.initialize(db));
            try (var rows = stmt.executeQuery("SELECT COUNT(*) FROM fixture_economy_logs")) {
                assertTrue(rows.next());
                assertEquals(0, rows.getInt(1));
            }
        }
    }

    @Test void failuresAndRefundsReleaseHoldsWithoutRecordingSales() throws SQLException {
        try (var db = connect(); var stmt = db.createStatement()) {
            for (var status : new de.epiceric.shopchest.trade.TradeSettlement.Status[]{FAILED, REFUNDED}) {
                var trade = offer(9, customer, vendor);
                assertTrue(journal.reserve(db, trade));
                journal.finish(db, trade, new Result(status, "test"));
                assertEquals(0, journal.initialize(db));
            }
            try (var rows = stmt.executeQuery("SELECT COUNT(*) FROM fixture_economy_logs")) {
                assertEquals(0, rows.getInt(1));
            }
        }
    }
}
