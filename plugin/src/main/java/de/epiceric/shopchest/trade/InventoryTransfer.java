package de.epiceric.shopchest.trade;

import de.epiceric.shopchest.utils.Utils;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Single-use server-thread plan. Capture only the slots we intend to modify. */
public final class InventoryTransfer {
    private final List<Change> changes = new ArrayList<>();
    private int attempted;

    private record Change(Inventory inventory, int slot, ItemStack before, ItemStack after) {
        boolean matches(ItemStack expected) {
            return Objects.equals(expected, present(inventory.getItem(slot)));
        }

        void write(ItemStack value) {
            inventory.setItem(slot, copy(value));
        }
    }

    private InventoryTransfer() {}

    /** A null source issues admin stock, a null destination consumes an admin sale. */
    public static Optional<InventoryTransfer> plan(
            Inventory source, Inventory destination, ItemStack item, int amount) {
        if (source == destination || amount <= 0 || present(item) == null || item.getAmount() <= 0) {
            return Optional.empty();
        }
        if (destination != null && !Utils.acceptsProduct(destination, item)) return Optional.empty();
        InventoryTransfer plan = new InventoryTransfer();
        if (source != null && !plan.collect(source, item, amount, false)) return Optional.empty();
        if (destination != null && !plan.collect(destination, item, amount, true)) return Optional.empty();
        return Optional.of(plan);
    }

    private boolean collect(Inventory inventory, ItemStack item, int remaining, boolean adding) {
        int limit = Math.min(item.getMaxStackSize(), inventory.getMaxStackSize());
        if (limit <= 0) return false;
        int storage = inventory instanceof PlayerInventory ? 36 : inventory.getSize();
        int count = inventory instanceof PlayerInventory ? storage + 1 : storage;
        // Top up identical stacks before using empty slots. Armor is never trade stock.
        for (int pass = 0; pass <= (adding ? 1 : 0); pass++) {
            for (int i = 0; i < count; i++) {
                int slot = i == storage ? 40 : i;
                ItemStack current = present(inventory.getItem(slot));
                if (pass == 0 ? !Utils.isItemSimilar(current, item) : current != null) continue;
                int before = current == null ? 0 : current.getAmount();
                if (current != null && (before <= 0 || before > current.getMaxStackSize())) return false;
                int moved = Math.min(remaining, adding ? limit - before : before);
                if (moved <= 0) continue;
                int after = adding ? before + moved : before - moved;
                ItemStack next = null;
                if (after > 0) {
                    next = (current == null ? item : current).clone();
                    next.setAmount(after);
                }
                changes.add(new Change(inventory, slot, copy(current), next));
                remaining -= moved;
                if (remaining == 0) return true;
            }
        }
        return false;
    }

    private static ItemStack copy(ItemStack value) {
        return value == null ? null : value.clone();
    }

    private static ItemStack present(ItemStack value) {
        // An invalid non-air stack is not an empty slot. Never overwrite it.
        return value == null || value.getType() == Material.AIR ? null : value;
    }

    boolean ready() {
        return attempted == 0 && original();
    }

    boolean original() {
        return changes.stream().allMatch(c -> c.matches(c.before));
    }

    boolean apply() {
        if (!ready()) return false;
        for (Change c : changes) {
            if (!c.matches(c.before)) return false;
            attempted++; // A setter may throw after changing the slot.
            c.write(c.after);
            if (!c.matches(c.after)) return false;
        }
        return delivered();
    }

    boolean delivered() {
        return attempted == changes.size() && changes.stream().allMatch(c -> c.matches(c.after));
    }

    boolean restore() {
        // Undo delivery first. Never restore the source while a delivered copy might remain.
        for (int i = attempted - 1; i >= 0; i--) {
            Change c = changes.get(i);
            if (c.matches(c.before)) continue;
            if (!c.matches(c.after)) return false;
            try {
                c.write(c.before);
            } catch (RuntimeException failure) {
                if (!c.matches(c.before)) return false;
            }
            if (!c.matches(c.before)) return false;
        }
        return original();
    }
}
