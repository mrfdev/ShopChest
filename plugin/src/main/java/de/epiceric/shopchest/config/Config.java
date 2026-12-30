package de.epiceric.shopchest.config;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.hologram.HologramColorPalette;
import de.epiceric.shopchest.sql.Database;
import de.epiceric.shopchest.utils.ItemUtils;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

public class Config {

    static final int MAXIMUM_HOLOGRAM_DISTANCE = 256;
    static final float DEFAULT_HOLOGRAM_TEXT_SCALE = 0.5f;
    static final float MINIMUM_HOLOGRAM_TEXT_SCALE = 0.5f;
    static final float MAXIMUM_HOLOGRAM_TEXT_SCALE = 1.25f;
    static final int DEFAULT_HOLOGRAM_TEXT_OPACITY = 255;
    static final double DEFAULT_FLOATING_ICON_HEIGHT = 1.21D;
    static final float DEFAULT_FLOATING_ICON_SCALE = 0.45F;
    static final float DEFAULT_FLOATING_ICON_BOB_AMPLITUDE = 0.06F;
    static final double DEFAULT_FLOATING_ICON_BOB_PERIOD_SECONDS = 3.14D;
    static final double DEFAULT_FLOATING_ICON_ROTATION_PERIOD_SECONDS = 6.28D;
    static final int DEFAULT_STOREFRONT_DISPLAY_PANEL_WIDTH = 260;
    static final double DEFAULT_STOREFRONT_DISPLAY_PANEL_VERTICAL_OFFSET = -0.15D;
    static final int DEFAULT_STOREFRONT_DISPLAY_INTERACTION_COOLDOWN_MILLIS = 3_000;
    static final double DEFAULT_STOREFRONT_DISPLAY_ICON_VERTICAL_OFFSET = -0.35D;
    static final double DEFAULT_STOREFRONT_DISPLAY_ICON_HEIGHT = 2.55D;
    static final float DEFAULT_STOREFRONT_DISPLAY_ICON_SCALE = 0.50F;
    static final float DEFAULT_STOREFRONT_DISPLAY_ICON_BOB_AMPLITUDE = 0.08F;
    static final double DEFAULT_STOREFRONT_DISPLAY_ICON_BOB_PERIOD_SECONDS = 3.5D;
    static final double DEFAULT_STOREFRONT_DISPLAY_ICON_ROTATION_PERIOD_SECONDS = 8.0D;
    static final double DEFAULT_STOREFRONT_DISPLAY_ICON_VIEW_DISTANCE = 24.0D;
    static final double DEFAULT_STOREFRONT_DISPLAY_PARTICLE_RADIUS = 8.0D;
    static final int DEFAULT_STOREFRONT_DISPLAY_PARTICLE_COUNT = 6;
    static final float DEFAULT_STOREFRONT_DISPLAY_PARTICLE_SIZE = 0.75F;
    static final int DEFAULT_HOLOGRAM_MAX_ITEM_DETAIL_ENTRIES = 7;
    static final int DEFAULT_HOLOGRAM_ITEM_DETAILS_PER_LINE = 2;
    static final int DEFAULT_TRADE_INTERACTION_COOLDOWN_MILLIS = 250;
    static final int DEFAULT_OFFLINE_REVENUE_NOTIFICATION_DELAY_SECONDS = 3;
    static final double DEFAULT_CMI_WORTH_LOW_MULTIPLIER = 0.5D;
    static final double DEFAULT_CMI_WORTH_HIGH_MULTIPLIER = 20.0D;
    private static final String SUCCESS_SOUND = "minecraft:entity.experience_orb.pickup";
    private static final String SUCCESS_PARTICLE = "minecraft:happy_villager";
    private static final String FAILURE_SOUND = "minecraft:block.note_block.bass";
    private static final String FAILURE_PARTICLE = "minecraft:smoke";
    private static final String STOREFRONT_DISPLAY_ICON_MATERIAL = "minecraft:end_crystal";
    private static final String STOREFRONT_DISPLAY_PARTICLE = "minecraft:dust";
    private static final String STOREFRONT_DISPLAY_PARTICLE_COLOR = "#42D6C7";
    private static final String LEGACY_STOREFRONT_DISPLAY_PARTICLE_V1 =
            "minecraft:reverse_portal";
    private static final String LEGACY_STOREFRONT_DISPLAY_PARTICLE_V2 =
            "minecraft:end_rod";
    private static final double LEGACY_STOREFRONT_DISPLAY_PANEL_VERTICAL_OFFSET = -0.35D;
    private static final int LEGACY_STOREFRONT_DISPLAY_PARTICLE_COUNT = 3;
    private static final int STOREFRONT_DISPLAY_PRESENTATION_VERSION = 3;

    /**
     * The item with which a player can click a shop to retrieve information
     **/
    public static ItemStack shopInfoItem;

    /**
     * The default value for the custom WorldGuard flag 'create-shop'
     **/
    public static boolean wgAllowCreateShopDefault;

    /**
     * The default value for the custom WorldGuard flag 'use-admin-shop'
     **/
    public static boolean wgAllowUseAdminShopDefault;

    /**
     * The default value for the custom WorldGuard flag 'use-shop'
     **/
    public static boolean wgAllowUseShopDefault;

    /**
     * The types of town plots residents are allowed to create shops in
     **/
    public static List<String> townyShopPlotsResidents;

    /**
     * The types of town plots the mayor is allowed to create shops in
     **/
    public static List<String> townyShopPlotsMayor;

    /**
     * The types of town plots the king is allowed to create shops in
     **/
    public static List<String> townyShopPlotsKing;

    /**
     * The events of AreaShop when shops in that region should be removed
     **/
    public static List<String> areashopRemoveShopEvents;

    /**
     * The hostname used in ShopChest's MySQL database
     **/
    public static String databaseMySqlHost;

    /**
     * The port used for ShopChest's MySQL database
     **/
    public static int databaseMySqlPort;

    /**
     * The database used for ShopChest's MySQL database
     **/
    public static String databaseMySqlDatabase;

    /**
     * The username used in ShopChest's MySQL database
     **/
    public static String databaseMySqlUsername;

    /**
     * The password used in ShopChest's MySQL database
     **/
    public static String databaseMySqlPassword;

    /**
     * The prefix to be used for database tables
     */
    public static String databaseTablePrefix;

    /**
     * The database type used for ShopChest
     **/
    public static Database.DatabaseType databaseType;

    /**
     * The interval in seconds, a ping is sent to the MySQL server
     **/
    public static int databaseMySqlPingInterval;

    /**
     * <p>The minimum prices for certain items</p>
     * This returns a key set, which contains e.g "STONE", "STONE:1", of the <i>minimum-prices</i> section in ShopChest's config.
     * To actually retrieve the minimum price for an item, you have to get the double {@code minimum-prices.<key>}.
     **/
    public static Set<String> minimumPrices;

    /**
     * <p>The maximum prices for certain items</p>
     * This returns a key set, which contains e.g "STONE", "STONE:1", of the {@code maximum-prices} section in ShopChest's config.
     * To actually retrieve the maximum price for an item, you have to get the double {@code maximum-prices.<key>}.
     **/
    public static Set<String> maximumPrices;

    /**
     * <p>List containing items, of which players can't create a shop</p>
     * If this list contains an item (e.g "STONE", "STONE:1"), it's in the blacklist.
     **/
    public static List<String> blacklist;

    /**
     * Whether prices may contain decimals
     **/
    public static boolean allowDecimalsInPrice;

