package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.storefront.StorefrontProfile;
import de.epiceric.shopchest.utils.Callback;
import de.epiceric.shopchest.utils.Permissions;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Staff tools are permission-scoped both when rendered and when invoked. */
public final class ShopMenuAdmin {
    private final ShopChest plugin;
    private final ShopMenuController menus;

    public ShopMenuAdmin(ShopChest plugin, ShopMenuController menus) {
        this.plugin = plugin;
        this.menus = menus;
    }

    public void open(Player player) {
        if (!allowed(player)) return;
        final MenuSession page = menus.page(player, "ShopChest administration");
        command(page, player, 10, Material.SPYGLASS, "Audit all shops", Permissions.ADMIN_AUDIT,
                List.of("Read-only persisted shop audit.", "Results open in chat."), "admin", "audit", "all");
        command(page, player, 12, Material.COMPARATOR, "Runtime diagnostics", Permissions.ADMIN_DEBUG,
                List.of("Build, database and integration status.", "Results open in chat."), "admin", "debug");
        if (player.hasPermission(Permissions.ADMIN_STOREFRONT)) page.button(14, Material.LECTERN,
                "Manage player storefronts", List.of("Review saved profiles and moderation.", "Hide text or suspend public discovery."),
                viewer -> openProfiles(viewer, 1));
        command(page, player, 16, Material.GOLD_NUGGET, "Advertising currency status", Permissions.ADMIN_ADVERTISE,
                List.of("Inspect the saved token template.", "This does not capture or replace tokens."),
                "admin", "advertise", "currency", "status");
        if (player.hasPermission(Permissions.ADMIN_RECENT))
            page.button(20, Material.CLOCK, "Player transaction history", List.of(
                    "Enter a player name or server UUID privately.", "View trades from that player's perspective."),
                    viewer -> menus.promptStaffLookup(viewer, false));
        if (player.hasPermission(Permissions.ADMIN_TRADE))
            page.button(24, Material.WRITABLE_BOOK, "Check a trade receipt", List.of(
                    "Enter a full receipt UUID privately.", "Read its state, stage and holds."),
                    viewer -> menus.promptStaffLookup(viewer, true));
        if (player.hasPermission(Permissions.CONFIG)) {
            toggle(page, 28, Material.FIREWORK_ROCKET, "Advertising", "advertising.enabled", () -> Config.advertisingEnabled);
            toggle(page, 30, Material.ENDER_EYE, "Display particles", "storefront-display.particles.enabled", () -> Config.storefrontDisplayParticlesEnabled);
            toggle(page, 32, Material.END_CRYSTAL, "Display icons", "storefront-display.icon.enabled", () -> Config.storefrontDisplayIconEnabled);
            toggle(page, 34, Material.BELL, "Sale notifications", "enable-vendor-messages", () -> Config.enableVendorMessages);
        }
        page.item(40, Material.BOOK, "Staff controls", List.of(
                "Only tools you are permitted to use appear.", "Configuration toggles affect every player.",
                "For your own shop prices and direction:", "point at a shop, then open /shops menu.",
                "All existing staff commands remain available."));
        menus.show(player, page);
    }

    private void toggle(MenuSession page, int slot, Material icon, String label, String property, BooleanSupplier enabled) {
        final boolean current = enabled.getAsBoolean();
        page.button(slot, icon, label + ": " + (current ? "ON" : "OFF"), List.of(
                "Applies server-wide to all players.", "Click to review changing this setting."), viewer -> {
            if (!viewer.hasPermission(Permissions.CONFIG)) return;
            final boolean target = !enabled.getAsBoolean();
            final MenuSession confirm = menus.page(viewer, "Change " + label + "?");
            confirm.item(13, icon, label + " → " + (target ? "ON" : "OFF"), List.of(
                    "This saves a server-wide configuration change.", "It affects every player's shops."));
            confirm.button(21, Material.LIME_DYE, "Apply setting", List.of(), administrator -> {
                if (!administrator.hasPermission(Permissions.CONFIG)) return;
                if (enabled.getAsBoolean() == target) {
                    administrator.sendMessage("That setting has already changed. Review the current value.");
                    open(administrator);
                    return;
                }
                administrator.closeInventory();
                plugin.getShopCommand().executeMenuAction(administrator, "config", "set", property, Boolean.toString(target));
            });
            confirm.button(23, Material.ARROW, "Keep current setting", List.of(), this::open);
            menus.show(viewer, confirm);
        });
    }

