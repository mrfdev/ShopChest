package de.epiceric.shopchest.trade;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.OfflinePlayer;

import java.math.BigDecimal;
import java.util.function.BooleanSupplier;

import static de.epiceric.shopchest.trade.TradeSettlement.Status.*;

/** Execute once on the main thread, after a durable reservation and a cancellable event. */
public final class TradeSettlement {
    public enum Status { FINALIZED, FAILED, REFUNDED, REVIEW }
    public record Result(Status status, String stage) {}
    private enum Movement { CONFIRMED, REJECTED, UNKNOWN }

    private TradeSettlement() {}

    private static boolean representable(Economy vault, double price) {
        if (!Double.isFinite(price) || price <= 0) return false;
        int digits = vault.fractionalDigits();
        return digits < 0 || BigDecimal.valueOf(price).stripTrailingZeros().scale() <= digits;
    }

    /** Caller must have reserved the owner and site. Only a confirmed debit authorizes insertion. */
    public static Result chargeCreation(Economy vault, OfflinePlayer owner, String world, double price,
                                        BooleanSupplier valid) {
        if (!representable(vault, price) || !valid.getAsBoolean()) return new Result(FAILED, "fee-preflight");
        Payment debit = new Payment(vault, owner, world, -price);
        if (!debit.possible()) return new Result(FAILED, "fee-balance");
        return switch (debit.move()) {
            case REJECTED -> new Result(FAILED, "fee-rejected");
            case UNKNOWN -> new Result(REVIEW, "fee-debit");
            case CONFIRMED -> {
                if (valid.getAsBoolean() && debit.confirmed()) yield new Result(FINALIZED, "fee-paid");
                yield new Result(debit.refund() ? REFUNDED : REVIEW, "fee-stale");
            }
        };
    }

    /** A committed removal already owes this refund. An unpaid or uncertain leg must stay held. */
    public static Result refundRemoval(Economy vault, OfflinePlayer owner, String world, double price) {
        if (representable(vault, price)) {
            Payment credit = new Payment(vault, owner, world, price);
            if (credit.possible() && credit.move() == Movement.CONFIRMED) return new Result(REFUNDED, "removal-paid");
        }
        return new Result(REVIEW, "removal-unpaid");
    }

    public static Result settle(Economy vault, OfflinePlayer payer, OfflinePlayer payee,
                                String world, double price, InventoryTransfer items, BooleanSupplier valid) {
        if (!Double.isFinite(price) || price <= 0 || (payer == null && payee == null)
                || (payer != null && payee != null && payer.getUniqueId().equals(payee.getUniqueId()))
                || !valid.getAsBoolean() || !items.ready()) {
            return new Result(FAILED, "preflight");
        }
        if (!representable(vault, price)) {
            return new Result(FAILED, "precision");
        }
        Payment debit = payer == null ? null : new Payment(vault, payer, world, -price);
        Payment credit = payee == null ? null : new Payment(vault, payee, world, price);
        if ((debit != null && !debit.possible()) || (credit != null && !credit.possible())) {
            return new Result(FAILED, "balance");
        }
        if (debit != null) {
            Movement movement = debit.move();
            if (movement == Movement.REJECTED) {
                return new Result(items.original() && debit.unchanged() && (credit == null || credit.unchanged())
                        ? FAILED : REVIEW, "debit");
            }
            if (movement != Movement.CONFIRMED || (credit != null && !credit.unchanged())) {
                return new Result(REVIEW, "debit");
            }
        }
        boolean delivered;
        try {
            // Vault may call other plugins synchronously. Check the session and AutoSell again.
            delivered = valid.getAsBoolean() && items.apply();
        } catch (RuntimeException | LinkageError failure) {
            delivered = false;
        }
        if (!delivered) return reverse(debit, credit, items, "delivery");
        if (credit != null) {
            Movement movement = credit.move();
            if (movement == Movement.REJECTED) return reverse(debit, credit, items, "credit");
            if (movement != Movement.CONFIRMED) return new Result(REVIEW, "credit");
        }
        // A provider callback for the second account may also affect the first account.
        if (!items.delivered() || (debit != null && !debit.confirmed()) || (credit != null && !credit.confirmed())) {
            return new Result(REVIEW, "post-credit");
        }
        return new Result(FINALIZED, "verified");
    }

    private static Result reverse(Payment debit, Payment credit, InventoryTransfer items, String stage) {
        try {
            if (!items.restore()) return new Result(REVIEW, "restore-" + stage);
        } catch (RuntimeException | LinkageError failure) {
            return new Result(REVIEW, "restore-" + stage);
        }
        if (credit != null && !credit.unchanged()) return new Result(REVIEW, "restore-" + stage);
        if (debit == null) return new Result(FAILED, stage);
        // Provider callbacks may change another account or slots even when the refund succeeds.
        boolean restored = debit.refund() && (credit == null || credit.unchanged()) && items.original();
        return restored ? new Result(REFUNDED, stage) : new Result(REVIEW, "refund-" + stage);
    }

    private record Payment(Economy vault, OfflinePlayer account, String world, double delta, double before) {
        Payment(Economy vault, OfflinePlayer account, String world, double delta) {
            this(vault, account, world, delta, vault.getBalance(account, world));
        }

        boolean possible() {
            double expected = before + delta;
            return Double.isFinite(before) && Double.isFinite(expected) && (delta > 0 || before >= -delta)
                    && Math.abs((expected - before) - delta) <= Math.abs(delta) * 1.0e-7;
        }

        boolean unchanged() {
            return vault.getBalance(account, world) == before;
        }

        boolean confirmed() {
            return matches(vault.getBalance(account, world));
        }

        private boolean matches(double after) {
            double expected = before + delta;
            // Accept floating point noise, never zero or a materially different payment.
            double tolerance = Math.min(Math.abs(delta) * 1.0e-7, 4 * Math.max(Math.ulp(before), Math.ulp(expected)));
            return before != after && Math.abs(after - expected) <= tolerance;
        }

        boolean refund() {
            double current = vault.getBalance(account, world);
            if (!matches(current)) return false;
            Payment refund = new Payment(vault, account, world, -delta, current);
            if (!refund.possible() || refund.move() != Movement.CONFIRMED) return false;
            double tolerance = Math.min(Math.abs(delta) * 1.0e-7, 4 * Math.max(Math.ulp(before), Math.ulp(delta)));
            return Math.abs(vault.getBalance(account, world) - before) <= tolerance;
        }

        Movement move() {
            try {
                if (vault.getBalance(account, world) != before) return Movement.UNKNOWN;
                EconomyResponse response = delta > 0 ? vault.depositPlayer(account, world, delta)
                        : vault.withdrawPlayer(account, world, -delta);
                if (response == null) return Movement.UNKNOWN;
                double after = vault.getBalance(account, world);
                if (!response.transactionSuccess()) return before == after ? Movement.REJECTED : Movement.UNKNOWN;
                return matches(after) ? Movement.CONFIRMED : Movement.UNKNOWN;
            } catch (RuntimeException | LinkageError failure) {
                // A provider can throw after committing. Never guess or replay that leg.
                return Movement.UNKNOWN;
            }
        }
    }
}
