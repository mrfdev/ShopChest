package de.epiceric.shopchest.command;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.catalog.MaterialKeyResolver;
import de.epiceric.shopchest.catalog.PublicShopListing;
import de.epiceric.shopchest.catalog.ReconciledSearchPage;
import de.epiceric.shopchest.catalog.ResolvedMaterial;
import de.epiceric.shopchest.catalog.RuntimeCatalogueEntry;
import de.epiceric.shopchest.catalog.ShopSearchPage;
import de.epiceric.shopchest.catalog.ShopSearchPageReconciler;
import de.epiceric.shopchest.catalog.ShopSearchRequest;
import de.epiceric.shopchest.catalog.ShopSearchRequestParser;
import de.epiceric.shopchest.catalog.ShopSearchSnapshot;
import de.epiceric.shopchest.catalog.ShopSearchSummary;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.display.HologramTextFormatter;
import de.epiceric.shopchest.display.TextComponentHelper;
import de.epiceric.shopchest.storefront.StorefrontProfile;
import de.epiceric.shopchest.utils.Permissions;
import de.epiceric.shopchest.utils.Utils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** Player-facing `/shops search` orchestration and rendering. */
final class ShopSearchCommandHandler {

    private static final int MAX_ITEM_NAME_LENGTH = 48;

    private final ShopChest plugin;
    private final ShopSearchRequestParser parser =
            new ShopSearchRequestParser(new MaterialKeyResolver());
    private final Map<SearchKey, CachedSearch> cache = new ConcurrentHashMap<>();
    private final Map<String, Long> lastSearchAt = new ConcurrentHashMap<>();
    private final SearchRequestGuard requestGuard = new SearchRequestGuard();

    ShopSearchCommandHandler(ShopChest plugin) {
        this.plugin = plugin;
    }

