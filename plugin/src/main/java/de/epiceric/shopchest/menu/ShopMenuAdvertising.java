package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.advertising.AdvertisementRequest;
import de.epiceric.shopchest.advertising.AdvertisingFeature;
import de.epiceric.shopchest.advertising.AdvertisingPass;
import de.epiceric.shopchest.advertising.AdvertisingAccount;
import de.epiceric.shopchest.command.AdvertisingCommandHandler.MenuPreview;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.storefront.StorefrontProfile;
import de.epiceric.shopchest.utils.Callback;
import de.epiceric.shopchest.utils.Permissions;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/** Presents weekly passes, saved credits and the owner's delivery preference. */
public final class ShopMenuAdvertising {
    private final ShopChest plugin;
    private final ShopMenuController menus;

    public ShopMenuAdvertising(ShopChest plugin, ShopMenuController menus) {
        this.plugin = plugin;
        this.menus = menus;
    }

    public void open(Player player) {
        final MenuSession page = menus.page(player, "Storefront advertising");
        menus.show(player, page);
        if (!player.hasPermission(Permissions.ADVERTISE)) {
            page.item(22, Material.BARRIER, "Advertising unavailable", List.of("You do not have advertising permission."));
            return;
        }
        if (!Config.advertisingEnabled || !plugin.getAdvertisingFeature().isReady()) {
            page.item(22, Material.CLOCK, "Advertising unavailable", List.of("Advertising is disabled or still starting.", "Please check again later."));
            return;
        }
        page.item(22, Material.CLOCK, "Loading advertising...", List.of("Reading your pass, requests and storefront."));
        plugin.getAdvertisingRepository().findAccount(player.getUniqueId(), callback(player, page, account -> {
            plugin.getStorefrontRepository().findProfile(player.getUniqueId(), callback(player, page, profile -> {
                plugin.getStorefrontRepository().findFeatured(player.getUniqueId(), callback(player, page, featured -> {
                    plugin.getAdvertisingRepository().findPass(player.getUniqueId(), callback(player, page, pass -> {
                        plugin.getAdvertisingRepository().findOpenRequest(player.getUniqueId(), callback(player, page, request -> {
                            plugin.getAdvertisingFeature().buildPresentation(player.getUniqueId(), presentation -> {
                                if (current(player, page)) render(player, page, account, profile, featured, pass, request, presentation);
                            }, failure -> failed(player, page, failure));
                        }));
                    }));
                }));
            }));
        }));
    }

