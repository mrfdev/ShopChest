package de.epiceric.shopchest.config;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.utils.ItemUtils;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static de.epiceric.shopchest.config.ConfigEdit.Activation.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConfigEditTest {
    private final YamlConfiguration active = new YamlConfiguration();

    @BeforeEach
    void loadDefaults() throws Exception {
        try (var stream = getClass().getResourceAsStream("/config.yml")) {
            assertNotNull(stream);
            var defaults = new YamlConfiguration();
            defaults.loadFromString(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            active.setDefaults(defaults);
        }
    }

    @Test
    void boundsOwnerStatisticsAndReminderSettings() {
        assertEquals(30, set("owner-dashboard.statistics-days", "30").value());
        assertEquals(LIVE, set("owner-dashboard.low-stock-reminders", "true").activation());
        assertEquals(0, set("owner-dashboard.low-stock-bundles", "0").value());
        assertEquals(1440, set("owner-dashboard.cooldown-minutes", "1440").value());
        assertThrows(IllegalArgumentException.class, () -> set("owner-dashboard.cooldown-minutes", "0"));
        assertThrows(IllegalArgumentException.class, () -> set("owner-dashboard.low-stock-bundles", "65"));
        assertThrows(IllegalArgumentException.class, () -> set("owner-dashboard.statistics-days", "31"));
    }

    private ConfigEdit set(String key, String input) {
        return ConfigEdit.prepare(active, "set", key, input);
    }

    @Test
    void pendingQuotesExpireWhenControlsChangeButSurviveUnrelatedEdits() {
        ShopChest plugin = mock(ShopChest.class);
        when(plugin.getConfig()).thenReturn(active);
        boolean previousConfirm = Config.confirmShopping;
        boolean previousInvert = Config.invertMouseButtons;
        try {
            active.set("confirm-shopping", true);
            active.set("invert-mouse-buttons", false);
            Config.loadTradeControls(plugin, true);
            Config.loadTradeControls(plugin, false);
            verify(plugin, never()).invalidateTradeConfirmations();
            active.set("invert-mouse-buttons", true);
            Config.loadTradeControls(plugin, false);
            verify(plugin).invalidateTradeConfirmations();
            assertTrue(Config.invertMouseButtons);
            active.set("confirm-shopping", false);
            Config.loadTradeControls(plugin, false);
            verify(plugin, times(2)).invalidateTradeConfirmations();
            assertFalse(Config.confirmShopping);
        } finally {
            Config.confirmShopping = previousConfirm;
            Config.invertMouseButtons = previousInvert;
        }
    }

    @Test
    void rejectsUnknownSectionsMalformedParentsAndSecretsWithoutChangingTheConfig() {
        active.set("custom-local-option", true);
        active.set("storefront-display.panel", "keep this scalar");
        String before = active.saveToString();
        for (String key : List.of("hologram-text-scal", "custom-local-option", "trade-feedback",
                "append-potion-level-to-item-name",
                "storefront-display.panel.width", "storefront-display.presentation-version",
                "database.mysql.password", "DATABASE.MYSQL.USERNAME", "database.type", "database.table-prefix")) {
            var failure = assertThrows(IllegalArgumentException.class, () -> set(key, "private-value"));
            assertFalse(failure.getMessage().contains("private-value"));
        }
        assertEquals(before, active.saveToString());
        var keys = ConfigEdit.properties(active, "set");
        assertTrue(keys.contains("hologram-text-scale"));
        assertFalse(keys.contains("append-potion-level-to-item-name"));
        assertTrue(keys.stream().noneMatch(key -> key.startsWith("database") || key.equals("blacklist")
                || key.equals("storefront-display") || key.equals("custom-local-option")));
        assertTrue(ConfigEdit.properties(active, "remove").contains("blacklist"));
    }

    @Test
    void rejectsInvalidInputInsteadOfClampingOrGuessingTheType() {
        for (String value : List.of("0.49", "1.26", "2", "NaN", "Infinity", "-Infinity", "1e500", "text")) {
            assertThrows(IllegalArgumentException.class, () -> set("hologram-text-scale", value));
        }
        assertEquals(0.5D, set("hologram-text-scale", "0.5").value());
        assertEquals(1.25D, set("hologram-text-scale", "1.25").value());
        assertEquals(5.25D, set("shop-creation-price.normal", "5.25").value());
        assertEquals(-1, set("shop-limits.default", "-1").value());
        assertEquals(0, set("trade-interaction-cooldown-milliseconds", "0").value());
        assertThrows(IllegalArgumentException.class, () -> set("trade-interaction-cooldown-milliseconds", "5001"));
        assertThrows(IllegalArgumentException.class, () -> set("shop-limits.default", "1.5"));
        assertThrows(IllegalArgumentException.class, () -> set("shop-creation-price.normal", "-1"));
        assertThrows(IllegalArgumentException.class, () -> set("advertising.token-cost", "65"));
        assertThrows(IllegalArgumentException.class, () -> set("storefront-display.particles.count", "9"));
        assertThrows(IllegalArgumentException.class, () -> set("trade-feedback.success.pitch", "0.4"));
        assertThrows(IllegalArgumentException.class, () -> set("confirm-shopping", "yes"));
        assertThrows(IllegalArgumentException.class, () -> set("hologram-text-alignment", "middle"));
        assertThrows(IllegalArgumentException.class, () -> set("storefront-discovery.location-scope", "everywhere"));
        assertThrows(IllegalArgumentException.class, () -> set("hologram-colors.owner", "invalid"));
        active.set("allow-decimals-in-price", false);
        assertThrows(IllegalArgumentException.class, () -> set("auto-calculate-item-amount", "true"));
    }

    @Test
    void limitsTheCostOfSightChecksFromYamlAndCommands() {
        assertEquals(2.0D, Config.normalizeHologramDistance(Double.NaN));
        assertEquals(2.0D, Config.normalizeHologramDistance(Double.POSITIVE_INFINITY));
        assertEquals(0.0D, Config.normalizeHologramDistance(-1));
        assertEquals(256.0D, Config.normalizeHologramDistance(1e30));
        assertEquals(256.0D, set("maximal-distance", "256").value());
        for (String value : List.of("-1", "256.01", "NaN", "Infinity")) {
            assertThrows(IllegalArgumentException.class, () -> set("maximal-distance", value));
        }
    }

    @Test
    void reportsTheActualStoredValueAndWhenItApplies() {
        assertEquals(true, set("advertising.enabled", "TRUE").value());
        assertEquals("CENTER", set("hologram-text-alignment", "center").displayValue());
        assertEquals("#123456", set("hologram-colors.owner", "123456").value());
        assertEquals(LIVE, set("storefront-display.particles.enabled", "false").activation());
        assertEquals(RESTART, set("main-command-name", "trade").activation());
        assertEquals(RESTART, set("enable-worldguard-integration", "false").activation());
        assertEquals(RESTART, set("enable-debug-log", "true").activation());
        assertEquals(RELOAD, set("storefront-discovery.location-scope", "global").activation());
        assertEquals(RELOAD, set("advertising.pass-days", "10").activation());
        assertEquals(RELOAD, set("language-file", "de_DE").activation());
    }

    @Test
    void listsRemoveByValueAndRejectDuplicateMissingOrWrongOperations() {
        active.set("blacklist", List.of("STONE", "DIRT", 1));
        var remove = ConfigEdit.prepare(active, "remove", "blacklist", "1");
        assertEquals(List.of("STONE", "DIRT"), remove.value());
        assertEquals(List.of("STONE", "DIRT", 1), active.get("blacklist"));
        assertThrows(IllegalArgumentException.class, () -> ConfigEdit.prepare(active, "remove", "blacklist", "200"));
        assertThrows(IllegalArgumentException.class, () -> ConfigEdit.prepare(active, "add", "blacklist", "stone"));
        assertThrows(IllegalArgumentException.class, () -> ConfigEdit.prepare(active, "add", "confirm-shopping", "true"));
        assertThrows(IllegalArgumentException.class, () -> set("blacklist", "DIAMOND"));
        assertThrows(IllegalArgumentException.class, () -> ConfigEdit.prepare(active, "add", "areashop-remove-shops", "BAD"));
        var addition = ConfigEdit.prepare(active, "add", "towny-shop-plots.king", "wilds");
        assertEquals(List.of("COMMERCIAL", "WILDS"), addition.value());
        assertEquals(List.of("COMMERCIAL"), active.getList("towny-shop-plots.king"));
        assertEquals(List.of(), ConfigEdit.prepare(active, "remove", "towny-shop-plots.king", "COMMERCIAL").value());
        active.set("towny-shop-plots.king", List.of());
        assertEquals(List.of("WILDS"), ConfigEdit.prepare(active, "add", "towny-shop-plots.king", "WILDS").value());
        active.set("blacklist", java.util.Arrays.asList("STONE", null));
        assertThrows(IllegalArgumentException.class, () -> ConfigEdit.prepare(active, "remove", "blacklist", "STONE"));
        assertEquals(java.util.Arrays.asList("STONE", null), active.get("blacklist"));
    }

    @Test
    void pricesAndBlacklistUseTheTradingIdentityAcrossAliases() {
        ItemStack sword = mock(ItemStack.class);
        ItemStack worn = mock(ItemStack.class);
        when(sword.getType()).thenReturn(Material.DIAMOND_SWORD);
        when(worn.getType()).thenReturn(Material.DIAMOND_SWORD);
        try (var items = mockStatic(ItemUtils.class, withSettings().mockMaker(org.mockito.MockMakers.INLINE))) {
            items.when(() -> ItemUtils.isSameTypeAndDamage(any(), any())).thenCallRealMethod();
            items.when(() -> ItemUtils.getDamage(worn)).thenReturn(1);
            for (String id : List.of("DIAMOND_SWORD", "diamond_sword", "minecraft:diamond_sword", "DIAMOND_SWORD:0")) {
                items.when(() -> ItemUtils.getItemStack(id)).thenReturn(sword);
            }
            items.when(() -> ItemUtils.getItemStack("DIAMOND_SWORD:1")).thenReturn(worn);

            active.set("maximum-prices.DIAMOND_SWORD", 2);
            active.set("blacklist", List.of("DIAMOND_SWORD"));
            String original = active.saveToString();
            for (String alias : List.of("diamond_sword", "minecraft:diamond_sword", "DIAMOND_SWORD:0")) {
                assertThrows(IllegalArgumentException.class, () -> set("minimum-prices." + alias, "3"));
                assertEquals(2.0D, set("minimum-prices." + alias, "2").value());
                var duplicate = assertThrows(IllegalArgumentException.class, () -> set("maximum-prices." + alias, "2"));
                assertTrue(duplicate.getMessage().contains("maximum-prices.DIAMOND_SWORD"));
                assertThrows(IllegalArgumentException.class, () -> ConfigEdit.prepare(active, "add", "blacklist", alias));
            }
            assertEquals(3.0D, set("maximum-prices.DIAMOND_SWORD", "3").value());
            assertEquals(4.0D, set("minimum-prices.DIAMOND_SWORD:1", "4").value());
            assertEquals(List.of("DIAMOND_SWORD", "DIAMOND_SWORD:1"),
                    ConfigEdit.prepare(active, "add", "blacklist", "DIAMOND_SWORD:1").value());
            assertEquals(original, active.saveToString());
            active.set("minimum-prices.minecraft:diamond_sword", 1);
            assertThrows(IllegalArgumentException.class, () -> set("maximum-prices.DIAMOND_SWORD", "0.5"));
        }
    }

    @Test
    void fileCommitPreservesOperatorValuesAndRefusesStaleOrMalformedFiles(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("config.yml");
        String original = "# operator comment\nconfirm-shopping: true\ncustom-local-option: untouched\n";
        Files.writeString(file, original);
        active.loadFromString(original);
        ConfigEdit edit = set("confirm-shopping", "false");
        String expected = active.saveToString();
        assertTrue(ConfigFileEdit.save(file, expected, edit));
        assertTrue(active.getBoolean("confirm-shopping"));
        String saved = Files.readString(file);
        assertTrue(saved.contains("operator comment"));
        assertTrue(saved.contains("confirm-shopping: false"));
        assertTrue(saved.contains("custom-local-option: untouched"));
        assertFalse(ConfigFileEdit.save(file, expected, edit));
        assertEquals(saved, Files.readString(file));
        Files.writeString(file, "broken: [");
        assertThrows(InvalidConfigurationException.class, () -> ConfigFileEdit.save(file, expected, edit));
        assertEquals("broken: [", Files.readString(file));
        assertThrows(IOException.class, () -> ConfigFileEdit.save(temp.resolve("missing.yml"), expected, edit));
    }
}
