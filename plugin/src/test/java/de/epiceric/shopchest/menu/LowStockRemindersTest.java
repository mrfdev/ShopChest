package de.epiceric.shopchest.menu;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LowStockRemindersTest {
    @Test
    void burstsMergeAndOnlyDeliveredNoticesConsumeTheOwnersCooldown() {
        var queue = new LowStockReminders.Queue();
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        assertTrue(queue.add(owner, 1));
        assertFalse(queue.add(owner, 2));
        assertTrue(queue.add(other, 3));
        assertEquals(java.util.Set.of(owner, other), queue.drain());
        queue.sent(owner, 1000, 60);
        assertFalse(queue.add(owner, 1001));
        assertTrue(queue.add(other, 1001));
        assertTrue(queue.add(owner, 1000 + 60 * 60_000L));
        assertEquals(2, queue.drain().size());
    }
}