    private void render(Player player, MenuSession page, AdvertisingAccount account,
                        Optional<StorefrontProfile> profile, List<Integer> featured,
                        Optional<AdvertisingPass> passResult, Optional<AdvertisementRequest> request,
                        Optional<AdvertisingFeature.AdvertisementPresentation> presentation) {
        page.getInventory().setItem(22, null);
        final AdvertisingPass pass = passResult.orElse(null);
        final boolean active = pass != null && pass.isActiveAt(Instant.now());
        final List<String> passDetails = new ArrayList<>();
        if (active) {
            passDetails.add("Broadcast allowance used: " + pass.broadcastsUsed() + "/" + pass.broadcastLimit());
            passDetails.add("Unreserved broadcasts: " + pass.unreservedBroadcasts());
            passDetails.add("Expires " + ShopMenuText.time(pass.expiresAt()));
            if (pass.lastBroadcastAt() != null) passDetails.add("Owner cooldown ends "
                    + ShopMenuText.time(pass.lastBroadcastAt().plus(pass.ownerCooldown())));
        } else {
            passDetails.add(pass == null ? "No pass purchased" : "Your last pass has expired");
            passDetails.add("Cost: " + Config.advertisingTokenCost + " exact AFK Shrine Tokens");
            passDetails.add("Includes " + Config.advertisingBroadcastsPerPass + " broadcasts");
            passDetails.add("Duration: " + Config.advertisingPassDays + " days");
        }
        page.item(10, Material.PAPER, active ? "Active Advertising Pass" : "No active Advertising Pass", passDetails);
        final List<String> pending = new ArrayList<>();
        pending.add("Your pending requests: " + (request.isPresent() ? 1 : 0));
        pending.add("At most one request per owner.");
        request.ifPresent(value -> {
            pending.add("Status: " + value.status().name().toLowerCase(java.util.Locale.ROOT));
            pending.add("Eligible " + ShopMenuText.time(value.eligibleAt()));
        });
        final var audience = plugin.getAdvertisingFeature().audienceSnapshot();
        pending.add("Audience: " + audience.onlinePlayers() + "/" + Config.advertisingMinimumOnlinePlayers + " online");
        pending.add("Non-AFK: " + audience.activePlayers() + "/" + audience.onlinePlayers()
                + " (need " + ((audience.onlinePlayers() + 1) / 2) + ", at least 50%)");
        if (!audience.known()) pending.add(audience.detail());
        else if (!plugin.getAdvertisingFeature().canBroadcastAudience(audience)) pending.add("Waiting for a larger active audience.");
        pending.add(account.allowOffline() ? "Owner may be offline." : "Owner must be online to broadcast.");
        pending.add("Other queued ads and cooldowns may delay it.");
        page.item(12, Material.CLOCK, "Advertisement queue", pending);

        final List<String> eligibility = eligibility(profile.isPresent(),
                profile.map(StorefrontProfile::suspended).orElse(false),
                !featured.isEmpty(), presentation.isPresent(),
                presentation.map(AdvertisingFeature.AdvertisementPresentation::ready).orElse(false));
        page.item(14, eligibility.isEmpty() ? Material.LIME_DYE : Material.ORANGE_DYE,
                eligibility.isEmpty() ? "Your storefront is ready" : "Before you can advertise",
                eligibility.isEmpty() ? List.of("Your primary Featured Listing has stock.",
                        "Title and description are optional.", "A pass and an available broadcast are required.") : eligibility);
        page.button(16, Material.WRITABLE_BOOK, "Edit storefront & featured shops", List.of(
                "Set your profile text or choose Featured Listings."), viewer ->
                plugin.getShopMenu().openSettings(viewer));

        if (!active) {
            if (plugin.getAdvertisingFeature().currencyStore().template().isEmpty()) {
                page.item(21, Material.GRAY_DYE, "Pass purchases unavailable", List.of(
                        "Staff must capture the genuine token template."));
            } else {
                page.button(21, Material.GOLD_NUGGET, "Preview pass purchase", List.of(
                        "Review the token cost before confirming.", "This click does not spend tokens."), viewer -> prepare(viewer, page, PreviewKind.PURCHASE));
            }
        } else if (request.isPresent() || pass.openRequestId() != null) {
            page.item(21, Material.CLOCK, "Request pending", List.of("Wait for this request or cancel it below."));
        } else if (pass.unreservedBroadcasts() <= 0) {
            page.item(21, Material.GRAY_DYE, "Pass allowance used", List.of("A new pass is available after this pass expires."));
        } else if (!eligibility.isEmpty()) {
            page.item(21, Material.GRAY_DYE, "Advertisement not ready", List.of("Complete the storefront requirements above."));
        } else {
            page.button(21, Material.FIREWORK_ROCKET, "Preview advertisement", List.of(
                    "Review the listings before joining the queue.", "This click does not reserve a broadcast."), viewer -> prepare(viewer, page, PreviewKind.REQUEST));
        }
        if (request.isPresent() || (pass != null && pass.openRequestId() != null)) {
            page.button(23, Material.BUCKET, "Cancel pending advertisement", List.of(
                    "Returns its reserved broadcast to your pass.", "Click to review cancellation."), this::cancelConfirmation);
        }
        final List<String> credits = List.of("Saved ad credits: " + account.credits(),
                "One credit funds one broadcast.", "Unused weekly allowance returns here.",
                account.credits() == 0 ? "Unused credits appear here after expiry."
                        : active ? "Available after your current pass expires." : "Click to preview a new week without token payment.",
                "Saved credits do not expire.");
        if (!active && account.credits() > 0) {
            page.button(28, Material.EMERALD, "Use saved ad credits", credits,
                    viewer -> prepare(viewer, page, PreviewKind.CREDITS));
        } else page.item(28, Material.EMERALD, "Saved ad credits", credits);
        page.button(30, account.allowOffline() ? Material.LIME_DYE : Material.GRAY_DYE,
                "Advertise while offline: " + (account.allowOffline() ? "ON" : "OFF"), List.of(
                        "Default: wait until you are online.",
                        "Audience and non-AFK rules always apply.",
                        account.allowOffline() ? "Click to require your presence." : "Click to allow ads while you are offline."), viewer -> {
                    page.lock();
                    plugin.getShopCommand().advertisingMenuActions().saveMenuAllowOffline(viewer, !account.allowOffline(), () -> {
                        if (menus.isCurrent(viewer, page)) open(viewer);
                    });
                });
        page.item(32, Material.BOOK, "A fair advertising week", List.of(
                "New passes last " + Config.advertisingPassDays + " days.",
                "If an ad cannot run, its allowance is kept.",
                "After expiry, unused broadcasts become credits.",
                "Refresh your storefront and activate a new week."));
        page.button(40, Material.SPYGLASS, "Refresh status", List.of("Reload saved pass, stock and queue details."), this::open);
    }

