package de.epiceric.shopchest.sql;

import de.epiceric.shopchest.advertising.AdvertisingAccount;
import de.epiceric.shopchest.advertising.AdvertisingPass;
import de.epiceric.shopchest.advertising.AdvertisingPassTerms;
import de.epiceric.shopchest.advertising.AdvertisementRequestStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Transactional credit conservation. Each owner row also serializes pass/queue mutations. */
final class JdbcAdvertisingCredits {
    private JdbcAdvertisingCredits() { }

    static void initialize(Connection connection, String prefix) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + table(prefix, "advertising_accounts") + " ("
                    + "owner_uuid VARCHAR(36) PRIMARY KEY NOT NULL,credits INTEGER NOT NULL,"
                    + "allow_offline INTEGER NOT NULL,lock_version BIGINT NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + table(prefix, "advertising_credit_settlements") + " ("
                    + "pass_id VARCHAR(36) PRIMARY KEY NOT NULL,owner_uuid VARCHAR(36) NOT NULL,"
                    + "credits INTEGER NOT NULL,settled_at BIGINT NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + table(prefix, "advertising_credit_redemptions") + " ("
                    + "redemption_nonce VARCHAR(36) PRIMARY KEY NOT NULL,expected_credits INTEGER NOT NULL,"
                    + "owner_uuid VARCHAR(36) NOT NULL,pass_id VARCHAR(36) NOT NULL,"
                    + "starts_at BIGINT NOT NULL,expires_at BIGINT NOT NULL,broadcast_limit INTEGER NOT NULL,"
                    + "broadcasts_used INTEGER NOT NULL,owner_cooldown_ms BIGINT NOT NULL,"
                    + "last_broadcast_at BIGINT,open_request_id VARCHAR(36))");
        }
    }

    /** First statement in each owner transaction; no-op reads never substitute for this lock. */
    static void lockAccount(Connection connection, String prefix, UUID owner) throws SQLException {
        final String accounts = table(prefix, "advertising_accounts");
        if (updateAccountLock(connection, accounts, owner) == 1) return;
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO " + accounts
                + " (owner_uuid,credits,allow_offline,lock_version) VALUES(?,0,0,1)")) {
            insert.setString(1, owner.toString());
            insert.executeUpdate();
            return;
        } catch (SQLException race) {
            // A concurrent first use may have inserted this exact primary key.
            if (!isConstraintViolation(race)) throw race;
        }
        if (updateAccountLock(connection, accounts, owner) != 1) {
            throw new SQLException("Advertising account could not be locked");
        }
    }

    private static int updateAccountLock(Connection connection, String accounts, UUID owner) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("UPDATE " + accounts
                + " SET lock_version=lock_version+1 WHERE owner_uuid=?")) {
            lock.setString(1, owner.toString());
            return lock.executeUpdate();
        }
    }

    static AdvertisingAccount findAccount(Connection connection, String prefix, UUID owner, Instant now) throws SQLException {
        boolean auto = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            lockAccount(connection, prefix, owner);
            settleLocked(connection, prefix, owner, now);
            AdvertisingAccount account = readAccount(connection, prefix, owner);
            connection.commit();
            return account;
        } catch (SQLException | RuntimeException failure) {
            connection.rollback();
            throw failure;
        } finally {
            connection.setAutoCommit(auto);
        }
    }

    static void setAllowOffline(Connection connection, String prefix, UUID owner, boolean allowed) throws SQLException {
        boolean auto = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            lockAccount(connection, prefix, owner);
            try (PreparedStatement update = connection.prepareStatement("UPDATE " + table(prefix, "advertising_accounts")
                    + " SET allow_offline=? WHERE owner_uuid=?")) {
                update.setInt(1, allowed ? 1 : 0);
                update.setString(2, owner.toString());
                update.executeUpdate();
            }
            connection.commit();
        } catch (SQLException | RuntimeException failure) {
            connection.rollback();
            throw failure;
        } finally {
            connection.setAutoCommit(auto);
        }
    }

    /** Bounded sweep, with independent owner transactions so one retry cannot duplicate another settlement. */
    static int settleExpiredPasses(Connection connection, String prefix, Instant now) throws SQLException {
        List<UUID> owners = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement("SELECT p.owner_uuid FROM "
                + table(prefix, "advertising_passes") + " p WHERE p.expires_at<=? AND NOT EXISTS"
                + " (SELECT 1 FROM " + table(prefix, "advertising_credit_settlements")
                + " s WHERE s.pass_id=p.pass_id) ORDER BY p.owner_uuid")) {
            query.setLong(1, now.toEpochMilli());
            query.setMaxRows(500);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) owners.add(UUID.fromString(rows.getString(1)));
            }
        }
        int settled = 0;
        for (UUID owner : owners) {
            boolean auto = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                lockAccount(connection, prefix, owner);
                if (settleLocked(connection, prefix, owner, now)) settled++;
                connection.commit();
            } catch (SQLException | RuntimeException failure) {
                connection.rollback();
                throw failure;
            } finally {
                connection.setAutoCommit(auto);
            }
        }
        return settled;
    }

    /** Caller owns the account lock and the surrounding transaction. */
    static boolean settleLocked(Connection connection, String prefix, UUID owner, Instant now) throws SQLException {
        Optional<AdvertisingPass> found = JdbcAdvertisingRepository.findPass(connection, prefix, owner);
        if (found.isEmpty()) return false;
        AdvertisingPass pass = found.orElseThrow();
        if (now.isBefore(pass.expiresAt())) return false;
        try (PreparedStatement query = connection.prepareStatement("SELECT pass_id FROM "
                + table(prefix, "advertising_credit_settlements") + " WHERE pass_id=?")) {
            query.setString(1, pass.id().toString());
            try (ResultSet rows = query.executeQuery()) { if (rows.next()) return false; }
        }
        int unused = pass.broadcastLimit() - pass.broadcastsUsed();
        if (pass.openRequestId() != null) {
            try (PreparedStatement close = connection.prepareStatement("UPDATE " + table(prefix, "advertisement_requests")
                    + " SET status=?,closed_at=? WHERE request_id=? AND pass_id=? AND owner_uuid=? AND status=?")) {
                close.setString(1, AdvertisementRequestStatus.EXPIRED.name());
                close.setLong(2, now.toEpochMilli());
                close.setString(3, pass.openRequestId().toString());
                close.setString(4, pass.id().toString());
                close.setString(5, owner.toString());
                close.setString(6, AdvertisementRequestStatus.QUEUED.name());
                if (close.executeUpdate() != 1) throw new SQLException("Expired advertising reservation is inconsistent");
            }
            try (PreparedStatement clear = connection.prepareStatement("UPDATE " + table(prefix, "advertising_passes")
                    + " SET open_request_id=NULL WHERE pass_id=? AND open_request_id=?")) {
                clear.setString(1, pass.id().toString());
                clear.setString(2, pass.openRequestId().toString());
                if (clear.executeUpdate() != 1) throw new SQLException("Expired advertising pass changed");
            }
            JdbcAdvertisingRepository.decrementQueueCount(connection, prefix);
        }
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO "
                + table(prefix, "advertising_credit_settlements")
                + " (pass_id,owner_uuid,credits,settled_at) VALUES(?,?,?,?)")) {
            insert.setString(1, pass.id().toString());
            insert.setString(2, owner.toString());
            insert.setInt(3, unused);
            insert.setLong(4, now.toEpochMilli());
            insert.executeUpdate();
        }
        addCredits(connection, prefix, owner, unused);
        return true;
    }

    static AdvertisingPass redeemCredits(Connection connection, String prefix, UUID owner, UUID nonce,
                                         int expectedCredits, Instant startsAt, AdvertisingPassTerms terms) throws SQLException {
        if (expectedCredits <= 0) throw new IllegalArgumentException("No advertising credits are available");
        startsAt = JdbcAdvertisingRepository.persistedInstant(startsAt);
        boolean auto = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            lockAccount(connection, prefix, owner);
            try (PreparedStatement query = connection.prepareStatement("SELECT * FROM "
                    + table(prefix, "advertising_credit_redemptions") + " WHERE redemption_nonce=?")) {
                query.setString(1, nonce.toString());
                try (ResultSet rows = query.executeQuery()) {
                    if (rows.next()) {
                        if (!rows.getString("owner_uuid").equals(owner.toString())
                                || rows.getInt("expected_credits") != expectedCredits) {
                            throw new IllegalArgumentException("Redemption identity belongs to another request");
                        }
                        AdvertisingPass original = JdbcAdvertisingRepository.readPass(rows, owner);
                        connection.commit();
                        return original;
                    }
                }
            }
            settleLocked(connection, prefix, owner, startsAt);
            AdvertisingAccount account = readAccount(connection, prefix, owner);
            if (account.credits() != expectedCredits) {
                throw new IllegalStateException("Your advertising credit balance changed; preview it again");
            }
            if (JdbcAdvertisingRepository.findUnresolvedPurchase(connection, prefix, owner).isPresent()) {
                throw new IllegalStateException("An advertising token purchase is still being recovered");
            }
            Optional<AdvertisingPass> old = JdbcAdvertisingRepository.findPass(connection, prefix, owner);
            if (old.isPresent() && (old.orElseThrow().isActiveAt(startsAt)
                    || old.orElseThrow().openRequestId() != null)) {
                throw new IllegalStateException("You already have an active Advertising Pass");
            }
            int allowance = Math.min(account.credits(), terms.broadcastLimit());
            Duration cooldown = old.map(AdvertisingPass::ownerCooldown)
                    .filter(value -> value.compareTo(terms.ownerCooldown()) > 0).orElse(terms.ownerCooldown());
            AdvertisingPass renewed = JdbcAdvertisingRepository.persistedPass(new AdvertisingPass(UUID.randomUUID(), owner, startsAt,
                    startsAt.plus(terms.duration()), allowance, 0, cooldown,
                    old.map(AdvertisingPass::lastBroadcastAt).orElse(null), null));
            try (PreparedStatement debit = connection.prepareStatement("UPDATE " + table(prefix, "advertising_accounts")
                    + " SET credits=credits-? WHERE owner_uuid=? AND credits=?")) {
                debit.setInt(1, allowance);
                debit.setString(2, owner.toString());
                debit.setInt(3, expectedCredits);
                if (debit.executeUpdate() != 1) throw new SQLException("Advertising credit balance changed");
            }
            if (old.isPresent()) {
                try (PreparedStatement delete = connection.prepareStatement("DELETE FROM " + table(prefix, "advertising_passes")
                        + " WHERE owner_uuid=? AND pass_id=?")) {
                    delete.setString(1, owner.toString());
                    delete.setString(2, old.orElseThrow().id().toString());
                    if (delete.executeUpdate() != 1) throw new SQLException("Advertising Pass changed during redemption");
                }
            }
            try (PreparedStatement insert = connection.prepareStatement("INSERT INTO " + table(prefix, "advertising_passes")
                    + " (owner_uuid,pass_id,purchase_nonce,starts_at,expires_at,broadcast_limit,broadcasts_used,"
                    + "owner_cooldown_ms,last_broadcast_at,open_request_id) VALUES(?,?,?,?,?,?,?,?,?,?)")) {
                JdbcAdvertisingRepository.bindPass(insert, renewed, "credit:" + nonce);
                insert.executeUpdate();
            }
            try (PreparedStatement insert = connection.prepareStatement("INSERT INTO " + table(prefix, "advertising_credit_redemptions")
                    + " (owner_uuid,pass_id,redemption_nonce,starts_at,expires_at,broadcast_limit,broadcasts_used,"
                    + "owner_cooldown_ms,last_broadcast_at,open_request_id,expected_credits) VALUES(?,?,?,?,?,?,?,?,?,?,?)")) {
                JdbcAdvertisingRepository.bindPass(insert, renewed, nonce.toString());
                insert.setInt(11, expectedCredits);
                insert.executeUpdate();
            }
            connection.commit();
            return renewed;
        } catch (SQLException | RuntimeException failure) {
            connection.rollback();
            throw failure;
        } finally {
            connection.setAutoCommit(auto);
        }
    }

    /** A known un-emitted claim receives exactly one credit; used allowance stays spent. */
    static void creditUndeliveredBroadcast(Connection connection, String prefix, UUID requestId) throws SQLException {
        returnClaimCredit(connection, prefix, requestId, null);
    }

    private static boolean returnClaimCredit(Connection connection, String prefix, UUID requestId, Instant staleBefore) throws SQLException {
        var initial = JdbcAdvertisingRepository.findRequestById(connection, prefix, requestId)
                .orElseThrow(() -> new IllegalStateException("Advertisement Request is missing"));
        boolean auto = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            lockAccount(connection, prefix, initial.ownerId());
            var request = JdbcAdvertisingRepository.findRequestById(connection, prefix, requestId).orElseThrow();
            if (request.status() != AdvertisementRequestStatus.CLAIMED
                    || staleBefore != null && request.closedAt().isAfter(staleBefore)) {
                connection.commit();
                return false;
            }
            try (PreparedStatement update = connection.prepareStatement("UPDATE " + table(prefix, "advertisement_requests")
                    + " SET status=? WHERE request_id=? AND status=?")) {
                update.setString(1, AdvertisementRequestStatus.UNDELIVERED.name());
                update.setString(2, requestId.toString());
                update.setString(3, AdvertisementRequestStatus.CLAIMED.name());
                if (update.executeUpdate() != 1) throw new SQLException("Advertisement Request changed during credit return");
            }
            addCredits(connection, prefix, request.ownerId(), 1);
            connection.commit();
            return true;
        } catch (SQLException | RuntimeException failure) {
            connection.rollback();
            throw failure;
        } finally {
            connection.setAutoCommit(auto);
        }
    }

    static boolean completeBroadcast(Connection connection, String prefix, UUID requestId) throws SQLException {
        var initial = JdbcAdvertisingRepository.findRequestById(connection, prefix, requestId)
                .orElseThrow(() -> new IllegalStateException("Advertisement Request is missing"));
        boolean auto = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            lockAccount(connection, prefix, initial.ownerId());
            var request = JdbcAdvertisingRepository.findRequestById(connection, prefix, requestId).orElseThrow();
            if (request.status() != AdvertisementRequestStatus.CLAIMED) {
                connection.commit();
                return request.status() == AdvertisementRequestStatus.BROADCAST;
            }
            try (PreparedStatement update = connection.prepareStatement("UPDATE " + table(prefix, "advertisement_requests")
                    + " SET status=? WHERE request_id=? AND status=?")) {
                update.setString(1, AdvertisementRequestStatus.BROADCAST.name());
                update.setString(2, requestId.toString());
                update.setString(3, AdvertisementRequestStatus.CLAIMED.name());
                if (update.executeUpdate() != 1) throw new SQLException("Advertisement claim changed before acknowledgement");
            }
            connection.commit();
            return true;
        } catch (SQLException | RuntimeException failure) {
            connection.rollback();
            throw failure;
        } finally {
            connection.setAutoCommit(auto);
        }
    }

    static int recoverInterruptedBroadcasts(Connection connection, String prefix, Instant now) throws SQLException {
        Instant staleBefore = now.minus(JdbcAdvertisingRepository.INTERRUPTED_BROADCAST_TIMEOUT);
        List<UUID> claims = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement("SELECT request_id FROM "
                + table(prefix, "advertisement_requests") + " WHERE status=? AND closed_at<=? ORDER BY closed_at,request_id")) {
            query.setString(1, AdvertisementRequestStatus.CLAIMED.name());
            query.setLong(2, staleBefore.toEpochMilli());
            query.setMaxRows(500);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) claims.add(UUID.fromString(rows.getString(1)));
            }
        }
        int returned = 0;
        for (UUID claim : claims) if (returnClaimCredit(connection, prefix, claim, staleBefore)) returned++;
        return returned;
    }

    private static AdvertisingAccount readAccount(Connection connection, String prefix, UUID owner) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("SELECT credits,allow_offline FROM "
                + table(prefix, "advertising_accounts") + " WHERE owner_uuid=?")) {
            query.setString(1, owner.toString());
            try (ResultSet rows = query.executeQuery()) {
                if (!rows.next()) throw new SQLException("Advertising account is missing");
                return new AdvertisingAccount(rows.getInt(1), rows.getInt(2) != 0);
            }
        }
    }

    private static void addCredits(Connection connection, String prefix, UUID owner, int amount) throws SQLException {
        if (amount == 0) return;
        if (amount < 0) throw new IllegalArgumentException("Returned credits cannot be negative");
        try (PreparedStatement update = connection.prepareStatement("UPDATE " + table(prefix, "advertising_accounts")
                + " SET credits=credits+? WHERE owner_uuid=? AND credits<=?")) {
            update.setInt(1, amount);
            update.setString(2, owner.toString());
            update.setInt(3, Integer.MAX_VALUE - amount);
            if (update.executeUpdate() != 1) throw new SQLException("Advertising credit balance cannot accept this return");
        }
    }

    private static boolean isConstraintViolation(SQLException error) {
        return error.getErrorCode() == 19 || error.getErrorCode() == 1062
                || error.getSQLState() != null && error.getSQLState().startsWith("23");
    }

    private static String table(String prefix, String suffix) { return JdbcStorefrontRepository.table(prefix, suffix); }
}