    private void openProfiles(Player player, int requestedPage) {
        if (!player.hasPermission(Permissions.ADMIN_STOREFRONT)) return;
        final MenuSession page = menus.page(player, "Player storefronts");
        page.item(22, Material.CLOCK, "Loading saved profiles...", List.of());
        menus.show(player, page);
        plugin.getStorefrontRepository().findProfiles(new Callback<Map<UUID, StorefrontProfile>>(plugin) {
            @Override public void onResult(Map<UUID, StorefrontProfile> result) {
                if (!menus.isCurrent(player, page) || !player.hasPermission(Permissions.ADMIN_STOREFRONT)) return;
                final List<StorefrontProfile> profiles = result.values().stream()
                        .sorted(Comparator.comparing(profile -> profile.ownerId().toString())).toList();
                final int total = Math.max(1, (profiles.size() + MenuSession.CONTENT_SLOTS.length - 1) / MenuSession.CONTENT_SLOTS.length);
                final int number = Math.max(1, Math.min(requestedPage, total));
                page.getInventory().setItem(22, null);
                if (profiles.isEmpty()) page.item(22, Material.BOOK, "No saved profiles", List.of());
                for (int offset = 0; offset < MenuSession.CONTENT_SLOTS.length; offset++) {
                    final int index = (number - 1) * MenuSession.CONTENT_SLOTS.length + offset;
                    if (index >= profiles.size()) break;
                    final StorefrontProfile profile = profiles.get(index);
                    page.button(MenuSession.CONTENT_SLOTS[offset], profile.suspended() ? Material.REDSTONE_BLOCK : Material.LECTERN,
                            ownerName(profile.ownerId()), List.of(profile.name() == null ? "No storefront title" : profile.name(),
                                    "Text: " + (profile.textHidden() ? "hidden" : "visible"),
                                    "Discovery: " + (profile.suspended() ? "suspended" : "normal"),
                                    "Click for player management."), viewer -> openProfile(viewer, profile.ownerId()));
                }
                page.button(46, Material.ARROW, "Back to administration", List.of(), ShopMenuAdmin.this::open);
                if (number > 1) page.button(48, Material.ARROW, "Previous page", List.of(), viewer -> openProfiles(viewer, number - 1));
                page.button(49, Material.BOOK, "Page " + number + "/" + total, List.of("Saved Storefront Profiles, including suspended owners."), menus::openHelp);
                if (number < total) page.button(50, Material.ARROW, "Next page", List.of(), viewer -> openProfiles(viewer, number + 1));
            }
            @Override public void onError(Throwable throwable) { failed(player, page, throwable); }
        });
    }