    static List<String> eligibility(boolean profileExists, boolean suspended,
                                    boolean selected, boolean presentationExists, boolean stockReady) {
        final List<String> result = new ArrayList<>();
        if (!profileExists) result.add("Save at least one Storefront Profile field.");
        if (suspended) result.add("Your storefront is suspended; contact staff.");
        if (!selected) result.add("Choose an eligible Featured Listing.");
        else if (!presentationExists && profileExists && !suspended)
            result.add("Your selected shops are no longer eligible.");
        else if (presentationExists && !stockReady)
            result.add("Stock one complete bundle in your primary shop.");
        return List.copyOf(result);
    }

    private void prepare(Player player, MenuSession source, PreviewKind kind) {
        source.lock();
        final Consumer<MenuPreview> ready = preview -> {
            if (!current(player, source)) return;
            final MenuSession confirmation = menus.page(player, preview.title());
            confirmation.item(13, Material.PAPER, preview.title(), preview.details());
            confirmation.button(21, Material.LIME_DYE, switch (kind) {
                        case PURCHASE -> "Confirm purchase";
                        case REQUEST -> "Confirm queue request";
                        case CREDITS -> "Start week with saved credits";
                    }, List.of(switch (kind) {
                        case PURCHASE -> "Spend the displayed number of matching tokens.";
                        case REQUEST -> "Reserve one broadcast from your pass.";
                        case CREDITS -> "Use the displayed credits; no tokens charged.";
                    }), viewer -> {
                        confirmation.lock();
                        viewer.closeInventory();
                        plugin.getShopCommand().executeMenuAction(viewer, preview.confirmation());
                    });
            confirmation.button(23, Material.ARROW, "Cancel and return", List.of("Nothing is purchased or queued."), this::open);
            menus.show(player, confirmation);
        };
        final Consumer<String> failure = message -> {
            if (current(player, source)) {
                source.unlock();
                source.item(34, Material.BARRIER, "Please check your settings", ShopMenuText.wrap(message));
            }
        };
        switch (kind) {
            case PURCHASE -> plugin.getShopCommand().advertisingMenuActions().prepareMenuPass(player, ready, failure);
            case REQUEST -> plugin.getShopCommand().advertisingMenuActions().prepareMenuRequest(player, ready, failure);
            case CREDITS -> plugin.getShopCommand().advertisingMenuActions().prepareMenuCredits(player, ready, failure);
        }
    }

    private enum PreviewKind { PURCHASE, REQUEST, CREDITS }

    private void cancelConfirmation(Player player) {
        final MenuSession page = menus.page(player, "Cancel advertisement?");
        page.item(13, Material.PAPER, "Cancel your pending request", List.of(
                "A successful cancellation returns the reserved", "broadcast to your existing pass.",
                "An already broadcast advertisement cannot be undone."));
        page.button(21, Material.LIME_DYE, "Confirm cancellation", List.of(), viewer -> {
            page.lock();
            viewer.closeInventory();
            plugin.getShopCommand().executeMenuAction(viewer, "advertise", "cancel");
        });
        page.button(23, Material.ARROW, "Keep advertisement", List.of(), this::open);
        menus.show(player, page);
    }

    private <T> Callback<T> callback(Player player, MenuSession page, Consumer<T> completion) {
        return new Callback<T>(plugin) {
            @Override public void onResult(T result) { if (current(player, page)) completion.accept(result); }
            @Override public void onError(Throwable throwable) { failed(player, page, throwable); }
        };
    }

    private boolean current(Player player, MenuSession page) {
        return menus.isCurrent(player, page) && player.hasPermission(Permissions.ADVERTISE)
                && Config.advertisingEnabled && plugin.getAdvertisingFeature().isReady();
    }

    private void failed(Player player, MenuSession page, Throwable throwable) {
        plugin.debug(throwable);
        if (menus.isCurrent(player, page)) page.item(22, Material.BARRIER, "Advertising unavailable", List.of(
                "Saved details could not be loaded.", "Close and reopen to try again."));
    }
}
