package de.epiceric.shopchest.config;

import de.epiceric.shopchest.config.hologram.HologramColorPalette;
import de.epiceric.shopchest.utils.ItemUtils;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Validate against bundled defaults, never against arbitrary keys or types in an operator's file. */
public record ConfigEdit(String property, Object value, String displayValue) {
    public static final List<String> TOWNY_PLOTS = List.of(
            "ARENA", "COMMERCIAL", "EMBASSY", "FARM", "INN", "JAIL", "RESIDENTIAL", "SPLEEF", "WILDS");
    public static final List<String> AREA_EVENTS = List.of("DELETE", "RESELL", "SELL", "UNRENT");
    private static final Set<String> LISTS = Set.of("blacklist", "areashop-remove-shops",
            "towny-shop-plots.residents", "towny-shop-plots.mayor", "towny-shop-plots.king");

    public enum Activation { LIVE, RELOAD, RESTART }

    public Activation activation() {
        if (property.equals("main-command-name") || property.equals("enable-debug-log")
                || property.endsWith("-integration") || property.startsWith("worldguard-default-flag-values.")) {
            return Activation.RESTART;
        }
        if (property.equals("language-file") || property.equals("cleanup-economy-log-days")
                || property.startsWith("storefront-discovery.")
                || (property.startsWith("advertising.") && !property.equals("advertising.enabled"))) {
            return Activation.RELOAD;
        }
        return Activation.LIVE;
    }

    public static List<String> properties(Configuration active, String action) {
        if ("add".equalsIgnoreCase(action) || "remove".equalsIgnoreCase(action)) {
            return LISTS.stream().sorted().toList();
        }
        Configuration defaults = active.getDefaults();
        if (!"set".equalsIgnoreCase(action) || defaults == null) return List.of();
        return defaults.getKeys(true).stream().filter(key -> scalar(defaults, key)).sorted().toList();
    }

    private static boolean scalar(Configuration defaults, String key) {
        return defaults != null && !key.startsWith("database.") && !key.equals("storefront-display.presentation-version")
                && !key.equals("append-potion-level-to-item-name")
                && !LISTS.contains(key) && defaults.get(key) != null && !defaults.isConfigurationSection(key);
    }

    static ConfigEdit prepare(Configuration active, String action, String key, String input) {
        if (key == null || key.isBlank() || input == null) {
            throw new IllegalArgumentException("Specify a setting and value.");
        }
        if (key.equalsIgnoreCase("database") || key.regionMatches(true, 0, "database.", 0, 9)) {
            throw new IllegalArgumentException("Edit database settings privately in config.yml with the server stopped.");
        }
        if (input.isBlank() || input.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Enter one non-empty value.");
        }
        for (int end = key.indexOf('.'); end > 0; end = key.indexOf('.', end + 1)) {
            String parent = key.substring(0, end);
            if (active.get(parent) != null && !active.isConfigurationSection(parent)) {
                throw new IllegalArgumentException("Check the parent section in config.yml first.");
            }
        }
        if (LISTS.contains(key)) return listEdit(active, action, key, input);
        if (!"set".equalsIgnoreCase(action)) {
            throw new IllegalArgumentException("Use add or remove only with a list setting.");
        }
        Configuration defaults = active.getDefaults();
        boolean price = key.startsWith("minimum-prices.") || key.startsWith("maximum-prices.");
        if (!price && !scalar(defaults, key)) {
            throw new IllegalArgumentException("Unknown or protected setting. Use tab completion for editable keys.");
        }
        if (active.get(key) instanceof ConfigurationSection || active.isList(key)) {
            throw new IllegalArgumentException("Cannot replace a section or list with a single value.");
        }
        Object type = price ? 0.0D : defaults.get(key);
        Object value;
        if (type instanceof Boolean) {
            if (!"true".equalsIgnoreCase(input) && !"false".equalsIgnoreCase(input)) {
                throw new IllegalArgumentException("Use true or false.");
            }
            value = Boolean.parseBoolean(input);
            if (key.equals("auto-calculate-item-amount") && Boolean.TRUE.equals(value)
                    && !active.getBoolean("allow-decimals-in-price")) {
                throw new IllegalArgumentException("Enable allow-decimals-in-price first.");
            }
        } else if (type instanceof Number) {
            boolean integer = type instanceof Integer && !key.startsWith("shop-creation-price.")
                    && !key.equals("maximal-distance") && !key.equals("maximal-item-distance");
            value = number(key, input, integer);
            if (price) validatePrice(active, key, (Double) value);
        } else {
            value = text(key, input);
        }
        return new ConfigEdit(key, value, value.toString());
    }