    boolean handle(CommandSender sender, String[] arguments) {
        if (!sender.hasPermission(Permissions.SEARCH)) {
            sender.sendMessage(Component.text(
                    "You do not have permission to search player shops.",
                    NamedTextColor.RED));
            return true;
        }
        final var parsed = parser.parse(Arrays.asList(arguments).subList(1, arguments.length));
        if (parsed.isEmpty()) {
            sender.sendMessage(Component.text(
                    "/" + Config.mainCommandName + " search [buy|sell] <item|held|category:all> [filters] [page]",
                    NamedTextColor.YELLOW));
            sender.sendMessage(Component.text(
                    "Try stone bricks, enchanted_book enchant:mending or potion effect:speed:2 duration:60.",
                    NamedTextColor.GRAY));
            renderMaterialSuggestions(sender, arguments);
            return true;
        }
        if (!plugin.getPublicCatalogue().isReady()) {
            sender.sendMessage(Component.text(
                    "The shop catalogue is warming up. Please try again in a moment.",
                    NamedTextColor.YELLOW));
            return true;
        }

        final ShopSearchRequest request = parsed.orElseThrow();
        final String viewerKey = viewerKey(sender);
        ItemStack sample = request.held() && sender instanceof Player player
                ? Utils.getPreferredItemInHand(player) : null;
        if (request.held() && sample == null) {
            sender.sendMessage(Component.text("Hold the exact product first. The sample stays in your hand.", NamedTextColor.YELLOW));
            return true;
        }
        final ItemStack held = sample == null ? null : sample.asQuantity(1);
        final SearchKey cacheKey = new SearchKey(viewerKey, request.canonicalQuery());
        final CachedSearch cached = cache.get(cacheKey);
        final long now = System.nanoTime();
        if (request.paginating() && cached != null && requestGuard.isCurrent(cached.ticket())
                && cached.expiresAtNanos() > now && (!request.held() || Utils.isItemSimilar(held, cached.held()))) {
            render(sender, cached, request.requestedPage());
            return true;
        }

        final long cooldownNanos = TimeUnit.MILLISECONDS.toNanos(
                Config.storefrontSearchCooldownMillis);
        final long previous = lastSearchAt.getOrDefault(viewerKey, Long.MIN_VALUE / 2);
        if (now - previous < cooldownNanos) {
            sender.sendMessage(Component.text(
                    "Please wait a moment before starting another shop search.",
                    NamedTextColor.YELLOW));
            return true;
        }
        final var ticket = requestGuard.tryStart(viewerKey);
        if (ticket.isEmpty()) {
            sender.sendMessage(Component.text(
                    "Your previous shop search is still running.",
                    NamedTextColor.YELLOW));
            return true;
        }
        final SearchRequestGuard.Ticket requestTicket = ticket.orElseThrow();
        lastSearchAt.put(viewerKey, now);
        sender.sendMessage(Component.text(
                "Searching registered shops for " + describe(request) + "...",
                NamedTextColor.GRAY));

        plugin.getPublicCatalogue().search(request, held, inspected -> {
            if (!canRender(sender, requestTicket, held)) {
                requestGuard.finish(requestTicket);
                return;
            }
            // No ItemStack, Location, player or inventory methods on this worker.
            var scheduler = plugin.getServer().getScheduler();
            Instant capturedAt = Instant.now();
            scheduler.runTaskAsynchronously(plugin, () -> {
                try {
                    var listings = inspected.stream().map(PublicShopListing::new).toList();
                    var snapshot = ShopSearchSnapshot.capture(request, capturedAt, listings);
                    Map<Integer, RuntimeCatalogueEntry> byId = new HashMap<>();
                    inspected.forEach(row -> byId.put(row.entry().shopId(), row.entry()));
                    var retained = Map.copyOf(byId);
                    if (!requestGuard.isCurrent(requestTicket)) return;
                    scheduler.runTask(plugin, () -> {
                        try {
                            if (!canRender(sender, requestTicket, held)) return;
                            CachedSearch completed = new CachedSearch(snapshot, retained,
                                    System.nanoTime() + TimeUnit.SECONDS.toNanos(Config.storefrontSnapshotSeconds),
                                    requestTicket, held);
                            cache.put(cacheKey, completed);
                            trimCache();
                            render(sender, completed, request.requestedPage());
                        } finally {
                            requestGuard.finish(requestTicket);
                        }
                    });
                } catch (RuntimeException error) {
                    requestGuard.finish(requestTicket);
                    if (requestGuard.isCurrent(requestTicket)) {
                        scheduler.runTask(plugin, () -> {
                            plugin.debug(error);
                            if (canRender(sender, requestTicket, held))
                                sender.sendMessage(Component.text("Search could not finish. Please try again.", NamedTextColor.RED));
                        });
                    }
                }
            });
        });
        return true;
    }

    void invalidate() {
        requestGuard.invalidate();
        cache.clear();
        lastSearchAt.clear();
    }

    private boolean canRender(CommandSender sender, SearchRequestGuard.Ticket ticket, ItemStack held) {
        if (!requestGuard.isCurrent(ticket) || !plugin.isEnabled() || !plugin.getPublicCatalogue().isReady()
                || sender instanceof Player player && !player.isOnline() || !sender.hasPermission(Permissions.SEARCH))
            return false;
        if (held != null && (!(sender instanceof Player p)
                || !Utils.isItemSimilar(held, Utils.getPreferredItemInHand(p)))) {
            sender.sendMessage(Component.text("Your held item changed. Start a new search.", NamedTextColor.YELLOW));
            return false;
        }
        return true;
    }