    /**
     * Whether the buy price of a shop must be greater than or equal the sell price
     **/
    public static boolean buyGreaterOrEqualSell;

    /**
     * Whether normal-shop prices are compared with CMI's configured worth.
     **/
    public static boolean cmiWorthPriceWarningEnabled;

    /**
     * Whether a direct buy-then-/sell profit should be called out.
     **/
    public static boolean cmiWorthWarnResaleRisk;

    /**
     * Multipliers outside this range are considered unusual.
     **/
    public static double cmiWorthLowMultiplier;
    public static double cmiWorthHighMultiplier;

    /**
     * Whether buys and sells must be confirmed
     **/
    public static boolean confirmShopping;

    /**
     * Minimum time between shop trade attempts from the same player
     **/
    public static int tradeInteractionCooldownMillis;

    /**
     * Delay after loading offline revenue before showing the join notification
     **/
    public static int offlineRevenueNotificationDelaySeconds;

    /**
     * Player-local sound and particle shown after a completed trade
     **/
    public static TradeFeedbackEffect tradeSuccessFeedback;

    /**
     * Player-local sound and particle shown after a failed trade attempt
     **/
    public static TradeFeedbackEffect tradeFailureFeedback;

    /**
     * Whether the shop creation price should be refunded at removal.
     */
    public static boolean refundShopCreation;

    /**
     * Whether the debug log file should be created
     **/
    public static boolean enableDebugLog;

    /**
     * Whether buys and sells should be logged in the database
     **/
    public static boolean enableEconomyLog;
    public static int ownerStatisticsDays = 7;
    public static boolean lowStockReminders;
    public static int lowStockBundles = 2;
    public static int lowStockCooldownMinutes = 60;

    /**
     * Whether WorldGuard integration should be enabled
     **/
    public static boolean enableWorldGuardIntegration;

    /**
     * <p>Sets the time limit for cleaning up the economy log in days</p>
     * 
     * If this equals to {@code 0}, the economy log will not be cleaned.
     **/
    public static int cleanupEconomyLogDays;

    /**
     * Whether Towny integration should be enabled
     **/
    public static boolean enableTownyIntegration;

    /**
     * Whether AuthMe integration should be enabled
     **/
    public static boolean enableAuthMeIntegration;

    /**
     * Whether PlotSquared integration should be enabled
     **/
    public static boolean enablePlotsquaredIntegration;

    /**
     * Whether uSkyBlock integration should be enabled
     **/
    public static boolean enableUSkyblockIntegration;

    /**
     * Whether ASkyBlock integration should be enabled
     **/
    public static boolean enableASkyblockIntegration;

    /**
     * Whether BentoBox integration should be enabled
     **/
    public static boolean enableBentoBoxIntegration;

    /**
     * Whether IslandWorld integration should be enabled
     **/
    public static boolean enableIslandWorldIntegration;

    /**
     * Whether GriefPrevention integration should be enabled
     **/
    public static boolean enableGriefPreventionIntegration;

    /**
     * Whether AreaShop integration should be enabled
     **/
    public static boolean enableAreaShopIntegration;

    /**
     * Whether the vendor of the shop should get messages about buys and sells
     **/
    public static boolean enableVendorMessages;

    /**
     * Whether the vendor of the shop should get messages on all servers about buys and sells
     **/
    public static boolean enableVendorBungeeMessages;

    /**
     * Whether the extension of a potion or tipped arrow (if available) should be appended to the item name.
     **/
    public static boolean appendPotionLevelToItemName;

    /**
     * Whether players are allowed to sell/buy broken items
     **/
    public static boolean allowBrokenItems;

    /**
     * Whether only the shop a player is pointing at should be shown
     **/
    public static boolean onlyShowShopsInSight;

    /**
     * <p>Whether shops should automatically be removed from the database if an error occurred while loading</p>
     * (e.g. when no chest is found at a shop's location)
     */
    public static boolean removeShopOnError;

    /**
     * Whether the item amount should be calculated to fit the available money or inventory space
     **/
    public static boolean autoCalculateItemAmount;

    /**
     * Whether players should be able to select an item from the creative inventory
     */
    public static boolean creativeSelectItem;

    /**
     * <p>Whether the mouse buttons are inverted</p>
     * <b>Default:</b><br>
     * Right-Click: Buy<br>
     * Left-Click: Sell
     **/
    public static boolean invertMouseButtons;

    /**
     * Whether the hologram's location should be fixed at the bottom
     **/
    public static boolean hologramFixedBottom;

    /**
     * Amount every hologram should be lifted
     **/
    public static double hologramLift;

    /**
     * Maximum TextDisplay line width in client font pixels
     **/
    public static int hologramPanelWidth;

    /**
     * Uniform visual scale of the TextDisplay panel
     **/
    public static float hologramTextScale;

    /**
     * TextDisplay panel background as an ARGB integer
     **/
    public static int hologramBackgroundColor;

    /**
     * TextDisplay foreground opacity from 0 through 255
     **/
    public static int hologramTextOpacity;

    /**
     * Whether TextDisplay glyphs render with their native shadow
     **/
    public static boolean hologramTextShadowed;

    /**
     * Whether TextDisplay text remains visible through blocks
     **/
    public static boolean hologramTextSeeThrough;

    /**
     * Alignment of text inside the complete TextDisplay panel
     **/
    public static TextDisplay.TextAlignment hologramTextAlignment;

    /**
     * Semantic text colors used by shop holograms
     **/
    public static HologramColorPalette hologramColors;

    /**
     * Maximum visible characters in an item name shown on a hologram
     **/
    public static int hologramMaxItemNameLength;

    /**
     * Maximum enchantment and potion detail entries shown on a hologram
     **/
    public static int hologramMaxItemDetailEntries;

    /**
     * Number of enchantment and potion detail entries shown on each line
     **/
    public static int hologramItemDetailsPerLine;

    /**
     * Whether the TextDisplay panel keeps the chest's facing direction
     **/
    public static boolean hologramFixedFacing;

    /**
     * Floating product icon anchor height above the shop block
     **/
    public static double floatingIconHeight;

    /**
     * Uniform floating product icon scale
     **/
    public static float floatingIconScale;

    /**
     * Floating product icon animation controls
     **/
    public static boolean floatingIconBobbingEnabled;
    public static float floatingIconBobAmplitude;
    public static double floatingIconBobPeriodSeconds;
    public static boolean floatingIconRotationEnabled;
    public static double floatingIconRotationPeriodSeconds;

    /**
     * The maximum distance between a player and a shop to see the hologram
     **/
    public static double maximalDistance;

    /**
     * The maximum distance between a player and a shop to see the shop item
     **/
    public static double maximalItemDistance;

    /**
     * The price a player has to pay in order to create a normal shop
     **/
    public static double shopCreationPriceNormal;

    /**
     * The price a player has to pay in order to create an admin shop
     **/
    public static double shopCreationPriceAdmin;

    /**
     * The default shop limit for players whose limit is not set via a permission
     **/
    public static int defaultLimit;

    /**
     * The main command of ShopChest <i>(default: shops)</i>
     **/
    public static String mainCommandName;

    /**
     * The language file to use (e.g <i>en_US</i>, <i>de_DE</i>)
     **/
    public static String languageFile;

    /** Public storefront discovery and location-disclosure settings. */
    public static boolean storefrontGlobalLocationScope;
    public static String storefrontMarketplaceWorld;
    public static String storefrontMarketplaceRegion;
    public static int storefrontSearchCooldownMillis;
    public static int storefrontSnapshotSeconds;

