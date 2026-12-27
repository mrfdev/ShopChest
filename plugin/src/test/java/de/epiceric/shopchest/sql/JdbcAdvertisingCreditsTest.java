package de.epiceric.shopchest.sql;

import de.epiceric.shopchest.advertising.AdvertisementRequestStatus;
import de.epiceric.shopchest.advertising.AdvertisingAccount;
import de.epiceric.shopchest.advertising.AdvertisingLifecyclePolicy;
import de.epiceric.shopchest.advertising.AdvertisingPass;
import de.epiceric.shopchest.advertising.AdvertisingPassPurchase;
import de.epiceric.shopchest.advertising.AdvertisingPassTerms;
import de.epiceric.shopchest.advertising.AdvertisingPurchaseDeliveryRejectedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

class JdbcAdvertisingCreditsTest {
    private static final String PREFIX = "shopchest_";
    private static final Instant START = Instant.parse("2026-11-01T00:00:00Z");
    private static final Instant EXPIRY = START.plus(Duration.ofDays(7));
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0009-01faeaf05555");
    private static final AdvertisingLifecyclePolicy POLICY = AdvertisingLifecyclePolicy.standard();

    @Test
    void offlineAdsDefaultOffAndPreferenceSurvivesSettlementAndRenewal() throws Exception {
        try (var connection = database()) {
            assertEquals(new AdvertisingAccount(0, false), account(connection, START));
            JdbcAdvertisingRepository.setAllowOffline(connection, PREFIX, OWNER, true);
            issue(connection, OWNER, START);
            assertEquals(new AdvertisingAccount(3, true), account(connection, EXPIRY));
            JdbcAdvertisingRepository.redeemCredits(connection, PREFIX, OWNER, UUID.randomUUID(), 3,
                    EXPIRY, AdvertisingPassTerms.STANDARD);
            assertEquals(new AdvertisingAccount(0, true), account(connection, EXPIRY));
            JdbcAdvertisingRepository.setAllowOffline(connection, PREFIX, OWNER, false);
            assertFalse(account(connection, EXPIRY).allowOffline());
        }
    }

    @Test
    void expiryReturnsOnlyUnusedBroadcastsAndClosesQueuedReservationExactlyOnce() throws Exception {
        try (var connection = database()) {
            AdvertisingPass pass = issue(connection, OWNER, START);
            pass = broadcast(connection, pass, START.plusSeconds(1));
            var queued = POLICY.submit(pass, UUID.randomUUID(), START.plusSeconds(2));
            JdbcAdvertisingRepository.saveTransition(connection, PREFIX, queued, 1);
            assertEquals(0, account(connection, EXPIRY.minusMillis(1)).credits());
            assertEquals(1, JdbcAdvertisingRepository.settleExpiredPasses(connection, PREFIX, EXPIRY));
            assertEquals(2, account(connection, EXPIRY).credits());
            assertEquals(0, JdbcAdvertisingRepository.settleExpiredPasses(connection, PREFIX, EXPIRY.plusSeconds(1)));
            assertTrue(JdbcAdvertisingRepository.findOpenRequest(connection, PREFIX, OWNER).isEmpty());
            assertEquals(AdvertisementRequestStatus.EXPIRED,
                    JdbcAdvertisingRepository.findRequestById(connection, PREFIX, queued.request().id()).orElseThrow().status());
            assertEquals(0, scalar(connection, "SELECT open_count FROM shopchest_advertising_queue_state"));
            assertEquals(1, scalar(connection, "SELECT COUNT(*) FROM shopchest_advertising_credit_settlements"));
            assertEquals(1, JdbcAdvertisingRepository.findPass(connection, PREFIX, OWNER).orElseThrow().broadcastsUsed());
            final var stale = POLICY.broadcast(queued.pass(), queued.request(), START.plus(Duration.ofDays(1)).plusSeconds(1));
            assertFalse(JdbcAdvertisingRepository.commitBroadcast(connection, PREFIX, queued.pass(), queued.request(),
                    stale, START.plus(Duration.ofDays(1)).plusSeconds(1), EXPIRY));
            assertThrows(IllegalStateException.class, () -> JdbcAdvertisingRepository.saveTransition(connection, PREFIX,
                    POLICY.submit(passWithNoRequest(queued.pass()), UUID.randomUUID(), START.plus(Duration.ofDays(1)))));
            assertEquals(2, account(connection, EXPIRY).credits());
        }
    }

