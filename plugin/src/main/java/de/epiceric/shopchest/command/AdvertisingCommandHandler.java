package de.epiceric.shopchest.command;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.advertising.AdvertisementRequest;
import de.epiceric.shopchest.advertising.AdvertisementQueueFullException;
import de.epiceric.shopchest.advertising.AdvertisementTransition;
import de.epiceric.shopchest.advertising.AdvertisingCommand;
import de.epiceric.shopchest.advertising.AdvertisingCurrencyMatcher;
import de.epiceric.shopchest.advertising.AdvertisingCurrencyTemplateStore;
import de.epiceric.shopchest.advertising.AdvertisingFeature;
import de.epiceric.shopchest.advertising.AdvertisingPass;
import de.epiceric.shopchest.advertising.AdvertisingAccount;
import de.epiceric.shopchest.advertising.AdvertisingPassPurchase;
import de.epiceric.shopchest.advertising.AdvertisingPassTerms;
import de.epiceric.shopchest.advertising.AdvertisingPurchaseDeliveryRejectedException;
import de.epiceric.shopchest.advertising.AdvertisingPurchaseStatus;
import de.epiceric.shopchest.advertising.ExactStackRemovalPlanner;
import de.epiceric.shopchest.advertising.InsufficientCurrencyException;
import de.epiceric.shopchest.advertising.ItemStackEscrowCodec;
import de.epiceric.shopchest.advertising.ItemStackStackSemantics;
import de.epiceric.shopchest.advertising.PurchaseEscrowEvidence;
import de.epiceric.shopchest.advertising.PurchaseInventoryState;
import de.epiceric.shopchest.advertising.StackRemovalPlan;
import de.epiceric.shopchest.advertising.StaleStackSnapshotException;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.utils.Callback;
import de.epiceric.shopchest.utils.Permissions;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Player-friendly purchase, preview, queue, status, and cancellation commands. */
public final class AdvertisingCommandHandler {

    private static final long DRAFT_TTL_MILLIS = 60_000L;

    private final ShopChest plugin;
    private final Map<UUID, ConfirmationDraft> drafts = new ConcurrentHashMap<>();
    private final Set<UUID> pendingPreferences = ConcurrentHashMap.newKeySet();
    private final ExactStackRemovalPlanner<ItemStack> removalPlanner =
            new ExactStackRemovalPlanner<>(ItemStackStackSemantics.INSTANCE);
    private final AdvertisingCurrencyMatcher<ItemStack> currencyMatcher =
            AdvertisingCurrencyMatcher.itemStacks();
    private final ItemStackEscrowCodec escrowCodec = new ItemStackEscrowCodec();

    AdvertisingCommandHandler(ShopChest plugin) {
        this.plugin = plugin;
    }

    void invalidateDrafts() {
        drafts.clear();
    }

    /** A GUI preview uses the same short-lived, one-use draft as command confirmations. */
    public record MenuPreview(String title, List<String> details, String[] confirmation) {
        public MenuPreview {
            details = List.copyOf(details);
            confirmation = confirmation.clone();
        }
        @Override public String[] confirmation() { return confirmation.clone(); }
    }

    public void prepareMenuPass(Player player,
                                java.util.function.Consumer<MenuPreview> completion,
                                java.util.function.Consumer<String> failure) {
        if (!menuReady(player, failure)) return;
        final Optional<ItemStack> template = feature().currencyStore().template();
        if (template.isEmpty()) {
            failure.accept("Staff must capture the genuine AFK Shrine Token before passes can be purchased.");
            return;
        }
        feature().repository().findPass(player.getUniqueId(), new Callback<Optional<AdvertisingPass>>(plugin) {
            @Override public void onResult(Optional<AdvertisingPass> result) {
                if (!menuReady(player, failure)) return;
                if (result.isPresent() && result.orElseThrow().isActiveAt(Instant.now())) {
                    failure.accept("You already have an active Advertising Pass; passes do not stack.");
                    return;
                }
                final String nonce = UUID.randomUUID().toString();
                final Optional<ItemStack> currentTemplate = feature().currencyStore().template();
                if (currentTemplate.isEmpty()) {
                    failure.accept("The captured token template changed. Preview the purchase again.");
                    return;
                }
                final MenuPassQuote quote = new MenuPassQuote(Config.advertisingTokenCost,
                        feature().policy().terms(), currentTemplate.orElseThrow());
                drafts.put(player.getUniqueId(), new ConfirmationDraft(
                        DraftType.PASS, nonce, System.currentTimeMillis() + DRAFT_TTL_MILLIS, quote));
                completion.accept(new MenuPreview("Confirm Advertising Pass", List.of(
                        "Cost: " + quote.tokenCost() + " AFK Shrine Tokens",
                        "Exact matching tokens: " + countExactTokens(player.getInventory(), currentTemplate.orElseThrow()),
                        "Includes " + quote.terms().broadcastLimit() + " broadcasts",
                        "Lasts " + quote.terms().duration().toDays() + " days",
                        "Owner cooldown: " + quote.terms().ownerCooldown().toHours() + " hours",
                        "Unused broadcasts return as ad credits after expiry.",
                        "Purchases consume physical tokens.",
                        "Confirmation expires in 60 seconds."),
                        new String[]{"advertise", "pass", "confirm", nonce}));
            }
            @Override public void onError(Throwable throwable) {
                plugin.debug(throwable);
                failure.accept("Advertising could not load. Please try again.");
            }
        });
    }

