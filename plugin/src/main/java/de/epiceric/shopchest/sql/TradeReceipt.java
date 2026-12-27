package de.epiceric.shopchest.sql;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.event.ShopBuySellEvent.Type;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.utils.Utils;
import org.bukkit.entity.Player;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** Immutable server-thread snapshot. No JDBC worker may dereference a shop, player or item. */
public record TradeReceipt(UUID id, int shopId, UUID customer, String customerName, UUID vendor, String vendorName,
                           boolean admin, String world, int x, int y, int z, Action type, int amount, double price,
                           String productName, String product, boolean log) {
    public enum Action { BUY, SELL, CREATE, REFUND }

    public static TradeReceipt fee(Player owner, Shop shop, double price, Action action) {
        if ((action != Action.CREATE && action != Action.REFUND)
                || !owner.getUniqueId().equals(shop.getVendor().getUniqueId())) {
            throw new IllegalArgumentException("Only a shop owner can pay or receive a creation fee");
        }
        var at = shop.getLocation();
        UUID uuid = owner.getUniqueId();
        return new TradeReceipt(UUID.randomUUID(), shop.getID(), uuid, owner.getName(), uuid, owner.getName(),
                shop.getShopType() == Shop.ShopType.ADMIN, at.getWorld().getName(), at.getBlockX(), at.getBlockY(),
                at.getBlockZ(), action, shop.getProduct().getAmount(), price, "",
                Utils.encode(shop.getProduct().getItemStack()), false);
    }

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    public static TradeReceipt capture(ShopChest plugin, Player player, Shop shop, ShopProduct product,
                                       double price, Type type) {
        var at = shop.getLocation();
        UUID owner = shop.getVendor().getUniqueId();
        var name = plugin.getOwnerNames().acquire(owner);
        try {
            return new TradeReceipt(UUID.randomUUID(), shop.getID(), player.getUniqueId(), player.getName(),
                    owner, name.name(), shop.getShopType() == Shop.ShopType.ADMIN, at.getWorld().getName(),
                    at.getBlockX(), at.getBlockY(), at.getBlockZ(), Action.valueOf(type.name()), product.getAmount(), price,
                    product.getLocalizedName(), Utils.encode(product.getItemStack()), Config.enableEconomyLog);
        } finally {
            plugin.getOwnerNames().release(name);
        }
    }

    void appendHistory(Connection connection, String table) throws SQLException {
        if (!log) return;
        String query = "INSERT INTO `" + table + "` (shop_id,timestamp,time,player_name,player_uuid,product_name,"
                + "product,amount,vendor_name,vendor_uuid,admin,world,x,y,z,price,type) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (var ps = connection.prepareStatement(query)) {
            Instant now = Instant.now();
            ps.setInt(1, shopId);
            ps.setString(2, TIMESTAMP.format(now));
            ps.setLong(3, now.toEpochMilli());
            ps.setString(4, customerName);
            ps.setString(5, customer.toString());
            ps.setString(6, productName);
            ps.setString(7, product);
            ps.setInt(8, amount);
            ps.setString(9, vendorName);
            ps.setString(10, vendor.toString());
            ps.setBoolean(11, admin);
            ps.setString(12, world);
            ps.setInt(13, x);
            ps.setInt(14, y);
            ps.setInt(15, z);
            ps.setDouble(16, price);
            ps.setString(17, type.name());
            if (ps.executeUpdate() != 1) throw new SQLException("Trade history row missing");
        }
    }
}
