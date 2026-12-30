package de.epiceric.shopchest.menu;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** One server-owned page. Neither an item's name nor its metadata grants an action. */
public final class MenuSession implements InventoryHolder {
    private static final TextColor ACTION_HINT_COLOR = TextColor.color(0xffd166);

    public static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private final UUID ownerId;
    private final boolean autoWrapTooltips;
    private final Inventory inventory;
    private final Map<Integer, Consumer<Player>> actions = new HashMap<>();
    private boolean pending;
    private boolean locked;

    MenuSession(Player player, String title, boolean autoWrapTooltips) {
        ownerId = player.getUniqueId();
        this.autoWrapTooltips = autoWrapTooltips;
        inventory = Bukkit.createInventory(this, 54, text(title, NamedTextColor.DARK_AQUA));
        for (int slot = 0; slot < 54; slot++) {
            if (slot < 9 || slot >= 45 || slot % 9 == 0 || slot % 9 == 8) {
                item(slot, Material.LIGHT_BLUE_STAINED_GLASS_PANE, " ", List.of());
            }
        }
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public UUID ownerId() {
        return ownerId;
    }

    public void item(int slot, Material material, String title, List<String> lore) {
        actions.remove(slot);
        inventory.setItem(slot, icon(material, title, lore, autoWrapTooltips));
    }

    public void button(int slot, Material material, String title, List<String> lore,
                       Consumer<Player> action) {
        item(slot, material, title, lore);
        actions.put(slot, action);
    }

    void playerHead(Player player, Consumer<Player> action) {
        button(45, Material.PLAYER_HEAD, player.getName() + "'s shops",
                List.of("Your shop dashboard", "Click to return home"), action);
        final var profile = player.getPlayerProfile();
        // Applying an incomplete profile makes Paper resolve it remotely, including
        // Floodgate identities. Keep the labelled generic head without cached skin data.
        if (!profile.hasTextures()) return;
        ItemStack head = inventory.getItem(45);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setPlayerProfile(profile);
        head.setItemMeta(meta);
        applyTooltipWrapping(head, autoWrapTooltips);
    }

    public void lock() {
        locked = true;
    }

    public void unlock() {
        locked = false;
    }

    Consumer<Player> queueAction(int slot) {
        Consumer<Player> action = actions.get(slot);
        if (pending || locked || action == null) {
            return null;
        }
        pending = true;
        return action;
    }

    void finishAction() {
        pending = false;
    }

    private static ItemStack icon(Material material, String title, List<String> lore, boolean autoWrapTooltips) {
        ItemStack item = ItemStack.of(material.isItem() && !material.isAir() ? material : Material.CHEST);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text(title, NamedTextColor.AQUA));
        meta.lore(lore.stream().map(MenuSession::loreLine).toList());
        item.setItemMeta(meta);
        applyTooltipWrapping(item, autoWrapTooltips);
        return item;
    }

    private static void applyTooltipWrapping(ItemStack icon, boolean autoWrapTooltips) {
        final TooltipDisplay current = icon.getData(DataComponentTypes.TOOLTIP_DISPLAY);
        if ((current == null || current.splitLines()) == autoWrapTooltips) return;

        final TooltipDisplay.Builder tooltip = TooltipDisplay.tooltipDisplay().splitLines(autoWrapTooltips);
        if (current != null) {
            tooltip.hideTooltip(current.hideTooltip()).hiddenComponents(current.hiddenComponents());
        }
        icon.setData(DataComponentTypes.TOOLTIP_DISPLAY, tooltip);
    }

    private static Component loreLine(String line) {
        boolean actionHint = line.startsWith("Click ") || line.startsWith("Click,")
                || line.startsWith("Left-click ") || line.startsWith("Right-click ")
                || line.startsWith("Shift-click ");
        return text(line, actionHint ? ACTION_HINT_COLOR : NamedTextColor.GRAY);
    }

    private static Component text(String value, TextColor color) {
        return Component.text(value, color).decoration(TextDecoration.ITALIC, false);
    }
}
