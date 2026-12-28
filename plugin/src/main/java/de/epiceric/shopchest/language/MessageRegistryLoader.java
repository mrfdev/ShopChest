package de.epiceric.shopchest.language;

import de.epiceric.shopchest.utils.LegacyColorUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Map;

public class MessageRegistryLoader {

    private static final String OFFLINE_REVENUE_PATH = "message.revenue-while-offline.summary";
    private static final String OLD_OFFLINE_REVENUE_EN =
            "&6While you were offline &8- &7Shop revenue: &f%REVENUE%";
    private static final String OLD_OFFLINE_REVENUE_DE =
            "&6W\u00e4hrend du offline warst &8- &7Shop-Umsatz: &f%REVENUE%";

    private final Map<String, String> storedMessages;
    private final Map<String, String> localizedDefaults;

    public MessageRegistryLoader(@NotNull Map<String, String> storedMessages) {
        this(storedMessages, Map.of());
    }

    MessageRegistryLoader(Map<String, String> storedMessages, Map<String, String> localizedDefaults) {
        this.storedMessages = storedMessages;
        this.localizedDefaults = localizedDefaults;
    }

    @NotNull
    public String[] getMessages() {
        final String[] messages = new String[Message.values().length];
        // Add ShopChest Messages
        registerAll(messages);
        return messages;
    }