    private void render(CommandSender sender, CachedSearch cached, int requestedPage) {
        if (!canRender(sender, cached.ticket(), cached.held())) return;
        final ShopSearchPage page = cached.snapshot().page(requestedPage);
        var current = new HashMap<Integer, PublicShopListing>();
        // At most four, checked together on the same tick as publication.
        for (var listing : page.listings()) {
            int id = listing.candidate().shopId();
            var entry = cached.entriesById().get(id);
            if (entry == null) continue;
            try {
                current.put(id, new PublicShopListing(plugin.getPublicCatalogue().inspect(entry)));
            } catch (RuntimeException badRow) {
                plugin.debug(badRow);
            }
        }
        renderValidated(sender, cached, page, ShopSearchPageReconciler.reconcileOffers(page, current));
    }

    private void renderValidated(
            CommandSender sender,
            CachedSearch cached,
            ShopSearchPage page,
            ReconciledSearchPage reconciled
    ) {
        final ShopSearchSummary summary = page.summary();
        sender.sendMessage(Component.empty());
        sender.sendMessage(Component.text(page.request().selling() ? "Sell • " : "Buy • ", NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD)
                .append(Component.text(
                        describe(page.request()) + "  " + page.page() + "/" + page.pageCount(),
                        NamedTextColor.WHITE,
                        TextDecoration.BOLD)));

        boolean selling = page.request().selling();
        if (summary.readyShops() == 0) {
            sender.sendMessage(Component.text(selling ? "No buyer has verified room for a full bundle."
                    : "No shop has verified stock for a full bundle.", NamedTextColor.YELLOW));
        } else {
            sender.sendMessage(Component.text(summary.readyShops()
                    + (selling ? " with room" : " in stock") + " across " + summary.readyStorefronts()
                    + " " + plural(summary.readyStorefronts(), "storefront", "storefronts") + ".", NamedTextColor.GREEN));
        }
        if (summary.insufficientShops() + summary.uncheckedShops() > 0) {
            sender.sendMessage(Component.text(summary.insufficientShops() + (selling ? " full" : " out of stock")
                    + " • " + summary.uncheckedShops() + (selling ? " with unchecked capacity" : " with unchecked stock")
                    + " in unloaded chunks.", NamedTextColor.GRAY));
        }
        if (selling) sender.sendMessage(Component.text(
                "Payouts are per bundle. Funds are checked when you trade.", NamedTextColor.GRAY));
        if (reconciled.changedRows() > 0) {
            sender.sendMessage(Component.text(
                    reconciled.changedRows() + " "
                            + plural(reconciled.changedRows(), "result", "results")
                            + " changed"
                            + " since this search and "
                            + plural(reconciled.changedRows(), "was", "were")
                            + " omitted. Start a new search to refresh totals.",
                    NamedTextColor.YELLOW));
        }

        final Map<Integer, Location> staffTargets = new HashMap<>();
        for (PublicShopListing listing : reconciled.listings()) {
            final RuntimeCatalogueEntry entry = cached.entriesById()
                    .get(listing.candidate().shopId());
            if (entry == null) {
                continue;
            }
            renderListing(sender, entry, listing, staffTargets, selling);
        }
        if (sender instanceof Player player && !staffTargets.isEmpty()) {
            plugin.getShopCommand().cacheAdminTeleportTargets(player, staffTargets);
        }

        final boolean hasMarketplaceListing = reconciled.listings().stream()
                .map(row -> cached.entriesById().get(row.candidate().shopId()))
                .anyMatch(plugin.getPublicCatalogue()::isPublicMarketplaceListing);
        if (hasMarketplaceListing) {
            sender.sendMessage(Component.text("Visit ", NamedTextColor.GRAY)
                    .append(Component.text("/warp shops", NamedTextColor.AQUA)
                            .decorate(TextDecoration.UNDERLINED)
                            .hoverEvent(HoverEvent.showText(Component.text(
                                    "Click to travel to the player marketplace")))
                            .clickEvent(ClickEvent.runCommand("/warp shops")))
                    .append(Component.text(" to browse in person.", NamedTextColor.GRAY)));
        }
        renderNavigation(sender, page);
        sender.sendMessage(Component.empty());
    }

