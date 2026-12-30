package de.epiceric.shopchest.listeners;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.config.Placeholder;
import de.epiceric.shopchest.event.ShopCreateEvent;
import de.epiceric.shopchest.event.ShopRemoveEvent;
import de.epiceric.shopchest.language.Message;
import de.epiceric.shopchest.language.Replacement;
import de.epiceric.shopchest.language.ShopMessages;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopContainer;
import de.epiceric.shopchest.shop.ShopTerms;
import de.epiceric.shopchest.sql.Database;
import de.epiceric.shopchest.sql.TradeReceipt;
import de.epiceric.shopchest.trade.TradeSettlement;
import de.epiceric.shopchest.trade.TradeSettlement.Result;
import de.epiceric.shopchest.utils.Callback;
import de.epiceric.shopchest.utils.Permissions;
import de.epiceric.shopchest.utils.Utils;
import fr.xephi.authme.api.v3.AuthMeApi;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static de.epiceric.shopchest.sql.TradeReceipt.Action.*;
import static de.epiceric.shopchest.trade.TradeSettlement.Status.*;

/** The only creation charge and owner refund paths. All callbacks here run on the server thread. */
final class ShopFees {
    private final ShopChest plugin;
    private final Map<UUID, Creation> pending = new HashMap<>();

    ShopFees(ShopChest plugin) { this.plugin = plugin; }

    void invalidate(UUID owner) { pending.remove(owner); }
    void invalidateAll() { pending.clear(); }

    private static double price(Shop shop) {
        return shop.getShopType() == Shop.ShopType.ADMIN ? Config.shopCreationPriceAdmin : Config.shopCreationPriceNormal;
    }

    static boolean current(ShopChest plugin, Economy vault, Database db) {
        return plugin.isEnabled() && db.isInitialized() && db == plugin.getShopDatabase()
                && vault != null && vault.isEnabled() && vault == plugin.getServer().getServicesManager().load(Economy.class);
    }

    void create(Player owner, Shop shop) {
        if (pending.containsKey(owner.getUniqueId())) return;
        double fee = price(shop);
        if (!Double.isFinite(fee) || fee < 0 || !current(plugin, plugin.getEconomy(), plugin.getShopDatabase())) {
            error(plugin, owner, "Shop creation is unavailable");
            return;
        }
        Creation request = new Creation(owner, shop, fee);
        if (request.inventory == null || !request.completeContainer()) {
            error(plugin, owner, "Shop container is unavailable");
            return;
        }
        if (shop.getShopType() == Shop.ShopType.NORMAL && !Utils.acceptsProduct(request.inventory, request.item)) {
            error(plugin, owner, Utils.SHULKER_SHOP_HINT);
            return;
        }
        // Competing players can click opposite halves while the first SQL check is in flight.
        if (pending.values().stream().anyMatch(other -> other.blocks.stream().anyMatch(request.blocks::contains))) {
            error(plugin, owner, "Shop creation is already in progress here");
            return;
        }
        pending.put(owner.getUniqueId(), request);
        request.start();
    }

    private final class Creation {
        final Player owner;
        final Shop shop;
        final Location at;
        final Set<Location> blocks;
        final Inventory inventory;
        final ShopTerms terms;
        final ItemStack item;
        final double fee;
        final TradeReceipt charge;
        final Database db = plugin.getShopDatabase();
        final Economy vault = plugin.getEconomy();
        final long started = System.nanoTime();
        boolean consumed;

        Creation(Player owner, Shop shop, double fee) {
            this.owner = owner;
            this.shop = shop;
            at = shop.getLocation().clone();
            ShopContainer container = shop.getContainer();
            blocks = container == null ? Set.of() : container.getLocations();
            inventory = container == null ? null : container.getInventory();
            terms = ShopTerms.from(shop);
            item = shop.getProduct().getItemStack().clone();
            this.fee = fee;
            charge = fee == 0 ? null : TradeReceipt.fee(owner, shop, fee, CREATE);
        }

        private boolean completeContainer() {
            if (!blocks.contains(at) || blocks.stream().anyMatch(block -> !block.getWorld().isChunkLoaded(
                    block.getBlockX() >> 4, block.getBlockZ() >> 4))) return false;
            if (at.getBlock().getBlockData() instanceof Chest chest) {
                return blocks.size() == (chest.getType() == Chest.Type.SINGLE ? 1 : 2);
            }
            return blocks.size() == 1;
        }

