package de.epiceric.shopchest.sql;

import de.epiceric.shopchest.sql.Database.CreationCheck;
import de.epiceric.shopchest.sql.Database.PersistedShopRow;
import de.epiceric.shopchest.sql.TradeReceipt.Action;
import de.epiceric.shopchest.trade.TradeSettlement.Result;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

import static de.epiceric.shopchest.trade.TradeSettlement.Status.*;

/** Shared SQLite/MySQL journal. A lost callback or crash leaves an explicit, non-replayable hold. */
final class JdbcTradeJournal {
    private final String receipts;
    private final String holds;
    private final String logs;
    private final String shops;
    // Main-thread protection mirror only. SQL remains authoritative for every reservation and delete.
    private final ConcurrentHashMap<Integer, UUID> heldShops = new ConcurrentHashMap<>();

    JdbcTradeJournal(String prefix) {
        if (!prefix.matches("[a-zA-Z0-9_-]*")) throw new IllegalArgumentException("Invalid table prefix");
        receipts = "`" + prefix + "trade_receipts`";
        holds = "`" + prefix + "trade_holds`";
        logs = prefix + "economy_logs";
        shops = prefix + "shops";
    }

    int initialize(Connection db) throws SQLException {
        try (var statement = db.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + receipts + " ("
                    + "id VARCHAR(36) PRIMARY KEY,status VARCHAR(16) NOT NULL,stage VARCHAR(40) NOT NULL,"
                    + "created_ms BIGINT NOT NULL,updated_ms BIGINT NOT NULL,shop_id INTEGER,customer VARCHAR(36),"
                    + "vendor VARCHAR(36),admin BIT,world VARCHAR(255),x INTEGER,y INTEGER,z INTEGER,"
                    + "direction VARCHAR(8),amount INTEGER,price DOUBLE,product LONGTEXT)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + holds + " ("
                    + "resource_key VARCHAR(48) PRIMARY KEY,receipt_id VARCHAR(36) NOT NULL)");
            try (var rows = statement.executeQuery("SELECT id,shop_id,direction FROM " + receipts
                    + " WHERE status IN ('PENDING','REVIEW')")) {
                int count = 0;
                while (rows.next()) {
                    count++;
                    if (!"CREATE".equals(rows.getString(3))) {
                        heldShops.put(rows.getInt(2), UUID.fromString(rows.getString(1)));
                    }
                }
                return count;
            }
        }
    }

    /** One statement gives a consistent status/holds view even as an in-flight trade is committed. */
    Optional<TradeInspection> inspect(Connection db, UUID reference) throws SQLException {
        String sql = "SELECT r.status,r.stage,r.created_ms,r.updated_ms,h.resource_key FROM " + receipts
                + " r LEFT JOIN " + holds + " h ON h.receipt_id=r.id WHERE r.id=? ORDER BY h.resource_key";
        try (var query = db.prepareStatement(sql)) {
            query.setString(1, reference.toString());
            try (var rows = query.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                String state = rows.getString(1), stage = rows.getString(2);
                Instant created = Instant.ofEpochMilli(rows.getLong(3)), updated = Instant.ofEpochMilli(rows.getLong(4));
                var keys = new ArrayList<String>();
                do {
                    String key = rows.getString(5);
                    if (key != null) keys.add(key);
                } while (rows.next());
                return Optional.of(new TradeInspection(reference, state, stage, created, updated, keys));
            }
        }
    }

    boolean isHeld(int shopId) {
        return heldShops.containsKey(shopId);
    }

    void deleteUnheld(Connection db, int shopId) throws SQLException {
        String sql = "DELETE FROM `" + shops + "` WHERE id=? AND NOT EXISTS "
                + "(SELECT 1 FROM " + holds + " WHERE resource_key=?)";
        try (var ps = db.prepareStatement(sql)) {
            ps.setInt(1, shopId);
            ps.setString(2, "shop:" + shopId);
            if (ps.executeUpdate() != 1) throw new SQLException("Shop absent or held for review");
        }
    }

    private static String siteKey(String world, int x, int y, int z) {
        String site = world + ":" + x + ":" + y + ":" + z;
        return "site:" + UUID.nameUUIDFromBytes(site.getBytes(StandardCharsets.UTF_8));
    }

