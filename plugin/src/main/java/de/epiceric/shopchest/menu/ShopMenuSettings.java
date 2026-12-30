package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.catalog.ShopSearchRequest.Direction;
import de.epiceric.shopchest.catalog.RuntimeCatalogueEntry;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.storefront.FeaturedListingChoices;
import de.epiceric.shopchest.storefront.StorefrontDisplay;
import de.epiceric.shopchest.storefront.StorefrontProfile;
import de.epiceric.shopchest.storefront.StorefrontProfileEligibility;
import de.epiceric.shopchest.storefront.StorefrontProfileField;
import de.epiceric.shopchest.utils.Callback;
import de.epiceric.shopchest.utils.ClickType.EditClickType;
import de.epiceric.shopchest.utils.Permissions;
import de.epiceric.shopchest.utils.ShopEditOperation;
import de.epiceric.shopchest.utils.ShopEditRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Owner-level profile settings remain separate from each container shop's trade terms. */
public final class ShopMenuSettings {
    private static final int[] CONTENT = {19,20,21,22,23,24,25,28,29,30,31,32,33,34,37,38,39,40,41,42,43};
    private final ShopChest plugin;
    private final ShopMenuController menus;
    private final ShopMenuTextInput input;
    final ShopMenuCreation creation;

    public ShopMenuSettings(ShopChest plugin, ShopMenuController menus) {
        this.plugin = plugin;
        this.menus = menus;
        this.input = new ShopMenuTextInput(plugin);
        this.creation = new ShopMenuCreation(plugin, menus, input);
    }

    public void cancelInput(Player player) { input.cancel(player); }
    public void invalidate() { input.clear(); }
    public void shutdown() { input.shutdown(); }

    public void open(Player player) {
        if (!allowed(player)) return;
        final MenuSession page = menus.page(player, "Storefront settings");
        page.item(22, Material.CLOCK, "Loading settings...", List.of("Your saved profile is being read."));
        menus.show(player, page);
        plugin.getStorefrontRepository().findProfile(player.getUniqueId(), new Callback<Optional<StorefrontProfile>>(plugin) {
            @Override public void onResult(Optional<StorefrontProfile> result) {
                if (!menus.isCurrent(player, page) || !allowed(player)) return;
                final StorefrontProfile profile = result.orElseGet(() -> StorefrontProfile.empty(player.getUniqueId(), 0));
                final boolean editable = StorefrontProfileEligibility.canEdit(result.isPresent(),
                        plugin.getPublicCatalogue().isReady(),
                        !plugin.getPublicCatalogue().ownerEntries(player.getUniqueId()).isEmpty());
                field(page, player, 10, Material.NAME_TAG, StorefrontProfileField.NAME, "Storefront title", profile.name(), editable);
                field(page, player, 12, Material.WRITABLE_BOOK, StorefrontProfileField.DESCRIPTION, "Description", profile.description(), editable);
                field(page, player, 14, Material.PAPER, StorefrontProfileField.TAGLINE, "Advertisement text", profile.tagline(), editable);
                field(page, player, 16, Material.COMPASS, StorefrontProfileField.DIRECTIONS, "Location hint", profile.directions(), editable);
                page.button(22, Material.NETHER_STAR, "Featured Listings", List.of(
                        "Select up to three eligible shops.", "The first selected listing is primary.", "Click to choose or remove featured shops."),
                        viewer -> openFeatured(viewer, 1));
                page.item(31, profile.suspended() ? Material.REDSTONE_BLOCK : Material.LIME_DYE,
                        "Public storefront status", List.of(
                                profile.suspended() ? "Suspended by staff" : "Not suspended",
                                profile.textHidden() ? "Profile text hidden by staff" : "Profile text visible",
                                "Public listings follow the server's scope.",
                                "Titles and descriptions apply to all your shops.",
                                "Staff moderation cannot be changed here."));
                page.item(40, Material.BOOK, "Your settings", List.of(
                        editable ? "Click any field to edit or clear it." : "Create an eligible normal shop to set a profile.",
                        "Plain text only; no links or formatting.",
                        "Sale notifications follow server settings."));
                loadDisplay(player, page);
            }
            @Override public void onError(Throwable throwable) { error(player, page, throwable); }
        });
    }