    /** Storefront Display landmark icon and proximity-particle presentation. */
    public static int storefrontDisplayPanelWidth;
    public static double storefrontDisplayPanelVerticalOffset;
    public static boolean storefrontDisplayInteractionEnabled;
    public static int storefrontDisplayInteractionCooldownMillis;
    public static boolean storefrontDisplayIconEnabled;
    public static Material storefrontDisplayIconMaterial;
    public static double storefrontDisplayIconVerticalOffset;
    public static double storefrontDisplayIconHeight;
    public static float storefrontDisplayIconScale;
    public static float storefrontDisplayIconBobAmplitude;
    public static double storefrontDisplayIconBobPeriodSeconds;
    public static double storefrontDisplayIconRotationPeriodSeconds;
    public static double storefrontDisplayIconViewDistance;
    public static boolean storefrontDisplayParticlesEnabled;
    public static Particle storefrontDisplayParticle;
    public static Particle.DustOptions storefrontDisplayParticleDustOptions;
    public static double storefrontDisplayParticleRadius;
    public static int storefrontDisplayParticleCount;

    /** AFK Shrine Token-backed storefront advertising settings. */
    public static boolean advertisingEnabled;
    public static int advertisingTokenCost;
    public static int advertisingPassDays;
    public static int advertisingBroadcastsPerPass;
    public static int advertisingOwnerCooldownHours;
    public static int advertisingGlobalCooldownMinutes;
    public static int advertisingMinimumOnlinePlayers;
    public static int advertisingRequestTtlHours;
    public static int advertisingPollSeconds;
    public static String advertisingSound;

    private final ShopChest plugin;
    private boolean saving;

    public Config(ShopChest plugin) {
        this.plugin = plugin;

        plugin.saveDefaultConfig();
        addMissingModernDefaults();

        reload(true, true, true);
    }

    /** Compatibility entry points. Writes complete asynchronously, like staff commands. */
    public void set(String property, String value) {
        submit("set", property, value);
    }

    public void add(String property, String value) {
        submit("add", property, value);
    }

    public void remove(String property, String value) {
        submit("remove", property, value);
    }