        void start() {
            try {
                db.prepareCreation(at, blocks, charge, new Callback<Database.CreationCheck>(plugin) {
                    @Override public void onResult(Database.CreationCheck check) {
                        if (consumed) return;
                        consumed = true;
                        if (check == Database.CreationCheck.READY) {
                            proceed();
                            return;
                        }
                        boolean active = pending.get(owner.getUniqueId()) == Creation.this;
                        clear();
                        if (!active || !owner.isOnline()) return;
                        if (check == Database.CreationCheck.OCCUPIED) {
                            owner.sendMessage(plugin.getLanguageManager().getMessageRegistry()
                                    .getMessage(Message.CHEST_ALREADY_SHOP));
                        } else {
                            error(plugin, owner, "Shop site or account already held");
                        }
                    }
                    @Override public void onError(Throwable cause) {
                        if (consumed) return;
                        consumed = true;
                        failed(cause);
                    }
                });
            } catch (RuntimeException cause) {
                failed(cause);
            }
        }

        boolean valid() {
            if (pending.get(owner.getUniqueId()) != this || System.nanoTime() - started > 10_000_000_000L
                    || !current(plugin, vault, db) || !owner.isOnline() || owner.isDead()
                    || !at.isWorldLoaded() || owner.getWorld() != at.getWorld()
                    || owner.getLocation().distanceSquared(at) > 64 || !at.equals(shop.getLocation())
                    || !at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)
                    || price(shop) != fee || !terms.equals(ShopTerms.from(shop))
                    || !item.equals(shop.getProduct().getItemStack()) || shop.hasId()
                    || !Utils.hasPermissionToCreateShop(owner, item, terms.buyPrice() > 0, terms.sellPrice() > 0)
                    || (shop.getShopType() == Shop.ShopType.ADMIN && !owner.hasPermission(Permissions.CREATE_ADMIN))
                    || (Config.enableAuthMeIntegration && plugin.hasAuthMe()
                        && !AuthMeApi.getInstance().isAuthenticated(owner))) return false;
            var shops = plugin.getShopUtils();
            int limit = shops.getShopLimit(owner);
            if (shop.getShopType() != Shop.ShopType.ADMIN && limit != -1 && shops.getShopAmount(owner) >= limit) return false;
            var container = ShopContainer.resolve(plugin, at.getBlock());
            if (container == null || !blocks.equals(container.getLocations()) || !completeContainer()
                    || !container.hasDisplaySpace()) return false;
            Inventory currentInventory = container.getInventory();
            return ShopInteractListener.sameInventory(inventory, currentInventory)
                    && (shop.getShopType() == Shop.ShopType.ADMIN || Utils.acceptsProduct(currentInventory, item))
                    && container.getLocations().stream().noneMatch(shops::isShop);
        }

        void proceed() {
            try {
                if (!valid()) {
                    cancel(new Result(FAILED, "creation-stale"));
                    return;
                }
                var event = new ShopCreateEvent(owner, shop, fee);
                Bukkit.getPluginManager().callEvent(event);
                if (event.isCancelled() && !owner.hasPermission(Permissions.CREATE_PROTECTED)) {
                    cancel(new Result(FAILED, "creation-veto"));
                    return;
                }
                if (!valid() || !shop.create(true)) {
                    cancel(new Result(FAILED, "creation-container"));
                    return;
                }
                if (charge != null) {
                    Result result = TradeSettlement.chargeCreation(vault, owner, charge.world(), fee, this::valid);
                    if (result.status() != FINALIZED) {
                        cancel(result);
                        return;
                    }
                }
                ShopContainer.rememberVerticalDisplayFacing(plugin, at.getBlock(), owner.getFacing().getOppositeFace());
                plugin.getShopUtils().createShop(shop, charge, new Callback<Integer>(plugin) {
                    @Override public void onResult(Integer id) {
                        clear();
                        if (!owner.isOnline()) return;
                        var messages = plugin.getLanguageManager().getMessageRegistry();
                        boolean admin = shop.getShopType() == Shop.ShopType.ADMIN;
                        owner.sendMessage(messages.getMessage(admin ? Message.ADMIN_SHOP_CREATED : Message.SHOP_CREATED,
                                new Replacement(Placeholder.CREATION_PRICE, fee)));
                        owner.sendMessage(ShopMessages.terms(messages, terms, shop.getProduct().getLocalizedName()));
                        if (!admin) owner.sendMessage(messages.getMessage(ShopMessages.stockHint(terms)));
                    }
                    @Override public void onError(Throwable cause) { failed(cause); }
                });
            } catch (RuntimeException | LinkageError cause) {
                failed(cause);
            }
        }

        private void clear() { pending.remove(owner.getUniqueId(), this); }

        private void cancel(Result outcome) {
            shop.removeHologram();
            shop.removeItem();
            Runnable acknowledge = () -> {
                clear();
                if (!owner.isOnline()) return;
                if (outcome.stage().equals("creation-veto")) {
                    owner.sendMessage(plugin.getLanguageManager().getMessageRegistry()
                            .getMessage(Message.NO_PERMISSION_CREATE_PROTECTED));
                } else if (outcome.status() != REVIEW) {
                    error(plugin, owner, outcome.status() == REFUNDED ? "Creation fee refunded" : "Shop creation cancelled");
                }
            };
            // A retry prompted by this message must not race an uncommitted release of the site.
            if (charge == null) acknowledge.run();
            else finish(plugin, owner, db, charge, outcome, acknowledge, this::clear);
        }