    private void renderListing(
            CommandSender sender,
            RuntimeCatalogueEntry entry,
            PublicShopListing listing,
            Map<Integer, Location> staffTargets, boolean selling
    ) {
        final ItemStack productTemplate = entry.productTemplate();
        final String itemName = HologramTextFormatter.sanitizeItemName(
                plugin.getLanguageManager().getItemNameManager()
                        .getItemName(productTemplate),
                MAX_ITEM_NAME_LENGTH);
        final Component itemNameComponent = TextComponentHelper.withDetailedItemTooltip(
                Component.text(itemName, NamedTextColor.WHITE),
                productTemplate);
        final String ownerName = ownerName(entry.ownerId());
        final String storefrontName = plugin.getPublicCatalogue().profile(entry.ownerId())
                .filter(profile -> !profile.textHidden())
                .map(StorefrontProfile::name)
                .filter(value -> value != null && !value.isBlank())
                .orElse("Shops by " + ownerName);
        final double price = selling ? entry.customerSellPrice() : entry.customerBuyPrice();
        String total = plugin.getEconomy().format(price);
        String each = plugin.getEconomy().format(price / entry.bundleAmount());

        final Component storefront = Component.text(storefrontName, NamedTextColor.AQUA)
                .hoverEvent(HoverEvent.showText(Component.text(
                        "View " + ownerName + "'s storefront profile")))
                .clickEvent(ClickEvent.runCommand(
                        "/" + Config.mainCommandName
                                + " profile shopowner " + entry.ownerId()));
        String variant = entry.variant().summary();
        Component product = variant.isEmpty() ? itemNameComponent
                : itemNameComponent.append(Component.text(" • " + variant, NamedTextColor.LIGHT_PURPLE));
        var lines = selling
                ? ShopSearchListingCard.renderSale(entry.bundleAmount(), product, total, each, storefront, listing.capacity())
                : ShopSearchListingCard.render(entry.bundleAmount(), product, total, each, storefront, listing.stock());
        lines.forEach(sender::sendMessage);

        final Location location = entry.location();
        Component locationLine = Component.text(
                "  Location: " + location.getWorld().getName() + " "
                        + location.getBlockX() + ", " + location.getBlockY() + ", "
                        + location.getBlockZ(),
                NamedTextColor.DARK_GRAY);
        if (sender instanceof Player player && player.hasPermission(Permissions.ADMIN_LIST)) {
            staffTargets.put(entry.shopId(), location);
            locationLine = locationLine
                    .color(NamedTextColor.YELLOW)
                    .hoverEvent(HoverEvent.showText(Component.text(
                            "Staff: click to teleport after a live permission and target check")))
                    .clickEvent(ClickEvent.runCommand(
                            "/" + Config.mainCommandName + " admin teleport " + entry.shopId()));
        }
        sender.sendMessage(locationLine);
    }

    private void renderNavigation(CommandSender sender, ShopSearchPage page) {
        if (page.pageCount() <= 1) {
            return;
        }
        Component navigation = Component.empty();
        final String base = "/" + Config.mainCommandName + " search "
                + page.request().canonicalQuery() + " ";
        if (page.page() > 1) {
            navigation = navigation.append(Component.text("[Previous]", NamedTextColor.AQUA)
                    .clickEvent(ClickEvent.runCommand(base + (page.page() - 1))));
        }
        if (page.page() > 1 && page.page() < page.pageCount()) {
            navigation = navigation.append(Component.space());
        }
        if (page.page() < page.pageCount()) {
            navigation = navigation.append(Component.text("[Next]", NamedTextColor.AQUA)
                    .clickEvent(ClickEvent.runCommand(base + (page.page() + 1))));
        }
        sender.sendMessage(navigation);
    }

