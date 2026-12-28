package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.config.Config;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** One-use private chat input, with all validation and mutation returned to the server thread. */
final class ShopMenuTextInput implements Listener {
    private final Plugin plugin;
    private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();

    ShopMenuTextInput(Plugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    void begin(Player player, String label, int limit, Consumer<String> submit, Runnable cancel) {
        player.closeInventory();
        final Prompt prompt = new Prompt(limit, submit, cancel, new AtomicBoolean());
        prompts.put(player.getUniqueId(), prompt);
        player.sendMessage(Component.text("Enter " + label + " in chat (up to " + limit
                + " characters), or type cancel. This reply stays private.", NamedTextColor.AQUA));
        player.sendMessage(Component.text("Expires in 60 seconds. Any command cancels this edit.", NamedTextColor.GRAY));
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (prompts.remove(player.getUniqueId(), prompt) && player.isOnline()) {
                player.sendMessage(Component.text("The menu edit expired. Open /" + Config.mainCommandName + " menu to try again.", NamedTextColor.YELLOW));
            }
        }, 1200L);
    }

    void cancel(Player player) { prompts.remove(player.getUniqueId()); }

    void clear() { prompts.clear(); }

    void shutdown() {
        clear();
        HandlerList.unregisterAll(this);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        final Player player = event.getPlayer();
        final Prompt prompt = prompts.get(player.getUniqueId());
        if (prompt == null) return;
        event.setCancelled(true);
        acceptInput(player, prompt, PlainTextComponentSerializer.plainText().serialize(event.originalMessage()));
    }

    // CMI can broadcast legacy chat before Paper dispatches AsyncChatEvent.
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLegacyChat(AsyncPlayerChatEvent event) {
        final Player player = event.getPlayer();
        final Prompt prompt = prompts.get(player.getUniqueId());
        if (prompt == null) return;
        event.setCancelled(true);
        acceptInput(player, prompt, event.getMessage());
    }

    private void acceptInput(Player player, Prompt prompt, String value) {
        // Both event paths must stay cancelled, but may schedule only one submission.
        if (!prompt.claimed().compareAndSet(false, true)) return;
        final String text = value.strip();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!prompts.remove(player.getUniqueId(), prompt) || !player.isOnline()) return;
            if (text.equalsIgnoreCase("cancel")) {
                prompt.cancel().run();
            } else if (!validLength(text, prompt.limit())) {
                player.sendMessage(Component.text("Enter between 1 and " + prompt.limit()
                        + " characters. Your setting was not changed.", NamedTextColor.RED));
                prompt.cancel().run();
            } else {
                prompt.submit().accept(text);
            }
        });
    }

    static boolean validLength(String value, int limit) {
        return !value.isBlank() && value.codePointCount(0, value.length()) <= limit;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) { cancel(event.getPlayer()); }

    @EventHandler public void onQuit(PlayerQuitEvent event) { cancel(event.getPlayer()); }
    @EventHandler public void onWorldChange(PlayerChangedWorldEvent event) { cancel(event.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { cancel(event.getEntity()); }

    private record Prompt(int limit, Consumer<String> submit, Runnable cancel, AtomicBoolean claimed) { }
}
