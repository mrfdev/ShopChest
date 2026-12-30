package de.epiceric.shopchest.menu;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.display.HologramTextFormatter;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.sql.OwnerStatistics;
import de.epiceric.shopchest.utils.Callback;
import de.epiceric.shopchest.utils.Permissions;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** A player can check stock without access to financial history. */
final class ShopMenuDashboard {
    private final ShopChest plugin;
    private final ShopMenuController menus;

    ShopMenuDashboard(ShopChest plugin, ShopMenuController menus) {
        this.plugin = plugin;
        this.menus = menus;
    }

    void open(Player player) {
        var page = menus.page(player, "Owner dashboard");
        page.button(10, Material.CLOCK, "Refresh", List.of("Check loaded shops and recorded trades."), this::open);
        page.button(13, Material.CHEST, "Checking your shops", List.of("Only loaded stock can be checked."),
                viewer -> menus.openOverview(viewer, 1));
        page.button(16, Material.COMPARATOR, "Needs attention", List.of("View shops to restock or clear."),
                menus::openAttention);
        menus.show(player, page);
        menus.loadRows(player, page, rows -> {
            int active = 0, restock = 0, full = 0, unchecked = 0, other = 0, conflicts = 0, normal = 0;
            long bundles = 0;
            for (var row : rows) {
                var shop = row.shop();
                if (shop.getShopType() != Shop.ShopType.NORMAL) continue;
                var stock = row.stock();
                if (stock.state() == ShopMenuStock.State.SHADOWED) {
                    conflicts++;
                    continue;
                }
                normal++;
                if (stock.active(shop.getSellPrice() > 0)) active++;
                if (stock.state() == ShopMenuStock.State.UNCHECKED) unchecked++;
                else if (stock.lowStock(shop.getProduct().getAmount(), Config.lowStockBundles)) restock++;
                else if (stock.blocked() || stock.state() == ShopMenuStock.State.UNAVAILABLE
                        || stock.state() == ShopMenuStock.State.INCOMPATIBLE || stock.state() == ShopMenuStock.State.HELD) other++;
                if (stock.full()) full++;
                if (!stock.blocked()) bundles += stock.completeBundles(shop.getProduct().getAmount());
            }
            page.button(13, Material.CHEST, active + " active / " + normal + " normal shops", List.of(
                    bundles + " complete bundles in loaded shops",
                    unchecked + " unchecked in unloaded chunks",
                    "Active shops can fill at least one trade.",
                    "Click to see individual shop details."), viewer -> menus.openOverview(viewer, 1));
            page.button(16, Material.COMPARATOR, restock + " need restocking • " + full + " full", List.of(
                    "Restock at " + Config.lowStockBundles + " bundles or fewer.",
                    unchecked + " unchecked in unloaded chunks",
                    other + " blocked, unavailable or on hold",
                    conflicts + " conflicting records for staff review", "View shops needing attention."), menus::openAttention);
        });
        if (!player.hasPermission(Permissions.RECENT)) {
            page.item(31, Material.GRAY_DYE, "Statistics unavailable", List.of("Transaction history permission required."));
            return;
        }
        page.button(40, Material.CLOCK, "All recent activity", List.of("Includes your own visits to other shops."),
                viewer -> menus.openRecent(viewer, 1));
        page.item(31, Material.PAPER, "Loading recorded sales", List.of("Normal shops only."));
        int days = Config.ownerStatisticsDays;
        plugin.getShopDatabase().getOwnerStatistics(player.getUniqueId(), days, new Callback<>(plugin) {
            @Override public void onResult(OwnerStatistics report) {
                render(player, page, report, days);
            }

            @Override public void onError(Throwable error) {
                if (menus.isCurrent(player, page))
                    page.item(31, Material.REDSTONE_BLOCK, "Statistics unavailable", List.of("Try refreshing later."));
            }
        });
    }

    private void render(Player player, MenuSession page, OwnerStatistics report, int selected) {
        if (!menus.isCurrent(player, page) || !player.hasPermission(Permissions.RECENT)) {
            if (menus.isCurrent(player, page)) menus.openHome(player);
            return;
        }
        int slot = 19;
        for (int days : report.periods().keySet().stream().sorted().toList()) {
            var summary = report.period(days);
            String label = days == 1 ? "Today" : days + " days";
            page.button(slot, days == selected ? Material.LIME_DYE : Material.PAPER, label, List.of(
                    "Earned " + menus.money(summary.earned().doubleValue()),
                    "Spent " + menus.money(summary.spent().doubleValue()),
                    "Click for purchases, sales and top item."), viewer -> render(viewer, page, report, days));
            slot += 2;
        }
        var totals = report.period(selected);
        page.item(29, Material.EMERALD, "Sales • " + totals.sales(), List.of(
                totals.unitsSold() + " items sold", "Earned " + menus.money(totals.earned().doubleValue())));
        page.item(31, Material.GOLD_INGOT, "Purchases • " + totals.purchases(), List.of(
                totals.unitsBought() + " items bought", "Spent " + menus.money(totals.spent().doubleValue()),
                "Net " + menus.money(totals.earned().subtract(totals.spent()).doubleValue())));
        page.item(33, Material.NAME_TAG, "Best-selling item", totals.bestSellerUnits() == 0
                ? List.of("No sales recorded in this period.")
                : List.of(HologramTextFormatter.sanitizeItemName(totals.bestSeller(), 48),
                        totals.bestSellerUnits() + " units sold", "Grouped by recorded product name."));
        var coverage = new ArrayList<String>();
        if (!Config.enableEconomyLog) coverage.add("Logging is off. Only earlier records appear.");
        if (report.partial()) coverage.add("Partial report. Some records were omitted.");
        if (Config.cleanupEconomyLogDays > 0 && Config.cleanupEconomyLogDays < selected)
            coverage.add("Log retention is shorter than this period.");
        String warning = !Config.enableEconomyLog ? "Logging off • " : !coverage.isEmpty() ? "Partial • " : "";
        coverage.add("Today is still in progress (server time).");
        coverage.add("Missing or deleted logs leave gaps.");
        page.item(38, Material.WRITABLE_BOOK,
                warning + (selected == 1 ? "Today so far" : selected + " days including today"), coverage);
    }
}