    private static ConfigEdit listEdit(Configuration active, String action, String key, String input) {
        if (active.get(key) != null && !active.isList(key)) {
            throw new IllegalArgumentException("Check the list in config.yml first.");
        }
        // getList(key, fallback) skips inherited defaults. Editing one entry must preserve them.
        List<?> existing = active.getList(key);
        List<Object> values = existing == null ? new ArrayList<>() : new ArrayList<>(existing);
        if (values.stream().anyMatch(value -> !(value instanceof String || value instanceof Number))) {
            throw new IllegalArgumentException("Check the list entries in config.yml first.");
        }
        int match = -1;
        for (int index = 0; index < values.size(); index++) {
            if (input.equalsIgnoreCase(String.valueOf(values.get(index)))) {
                match = index;
                break;
            }
        }
        String entry;
        if ("remove".equalsIgnoreCase(action)) {
            // Numeric legacy entries are values too. Never interpret a command argument as a list index.
            if (match < 0) throw new IllegalArgumentException("That value is not in this list.");
            entry = String.valueOf(values.remove(match));
        } else if ("add".equalsIgnoreCase(action)) {
            if (match >= 0) throw new IllegalArgumentException("That value is already in this list.");
            entry = switch (key) {
                case "blacklist" -> {
                    ItemStack item = requireItem(input);
                    for (Object value : values) {
                        if (ItemUtils.isSameTypeAndDamage(ItemUtils.getItemStack(value.toString()), item)) {
                            throw new IllegalArgumentException("That item is already on the blacklist as " + value + ".");
                        }
                    }
                    yield input;
                }
                case "areashop-remove-shops" -> choice(input, AREA_EVENTS);
                default -> choice(input, TOWNY_PLOTS);
            };
            values.add(entry);
        } else {
            throw new IllegalArgumentException("Use add or remove for a list setting.");
        }
        return new ConfigEdit(key, List.copyOf(values), entry);
    }

    private static String choice(String input, List<String> choices) {
        String value = input.toUpperCase(Locale.ROOT);
        if (!choices.contains(value)) throw new IllegalArgumentException("Choose " + String.join(", ", choices) + ".");
        return value;
    }

    private static ItemStack requireItem(String input) {
        ItemStack item = ItemUtils.getItemStack(input);
        if (item == null) throw new IllegalArgumentException("Use a valid item material.");
        return item;
    }

    private static void validatePrice(Configuration active, String key, double price) {
        ItemStack item = requireItem(key.substring(key.indexOf('.') + 1));
        boolean minimum = key.startsWith("minimum-prices.");
        // Creation and editing enforce every limit matching the item's actual material and damage.
        for (String section : List.of("minimum-prices", "maximum-prices")) {
            ConfigurationSection limits = active.getConfigurationSection(section);
            if (limits == null) continue;
            for (String name : limits.getKeys(true)) {
                String path = section + "." + name;
                if (key.equals(path) || !ItemUtils.isSameTypeAndDamage(ItemUtils.getItemStack(name), item)) continue;
                if (key.startsWith(section + ".")) {
                    throw new IllegalArgumentException("This item already has a limit. Edit " + path + " directly.");
                }
                double other = limits.getDouble(name, Double.NaN);
                if (!Double.isFinite(other) || other < 0) {
                    throw new IllegalArgumentException("Correct the matching limit at " + path + " first.");
                }
                if (minimum ? price > other : price < other) {
                    throw new IllegalArgumentException("The minimum price must not exceed the maximum. Check " + path + ".");
                }
            }
        }
    }

    private static String text(String key, String input) {
        if (key.startsWith("hologram-colors.") || key.equals("hologram-background-color")
                || key.equals("storefront-display.particles.color")) {
            if (!HologramColorPalette.isHexColor(input)) throw new IllegalArgumentException("Use a color such as #315B7D.");
            return "#" + input.replaceFirst("^#", "").toUpperCase(Locale.ROOT);
        }
        switch (key) {
            case "hologram-text-alignment" -> { return choice(input, List.of("LEFT", "CENTER", "RIGHT")); }
            case "storefront-discovery.location-scope" -> { return choice(input, List.of("MARKETPLACE", "GLOBAL")); }
            case "shop-info-item" -> requireItem(input);
            case "main-command-name" -> {
                if (!input.matches("[a-z0-9_-]+")) throw new IllegalArgumentException("Use a lowercase command name without a slash.");
            }
            case "language-file" -> {
                if (!input.matches("[a-zA-Z0-9_-]+")) throw new IllegalArgumentException("Use a locale such as en_US.");
            }
            case "storefront-display.icon.material" -> {
                Material material = Material.matchMaterial(input);
                if (material == null || !material.isItem() || material.isAir()) {
                    throw new IllegalArgumentException("Use an item material such as minecraft:end_crystal.");
                }
            }
            case "trade-feedback.success.sound", "trade-feedback.failure.sound", "advertising.sound" -> {
                if (input.equalsIgnoreCase("none")) return "none";
                NamespacedKey id = NamespacedKey.fromString(input);
                if (id == null || Registry.SOUND_EVENT.get(id) == null) {
                    throw new IllegalArgumentException("Use a registered sound or none.");
                }
            }
            case "trade-feedback.success.particle", "trade-feedback.failure.particle", "storefront-display.particles.particle" -> {
                if (input.equalsIgnoreCase("none")) return "none";
                NamespacedKey id = NamespacedKey.fromString(input);
                Particle particle = id == null ? null : Registry.PARTICLE_TYPE.get(id);
                if (particle == null || (particle.getDataType() != Void.class
                        && !(key.startsWith("storefront-display.") && particle == Particle.DUST))) {
                    throw new IllegalArgumentException("Use a supported particle or none.");
                }
            }
        }
        return input;
    }

