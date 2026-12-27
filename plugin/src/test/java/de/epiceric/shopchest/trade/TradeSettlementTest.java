package de.epiceric.shopchest.trade;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static de.epiceric.shopchest.trade.TradeSettlement.Status.*;
import static net.milkbowl.vault.economy.EconomyResponse.ResponseType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TradeSettlementTest {
    private final Economy vault = mock(Economy.class);
    private final OfflinePlayer payer = account();
    private final OfflinePlayer payee = account();
    private final List<String> calls = new ArrayList<>();
    private final ItemStack[] stock = {new Stack(2, "pdc"), new Stack(2, "pdc")};
    private final ItemStack[] bag = {new Stack(1, "other"), null};
    private final Inventory source = inventory(Inventory.class, stock);
    private final Inventory destination = inventory(Inventory.class, bag);
    private double balance = 20;
    private double proceeds = 1;

    private static OfflinePlayer account() {
        OfflinePlayer account = mock(OfflinePlayer.class);
        when(account.getUniqueId()).thenReturn(UUID.randomUUID());
        return account;
    }

    private static <T extends Inventory> T inventory(Class<T> type, ItemStack[] slots) {
        T inventory = mock(type);
        when(inventory.getSize()).thenReturn(slots.length);
        when(inventory.getMaxStackSize()).thenReturn(64);
        when(inventory.getItem(anyInt())).thenAnswer(call -> slots[call.getArgument(0, Integer.class)]);
        doAnswer(call -> {
            slots[call.getArgument(0, Integer.class)] = call.getArgument(1);
            return null;
        }).when(inventory).setItem(anyInt(), any());
        return inventory;
    }

    @BeforeEach void balances() {
        when(vault.getBalance(payer, "world")).thenAnswer(c -> balance);
        when(vault.getBalance(payee, "world")).thenAnswer(c -> proceeds);
        when(vault.withdrawPlayer(payer, "world", 5)).thenAnswer(c -> {
            calls.add("debit");
            return new EconomyResponse(5, balance -= 5, SUCCESS, "");
        });
        when(vault.depositPlayer(payee, "world", 5)).thenAnswer(c -> {
            calls.add("credit");
            return new EconomyResponse(5, proceeds += 5, SUCCESS, "");
        });
        when(vault.depositPlayer(payer, "world", 5)).thenAnswer(c -> {
            calls.add("refund");
            return new EconomyResponse(5, balance += 5, SUCCESS, "");
        });
    }

    private InventoryTransfer plan() {
        return InventoryTransfer.plan(source, destination, new Stack(1, "pdc"), 3).orElseThrow();
    }

    private TradeSettlement.Status settle(BooleanSupplier valid) {
        return TradeSettlement.settle(vault, payer, payee, "world", 5, plan(), valid).status();
    }

    private void untouched() {
        assertArrayEquals(new ItemStack[]{new Stack(2, "pdc"), new Stack(2, "pdc")}, stock);
        assertArrayEquals(new ItemStack[]{new Stack(1, "other"), null}, bag);
        assertEquals(20, balance);
        assertEquals(1, proceeds);
    }

    @Test void stoppedCreationReversesOnlyAnObservedChargeAndRejectedRefundNeedsStaff() {
        assertEquals(REFUNDED, TradeSettlement.chargeCreation(vault, payer, "world", 5, () -> balance == 20).status());
        assertEquals(List.of("debit", "refund"), calls);
        untouched();
        doReturn(new EconomyResponse(0, 20, FAILURE, "no")).when(vault).withdrawPlayer(payer, "world", 5);
        assertEquals(FAILED, TradeSettlement.chargeCreation(vault, payer, "world", 5, () -> true).status());
        assertEquals(List.of("debit", "refund"), calls);
        doReturn(new EconomyResponse(0, 20, FAILURE, "no")).when(vault).depositPlayer(payer, "world", 5);
        assertEquals(REVIEW, TradeSettlement.refundRemoval(vault, payer, "world", 5).status());
        untouched();
    }

    @Test void successfulTransferUsesExactSlotsAndBothBalances() {
        assertEquals(FINALIZED, settle(() -> true));
        assertEquals(List.of("debit", "credit"), calls);
        assertEquals(15, balance);
        assertEquals(6, proceeds);
        assertArrayEquals(new ItemStack[]{null, new Stack(1, "pdc")}, stock);
        assertArrayEquals(new ItemStack[]{new Stack(1, "other"), new Stack(3, "pdc")}, bag);
    }

    @Test void providerCannotCreditTheBuyerBackAndStillReportAnOrdinarySale() {
        doAnswer(c -> {
            calls.add("credit");
            balance += 5; // a second callback reverses the buyer's debit
            return new EconomyResponse(5, proceeds += 5, SUCCESS, "");
        }).when(vault).depositPlayer(payee, "world", 5);
        assertEquals(REVIEW, settle(() -> true));
        assertEquals(List.of("debit", "credit"), calls);
        assertEquals(20, balance);
        assertEquals(6, proceeds);
        assertEquals(new Stack(3, "pdc"), bag[1]);
    }

    @Test void paymentMustBeRepresentableBeforeTakingStockOrMoney() {
        for (boolean hugePayer : new boolean[]{true, false}) {
            balance = hugePayer ? 1e16 : 20; // a five-unit transfer would move only four
            proceeds = hugePayer ? 1 : 1e16;
            assertEquals(FAILED, settle(() -> true));
            assertTrue(calls.isEmpty());
            assertNull(bag[1]);
        }
        balance = 20;
        proceeds = 1;
        when(vault.fractionalDigits()).thenReturn(2);
        assertEquals(FAILED, TradeSettlement.settle(vault, payer, payee, "world", 0.125, plan(), () -> true).status());
        verify(vault, never()).withdrawPlayer(any(OfflinePlayer.class), anyString(), anyDouble());
        untouched();
    }

    @Test void rejectedDebitNeverMintsARefund() {
        doReturn(new EconomyResponse(0, 20, FAILURE, "no")).when(vault).withdrawPlayer(payer, "world", 5);
        assertEquals(FAILED, settle(() -> true));
        verify(vault, never()).depositPlayer(any(OfflinePlayer.class), anyString(), anyDouble());
        untouched();
    }

    @Test void unsuccessfulDebitCannotSilentlyCreditTheOtherAccount() {
        doAnswer(c -> {
            proceeds += 5;
            return new EconomyResponse(0, balance, FAILURE, "no");
        }).when(vault).withdrawPlayer(payer, "world", 5);
        assertEquals(REVIEW, settle(() -> true));
        assertNull(bag[1]);
        assertEquals(20, balance);
        assertEquals(6, proceeds);
        verify(vault, never()).depositPlayer(any(OfflinePlayer.class), anyString(), anyDouble());
    }

    @Test void aRefundMustLeaveBothAccountsAndAllPlannedSlotsIntact() {
        doReturn(new EconomyResponse(0, 1, FAILURE, "no")).when(vault).depositPlayer(payee, "world", 5);
        doAnswer(c -> {
            proceeds += 5;
            return new EconomyResponse(5, balance += 5, SUCCESS, "");
        }).when(vault).depositPlayer(payer, "world", 5);
        assertEquals(REVIEW, settle(() -> true));
        proceeds = 1;
        doAnswer(c -> {
            bag[1] = new Stack(3, "pdc");
            return new EconomyResponse(5, balance += 5, SUCCESS, "");
        }).when(vault).depositPlayer(payer, "world", 5);
        assertEquals(REVIEW, settle(() -> true));
        assertEquals(20, balance);
        assertEquals(new Stack(3, "pdc"), bag[1]);
    }

    @Test void changedDestinationBeforeAnyPlannedWriteNeedsReviewAndNoAutomaticRefund() {
        doAnswer(c -> {
            bag[1] = new Stack(3, "pdc");
            return new EconomyResponse(5, balance -= 5, SUCCESS, "");
        }).when(vault).withdrawPlayer(payer, "world", 5);
        assertEquals(REVIEW, settle(() -> true));
        assertEquals(15, balance);
        assertEquals(new Stack(3, "pdc"), bag[1]);
        verify(vault, never()).depositPlayer(any(OfflinePlayer.class), anyString(), anyDouble());
    }

    @Test void rejectedCreditRestoresExactItemsAndOnlyTheConfirmedDebit() {
        doReturn(new EconomyResponse(0, 1, FAILURE, "no")).when(vault).depositPlayer(payee, "world", 5);
        assertEquals(REFUNDED, settle(() -> true));
        assertEquals(List.of("debit", "refund"), calls);
        verify(vault, never()).withdrawPlayer(eq(payee), anyString(), anyDouble());
        untouched();
    }

    @Test void staleOrCancelledBeforePaymentAndRevocationBeforeDeliveryAreSafe() {
        assertEquals(FAILED, settle(() -> false));
        assertTrue(calls.isEmpty());
        assertEquals(REFUNDED, settle(() -> balance == 20));
        assertEquals(List.of("debit", "refund"), calls);
        untouched();
    }

    @Test void silentDestinationFailureAndThrowAfterSourceWriteAreReversible() {
        doNothing().when(destination).setItem(eq(1), any());
        assertEquals(REFUNDED, settle(() -> true));
        untouched();
        doAnswer(c -> {
            stock[1] = c.getArgument(1);
            throw new IllegalStateException("write threw after applying");
        }).when(source).setItem(eq(1), any());
        assertEquals(REFUNDED, settle(() -> true));
        untouched();
    }

    @Test void conflictingChangesAreNeverOverwrittenOrAutomaticallyRefunded() {
        doAnswer(c -> { bag[1] = new Stack(1, "foreign"); return null; })
                .when(destination).setItem(eq(1), any());
        assertEquals(REVIEW, settle(() -> true));
        assertEquals(new Stack(1, "foreign"), bag[1]);
        assertEquals(List.of("debit"), calls);
    }

    @Test void rejectedRefundStaysHeldForReview() {
        doReturn(new EconomyResponse(0, 1, FAILURE, "no")).when(vault).depositPlayer(payee, "world", 5);
        doReturn(new EconomyResponse(0, 15, FAILURE, "no")).when(vault).depositPlayer(payer, "world", 5);
        assertEquals(REVIEW, settle(() -> true));
        assertEquals(15, balance);
        assertNull(bag[1]);
    }

    @Test void unknownCreditCannotAssumeEitherSuccessOrSafeRefund() {
        doAnswer(c -> { proceeds += 5; throw new IllegalStateException("lost response"); })
                .when(vault).depositPlayer(payee, "world", 5);
        assertEquals(REVIEW, settle(() -> true));
        assertEquals(6, proceeds);
        assertEquals(15, balance);
        assertEquals(new Stack(3, "pdc"), bag[1]);
        verify(vault, never()).depositPlayer(payer, "world", 5);
    }

    @Test void falseSuccessNullAndChangedBalanceOnFailureAreAmbiguous() {
        doReturn(new EconomyResponse(5, 15, SUCCESS, "")).when(vault).withdrawPlayer(payer, "world", 5);
        assertEquals(REVIEW, settle(() -> true));
        doReturn(null).when(vault).withdrawPlayer(payer, "world", 5);
        assertEquals(REVIEW, settle(() -> true));
        doAnswer(c -> new EconomyResponse(0, balance -= 5, FAILURE, "error"))
                .when(vault).withdrawPlayer(payer, "world", 5);
        assertEquals(REVIEW, settle(() -> true));
        assertNull(bag[1]);
        verify(vault, never()).depositPlayer(any(OfflinePlayer.class), anyString(), anyDouble());
    }

    @Test void staleSlotsAndInvalidQuotesAreRejectedBeforePayment() {
        var transfer = plan();
        stock[1] = new Stack(2, "substitute");
        assertEquals(FAILED, TradeSettlement.settle(vault, payer, payee, "world", 5, transfer, () -> true).status());
        for (double value : new double[]{0, -2, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertEquals(FAILED, TradeSettlement.settle(vault, payer, payee, "world", value, transfer, () -> true).status());
        }
        assertTrue(calls.isEmpty());
        assertEquals(new Stack(2, "substitute"), stock[1]);
        assertNull(bag[1]);
    }

    @Test void adminBuyAndSellUseOnlyCustomerAndNeverShopStock() {
        var issue = InventoryTransfer.plan(null, destination, new Stack(1, "pdc"), 3).orElseThrow();
        assertEquals(FINALIZED, TradeSettlement.settle(vault, payer, null, "world", 5, issue, () -> true).status());
        var consume = InventoryTransfer.plan(destination, null, new Stack(1, "pdc"), 3).orElseThrow();
        assertEquals(FINALIZED, TradeSettlement.settle(vault, null, payee, "world", 5, consume, () -> true).status());
        assertEquals(List.of("debit", "credit"), calls);
        assertNull(bag[1]);
        assertEquals(2, stock[0].getAmount());
    }

    @Test void noTradeOverwritesAnInvalidStackOrUsesOversizedStock() {
        bag[1] = new Stack(0, "foreign");
        assertTrue(InventoryTransfer.plan(source, destination, new Stack(1, "pdc"), 1).isEmpty());
        bag[1] = null;
        stock[0] = new Stack(5, "pdc");
        assertTrue(InventoryTransfer.plan(source, destination, new Stack(1, "pdc"), 3).isEmpty());
        assertTrue(calls.isEmpty());
    }

    @Test void limitsOffhandAndArmorAreRespected() {
        ItemStack[] slots = new ItemStack[41];
        for (int i = 0; i < 36; i++) slots[i] = new Stack(4, "pdc");
        var player = inventory(PlayerInventory.class, slots);
        assertTrue(InventoryTransfer.plan(null, player, new Stack(1, "pdc"), 5).isEmpty());
        assertTrue(InventoryTransfer.plan(source, destination, new Stack(1, "pdc"), 5).isEmpty());
        assertTrue(InventoryTransfer.plan(source, source, new Stack(1, "pdc"), 1).isEmpty());
        assertTrue(InventoryTransfer.plan(source, destination, new Stack(1, "pdc"), 0).isEmpty());
        var issue = InventoryTransfer.plan(null, player, new Stack(1, "pdc"), 4).orElseThrow();
        assertEquals(FINALIZED, TradeSettlement.settle(vault, payer, null, "world", 5, issue, () -> true).status());
        for (int i = 36; i < 40; i++) assertNull(slots[i]);
        assertEquals(new Stack(4, "pdc"), slots[40]);
    }

    /** Value semantics for real inventory/CMI coverage's server-free counterpart. */
    private static final class Stack extends ItemStack {
        private int amount;
        private final String metadata;
        Stack(int amount, String metadata) { this.amount = amount; this.metadata = metadata; }
        @Override public Stack clone() { return new Stack(amount, metadata); }
        @Override public int getAmount() { return amount; }
        @Override public void setAmount(int amount) { this.amount = amount; }
        @Override public Material getType() { return Material.DIAMOND; }
        @Override public int getMaxStackSize() { return 4; }
        @Override public boolean isSimilar(ItemStack that) { return that instanceof Stack s && metadata.equals(s.metadata); }
        @Override public boolean equals(Object other) { return other instanceof Stack s && isSimilar(s) && amount == s.amount; }
        @Override public int hashCode() { return 31 * metadata.hashCode() + amount; }
        @Override public String toString() { return amount + " " + metadata; }
    }
}