    private void field(MenuSession page, Player player, int slot, Material icon,
                       StorefrontProfileField field, String label, String value, boolean editable) {
        final List<String> lore = new ArrayList<>(ShopMenuText.wrap(value));
        lore.add("Maximum " + field.maximumLength() + " characters");
        lore.add(editable ? "Click to edit or clear" : "An eligible normal shop is required");
        if (editable) page.button(slot, icon, label, lore, viewer -> editField(viewer, field, label, value));
        else page.item(slot, icon, label, lore);
    }

    private void editField(Player player, StorefrontProfileField field, String label, String value) {
        if (!allowed(player)) return;
        final MenuSession page = menus.page(player, label);
        page.item(13, Material.PAPER, "Current value", ShopMenuText.wrap(value));
        page.button(21, Material.WRITABLE_BOOK, "Enter new text", List.of(
                "The menu closes for a private chat reply.", "Type cancel to return without changes."),
                viewer -> input.begin(viewer, label.toLowerCase(), field.maximumLength(),
                        text -> saveField(viewer, field, text), () -> open(viewer)));
        page.button(23, Material.BUCKET, "Clear this field", List.of(
                "Remove the saved " + label.toLowerCase() + ".", "Other profile settings are preserved."),
                viewer -> saveField(viewer, field, null));
        page.button(46, Material.ARROW, "Back to settings", List.of(), this::open);
        menus.show(player, page);
    }

    private void saveField(Player player, StorefrontProfileField field, String value) {
        if (!allowed(player)) return;
        final MenuSession saving = menus.page(player, "Saving storefront");
        saving.item(22, Material.CLOCK, "Saving...", List.of("Please wait for the saved settings."));
        menus.show(player, saving);
        plugin.getShopCommand().profileMenuActions().saveMenuField(player, field, value, () -> {
            if (menus.isCurrent(player, saving)) open(player);
        });
    }

    private void loadDisplay(Player player, MenuSession page) {
        plugin.getStorefrontRepository().findDisplay(player.getUniqueId(), new Callback<Optional<StorefrontDisplay>>(plugin) {
            @Override public void onResult(Optional<StorefrontDisplay> result) {
                if (!menus.isCurrent(player, page) || !allowed(player)) return;
                if (result.isPresent()) {
                    final StorefrontDisplay display = result.orElseThrow();
                    page.item(28, Material.ENDER_CHEST, "Storefront Display placed", List.of(display.worldName(),
                            display.blockX() + ", " + display.blockY() + ", " + display.blockZ()));
                    page.button(30, Material.BUCKET, "Remove Storefront Display", List.of(
                            "Removes your presentation only.", "Your shops and Ender Chest are preserved.",
                            "Click to review."), viewer -> confirmDisplayRemoval(viewer));
                } else {
                    page.button(28, Material.ENDER_CHEST, "Place Storefront Display", List.of(
                            "One public presentation for your storefront.", "Click, then select your Ender Chest.",
                            "Existing placement and protection rules apply."), viewer -> {
                        viewer.closeInventory();
                        plugin.getShopCommand().executeMenuAction(viewer, "profile", "display", "create");
                    });
                }
            }
            @Override public void onError(Throwable throwable) { error(player, page, throwable); }
        });
    }

    private void confirmDisplayRemoval(Player player) {
        final MenuSession page = menus.page(player, "Remove Storefront Display?");
        page.button(21, Material.LIME_DYE, "Confirm removal", List.of("Removes only your Storefront Display."), viewer -> {
            viewer.closeInventory();
            plugin.getShopCommand().executeMenuAction(viewer, "profile", "display", "remove");
        });
        page.button(23, Material.ARROW, "Keep display", List.of(), this::open);
        menus.show(player, page);
    }