    @Test
    void eachRedemptionStartsFreshWeekForOnlyTheRemainingCreditAndPreservesCooldown() throws Exception {
        try (var connection = database()) {
            AdvertisingPass pass = issue(connection, OWNER, START);
            pass = broadcast(connection, pass, START.plusSeconds(1));
            pass = broadcast(connection, pass, EXPIRY.minusSeconds(1));
            Instant last = pass.lastBroadcastAt();
            assertEquals(1, account(connection, EXPIRY).credits());
            UUID nonce = UUID.randomUUID();
            AdvertisingPass renewed = JdbcAdvertisingRepository.redeemCredits(connection, PREFIX, OWNER, nonce, 1,
                    EXPIRY, AdvertisingPassTerms.STANDARD);
            assertEquals(1, renewed.broadcastLimit());
            assertEquals(EXPIRY.plus(Duration.ofDays(7)), renewed.expiresAt());
            assertEquals(last, renewed.lastBroadcastAt());
            assertEquals(last.plus(Duration.ofDays(1)), POLICY.submit(renewed, UUID.randomUUID(), EXPIRY).request().eligibleAt());
            assertEquals(0, account(connection, EXPIRY).credits());
            assertEquals(1, account(connection, renewed.expiresAt()).credits());
            AdvertisingPass next = JdbcAdvertisingRepository.redeemCredits(connection, PREFIX, OWNER, UUID.randomUUID(), 1,
                    renewed.expiresAt(), AdvertisingPassTerms.STANDARD);
            assertEquals(1, next.broadcastLimit());
            assertEquals(renewed, JdbcAdvertisingRepository.redeemCredits(connection, PREFIX, OWNER, nonce, 1,
                    renewed.expiresAt().plusSeconds(1), AdvertisingPassTerms.STANDARD));
            assertEquals(next, JdbcAdvertisingRepository.findPass(connection, PREFIX, OWNER).orElseThrow());
            assertEquals(0, account(connection, next.startsAt()).credits());
        }
    }

    @Test
    void returnsUnqueuedAllowanceButNeverRecreditsFullyUsedPass() throws Exception {
        try (var connection = database()) {
            AdvertisingPass pass = issue(connection, OWNER, START);
            for (int day = 0; day < 3; day++) pass = broadcast(connection, pass, START.plus(Duration.ofDays(day)));
            assertEquals(0, account(connection, EXPIRY).credits());
            assertEquals(0, account(connection, EXPIRY.plus(Duration.ofDays(90))).credits());
            UUID other = UUID.randomUUID();
            issue(connection, other, START);
            assertEquals(1, JdbcAdvertisingRepository.settleExpiredPasses(connection, PREFIX, EXPIRY));
            assertEquals(3, JdbcAdvertisingRepository.findAccount(connection, PREFIX, other, EXPIRY).credits());
        }
    }

    @Test
    void replacingExpiredPassWithTokenPurchasePreservesReturnedCredits() throws Exception {
        try (var connection = database()) {
            AdvertisingPass old = issue(connection, OWNER, START);
            var queued = POLICY.submit(old, UUID.randomUUID(), START);
            JdbcAdvertisingRepository.saveTransition(connection, PREFIX, queued);
            AdvertisingPass fresh = POLICY.issuePass(UUID.randomUUID(), OWNER, EXPIRY);
            var purchase = AdvertisingPassPurchase.prepared("token-after-expiry", fresh, "synthetic-escrow", EXPIRY);
            JdbcAdvertisingRepository.preparePurchase(connection, PREFIX, purchase);
            assertEquals(3, account(connection, EXPIRY).credits());
            assertEquals(fresh, JdbcAdvertisingRepository.deliverPreparedPurchase(connection, PREFIX, purchase.nonce()));
            assertEquals(3, account(connection, EXPIRY).credits());
            assertThrows(IllegalStateException.class, () -> JdbcAdvertisingRepository.redeemCredits(
                    connection, PREFIX, OWNER, UUID.randomUUID(), 3, EXPIRY, AdvertisingPassTerms.STANDARD));
        }
    }