    public void prepareMenuRequest(Player player,
                                   java.util.function.Consumer<MenuPreview> completion,
                                   java.util.function.Consumer<String> failure) {
        if (!menuReady(player, failure)) return;
        feature().repository().findPass(player.getUniqueId(), new Callback<Optional<AdvertisingPass>>(plugin) {
            @Override public void onResult(Optional<AdvertisingPass> result) {
                if (!menuReady(player, failure)) return;
                if (result.isEmpty() || !result.orElseThrow().isActiveAt(Instant.now())
                        || result.orElseThrow().openRequestId() != null
                        || result.orElseThrow().unreservedBroadcasts() <= 0) {
                    failure.accept("You need an active pass with an unused broadcast and no pending request.");
                    return;
                }
                feature().buildPresentation(player.getUniqueId(), presentation -> {
                    if (!menuReady(player, failure)) return;
                    if (presentation.isEmpty() || !presentation.orElseThrow().ready()) {
                        failure.accept("Select an eligible Featured Listing and stock its full bundle first.");
                        return;
                    }
                    final String nonce = UUID.randomUUID().toString();
                    drafts.put(player.getUniqueId(), new ConfirmationDraft(
                            DraftType.REQUEST, nonce, System.currentTimeMillis() + DRAFT_TTL_MILLIS));
                    final List<String> details = new ArrayList<>();
                    for (var listing : presentation.orElseThrow().listings()) {
                        var entry = listing.entry();
                        details.add(entry.bundleAmount() + "x "
                                + plugin.getLanguageManager().getItemNameManager().getItemName(entry.productTemplate()));
                        details.add("Price: " + plugin.getEconomy().format(entry.customerBuyPrice()));
                    }
                    details.add("Reserves one pass broadcast.");
                    details.add("Requires " + Config.advertisingMinimumOnlinePlayers + " online players to run.");
                    details.add("At least 50% of online players must be non-AFK.");
                    details.add("Waits for you unless offline advertising is enabled.");
                    details.add("Confirmation expires in 60 seconds.");
                    completion.accept(new MenuPreview("Queue advertisement", details,
                            new String[]{"advertise", "confirm", nonce}));
                }, throwable -> {
                    plugin.debug(throwable);
                    failure.accept("The advertisement preview could not load.");
                });
            }
            @Override public void onError(Throwable throwable) {
                plugin.debug(throwable);
                failure.accept("Advertising could not load. Please try again.");
            }
        });
    }

    public void prepareMenuCredits(Player player,
                                   java.util.function.Consumer<MenuPreview> completion,
                                   java.util.function.Consumer<String> failure) {
        if (!menuReady(player, failure)) return;
        feature().repository().findAccount(player.getUniqueId(), new Callback<AdvertisingAccount>(plugin) {
            @Override public void onResult(AdvertisingAccount account) {
                if (!menuReady(player, failure)) return;
                if (account.credits() == 0) {
                    failure.accept("No saved ad credits yet. Unused broadcasts return after your pass expires.");
                    return;
                }
                feature().repository().findPass(player.getUniqueId(), new Callback<Optional<AdvertisingPass>>(plugin) {
                    @Override public void onResult(Optional<AdvertisingPass> pass) {
                        if (!menuReady(player, failure)) return;
                        if (pass.isPresent() && pass.orElseThrow().isActiveAt(Instant.now())) {
                            failure.accept("Use your current week first. Saved credits remain available after it expires.");
                            return;
                        }
                        final CreditQuote quote = new CreditQuote(account.credits(), feature().policy().terms());
                        final String nonce = UUID.randomUUID().toString();
                        drafts.put(player.getUniqueId(), new ConfirmationDraft(DraftType.CREDITS, nonce,
                                System.currentTimeMillis() + DRAFT_TTL_MILLIS, null, quote));
                        completion.accept(new MenuPreview("Start a week with ad credits", List.of(
                                "Saved credits: " + quote.balance(),
                                "Use " + quote.broadcasts() + " credits for " + quote.broadcasts() + " broadcasts",
                                "Remain saved: " + (quote.balance() - quote.broadcasts()),
                                "New window: " + quote.terms().duration().toDays() + " days from confirmation",
                                "Your previous owner cooldown still applies.",
                                "No tokens are charged. Unused credits return again.",
                                "Confirmation expires in 60 seconds."),
                                new String[]{"advertise", "credits", "confirm", nonce}));
                    }
                    @Override public void onError(Throwable throwable) {
                        plugin.debug(throwable);
                        failure.accept("Your current pass could not be read. Please try again.");
                    }
                });
            }
            @Override public void onError(Throwable throwable) {
                plugin.debug(throwable);
                failure.accept("Your saved ad credits could not be read. Please try again.");
            }
        });
    }

    private boolean menuReady(Player player, java.util.function.Consumer<String> failure) {
        if (!player.isOnline() || !player.hasPermission(Permissions.ADVERTISE)) {
            failure.accept("You cannot advertise a storefront right now.");
            return false;
        }
        if (!Config.advertisingEnabled || !feature().isReady()) {
            failure.accept("Advertising is disabled or still starting.");
            return false;
        }
        return true;
    }