    private void registerAll(@NotNull String[] messages) {
        register(messages, Message.SHOP_CREATED, "message.shop-created", "&aShop saved. &7Creation fee &f%CREATION-PRICE%",
                "&6You were withdrawn &c%CREATION-PRICE% &6to create this shop.", "&6Dir wurden &c%CREATION-PRICE% &6abgenommen, um diesen Shop zu erstellen.");
        register(messages, Message.ADMIN_SHOP_CREATED, "message.admin-shop-created", "&aAdmin shop saved. &7Creation fee &f%CREATION-PRICE%",
                "&6You were withdrawn &c%CREATION-PRICE% &6to create this admin shop.", "&6Dir wurden &c%CREATION-PRICE% &6abgenommen, um diesen Admin Shop zu erstellen.");
        register(messages, Message.SHOP_CREATION_FEE, "message.shop-creation-fee", "&7Creation fee &f%CREATION-PRICE%");
        register(messages, Message.SHOP_TERMS, "message.shop-terms", "&f%AMOUNT%x %ITEMNAME% &8| &7Customer pays &f%BUY-PRICE% &8| &7Customer receives &f%SELL-PRICE%");
        register(messages, Message.SHOP_RESTOCK, "message.shop-restock", "&7Keep at least one full bundle of matching items in the container for customers to buy.");
        register(messages, Message.SHOP_LEAVE_ROOM, "message.shop-leave-room", "&7Leave room in the container and keep enough money to pay customers who sell to you.");
        register(messages, Message.SHOP_STOCK_AND_ROOM, "message.shop-stock-and-room", "&7Keep matching stock for buyers. Leave room and keep enough money to pay sellers.");
        register(messages, Message.SHOP_EDITED, "message.shop-edited", "&aShop updated. &f%AMOUNT%x %ITEMNAME% &8| &7Customer pays &f%BUY-PRICE% &8| &7Customer receives &f%SELL-PRICE%",
                "&aShop updated: &f%AMOUNT%x %ITEMNAME% &8| &7Buy &f%BUY-PRICE% &8| &7Sell &f%SELL-PRICE%", "&aShop aktualisiert: &f%AMOUNT%x %ITEMNAME% &8| &7Kauf &f%BUY-PRICE% &8| &7Verkauf &f%SELL-PRICE%");
        register(messages, Message.SHOP_EDIT_PENDING, "message.shop-edit-pending", "&eThat shop is already being updated. Try again in a moment.");
        register(messages, Message.SHOP_EDIT_FAILED, "message.shop-edit-failed", "&cThe shop could not be updated. Its previous settings are still active.");
        register(messages, Message.SHOP_DISPLAY_ORIENTATION_UPDATED, "message.shop-display-orientation-updated", "&aThe shop hologram and icon now face &f%VALUE%&a.");
        register(messages, Message.SHOP_DISPLAY_ORIENTATION_RESET, "message.shop-display-orientation-reset", "&aThe shop hologram and icon now use the container's automatic orientation.");
        register(messages, Message.SHOP_DISPLAY_ORIENTATION_FAILED, "message.shop-display-orientation-failed", "&cThe shop display orientation could not be changed.");
        register(messages, Message.CHEST_ALREADY_SHOP, "message.chest-already-shop", "&cChest already shop.");
        register(messages, Message.CHEST_BLOCKED, "message.chest-blocked", "&cThere must not be a block above the chest.");
        register(messages, Message.DOUBLE_CHEST_BLOCKED, "message.double-chest-blocked", "&cThere must not be a block above the chest.");
        register(messages, Message.SHOP_REMOVED, "message.shop-removed", "&6Shop removed.");
        register(messages, Message.SHOP_REMOVED_REFUND, "message.shop-removed-refund", "&6Shop removed. You were refunded &c%CREATION-PRICE%&6.");
        register(messages, Message.ALL_SHOPS_REMOVED, "message.all-shops-removed", "&6Removed all (&c%AMOUNT%&6) shop/s of &c%VENDOR%&6.");
        register(messages, Message.CHEST_NO_SHOP, "message.chest-no-shop", "&cChest is not a shop.");
        register(messages, Message.SHOP_CREATE_NOT_ENOUGH_MONEY, "message.shop-create-not-enough-money", "&cNot enough money. You need &6%CREATION-PRICE% &cto create a shop.");
        register(messages, Message.SHOP_INFO_ID, "message.shopInfo.id", "&6Unique shop ID: &e#%SHOP-ID%");
        register(messages, Message.SHOP_INFO_VENDOR, "message.shopInfo.vendor", "&6Vendor: &e%VENDOR%");
        register(messages, Message.SHOP_INFO_PRODUCT, "message.shopInfo.product", "&6Product: &e%AMOUNT% x %ITEMNAME%");
        register(messages, Message.SHOP_INFO_ITEM_DETAILS, "message.shopInfo.item-details", "&6Details: %ITEM-DETAILS%");
        register(messages, Message.SHOP_INFO_STOCK, "message.shopInfo.stock", "&6In Stock: &e%STOCK%");
        register(messages, Message.SHOP_INFO_CHEST_SPACE, "message.shopInfo.chest-space", "&6Space in chest: &e%CHEST-SPACE%");
        register(messages, Message.SHOP_INFO_PRICE, "message.shopInfo.price", "&7Customer pays &f%BUY-PRICE% &8| &7Customer receives &f%SELL-PRICE%",
                "&6Price: Buy: &e%BUY-PRICE%&6 Sell: &e%SELL-PRICE%", "&6Preis: Kauf: &e%BUY-PRICE%&6 Verkauf: &e%SELL-PRICE%");
        register(messages, Message.SHOP_INFO_DISABLED, "message.shopInfo.disabled", "&7Disabled");
        register(messages, Message.SHOP_INFO_NORMAL, "message.shopInfo.is-normal", "&6Type: &eNormal");
        register(messages, Message.SHOP_INFO_ADMIN, "message.shopInfo.is-admin", "&6Type: &eAdmin");
        register(messages, Message.BUY_SELL_DISABLED, "message.buy-and-sell-disabled", "&cYou can't create a shop with buying and selling disabled.");
        register(messages, Message.BUY_SUCCESS, "message.buy-success", "&aYou bought &6%AMOUNT% x %ITEMNAME%&a for &6%BUY-PRICE%&a from &6%VENDOR%&a.");
        register(messages, Message.BUY_SUCCESS_ADMIN, "message.buy-success-admin", "&aYou bought &6%AMOUNT% x %ITEMNAME%&a for &6%BUY-PRICE%&a.");
        register(messages, Message.SELL_SUCCESS, "message.sell-success", "&aYou sold &6%AMOUNT% x %ITEMNAME%&a for &6%SELL-PRICE%&a to &6%VENDOR%&a.");
        register(messages, Message.SELL_SUCCESS_ADMIN, "message.sell-success-admin", "&aYou sold &6%AMOUNT% x %ITEMNAME%&a for &6%SELL-PRICE%&a.");
        register(messages, Message.SOMEONE_BOUGHT, "message.someone-bought", "&6%PLAYER% &abought &6%AMOUNT% x %ITEMNAME%&a for &6%BUY-PRICE%&a from your shop.");
        register(messages, Message.SOMEONE_SOLD, "message.someone-sold", "&6%PLAYER% &asold &6%AMOUNT% x %ITEMNAME%&a for &6%SELL-PRICE%&a to your shop.");
        register(messages, Message.REVENUE_WHILE_OFFLINE, OFFLINE_REVENUE_PATH, "&6While you were offline &8- &7Shop revenue: &a%REVENUE%");
        register(messages, Message.REVENUE_WHILE_OFFLINE_ACTION, "message.revenue-while-offline.action", "&b&n[View recent trades]");
        register(messages, Message.REVENUE_WHILE_OFFLINE_HOVER, "message.revenue-while-offline.hover", "&7Click to run &f/%COMMAND% recent &7and review the transactions behind this total.");
        register(messages, Message.NOT_ENOUGH_INVENTORY_SPACE, "message.not-enough-inventory-space", "&cTo buy &f%AMOUNT%x %ITEMNAME%&c, make room for &f%VALUE% &cmore. You have space for &f%CHEST-SPACE%&c.",
                "&cNot enough space in inventory.", "&cNicht genug Platz im Inventar.");
        register(messages, Message.CHEST_NOT_ENOUGH_INVENTORY_SPACE, "message.chest-not-enough-inventory-space", "&cYou tried to sell &f%AMOUNT%x %ITEMNAME%&c. This shop has room for &f%CHEST-SPACE%&c. Try another shop.",
                "&cShop is full.", "&cShop ist voll.");
        register(messages, Message.NOT_ENOUGH_MONEY, "message.not-enough-money", "&cYou need &f%BUY-PRICE% &cto buy. You are short by &f%SHORTFALL%&c.",
                "&cNot enough money.", "&cNicht genug Geld.");
        register(messages, Message.BALANCE_UNAVAILABLE, "message.balance-unavailable", "&cThe balance check failed. No payment was made. Try again later.");
        register(messages, Message.AUTOSELL_BUY_BLOCKED, "message.autosell-buy-blocked", "&cYou cannot buy this while AutoSell is on. Run &e/autosell toggle &cto turn it off first.");
        register(messages, Message.AUTOSELL_BUY_BUSY, "message.autosell-buy-busy", "&cAutoSell is finishing a change. Please wait and try buying again. Nothing was spent.");
        register(messages, Message.AUTOSELL_BUY_UNAVAILABLE, "message.autosell-buy-unavailable", "&cAutoSell safety could not be checked. Please contact staff before buying. Nothing was spent.");
        register(messages, Message.NOT_ENOUGH_ITEMS, "message.not-enough-items", "&cTo sell &f%AMOUNT%x %ITEMNAME%&c, bring &f%VALUE% &cmore. You have &f%STOCK% &cmatching.",
                "&cNot enough items.", "&cNicht genug Items.");
        register(messages, Message.VENDOR_NOT_ENOUGH_MONEY, "message.vendor-not-enough-money", "&cThis shop cannot pay for your items right now. Try another shop.",
                "&cVendor has not enough money.", "&cVerkäufer hat nicht genug Geld.");
        register(messages, Message.OUT_OF_STOCK, "message.out-of-stock", "&cYou tried to buy &f%AMOUNT%x %ITEMNAME%&c. Only &f%STOCK% &cin stock. Try another shop or check back later.",
                "&cShop out of stock.", "&cShop ausverkauft.");
        register(messages, Message.HOLOGRAM_OUT_OF_STOCK, "message.hologram-out-of-stock", "[Out of stock]");
        register(messages, Message.HOLOGRAM_MORE_ITEM_DETAILS, "message.hologram-more-item-details", "+%DETAIL-COUNT% more");
        register(messages, Message.VENDOR_OUT_OF_STOCK, "message.vendor-out-of-stock", "&cYour shop that sells &6%AMOUNT% x %ITEMNAME% &cis out of stock.");
        register(messages, Message.ERROR_OCCURRED, "message.error-occurred", "&cAn error occurred: %ERROR%");
        register(messages, Message.AMOUNT_PRICE_NOT_NUMBER, "message.amount-and-price-not-number", "&cAmount and price must be a number.");
        register(messages, Message.AMOUNT_IS_ZERO, "message.amount-is-zero", "&cAmount must be greater than 0.");
        register(messages, Message.PRICES_INVALID, "message.prices-invalid", "&cPrices must be finite numbers greater than or equal to 0.");
        register(messages, Message.EDIT_UNKNOWN_FIELD, "message.edit-unknown-field", "&cChoose one setting to edit: amount, buy, sell, or holograms.");
        register(messages, Message.EDIT_UNKNOWN_HOLOGRAM_ORIENTATION, "message.edit-unknown-hologram-orientation", "&cChoose a hologram orientation: reset, faceme, north, south, east, or west.");
        register(messages, Message.PRICES_CONTAIN_DECIMALS, "message.prices-contain-decimals", "&cPrices must not contain decimals.");
        register(messages, Message.NO_ITEM_IN_HAND, "message.no-item-in-hand", "&cHold the exact item you want to trade, then try again.",
                "&cNo item in hand", "&cKein Item in der Hand.");
        register(messages, Message.CLICK_CHEST_CREATE, "message.click-chest-to-create-shop", "&aRight-click a supported container within 15 seconds. Wait for the save confirmation before adding stock.",
                "&aClick a supported container within 15 seconds to create a shop.", "&aKlicke innerhalb von 15 Sekunden auf einen unterstützten Behälter, um einen Shop zu erstellen.");
        register(messages, Message.CLICK_CHEST_EDIT, "message.click-shop-to-edit", "&aClick one of your shops within 15 seconds to apply the change.");
        register(messages, Message.CLICK_CHEST_REMOVE, "message.click-chest-to-remove-shop", "&aClick a shop within 15 seconds to remove it.");
        register(messages, Message.CLICK_CHEST_INFO, "message.click-chest-for-info", "&aNo shop in sight. Click a shop within 15 seconds to retrieve information.");
        register(messages, Message.CLICK_CHEST_OPEN, "message.click-chest-to-open-shop", "&aClick a shop within 15 seconds to open it.");
        register(messages, Message.CLICK_TO_CONFIRM, "message.click-to-confirm", "&a%VALUE% again within %TIME% seconds to confirm.",
                "&aClick again to confirm.", "&aKlicke noch einmal zum Bestätigen.");
        register(messages, Message.CONFIRM_BUY, "message.confirm-buy", "&eBuy &f%AMOUNT%x %ITEMNAME% &efor &f%BUY-PRICE%&e?");
        register(messages, Message.CONFIRM_SELL, "message.confirm-sell", "&eSell &f%AMOUNT%x %ITEMNAME% &efor &f%SELL-PRICE%&e?");
        register(messages, Message.LEFT_CLICK, "message.left-click", "Left-click");
        register(messages, Message.RIGHT_CLICK, "message.right-click", "Right-click");
        register(messages, Message.SNEAK_LEFT_CLICK, "message.sneak-left-click", "Sneak and left-click");
        register(messages, Message.SNEAK_RIGHT_CLICK, "message.sneak-right-click", "Sneak and right-click");
        register(messages, Message.OPENED_SHOP, "message.opened-shop", "&aYou opened %VENDOR%'s shop.");
        register(messages, Message.CANNOT_BREAK_SHOP, "message.cannot-break-shop", "&cYou can't break a shop.");
        register(messages, Message.CANNOT_SELL_BROKEN_ITEM, "message.cannot-sell-broken-item", "&cYou can't sell a broken item.");
        register(messages, Message.BUY_PRICE_TOO_LOW, "message.buy-price-too-low", "&cThe buy price must be higher than %MIN-PRICE%.");
        register(messages, Message.SELL_PRICE_TOO_LOW, "message.sell-price-too-low", "&cThe sell price must be higher than %MIN-PRICE%.");
        register(messages, Message.BUY_PRICE_TOO_HIGH, "message.buy-price-too-high", "&cThe buy price must be lower than %MAX-PRICE%.");
        register(messages, Message.SELL_PRICE_TOO_HIGH, "message.sell-price-too-high", "&cThe sell price must be lower than %MAX-PRICE%.");
        register(messages, Message.CMI_WORTH_RESALE_RISK, "message.cmi-worth.resale-risk", "&6CMI price check: &e%ITEMNAME% &7costs &f%UNIT-PRICE% &7each here, below CMI's &a/sell &7worth of &f%CMI-WORTH%&7. Players could resell it for profit.");
        register(messages, Message.CMI_WORTH_CUSTOMER_HIGH, "message.cmi-worth.customer-high", "&6CMI price check: &e%ITEMNAME% &7costs &f%UNIT-PRICE% &7each here (&f%MULTIPLIER%x &7its CMI worth of &f%CMI-WORTH%&7). Check that this is intentional.");
        register(messages, Message.CMI_WORTH_SHOP_LOW, "message.cmi-worth.shop-low", "&6CMI price check: &7Your shop pays &f%UNIT-PRICE% &7per &e%ITEMNAME%&7, only &f%MULTIPLIER%x &7its CMI worth of &f%CMI-WORTH%&7.");
        register(messages, Message.CMI_WORTH_SHOP_HIGH, "message.cmi-worth.shop-high", "&6CMI price check: &7Your shop pays &f%UNIT-PRICE% &7per &e%ITEMNAME%&7 (&f%MULTIPLIER%x &7its CMI worth of &f%CMI-WORTH%&7). Check that this is intentional.");
        register(messages, Message.BUYING_DISABLED, "message.buying-disabled", "&cBuying is disabled at this shop.");
        register(messages, Message.SELLING_DISABLED, "message.selling-disabled", "&cSelling is disabled at this shop.");
        register(messages, Message.RELOADED_SHOPS, "message.reloaded-shops", "&aSuccessfully reloaded %AMOUNT% shop/s.");
        register(messages, Message.SHOP_LIMIT_REACHED, "message.shop-limit-reached", "&cYou reached your limit of &6%LIMIT% &cshop/s.");
        register(messages, Message.OCCUPIED_SHOP_SLOTS, "message.occupied-shop-slots", "&6You have &c%AMOUNT%/%LIMIT% &6shop slot/s occupied.");
        register(messages, Message.CANNOT_SELL_ITEM, "message.cannot-sell-item", "&cYou cannot create a shop with this item.");
        register(messages, Message.USE_IN_CREATIVE, "message.use-in-creative", "&cYou cannot use a shop in creative mode.");
        register(messages, Message.SELECT_ITEM, "message.select-item", "&aOpen your inventory, and drop an item to select it.");
        register(messages, Message.ITEM_SELECTED, "message.item-selected", "&aItem has been selected: &6%ITEMNAME%");
        register(messages, Message.CREATION_CANCELLED, "message.creation-cancelled", "&cShop creation has been cancelled.");
        register(messages, Message.NO_PERMISSION_CREATE, "message.noPermission.create", "&cYou don't have permission to create a shop.");
        register(messages, Message.NO_PERMISSION_CREATE_ADMIN, "message.noPermission.create-admin", "&cYou don't have permission to create an admin shop.");
        register(messages, Message.NO_PERMISSION_CREATE_PROTECTED, "message.noPermission.create-protected", "&cYou don't have permission to create a shop on a protected chest.");
        register(messages, Message.NO_PERMISSION_EDIT, "message.noPermission.edit", "&cYou don't have permission to use those trade settings for this item.");
        register(messages, Message.NO_PERMISSION_EDIT_OTHERS, "message.noPermission.edit-others", "&cYou can only edit shops that you own.");
        register(messages, Message.NO_PERMISSION_EDIT_ADMIN, "message.noPermission.edit-admin", "&cYou don't have permission to edit an admin shop.");
        register(messages, Message.NO_PERMISSION_OPEN_OTHERS, "message.noPermission.open-others", "&cYou don't have permission to open this chest.");
        register(messages, Message.NO_PERMISSION_BUY, "message.noPermission.buy", "&cYou don't have permission to buy something.");
        register(messages, Message.NO_PERMISSION_SELL, "message.noPermission.sell", "&cYou don't have permission to sell something.");
        register(messages, Message.NO_PERMISSION_BUY_HERE, "message.noPermission.buy-here", "&cYou don't have permission to buy something here.");
        register(messages, Message.NO_PERMISSION_SELL_HERE, "message.noPermission.sell-here", "&cYou don't have permission to sell something here.");
        register(messages, Message.NO_PERMISSION_REMOVE_OTHERS, "message.noPermission.remove-others", "&cYou don't have permission to remove this shop.");
        register(messages, Message.NO_PERMISSION_REMOVE_ADMIN, "message.noPermission.remove-admin", "&cYou don't have permission to remove an admin shop.");
        register(messages, Message.NO_PERMISSION_RELOAD, "message.noPermission.reload", "&cYou don't have permission to reload the shops.");
        register(messages, Message.NO_PERMISSION_CONFIG, "message.noPermission.config", "&cYou don't have permission to change configuration values.");
        register(messages, Message.NO_PERMISSION_EXTEND_OTHERS, "message.noPermission.extend-others", "&cYou don't have permission to extend this chest.");
        register(messages, Message.NO_PERMISSION_EXTEND_PROTECTED, "message.noPermission.extend-protected", "&cYou don't have permission to extend this chest to here.");
        register(messages, Message.COMMAND_DESC_HEADER, "message.commandDescription.header", "&6==== &c/%COMMAND% &6Help");
        register(messages, Message.COMMAND_DESC_FOOTER, "message.commandDescription.footer", "&6==== End");
        register(messages, Message.COMMAND_DESC_CREATE, "message.commandDescription.create", "&a/%COMMAND% create <amount> <buy-price> <sell-price> - Create a shop.");
        register(messages, Message.COMMAND_DESC_CREATE_ADMIN, "message.commandDescription.create-admin", "&a/%COMMAND% create <amount> <buy-price> <sell-price> [admin] - Create a shop.");
        register(messages, Message.COMMAND_DESC_REMOVE, "message.commandDescription.remove", "&a/%COMMAND% remove - Remove a shop.");
        register(messages, Message.COMMAND_DESC_INFO, "message.commandDescription.info-plugin", "&a/%COMMAND% info - View ShopChest information and documentation.");
        register(messages, Message.COMMAND_DESC_INSPECT, "message.commandDescription.inspect", "&a/%COMMAND% inspect - Retrieve information about a shop.");
        register(messages, Message.COMMAND_DESC_REMOVEALL, "message.commandDescription.removeall", "&a/%COMMAND% removeall - Remove all shops of a player.");
        register(messages, Message.COMMAND_DESC_RELOAD, "message.commandDescription.reload", "&a/%COMMAND% reload - Reload shops.");
        register(messages, Message.COMMAND_DESC_LIMITS, "message.commandDescription.limits", "&a/%COMMAND% limits - View shop limits.");
        register(messages, Message.COMMAND_DESC_OPEN, "message.commandDescription.open", "&a/%COMMAND% open - Open a shop.");
        register(messages, Message.COMMAND_DESC_CONFIG, "message.commandDescription.config", "&a/%COMMAND% config <set|add|remove> <property> <value> - Change configuration values.");
        register(messages, Message.CHANGED_CONFIG_SET, "message.config.set", "&6Changed &a%PROPERTY% &6to &a%VALUE%&6.");
        register(messages, Message.CHANGED_CONFIG_REMOVED, "message.config.removed", "&6Removed &a%VALUE% &6from &a%PROPERTY%&6.");
        register(messages, Message.CHANGED_CONFIG_ADDED, "message.config.added", "&6Added &a%VALUE% &6to &a%PROPERTY%&6.");
        register(messages, Message.HELP_HEADER, "message.help.header", "&6ShopChest &fCommands");
        register(messages, Message.HELP_PLAYER_HEADER, "message.help.player-header", "&ePlayer commands");
        register(messages, Message.HELP_STAFF_HEADER, "message.help.staff-header", "&cStaff commands");
        register(messages, Message.HELP_FOOTER, "message.help.footer", "&7Need setup help? Use &b/%COMMAND% info&7.");
        register(messages, Message.HELP_COMMAND_HELP, "message.help.command.help", "&a/%COMMAND% help &7- Show commands available to you.");
        register(messages, Message.HELP_COMMAND_CREATE, "message.help.command.create", "&a/%COMMAND% create &7- Guided setup. Shortcut &a/%COMMAND% create <amount> <buy-price> <sell-price>",
                "&a/%COMMAND% create <amount> <buy-price> <sell-price> &7- Create a shop using your held item.", "&a/%COMMAND% create <Anzahl> <Kaufpreis> <Verkaufspreis> &7- Erstellt einen Shop mit dem Item in deiner Hand.");
        register(messages, Message.HELP_COMMAND_CREATE_ADMIN, "message.help.command.create-admin", "&a/%COMMAND% create &7- Guided setup. Direct setup &a/%COMMAND% create <amount> <buy-price> <sell-price> [normal|admin]",
                "&a/%COMMAND% create <amount> <buy-price> <sell-price> [normal|admin] &7- Create a player or admin shop.", "&a/%COMMAND% create <Anzahl> <Kaufpreis> <Verkaufspreis> [normal|admin] &7- Erstellt einen Spieler- oder Admin-Shop.");
        register(messages, Message.HELP_COMMAND_EDIT, "message.help.command.edit", "&a/%COMMAND% edit <amount|buy|sell|holograms> <value> &7- Change one setting, then click one of your shops.");
        register(messages, Message.HELP_COMMAND_REMOVE, "message.help.command.remove", "&a/%COMMAND% remove &7- Click one of your shops to remove it.");
        register(messages, Message.HELP_COMMAND_INFO, "message.help.command.info", "&a/%COMMAND% info &7- Learn how ShopChest works and open the player guide.");
        register(messages, Message.HELP_COMMAND_INSPECT, "message.help.command.inspect", "&a/%COMMAND% inspect &7- Inspect the shop in sight, or click to select one.");
        register(messages, Message.HELP_COMMAND_LIMITS, "message.help.command.limits", "&a/%COMMAND% limits &7- View your used and available shop slots.");
        register(messages, Message.HELP_COMMAND_OPEN, "message.help.command.open", "&a/%COMMAND% open &7- Click one of your shops to open its chest.");
        register(messages, Message.HELP_COMMAND_REMOVEALL, "message.help.command.removeall", "&a/%COMMAND% removeall <player> &7- Remove all shops owned by a player. &8[shopchest.remove.other]");
        register(messages, Message.HELP_COMMAND_RELOAD, "message.help.command.reload", "&a/%COMMAND% reload &7- Reload configuration, data, and loaded shops. &8[shopchest.reload]");
        register(messages, Message.HELP_COMMAND_CONFIG, "message.help.command.config", "&a/%COMMAND% config <set|add|remove> <property> <value> &7- Change global settings. &8[shopchest.config]");
        register(messages, Message.INFO_HEADER, "message.info.header", "&6ShopChest &7v%VERSION%");
        register(messages, Message.INFO_BUILD, "message.info.build", "&8Build %BUILD% &7| Java %JAVA-TARGET% &7| Paper API %PAPER-API%");
        register(messages, Message.INFO_INTRO, "message.info.intro", "&fCreate persistent chest shops where players can buy from you or sell items to you.");
        register(messages, Message.INFO_STEP_PLACE, "message.info.step-place", "&e1. &fPlace a chest and hold the exact item you want to trade.");
        register(messages, Message.INFO_STEP_CREATE, "message.info.step-create", "&e2. &fRun &a/%COMMAND% create &ffor guided setup or &a/%COMMAND% create <amount> <buy-price> <sell-price>&f.",
                "&e2. &fRun &a/%COMMAND% create <amount> <buy-price> <sell-price>&f.", "&e2. &fNutze &a/%COMMAND% create <Anzahl> <Kaufpreis> <Verkaufspreis>&f.");
        register(messages, Message.INFO_STEP_CHEST, "message.info.step-chest", "&e3. &fRight-click the container within 15 seconds. Wait for the save confirmation before stocking it.",
                "&e3. &fClick the container within 15 seconds, then add sale stock or leave room for purchases.", "&e3. &fKlicke innerhalb von 15 Sekunden auf den Behälter und fülle ihn mit Vorrat oder lasse Platz für Ankäufe.");
        register(messages, Message.INFO_PRICE_HINT, "message.info.price-hint", "&7Customers pay the buy price and receive the sell price per bundle. Use &f0 &7to disable either direction. See &f/%COMMAND% help&7.",
                "&7Set either price to &f0 &7to disable that trade direction. Use &f/%COMMAND% help &7for every available command.", "&7Setze einen Preis auf &f0&7, um diese Handelsrichtung zu deaktivieren. Nutze &f/%COMMAND% help &7für alle Befehle.");
        register(messages, Message.INFO_GUIDE, "message.info.guide", "&b&nOpen the ShopChest player guide");
        register(messages, Message.HELP_COMMAND_LIST, "message.help.command.list", "&a/%COMMAND% list [page] &7- List every shop you own and its location.");
        register(messages, Message.HELP_COMMAND_RECENT, "message.help.command.recent", "&a/%COMMAND% recent [page] &7- Show your latest purchases, sales, earnings, and spending.");
        register(messages, Message.HELP_COMMAND_ADMIN, "message.help.command.admin", "&a/%COMMAND% admin <list|audit|debug> ... &7- Shop administration and support diagnostics.");
        register(messages, Message.HELP_COMMAND_DEBUG, "message.help.command.debug", "&a/%COMMAND% debug [status|commands|permissions|placeholders] [page] &7- Show support status and ShopChest metadata. &8[shopchest.admin.debug]");
        register(messages, Message.NO_PERMISSION_RECENT, "message.noPermission.recent", "&cYou do not have permission to view recent shop activity.");
        register(messages, Message.NO_PERMISSION_ADMIN, "message.noPermission.admin", "&cYou do not have permission to use ShopChest administration commands.");
        register(messages, Message.NO_PERMISSION_ADMIN_LIST, "message.noPermission.admin-list", "&cYou don't have permission to list other players' shops.");
        register(messages, Message.NO_PERMISSION_ADMIN_DEBUG, "message.noPermission.admin-debug", "&cYou do not have permission to generate ShopChest diagnostics.");
        register(messages, Message.SHOP_LIST_LOADING, "message.shopList.loading", "&7Loading registered shops...");
        register(messages, Message.SHOP_LIST_HEADER, "message.shopList.header", "&6Your shops &7- Page %PAGE%/%PAGES% &8(%AMOUNT% total)");
        register(messages, Message.SHOP_LIST_ADMIN_HEADER, "message.shopList.admin-header", "&6%PLAYER%'s shops &7- Page %PAGE%/%PAGES% &8(%AMOUNT% total)");
        register(messages, Message.SHOP_LIST_EMPTY, "message.shopList.empty", "&eYou have not created any shops.");
        register(messages, Message.SHOP_LIST_ADMIN_EMPTY, "message.shopList.admin-empty", "&e%PLAYER% has no registered shops.");
        register(messages, Message.SHOP_LIST_ENTRY, "message.shopList.compact-entry", "&e#%SHOP-ID% &f%AMOUNT%x %ITEMNAME%%STOCK%");
        register(messages, Message.SHOP_LIST_CONSOLE_ENTRY, "message.shopList.console-entry", "&e#%SHOP-ID% &f%AMOUNT%x %ITEMNAME%%STOCK% &8- &b%WORLD% &7(%X%, %Y%, %Z%)");
        register(messages, Message.SHOP_LIST_OUT_OF_STOCK, "message.shopList.out-of-stock", " &c[Out of stock]");
        register(messages, Message.SHOP_LIST_HOVER_HEADER, "message.shopList.hover.header", "&6Shop #%SHOP-ID%");
        register(messages, Message.SHOP_LIST_HOVER_ITEM, "message.shopList.hover.item", "&7Item: &f%AMOUNT%x %ITEMNAME%");
        register(messages, Message.SHOP_LIST_HOVER_PRICES, "message.shopList.hover.prices", "&7Customer pays &f%BUY-PRICE% &8| &7Customer receives &f%SELL-PRICE%",
                "&7Prices: &fBuy %BUY-PRICE% &8| &fSell %SELL-PRICE%", "&7Preise: &fKaufen %BUY-PRICE% &8| &fVerkaufen %SELL-PRICE%");
        register(messages, Message.SHOP_LIST_HOVER_STOCK, "message.shopList.hover.stock", "&7Stock: %STOCK%");
        register(messages, Message.SHOP_LIST_HOVER_LOCATION, "message.shopList.hover.location", "&7Location: &f%WORLD% %X%, %Y%, %Z%");
        register(messages, Message.SHOP_LIST_STOCK_AVAILABLE, "message.shopList.stock.available", "&a%STOCK% available");
        register(messages, Message.SHOP_LIST_STOCK_OUT, "message.shopList.stock.out", "&cOut of stock &8(&f%STOCK%&8/&f%AMOUNT% required&8)");
        register(messages, Message.SHOP_LIST_STOCK_UNKNOWN, "message.shopList.stock.unknown", "&7Unknown while the shop chunk is unloaded");
        register(messages, Message.SHOP_LIST_STOCK_UNLIMITED, "message.shopList.stock.unlimited", "&bUnlimited admin stock");
        register(messages, Message.SHOP_LIST_STOCK_NOT_SOLD, "message.shopList.stock.not-sold", "&7Not applicable; buying is disabled");
        register(messages, Message.SHOP_LIST_CLICK_TELEPORT, "message.shopList.click-teleport", "&aClick to teleport to this shop.");
        register(messages, Message.SHOP_LIST_PREVIOUS, "message.shopList.previous", "&b\u00AB Previous");
        register(messages, Message.SHOP_LIST_NEXT, "message.shopList.next", "&bNext \u00BB");
        register(messages, Message.SHOP_LIST_INVALID_PAGE, "message.shopList.invalid-page", "&cPage must be a positive whole number.");
        register(messages, Message.SHOP_LIST_PLAYER_NOT_FOUND, "message.shopList.player-not-found", "&cNo player named %PLAYER% was found in the local server cache.");
        register(messages, Message.SHOP_LIST_ERROR, "message.shopList.error", "&cThe shop list could not be loaded. Check the server log for details.");
        register(messages, Message.ADMIN_HELP_HEADER, "message.admin.header", "&6ShopChest &cAdministration");
        register(messages, Message.ADMIN_HELP_LIST, "message.admin.list", "&a/%COMMAND% admin list <player> [page] &7- List every registered shop and click a row to teleport. &8[shopchest.admin.list]");
        register(messages, Message.ADMIN_HELP_DEBUG, "message.admin.debug", "&a/%COMMAND% admin debug &7- Generate a copyable support diagnostics report. &8[shopchest.admin.debug]");
        register(messages, Message.ADMIN_DEBUG_COLLECTING, "message.admin.debug-collecting", "&7Collecting ShopChest diagnostics...");
        register(messages, Message.ADMIN_DEBUG_HEADER, "message.admin.debug-header", "&6ShopChest &eSupport diagnostics");
        register(messages, Message.ADMIN_DEBUG_COPY, "message.admin.debug-copy", "&b&n[Copy full support report]");
        register(messages, Message.ADMIN_DEBUG_COPY_HOVER, "message.admin.debug-copy-hover", "&7Click to copy the complete report. It excludes credentials, paths, player names, and world names.");
        register(messages, Message.ADMIN_DEBUG_DATABASE_FAILED, "message.admin.debug-database-failed", "&eThe database snapshot failed; the report contains the remaining diagnostics.");
        register(messages, Message.ADMIN_TELEPORT_TARGET_EXPIRED, "message.admin.teleport-target-expired", "&cThat shop location is no longer cached. Run the admin list command again.");
        register(messages, Message.ADMIN_TELEPORT_WORLD_UNAVAILABLE, "message.admin.teleport-world-unavailable", "&cThat shop's world is not currently available.");
        register(messages, Message.ADMIN_TELEPORT_SUCCESS, "message.admin.teleport-success", "&aTeleported to shop #%SHOP-ID%.");
        register(messages, Message.ADMIN_TELEPORT_FAILED, "message.admin.teleport-failed", "&cCould not teleport to shop #%SHOP-ID%.");
        register(messages, Message.RECENT_LOADING, "message.recent.loading", "&7Loading recent shop activity...");
        register(messages, Message.RECENT_LOGGING_DISABLED, "message.recent.logging-disabled", "&eTransaction logging is disabled; showing previously recorded activity only.");
        register(messages, Message.RECENT_HEADER, "message.recent.header", "&6Recent trades &7- Page &f%PAGE%&7/%PAGES% &8(%AMOUNT% total)");
        register(messages, Message.RECENT_EMPTY, "message.recent.empty", "&7No shop transactions have been recorded for you.");
        register(messages, Message.RECENT_ENTRY_PLAYER_BUY, "message.recent.compact.player-buy", "&c%PRICE% &7Bought &f%AMOUNT%x %ITEMNAME% &7from &f%COUNTERPARTY%");
        register(messages, Message.RECENT_ENTRY_PLAYER_SELL, "message.recent.compact.player-sell", "&a%PRICE% &7Sold &f%AMOUNT%x %ITEMNAME% &7to &f%COUNTERPARTY%");
        register(messages, Message.RECENT_ENTRY_SHOP_BUY, "message.recent.compact.shop-buy", "&a%PRICE% &f%COUNTERPARTY% &7bought &f%AMOUNT%x %ITEMNAME%");
        register(messages, Message.RECENT_ENTRY_SHOP_SELL, "message.recent.compact.shop-sell", "&c%PRICE% &f%COUNTERPARTY% &7sold &f%AMOUNT%x %ITEMNAME%");
        register(messages, Message.RECENT_HOVER_HEADER, "message.recent.hover.header", "&6Transaction details");
        register(messages, Message.RECENT_HOVER_DATE, "message.recent.hover.date", "&7Date: &f%TIME%");
        register(messages, Message.RECENT_HOVER_COUNTERPARTY, "message.recent.hover.counterparty", "&7Other party: &f%COUNTERPARTY%");
        register(messages, Message.RECENT_HOVER_ITEM, "message.recent.hover.item", "&7Item: &f%AMOUNT%x %ITEMNAME%");
        register(messages, Message.RECENT_HOVER_MONEY, "message.recent.hover.money", "&7Balance change: &f%PRICE% &8(&f%UNIT-PRICE% each&8)");
        register(messages, Message.RECENT_HOVER_SHOP, "message.recent.hover.shop", "&7Shop: &f#%SHOP-ID% &8- &f%WORLD% %X%, %Y%, %Z%");
        register(messages, Message.RECENT_SUMMARY, "message.recent.summary", "&7This page: &aEarned %EARNED% &8| &cSpent %SPENT% &8| &fNet %NET%");
        register(messages, Message.RECENT_ERROR, "message.recent.error", "&cRecent shop activity could not be loaded.");
        register(messages, Message.INFO_SHOP_HEALTH, "message.info.shop-health", "&b&nView your shop health with /%COMMAND% list");
        register(messages, Message.SHOP_LIST_HEALTH, "message.shopList.health", "&7Shop health: &a%HEALTHY% ready &8| &e%ATTENTION% needing attention &8(&c%OUT-OF-STOCK% out of stock&8, &6%FULL% full&8, &c%BLOCKED% blocked&8, &c%UNAVAILABLE% unavailable&8) &8| &7%UNCHECKED% unchecked");
        register(messages, Message.SHOP_LIST_FULL, "message.shopList.full", " &6[Full]");
        register(messages, Message.SHOP_LIST_UNAVAILABLE, "message.shopList.unavailable", " &c[Unavailable]");
        register(messages, Message.SHOP_LIST_STOCK_UNAVAILABLE, "message.shopList.stock.unavailable", "&cUnavailable because the world or supported container cannot be resolved");
        register(messages, Message.SHOP_LIST_BLOCKED, "message.shopList.blocked", " &c[Blocked]");
        register(messages, Message.NO_PERMISSION_ADMIN_AUDIT, "message.noPermission.admin-audit", "&cYou do not have permission to audit registered shops.");
        register(messages, Message.ADMIN_HELP_AUDIT, "message.admin.audit", "&a/%COMMAND% admin audit [player|all] [page] &7- Dry-run registered shops without loading chunks. &8[shopchest.admin.audit]");
        register(messages, Message.ADMIN_AUDIT_LOADING, "message.admin.audit-loading", "&7Building a read-only shop audit snapshot without loading chunks...");
        register(messages, Message.ADMIN_AUDIT_HEADER, "message.admin.audit-header", "&6Shop maintenance audit &7- Page &f%PAGE%&7/%PAGES% &8| &7Review rows: &f%AMOUNT%");
        register(messages, Message.ADMIN_AUDIT_SCOPE_ALL, "message.admin.audit-scope-all", "&7Scope: &fall registered shops");
        register(messages, Message.ADMIN_AUDIT_SCOPE_PLAYER, "message.admin.audit-scope-player", "&7Scope: &fshops owned by %PLAYER%");
        register(messages, Message.ADMIN_AUDIT_SUMMARY, "message.admin.audit-summary", "&7Scanned: &f%AMOUNT% &8| &aReady: %HEALTHY% &8| &eKnown issues: %ATTENTION% &8| &7Unchecked: %UNCHECKED%");
        register(messages, Message.ADMIN_AUDIT_PHYSICAL, "message.admin.audit-physical", "&7Physical: &cWorld unavailable: %MISSING-WORLDS% &8| &cContainer missing: %MISSING-CONTAINERS% &8| &cUnsupported/incomplete: %UNSUPPORTED-CONTAINERS% &8| &cBlocked: %BLOCKED%");
        register(messages, Message.ADMIN_AUDIT_DATA, "message.admin.audit-data", "&7Data: &cInvalid products: %INVALID-PRODUCTS% &8| &cInvalid records: %INVALID-RECORDS% &8| &eConflict/stale candidates: %STALE%");
        register(messages, Message.ADMIN_AUDIT_ENTRY, "message.admin.audit-entry", "&e#%SHOP-ID% &c[%VALUE%] &8- &f%PLAYER% &8@ &b%WORLD% &7(%X%, %Y%, %Z%)");
        register(messages, Message.ADMIN_AUDIT_EMPTY, "message.admin.audit-empty", "&7No registered shops matched this audit.");
        register(messages, Message.ADMIN_AUDIT_CLEAN, "message.admin.audit-clean", "&aNo known problems were found in the inspected records.");
        register(messages, Message.ADMIN_AUDIT_INCOMPLETE, "message.admin.audit-incomplete", "&eUnchecked records remain. Run the audit while their chunks are naturally loaded for a complete physical check.");
        register(messages, Message.ADMIN_AUDIT_DRY_RUN, "message.admin.audit-dry-run", "&7Dry run only: no records, chunks, blocks, inventories, PDC, or configuration were changed.");
        register(messages, Message.ADMIN_AUDIT_ERROR, "message.admin.audit-error", "&cThe shop audit could not be completed. Check the server log for details.");
        register(messages, Message.ADMIN_AUDIT_BUSY, "message.admin.audit-busy", "&eA shop audit is already running. Wait for it to finish before starting another.");
        register(messages, Message.ADMIN_AUDIT_SENSITIVE, "message.admin.audit-sensitive", "&eStaff-sensitive output: review owner UUIDs, world names, and coordinates before sharing.");
        register(messages, Message.ADMIN_AUDIT_NAVIGATION_COMMAND, "message.admin.audit-navigation-command", "&7Run: &f%VALUE%");
        register(messages, Message.ADMIN_AUDIT_REASON_MISSING_WORLD, "message.admin.audit.reason.missing-world", "World unavailable (missing or unloaded)");
        register(messages, Message.ADMIN_AUDIT_REASON_MISSING_CONTAINER, "message.admin.audit.reason.missing-container", "Missing container");
        register(messages, Message.ADMIN_AUDIT_REASON_UNSUPPORTED_CONTAINER, "message.admin.audit.reason.unsupported-container", "Unsupported container");
        register(messages, Message.ADMIN_AUDIT_REASON_INCOMPLETE_CONTAINER, "message.admin.audit.reason.incomplete-container", "Incomplete container");
        register(messages, Message.ADMIN_AUDIT_REASON_BLOCKED_DISPLAY, "message.admin.audit.reason.blocked-display", "Blocked display space");
        register(messages, Message.ADMIN_AUDIT_REASON_INVALID_PRODUCT, "message.admin.audit.reason.invalid-product", "Invalid product");
        register(messages, Message.ADMIN_AUDIT_REASON_INVALID_OWNER, "message.admin.audit.reason.invalid-owner", "Invalid owner");
        register(messages, Message.ADMIN_AUDIT_REASON_INVALID_SHOP_TYPE, "message.admin.audit.reason.invalid-shop-type", "Invalid shop type");
        register(messages, Message.ADMIN_AUDIT_REASON_INVALID_TERMS, "message.admin.audit.reason.invalid-terms", "Invalid trade terms");
        register(messages, Message.ADMIN_AUDIT_REASON_INVALID_LOCATION, "message.admin.audit.reason.invalid-location", "Invalid location");
        register(messages, Message.ADMIN_AUDIT_REASON_INVALID_RECORD, "message.admin.audit.reason.invalid-record", "Invalid record");
        register(messages, Message.ADMIN_AUDIT_REASON_CONFLICTING_RECORD, "message.admin.audit.reason.conflicting-record", "Conflicting records");
        register(messages, Message.ADMIN_AUDIT_REASON_SHADOWED_RECORD, "message.admin.audit.reason.shadowed-record", "Shadowed by a different loaded shop");
        register(messages, Message.ADMIN_AUDIT_REASON_INACTIVE_RECORD, "message.admin.audit.reason.inactive-record", "Not active in loaded runtime");
        register(messages, Message.ADMIN_AUDIT_REASON_UNCHECKED, "message.admin.audit.reason.unchecked", "Unchecked chunk");
        register(messages, Message.ADMIN_AUDIT_REMOVE_ON_ERROR_WARNING, "message.admin.audit-remove-on-error-warning", "&cCaution: remove-shop-on-error is enabled. This audit is read-only, but normal future shop loading can remove broken records.");
    }

    private void register(@NotNull String[] messages, @NotNull Message message, @NotNull String path,
                          @Nullable String defaultValue, String... previousDefaults) {
        String rawValue = storedMessages.get(path);
        // Existing installs retain their language file. Upgrade only exact old defaults in memory.
        if (rawValue == null || Arrays.asList(previousDefaults).contains(rawValue)) {
            rawValue = localizedDefaults.getOrDefault(path, defaultValue);
        }
        if (OFFLINE_REVENUE_PATH.equals(path)
                && (OLD_OFFLINE_REVENUE_EN.equals(rawValue) || OLD_OFFLINE_REVENUE_DE.equals(rawValue))) {
            rawValue = rawValue.replace("&f%REVENUE%", "&a%REVENUE%");
        }
        messages[message.ordinal()] = LegacyColorUtils.translateAlternateColorCodes('&', rawValue);
    }

}