    @Test
    void tokenRenewalKeepsOwnerCooldownAndReplaysItsExactDurableReceipt() throws Exception {
        try (var connection = database()) {
            AdvertisingPass previous = new AdvertisingPass(UUID.randomUUID(), OWNER, START, EXPIRY,
                    3, 1, Duration.ofHours(48), EXPIRY.minusSeconds(1), null);
            JdbcAdvertisingRepository.issuePass(connection, PREFIX, previous, "previous-pass");
            AdvertisingPass requested = POLICY.issuePass(UUID.randomUUID(), OWNER, EXPIRY);
            var intent = AdvertisingPassPurchase.prepared("renewed-token", requested, "exact-escrow", EXPIRY);
            var prepared = JdbcAdvertisingRepository.preparePurchase(connection, PREFIX, intent);
            assertEquals(previous.ownerCooldown(), prepared.pass().ownerCooldown());
            assertEquals(previous.lastBroadcastAt(), prepared.pass().lastBroadcastAt());
            assertEquals(prepared, JdbcAdvertisingRepository.preparePurchase(connection, PREFIX, intent));
            var issued = JdbcAdvertisingRepository.deliverPreparedPurchase(connection, PREFIX, intent.nonce());
            assertEquals(prepared.pass(), issued);
            assertEquals(previous.lastBroadcastAt().plus(Duration.ofHours(48)),
                    POLICY.submit(issued, UUID.randomUUID(), EXPIRY).request().eligibleAt());
            assertThrows(AdvertisingPurchaseDeliveryRejectedException.class, () ->
                    JdbcAdvertisingRepository.preparePurchase(connection, PREFIX,
                            AdvertisingPassPurchase.prepared(intent.nonce(), requested, "different-escrow", EXPIRY)));

            AdvertisingPass used = broadcast(connection, issued, previous.lastBroadcastAt().plus(Duration.ofHours(48)));
            assertEquals(1, used.broadcastsUsed());
            assertEquals(issued, JdbcAdvertisingRepository.deliverPreparedPurchase(connection, PREFIX, intent.nonce()));
            assertEquals(issued, JdbcAdvertisingRepository.findPurchase(connection, PREFIX, intent.nonce()).orElseThrow().pass());
            assertEquals(issued, JdbcAdvertisingRepository.preparePurchase(connection, PREFIX, intent).pass());
            AdvertisingPass next = issue(connection, OWNER, issued.expiresAt());
            assertEquals(used.lastBroadcastAt(), next.lastBroadcastAt());
            assertEquals(Duration.ofHours(48), next.ownerCooldown());
            assertEquals(issued, JdbcAdvertisingRepository.deliverPreparedPurchase(connection, PREFIX, intent.nonce()));
            assertEquals(next, JdbcAdvertisingRepository.findPass(connection, PREFIX, OWNER).orElseThrow());
        }
    }

    @Test
    void legacyPreparedTokenPurchaseInheritsHistoryAtDelivery() throws Exception {
        try (var connection = database()) {
            AdvertisingPass previous = new AdvertisingPass(UUID.randomUUID(), OWNER, START, EXPIRY,
                    3, 1, Duration.ofHours(48), EXPIRY.minusSeconds(1), null);
            JdbcAdvertisingRepository.issuePass(connection, PREFIX, previous, "previous-pass");
            var intent = AdvertisingPassPurchase.prepared("legacy-prepared", POLICY.issuePass(UUID.randomUUID(), OWNER, EXPIRY),
                    "exact-escrow", EXPIRY);
            JdbcAdvertisingRepository.preparePurchase(connection, PREFIX, intent);
            execute(connection, "UPDATE shopchest_advertising_pass_purchases SET pass_owner_cooldown_ms=86400000,pass_last_broadcast_at=NULL");
            var issued = JdbcAdvertisingRepository.deliverPreparedPurchase(connection, PREFIX, intent.nonce());
            assertEquals(Duration.ofHours(48), issued.ownerCooldown());
            assertEquals(previous.lastBroadcastAt(), issued.lastBroadcastAt());
            assertEquals(issued, JdbcAdvertisingRepository.findPurchase(connection, PREFIX, intent.nonce()).orElseThrow().pass());
            assertEquals(issued, JdbcAdvertisingRepository.deliverPreparedPurchase(connection, PREFIX, intent.nonce()));
        }
    }