    boolean handlePlayer(CommandSender sender, String[] arguments) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can advertise a storefront.", NamedTextColor.RED));
            return true;
        }
        if (!player.hasPermission(Permissions.ADVERTISE)) {
            player.sendMessage(Component.text(
                    "You do not have permission to advertise a storefront.",
                    NamedTextColor.RED));
            return true;
        }
        if (!Config.advertisingEnabled) {
            player.sendMessage(Component.text(
                    "Storefront advertising is currently disabled.",
                    NamedTextColor.YELLOW));
            return true;
        }
        final AdvertisingCommand command;
        try {
            command = AdvertisingCommand.parse(arguments);
        } catch (IllegalArgumentException exception) {
            player.sendMessage(Component.text(
                    commandMessage(exception), NamedTextColor.YELLOW));
            return true;
        }
        if (command instanceof AdvertisingCommand.Dashboard) {
            dashboard(player);
        } else if (command instanceof AdvertisingCommand.PassPreview) {
            previewPass(player);
        } else if (command instanceof AdvertisingCommand.ConfirmPass confirm) {
            confirmPass(player, confirm.nonce());
        } else if (command instanceof AdvertisingCommand.ConfirmRequest confirm) {
            confirmRequest(player, confirm.nonce());
        } else if (command instanceof AdvertisingCommand.Status) {
            status(player);
        } else if (command instanceof AdvertisingCommand.Cancel) {
            cancel(player);
        } else if (command instanceof AdvertisingCommand.AllowOffline offline) {
            saveMenuAllowOffline(player, offline.enabled(), () -> { });
        } else if (command instanceof AdvertisingCommand.CreditsPreview) {
            previewCredits(player);
        } else if (command instanceof AdvertisingCommand.ConfirmCredits confirm) {
            confirmCredits(player, confirm.nonce());
        }
        return true;
    }

    private void previewCredits(Player player) {
        prepareMenuCredits(player, preview -> {
            player.sendMessage(Component.text(preview.title(), NamedTextColor.GOLD, TextDecoration.BOLD));
            preview.details().forEach(detail -> player.sendMessage(Component.text(detail, NamedTextColor.GRAY)));
            player.sendMessage(Component.text("[Start this advertising week]", NamedTextColor.AQUA)
                    .clickEvent(ClickEvent.runCommand("/" + Config.mainCommandName + " "
                            + String.join(" ", preview.confirmation()))));
        }, message -> player.sendMessage(Component.text(message, NamedTextColor.YELLOW)));
    }

    private void confirmCredits(Player player, String nonce) {
        final ConfirmationDraft draft = drafts.remove(player.getUniqueId());
        if (draft == null || draft.type() != DraftType.CREDITS || !draft.nonce().equals(nonce)
                || draft.expired() || draft.creditQuote() == null) {
            player.sendMessage(Component.text("That credit confirmation expired or was already used. Preview it again.", NamedTextColor.YELLOW));
            return;
        }
        final CreditQuote quote = draft.creditQuote();
        if (!menuReady(player, message -> player.sendMessage(Component.text(message, NamedTextColor.YELLOW)))) return;
        if (!quote.terms().equals(feature().policy().terms())) {
            player.sendMessage(Component.text("The advertising terms changed. Preview your credits again; none were spent.", NamedTextColor.YELLOW));
            return;
        }
        if (!feature().tryLockPurchase(player.getUniqueId())) {
            player.sendMessage(Component.text("Another advertising transaction is still in progress.", NamedTextColor.YELLOW));
            return;
        }
        feature().repository().redeemCredits(player.getUniqueId(), UUID.fromString(nonce), quote.balance(),
                Instant.now(), quote.terms(), new Callback<AdvertisingPass>(plugin) {
                    @Override public void onResult(AdvertisingPass pass) {
                        feature().unlockPurchase(player.getUniqueId());
                        if (!player.isOnline()) return;
                        player.sendMessage(Component.text("Started a new advertising week with "
                                + pass.broadcastLimit() + " saved ad credits. No tokens were charged.", NamedTextColor.GREEN));
                        renderPassStatus(player, pass);
                        player.sendMessage(Component.text("Review your storefront, then use /" + Config.mainCommandName
                                + " advertise to queue an advertisement.", NamedTextColor.GRAY));
                    }
                    @Override public void onError(Throwable throwable) {
                        feature().unlockPurchase(player.getUniqueId());
                        plugin.debug(throwable);
                        player.sendMessage(Component.text("Credits could not be activated. Your pass or credit balance may have changed; check status and preview again.", NamedTextColor.YELLOW));
                    }
                });
    }

    /** Persist an explicit owner choice; rapid command and GUI writes share one guard. */
    public void saveMenuAllowOffline(Player player, boolean enabled, Runnable completion) {
        if (!menuReady(player, message -> player.sendMessage(Component.text(message, NamedTextColor.YELLOW)))) {
            completion.run();
            return;
        }
        if (!pendingPreferences.add(player.getUniqueId())) {
            player.sendMessage(Component.text("Your advertising preference is still being saved.", NamedTextColor.YELLOW));
            completion.run();
            return;
        }
        feature().repository().setAllowOffline(player.getUniqueId(), enabled, new Callback<Void>(plugin) {
            @Override public void onResult(Void ignored) {
                pendingPreferences.remove(player.getUniqueId());
                if (player.isOnline()) player.sendMessage(Component.text(enabled
                        ? "Your advertisements may run while you are offline."
                        : "Your advertisements will wait until you are online.", NamedTextColor.GREEN));
                completion.run();
            }
            @Override public void onError(Throwable throwable) {
                pendingPreferences.remove(player.getUniqueId());
                commandError(player, throwable);
                completion.run();
            }
        });
    }

    boolean handleAdmin(CommandSender sender, String[] arguments) {
        if (!sender.hasPermission(Permissions.ADMIN_ADVERTISE)) {
            sender.sendMessage(Component.text(
                    "You do not have permission to manage advertising.",
                    NamedTextColor.RED));
            return true;
        }
        final AdvertisingCommand command;
        try {
            command = AdvertisingCommand.parse(arguments);
        } catch (IllegalArgumentException exception) {
            sender.sendMessage(Component.text(
                    commandMessage(exception), NamedTextColor.YELLOW));
            return true;
        }
        if (command instanceof AdvertisingCommand.AdminCurrencyStatus) {
            final Optional<ItemStack> template = feature().currencyStore().template();
            if (template.isEmpty()) {
                sender.sendMessage(Component.text(
                        "No AFK Shrine Token template is captured. Purchases fail closed.",
                        NamedTextColor.YELLOW));
            } else {
                sender.sendMessage(Component.text(
                        "Advertising currency is captured as a complete "
                                + template.orElseThrow().getType().getKey().asString()
                                + " ItemStack template (amount normalized to 1).",
                        NamedTextColor.GREEN));
            }
        } else if (command instanceof AdvertisingCommand.AdminCurrencyCapture) {
            if (!(sender instanceof Player administrator)) {
                sender.sendMessage(Component.text(
                        "A player must hold the genuine token to capture it.",
                        NamedTextColor.RED));
                return true;
            }
            final ItemStack held = administrator.getInventory().getItemInMainHand().clone();
            feature().currencyStore().captureAsync(
                    held,
                    administrator.getUniqueId(),
                    () -> administrator.sendMessage(Component.text(
                            "Captured the complete AFK Shrine Token ItemStack."
                                    + " Advertising purchases are now enabled.",
                            NamedTextColor.GREEN)),
                    throwable -> {
                        plugin.debug(throwable);
                        administrator.sendMessage(Component.text(
                                throwable.getMessage() == null
                                        ? "The token template could not be saved."
                                        : throwable.getMessage(),
                                NamedTextColor.RED));
                    });
        } else if (command instanceof AdvertisingCommand.AdminCurrencyClear) {
            feature().currencyStore().clearAsync(
                    () -> sender.sendMessage(Component.text(
                            "Advertising currency cleared. New pass purchases now fail closed.",
                            NamedTextColor.GREEN)),
                    throwable -> commandError(sender, throwable));
        }
        return true;
    }

    private void dashboard(Player player) {
        if (!feature().isReady()) {
            player.sendMessage(Component.text(
                    "Advertising is still starting. Please try again in a moment.",
                    NamedTextColor.YELLOW));
            return;
        }
        loadAccount(player, account -> dashboard(player, account));
    }

    private void dashboard(Player player, AdvertisingAccount account) {
        feature().repository().findPass(player.getUniqueId(),
                new Callback<Optional<AdvertisingPass>>(plugin) {
                    @Override
                    public void onResult(Optional<AdvertisingPass> result) {
                        if (!player.isOnline() || !player.hasPermission(Permissions.ADVERTISE)) return;
                        player.sendMessage(Component.empty());
                        player.sendMessage(Component.text(
                                "Storefront Advertising", NamedTextColor.GOLD,
                                TextDecoration.BOLD));
                        renderAccountStatus(player, account);
                        if (result.isEmpty() || !result.orElseThrow().isActiveAt(Instant.now())) {
                            player.sendMessage(Component.text(
                                    "Advertising Pass: none active", NamedTextColor.GRAY));
                            player.sendMessage(Component.text(
                                    "A pass costs " + Config.advertisingTokenCost
                                            + " captured AFK Shrine Tokens and lasts "
                                            + Config.advertisingPassDays + " days.",
                                    NamedTextColor.WHITE));
                            player.sendMessage(Component.text("[Preview pass purchase]", NamedTextColor.AQUA)
                                    .clickEvent(ClickEvent.runCommand(
                                            "/" + Config.mainCommandName + " advertise pass")));
                            player.sendMessage(Component.empty());
                            return;
                        }
                        final AdvertisingPass pass = result.orElseThrow();
                        renderPassStatus(player, pass);
                        if (pass.openRequestId() == null && pass.unreservedBroadcasts() > 0) {
                            previewRequest(player, pass);
                        } else {
                            status(player);
                        }
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        commandError(player, throwable);
                    }
                });
    }

    private void previewPass(Player player) {
        prepareMenuPass(player, preview -> {
            player.sendMessage(Component.text(preview.title(), NamedTextColor.GOLD, TextDecoration.BOLD));
            preview.details().forEach(detail -> player.sendMessage(Component.text(detail, NamedTextColor.GRAY)));
            player.sendMessage(Component.text("[Confirm purchase]", NamedTextColor.AQUA)
                    .clickEvent(ClickEvent.runCommand("/" + Config.mainCommandName + " "
                            + String.join(" ", preview.confirmation()))));
        }, message -> player.sendMessage(Component.text(message, NamedTextColor.YELLOW)));
    }

    private void confirmPass(Player player, String nonce) {
        final ConfirmationDraft draft = drafts.remove(player.getUniqueId());
        if (draft == null || draft.type() != DraftType.PASS
                || !draft.nonce().equals(nonce) || draft.expired()) {
            player.sendMessage(Component.text(
                    "That purchase confirmation expired or was already used. Preview it again.",
                    NamedTextColor.RED));
            return;
        }
        if (!feature().tryLockPurchase(player.getUniqueId())) {
            player.sendMessage(Component.text(
                    "A purchase is already being processed for you.", NamedTextColor.YELLOW));
            return;
        }
        feature().repository().findPass(player.getUniqueId(),
                new Callback<Optional<AdvertisingPass>>(plugin) {
                    @Override
                    public void onResult(Optional<AdvertisingPass> currentPass) {
                        if (!player.isOnline() || !player.hasPermission(Permissions.ADVERTISE)
                                || !Config.advertisingEnabled || !feature().isReady()) {
                            feature().unlockPurchase(player.getUniqueId());
                            return;
                        }
                        if (draft.quote() != null && !draft.quote().matches(Config.advertisingTokenCost,
                                feature().policy().terms(), feature().currencyStore().template().orElse(null))) {
                            feature().unlockPurchase(player.getUniqueId());
                            player.sendMessage(Component.text("The pass price, terms or currency changed. Preview it again; nothing was charged.", NamedTextColor.YELLOW));
                            return;
                        }
                        if (currentPass.isPresent()
                                && currentPass.orElseThrow().isActiveAt(Instant.now())) {
                            feature().unlockPurchase(player.getUniqueId());
                            player.sendMessage(Component.text(
                                    "You already have an active Advertising Pass.",
                                    NamedTextColor.YELLOW));
                            return;
                        }
                        final Optional<AdvertisingCurrencyTemplateStore.AuthoritySnapshot>
                                currentAuthority = feature().currencyStore().snapshot();
                        if (currentAuthority.isEmpty()) {
                            feature().unlockPurchase(player.getUniqueId());
                            player.sendMessage(Component.text(
                                    "The captured token template is unavailable; nothing was charged.",
                                    NamedTextColor.RED));
                            return;
                        }
                        final PlayerInventory inventory = player.getInventory();
                        final List<ItemStack> current = storageSnapshot(inventory);
                        final StackRemovalPlan<ItemStack> plan;
                        final PurchaseEscrowEvidence<ItemStack> evidence;
                        final String escrowPayload;
                        try {
                            plan = removalPlanner.plan(
                                    current,
                                    currentAuthority.orElseThrow().template(),
                                    Config.advertisingTokenCost);
                            evidence = PurchaseEscrowEvidence.fromPlan(
                                    plan, ItemStackStackSemantics.INSTANCE);
                            escrowPayload = escrowCodec.encode(evidence);
                        } catch (InsufficientCurrencyException exception) {
                            feature().unlockPurchase(player.getUniqueId());
                            player.sendMessage(Component.text(
                                    "You need " + Config.advertisingTokenCost
                                            + " exact AFK Shrine Tokens; matching lookalikes do not count.",
                                    NamedTextColor.RED));
                            return;
                        } catch (RuntimeException exception) {
                            feature().unlockPurchase(player.getUniqueId());
                            commandError(player, exception);
                            return;
                        }

                        final Instant now = Instant.now();
                        final AdvertisingPass pass = feature().policy().issuePass(
                                UUID.randomUUID(), player.getUniqueId(), now);
                        final AdvertisingPassPurchase purchase =
                                AdvertisingPassPurchase.prepared(
                                        nonce, pass, escrowPayload, now);
                        feature().repository().preparePurchase(
                                purchase,
                                new Callback<AdvertisingPassPurchase>(plugin) {
                                    @Override
                                    public void onResult(AdvertisingPassPurchase prepared) {
                                        continuePreparedPurchase(
                                                player,
                                                prepared,
                                                currentAuthority.orElseThrow());
                                    }

                                    @Override
                                    public void onError(Throwable throwable) {
                                        feature().unlockPurchase(player.getUniqueId());
                                        commandError(player, throwable);
                                    }
                                });
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        feature().unlockPurchase(player.getUniqueId());
                        commandError(player, throwable);
                    }
                });
    }

    private void previewRequest(Player player, AdvertisingPass pass) {
        feature().buildPresentation(player.getUniqueId(), presentation -> {
            if (!menuReady(player, message -> player.sendMessage(Component.text(message, NamedTextColor.YELLOW)))) return;
            if (presentation.isEmpty()) {
                player.sendMessage(Component.text(
                        "Choose at least one eligible Featured Listing first:",
                        NamedTextColor.YELLOW));
                player.sendMessage(StorefrontCommandComponents.featuredPickerPrompt(
                        Config.mainCommandName));
                return;
            }
            final AdvertisingFeature.AdvertisementPresentation preview =
                    presentation.orElseThrow();
            if (!preview.ready()) {
                player.sendMessage(Component.text(
                        "Your primary Featured Listing needs one full bundle in stock"
                                + " before this advertisement can be queued.",
                        NamedTextColor.YELLOW));
                return;
            }
            final String nonce = UUID.randomUUID().toString();
            drafts.put(player.getUniqueId(), new ConfirmationDraft(
                    DraftType.REQUEST,
                    nonce,
                    System.currentTimeMillis() + DRAFT_TTL_MILLIS));
            player.sendMessage(Component.text("Advertisement preview", NamedTextColor.GOLD)
                    .decorate(TextDecoration.BOLD));
            for (var listing : preview.listings()) {
                final var entry = listing.entry();
                player.sendMessage(Component.text(
                        "• " + entry.bundleAmount() + "x "
                                + plugin.getLanguageManager().getItemNameManager()
                                        .getItemName(entry.productTemplate())
                                + " for " + plugin.getEconomy().format(
                                        entry.customerBuyPrice()),
                        NamedTextColor.WHITE));
            }
            player.sendMessage(Component.text(
                    "If the global channel is busy, this request joins the queue.",
                    NamedTextColor.GRAY));
            player.sendMessage(Component.text(
                    "Advertisements run only when at least "
                            + Config.advertisingMinimumOnlinePlayers + " players are online and at least half are non-AFK.",
                    NamedTextColor.GRAY));
            player.sendMessage(Component.text("Your ads wait for you unless you enable advertising while offline.", NamedTextColor.GRAY));
            player.sendMessage(Component.text("[Queue this advertisement]", NamedTextColor.AQUA)
                    .decorate(TextDecoration.UNDERLINED)
                    .clickEvent(ClickEvent.runCommand(
                            "/" + Config.mainCommandName + " advertise confirm " + nonce)));
        }, throwable -> commandError(player, throwable));
    }

    private void confirmRequest(Player player, String nonce) {
        final ConfirmationDraft draft = drafts.remove(player.getUniqueId());
        if (draft == null || draft.type() != DraftType.REQUEST
                || !draft.nonce().equals(nonce) || draft.expired()) {
            player.sendMessage(Component.text(
                    "That advertisement confirmation expired or was already used. Preview it again.",
                    NamedTextColor.RED));
            return;
        }
        feature().repository().findPass(player.getUniqueId(),
                new Callback<Optional<AdvertisingPass>>(plugin) {
                    @Override
                    public void onResult(Optional<AdvertisingPass> result) {
                        if (!menuReady(player, message -> player.sendMessage(Component.text(message, NamedTextColor.YELLOW)))) return;
                        if (result.isEmpty()) {
                            player.sendMessage(Component.text(
                                    "You do not have an Advertising Pass.", NamedTextColor.RED));
                            return;
                        }
                        revalidateAndQueueRequest(player, result.orElseThrow());
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        commandError(player, throwable);
                    }
                });
    }

    private void revalidateAndQueueRequest(Player player, AdvertisingPass pass) {
        feature().buildPresentation(player.getUniqueId(), presentation -> {
            if (!menuReady(player, message -> player.sendMessage(Component.text(message, NamedTextColor.YELLOW)))) return;
            if (presentation.isEmpty() || !presentation.orElseThrow().ready()) {
                player.sendMessage(Component.text(
                        "Your storefront, Featured Listings, or primary stock changed."
                                + " Preview the advertisement again.",
                        NamedTextColor.YELLOW));
                return;
            }
            final AdvertisementTransition submitted;
            try {
                submitted = feature().policy().submit(
                        pass, UUID.randomUUID(), Instant.now());
            } catch (RuntimeException exception) {
                player.sendMessage(Component.text(
                        exception.getMessage(), NamedTextColor.YELLOW));
                return;
            }
            feature().repository().saveTransition(submitted, new Callback<Void>(plugin) {
                @Override
                public void onResult(Void ignored) {
                    final AdvertisementRequest request = submitted.request();
                    player.sendMessage(Component.text(
                            "Advertisement queued! It becomes eligible "
                                    + relativeTime(request.eligibleAt()) + ".",
                            NamedTextColor.GREEN));
                    player.sendMessage(Component.text(
                            "Use /" + Config.mainCommandName
                                    + " advertise status or cancel.",
                            NamedTextColor.GRAY));
                    renderAudienceStatus(player);
                }

                @Override
                public void onError(Throwable throwable) {
                    if (throwable instanceof AdvertisementQueueFullException) {
                        player.sendMessage(Component.text(
                                "The advertisement queue is full. Try again after another ad runs.",
                                NamedTextColor.YELLOW));
                    } else {
                        commandError(player, throwable);
                    }
                }
            });
        }, throwable -> commandError(player, throwable));
    }

    private void status(Player player) {
        loadAccount(player, account -> status(player, account));
    }

    private void status(Player player, AdvertisingAccount account) {
        feature().repository().findPass(player.getUniqueId(),
                new Callback<Optional<AdvertisingPass>>(plugin) {
                    @Override
                    public void onResult(Optional<AdvertisingPass> result) {
                        if (!player.isOnline() || !player.hasPermission(Permissions.ADVERTISE)) return;
                        renderAccountStatus(player, account);
                        renderAudienceStatus(player);
                        if (result.isEmpty()) {
                            player.sendMessage(Component.text(
                                    "You do not have an Advertising Pass.", NamedTextColor.GRAY));
                            return;
                        }
                        final AdvertisingPass pass = result.orElseThrow();
                        player.sendMessage(Component.empty());
                        renderPassStatus(player, pass);
                        feature().repository().findOpenRequest(
                                player.getUniqueId(),
                                new Callback<Optional<AdvertisementRequest>>(plugin) {
                                    @Override
                                    public void onResult(Optional<AdvertisementRequest> request) {
                                        if (request.isEmpty()) {
                                            player.sendMessage(Component.text(
                                                    "Queue: no open advertisement",
                                                    NamedTextColor.GRAY));
                                        } else {
                                            player.sendMessage(Component.text(
                                                    "Queue: waiting; eligible "
                                                            + relativeTime(request.orElseThrow().eligibleAt()),
                                                    NamedTextColor.AQUA));
                                            renderAudienceStatus(player);
                                        }
                                        player.sendMessage(Component.empty());
                                    }

                                    @Override
                                    public void onError(Throwable throwable) {
                                        commandError(player, throwable);
                                    }
                                });
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        commandError(player, throwable);
                    }
                });
    }

    private void cancel(Player player) {
        feature().repository().findPass(player.getUniqueId(),
                new Callback<Optional<AdvertisingPass>>(plugin) {
                    @Override
                    public void onResult(Optional<AdvertisingPass> passResult) {
                        if (!menuReady(player, message -> player.sendMessage(Component.text(message, NamedTextColor.YELLOW)))) return;
                        if (passResult.isEmpty()) {
                            player.sendMessage(Component.text("Nothing is queued.", NamedTextColor.GRAY));
                            return;
                        }
                        feature().repository().findOpenRequest(
                                player.getUniqueId(),
                                new Callback<Optional<AdvertisementRequest>>(plugin) {
                                    @Override
                                    public void onResult(Optional<AdvertisementRequest> requestResult) {
                                        if (!menuReady(player, message -> player.sendMessage(Component.text(message, NamedTextColor.YELLOW)))) return;
                                        if (requestResult.isEmpty()) {
                                            player.sendMessage(Component.text("Nothing is queued.", NamedTextColor.GRAY));
                                            return;
                                        }
                                        final AdvertisementTransition cancelled;
                                        try {
                                            cancelled = feature().policy().cancel(
                                                    passResult.orElseThrow(),
                                                    requestResult.orElseThrow(),
                                                    Instant.now());
                                        } catch (RuntimeException exception) {
                                            commandError(player, exception);
                                            return;
                                        }
                                        feature().repository().saveTransition(
                                                cancelled,
                                                new Callback<Void>(plugin) {
                                                    @Override
                                                    public void onResult(Void ignored) {
                                                        player.sendMessage(Component.text(
                                                                "Advertisement cancelled; its reserved"
                                                                        + " broadcast was returned to your pass.",
                                                                NamedTextColor.GREEN));
                                                    }

                                                    @Override
                                                    public void onError(Throwable throwable) {
                                                        commandError(player, throwable);
                                                    }
                                                });
                                    }

                                    @Override
                                    public void onError(Throwable throwable) {
                                        commandError(player, throwable);
                                    }
                                });
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        commandError(player, throwable);
                    }
                });
    }

    private void renderPassStatus(Player player, AdvertisingPass pass) {
        if (!pass.isActiveAt(Instant.now())) {
            player.sendMessage(Component.text("Advertising Pass: expired. Its unused broadcasts are saved as ad credits.", NamedTextColor.YELLOW));
            return;
        }
        player.sendMessage(Component.text(
                "Advertising Pass: " + pass.unreservedBroadcasts()
                        + " unreserved broadcast"
                        + (pass.unreservedBroadcasts() == 1 ? "" : "s")
                        + " left • expires " + relativeTime(pass.expiresAt()),
                pass.isActiveAt(Instant.now()) ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        if (pass.lastBroadcastAt() != null) {
            player.sendMessage(Component.text(
                    "Owner cooldown ends "
                            + relativeTime(pass.lastBroadcastAt().plus(pass.ownerCooldown())) + ".",
                    NamedTextColor.GRAY));
        }
    }

    private void renderAudienceStatus(Player player) {
        final var audience = feature().audienceSnapshot();
        final int minimum = Config.advertisingMinimumOnlinePlayers;
        player.sendMessage(Component.text(
                "Audience: " + audience.onlinePlayers() + "/" + minimum + " online; "
                        + audience.activePlayers() + " non-AFK (need " + ((audience.onlinePlayers() + 1) / 2)
                        + ", at least 50%).",
                feature().canBroadcastAudience(audience) ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        if (!audience.known()) player.sendMessage(Component.text(audience.detail(), NamedTextColor.YELLOW));
    }

    private void loadAccount(Player player, java.util.function.Consumer<AdvertisingAccount> completion) {
        feature().repository().findAccount(player.getUniqueId(), new Callback<AdvertisingAccount>(plugin) {
            @Override public void onResult(AdvertisingAccount account) {
                if (player.isOnline() && player.hasPermission(Permissions.ADVERTISE)) completion.accept(account);
            }
            @Override public void onError(Throwable throwable) { commandError(player, throwable); }
        });
    }

    private void renderAccountStatus(Player player, AdvertisingAccount account) {
        player.sendMessage(Component.text("Saved ad credits: " + account.credits()
                + ". Unused weekly broadcasts return here; saved credits do not expire.", NamedTextColor.GRAY));
        if (account.credits() > 0) player.sendMessage(Component.text("[Preview a week with saved credits]", NamedTextColor.AQUA)
                .clickEvent(ClickEvent.runCommand("/" + Config.mainCommandName + " advertise credits")));
        player.sendMessage(Component.text(account.allowOffline()
                ? "Owner presence: your ads may run while you are offline."
                : "Owner presence: your ads wait until you are online (default).", NamedTextColor.GRAY));
        player.sendMessage(Component.text(account.allowOffline() ? "[Require me online]" : "[Allow ads while offline]", NamedTextColor.AQUA)
                .clickEvent(ClickEvent.runCommand("/" + Config.mainCommandName + " advertise offline "
                        + (account.allowOffline() ? "off" : "on"))));
    }

    private int countExactTokens(PlayerInventory inventory, ItemStack template) {
        int count = 0;
        for (ItemStack candidate : inventory.getStorageContents()) {
            if (candidate != null && currencyMatcher.matches(candidate, template)) {
                count += candidate.getAmount();
            }
        }
        return count;
    }

    private void continuePreparedPurchase(
            Player player,
            AdvertisingPassPurchase purchase,
            AdvertisingCurrencyTemplateStore.AuthoritySnapshot expectedAuthority
    ) {
        if (purchase.status() == AdvertisingPurchaseStatus.DELIVERED) {
            feature().unlockPurchase(player.getUniqueId());
            purchaseSucceeded(player, purchase.pass());
            return;
        }
        if (purchase.status() != AdvertisingPurchaseStatus.PREPARED) {
            feature().unlockPurchase(player.getUniqueId());
            feature().recoverPurchase(player, purchase.nonce());
            return;
        }
        if (!player.isOnline()) {
            feature().unlockPurchase(player.getUniqueId());
            return;
        }

        final PurchaseEscrowEvidence<ItemStack> evidence;
        final List<ItemStack> current = storageSnapshot(player.getInventory());
        final List<ItemStack> charged;
        try {
            evidence = escrowCodec.decode(purchase.escrowPayload());
            final PurchaseInventoryState state = evidence.classify(current);
            if (state == PurchaseInventoryState.DIVERGED) {
                markUncertainChargeForRecovery(
                        player,
                        purchase.nonce(),
                        new StaleStackSnapshotException(
                                "Affected inventory slots diverged before delivery"));
                return;
            }
            if (!player.hasPermission(Permissions.ADVERTISE)
                    || !Config.advertisingEnabled || !feature().isReady()) {
                stopPreparedPurchase(player, purchase, state,
                        "Advertising is no longer available for this purchase.");
                return;
            }
            if (!feature().currencyStore().isCurrent(expectedAuthority)) {
                stopPreparedPurchase(player, purchase, state,
                        "Staff changed the advertising token authority.");
                return;
            }
            charged = state == PurchaseInventoryState.BEFORE
                    ? evidence.applyCharge(current)
                    : current;
        } catch (RuntimeException exception) {
            plugin.debug(exception);
            markUncertainChargeForRecovery(player, purchase.nonce(), exception);
            return;
        }
        if (evidence.classify(current) == PurchaseInventoryState.BEFORE) {
            try {
                applyStorage(player.getInventory(), charged);
            } catch (RuntimeException exception) {
                markUncertainChargeForRecovery(player, purchase.nonce(), exception);
                return;
            }
        }

        feature().repository().deliverPreparedPurchase(
                purchase.nonce(),
                new Callback<AdvertisingPass>(plugin) {
                    @Override
                    public void onResult(AdvertisingPass delivered) {
                        feature().unlockPurchase(player.getUniqueId());
                        purchaseSucceeded(player, delivered);
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        handlePurchaseDeliveryFailure(player, purchase.nonce(), throwable);
                    }
                });
    }

    private void stopPreparedPurchase(
            Player player,
            AdvertisingPassPurchase purchase,
            PurchaseInventoryState inventoryState,
            String reason
    ) {
        if (inventoryState == PurchaseInventoryState.BEFORE) {
            feature().repository().markNotCharged(
                    purchase.nonce(),
                    new Callback<Void>(plugin) {
                        @Override
                        public void onResult(Void ignored) {
                            feature().unlockPurchase(player.getUniqueId());
                            player.sendMessage(Component.text(
                                    reason + " Nothing was charged. Preview the purchase again.",
                                    NamedTextColor.YELLOW));
                        }

                        @Override
                        public void onError(Throwable throwable) {
                            feature().unlockPurchase(player.getUniqueId());
                            commandError(player, throwable);
                        }
                    });
            return;
        }
        feature().repository().markRefundPending(
                purchase.nonce(),
                reason,
                new Callback<Void>(plugin) {
                    @Override
                    public void onResult(Void ignored) {
                        feature().unlockPurchase(player.getUniqueId());
                        feature().recoverPurchase(player, purchase.nonce());
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        feature().unlockPurchase(player.getUniqueId());
                        commandError(player, throwable);
                    }
                });
    }

    private void handlePurchaseDeliveryFailure(
            Player player,
            String nonce,
            Throwable throwable
    ) {
        if (throwable instanceof AdvertisingPurchaseDeliveryRejectedException) {
            feature().repository().markRefundPending(
                    nonce,
                    throwable.getMessage(),
                    new Callback<Void>(plugin) {
                        @Override
                        public void onResult(Void ignored) {
                            feature().unlockPurchase(player.getUniqueId());
                            feature().recoverPurchase(player, nonce);
                        }

                        @Override
                        public void onError(Throwable persistenceFailure) {
                            feature().unlockPurchase(player.getUniqueId());
                            plugin.debug(persistenceFailure);
                            player.sendMessage(Component.text(
                                    "Your exact token escrow is pending recovery; do not retry yet.",
                                    NamedTextColor.RED));
                        }
                    });
            return;
        }
        plugin.debug(throwable);
        feature().unlockPurchase(player.getUniqueId());
        player.sendMessage(Component.text(
                "Pass delivery was interrupted. ShopChest will verify the durable escrow now.",
                NamedTextColor.YELLOW));
        feature().recoverPurchase(player, nonce);
    }

    private void markUncertainChargeForRecovery(
            Player player,
            String nonce,
            Throwable throwable
    ) {
        feature().repository().markRefundPending(
                nonce,
                "Inventory charge did not complete cleanly: " + throwable.getMessage(),
                new Callback<Void>(plugin) {
                    @Override
                    public void onResult(Void ignored) {
                        feature().unlockPurchase(player.getUniqueId());
                        feature().recoverPurchase(player, nonce);
                    }

                    @Override
                    public void onError(Throwable persistenceFailure) {
                        feature().unlockPurchase(player.getUniqueId());
                        plugin.debug(persistenceFailure);
                        player.sendMessage(Component.text(
                                "Your exact token escrow is pending recovery; do not retry yet.",
                                NamedTextColor.RED));
                    }
                });
    }

    private void purchaseSucceeded(Player player, AdvertisingPass delivered) {
        if (!player.isOnline()) {
            return;
        }
        player.sendMessage(Component.text(
                "Advertising Pass activated! You have "
                        + delivered.unreservedBroadcasts()
                        + " broadcasts available.",
                NamedTextColor.GREEN));
        player.sendMessage(Component.text(
                "Use /" + Config.mainCommandName
                        + " advertise to preview your first ad.",
                NamedTextColor.GRAY));
    }

    private static List<ItemStack> storageSnapshot(PlayerInventory inventory) {
        final List<ItemStack> snapshot = new ArrayList<>();
        for (ItemStack stack : inventory.getStorageContents()) {
            snapshot.add(stack == null ? null : stack.clone());
        }
        return snapshot;
    }

    private static void applyStorage(PlayerInventory inventory, List<ItemStack> stacks) {
        inventory.setStorageContents(stacks.toArray(ItemStack[]::new));
    }

    private AdvertisingFeature feature() {
        return plugin.getAdvertisingFeature();
    }

    private void commandError(CommandSender sender, Throwable throwable) {
        plugin.debug(throwable);
        sender.sendMessage(Component.text(
                "Advertising could not complete that action. Nothing new was queued.",
                NamedTextColor.RED));
    }

    private static String commandMessage(IllegalArgumentException exception) {
        final String message = exception.getMessage() == null
                ? "Invalid advertising command" : exception.getMessage();
        return message.replace("/shops", "/" + Config.mainCommandName);
    }

    private static String relativeTime(Instant instant) {
        final Duration difference = Duration.between(Instant.now(), instant);
        if (difference.isNegative() || difference.isZero()) {
            return "now";
        }
        if (difference.toHours() >= 24) {
            return "in " + difference.toDays() + " day"
                    + (difference.toDays() == 1 ? "" : "s");
        }
        if (difference.toMinutes() >= 60) {
            return "in " + difference.toHours() + " hour"
                    + (difference.toHours() == 1 ? "" : "s");
        }
        return "in " + Math.max(1, difference.toMinutes()) + " minute"
                + (difference.toMinutes() == 1 ? "" : "s");
    }

    private enum DraftType {
        PASS,
        REQUEST,
        CREDITS
    }

    record MenuPassQuote(int tokenCost, AdvertisingPassTerms terms, ItemStack template) {
        MenuPassQuote {
            template = template.clone();
        }
        @Override public ItemStack template() { return template.clone(); }
        boolean matches(int currentCost, AdvertisingPassTerms currentTerms, ItemStack currentTemplate) {
            return tokenCost == currentCost && terms.equals(currentTerms) && template.equals(currentTemplate);
        }
    }

    record CreditQuote(int balance, AdvertisingPassTerms terms) {
        CreditQuote {
            if (balance <= 0) throw new IllegalArgumentException("Credit balance must be positive");
            java.util.Objects.requireNonNull(terms, "terms");
        }
        int broadcasts() { return Math.min(balance, terms.broadcastLimit()); }
    }

    private record ConfirmationDraft(DraftType type, String nonce, long expiresAt, MenuPassQuote quote,
                                     CreditQuote creditQuote) {
        ConfirmationDraft(DraftType type, String nonce, long expiresAt) {
            this(type, nonce, expiresAt, null, null);
        }
        ConfirmationDraft(DraftType type, String nonce, long expiresAt, MenuPassQuote quote) {
            this(type, nonce, expiresAt, quote, null);
        }
        boolean expired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }
}
