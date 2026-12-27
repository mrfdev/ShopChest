package de.epiceric.shopchest.menu;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("deprecation") // Legacy CMI privacy cases intentionally exercise AsyncPlayerChatEvent.
class ShopMenuTextInputTest {
    private Plugin plugin;
    private ShopMenuTextInput input;
    private Player player;
    private final List<Listener> registered = new ArrayList<>();
    private final List<Runnable> queued = new ArrayList<>();
    private final List<Runnable> expiry = new ArrayList<>();
    private final List<String> submissions = new ArrayList<>();

    @BeforeEach void setup() {
        plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        PluginManager manager = mock(PluginManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(manager);
        doAnswer(call -> {
            registered.add(call.getArgument(0)); return null;
        }).when(manager).registerEvents(any(Listener.class), eq(plugin));
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(call -> {
            queued.add(call.getArgument(1)); return null;
        });
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), eq(1200L))).thenAnswer(call -> {
            expiry.add(call.getArgument(1)); return null;
        });
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        input = new ShopMenuTextInput(plugin);
    }

    @Test void chatIsPrivateAndSavedOnlyOnceOnTheServerThread() {
        input.begin(player, "description", 180, submissions::add, () -> {});
        AsyncChatEvent first = chat("First description");
        AsyncChatEvent duplicate = chat("Second description");
        input.onChat(first);
        input.onChat(duplicate);
        assertTrue(first.isCancelled());
        assertTrue(duplicate.isCancelled());
        assertTrue(submissions.isEmpty());
        assertEquals(1, queued.size());
        queued.forEach(Runnable::run);
        assertEquals(List.of("First description"), submissions);
    }

    @Test void legacyBroadcasterCannotLeakPriceBeforeModernCapture() throws EventException {
        input.begin(player, "customer-buy price", 32, submissions::add, () -> {});
        LegacyBroadcaster broadcaster = new LegacyBroadcaster();
        AsyncPlayerChatEvent legacy = legacyChat("500");
        dispatchRegistered(legacy, broadcaster);

        // Paper invokes legacy listeners before the modern event and carries cancellation forward.
        AsyncChatEvent modern = chat("500");
        modern.setCancelled(legacy.isCancelled());
        dispatchRegistered(modern);
        assertTrue(legacy.isCancelled());
        assertTrue(modern.isCancelled());
        assertTrue(submissions.isEmpty(), "Settings must wait for the server thread");
        assertEquals(1, queued.size(), "Legacy and modern events share one scheduled submission");
        queued.forEach(Runnable::run);
        assertAll(
                () -> assertEquals(List.of(), broadcaster.publicMessages,
                        "The legacy chat broadcaster must never see the private price reply"),
                () -> assertEquals(List.of("500"), submissions,
                        "Legacy and modern delivery of one reply must submit exactly once"));
    }

    @Test void modernOnlyChatIsCapturedBeforeANormalPriorityBroadcaster() throws EventException {
        input.begin(player, "customer-buy price", 32, submissions::add, () -> {});
        ModernBroadcaster broadcaster = new ModernBroadcaster();
        AsyncChatEvent event = chat("500");
        dispatchRegistered(event, broadcaster);
        assertTrue(event.isCancelled());
        assertTrue(broadcaster.publicMessages.isEmpty());
        assertTrue(submissions.isEmpty());
        assertEquals(1, queued.size());
        runQueued();
        assertEquals(List.of("500"), submissions);
    }

    @Test void bridgeRemainsPrivateWhenTheSubmissionRunsBeforeTheModernEvent() throws EventException {
        input.begin(player, "customer-buy price", 32, submissions::add, () -> {});
        LegacyBroadcaster legacyBroadcaster = new LegacyBroadcaster();
        AsyncPlayerChatEvent legacy = legacyChat("500");
        dispatchRegistered(legacy, legacyBroadcaster);
        assertTrue(legacy.isCancelled());
        assertEquals(1, queued.size());
        runQueued();
        assertEquals(List.of("500"), submissions);

        // The server thread can finish the captured input before Paper constructs its modern event.
        AsyncChatEvent modern = chat("500");
        modern.setCancelled(legacy.isCancelled());
        ModernBroadcaster modernBroadcaster = new ModernBroadcaster();
        dispatchRegistered(modern, modernBroadcaster);
        assertTrue(modern.isCancelled());
        assertTrue(legacyBroadcaster.publicMessages.isEmpty());
        assertTrue(modernBroadcaster.publicMessages.isEmpty());
        assertTrue(queued.isEmpty(), "A completed prompt must not schedule another submission");
        assertEquals(List.of("500"), submissions);
    }

    @Test void legacyOnlyRepliesStayPrivateAndValidateOnTheServerThread() throws EventException {
        for (String value : List.of(" 500 ", " CaNcEl ", "   ", "9999")) {
            submissions.clear();
            AtomicInteger cancellations = new AtomicInteger();
            input.begin(player, "customer-buy price", 3, submissions::add, cancellations::incrementAndGet);
            LegacyBroadcaster broadcaster = new LegacyBroadcaster();
            AsyncPlayerChatEvent event = legacyChat(value);
            dispatchRegistered(event, broadcaster);
            assertTrue(event.isCancelled(), value);
            assertTrue(broadcaster.publicMessages.isEmpty(), value);
            assertTrue(submissions.isEmpty(), value);
            assertEquals(0, cancellations.get(), value);
            assertEquals(1, queued.size(), value);
            runQueued();
            assertEquals(value.strip().equals("500") ? List.of("500") : List.of(), submissions, value);
            assertEquals(value.strip().equals("500") ? 0 : 1, cancellations.get(), value);
        }
    }

    @Test void bridgedCancellationSchedulesAndReturnsToTheMenuOnlyOnce() throws EventException {
        AtomicInteger cancellations = new AtomicInteger();
        input.begin(player, "description", 180, submissions::add, cancellations::incrementAndGet);
        LegacyBroadcaster broadcaster = new LegacyBroadcaster();
        AsyncPlayerChatEvent legacy = legacyChat("cancel");
        dispatchRegistered(legacy, broadcaster);
        AsyncChatEvent modern = chat("cancel");
        modern.setCancelled(legacy.isCancelled());
        dispatchRegistered(modern);
        assertTrue(legacy.isCancelled());
        assertTrue(modern.isCancelled());
        assertTrue(broadcaster.publicMessages.isEmpty());
        assertEquals(1, queued.size());
        assertEquals(0, cancellations.get());
        runQueued();
        assertEquals(1, cancellations.get());
        assertTrue(submissions.isEmpty());
    }

    @Test void ordinaryLegacyChatIsReleasedAfterExpiryCancellationOrClear() throws EventException {
        for (String action : List.of("expiry", "cancel", "clear")) {
            input.begin(player, "description", 180, submissions::add, () -> {});
            switch (action) {
                case "expiry" -> expiry.getLast().run();
                case "cancel" -> input.cancel(player);
                case "clear" -> input.clear();
                default -> throw new AssertionError(action);
            }
            AsyncPlayerChatEvent ordinary = legacyChat("Hello everyone");
            dispatchRegistered(ordinary);
            assertFalse(ordinary.isCancelled(), action);
            assertTrue(queued.isEmpty(), action);
            assertTrue(submissions.isEmpty(), action);
        }
    }

    @Test void queuedLegacyReplyCannotApplyAfterLifecycleInvalidation() throws EventException {
        for (String action : List.of("clear", "quit", "command", "world change", "offline")) {
            input.begin(player, "customer-buy price", 32, submissions::add, () -> {});
            dispatchRegistered(legacyChat("500"));
            assertEquals(1, queued.size(), action);
            switch (action) {
                case "clear" -> input.clear();
                case "quit" -> dispatchRegistered(new PlayerQuitEvent(player, Component.empty(),
                        PlayerQuitEvent.QuitReason.DISCONNECTED));
                case "command" -> dispatchRegistered(new PlayerCommandPreprocessEvent(player, "/shops menu",
                        new HashSet<>(Set.of(player))));
                case "world change" -> dispatchRegistered(new PlayerChangedWorldEvent(player, mock(World.class)));
                case "offline" -> when(player.isOnline()).thenReturn(false);
                default -> throw new AssertionError(action);
            }
            runQueued();
            assertTrue(submissions.isEmpty(), action);
            when(player.isOnline()).thenReturn(true);
        }
    }

    @Test void oldCallbackAndExpiryCannotConsumeAReplacementPrompt() throws EventException {
        input.begin(player, "old price", 32, value -> submissions.add("old:" + value), () -> {});
        dispatchRegistered(legacyChat("500"));
        Runnable oldCallback = queued.removeFirst();
        Runnable oldExpiry = expiry.getLast();
        input.begin(player, "new price", 32, value -> submissions.add("new:" + value), () -> {});
        oldExpiry.run();
        oldCallback.run();
        assertTrue(submissions.isEmpty());
        AsyncPlayerChatEvent replacement = legacyChat("750");
        dispatchRegistered(replacement);
        assertTrue(replacement.isCancelled());
        assertEquals(1, queued.size());
        runQueued();
        assertEquals(List.of("new:750"), submissions);
    }

    @Test void newMenuOrReloadInvalidatesAlreadyQueuedInput() {
        input.begin(player, "description", 180, submissions::add, () -> {});
        input.onChat(chat("Late edit"));
        input.clear();
        queued.forEach(Runnable::run);
        assertTrue(submissions.isEmpty());
    }

    @Test void expiredInputDoesNotCaptureOrdinaryChat() {
        input.begin(player, "description", 180, submissions::add, () -> {});
        expiry.getFirst().run();
        AsyncChatEvent ordinary = chat("Hello everyone");
        input.onChat(ordinary);
        assertFalse(ordinary.isCancelled());
        assertTrue(queued.isEmpty());
    }

    @Test void unicodeLengthMatchesProfilePolicyAndBlankTextIsRejected() {
        assertTrue(ShopMenuTextInput.validLength("😀".repeat(32), 32));
        assertFalse(ShopMenuTextInput.validLength("😀".repeat(33), 32));
        assertFalse(ShopMenuTextInput.validLength("   ", 32));
    }

    private AsyncChatEvent chat(String text) {
        return new AsyncChatEvent(true, player, java.util.Set.of(), ChatRenderer.defaultRenderer(),
                Component.text(text), Component.text(text), mock(net.kyori.adventure.chat.SignedMessage.class));
    }

    private AsyncPlayerChatEvent legacyChat(String text) {
        return new AsyncPlayerChatEvent(true, player, text, new HashSet<>(Set.of(player)));
    }

    private void runQueued() {
        List<Runnable> tasks = List.copyOf(queued);
        queued.clear();
        tasks.forEach(Runnable::run);
    }

    private void dispatchRegistered(Event event, Listener... additional) throws EventException {
        // Model CMI having registered first: equal priority must not hide an ordering bug.
        List<Listener> listeners = new ArrayList<>(List.of(additional));
        listeners.addAll(registered);
        List<RegisteredListener> handlers = new ArrayList<>();
        for (Listener listener : listeners) {
            for (var method : listener.getClass().getDeclaredMethods()) {
                EventHandler annotation = method.getAnnotation(EventHandler.class);
                if (annotation == null || method.getParameterCount() != 1
                        || !method.getParameterTypes()[0].isInstance(event)) continue;
                handlers.add(new RegisteredListener(listener, (target, delivered) -> {
                    try {
                        method.invoke(target, delivered);
                    } catch (ReflectiveOperationException exception) {
                        throw new EventException(exception);
                    }
                }, annotation.priority(), plugin, annotation.ignoreCancelled()));
            }
        }
        handlers.sort(Comparator.comparing(RegisteredListener::getPriority));
        for (RegisteredListener handler : handlers) handler.callEvent(event);
    }

    private static final class LegacyBroadcaster implements Listener {
        private final List<String> publicMessages = new ArrayList<>();

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onChat(AsyncPlayerChatEvent event) {
            publicMessages.add(event.getMessage());
            event.setCancelled(true);
        }
    }

    private static final class ModernBroadcaster implements Listener {
        private final List<String> publicMessages = new ArrayList<>();

        @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
        public void onChat(AsyncChatEvent event) {
            publicMessages.add(PlainTextComponentSerializer.plainText().serialize(event.message()));
            event.setCancelled(true);
        }
    }
}