    @Test
    void subMillisecondIntentsReplayTheExactPersistedPassAndPurchaseSnapshots() throws Exception {
        try (var connection = database()) {
            Instant precise = START.plusNanos(123_456_789);
            Instant millis = Instant.ofEpochMilli(precise.toEpochMilli());
            AdvertisingPass requested = POLICY.issuePass(UUID.randomUUID(), OWNER, precise);
            AdvertisingPass issued = JdbcAdvertisingRepository.issuePass(connection, PREFIX, requested, "precise-issue");
            assertEquals(millis, issued.startsAt());
            assertEquals(issued, JdbcAdvertisingRepository.findPass(connection, PREFIX, OWNER).orElseThrow());
            assertEquals(issued, JdbcAdvertisingRepository.issuePass(connection, PREFIX, requested, "precise-issue"));
            assertEquals(3, account(connection, issued.expiresAt()).credits());
            UUID redemption = UUID.randomUUID();
            AdvertisingPass renewed = JdbcAdvertisingRepository.redeemCredits(connection, PREFIX, OWNER, redemption, 3,
                    issued.expiresAt().plusNanos(987_654), AdvertisingPassTerms.STANDARD);
            assertEquals(issued.expiresAt(), renewed.startsAt());
            assertEquals(renewed, JdbcAdvertisingRepository.findPass(connection, PREFIX, OWNER).orElseThrow());
            assertEquals(renewed, JdbcAdvertisingRepository.redeemCredits(connection, PREFIX, OWNER, redemption, 3,
                    renewed.startsAt().plusSeconds(1), AdvertisingPassTerms.STANDARD));

            UUID buyer = UUID.randomUUID();
            var intent = AdvertisingPassPurchase.prepared("precise-purchase", POLICY.issuePass(UUID.randomUUID(), buyer, precise),
                    "exact-escrow-with-unchanged-payload", precise);
            var prepared = JdbcAdvertisingRepository.preparePurchase(connection, PREFIX, intent);
            assertEquals(millis, prepared.createdAt());
            assertEquals(millis, prepared.updatedAt());
            assertEquals(millis, prepared.pass().startsAt());
            assertEquals(intent.escrowPayload(), prepared.escrowPayload());
            assertEquals(prepared, JdbcAdvertisingRepository.findPurchase(connection, PREFIX, intent.nonce()).orElseThrow());
            assertEquals(prepared, JdbcAdvertisingRepository.preparePurchase(connection, PREFIX, intent));
            assertEquals(prepared.pass(), JdbcAdvertisingRepository.deliverPreparedPurchase(connection, PREFIX, intent.nonce()));
            assertEquals(prepared.pass(), JdbcAdvertisingRepository.deliverPreparedPurchase(connection, PREFIX, intent.nonce()));
        }
    }

    @Test
    void exactBalanceGuardAndPerWeekCapPreserveUnspentBank() throws Exception {
        try (var connection = database()) {
            issue(connection, OWNER, START);
            assertEquals(3, account(connection, EXPIRY).credits());
            issue(connection, OWNER, EXPIRY);
            Instant nextWeek = EXPIRY.plus(Duration.ofDays(7));
            assertEquals(6, account(connection, nextWeek).credits());
            assertThrows(IllegalStateException.class, () -> JdbcAdvertisingRepository.redeemCredits(
                    connection, PREFIX, OWNER, UUID.randomUUID(), 3, nextWeek, AdvertisingPassTerms.STANDARD));
            AdvertisingPass renewed = JdbcAdvertisingRepository.redeemCredits(connection, PREFIX, OWNER, UUID.randomUUID(), 6,
                    nextWeek, AdvertisingPassTerms.STANDARD);
            assertEquals(3, renewed.broadcastLimit());
            assertEquals(3, account(connection, nextWeek).credits());
        }
    }