    private void openProfile(Player player, UUID owner) {
        if (!player.hasPermission(Permissions.ADMIN_STOREFRONT)) return;
        final MenuSession page = menus.page(player, "Manage " + ownerName(owner));
        page.item(22, Material.CLOCK, "Loading saved profile...", List.of());
        menus.show(player, page);
        plugin.getStorefrontRepository().findProfile(owner, new Callback<java.util.Optional<StorefrontProfile>>(plugin) {
            @Override public void onResult(java.util.Optional<StorefrontProfile> result) {
                if (!menus.isCurrent(player, page) || !player.hasPermission(Permissions.ADMIN_STOREFRONT)) return;
                final StorefrontProfile profile = result.orElseGet(() -> StorefrontProfile.empty(owner, 0));
                page.item(13, Material.PLAYER_HEAD, ownerName(owner), List.of(owner.toString(),
                        "Text: " + (profile.textHidden() ? "hidden" : "visible"),
                        "Discovery: " + (profile.suspended() ? "suspended" : "normal")));
                page.getInventory().setItem(22, null);
                moderation(page, 21, profile.textHidden() ? "Show profile text" : "Hide profile text", owner,
                        profile.textHidden() ? "show" : "hide");
                moderation(page, 23, profile.suspended() ? "Restore public discovery" : "Suspend public discovery", owner,
                        profile.suspended() ? "unsuspend" : "suspend");
                command(page, player, 30, Material.CHEST, "List this player's shops", Permissions.ADMIN_LIST,
                        List.of("Includes saved shops in unloaded chunks.", "Results and teleport links open in chat."),
                        "admin", "list", owner.toString());
                command(page, player, 31, Material.CLOCK, "Player transaction history", Permissions.ADMIN_RECENT,
                        List.of("See recorded activity from this player's perspective."), "admin", "recent", owner.toString());
                command(page, player, 32, Material.SPYGLASS, "Audit this player's shops", Permissions.ADMIN_AUDIT,
                        List.of("Read-only persisted shop audit.", "Results open in chat."), "admin", "audit", owner.toString());
                page.button(46, Material.ARROW, "Back to player storefronts", List.of(), viewer -> openProfiles(viewer, 1));
            }
            @Override public void onError(Throwable throwable) { failed(player, page, throwable); }
        });
    }

    private void moderation(MenuSession page, int slot, String label, UUID owner, String action) {
        page.button(slot, Material.COMPARATOR, label, List.of("Click to review this moderation change."), viewer -> {
            if (!viewer.hasPermission(Permissions.ADMIN_STOREFRONT)) return;
            final MenuSession confirm = menus.page(viewer, "Review moderation");
            confirm.item(13, Material.LECTERN, label, List.of("Owner: " + ownerName(owner),
                    "The underlying shops remain intact."));
            confirm.button(21, Material.LIME_DYE, "Confirm", List.of(), administrator -> {
                administrator.closeInventory();
                plugin.getShopCommand().executeMenuAction(administrator, "admin", "storefront", owner.toString(), action);
            });
            confirm.button(23, Material.ARROW, "Cancel", List.of(), administrator -> openProfile(administrator, owner));
            menus.show(viewer, confirm);
        });
    }

    private void command(MenuSession page, Player viewer, int slot, Material icon, String label,
                         String permission, List<String> lore, String... arguments) {
        if (!viewer.hasPermission(permission)) return;
        page.button(slot, icon, label, lore, player -> {
            if (!player.hasPermission(permission)) return;
            player.closeInventory();
            plugin.getShopCommand().executeMenuAction(player, arguments);
        });
    }

    private String ownerName(UUID owner) {
        final String name = plugin.getServer().getOfflinePlayer(owner).getName();
        return name == null ? owner.toString().substring(0, 8) : name;
    }

    private boolean allowed(Player player) {
        return player.hasPermission(Permissions.ADMIN_LIST) || player.hasPermission(Permissions.ADMIN_AUDIT)
                || player.hasPermission(Permissions.ADMIN_RECENT) || player.hasPermission(Permissions.ADMIN_TRADE)
                || player.hasPermission(Permissions.ADMIN_DEBUG) || player.hasPermission(Permissions.ADMIN_STOREFRONT)
                || player.hasPermission(Permissions.ADMIN_ADVERTISE) || player.hasPermission(Permissions.ADMIN_EXPORT)
                || player.hasPermission(Permissions.CONFIG);
    }

    private void failed(Player player, MenuSession page, Throwable throwable) {
        plugin.debug(throwable);
        if (menus.isCurrent(player, page)) page.item(22, Material.BARRIER, "Staff data unavailable", List.of("Close and reopen to try again."));
    }
}
