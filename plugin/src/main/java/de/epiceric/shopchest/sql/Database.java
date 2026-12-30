package de.epiceric.shopchest.sql;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.event.ShopBuySellEvent;
import de.epiceric.shopchest.event.ShopBuySellEvent.Type;
import de.epiceric.shopchest.shop.Shop;
import de.epiceric.shopchest.shop.Shop.ShopType;
import de.epiceric.shopchest.shop.ShopProduct;
import de.epiceric.shopchest.shop.ShopTerms;
import de.epiceric.shopchest.trade.TradeSettlement;
import de.epiceric.shopchest.utils.Callback;
import de.epiceric.shopchest.utils.Utils;

public abstract class Database {
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    private volatile boolean initialized;
    private volatile JdbcTradeJournal tradeJournal;
    private final PendingShopMoves pendingShopMoves = new PendingShopMoves();

    String tableShops;
    String tableLogs;
    String tableLogouts;
    String tableFields;

    ShopChest plugin;
    volatile HikariDataSource dataSource;

    protected Database(ShopChest plugin) {
        this.plugin = plugin;
    }

    abstract HikariDataSource getDataSource();

    abstract String getQueryCreateTableShops();

    abstract String getQueryCreateTableLog();

    abstract String getQueryCreateTableLogout();

    abstract String getQueryCreateTableFields();

    abstract String getQueryGetTable();

    private int getDatabaseVersion() throws SQLException {
        try (Connection con = dataSource.getConnection()) {
            try (Statement s = con.createStatement()) {
                ResultSet rs = s.executeQuery("SELECT value FROM " + tableFields + " WHERE field='version'");
                if (rs.next()) {
                    return rs.getInt("value");
                }
            }
        }
        return 0;
    }