    CreationCheck prepareCreation(Connection db, ShopSite site, TradeReceipt charge) throws SQLException {
        if (charge != null && (charge.type() != Action.CREATE
                || !site.anchoredAt(charge.world(), charge.x(), charge.y(), charge.z()))) {
            throw new SQLException("Creation fee site changed");
        }
        if (site.occupied(db, shops)) return CreationCheck.OCCUPIED;
        // A prior interrupted fee can be held by the other half, even if the shop is now free.
        try (var ps = db.prepareStatement("SELECT 1 FROM " + holds + " WHERE resource_key IN (?,?)")) {
            ps.setString(1, siteKey(site.world(), site.x(), site.y(), site.z()));
            ps.setString(2, siteKey(site.world(), site.otherX(), site.y(), site.otherZ()));
            try (var rows = ps.executeQuery()) {
                if (rows.next()) return CreationCheck.HELD;
            }
        }
        return charge == null || reserve(db, charge) ? CreationCheck.READY : CreationCheck.HELD;
    }

    private List<String> keys(TradeReceipt trade) {
        var keys = new ArrayList<String>();
        if (trade.type() == Action.CREATE) {
            // No generated shop ID exists yet. The site key is independent of the creator.
            keys.add(siteKey(trade.world(), trade.x(), trade.y(), trade.z()));
        } else {
            keys.add("shop:" + trade.shopId());
        }
        keys.add("account:" + trade.customer());
        if (!trade.admin() && !trade.vendor().equals(trade.customer())) keys.add("account:" + trade.vendor());
        keys.sort(String::compareTo);
        return keys;
    }

