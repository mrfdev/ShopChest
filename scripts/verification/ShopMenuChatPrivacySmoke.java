import de.epiceric.shopchest.ShopChest;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
/** Real registered input/CMI formatting handlers; synthetic players never enter CMI identity hooks. */
@SuppressWarnings("deprecation")
public final class ShopMenuChatPrivacySmoke extends JavaPlugin {
    private static final String LEGACY_CMI = "com.Zrips.CMI.Modules.ChatFormat.ChatFormatListener";
    private static final String PAPER_CMI = "com.Zrips.CMI.Modules.ChatFormat.Paper_ChatFormatListener";
    private final AtomicInteger assertions = new AtomicInteger();
    private final AtomicInteger publicDeliveries = new AtomicInteger();
    private final AtomicInteger rawConverterCalls = new AtomicInteger();
    private final AtomicInteger paperFormatterChecks = new AtomicInteger();
    private final List<String> submissions = new ArrayList<>();
    private final PublicObserver observer = new PublicObserver();
    private ShopChest shops;
    private Listener input;
    private Method begin;
    private Method shutdown;
    private Player sender;
    private Player recipient;
    private String expectedMode;
    private volatile boolean running;
    @Override public void onEnable() {
        shops = (ShopChest) Bukkit.getPluginManager().getPlugin("ShopChest");
        Objects.requireNonNull(getCommand("chatprivacysmoke")).setExecutor((source, command, label, args) -> {
            if (source instanceof ConsoleCommandSender && !running) guarded(() -> {
                require(args.length == 1 && Set.of("legacy", "modern").contains(args[0]), "Expected chat mode is required");
                start(args[0]);
            });
            return true;
        });
    }

    private void start(String mode) throws Exception {
        require(Bukkit.isPrimaryThread(), "Setup is on server thread");
        require(Bukkit.getOnlinePlayers().isEmpty(), "Disposable fixture has no connected players");
        require(Bukkit.getWorlds().getFirst().getName().equals("stable-fixture"), "Disposable world only");
        running = true;
        expectedMode = mode;
        submissions.clear();
        publicDeliveries.set(0);
        rawConverterCalls.set(0);
        paperFormatterChecks.set(0);
        sender = player(UUID.fromString("00000000-0000-0000-0009-01faeaf07771"), false);
        recipient = player(UUID.fromString("00000000-0000-0000-0009-01faeaf07772"), true);
        // Fixture-only access to the real package-private helper, without creating shops or editing data.
        Class<?> type = Class.forName("de.epiceric.shopchest.menu.ShopMenuTextInput");
        var constructor = type.getDeclaredConstructor(Plugin.class);
        constructor.setAccessible(true);
        input = (Listener) constructor.newInstance(shops);
        begin = type.getDeclaredMethod("begin", Player.class, String.class, int.class, Consumer.class, Runnable.class);
        begin.setAccessible(true);
        shutdown = type.getDeclaredMethod("shutdown");
        shutdown.setAccessible(true);
        Bukkit.getPluginManager().registerEvents(observer, this);
        verifyOrdering();
        prompt();
        asynchronous(() -> {
            AsyncPlayerChatEvent legacy = legacy("500");
            dispatchRegistered(legacy, true);
            require(legacy.isCancelled(), "Legacy price is private before CMI sends anything");
            AsyncChatEvent bridged = paper("500");
            bridged.setCancelled(legacy.isCancelled());
            dispatchRegistered(bridged, true);
            require(bridged.isCancelled(), "Paper bridge retains cancellation");
            later(this::verifyBridge);
        });
    }

    private void verifyOrdering() {
        RegisteredListener[] legacy = AsyncPlayerChatEvent.getHandlerList().getRegisteredListeners();
        int capture = -1;
        int raw = -1;
        for (int index = 0; index < legacy.length; index++) {
            if (legacy[index].getListener() == input) {
                require(legacy[index].getPriority() == EventPriority.LOWEST, "Legacy capture is LOWEST");
                capture = index;
            }
            if (isRawConverter(legacy[index])) raw = index;
        }
        RegisteredListener[] modern = AsyncChatEvent.getHandlerList().getRegisteredListeners();
        int paperCapture = -1, paperFormat = -1;
        for (int index = 0; index < modern.length; index++) {
            RegisteredListener registration = modern[index];
            if (registration.getListener() == input) {
                require(registration.getPriority() == EventPriority.LOWEST, "Paper capture is LOWEST");
                paperCapture = index;
            }
            if (registration.getPlugin().getName().equals("CMI")
                    && registration.getListener().getClass().getName().equals(PAPER_CMI)) {
                require(registration.getPriority() == EventPriority.HIGHEST && registration.isIgnoringCancelled(),
                        "Modern CMI formatter has expected priority and cancellation contract");
                paperFormat = index;
            }
        }
        require(capture >= 0 && paperCapture >= 0, "Both ShopChest input handlers are registered");
        require(expectedMode.equals("legacy") ? raw > capture && paperFormat < 0 : raw < 0 && paperFormat > paperCapture,
                "Actual registered CMI formatter family and order match " + expectedMode);
    }

    private void verifyBridge() throws Exception {
        require(submissions.equals(List.of("500")), "Legacy and Paper bridge apply one price on the server thread");
        require(expectedMode.equals("legacy") ? rawConverterCalls.get() > 0 : rawConverterCalls.get() == 0,
                "CMI legacy raw converter participation matches active mode");
        require(publicDeliveries.get() == 0, "No observer receives private price input");
        prompt();
        asynchronous(() -> {
            AsyncChatEvent modern = paper("750");
            dispatchRegistered(modern, true);
            require(modern.isCancelled(), "Modern-only input remains private");
            later(this::verifyModern);
        });
    }