    @Test
    void expiryRollbackLeavesReservationAndCreditsRecoverable() throws Exception {
        try (var connection = database()) {
            var queued = POLICY.submit(issue(connection, OWNER, START), UUID.randomUUID(), START);
            JdbcAdvertisingRepository.saveTransition(connection, PREFIX, queued);
            execute(connection, "CREATE TRIGGER fail_credit BEFORE UPDATE OF credits ON shopchest_advertising_accounts "
                    + "WHEN NEW.credits>OLD.credits BEGIN SELECT RAISE(ABORT,'forced credit failure'); END");
            assertThrows(SQLException.class, () -> JdbcAdvertisingRepository.settleExpiredPasses(connection, PREFIX, EXPIRY));
            assertEquals(0, account(connection, START).credits());
            assertEquals(queued.request(), JdbcAdvertisingRepository.findOpenRequest(connection, PREFIX, OWNER).orElseThrow());
            assertEquals(1, scalar(connection, "SELECT open_count FROM shopchest_advertising_queue_state"));
            assertEquals(0, scalar(connection, "SELECT COUNT(*) FROM shopchest_advertising_credit_settlements"));
            execute(connection, "DROP TRIGGER fail_credit");
            assertEquals(3, account(connection, EXPIRY).credits());
        }
    }

    @Test
    void failedPassInsertionRollsBackCreditDebitAndReceipt() throws Exception {
        try (var connection = database()) {
            issue(connection, OWNER, START);
            assertEquals(3, account(connection, EXPIRY).credits());
            execute(connection, "CREATE TRIGGER fail_redemption BEFORE INSERT ON shopchest_advertising_passes "
                    + "WHEN NEW.purchase_nonce LIKE 'credit:%' BEGIN SELECT RAISE(ABORT,'forced pass failure'); END");
            UUID nonce = UUID.randomUUID();
            assertThrows(SQLException.class, () -> JdbcAdvertisingRepository.redeemCredits(
                    connection, PREFIX, OWNER, nonce, 3, EXPIRY, AdvertisingPassTerms.STANDARD));
            assertEquals(3, account(connection, EXPIRY).credits());
            assertEquals(0, scalar(connection, "SELECT COUNT(*) FROM shopchest_advertising_credit_redemptions"));
            execute(connection, "DROP TRIGGER fail_redemption");
            assertEquals(3, JdbcAdvertisingRepository.redeemCredits(connection, PREFIX, OWNER, nonce, 3,
                    EXPIRY, AdvertisingPassTerms.STANDARD).broadcastLimit());
            assertEquals(0, account(connection, EXPIRY).credits());
        }
    }

    @Test
    void knownUndeliveredClaimReturnsOneCreditWithoutDoubleRefundAtExpiry() throws Exception {
        try (var connection = database()) {
            var queued = POLICY.submit(issue(connection, OWNER, START), UUID.randomUUID(), START);
            JdbcAdvertisingRepository.saveTransition(connection, PREFIX, queued);
            var sent = POLICY.broadcast(queued.pass(), queued.request(), START);
            assertTrue(JdbcAdvertisingRepository.commitBroadcast(connection, PREFIX, queued.pass(), queued.request(), sent,
                    START, START.plusSeconds(1)));
            JdbcAdvertisingRepository.creditUndeliveredBroadcast(connection, PREFIX, queued.request().id());
            JdbcAdvertisingRepository.creditUndeliveredBroadcast(connection, PREFIX, queued.request().id());
            assertEquals(1, account(connection, START).credits());
            assertEquals(1, JdbcAdvertisingRepository.findPass(connection, PREFIX, OWNER).orElseThrow().broadcastsUsed());
            assertEquals(AdvertisementRequestStatus.UNDELIVERED,
                    JdbcAdvertisingRepository.findRequestById(connection, PREFIX, queued.request().id()).orElseThrow().status());
            assertEquals(3, account(connection, EXPIRY).credits());
        }
    }