    public void openFeatured(Player player, int requestedPage) {
        if (!allowed(player)) return;
        final MenuSession page = menus.page(player, "Featured Listings");
        page.item(22, Material.CLOCK, "Loading selections...", List.of());
        menus.show(player, page);
        plugin.getStorefrontRepository().findFeatured(player.getUniqueId(), new Callback<List<Integer>>(plugin) {
            @Override public void onResult(List<Integer> selected) {
                if (!menus.isCurrent(player, page) || !allowed(player)) return;
                final List<RuntimeCatalogueEntry> entries = plugin.getPublicCatalogue().ownerEntries(player.getUniqueId())
                        .stream().filter(entry -> FeaturedListingChoices.isEligible(player.getUniqueId(), entry.candidate()))
                        .sorted(Comparator.comparingInt(RuntimeCatalogueEntry::shopId)).toList();
                final List<Integer> ids = new ArrayList<>();
                entries.forEach(entry -> ids.add(entry.shopId()));
                selected.stream().filter(id -> !ids.contains(id)).forEach(ids::add);
                final int total = Math.max(1, (ids.size() + CONTENT.length - 1) / CONTENT.length);
                final int number = Math.max(1, Math.min(requestedPage, total));
                page.getInventory().setItem(22, null);
                if (ids.isEmpty()) page.item(22, Material.BOOK, "No eligible shops", List.of(
                        "A normal public shop needs a customer-buy offer.", "Set a buy price and check the marketplace scope."));
                page.item(10, Material.NETHER_STAR, "Primary listing", selected.isEmpty()
                        ? List.of("Feature a shop below to select it.")
                        : List.of("Shop #" + selected.getFirst(), "Used first for your ads."));
                for (int i = 1; i < selected.size(); i++) {
                    int id = selected.get(i);
                    var candidate = entries.stream().filter(row -> row.shopId() == id).findFirst().orElse(null);
                    if (candidate == null || !plugin.getPublicCatalogue().isCurrentListing(candidate)) continue;
                    page.button(10 + 3 * i, Material.GOLD_INGOT, "Make #" + id + " primary",
                            List.of("Move this shop to first place.", "Keep the other listings in order."),
                            viewer -> changeFeatured(viewer, page, selected, id, true, number));
                }
                for (int offset = 0; offset < CONTENT.length; offset++) {
                    final int index = (number - 1) * CONTENT.length + offset;
                    if (index >= ids.size()) break;
                    final int id = ids.get(index);
                    final RuntimeCatalogueEntry entry = entries.stream().filter(item -> item.shopId() == id).findFirst().orElse(null);
                    final int position = selected.indexOf(id);
                    final String state = position >= 0 ? "Selected " + (position + 1) + (position == 0 ? " (primary)" : "") : "Not featured";
                    List<String> lore = new ArrayList<>();
                    if (entry == null) {
                        lore.add("This saved listing is no longer eligible.");
                    } else {
                        lore.add("Bundle: " + entry.bundleAmount() + " x " + entry.material().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
                        String details = entry.variant().summary();
                        if (!details.isEmpty()) lore.addAll(ShopMenuText.wrap(details));
                        lore.add("Customers pay " + menus.money(entry.customerBuyPrice()));
                    }
                    lore.add(position >= 0 ? "Click to remove from Featured Listings." : "Click to feature this shop.");
                    lore.add("Selected: " + selected.size() + "/3");
                    page.button(CONTENT[offset], entry == null ? Material.BARRIER : entry.material(),
                            "Shop #" + id + " • " + state, lore,
                            viewer -> changeFeatured(viewer, page, selected, id, false, number));
                }
                page.button(46, Material.ARROW, "Back to settings", List.of(), ShopMenuSettings.this::open);
                if (number > 1) page.button(48, Material.ARROW, "Previous page", List.of(), viewer -> openFeatured(viewer, number - 1));
                page.button(49, Material.BOOK, "Page " + number + "/" + total, List.of("Select at most three listings.", "The primary listing must be in stock for ads."), menus::openHelp);
                if (number < total) page.button(50, Material.ARROW, "Next page", List.of(), viewer -> openFeatured(viewer, number + 1));
            }
            @Override public void onError(Throwable throwable) { error(player, page, throwable); }
        });
    }

    private void changeFeatured(Player viewer, MenuSession page, List<Integer> selected, int id,
                                boolean primary, int number) {
        if (!menus.isCurrent(viewer, page) || !allowed(viewer)) return;
        page.lock();
        plugin.getShopCommand().profileMenuActions().editMenuFeatured(viewer, id, selected, primary,
                () -> menus.isCurrent(viewer, page), () -> {
                    if (!menus.isCurrent(viewer, page)) return;
                    if (allowed(viewer)) openFeatured(viewer, number);
                    else menus.openHome(viewer);
                });
    }

    public void editShopTerms(Player player, Shop shop, String field) {
        editShopTerms(player, shop, field, () -> menus.openShop(player, shop));
    }

    void editShopTerms(Player player, Shop shop, String field, Runnable returnToShop) {
        String prompt = switch (field) {
            case "buy" -> "what customers pay per bundle (0 disables this offer)";
            case "sell" -> "what customers receive per bundle (0 disables this offer)";
            default -> "the number of items per trade";
        };
        input.begin(player, prompt, 24,
                text -> {
                    if (plugin.getShopUtils().getShop(shop.getLocation()) != shop
                            || (!shop.getVendor().getUniqueId().equals(player.getUniqueId())
                            && !player.hasPermission(Permissions.ADMIN))) {
                        player.sendMessage(Component.text("The selected shop changed or is no longer yours.", NamedTextColor.RED));
                        menus.openHome(player);
                        return;
                    }
                    try {
                        final ShopEditRequest edit = ShopEditRequest.parse(field, text);
                        final MenuSession saving = menus.page(player, "Saving shop settings");
                        saving.item(22, Material.CLOCK, "Saving...", List.of("The current shop is revalidated before saving."));
                        menus.show(player, saving);
                        plugin.getShopCommand().editShopAfterSelected(player, shop,
                                new EditClickType(new ShopEditOperation.Terms(edit)), () -> {
                                    if (menus.isCurrent(player, saving)) returnToShop.run();
                                });
                    } catch (IllegalArgumentException exception) {
                        player.sendMessage(Component.text("Enter a valid " + field + " value.", NamedTextColor.RED));
                        returnToShop.run();
                    }
                }, returnToShop);
    }

    void promptStaffLookup(Player player, boolean receipt, Runnable back) {
        String permission = receipt ? Permissions.ADMIN_TRADE : Permissions.ADMIN_RECENT;
        if (!player.hasPermission(permission)) return;
        input.begin(player, receipt ? "the full receipt UUID" : "a cached player name or UUID", 36, text -> {
            if (player.isOnline() && player.hasPermission(permission))
                plugin.getShopCommand().executeMenuAction(player, "admin", receipt ? "trade" : "recent", text.strip());
        }, back);
    }

    void promptSearch(Player player, Direction direction) {
        if (!player.hasPermission(Permissions.SEARCH)) return;
        input.begin(player, "an item name and optional filters", 128, text -> {
            if (player.hasPermission(Permissions.SEARCH)) {
                var arguments = new java.util.ArrayList<>(List.of("search", direction.name()));
                arguments.addAll(List.of(text.strip().split("\\s+")));
                plugin.getShopCommand().executeMenuAction(player, arguments.toArray(String[]::new));
            }
        }, () -> menus.openDiscovery(player, direction));
    }

    private boolean allowed(Player player) {
        if (player.isOnline() && player.hasPermission(Permissions.PROFILE)) return true;
        player.sendMessage(Component.text("You do not have permission to edit a Storefront Profile.", NamedTextColor.RED));
        return false;
    }

    private void error(Player player, MenuSession page, Throwable throwable) {
        plugin.debug(throwable);
        if (menus.isCurrent(player, page)) page.item(22, Material.BARRIER, "Settings unavailable", List.of(
                "The saved settings could not be read.", "Close and reopen the menu to try again."));
    }
}