    private static Number number(String key, String input, boolean integer) {
        Number parsed;
        try {
            if (integer) parsed = Integer.valueOf(input);
            else parsed = Double.valueOf(input);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(integer ? "Use a whole number." : "Use a number.");
        }
        double value = parsed.doubleValue();
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Use a finite number.");
        switch (key) {
            case "hologram-lift" -> { /* Negative offsets are supported. */ }
            case "maximal-distance" -> range(value, 0, Config.MAXIMUM_HOLOGRAM_DISTANCE);
            case "hologram-panel-width" -> range(value, 40, 1024);
            case "hologram-text-scale" -> range(value, Config.MINIMUM_HOLOGRAM_TEXT_SCALE, Config.MAXIMUM_HOLOGRAM_TEXT_SCALE);
            case "hologram-text-opacity", "hologram-background-opacity" -> range(value, 0, 255);
            case "hologram-max-item-name-length" -> range(value, 0, 256);
            case "hologram-max-item-detail-entries" -> range(value, 1, 32);
            case "hologram-item-details-per-line" -> range(value, 1, 4);
            case "floating-icon-height" -> range(value, 0.25, 4);
            case "floating-icon-scale" -> range(value, 0.1, 2);
            case "floating-icon-bob-amplitude" -> range(value, 0, 0.5);
            case "floating-icon-bob-period-seconds" -> range(value, 0.5, 60);
            case "floating-icon-rotation-period-seconds", "storefront-display.icon.rotation-period-seconds" -> range(value, 0.5, 120);
            case "storefront-display.panel.width" -> range(value, 120, 512);
            case "storefront-display.panel.vertical-offset", "storefront-display.icon.vertical-offset" -> range(value, -1, 1);
            case "storefront-display.interaction.cooldown-milliseconds" -> range(value, 1000, 30000);
            case "storefront-display.icon.height" -> range(value, 1.25, 4.5);
            case "storefront-display.icon.scale" -> range(value, 0.1, 1.5);
            case "storefront-display.icon.bob-amplitude" -> range(value, 0, 0.35);
            case "storefront-display.icon.bob-period-seconds" -> range(value, 0.5, 30);
            case "storefront-display.icon.view-distance" -> range(value, 2, 64);
            case "storefront-display.particles.radius" -> range(value, 1, 16);
            case "storefront-display.particles.count" -> range(value, 0, 8);
            case "storefront-display.particles.size" -> range(value, 0.25, 2);
            case "trade-interaction-cooldown-milliseconds" -> range(value, 0, 5000);
            case "offline-revenue-notification-delay-seconds" -> range(value, 0, 30);
            case "trade-feedback.success.volume", "trade-feedback.failure.volume" -> range(value, 0, 2);
            case "trade-feedback.success.pitch", "trade-feedback.failure.pitch" -> range(value, 0.5, 2);
            case "trade-feedback.success.particle-count", "trade-feedback.failure.particle-count" -> range(value, 0, 16);
            case "cmi-worth-price-warning.low-multiplier" -> range(value, 0.01, 1);
            case "cmi-worth-price-warning.high-multiplier" -> range(value, 1, 10000);
            case "storefront-discovery.search-cooldown-milliseconds" -> range(value, 0, 10000);
            case "storefront-discovery.snapshot-seconds", "advertising.poll-seconds" -> range(value, 5, 300);
            case "advertising.token-cost" -> range(value, 1, 64);
            case "advertising.pass-days" -> range(value, 1, 90);
            case "advertising.broadcasts-per-pass" -> range(value, 1, 30);
            case "advertising.owner-cooldown-hours", "advertising.request-ttl-hours" -> range(value, 1, 168);
            case "advertising.global-cooldown-minutes", "owner-dashboard.cooldown-minutes" -> range(value, 1, 1440);
            case "owner-dashboard.low-stock-bundles" -> range(value, 0, 64);
            case "owner-dashboard.statistics-days" -> range(value, 1, 30);
            case "advertising.minimum-online-players" -> range(value, 1, 1000);
            case "shop-limits.default" -> range(value, -1, Integer.MAX_VALUE);
            default -> {
                if (value < 0) throw new IllegalArgumentException("Use zero or a positive value.");
            }
        }
        return parsed;
    }

    private static void range(double value, double minimum, double maximum) {
        if (value < minimum || value > maximum) {
            throw new IllegalArgumentException("Use a value between " + minimum + " and " + maximum + ".");
        }
    }
}