        private void failed(Throwable failure) {
            clear();
            problem(plugin, owner, charge, failure);
            plugin.getShopUtils().discardUnsavedShop(shop);
            if (!shop.hasId()) {
                shop.removeItem();
                shop.removeHologram();
            }
        }
    }

    static boolean mayRemove(Player player, Shop shop) {
        return shop.getShopType() == Shop.ShopType.ADMIN ? player.hasPermission(Permissions.REMOVE_ADMIN)
                : player.getUniqueId().equals(shop.getVendor().getUniqueId()) || player.hasPermission(Permissions.REMOVE_OTHER);
    }

    private static boolean removable(ShopChest plugin, Player player, Shop shop) {
        return shop.hasId() && !plugin.isShopBusy(shop) && plugin.getShopDatabase().isInitialized()
                && plugin.getShopUtils().getShop(shop.getLocation()) == shop && mayRemove(player, shop)
                && player.isOnline() && !player.isDead() && player.getWorld() == shop.getLocation().getWorld()
                && player.getLocation().distanceSquared(shop.getLocation()) <= 64
                && (!Config.enableAuthMeIntegration || !plugin.hasAuthMe() || AuthMeApi.getInstance().isAuthenticated(player));
    }

    static void remove(ShopChest plugin, Player player, Shop shop) {
        var shops = plugin.getShopUtils();
        if (!removable(plugin, player, shop)) {
            error(plugin, player, "Shop is unavailable or still saving");
            return;
        }
        var event = new ShopRemoveEvent(player, shop);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled() || !removable(plugin, player, shop)) return;
        var messages = plugin.getLanguageManager().getMessageRegistry();
        double amount = price(shop);
        if (!Config.refundShopCreation || !(amount > 0) || !player.getUniqueId().equals(shop.getVendor().getUniqueId())) {
            shops.retireShop(shop, null, new Callback<Void>(plugin) {
                @Override public void onResult(Void ignored) {
                    if (player.isOnline()) player.sendMessage(messages.getMessage(Message.SHOP_REMOVED));
                }
                @Override public void onError(Throwable cause) { problem(plugin, player, null, cause); }
            });
            return;
        }
        TradeReceipt refund = TradeReceipt.fee(player, shop, amount, REFUND);
        var db = plugin.getShopDatabase();
        var vault = plugin.getEconomy();
        // SQL commits the conditional delete and refund obligation together. Only the winner may pay.
        shops.retireShop(shop, refund, new Callback<Void>(plugin) {
            @Override public void onResult(Void ignored) {
                Result result;
                try {
                    result = current(plugin, vault, db)
                            ? TradeSettlement.refundRemoval(vault, Bukkit.getOfflinePlayer(refund.customer()), refund.world(), amount)
                            : new Result(REVIEW, "removal-provider");
                } catch (RuntimeException | LinkageError failure) {
                    plugin.debug(failure);
                    result = new Result(REVIEW, "removal-exception");
                }
                boolean paid = result.status() == REFUNDED;
                finish(plugin, player, db, refund, result, () -> {
                    if (paid && player.isOnline()) {
                        player.sendMessage(messages.getMessage(Message.SHOP_REMOVED_REFUND,
                                new Replacement(Placeholder.CREATION_PRICE, refund.price())));
                    }
                }, () -> {});
            }
            @Override public void onError(Throwable cause) { problem(plugin, player, refund, cause); }
        });
    }

    private static void finish(ShopChest plugin, Player owner, Database db, TradeReceipt receipt,
                               Result result, Runnable committed, Runnable failed) {
        if (result.status() == REVIEW) problem(plugin, owner, receipt, null);
        Callback<Void> completion = new Callback<>(plugin) {
            @Override public void onResult(Void ignored) { committed.run(); }
            @Override public void onError(Throwable cause) {
                failed.run();
                problem(plugin, owner, receipt, cause);
            }
        };
        try {
            db.finishTrade(receipt, result, completion);
        } catch (RuntimeException cause) {
            completion.onError(cause);
        }
    }

    private static void problem(ShopChest plugin, Player owner, TradeReceipt receipt, Throwable cause) {
        if (cause != null) plugin.debug(cause);
        String reference = receipt == null ? "shop storage" : "shop payment " + receipt.id();
        plugin.getLogger().severe("Verify " + reference + " and the shop record before any retry or refund.");
        error(plugin, owner, "Ask staff to verify " + reference);
    }

    private static void error(ShopChest plugin, Player owner, String reason) {
        if (owner.isOnline()) owner.sendMessage(plugin.getLanguageManager().getMessageRegistry()
                .getMessage(Message.ERROR_OCCURRED, new Replacement(Placeholder.ERROR, reason)));
    }
}
