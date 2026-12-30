package de.epiceric.shopchest.sql;

import org.bukkit.Location;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Set;

/** Immutable physical container snapshot for JDBC. A single block is its own partner. */
record ShopSite(String world, int x, int y, int z, int otherX, int otherZ) {
    // Paper resolves worlds by name. A legacy row still occupies its site even when its item cannot load.
    static final String MATCH = "LOWER(existing_shop.world)=LOWER(?) AND existing_shop.y=? AND "
            + "((existing_shop.x=? AND existing_shop.z=?) OR (existing_shop.x=? AND existing_shop.z=?))";

    ShopSite {
        if (world == null || world.isBlank() || Math.abs((long) x - otherX) + Math.abs((long) z - otherZ) > 1) {
            throw new IllegalArgumentException("Invalid shop site");
        }
    }

    static ShopSite single(Database.PersistedShopRow row) {
        return new ShopSite(row.world(), row.x(), row.y(), row.z(), row.x(), row.z());
    }

    static ShopSite capture(Location at, Set<Location> blocks) {
        Location anchor = new Location(at.getWorld(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
        if (!blocks.contains(anchor) || blocks.size() > 2) throw new IllegalArgumentException("Invalid shop blocks");
        Location other = blocks.stream().filter(block -> !block.equals(anchor)).findFirst().orElse(anchor);
        if (other.getWorld() != at.getWorld() || other.getBlockY() != at.getBlockY()) {
            throw new IllegalArgumentException("Shop blocks are in different worlds or at different heights");
        }
        return new ShopSite(at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(),
                other.getBlockX(), other.getBlockZ());
    }

    boolean anchoredAt(String name, int blockX, int blockY, int blockZ) {
        return world.equals(name) && x == blockX && y == blockY && z == blockZ;
    }

    boolean occupied(Connection db, String table) throws SQLException {
        try (var ps = db.prepareStatement("SELECT 1 FROM `" + table + "` existing_shop WHERE " + MATCH + " LIMIT 1")) {
            bind(ps, 1);
            try (var rows = ps.executeQuery()) {
                return rows.next();
            }
        }
    }

    void bind(PreparedStatement ps, int first) throws SQLException {
        ps.setString(first, world);
        ps.setInt(first + 1, y);
        ps.setInt(first + 2, x);
        ps.setInt(first + 3, z);
        ps.setInt(first + 4, otherX);
        ps.setInt(first + 5, otherZ);
    }
}