    private void setDatabaseVersion(int version) throws SQLException {
        String queryUpdateVersion = "REPLACE INTO " + tableFields + " VALUES ('version', ?)";
        try (Connection con = dataSource.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement(queryUpdateVersion)) {
                ps.setInt(1, version);
                ps.executeUpdate();
            }
        }
    }

    /** Schema 3 is additive. A row predating timestamp capture must keep an unknown age. */
    static void ensureShopCreationTime(Connection connection, String table) throws SQLException {
        if (!table.matches("[a-zA-Z0-9_-]+")) throw new IllegalArgumentException("Invalid shop table");
        try (var query = connection.createStatement()) {
            try (var rows = query.executeQuery("SELECT * FROM `" + table + "` WHERE 1=0")) {
                var metadata = rows.getMetaData();
                for (int i = 1; i <= metadata.getColumnCount(); i++)
                    if (metadata.getColumnName(i).equalsIgnoreCase("created_ms")) return;
            }
            query.executeUpdate("ALTER TABLE `" + table + "` ADD COLUMN created_ms BIGINT NULL");
        }
    }

    private boolean update() throws SQLException {
        String queryGetTable = getQueryGetTable();

        try (Connection con = dataSource.getConnection()) {
            boolean needsUpdate1 = false; // update "shop_log" to "economy_logs" and update "shops" with prefixes
            boolean needsUpdate2 = false; // create field table and set database version

            try (PreparedStatement ps = con.prepareStatement(queryGetTable)) {
                ps.setString(1, "shop_log");
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    needsUpdate1 = true;
                }
            }

            try (PreparedStatement ps = con.prepareStatement(queryGetTable)) {
                ps.setString(1, tableFields);
                ResultSet rs = ps.executeQuery();
                if (!rs.next()) {
                    needsUpdate2 = true;
                }
            }

            if (needsUpdate1) {
                String queryRenameTableLogouts = "ALTER TABLE player_logout RENAME TO " + tableLogouts;
                String queryRenameTableLogs = "ALTER TABLE shop_log RENAME TO backup_shop_log"; // for backup
                String queryRenameTableShops = "ALTER TABLE shops RENAME TO backup_shops"; // for backup

                plugin.getLogger().info("Updating database... (#1)");

                // Rename logout table
                try (Statement s = con.createStatement()) {
                    s.executeUpdate(queryRenameTableLogouts);
                }

                // Backup shops table
                try (Statement s = con.createStatement()) {
                    s.executeUpdate(queryRenameTableShops);
                }

                // Backup log table
                try (Statement s = con.createStatement()) {
                    s.executeUpdate(queryRenameTableLogs);
                }

                // Create new shops table
                try (Statement s = con.createStatement()) {
                    s.executeUpdate(getQueryCreateTableShops());
                }

                // Create new log table
                try (Statement s = con.createStatement()) {
                    s.executeUpdate(getQueryCreateTableLog());
                }

                // Convert shop table
                try (Statement s = con.createStatement()) {
                    ResultSet rs = s.executeQuery("SELECT id,product FROM backup_shops");
                    while (rs.next()) {
                        ItemStack is = Utils.decode(rs.getString("product"));
                        int amount = is.getAmount();
                        is.setAmount(1);
                        String product = Utils.encode(is);
                        
                        String insertQuery = "INSERT INTO " + tableShops
                                + " (id,vendor,product,amount,world,x,y,z,buyprice,sellprice,shoptype)"
                                + " SELECT id,vendor,?,?,world,x,y,z,buyprice,sellprice,shoptype FROM backup_shops WHERE id = ?";
                        try (PreparedStatement ps = con.prepareStatement(insertQuery)) {
                            ps.setString(1, product);
                            ps.setInt(2, amount);
                            ps.setInt(3, rs.getInt("id"));
                            ps.executeUpdate();
                        }
                    }
                }

                // Convert log table
                try (Statement s = con.createStatement()) {
                    ResultSet rs = s.executeQuery("SELECT id,timestamp,executor,product,vendor FROM backup_shop_log");
                    while (rs.next()) {
                        String timestamp = rs.getString("timestamp");
                        long time = 0L;

                        try {
                            time = dateFormat.parse(timestamp).getTime();
                        } catch (ParseException e) {
                            plugin.debug("Failed to parse timestamp '" + timestamp + "': Time is set to 0");
                            plugin.debug(e);
                        }

                        String player = rs.getString("executor");
                        String playerUuid = player.substring(0, 36);
                        String playerName = player.substring(38, player.length() - 1);

                        String oldProduct = rs.getString("product");
                        String product = oldProduct.split(" x ")[1];
                        int amount = Integer.valueOf(oldProduct.split(" x ")[0]);

                        String vendor = rs.getString("vendor");
                        String vendorUuid = vendor.substring(0, 36);
                        String vendorName = vendor.substring(38).replaceAll("\\)( \\(ADMIN\\))?", "");
                        boolean admin = vendor.endsWith("(ADMIN)");
                        
                        String insertQuery = "INSERT INTO " + tableLogs + " SELECT id,-1,timestamp,?,?,?,?,'Unknown',?,?,?,?,world,x,y,z,price,type FROM backup_shop_log WHERE id = ?";
                        try (PreparedStatement ps = con.prepareStatement(insertQuery)) {
                            ps.setLong(1, time);
                            ps.setString(2, playerName);
                            ps.setString(3, playerUuid);
                            ps.setString(4, product);
                            ps.setInt(5, amount);
                            ps.setString(6, vendorName);
                            ps.setString(7, vendorUuid);
                            ps.setBoolean(8, admin);
                            ps.setInt(9, rs.getInt("id"));
                            ps.executeUpdate();
                        }
                    }
                }
            }

            if (needsUpdate2) {
                plugin.getLogger().info("Updating database... (#2)");

                // Create fields table
                try (Statement s = con.createStatement()) {
                    s.executeUpdate(getQueryCreateTableFields());
                }

                setDatabaseVersion(2);
            }
            
            int databaseVersion = getDatabaseVersion();

            if (databaseVersion < 3) {
                try (var statement = con.createStatement()) {
                    statement.executeUpdate(getQueryCreateTableShops());
                }
                ensureShopCreationTime(con, tableShops);
                setDatabaseVersion(3);
            }

            int newDatabaseVersion = getDatabaseVersion();
            return needsUpdate1 || needsUpdate2 || newDatabaseVersion > databaseVersion;
        }
    }

    /**
     * <p>(Re-)Connects to the the database and initializes it.</p>
     * 
     * All tables are created if necessary and if the database
     * structure has to be updated, that is done as well.
     * 
     * @param callback Callback that - if succeeded - returns the amount of shops
     *                 that were found (as {@code int})
     */
    public void connect(final Callback<Integer> callback) {
        if (!Config.databaseTablePrefix.matches("^([a-zA-Z0-9\\-\\_]+)?$")) {
            // Only letters, numbers dashes and underscores are allowed
            plugin.getLogger().severe("Database table prefix contains illegal letters, using 'shopchest_' prefix.");
            Config.databaseTablePrefix = "shopchest_";
        }

        this.tradeJournal = new JdbcTradeJournal(Config.databaseTablePrefix);
        this.tableShops = Config.databaseTablePrefix + "shops";
        this.tableLogs = Config.databaseTablePrefix + "economy_logs";
        this.tableLogouts = Config.databaseTablePrefix + "player_logouts";
        this.tableFields = Config.databaseTablePrefix + "fields";

        new BukkitRunnable() {
            @Override
            public void run() {
                disconnect();

                try {
                    dataSource = getDataSource();
                } catch (Exception e) {
                    if (callback != null) callback.callSyncError(e);
                    plugin.debug(e);
                    return;
                }

                if (dataSource == null) {
                    Exception e = new IllegalStateException("Data source is null");
                    if (callback != null) callback.callSyncError(e);
                    plugin.debug(e);
                    return;
                }

                try (Connection con = dataSource.getConnection()) {
                    // Update database structure if necessary
                    if (update()) {
                        plugin.getLogger().info("Updating database finished");
                    }

                    // Create shop table
                    try (Statement s = con.createStatement()) {
                        s.executeUpdate(getQueryCreateTableShops());
                    }

                    // Create log table
                    try (Statement s = con.createStatement()) {
                        s.executeUpdate(getQueryCreateTableLog());
                    }

                    try {
                        OwnerStatistics.ensureIndexes(con, tableLogs, Database.this instanceof SQLite);
                    } catch (SQLException failure) {
                        plugin.getLogger().warning("Economy history indexes could not be created. Reports may run slowly.");
                        plugin.debug(failure);
                    }

                    // Create logout table
                    try (Statement s = con.createStatement()) {
                        s.executeUpdate(getQueryCreateTableLogout());
                    }

                    // Create fields table
                    try (Statement s = con.createStatement()) {
                        s.executeUpdate(getQueryCreateTableFields());
                    }

                    // Storefront data is intentionally isolated from authoritative shop rows.
                    JdbcStorefrontRepository.initialize(con, Config.databaseTablePrefix);
                    JdbcAdvertisingRepository.initialize(con, Config.databaseTablePrefix);

                    int held = tradeJournal.initialize(con);
                    if (held > 0) {
                        plugin.getLogger().warning("Unresolved trades requiring manual review: " + held
                                + ". Affected shops and accounts remain held. See the trade recovery guide.");
                    }

                    // Clean up economy log
                    if (Config.cleanupEconomyLogDays > 0) {
                        cleanUpEconomy(false);
                    }

                    // Count shops entries in database
                    try (Statement s = con.createStatement()) {
                        ResultSet rs = s.executeQuery("SELECT COUNT(id) FROM " + tableShops);
                        if (rs.next()) {
                            int count = rs.getInt(1);
                            initialized = true;
                            
                            plugin.debug("Initialized database with " + count + " entries");

                            if (callback != null) {
                                callback.callSyncResult(count);
                            }
                        } else {
                            throw new SQLException("Count result set has no entries");
                        }
                    }
                } catch (SQLException e) {
                    if (callback != null) {
                        callback.callSyncError(e);
                    }
                    
                    plugin.getLogger().severe("Failed to initialize or connect to database");
                    plugin.debug("Failed to initialize or connect to database");
                    plugin.debug(e);
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    /**
     * Remove a shop from the database
     *
     * @param shop     Shop to remove
     * @param callback Callback that - if succeeded - returns {@code null}
     */
    public void removeShop(final Shop shop, final Callback<Void> callback) {
        int id = shop.getID();
        var journal = tradeJournal;
        executeAsync(con -> {
            journal.deleteUnheld(con, id);
            return null;
        }, new Callback<Void>(plugin) {
            @Override public void onResult(Void ignored) {
                if (callback != null) callback.onResult(null);
            }
            @Override public void onError(Throwable error) {
                plugin.getLogger().severe("Could not remove shop #" + id + ". Verify the row and journal before retrying.");
                if (callback != null) callback.onError(error);
            }
        });
    }

    public boolean isShopHeld(int shopId) {
        var journal = tradeJournal;
        return journal != null && journal.isHeld(shopId);
    }

    /**
     * Get shop amounts for each player
     * 
     * @param callback Callback that returns a map of each player's shop amount
     */
    public void getShopAmounts(final Callback<Map<UUID, Integer>> callback) {
        new BukkitRunnable(){
            @Override
            public void run() {
                try (Connection con = dataSource.getConnection();
                        Statement s = con.createStatement()) {
                    ResultSet rs = s.executeQuery("SELECT vendor, COUNT(*) AS count FROM " + tableShops + " WHERE shoptype = 'NORMAL' GROUP BY vendor");

                    plugin.debug("Getting shop amounts from database");

                    Map<UUID, Integer> result = new HashMap<>();
                    while (rs.next()) {
                        UUID uuid = UUID.fromString(rs.getString("vendor"));
                        result.put(uuid, rs.getInt("count"));
                    }

                    if (callback != null) {
                        callback.callSyncResult(result);
                    }
                } catch (SQLException ex) {
                    if (callback != null) {
                        callback.callSyncError(ex);
                    }

                    plugin.getLogger().severe("Failed to get shop amounts from database");
                    plugin.debug("Failed to get shop amounts from database");
                    plugin.debug(ex);
                }        
            }
        }.runTaskAsynchronously(plugin);
    }

    /**
     * Get all shops of a player, including admin shops
     * 
     * @param callback Callback that returns a set of shops of the given player
     */
    public void getShops(UUID playerUuid, final Callback<Collection<Shop>> callback) {
        new BukkitRunnable(){
            @Override
            public void run() {
                try (Connection con = dataSource.getConnection();
                        PreparedStatement ps = con.prepareStatement("SELECT * FROM " + tableShops + " WHERE vendor = ?")) {
                    ps.setString(1, playerUuid.toString());
                    ResultSet rs = ps.executeQuery();

                    plugin.debug("Getting a player's shops from database");

                    List<PersistedShopRow> rows = new ArrayList<>();
                    while (rs.next()) {
                        int id = rs.getInt("id");

                        plugin.debug("Getting Shop... (#" + id + ")");
                        rows.add(new PersistedShopRow(
                                id,
                                rs.getString("vendor"),
                                rs.getString("product"),
                                rs.getInt("amount"),
                                rs.getString("world"),
                                rs.getInt("x"),
                                rs.getInt("y"),
                                rs.getInt("z"),
                                rs.getDouble("buyprice"),
                                rs.getDouble("sellprice"),
                                rs.getString("shoptype")));
                    }

                    if (callback != null) {
                        hydrateShopsOnServerThread(rows, callback);
                    }
                } catch (SQLException ex) {
                    if (callback != null) {
                        callback.callSyncError(ex);
                    }

                    plugin.getLogger().severe("Failed to get player's shops from database");
                    plugin.debug("Failed to get player's shops from database");
                    plugin.debug(ex);
                }        
            }
        }.runTaskAsynchronously(plugin);
    }

    /**
     * Reads every persisted shop without parsing Bukkit-backed values.
     *
     * <p>This projection is used by the dry-run administrator audit. It is
     * intentionally a SELECT-only operation so malformed rows remain visible
     * and no audit can mutate live data.</p>
     *
     * @param callback callback receiving an immutable, ID-ordered snapshot
     */
    public void getShopAuditRecords(final Callback<List<ShopAuditRecord>> callback) {
        new BukkitRunnable() {
            @Override
            public void run() {
                final HikariDataSource auditDataSource = dataSource;
                if (auditDataSource == null || auditDataSource.isClosed()) {
                    final IllegalStateException exception = new IllegalStateException(
                            "Shop database is not currently available");
                    if (callback != null) {
                        callback.callSyncError(exception);
                    }
                    return;
                }
                try (Connection connection = auditDataSource.getConnection()) {
                    final List<ShopAuditRecord> records = queryShopAuditRecords(
                            connection,
                            tableShops);
                    if (callback != null) {
                        callback.callSyncResult(records);
                    }
                } catch (SQLException | RuntimeException exception) {
                    if (callback != null) {
                        callback.callSyncError(exception);
                    }
                    plugin.getLogger().severe("Failed to read shops for the administrator audit");
                    plugin.debug(exception);
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    static List<ShopAuditRecord> queryShopAuditRecords(
            Connection connection,
            String shopsTable
    ) throws SQLException {
        final String query = "SELECT id,vendor,product,amount,world,x,y,z,"
                + "buyprice,sellprice,shoptype,created_ms FROM " + shopsTable + " ORDER BY id";
        final List<ShopAuditRecord> records = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(query);
                ResultSet resultSet = statement.executeQuery()) {
            long rowNumber = 0;
            while (resultSet.next()) {
                records.add(new ShopAuditRecord(
                        ++rowNumber,
                        resultSet.getString("id"),
                        resultSet.getString("vendor"),
                        resultSet.getString("product"),
                        resultSet.getString("amount"),
                        resultSet.getString("world"),
                        resultSet.getString("x"),
                        resultSet.getString("y"),
                        resultSet.getString("z"),
                        resultSet.getString("buyprice"),
                        resultSet.getString("sellprice"),
                        resultSet.getString("shoptype"),
                        creationTime(resultSet.getString("created_ms"))));
            }
        }
        return List.copyOf(records);
    }

    private static Long creationTime(String raw) {
        if (raw == null || raw.length() > 19) return null;
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException malformed) {
            return null;
        }
    }

    private void hydrateShopsOnServerThread(
            List<PersistedShopRow> rows,
            Callback<Collection<Shop>> callback
    ) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                final Set<Shop> result = new HashSet<>();
                for (PersistedShopRow row : rows) {
                    plugin.debug("Initializing new shop... (#" + row.id() + ")");

                    final World world = plugin.getServer().getWorld(row.world());
                    final Location location = new Location(
                            world,
                            row.x(),
                            row.y(),
                            row.z());
                    final OfflinePlayer vendor = Bukkit.getOfflinePlayer(
                            UUID.fromString(row.vendor()));
                    final ItemStack itemStack = Utils.decode(row.product());
                    final ShopProduct product = new ShopProduct(itemStack, row.amount());
                    final ShopType shopType = ShopType.valueOf(row.shopType());

                    result.add(new Shop(
                            row.id(),
                            plugin,
                            vendor,
                            product,
                            location,
                            row.buyPrice(),
                            row.sellPrice(),
                            shopType));
                }
                callback.onResult(Set.copyOf(result));
            } catch (RuntimeException exception) {
                plugin.getLogger().severe("Failed to initialize persisted shops on the server thread");
                plugin.debug(exception);
                callback.onError(exception);
            }
        });
    }

    record PersistedShopRow(
            int id,
            String vendor,
            String product,
            int amount,
            String world,
            int x,
            int y,
            int z,
            double buyPrice,
            double sellPrice,
            String shopType
    ) {
    }

    record ChunkQueryCoordinate(String world, int x, int z) {
    }

    /**
     * Get all shops from the database that are located in the given chunks
     * 
     * @param chunks Shops in these chunks are retrieved
     * @param callback Callback that returns an immutable collection of shops if succeeded
     */
    public void getShopsInChunks(final Chunk[] chunks, final Callback<Collection<Shop>> callback) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> getShopsInChunks(chunks, callback));
            return;
        }

        final List<ChunkQueryCoordinate> chunkCoordinates = new ArrayList<>(chunks.length);
        for (Chunk chunk : chunks) {
            if (chunk != null) {
                chunkCoordinates.add(new ChunkQueryCoordinate(
                        chunk.getWorld().getName(), chunk.getX(), chunk.getZ()));
            }
        }

        new BukkitRunnable(){
            @Override
            public void run() {
                final List<PersistedShopRow> rows = new ArrayList<>();
                try {
                    final int splitSize = 80;
                    for (int offset = 0; offset < chunkCoordinates.size(); offset += splitSize) {
                        final int end = Math.min(offset + splitSize, chunkCoordinates.size());
                        try (Connection connection = dataSource.getConnection()) {
                            rows.addAll(queryPersistedShopRows(
                                    connection,
                                    tableShops,
                                    chunkCoordinates.subList(offset, end)));
                        }
                    }
                    if (callback != null) {
                        hydrateShopsOnServerThread(rows, callback);
                    }
                } catch (SQLException | RuntimeException exception) {
                    if (callback != null) {
                        callback.callSyncError(exception);
                    }
                    plugin.getLogger().severe("Failed to get shops from database");
                    plugin.debug("Failed to get shops");
                    plugin.debug(exception);
                }
            };
        }.runTaskAsynchronously(plugin);
    }

    static List<PersistedShopRow> queryPersistedShopRows(
            Connection connection,
            String shopsTable,
            List<ChunkQueryCoordinate> chunks
    ) throws SQLException {
        if (chunks.isEmpty()) {
            return List.of();
        }
        final String clause = "(world=? AND x BETWEEN ? AND ? AND z BETWEEN ? AND ?)";
        final String query = "SELECT id,vendor,product,amount,world,x,y,z,"
                + "buyprice,sellprice,shoptype FROM " + shopsTable + " WHERE "
                + String.join(" OR ", Collections.nCopies(chunks.size(), clause))
                + " ORDER BY id";
        try (PreparedStatement statement = connection.prepareStatement(query)) {
            int parameter = 0;
            for (ChunkQueryCoordinate chunk : chunks) {
                final int minX = Math.multiplyExact(chunk.x(), 16);
                final int minZ = Math.multiplyExact(chunk.z(), 16);
                statement.setString(++parameter, chunk.world());
                statement.setInt(++parameter, minX);
                statement.setInt(++parameter, minX + 15);
                statement.setInt(++parameter, minZ);
                statement.setInt(++parameter, minZ + 15);
            }
            final List<PersistedShopRow> rows = new ArrayList<>();
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    rows.add(new PersistedShopRow(
                            resultSet.getInt("id"),
                            resultSet.getString("vendor"),
                            resultSet.getString("product"),
                            resultSet.getInt("amount"),
                            resultSet.getString("world"),
                            resultSet.getInt("x"),
                            resultSet.getInt("y"),
                            resultSet.getInt("z"),
                            resultSet.getDouble("buyprice"),
                            resultSet.getDouble("sellprice"),
                            resultSet.getString("shoptype")));
                }
            }
            return List.copyOf(rows);
        }
    }

    public enum CreationCheck { READY, OCCUPIED, HELD }

    /** Check the saved anchors even when the chunk's shop load is still queued. */
    public void prepareCreation(Location at, Set<Location> blocks, TradeReceipt charge, Callback<CreationCheck> callback) {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Shop snapshots require the server thread");
        var site = ShopSite.capture(at, blocks);
        var journal = tradeJournal;
        executeAsync(con -> journal.prepareCreation(con, site, charge), callback);
    }

    /**
     * Adds a shop to the database
     * 
     * @param shop     Shop to add
     * @param callback Callback that - if succeeded - returns the ID the shop was
     *                 given (as {@code int})
     */
    public void addShop(final Shop shop, final Callback<Integer> callback) {
        addShop(shop, null, callback);
    }

    public void addShop(Shop shop, TradeReceipt charge, Callback<Integer> callback) {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Shop snapshots require the server thread");
        Location at = shop.getLocation();
        PersistedShopRow row = new PersistedShopRow(shop.getID(), shop.getVendor().getUniqueId().toString(),
                Utils.encode(shop.getProduct().getItemStack()), shop.getProduct().getAmount(),
                at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(),
                shop.getBuyPrice(), shop.getSellPrice(), shop.getShopType().name());
        String table = tableShops;
        boolean sqlite = this instanceof SQLite;
        var journal = tradeJournal;
        var site = shop.hasId() ? ShopSite.single(row) : ShopSite.capture(at, shop.getContainerLocations());
        executeAsync(con -> charge == null ? saveShop(con, table, row, sqlite, site)
                : journal.createShop(con, charge, row, sqlite, site), new Callback<Integer>(plugin) {
            @Override public void onResult(Integer id) {
                if (!shop.hasId()) shop.setId(id);
                if (callback != null) callback.onResult(id);
            }

            @Override public void onError(Throwable error) {
                plugin.getLogger().severe("Failed to add shop to database");
                if (callback != null) callback.onError(error);
            }
        });
    }

    static int saveShop(Connection con, String table, PersistedShopRow row, boolean sqlite) throws SQLException {
        return saveShop(con, table, row, sqlite, ShopSite.single(row));
    }

    static int saveShop(Connection con, String table, PersistedShopRow row, boolean sqlite, ShopSite site) throws SQLException {
        boolean insert = row.id() == -1;
        if (!site.anchoredAt(row.world(), row.x(), row.y(), row.z())) throw new SQLException("Shop site changed");
        // Repeat the occupancy check in the insert itself. Legacy conflicts must survive untouched.
        String query = insert
                ? "INSERT INTO `" + table + "` (vendor,product,amount,world,x,y,z,buyprice,sellprice,shoptype,created_ms)"
                        + " SELECT ?,?,?,?,?,?,?,?,?,?,? FROM (SELECT 1) proposed LEFT JOIN `" + table
                        + "` existing_shop ON " + ShopSite.MATCH + " WHERE existing_shop.id IS NULL" + (sqlite ? " RETURNING id" : "")
                : "UPDATE `" + table + "` SET vendor=?,product=?,amount=?,world=?,x=?,y=?,z=?,buyprice=?,"
                        + "sellprice=?,shoptype=? WHERE id=? AND vendor=?";
        try (PreparedStatement ps = sqlite ? con.prepareStatement(query)
                : con.prepareStatement(query, Statement.RETURN_GENERATED_KEYS)) {
            int i = 0;
            ps.setString(++i, row.vendor());
            ps.setString(++i, row.product());
            ps.setInt(++i, row.amount());
            ps.setString(++i, row.world());
            ps.setInt(++i, row.x());
            ps.setInt(++i, row.y());
            ps.setInt(++i, row.z());
            ps.setDouble(++i, row.buyPrice());
            ps.setDouble(++i, row.sellPrice());
            ps.setString(++i, row.shopType());
            if (!insert) {
                ps.setInt(++i, row.id());
                ps.setString(++i, row.vendor());
                if (ps.executeUpdate() != 1) throw new SQLException("Shop absent or owner changed during save");
                return row.id();
            }
            ps.setLong(++i, System.currentTimeMillis());
            site.bind(ps, i + 1);
            if (!sqlite && ps.executeUpdate() != 1) throw new SQLException("Shop site already occupied");
            try (ResultSet keys = sqlite ? ps.executeQuery() : ps.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Shop site already occupied or insert returned no id");
                return keys.getInt(1);
            }
        }
    }

    /** Capture world data on the server thread; write only immutable coordinates asynchronously. */
    public void moveShop(int shopId, Location location, Callback<Void> callback) {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Shop location snapshots require the server thread");
        }
        var anchor = new PendingShopMoves.Anchor(location.getWorld().getName(),
                location.getBlockX(), location.getBlockY(), location.getBlockZ());
        HikariDataSource source = dataSource;
        String table = tableShops;
        Runnable write = pendingShopMoves.prepare(shopId, anchor, current -> {
            try (Connection connection = source.getConnection()) {
                moveShop(connection, table, shopId, current);
                if (callback != null && plugin.isEnabled()) callback.callSyncResult(null);
            } catch (SQLException exception) {
                if (callback != null && plugin.isEnabled()) callback.callSyncError(exception);
                plugin.getLogger().severe("Failed to update shop container location (#" + shopId + ")");
                plugin.debug(exception);
            }
        });
        Bukkit.getScheduler().runTaskAsynchronously(plugin, write);
    }

    static void moveShop(Connection connection, String table, int shopId, PendingShopMoves.Anchor anchor)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE " + table + " SET world = ?, x = ?, y = ?, z = ? WHERE id = ?")) {
            statement.setString(1, anchor.world());
            statement.setInt(2, anchor.x());
            statement.setInt(3, anchor.y());
            statement.setInt(4, anchor.z());
            statement.setInt(5, shopId);
            // Zero rows means the shop was removed in the meantime. Never recreate it.
            statement.executeUpdate();
        }
    }

    /**
     * Atomically replaces the editable terms of an existing shop.
     */
    public void updateShopTerms(
            final int shopId,
            final ShopTerms terms,
            final Callback<Void> callback
    ) {
        new BukkitRunnable() {
            @Override
            public void run() {
                try (Connection con = dataSource.getConnection()) {
                    updateShopTerms(con, tableShops, shopId, terms);
                    plugin.debug("Updated shop terms in database (#" + shopId + ")");
                    if (callback != null) {
                        callback.callSyncResult(null);
                    }
                } catch (SQLException exception) {
                    if (callback != null) {
                        callback.callSyncError(exception);
                    }
                    plugin.getLogger().severe("Failed to update shop terms");
                    plugin.debug("Failed to update shop terms (#" + shopId + ")");
                    plugin.debug(exception);
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    static void updateShopTerms(
            Connection connection,
            String shopsTable,
            int shopId,
            ShopTerms terms
    ) throws SQLException {
        final String query = "UPDATE " + shopsTable
                + " SET amount = ?, buyprice = ?, sellprice = ? WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(query)) {
            statement.setInt(1, terms.amount());
            statement.setDouble(2, terms.buyPrice());
            statement.setDouble(3, terms.sellPrice());
            statement.setInt(4, shopId);
            if (statement.executeUpdate() != 1) {
                throw new SQLException("Shop #" + shopId + " no longer exists");
            }
        }
    }

    /**
     * Log an economy transaction to the database
     * 
     * @param executor Player who bought/sold something
     * @param shop The {@link Shop} the player bought from or sold to
     * @param product The {@link ItemStack} that was bought/sold
     * @param price The price the product was bought or sold for
     * @param type Whether the executor bought or sold
     * @param callback Callback that - if succeeded - returns {@code null}
     */
    public void logEconomy(final Player executor, Shop shop, ShopProduct product, double price, Type type, final Callback<Void> callback) {
        if (!Config.enableEconomyLog) {
            if (callback != null) callback.callSyncResult(null);
            return;
        }
        var record = TradeReceipt.capture(plugin, executor, shop, product, price, type);
        String logs = tableLogs;
        executeAsync(connection -> {
            record.appendHistory(connection, logs);
            return null;
        }, callback);
    }

    public void inspectTrade(UUID reference, Callback<java.util.Optional<TradeInspection>> callback) {
        var journal = tradeJournal;
        executeAsync(con -> journal.inspect(con, reference), callback);
    }

    public void reserveTrade(TradeReceipt trade, Callback<Boolean> callback) {
        var journal = tradeJournal;
        executeAsync(connection -> journal.reserve(connection, trade), callback);
    }

    public void finishTrade(TradeReceipt trade, TradeSettlement.Result result, Callback<Void> callback) {
        var journal = tradeJournal;
        executeAsync(connection -> {
            journal.finish(connection, trade, result);
            return null;
        }, callback);
    }

    @FunctionalInterface
    private interface Query<T> {
        T execute(Connection connection) throws SQLException;
    }

    private <T> void executeAsync(Query<T> query, Callback<T> callback) {
        HikariDataSource source = dataSource;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            T result;
            try (Connection connection = source.getConnection()) {
                result = query.execute(connection);
            } catch (SQLException | RuntimeException error) {
                plugin.debug(error);
                if (callback != null && plugin.isEnabled()) callback.callSyncError(error);
                return;
            }
            if (callback != null && plugin.isEnabled()) callback.callSyncResult(result);
        });
    }

    /**
     * Get one page of recent transactions involving a player, either as the
     * person trading or as the vendor of a normal shop.
     */
    public void getRecentTransactions(
            UUID playerId,
            int requestedPage,
            int pageSize,
            Callback<RecentTransactionPage> callback
    ) {
        getRecentTransactions(playerId, null, requestedPage, pageSize, callback);
    }

    /** A shop filter narrows the owner's activity, never the customer's activity at a different shop. */
    public void getRecentTransactions(UUID playerId, Integer shopId, int requestedPage, int pageSize,
                                      Callback<RecentTransactionPage> callback) {
        if (pageSize < 1) {
            throw new IllegalArgumentException("Page size must be positive");
        }

        String table = tableLogs;
        executeAsync(con -> queryRecentTransactions(con, table, playerId, shopId, requestedPage, pageSize), callback);
    }

    public void getOwnerStatistics(UUID owner, int defaultDays, Callback<OwnerStatistics> callback) {
        String table = tableLogs;
        executeAsync(con -> OwnerStatistics.query(con, table, owner, java.time.Instant.now(),
                java.time.ZoneId.systemDefault(), defaultDays), callback);
    }

    /**
     * Collects a read-only database and connection-pool snapshot for support
     * reports without exposing connection settings or stored shop details.
     */
    public void getDiagnostics(Callback<DatabaseDiagnostics> callback) {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (dataSource == null || dataSource.isClosed()) {
                    callback.callSyncResult(DatabaseDiagnostics.unavailable(initialized));
                    return;
                }

                try {
                    callback.callSyncResult(queryDiagnostics(
                            dataSource,
                            tableShops,
                            tableLogs,
                            tableFields,
                            initialized));
                } catch (SQLException exception) {
                    plugin.getLogger().warning("Failed to collect ShopChest database diagnostics");
                    plugin.debug(exception);
                    callback.callSyncError(exception);
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    static DatabaseDiagnostics queryDiagnostics(
            HikariDataSource source,
            String shopsTable,
            String logsTable,
            String fieldsTable,
            boolean initialized
    ) throws SQLException {
        final long started = System.nanoTime();
        int schemaVersion = 0;
        int totalShops = 0;
        int normalShops = 0;
        int adminShops = 0;
        int owners = 0;
        int economyLogs = 0;

        try (Connection connection = source.getConnection()) {
            final boolean connectionValid = connection.isValid(2);

            try (Statement statement = connection.createStatement();
                    ResultSet resultSet = statement.executeQuery(
                            "SELECT value FROM " + fieldsTable + " WHERE field='version'")) {
                if (resultSet.next()) {
                    schemaVersion = resultSet.getInt("value");
                }
            }

            final String shopCountsQuery = "SELECT COUNT(*) AS total,"
                    + " SUM(CASE WHEN shoptype='NORMAL' THEN 1 ELSE 0 END) AS normal,"
                    + " SUM(CASE WHEN shoptype='ADMIN' THEN 1 ELSE 0 END) AS admin,"
                    + " COUNT(DISTINCT vendor) AS owners"
                    + " FROM " + shopsTable;
            try (Statement statement = connection.createStatement();
                    ResultSet resultSet = statement.executeQuery(shopCountsQuery)) {
                if (resultSet.next()) {
                    totalShops = resultSet.getInt("total");
                    normalShops = resultSet.getInt("normal");
                    adminShops = resultSet.getInt("admin");
                    owners = resultSet.getInt("owners");
                }
            }

            try (Statement statement = connection.createStatement();
                    ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM " + logsTable)) {
                if (resultSet.next()) {
                    economyLogs = resultSet.getInt(1);
                }
            }

            final long latencyMillis = (System.nanoTime() - started) / 1_000_000L;
            final HikariPoolMXBean pool = source.getHikariPoolMXBean();
            return new DatabaseDiagnostics(
                    initialized,
                    connectionValid,
                    latencyMillis,
                    schemaVersion,
                    totalShops,
                    normalShops,
                    adminShops,
                    owners,
                    economyLogs,
                    pool == null ? -1 : pool.getActiveConnections(),
                    pool == null ? -1 : pool.getIdleConnections(),
                    pool == null ? -1 : pool.getTotalConnections(),
                    pool == null ? -1 : pool.getThreadsAwaitingConnection());
        }
    }

    static RecentTransactionPage queryRecentTransactions(
            Connection connection,
            String table,
            UUID playerId,
            int requestedPage,
            int pageSize
    ) throws SQLException {
        if (pageSize < 1) {
            throw new IllegalArgumentException("Page size must be positive");
        }

        return queryRecentTransactions(connection, table, playerId, null, requestedPage, pageSize);
    }

    static RecentTransactionPage queryRecentTransactions(
            Connection connection, String table, UUID playerId, Integer shopId, int requestedPage, int pageSize
    ) throws SQLException {
        if (pageSize < 1 || shopId != null && shopId <= 0) throw new IllegalArgumentException("Invalid history filter");
        final String involvement = shopId == null ? "(player_uuid = ? OR (vendor_uuid = ? AND admin = ?))"
                : "shop_id = ? AND vendor_uuid = ? AND admin = ? AND vendor_uuid <> player_uuid";
        final String countQuery = "SELECT COUNT(id) FROM " + table + " WHERE " + involvement;
        final String pageQuery = "SELECT id,shop_id,timestamp,time,player_name,player_uuid,product_name,amount,"
                + "vendor_name,vendor_uuid,admin,world,x,y,z,price,type FROM " + table
                + " WHERE " + involvement + " ORDER BY time DESC,id DESC LIMIT ? OFFSET ?";
        final int totalEntries;
        try (PreparedStatement countStatement = connection.prepareStatement(countQuery)) {
            bindRecentPlayer(countStatement, playerId, shopId);
            try (ResultSet resultSet = countStatement.executeQuery()) {
                totalEntries = resultSet.next() ? resultSet.getInt(1) : 0;
            }
        }

        final int pageCount = Math.max(1, (int) Math.ceil(totalEntries / (double) pageSize));
        final int page = Math.clamp(requestedPage, 1, pageCount);
        final int offset = (page - 1) * pageSize;
        final List<RecentTransaction> entries = new ArrayList<>();

        try (PreparedStatement pageStatement = connection.prepareStatement(pageQuery)) {
            bindRecentPlayer(pageStatement, playerId, shopId);
            pageStatement.setInt(4, pageSize);
            pageStatement.setInt(5, offset);
            try (ResultSet resultSet = pageStatement.executeQuery()) {
                while (resultSet.next()) {
                    entries.add(new RecentTransaction(
                            resultSet.getLong("id"),
                            resultSet.getInt("shop_id"),
                            resultSet.getString("timestamp"),
                            resultSet.getLong("time"),
                            resultSet.getString("player_name"),
                            resultSet.getString("player_uuid"),
                            resultSet.getString("product_name"),
                            resultSet.getInt("amount"),
                            resultSet.getString("vendor_name"),
                            resultSet.getString("vendor_uuid"),
                            resultSet.getBoolean("admin"),
                            resultSet.getString("world"),
                            resultSet.getInt("x"),
                            resultSet.getInt("y"),
                            resultSet.getInt("z"),
                            resultSet.getDouble("price"),
                            ShopBuySellEvent.Type.valueOf(resultSet.getString("type"))));
                }
            }
        }
        return new RecentTransactionPage(entries, page, pageCount, totalEntries);
    }

    private static void bindRecentPlayer(PreparedStatement statement, UUID playerId, Integer shopId) throws SQLException {
        if (shopId == null) statement.setString(1, playerId.toString());
        else statement.setInt(1, shopId);
        statement.setString(2, playerId.toString());
        statement.setBoolean(3, false);
    }

    /**
     * Cleans up the economy log to reduce file size
     * 
     * @param async Whether the call should be executed asynchronously
     */
    public void cleanUpEconomy(boolean async) {
        BukkitRunnable runnable = new BukkitRunnable() {
            @Override
            public void run() {
                long time = System.currentTimeMillis() - Config.cleanupEconomyLogDays * 86400000L;
                String queryCleanUpLog = "DELETE FROM " + tableLogs + " WHERE time < " + time;
                String queryCleanUpPlayers = "DELETE FROM " + tableLogouts + " WHERE time < " + time;

                try (Connection con = dataSource.getConnection();
                        Statement s = con.createStatement();
                        Statement s2 = con.createStatement()) {
                    s.executeUpdate(queryCleanUpLog);
                    s2.executeUpdate(queryCleanUpPlayers);

                    plugin.getLogger().info("Cleaned up economy log");
                    plugin.debug("Cleaned up economy log");
                } catch (SQLException ex) {
                    plugin.getLogger().severe("Failed to clean up economy log");
                    plugin.debug("Failed to clean up economy log");
                    plugin.debug(ex);
                }
            }
        };

        if (async) {
            runnable.runTaskAsynchronously(plugin);
        } else {
            runnable.run();
        }
    }

    /**
     * Get the revenue a player got while he was offline
     * 
     * @param player     Player whose revenue to get
     * @param logoutTime Time in milliseconds when he logged out the last time
     * @param callback   Callback that - if succeeded - returns the revenue the
     *                   player made while offline (as {@code double})
     */
    public void getRevenue(final Player player, final long logoutTime, final Callback<Double> callback) {
        final var playerId = player.getUniqueId().toString();
        new BukkitRunnable() {
            @Override
            public void run() {
                double revenue = 0;

                try (Connection con = dataSource.getConnection();
                        PreparedStatement ps = con.prepareStatement("SELECT * FROM " + tableLogs + " WHERE vendor_uuid = ?")) {
                    ps.setString(1, playerId);
                    ResultSet rs = ps.executeQuery();

                    while (rs.next()) {
                        long timestamp = rs.getLong("time");
                        double singleRevenue = rs.getDouble("price");
                        ShopBuySellEvent.Type type = ShopBuySellEvent.Type.valueOf(rs.getString("type"));

                        if (type == ShopBuySellEvent.Type.SELL) {
                            singleRevenue = -singleRevenue;
                        }

                        if (timestamp > logoutTime) {
                            revenue += singleRevenue;
                        }
                    }

                    if (callback != null) {
                        callback.callSyncResult(revenue);
                    }
                } catch (SQLException ex) {
                    if (callback != null) {
                        callback.callSyncError(ex);
                    }

                    plugin.getLogger().severe("Failed to get revenue from database");
                    plugin.debug("Failed to get revenue from player \"" + playerId + "\"");
                    plugin.debug(ex);
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    /**
     * Log a logout to the database
     * 
     * @param player    Player who logged out
     * @param callback  Callback that - if succeeded - returns {@code null}
     */
    public void logLogout(final Player player, final Callback<Void> callback) {
        final var playerId = player.getUniqueId().toString();
        new BukkitRunnable() {
            @Override
            public void run() {
                try (Connection con = dataSource.getConnection();
                        PreparedStatement ps = con.prepareStatement("REPLACE INTO " + tableLogouts + " (player,time) VALUES(?,?)")) {
                    ps.setString(1, playerId);
                    ps.setLong(2, System.currentTimeMillis());
                    ps.executeUpdate();

                    if (callback != null) {
                        callback.callSyncResult(null);
                    }

                    plugin.debug("Logged logout to database");
                } catch (final SQLException ex) {
                    if (callback != null) {
                        callback.callSyncError(ex);
                    }

                    plugin.getLogger().severe("Failed to log last logout to database");
                    plugin.debug("Failed to log logout to database");
                    plugin.debug(ex);
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    /**
     * Get the last logout of a player
     * 
     * @param player   Player who logged out
     * @param callback Callback that - if succeeded - returns the time in
     *                 milliseconds the player logged out (as {@code long})
     *                 or {@code -1} if the player has not logged out yet.
     */
    public void getLastLogout(final Player player, final Callback<Long> callback) {
        final var playerId = player.getUniqueId().toString();
        new BukkitRunnable() {
            @Override
            public void run() {
                try (Connection con = dataSource.getConnection();
                        PreparedStatement ps = con.prepareStatement("SELECT * FROM " + tableLogouts + " WHERE player = ?")) {
                    ps.setString(1, playerId);
                    ResultSet rs = ps.executeQuery();

                    if (rs.next()) {
                        if (callback != null) {
                            callback.callSyncResult(rs.getLong("time"));
                        }
                    }

                    if (callback != null) {
                        callback.callSyncResult(-1L);
                    }
                } catch (SQLException ex) {
                    if (callback != null) {
                        callback.callSyncError(ex);
                    }

                    plugin.getLogger().severe("Failed to get last logout from database");
                    plugin.debug("Failed to get last logout from player \"" + playerId + "\"");
                    plugin.debug(ex);
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    /**
     * Closes the data source
     */
    public void disconnect() {
        initialized = false;
        pendingShopMoves.clear();
        if (dataSource != null) {
            dataSource.close();
            dataSource = null;
        }
    }

    /**
     * Returns whether a connection to the database has been established
     */
    public boolean isInitialized() {
        return initialized;
    }

    public enum DatabaseType {
        SQLite, MySQL
    }
}