    boolean reserve(Connection db, TradeReceipt trade) throws SQLException {
        boolean fee = trade.type() == Action.CREATE || trade.type() == Action.REFUND;
        if (trade.amount() <= 0 || !Double.isFinite(trade.price()) || trade.price() <= 0
                || (fee && (!trade.vendor().equals(trade.customer()) || trade.log()))
                || (trade.type() == Action.CREATE) != (trade.shopId() == -1)
                || (!fee && !trade.admin() && trade.vendor().equals(trade.customer()))) {
            throw new IllegalArgumentException("Invalid trade");
        }
        try {
            transaction(db, () -> {
                try (var ps = db.prepareStatement("INSERT INTO " + receipts
                        + " (id,status,stage,created_ms,updated_ms,shop_id,customer,vendor,admin,world,x,y,z,"
                        + "direction,amount,price,product) VALUES (?,'PENDING','reserved',?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                    long now = System.currentTimeMillis();
                    ps.setString(1, trade.id().toString());
                    ps.setLong(2, now);
                    ps.setLong(3, now);
                    ps.setInt(4, trade.shopId());
                    ps.setString(5, trade.customer().toString());
                    ps.setString(6, trade.vendor().toString());
                    ps.setBoolean(7, trade.admin());
                    ps.setString(8, trade.world());
                    ps.setInt(9, trade.x());
                    ps.setInt(10, trade.y());
                    ps.setInt(11, trade.z());
                    ps.setString(12, trade.type().name());
                    ps.setInt(13, trade.amount());
                    ps.setDouble(14, trade.price());
                    ps.setString(15, trade.product());
                    if (ps.executeUpdate() != 1) throw new SQLException("Trade reservation missing");
                }
                try (var ps = db.prepareStatement("INSERT INTO " + holds + " (resource_key,receipt_id) VALUES (?,?)")) {
                    for (String key : keys(trade)) {
                        ps.setString(1, key);
                        ps.setString(2, trade.id().toString());
                        if (ps.executeUpdate() != 1) throw new SQLException("Trade hold missing");
                    }
                }
                // A refund is owed only after the owner's exact shop row has been retired.
                if (trade.type() == Action.REFUND) {
                    try (var ps = db.prepareStatement("DELETE FROM `" + shops + "` WHERE id=? AND vendor=?")) {
                        ps.setInt(1, trade.shopId());
                        ps.setString(2, trade.vendor().toString());
                        if (ps.executeUpdate() != 1) throw new SQLException("No owned shop to refund");
                    }
                }
                return null;
            });
            if (trade.type() != Action.CREATE) heldShops.put(trade.shopId(), trade.id());
            return true;
        } catch (SQLException failure) {
            // Duplicate primary key in SQLite or MySQL. Nothing may proceed on a conflict.
            if (failure.getErrorCode() == 1062 || (failure.getErrorCode() == 19
                    && failure.getMessage().contains("UNIQUE constraint failed"))) return false;
            // A lost commit acknowledgment must fail closed until the next complete SQL reload.
            if (trade.type() != Action.CREATE) heldShops.putIfAbsent(trade.shopId(), trade.id());
            throw failure;
        }
    }

    int createShop(Connection db, TradeReceipt trade, PersistedShopRow row, boolean sqlite, ShopSite site) throws SQLException {
        if (trade.type() != Action.CREATE || row.id() != -1 || !row.vendor().equals(trade.vendor().toString())
                || !row.world().equals(trade.world()) || row.x() != trade.x() || row.y() != trade.y()
                || row.z() != trade.z() || row.amount() != trade.amount() || !row.product().equals(trade.product())
                || trade.admin() != row.shopType().equals("ADMIN")) {
            throw new SQLException("Paid shop differs from reservation");
        }
        return transaction(db, () -> {
            complete(db, trade, new Result(FINALIZED, "created"));
            return Database.saveShop(db, shops, row, sqlite, site);
        });
    }

    void finish(Connection db, TradeReceipt trade, Result result) throws SQLException {
        if (trade.type() == Action.CREATE && result.status() == FINALIZED) {
            throw new SQLException("Paid creation must commit with its shop");
        }
        transaction(db, () -> {
            complete(db, trade, result);
            return null;
        });
        if (result.status() != REVIEW && trade.type() != Action.CREATE) {
            heldShops.remove(trade.shopId(), trade.id());
        }
    }

    private void complete(Connection db, TradeReceipt trade, Result result) throws SQLException {
        boolean held = result.status() == REVIEW;
        // Keep sensitive details only for manual recovery. A terminal UUID prevents replay.
        String redact = held ? "" : ",shop_id=NULL,customer=NULL,vendor=NULL,admin=NULL,world=NULL,"
                + "x=NULL,y=NULL,z=NULL,direction=NULL,amount=NULL,price=NULL,product=NULL";
        try (var ps = db.prepareStatement("UPDATE " + receipts + " SET status=?,stage=?,updated_ms=?" + redact
                + " WHERE id=? AND status='PENDING' AND customer=? AND vendor=? AND shop_id=?"
                + " AND admin=? AND world=? AND x=? AND y=? AND z=? AND direction=?"
                + " AND amount=? AND price=? AND product=?")) {
            ps.setString(1, result.status().name());
            ps.setString(2, result.stage());
            ps.setLong(3, System.currentTimeMillis());
            ps.setString(4, trade.id().toString());
            ps.setString(5, trade.customer().toString());
            ps.setString(6, trade.vendor().toString());
            ps.setInt(7, trade.shopId());
            ps.setBoolean(8, trade.admin());
            ps.setString(9, trade.world());
            ps.setInt(10, trade.x());
            ps.setInt(11, trade.y());
            ps.setInt(12, trade.z());
            ps.setString(13, trade.type().name());
            ps.setInt(14, trade.amount());
            ps.setDouble(15, trade.price());
            ps.setString(16, trade.product());
            if (ps.executeUpdate() != 1) throw new SQLException("No matching pending trade");
        }
        if (result.status() == FINALIZED) trade.appendHistory(db, logs);
        if (!held) {
            try (var ps = db.prepareStatement("DELETE FROM " + holds + " WHERE resource_key=? AND receipt_id=?")) {
                for (String key : keys(trade)) {
                    ps.setString(1, key);
                    ps.setString(2, trade.id().toString());
                    if (ps.executeUpdate() != 1) throw new SQLException("Trade hold changed");
                }
            }
        }
    }

    @FunctionalInterface
    private interface Operation<T> { T execute() throws SQLException; }

    private static <T> T transaction(Connection db, Operation<T> operation) throws SQLException {
        if (!db.getAutoCommit()) throw new SQLException("Trade journal requires a dedicated connection");
        db.setAutoCommit(false);
        try {
            T result = operation.execute();
            db.commit();
            return result;
        } catch (SQLException | RuntimeException | Error failure) {
            try {
                db.rollback();
            } catch (SQLException rollback) {
                failure.addSuppressed(rollback);
                // Do not enable autocommit on a connection with an unknown transaction.
                db.close();
            }
            throw failure;
        } finally {
            if (!db.isClosed()) db.setAutoCommit(true);
        }
    }
}