    private void verifyModern() {
        require(submissions.equals(List.of("500", "750")), "Modern-only price applies once on the server thread");
        require(publicDeliveries.get() == 0, "Modern-only input never reaches public observer");
        require(expectedMode.equals("modern") ? paperFormatterChecks.get() > 0 : paperFormatterChecks.get() == 0,
                "CMI modern formatter cancellation checks match active mode");
        asynchronous(() -> {
            AsyncPlayerChatEvent legacy = legacy("ordinary message");
            AsyncChatEvent modern = paper("ordinary message");
            // Ordinary synthetic chat checks only the input listener, never CMI user loading or public delivery.
            dispatchRegistered(legacy, false);
            dispatchRegistered(modern, false);
            require(!legacy.isCancelled() && !modern.isCancelled(), "No prompt leaves ordinary chat untouched");
            later(() -> {
                require(submissions.equals(List.of("500", "750")), "Ordinary chat cannot apply another value");
                cleanup();
                running = false;
                getLogger().info("CHAT_PRIVACY_SMOKE_PASS mode=" + expectedMode + " assertions=" + assertions.get()
                        + " real=registered-Paper-and-CMI-format-handlers synthetic=players-and-price-consumer");
            });
        });
    }

    private void prompt() throws Exception {
        begin.invoke(input, sender, "buy price", 32, (Consumer<String>) value -> {
            require(Bukkit.isPrimaryThread(), "Price consumer runs on server thread");
            submissions.add(value);
        }, (Runnable) () -> { throw new AssertionError("Price input unexpectedly cancelled"); });
    }

    private void dispatchRegistered(Event event, boolean includeFormatting) throws Exception {
        require(!Bukkit.isPrimaryThread(), "Chat handlers run on an asynchronous thread");
        for (RegisteredListener registration : event.getHandlers().getRegisteredListeners()) {
            boolean cmi = registration.getPlugin().getName().equals("CMI")
                    && Set.of(LEGACY_CMI, PAPER_CMI).contains(registration.getListener().getClass().getName());
            if (registration.getListener() != input
                    && !(includeFormatting && (cmi || registration.getListener() == observer))) continue;
            // Fail a regression before an uncancelled synthetic player can trigger CMI identity or network work.
            if (cmi) require(((Cancellable) event).isCancelled(), "Input is cancelled before actual CMI formatter");
            registration.callEvent(event);
            if (isRawConverter(registration)) rawConverterCalls.incrementAndGet();
            if (cmi && registration.getListener().getClass().getName().equals(PAPER_CMI)) paperFormatterChecks.incrementAndGet();
        }
    }

    private boolean isRawConverter(RegisteredListener registration) {
        return registration.getPlugin().getName().equals("CMI")
                && registration.getListener().getClass().getName().equals(LEGACY_CMI)
                && registration.getPriority() == EventPriority.HIGHEST && !registration.isIgnoringCancelled();
    }

    private AsyncPlayerChatEvent legacy(String text) {
        return new AsyncPlayerChatEvent(true, sender, text, new HashSet<>(Set.of(recipient)));
    }
    private AsyncChatEvent paper(String text) {
        Component message = Component.text(text);
        return new AsyncChatEvent(true, sender, new HashSet<>(Set.of(recipient)), ChatRenderer.defaultRenderer(),
                message, message, SignedMessage.system(text, message));
    }

    public final class PublicObserver implements Listener {
        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void legacy(AsyncPlayerChatEvent event) { publicDeliveries.incrementAndGet(); }
        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void paper(AsyncChatEvent event) { publicDeliveries.incrementAndGet(); }
    }

    private Player player(UUID id, boolean observes) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "getName" -> observes ? ".ChatObserver" : ".ChatProbe";
                    case "getServer" -> Bukkit.getServer();
                    case "getPlayer" -> proxy;
                    case "isOnline", "isValid" -> true;
                    case "closeInventory" -> null;
                    case "sendMessage" -> { if (observes) publicDeliveries.incrementAndGet(); yield null; }
                    case "hashCode" -> id.hashCode();
                    case "equals" -> proxy == args[0];
                    case "toString" -> "Synthetic private-chat player";
                    default -> throw new UnsupportedOperationException("Unexpected synthetic player access: " + method);
                });
    }

    private void asynchronous(Checked action) { Bukkit.getScheduler().runTaskAsynchronously(this, () -> guarded(action)); }
    private void later(Checked action) { Bukkit.getScheduler().runTaskLater(this, () -> guarded(action), 2L); }
    private void guarded(Checked action) {
        try { action.run(); }
        catch (Throwable failure) {
            Bukkit.getScheduler().runTask(this, () -> {
                cleanup();
                running = false;
                getLogger().log(java.util.logging.Level.SEVERE, "CHAT_PRIVACY_SMOKE_FAIL", failure);
            });
        }
    }
    private void cleanup() {
        if (input != null) {
            try { shutdown.invoke(input); } catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
            input = null;
        }
        HandlerList.unregisterAll(observer);
    }
    @Override public void onDisable() { cleanup(); }
    private void require(boolean condition, String message) {
        assertions.incrementAndGet();
        if (!condition) throw new AssertionError(message);
    }
    private interface Checked { void run() throws Exception; }
}