    private void submit(String action, String property, String value) {
        if (!plugin.getServer().isPrimaryThread()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> submit(action, property, value));
            return;
        }
        edit(action, property, value, saved -> {
            switch (saved.activation()) {
                case LIVE -> { }
                case RELOAD -> plugin.getLogger().info("Setting saved. Reload ShopChest to apply.");
                case RESTART -> plugin.getLogger().info("Setting saved. Restart the server to apply.");
            }
        }, error -> plugin.getLogger().warning("No change saved. " + error));
    }

    public boolean isSaving() {
        return saving;
    }

    /** Serialize staff edits and only publish a change after the disk write succeeds. */
    public void edit(String action, String property, String input,
                     Consumer<ConfigEdit> success, Consumer<String> failure) {
        if (saving) {
            failure.accept("Another setting is being saved. Wait for it to finish and try again.");
            return;
        }
        final var active = plugin.getConfig();
        final ConfigEdit edit;
        try {
            edit = ConfigEdit.prepare(active, action, property, input);
        } catch (IllegalArgumentException invalid) {
            failure.accept(invalid.getMessage());
            return;
        }
        final String expected = active.saveToString();
        final var file = plugin.getDataFolder().toPath().resolve("config.yml");
        final var scheduler = plugin.getServer().getScheduler();
        saving = true;
        scheduler.runTaskAsynchronously(plugin, () -> {
            String error = null;
            try {
                if (!ConfigFileEdit.save(file, expected, edit)) {
                    error = "config.yml changed outside ShopChest. Review it and reload before editing.";
                }
            } catch (IOException | InvalidConfigurationException | RuntimeException exception) {
                // YAML parse errors can contain private values. Never relay their text.
                error = "Could not save config.yml. Check the file syntax and folder permissions.";
            }
            final String result = error;
            if (!plugin.isEnabled()) return;
            scheduler.runTask(plugin, () -> {
                saving = false;
                if (result != null) {
                    failure.accept(result);
                    return;
                }
                active.set(edit.property(), edit.value());
                if (edit.activation() == ConfigEdit.Activation.LIVE) {
                    applyValues(false, false);
                }
                success.accept(edit);
            });
        });
    }

    /**
     * Reload the configuration values from config.yml
     * @param firstLoad Whether the config values have not been loaded before
     * @param langReload Whether the language configuration should be reloaded
     * @param showMessages Whether console (error) messages should be shown
     */
    public void reload(boolean firstLoad, boolean langReload, boolean showMessages) {
        plugin.reloadConfig();
        applyValues(firstLoad, langReload);
    }

    private void applyValues(boolean firstLoad, boolean langReload) {
        // Keep registered command, flags, hooks and debug writer aligned until restart.
        if (firstLoad) {
            wgAllowCreateShopDefault = plugin.getConfig().getBoolean("worldguard-default-flag-values.create-shop");
            wgAllowUseAdminShopDefault = plugin.getConfig().getBoolean("worldguard-default-flag-values.use-admin-shop");
            wgAllowUseShopDefault = plugin.getConfig().getBoolean("worldguard-default-flag-values.use-shop");
            enableDebugLog = plugin.getConfig().getBoolean("enable-debug-log");
            enableWorldGuardIntegration = plugin.getConfig().getBoolean("enable-worldguard-integration");
            enableTownyIntegration = plugin.getConfig().getBoolean("enable-towny-integration");
            enableAuthMeIntegration = plugin.getConfig().getBoolean("enable-authme-integration");
            enablePlotsquaredIntegration = plugin.getConfig().getBoolean("enable-plotsquared-integration");
            enableUSkyblockIntegration = plugin.getConfig().getBoolean("enable-uskyblock-integration");
            enableASkyblockIntegration = plugin.getConfig().getBoolean("enable-askyblock-integration");
            enableBentoBoxIntegration = plugin.getConfig().getBoolean("enable-bentobox-integration");
            enableIslandWorldIntegration = plugin.getConfig().getBoolean("enable-islandworld-integration");
            enableGriefPreventionIntegration = plugin.getConfig().getBoolean("enable-griefprevention-integration");
            enableAreaShopIntegration = plugin.getConfig().getBoolean("enable-areashop-integration");
            // Database implementations and table names are selected once at startup.
            databaseMySqlPingInterval = plugin.getConfig().getInt("database.mysql.ping-interval");
            databaseMySqlHost = plugin.getConfig().getString("database.mysql.hostname");
            databaseMySqlPort = plugin.getConfig().getInt("database.mysql.port");
            databaseMySqlDatabase = plugin.getConfig().getString("database.mysql.database");
            databaseMySqlUsername = plugin.getConfig().getString("database.mysql.username");
            databaseMySqlPassword = plugin.getConfig().getString("database.mysql.password");
            databaseTablePrefix = plugin.getConfig().getString("database.table-prefix");
            databaseType = Database.DatabaseType.valueOf(plugin.getConfig().getString("database.type"));
            mainCommandName = plugin.getConfig().getString("main-command-name");
        }
        shopInfoItem = ItemUtils.getItemStack(plugin.getConfig().getString("shop-info-item"));
        townyShopPlotsResidents = plugin.getConfig().getStringList("towny-shop-plots.residents");
        townyShopPlotsMayor = plugin.getConfig().getStringList("towny-shop-plots.mayor");
        townyShopPlotsKing = plugin.getConfig().getStringList("towny-shop-plots.king");
        areashopRemoveShopEvents = plugin.getConfig().getStringList("areashop-remove-shops");
        minimumPrices = (plugin.getConfig().getConfigurationSection("minimum-prices") == null) ? new HashSet<String>() : plugin.getConfig().getConfigurationSection("minimum-prices").getKeys(true);
        maximumPrices = (plugin.getConfig().getConfigurationSection("maximum-prices") == null) ? new HashSet<String>() : plugin.getConfig().getConfigurationSection("maximum-prices").getKeys(true);
        allowDecimalsInPrice = plugin.getConfig().getBoolean("allow-decimals-in-price");
        allowBrokenItems = plugin.getConfig().getBoolean("allow-broken-items");
        autoCalculateItemAmount = (allowDecimalsInPrice && plugin.getConfig().getBoolean("auto-calculate-item-amount"));
        creativeSelectItem = plugin.getConfig().getBoolean("creative-select-item");
        blacklist = (plugin.getConfig().getStringList("blacklist") == null) ? new ArrayList<String>() : plugin.getConfig().getStringList("blacklist");
        buyGreaterOrEqualSell = plugin.getConfig().getBoolean("buy-greater-or-equal-sell");
        cmiWorthPriceWarningEnabled = plugin.getConfig().getBoolean(
                "cmi-worth-price-warning.enabled", true);
        cmiWorthWarnResaleRisk = plugin.getConfig().getBoolean(
                "cmi-worth-price-warning.warn-resale-risk", true);
        cmiWorthLowMultiplier = normalizeCmiWorthLowMultiplier(plugin.getConfig().getDouble(
                "cmi-worth-price-warning.low-multiplier", DEFAULT_CMI_WORTH_LOW_MULTIPLIER));
        cmiWorthHighMultiplier = normalizeCmiWorthHighMultiplier(plugin.getConfig().getDouble(
                "cmi-worth-price-warning.high-multiplier", DEFAULT_CMI_WORTH_HIGH_MULTIPLIER));
        loadTradeControls(plugin, firstLoad);
        tradeInteractionCooldownMillis = normalizeTradeInteractionCooldownMillis(
                plugin.getConfig().getInt(
                        "trade-interaction-cooldown-milliseconds",
                        DEFAULT_TRADE_INTERACTION_COOLDOWN_MILLIS));
        offlineRevenueNotificationDelaySeconds =
                normalizeOfflineRevenueNotificationDelaySeconds(plugin.getConfig().getInt(
                        "offline-revenue-notification-delay-seconds",
                        DEFAULT_OFFLINE_REVENUE_NOTIFICATION_DELAY_SECONDS));
        tradeSuccessFeedback = getTradeFeedbackEffect(
                "success", SUCCESS_SOUND, 0.45, 1.2, SUCCESS_PARTICLE, 4);
        tradeFailureFeedback = getTradeFeedbackEffect(
                "failure", FAILURE_SOUND, 0.35, 0.7, FAILURE_PARTICLE, 3);
        refundShopCreation = plugin.getConfig().getBoolean("refund-shop-creation");
        enableEconomyLog = plugin.getConfig().getBoolean("enable-economy-log");
        ownerStatisticsDays = clamp(plugin.getConfig().getInt("owner-dashboard.statistics-days", 7), 1, 30);
        lowStockReminders = plugin.getConfig().getBoolean("owner-dashboard.low-stock-reminders", true);
        lowStockBundles = clamp(plugin.getConfig().getInt("owner-dashboard.low-stock-bundles", 2), 0, 64);
        lowStockCooldownMinutes = clamp(plugin.getConfig().getInt("owner-dashboard.cooldown-minutes", 60), 1, 1440);
        enableVendorMessages = plugin.getConfig().getBoolean("enable-vendor-messages");
        enableVendorBungeeMessages = plugin.getConfig().getBoolean("enable-vendor-bungee-messages");
        onlyShowShopsInSight = plugin.getConfig().getBoolean("only-show-shops-in-sight");
        appendPotionLevelToItemName = plugin.getConfig().getBoolean("append-potion-level-to-item-name");
        removeShopOnError = plugin.getConfig().getBoolean("remove-shop-on-error");
        hologramFixedBottom = plugin.getConfig().getBoolean("hologram-fixed-bottom");
        hologramLift = plugin.getConfig().getDouble("hologram-lift");
        hologramPanelWidth = clamp(plugin.getConfig().getInt("hologram-panel-width", 200), 40, 1024);
        hologramTextScale = normalizeHologramTextScale(
                plugin.getConfig().getDouble("hologram-text-scale", DEFAULT_HOLOGRAM_TEXT_SCALE));
        hologramBackgroundColor = getHologramBackgroundColor();
        hologramTextOpacity = normalizeHologramTextOpacity(
                plugin.getConfig().getInt("hologram-text-opacity", DEFAULT_HOLOGRAM_TEXT_OPACITY));
        hologramTextShadowed = plugin.getConfig().getBoolean("hologram-text-shadowed", false);
        hologramTextSeeThrough = plugin.getConfig().getBoolean("hologram-text-see-through", false);
        hologramTextAlignment = getHologramTextAlignment();
        hologramColors = HologramColorPalette.load(
                key -> plugin.getConfig().getString(HologramColorPalette.CONFIG_PREFIX + key),
                plugin.getLogger()::warning);
        hologramMaxItemNameLength = clamp(plugin.getConfig().getInt("hologram-max-item-name-length", 48), 0, 256);
        hologramMaxItemDetailEntries = clamp(plugin.getConfig().getInt(
                "hologram-max-item-detail-entries", DEFAULT_HOLOGRAM_MAX_ITEM_DETAIL_ENTRIES), 1, 32);
        hologramItemDetailsPerLine = clamp(plugin.getConfig().getInt(
                "hologram-item-details-per-line", DEFAULT_HOLOGRAM_ITEM_DETAILS_PER_LINE), 1, 4);
        hologramFixedFacing = plugin.getConfig().getBoolean("hologram-fixed-facing", true);
        floatingIconHeight = normalizeFloatingIconHeight(
                plugin.getConfig().getDouble("floating-icon-height", DEFAULT_FLOATING_ICON_HEIGHT));
        floatingIconScale = normalizeFloatingIconScale(
                plugin.getConfig().getDouble("floating-icon-scale", DEFAULT_FLOATING_ICON_SCALE));
        floatingIconBobbingEnabled = plugin.getConfig().getBoolean("floating-icon-bobbing-enabled", true);
        floatingIconBobAmplitude = normalizeFloatingIconBobAmplitude(plugin.getConfig().getDouble(
                "floating-icon-bob-amplitude", DEFAULT_FLOATING_ICON_BOB_AMPLITUDE));
        floatingIconBobPeriodSeconds = normalizeFloatingIconBobPeriodSeconds(plugin.getConfig().getDouble(
                "floating-icon-bob-period-seconds", DEFAULT_FLOATING_ICON_BOB_PERIOD_SECONDS));
        floatingIconRotationEnabled = plugin.getConfig().getBoolean("floating-icon-rotation-enabled", true);
        floatingIconRotationPeriodSeconds = normalizeFloatingIconRotationPeriodSeconds(
                plugin.getConfig().getDouble(
                        "floating-icon-rotation-period-seconds",
                        DEFAULT_FLOATING_ICON_ROTATION_PERIOD_SECONDS));
        maximalDistance = normalizeHologramDistance(plugin.getConfig().getDouble("maximal-distance", 2));
        maximalItemDistance = plugin.getConfig().getDouble("maximal-item-distance");
        shopCreationPriceNormal = plugin.getConfig().getDouble("shop-creation-price.normal");
        shopCreationPriceAdmin = plugin.getConfig().getDouble("shop-creation-price.admin");
        defaultLimit = plugin.getConfig().getInt("shop-limits.default");
        storefrontDisplayPanelWidth = normalizeStorefrontDisplayPanelWidth(
                plugin.getConfig().getInt(
                        "storefront-display.panel.width",
                        DEFAULT_STOREFRONT_DISPLAY_PANEL_WIDTH));
        storefrontDisplayPanelVerticalOffset = normalizeStorefrontDisplayPanelVerticalOffset(
                plugin.getConfig().getDouble(
                        "storefront-display.panel.vertical-offset",
                        DEFAULT_STOREFRONT_DISPLAY_PANEL_VERTICAL_OFFSET));
        storefrontDisplayInteractionEnabled = plugin.getConfig().getBoolean(
                "storefront-display.interaction.enabled", true);
        storefrontDisplayInteractionCooldownMillis =
                normalizeStorefrontDisplayInteractionCooldownMillis(
                        plugin.getConfig().getInt(
                                "storefront-display.interaction.cooldown-milliseconds",
                                DEFAULT_STOREFRONT_DISPLAY_INTERACTION_COOLDOWN_MILLIS));
        storefrontDisplayIconEnabled = plugin.getConfig().getBoolean(
                "storefront-display.icon.enabled", true);
        storefrontDisplayIconMaterial = getStorefrontDisplayIconMaterial();
        storefrontDisplayIconVerticalOffset = normalizeStorefrontDisplayIconVerticalOffset(
                plugin.getConfig().getDouble(
                        "storefront-display.icon.vertical-offset",
                        DEFAULT_STOREFRONT_DISPLAY_ICON_VERTICAL_OFFSET));
        storefrontDisplayIconHeight = normalizeStorefrontDisplayIconHeight(
                plugin.getConfig().getDouble(
                        "storefront-display.icon.height",
                        DEFAULT_STOREFRONT_DISPLAY_ICON_HEIGHT));
        storefrontDisplayIconScale = normalizeStorefrontDisplayIconScale(
                plugin.getConfig().getDouble(
                        "storefront-display.icon.scale",
                        DEFAULT_STOREFRONT_DISPLAY_ICON_SCALE));
        storefrontDisplayIconBobAmplitude = normalizeStorefrontDisplayIconBobAmplitude(
                plugin.getConfig().getDouble(
                        "storefront-display.icon.bob-amplitude",
                        DEFAULT_STOREFRONT_DISPLAY_ICON_BOB_AMPLITUDE));
        storefrontDisplayIconBobPeriodSeconds = normalizeStorefrontDisplayIconBobPeriodSeconds(
                plugin.getConfig().getDouble(
                        "storefront-display.icon.bob-period-seconds",
                        DEFAULT_STOREFRONT_DISPLAY_ICON_BOB_PERIOD_SECONDS));
        storefrontDisplayIconRotationPeriodSeconds =
                normalizeStorefrontDisplayIconRotationPeriodSeconds(
                        plugin.getConfig().getDouble(
                                "storefront-display.icon.rotation-period-seconds",
                                DEFAULT_STOREFRONT_DISPLAY_ICON_ROTATION_PERIOD_SECONDS));
        storefrontDisplayIconViewDistance = normalizeStorefrontDisplayIconViewDistance(
                plugin.getConfig().getDouble(
                        "storefront-display.icon.view-distance",
                        DEFAULT_STOREFRONT_DISPLAY_ICON_VIEW_DISTANCE));
        storefrontDisplayParticlesEnabled = plugin.getConfig().getBoolean(
                "storefront-display.particles.enabled", true);
        storefrontDisplayParticle = getStorefrontDisplayParticle();
        storefrontDisplayParticleDustOptions = storefrontDisplayParticle == Particle.DUST
                ? new Particle.DustOptions(
                        getStorefrontDisplayParticleColor(),
                        normalizeStorefrontDisplayParticleSize(plugin.getConfig().getDouble(
                                "storefront-display.particles.size",
                                DEFAULT_STOREFRONT_DISPLAY_PARTICLE_SIZE)))
                : null;
        storefrontDisplayParticleRadius = normalizeStorefrontDisplayParticleRadius(
                plugin.getConfig().getDouble(
                        "storefront-display.particles.radius",
                        DEFAULT_STOREFRONT_DISPLAY_PARTICLE_RADIUS));
        storefrontDisplayParticleCount = normalizeStorefrontDisplayParticleCount(
                plugin.getConfig().getInt(
                        "storefront-display.particles.count",
                        DEFAULT_STOREFRONT_DISPLAY_PARTICLE_COUNT));
        advertisingEnabled = plugin.getConfig().getBoolean("advertising.enabled", true);

        // Load these together with their language, catalogue, database and queue services.
        if (langReload) {
            cleanupEconomyLogDays = plugin.getConfig().getInt("cleanup-economy-log-days");
            languageFile = plugin.getConfig().getString("language-file");
            storefrontGlobalLocationScope = "GLOBAL".equalsIgnoreCase(plugin.getConfig().getString(
                    "storefront-discovery.location-scope", "MARKETPLACE"));
            storefrontMarketplaceWorld = plugin.getConfig().getString(
                    "storefront-discovery.marketplace-world", "general");
            storefrontMarketplaceRegion = plugin.getConfig().getString(
                    "storefront-discovery.marketplace-region", "shops");
            storefrontSearchCooldownMillis = clamp(plugin.getConfig().getInt(
                    "storefront-discovery.search-cooldown-milliseconds", 1500), 0, 10_000);
            storefrontSnapshotSeconds = clamp(plugin.getConfig().getInt(
                    "storefront-discovery.snapshot-seconds", 30), 5, 300);
            advertisingTokenCost = clamp(plugin.getConfig().getInt("advertising.token-cost", 5), 1, 64);
            advertisingPassDays = clamp(plugin.getConfig().getInt("advertising.pass-days", 7), 1, 90);
            advertisingBroadcastsPerPass = clamp(plugin.getConfig().getInt(
                    "advertising.broadcasts-per-pass", 3), 1, 30);
            advertisingOwnerCooldownHours = clamp(plugin.getConfig().getInt(
                    "advertising.owner-cooldown-hours", 24), 1, 168);
            advertisingGlobalCooldownMinutes = clamp(plugin.getConfig().getInt(
                    "advertising.global-cooldown-minutes", 30), 1, 1_440);
            advertisingMinimumOnlinePlayers = clamp(plugin.getConfig().getInt(
                    "advertising.minimum-online-players", 16), 1, 1_000);
            advertisingRequestTtlHours = clamp(plugin.getConfig().getInt(
                    "advertising.request-ttl-hours", 48), 1, 168);
            advertisingPollSeconds = clamp(plugin.getConfig().getInt(
                    "advertising.poll-seconds", 15), 5, 300);
            advertisingSound = plugin.getConfig().getString(
                    "advertising.sound", "minecraft:block.amethyst_block.chime");
            plugin.loadLanguages();
        }
    }

    static void loadTradeControls(ShopChest plugin, boolean firstLoad) {
        boolean confirm = plugin.getConfig().getBoolean("confirm-shopping");
        boolean invert = plugin.getConfig().getBoolean("invert-mouse-buttons");
        boolean changed = confirmShopping != confirm || invertMouseButtons != invert;
        confirmShopping = confirm;
        invertMouseButtons = invert;
        if (!firstLoad && changed) {
            plugin.invalidateTradeConfirmations();
        }
    }

    private int getHologramBackgroundColor() {
        final int opacity = clamp(plugin.getConfig().getInt("hologram-background-opacity", 112), 0, 255);
        final String configuredColor = plugin.getConfig().getString("hologram-background-color", "#315B7D");
        final String hexColor = configuredColor == null ? "" : configuredColor.strip().replaceFirst("^#", "");

        if (!hexColor.matches("[0-9a-fA-F]{6}")) {
            plugin.getLogger().warning("Invalid hologram-background-color '" + configuredColor
                    + "'. Using #315B7D.");
            return (opacity << 24) | 0x315B7D;
        }

        return (opacity << 24) | Integer.parseInt(hexColor, 16);
    }

    private TextDisplay.TextAlignment getHologramTextAlignment() {
        final String configuredAlignment = plugin.getConfig().getString(
                "hologram-text-alignment", TextDisplay.TextAlignment.CENTER.name());
        try {
            return TextDisplay.TextAlignment.valueOf(configuredAlignment == null
                    ? TextDisplay.TextAlignment.CENTER.name()
                    : configuredAlignment.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("Invalid hologram-text-alignment '" + configuredAlignment
                    + "'. Using CENTER.");
            return TextDisplay.TextAlignment.CENTER;
        }
    }

    private TradeFeedbackEffect getTradeFeedbackEffect(
            String outcome,
            String defaultSound,
            double defaultVolume,
            double defaultPitch,
            String defaultParticle,
            int defaultParticleCount) {
        final String prefix = "trade-feedback." + outcome + ".";
        return new TradeFeedbackEffect(
                plugin.getConfig().getBoolean(prefix + "enabled", true),
                getSound(prefix + "sound", defaultSound),
                getBoundedFloat(prefix + "volume", defaultVolume, 0, 2),
                getBoundedFloat(prefix + "pitch", defaultPitch, 0.5, 2),
                getParticle(prefix + "particle", defaultParticle),
                normalizeTradeFeedbackParticleCount(
                        plugin.getConfig().getInt(prefix + "particle-count", defaultParticleCount)));
    }

    private Sound getSound(String path, String fallback) {
        final String configured = plugin.getConfig().getString(path, fallback);
        if (configured == null || configured.isBlank() || configured.equalsIgnoreCase("none")) {
            return null;
        }

        final NamespacedKey key = NamespacedKey.fromString(configured);
        final Sound sound = key == null ? null : Registry.SOUND_EVENT.get(key);
        if (sound != null) {
            return sound;
        }

        plugin.getLogger().warning("Invalid " + path + " '" + configured + "'. Using " + fallback + ".");
        return Registry.SOUND_EVENT.get(NamespacedKey.fromString(fallback));
    }

    private Particle getParticle(String path, String fallback) {
        final String configured = plugin.getConfig().getString(path, fallback);
        if (configured == null || configured.isBlank() || configured.equalsIgnoreCase("none")) {
            return null;
        }

        final NamespacedKey key = NamespacedKey.fromString(configured);
        final Particle particle = key == null ? null : Registry.PARTICLE_TYPE.get(key);
        if (particle != null && particle.getDataType() == Void.class) {
            return particle;
        }

        plugin.getLogger().warning("Invalid data-free " + path + " '" + configured
                + "'. Using " + fallback + ".");
        return Registry.PARTICLE_TYPE.get(NamespacedKey.fromString(fallback));
    }

    private Particle getStorefrontDisplayParticle() {
        final String path = "storefront-display.particles.particle";
        final String configured = plugin.getConfig().getString(
                path, STOREFRONT_DISPLAY_PARTICLE);
        if (configured == null || configured.isBlank() || configured.equalsIgnoreCase("none")) {
            return null;
        }

        final NamespacedKey key = NamespacedKey.fromString(configured);
        final Particle particle = key == null ? null : Registry.PARTICLE_TYPE.get(key);
        if (particle != null
                && (particle.getDataType() == Void.class || particle == Particle.DUST)) {
            return particle;
        }

        plugin.getLogger().warning("Invalid storefront particle '" + configured
                + "'. Use a data-free particle, minecraft:dust, or none. Using "
                + STOREFRONT_DISPLAY_PARTICLE + ".");
        return Particle.DUST;
    }

    private Color getStorefrontDisplayParticleColor() {
        final String path = "storefront-display.particles.color";
        final String configured = plugin.getConfig().getString(
                path, STOREFRONT_DISPLAY_PARTICLE_COLOR);
        if (!HologramColorPalette.isHexColor(configured)) {
            plugin.getLogger().warning("Invalid " + path + " '" + configured
                    + "'. Using " + STOREFRONT_DISPLAY_PARTICLE_COLOR + ".");
            return Color.fromRGB(Integer.parseInt(
                    STOREFRONT_DISPLAY_PARTICLE_COLOR.substring(1), 16));
        }

        final String normalized = configured.strip().replaceFirst("^#", "");
        return Color.fromRGB(Integer.parseInt(normalized, 16));
    }

    private Material getStorefrontDisplayIconMaterial() {
        final String configured = plugin.getConfig().getString(
                "storefront-display.icon.material", STOREFRONT_DISPLAY_ICON_MATERIAL);
        final Material material = configured == null
                ? null
                : Material.matchMaterial(configured);
        if (material != null && material.isItem() && !material.isAir()) {
            return material;
        }

        plugin.getLogger().warning("Invalid storefront-display.icon.material '"
                + configured + "'. Using " + STOREFRONT_DISPLAY_ICON_MATERIAL + ".");
        return Material.END_CRYSTAL;
    }

    private float getBoundedFloat(String path, double fallback, double minimum, double maximum) {
        final double configured = plugin.getConfig().getDouble(path, fallback);
        return normalizeTradeFeedbackValue(configured, fallback, minimum, maximum);
    }

    private void addMissingModernDefaults() {
        boolean changed = false;
        if (!plugin.getConfig().contains("hologram-text-scale", true)) {
            plugin.getConfig().set("hologram-text-scale", DEFAULT_HOLOGRAM_TEXT_SCALE);
            changed = true;
        }
        changed |= addDefaultIfMissing("hologram-text-opacity", DEFAULT_HOLOGRAM_TEXT_OPACITY);
        changed |= addDefaultIfMissing("hologram-text-shadowed", false);
        changed |= addDefaultIfMissing("hologram-text-see-through", false);
        changed |= addDefaultIfMissing(
                "hologram-text-alignment", TextDisplay.TextAlignment.CENTER.name());
        changed |= addDefaultIfMissing(
                "hologram-max-item-detail-entries", DEFAULT_HOLOGRAM_MAX_ITEM_DETAIL_ENTRIES);
        changed |= addDefaultIfMissing(
                "hologram-item-details-per-line", DEFAULT_HOLOGRAM_ITEM_DETAILS_PER_LINE);
        changed |= addDefaultIfMissing("floating-icon-height", DEFAULT_FLOATING_ICON_HEIGHT);
        changed |= addDefaultIfMissing("floating-icon-scale", DEFAULT_FLOATING_ICON_SCALE);
        changed |= addDefaultIfMissing("floating-icon-bobbing-enabled", true);
        changed |= addDefaultIfMissing(
                "floating-icon-bob-amplitude", DEFAULT_FLOATING_ICON_BOB_AMPLITUDE);
        changed |= addDefaultIfMissing(
                "floating-icon-bob-period-seconds", DEFAULT_FLOATING_ICON_BOB_PERIOD_SECONDS);
        changed |= addDefaultIfMissing("floating-icon-rotation-enabled", true);
        changed |= addDefaultIfMissing(
                "floating-icon-rotation-period-seconds",
                DEFAULT_FLOATING_ICON_ROTATION_PERIOD_SECONDS);
        for (HologramColorPalette.Role role : HologramColorPalette.Role.values()) {
            final String path = HologramColorPalette.CONFIG_PREFIX + role.configKey();
            if (!plugin.getConfig().contains(path, true)) {
                plugin.getConfig().set(path, role.defaultHex());
                changed = true;
            }
        }
        changed |= addDefaultIfMissing("trade-feedback.success.enabled", true);
        changed |= addDefaultIfMissing("trade-feedback.success.sound", SUCCESS_SOUND);
        changed |= addDefaultIfMissing("trade-feedback.success.volume", 0.45);
        changed |= addDefaultIfMissing("trade-feedback.success.pitch", 1.2);
        changed |= addDefaultIfMissing("trade-feedback.success.particle", SUCCESS_PARTICLE);
        changed |= addDefaultIfMissing("trade-feedback.success.particle-count", 4);
        changed |= addDefaultIfMissing("trade-feedback.failure.enabled", true);
        changed |= addDefaultIfMissing("trade-feedback.failure.sound", FAILURE_SOUND);
        changed |= addDefaultIfMissing("trade-feedback.failure.volume", 0.35);
        changed |= addDefaultIfMissing("trade-feedback.failure.pitch", 0.7);
        changed |= addDefaultIfMissing("trade-feedback.failure.particle", FAILURE_PARTICLE);
        changed |= addDefaultIfMissing("trade-feedback.failure.particle-count", 3);
        changed |= addDefaultIfMissing(
                "trade-interaction-cooldown-milliseconds",
                DEFAULT_TRADE_INTERACTION_COOLDOWN_MILLIS);
        changed |= addDefaultIfMissing(
                "offline-revenue-notification-delay-seconds",
                DEFAULT_OFFLINE_REVENUE_NOTIFICATION_DELAY_SECONDS);
        changed |= addDefaultIfMissing("cmi-worth-price-warning.enabled", true);
        changed |= addDefaultIfMissing("cmi-worth-price-warning.warn-resale-risk", true);
        changed |= addDefaultIfMissing(
                "cmi-worth-price-warning.low-multiplier", DEFAULT_CMI_WORTH_LOW_MULTIPLIER);
        changed |= addDefaultIfMissing(
                "cmi-worth-price-warning.high-multiplier", DEFAULT_CMI_WORTH_HIGH_MULTIPLIER);
        changed |= addDefaultIfMissing("storefront-discovery.location-scope", "MARKETPLACE");
        changed |= addDefaultIfMissing("storefront-discovery.marketplace-world", "general");
        changed |= addDefaultIfMissing("storefront-discovery.marketplace-region", "shops");
        changed |= addDefaultIfMissing(
                "storefront-discovery.search-cooldown-milliseconds", 1500);
        changed |= addDefaultIfMissing("storefront-discovery.snapshot-seconds", 30);
        changed |= migrateStorefrontDisplayPresentationDefaults();
        changed |= addDefaultIfMissing(
                "storefront-display.panel.width",
                DEFAULT_STOREFRONT_DISPLAY_PANEL_WIDTH);
        changed |= addDefaultIfMissing(
                "storefront-display.panel.vertical-offset",
                DEFAULT_STOREFRONT_DISPLAY_PANEL_VERTICAL_OFFSET);
        changed |= addDefaultIfMissing("storefront-display.interaction.enabled", true);
        changed |= addDefaultIfMissing(
                "storefront-display.interaction.cooldown-milliseconds",
                DEFAULT_STOREFRONT_DISPLAY_INTERACTION_COOLDOWN_MILLIS);
        changed |= addDefaultIfMissing("storefront-display.icon.enabled", true);
        changed |= addDefaultIfMissing(
                "storefront-display.icon.material", STOREFRONT_DISPLAY_ICON_MATERIAL);
        changed |= addDefaultIfMissing(
                "storefront-display.icon.vertical-offset",
                DEFAULT_STOREFRONT_DISPLAY_ICON_VERTICAL_OFFSET);
        changed |= addDefaultIfMissing(
                "storefront-display.icon.height", DEFAULT_STOREFRONT_DISPLAY_ICON_HEIGHT);
        changed |= addDefaultIfMissing(
                "storefront-display.icon.scale", DEFAULT_STOREFRONT_DISPLAY_ICON_SCALE);
        changed |= addDefaultIfMissing(
                "storefront-display.icon.bob-amplitude",
                DEFAULT_STOREFRONT_DISPLAY_ICON_BOB_AMPLITUDE);
        changed |= addDefaultIfMissing(
                "storefront-display.icon.bob-period-seconds",
                DEFAULT_STOREFRONT_DISPLAY_ICON_BOB_PERIOD_SECONDS);
        changed |= addDefaultIfMissing(
                "storefront-display.icon.rotation-period-seconds",
                DEFAULT_STOREFRONT_DISPLAY_ICON_ROTATION_PERIOD_SECONDS);
        changed |= addDefaultIfMissing(
                "storefront-display.icon.view-distance",
                DEFAULT_STOREFRONT_DISPLAY_ICON_VIEW_DISTANCE);
        changed |= addDefaultIfMissing("storefront-display.particles.enabled", true);
        changed |= addDefaultIfMissing(
                "storefront-display.particles.particle", STOREFRONT_DISPLAY_PARTICLE);
        changed |= addDefaultIfMissing(
                "storefront-display.particles.color", STOREFRONT_DISPLAY_PARTICLE_COLOR);
        changed |= addDefaultIfMissing(
                "storefront-display.particles.size",
                DEFAULT_STOREFRONT_DISPLAY_PARTICLE_SIZE);
        changed |= addDefaultIfMissing(
                "storefront-display.particles.radius",
                DEFAULT_STOREFRONT_DISPLAY_PARTICLE_RADIUS);
        changed |= addDefaultIfMissing(
                "storefront-display.particles.count",
                DEFAULT_STOREFRONT_DISPLAY_PARTICLE_COUNT);
        changed |= addDefaultIfMissing("advertising.enabled", true);
        changed |= addDefaultIfMissing("advertising.token-cost", 5);
        changed |= addDefaultIfMissing("advertising.pass-days", 7);
        changed |= addDefaultIfMissing("advertising.broadcasts-per-pass", 3);
        changed |= addDefaultIfMissing("advertising.owner-cooldown-hours", 24);
        changed |= addDefaultIfMissing("advertising.global-cooldown-minutes", 30);
        changed |= addDefaultIfMissing("advertising.minimum-online-players", 16);
        changed |= addDefaultIfMissing("advertising.request-ttl-hours", 48);
        changed |= addDefaultIfMissing("advertising.poll-seconds", 15);
        changed |= addDefaultIfMissing(
                "advertising.sound", "minecraft:block.amethyst_block.chime");
        if (changed) {
            plugin.saveConfig();
        }
    }

    private boolean migrateStorefrontDisplayPresentationDefaults() {
        final String versionPath = "storefront-display.presentation-version";
        if (plugin.getConfig().contains(versionPath, true)
                && plugin.getConfig().getInt(versionPath, 1)
                >= STOREFRONT_DISPLAY_PRESENTATION_VERSION) {
            return false;
        }

        final String particlePath = "storefront-display.particles.particle";
        final String configuredParticle = plugin.getConfig().getString(particlePath);
        if (LEGACY_STOREFRONT_DISPLAY_PARTICLE_V1.equalsIgnoreCase(configuredParticle)
                || LEGACY_STOREFRONT_DISPLAY_PARTICLE_V2.equalsIgnoreCase(
                        configuredParticle)) {
            plugin.getConfig().set(particlePath, STOREFRONT_DISPLAY_PARTICLE);
        }

        final String panelOffsetPath = "storefront-display.panel.vertical-offset";
        if (plugin.getConfig().contains(panelOffsetPath, true)
                && Double.compare(
                        plugin.getConfig().getDouble(panelOffsetPath),
                        LEGACY_STOREFRONT_DISPLAY_PANEL_VERTICAL_OFFSET) == 0) {
            plugin.getConfig().set(
                    panelOffsetPath,
                    DEFAULT_STOREFRONT_DISPLAY_PANEL_VERTICAL_OFFSET);
        }

        final String countPath = "storefront-display.particles.count";
        if (plugin.getConfig().contains(countPath, true)
                && plugin.getConfig().getInt(countPath)
                == LEGACY_STOREFRONT_DISPLAY_PARTICLE_COUNT) {
            plugin.getConfig().set(countPath, DEFAULT_STOREFRONT_DISPLAY_PARTICLE_COUNT);
        }
        plugin.getConfig().set(versionPath, STOREFRONT_DISPLAY_PRESENTATION_VERSION);
        return true;
    }

    private boolean addDefaultIfMissing(String path, Object value) {
        if (plugin.getConfig().contains(path, true)) {
            return false;
        }
        plugin.getConfig().set(path, value);
        return true;
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(value, maximum));
    }

    static double normalizeHologramDistance(double value) {
        // Sight checks step through each block on the server thread.
        return boundedFinite(value, 2, 0, MAXIMUM_HOLOGRAM_DISTANCE);
    }

    static float normalizeHologramTextScale(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_HOLOGRAM_TEXT_SCALE;
        }
        return (float) Math.max(MINIMUM_HOLOGRAM_TEXT_SCALE,
                Math.min(value, MAXIMUM_HOLOGRAM_TEXT_SCALE));
    }

    static int normalizeHologramTextOpacity(int value) {
        return clamp(value, 0, 255);
    }

    static double normalizeFloatingIconHeight(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_FLOATING_ICON_HEIGHT;
        }
        return Math.max(0.25D, Math.min(value, 4.0D));
    }

    static float normalizeFloatingIconScale(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_FLOATING_ICON_SCALE;
        }
        return (float) Math.max(0.1D, Math.min(value, 2.0D));
    }

    static float normalizeFloatingIconBobAmplitude(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_FLOATING_ICON_BOB_AMPLITUDE;
        }
        return (float) Math.max(0.0D, Math.min(value, 0.5D));
    }

    static double normalizeFloatingIconBobPeriodSeconds(double value) {
        return normalizeFloatingIconPeriod(
                value, DEFAULT_FLOATING_ICON_BOB_PERIOD_SECONDS, 0.5D, 60.0D);
    }

    static double normalizeFloatingIconRotationPeriodSeconds(double value) {
        return normalizeFloatingIconPeriod(
                value, DEFAULT_FLOATING_ICON_ROTATION_PERIOD_SECONDS, 0.5D, 120.0D);
    }

    static double normalizeStorefrontDisplayIconHeight(double value) {
        return boundedFinite(
                value, DEFAULT_STOREFRONT_DISPLAY_ICON_HEIGHT, 1.25D, 4.5D);
    }

    static double normalizeStorefrontDisplayPanelVerticalOffset(double value) {
        return boundedFinite(
                value, DEFAULT_STOREFRONT_DISPLAY_PANEL_VERTICAL_OFFSET, -1.0D, 1.0D);
    }

    static int normalizeStorefrontDisplayPanelWidth(int value) {
        return clamp(value, 120, 512);
    }

    static int normalizeStorefrontDisplayInteractionCooldownMillis(int value) {
        return clamp(value, 1_000, 30_000);
    }

    static double normalizeStorefrontDisplayIconVerticalOffset(double value) {
        return boundedFinite(
                value, DEFAULT_STOREFRONT_DISPLAY_ICON_VERTICAL_OFFSET, -1.0D, 1.0D);
    }

    static float normalizeStorefrontDisplayIconScale(double value) {
        return (float) boundedFinite(
                value, DEFAULT_STOREFRONT_DISPLAY_ICON_SCALE, 0.1D, 1.5D);
    }

    static float normalizeStorefrontDisplayIconBobAmplitude(double value) {
        return (float) boundedFinite(
                value, DEFAULT_STOREFRONT_DISPLAY_ICON_BOB_AMPLITUDE, 0.0D, 0.35D);
    }

    static double normalizeStorefrontDisplayIconBobPeriodSeconds(double value) {
        return boundedFinite(
                value, DEFAULT_STOREFRONT_DISPLAY_ICON_BOB_PERIOD_SECONDS, 0.5D, 30.0D);
    }

    static double normalizeStorefrontDisplayIconRotationPeriodSeconds(double value) {
        return boundedFinite(
                value,
                DEFAULT_STOREFRONT_DISPLAY_ICON_ROTATION_PERIOD_SECONDS,
                0.5D,
                120.0D);
    }

    static double normalizeStorefrontDisplayIconViewDistance(double value) {
        return boundedFinite(
                value, DEFAULT_STOREFRONT_DISPLAY_ICON_VIEW_DISTANCE, 2.0D, 64.0D);
    }

    static double normalizeStorefrontDisplayParticleRadius(double value) {
        return boundedFinite(
                value, DEFAULT_STOREFRONT_DISPLAY_PARTICLE_RADIUS, 1.0D, 16.0D);
    }

    static int normalizeStorefrontDisplayParticleCount(int value) {
        return clamp(value, 0, 8);
    }

    static float normalizeStorefrontDisplayParticleSize(double value) {
        return (float) boundedFinite(
                value, DEFAULT_STOREFRONT_DISPLAY_PARTICLE_SIZE, 0.25D, 2.0D);
    }

    private static double boundedFinite(
            double value,
            double fallback,
            double minimum,
            double maximum
    ) {
        final double finite = Double.isFinite(value) ? value : fallback;
        return Math.max(minimum, Math.min(finite, maximum));
    }

    private static double normalizeFloatingIconPeriod(
            double value,
            double fallback,
            double minimum,
            double maximum
    ) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(minimum, Math.min(value, maximum));
    }

    static float normalizeTradeFeedbackValue(double value, double fallback, double minimum, double maximum) {
        final double finiteValue = Double.isFinite(value) ? value : fallback;
        return (float) Math.max(minimum, Math.min(finiteValue, maximum));
    }

    static int normalizeTradeFeedbackParticleCount(int value) {
        return clamp(value, 0, 16);
    }

    static int normalizeTradeInteractionCooldownMillis(int value) {
        return clamp(value, 0, 5_000);
    }

    static int normalizeOfflineRevenueNotificationDelaySeconds(int value) {
        return clamp(value, 0, 30);
    }

    static double normalizeCmiWorthLowMultiplier(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_CMI_WORTH_LOW_MULTIPLIER;
        }
        return Math.max(0.01D, Math.min(value, 1.0D));
    }

    static double normalizeCmiWorthHighMultiplier(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_CMI_WORTH_HIGH_MULTIPLIER;
        }
        return Math.max(1.0D, Math.min(value, 10_000.0D));
    }

}