    @Test
    void interruptedClaimSurvivesRestartAndReturnsExactlyOneCreditAtTimeout(@TempDir Path directory) throws Exception {
        String url = "jdbc:sqlite:" + directory.resolve("claim-recovery.db");
        UUID requestId = UUID.randomUUID();
        try (var connection = DriverManager.getConnection(url)) {
            JdbcAdvertisingRepository.initialize(connection, PREFIX);
            var queued = POLICY.submit(issue(connection, OWNER, START), requestId, START);
            JdbcAdvertisingRepository.saveTransition(connection, PREFIX, queued);
            var claimed = POLICY.broadcast(queued.pass(), queued.request(), START);
            assertTrue(JdbcAdvertisingRepository.commitBroadcast(connection, PREFIX, queued.pass(), queued.request(),
                    claimed, START, START));
            assertEquals(AdvertisementRequestStatus.CLAIMED,
                    JdbcAdvertisingRepository.findRequestById(connection, PREFIX, requestId).orElseThrow().status());
        }
        try (var connection = DriverManager.getConnection(url)) {
            JdbcAdvertisingRepository.initialize(connection, PREFIX);
            assertEquals(0, JdbcAdvertisingRepository.recoverInterruptedBroadcasts(connection, PREFIX, START.plusSeconds(299)));
            assertEquals(1, JdbcAdvertisingRepository.recoverInterruptedBroadcasts(connection, PREFIX, START.plusSeconds(300)));
            assertEquals(0, JdbcAdvertisingRepository.recoverInterruptedBroadcasts(connection, PREFIX, START.plusSeconds(301)));
            assertEquals(1, account(connection, START.plusSeconds(301)).credits());
            assertFalse(JdbcAdvertisingRepository.completeBroadcast(connection, PREFIX, requestId));
            assertEquals(3, account(connection, EXPIRY).credits());
        }
    }

    @Test
    void acknowledgedAndLegacyBroadcastsNeverReceiveAnInterruptedClaimCredit() throws Exception {
        try (var connection = database()) {
            var queued = POLICY.submit(issue(connection, OWNER, START), UUID.randomUUID(), START);
            JdbcAdvertisingRepository.saveTransition(connection, PREFIX, queued);
            var claimed = POLICY.broadcast(queued.pass(), queued.request(), START);
            assertTrue(JdbcAdvertisingRepository.commitBroadcast(connection, PREFIX, queued.pass(), queued.request(),
                    claimed, START, START));
            assertTrue(JdbcAdvertisingRepository.completeBroadcast(connection, PREFIX, queued.request().id()));
            assertTrue(JdbcAdvertisingRepository.completeBroadcast(connection, PREFIX, queued.request().id()));
            JdbcAdvertisingRepository.creditUndeliveredBroadcast(connection, PREFIX, queued.request().id());
            assertEquals(0, JdbcAdvertisingRepository.recoverInterruptedBroadcasts(connection, PREFIX, START.plusSeconds(300)));
            assertEquals(0, account(connection, START.plusSeconds(300)).credits());
            assertEquals(2, account(connection, EXPIRY).credits());
        }
    }

    @Test
    void unresolvedTokenPurchaseAndForeignRedemptionNonceCannotSpendCredits() throws Exception {
        try (var connection = database()) {
            issue(connection, OWNER, START);
            assertEquals(3, account(connection, EXPIRY).credits());
            var prepared = AdvertisingPassPurchase.prepared("pending-token-purchase",
                    POLICY.issuePass(UUID.randomUUID(), OWNER, EXPIRY), "synthetic-escrow", EXPIRY);
            JdbcAdvertisingRepository.preparePurchase(connection, PREFIX, prepared);
            UUID nonce = UUID.randomUUID();
            assertThrows(IllegalStateException.class, () -> JdbcAdvertisingRepository.redeemCredits(
                    connection, PREFIX, OWNER, nonce, 3, EXPIRY, AdvertisingPassTerms.STANDARD));
            assertEquals(3, account(connection, EXPIRY).credits());
            JdbcAdvertisingRepository.markNotCharged(connection, PREFIX, prepared.nonce());
            JdbcAdvertisingRepository.redeemCredits(connection, PREFIX, OWNER, nonce, 3, EXPIRY, AdvertisingPassTerms.STANDARD);
            assertThrows(IllegalArgumentException.class, () -> JdbcAdvertisingRepository.redeemCredits(
                    connection, PREFIX, UUID.randomUUID(), nonce, 3, EXPIRY, AdvertisingPassTerms.STANDARD));
            assertEquals(0, account(connection, EXPIRY).credits());
        }
    }