    private void renderMaterialSuggestions(CommandSender sender, String[] arguments) {
        if (arguments.length < 2 || !plugin.getPublicCatalogue().isReady()) {
            return;
        }
        final List<String> queryArguments = new java.util.ArrayList<>(
                Arrays.asList(arguments).subList(1, arguments.length));
        boolean selling = queryArguments.getFirst().equalsIgnoreCase("sell");
        if (selling || queryArguments.getFirst().equalsIgnoreCase("buy")) queryArguments.removeFirst();
        if (queryArguments.isEmpty() || queryArguments.stream().anyMatch(arg -> arg.contains(":")
                && !arg.startsWith("minecraft:"))) return;
        if (queryArguments.size() > 1
                && queryArguments.getLast().matches("[1-9][0-9]*")) {
            queryArguments.removeLast();
        }
        final List<ResolvedMaterial> suggestions = plugin.getPublicCatalogue()
                .suggestMaterials(String.join(" ", queryArguments), 3, selling);
        if (suggestions.isEmpty()) {
            return;
        }

        Component line = Component.text("Did you mean: ", NamedTextColor.GRAY);
        for (int index = 0; index < suggestions.size(); index++) {
            final ResolvedMaterial suggestion = suggestions.get(index);
            if (index > 0) {
                line = line.append(Component.text(", ", NamedTextColor.DARK_GRAY));
            }
            line = line.append(Component.text(
                            friendlyMaterial(suggestion), NamedTextColor.AQUA)
                    .hoverEvent(HoverEvent.showText(Component.text(
                            "Search for " + suggestion.canonicalKey())))
                    .clickEvent(ClickEvent.runCommand(
                            "/" + Config.mainCommandName + " search "
                                    + (selling ? "sell " : "") + suggestion.canonicalKey())));
        }
        sender.sendMessage(line);
    }

    private String ownerName(UUID ownerId) {
        final OfflinePlayer owner = Bukkit.getOfflinePlayer(ownerId);
        return owner.getName() == null ? ownerId.toString().substring(0, 8) : owner.getName();
    }

    private static String describe(ShopSearchRequest request) {
        String title = request.held() ? "Exact held item" : request.category() != null
                ? request.category().name().toLowerCase(Locale.ROOT) : friendlyMaterial(request.material());
        return title + request.filterArguments();
    }

    private static String friendlyMaterial(ResolvedMaterial material) {
        final String path = material.canonicalKey().replaceFirst("^minecraft:", "");
        final String[] words = path.split("_");
        final StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (!result.isEmpty()) {
                result.append(' ');
            }
            result.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return result.toString();
    }

    private static String plural(int amount, String singular, String plural) {
        return amount == 1 ? singular : plural;
    }

    private static String viewerKey(CommandSender sender) {
        return sender instanceof Player player
                ? player.getUniqueId().toString()
                : "console:" + sender.getName().toLowerCase(Locale.ROOT);
    }

    private void trimCache() {
        final long now = System.nanoTime();
        cache.entrySet().removeIf(entry -> entry.getValue().expiresAtNanos() <= now);
        long cooldown = TimeUnit.MILLISECONDS.toNanos(Config.storefrontSearchCooldownMillis);
        lastSearchAt.values().removeIf(start -> now - start >= cooldown);
        // Keep at most two catalogue-sized result sets, or 256 smaller queries.
        int rows = cache.values().stream().mapToInt(search -> search.entriesById().size()).sum();
        if (cache.size() <= 256 && rows <= 40_000) return;
        for (var entry : cache.entrySet().stream().sorted(Comparator.comparingLong(
                item -> item.getValue().expiresAtNanos())).toList()) {
            if (cache.size() <= 256 && rows <= 40_000) break;
            if (cache.remove(entry.getKey(), entry.getValue())) rows -= entry.getValue().entriesById().size();
        }
    }

    private record SearchKey(String viewer, String query) {
    }

    private record CachedSearch(
            ShopSearchSnapshot snapshot,
            Map<Integer, RuntimeCatalogueEntry> entriesById,
            long expiresAtNanos,
            SearchRequestGuard.Ticket ticket, ItemStack held
    ) {
    }
}