    @Test
    void parkedUnavailableOwnerYieldsToOtherEligibleAdvertisements() throws Exception {
        try (var connection = database()) {
            var first = POLICY.submit(issue(connection, OWNER, START), UUID.randomUUID(), START);
            UUID otherOwner = UUID.randomUUID();
            var second = POLICY.submit(issue(connection, otherOwner, START), UUID.randomUUID(), START.plusSeconds(1));
            JdbcAdvertisingRepository.saveTransition(connection, PREFIX, first);
            JdbcAdvertisingRepository.saveTransition(connection, PREFIX, second);
            JdbcAdvertisingRepository.parkRequest(connection, PREFIX, first.request(), START.plusSeconds(30));
            assertEquals(second.request(), JdbcAdvertisingRepository.findNextEligibleRequest(
                    connection, PREFIX, START.plusSeconds(31)).orElseThrow());
        }
    }

    @Test
    void concurrentRedemptionsCannotSpendTheSameCreditsTwice(@TempDir Path directory) throws Exception {
        String url = "jdbc:sqlite:" + directory.resolve("advertising.db") + "?busy_timeout=10000";
        try (var connection = DriverManager.getConnection(url)) {
            JdbcAdvertisingRepository.initialize(connection, PREFIX);
            issue(connection, OWNER, START);
            account(connection, EXPIRY);
        }
        CountDownLatch start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var action = (java.util.concurrent.Callable<Boolean>) () -> {
                start.await();
                try (var connection = DriverManager.getConnection(url)) {
                    try {
                        JdbcAdvertisingRepository.redeemCredits(connection, PREFIX, OWNER, UUID.randomUUID(), 3,
                                EXPIRY, AdvertisingPassTerms.STANDARD);
                        return true;
                    } catch (SQLException | IllegalStateException expectedContention) {
                        return false;
                    }
                }
            };
            var first = workers.submit(action);
            var second = workers.submit(action);
            start.countDown();
            assertEquals(1, (first.get() ? 1 : 0) + (second.get() ? 1 : 0));
        }
        try (var connection = DriverManager.getConnection(url)) {
            assertEquals(0, account(connection, EXPIRY).credits());
            assertEquals(1, scalar(connection, "SELECT COUNT(*) FROM shopchest_advertising_credit_redemptions"));
            assertEquals(3, JdbcAdvertisingRepository.findPass(connection, PREFIX, OWNER).orElseThrow().broadcastLimit());
        }
    }

    private Connection database() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        JdbcAdvertisingRepository.initialize(connection, PREFIX);
        return connection;
    }

    private AdvertisingPass issue(Connection connection, UUID owner, Instant now) throws SQLException {
        AdvertisingPass pass = POLICY.issuePass(UUID.randomUUID(), owner, now);
        return JdbcAdvertisingRepository.issuePass(connection, PREFIX, pass, UUID.randomUUID().toString());
    }

    private AdvertisingPass broadcast(Connection connection, AdvertisingPass pass, Instant at) throws SQLException {
        var queued = POLICY.submit(pass, UUID.randomUUID(), at);
        JdbcAdvertisingRepository.saveTransition(connection, PREFIX, queued);
        var sent = POLICY.broadcast(queued.pass(), queued.request(), at);
        assertTrue(JdbcAdvertisingRepository.commitBroadcast(connection, PREFIX, queued.pass(), queued.request(), sent, at, at));
        assertTrue(JdbcAdvertisingRepository.completeBroadcast(connection, PREFIX, queued.request().id()));
        return sent.pass();
    }

    private AdvertisingAccount account(Connection connection, Instant at) throws SQLException {
        return JdbcAdvertisingRepository.findAccount(connection, PREFIX, OWNER, at);
    }

    private static AdvertisingPass passWithNoRequest(AdvertisingPass pass) {
        return new AdvertisingPass(pass.id(), pass.ownerId(), pass.startsAt(), pass.expiresAt(), pass.broadcastLimit(),
                pass.broadcastsUsed(), pass.ownerCooldown(), pass.lastBroadcastAt(), null);
    }

    private static int scalar(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement(); var row = statement.executeQuery(sql)) {
            assertTrue(row.next());
            return row.getInt(1);
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) { statement.execute(sql); }
    }
}
