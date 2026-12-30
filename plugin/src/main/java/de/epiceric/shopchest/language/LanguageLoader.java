package de.epiceric.shopchest.language;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.logging.Logger;

import org.jetbrains.annotations.NotNull;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.FileLoader;
import de.epiceric.shopchest.config.LanguageConfigurationLoader;
import de.epiceric.shopchest.language.item.ItemNameManager;
import de.epiceric.shopchest.language.item.ItemNameDiagnostics;
import de.epiceric.shopchest.language.item.LocalizedItemNameManager;

public class LanguageLoader {

    private final static String DEFAULT_LOCALE = "en_US";
    private final static String MESSAGES_FILENAME = "messages";
    private final static String ITEMS_FILENAME = "items";

    private final ShopChest shopChestPlugin;
    private final String locale;
    private final Logger logger;
    private final FileLoader fileLoader;
    private final LanguageConfigurationLoader languageConfigurationLoader;

    public LanguageLoader(@NotNull ShopChest shopChestPlugin, @NotNull String locale) {
        this.shopChestPlugin = shopChestPlugin;
        this.locale = locale;
        logger = shopChestPlugin.getLogger();
        fileLoader = new FileLoader();
        languageConfigurationLoader = new LanguageConfigurationLoader();
    }

    @NotNull
    public LanguageManager loadLanguageManager() {
        final MessageRegistry messageRegistry = loadMessageRegistry();
        final ItemNameManager itemNameManager = loadItemNameManager();
        return new LanguageManager(messageRegistry, itemNameManager);
    }

    @NotNull
    private MessageRegistry loadMessageRegistry() {
        final String messageLocalizedFileName = getLocalizedFileName(MESSAGES_FILENAME, locale);
        final String messageSavePath = getSavePath(messageLocalizedFileName);
        final String messageResourcePath = getResourcePath(messageLocalizedFileName);
        final String messageDefaultResourcePath = getResourcePath(
                getLocalizedFileName(MESSAGES_FILENAME, DEFAULT_LOCALE));
        final File messagesFile;
        try {
            messagesFile = fileLoader.loadFile(messageSavePath, shopChestPlugin, messageResourcePath,
                    messageDefaultResourcePath);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        final Map<String, String> storedMessages = languageConfigurationLoader.getTranslations(messagesFile, logger);
        final MessageRegistryLoader messageRegistryLoader = new MessageRegistryLoader(
                storedMessages, localizedDefaults(messageResourcePath));
        final String[] messages = messageRegistryLoader.getMessages();
        return new MessageRegistry(messages, p -> shopChestPlugin.getEconomy().format(p));
    }

    private Map<String, String> localizedDefaults(String path) {
        if (DEFAULT_LOCALE.equals(locale)) return Map.of();
        try (var stream = shopChestPlugin.getResource(path)) {
            if (stream == null) return Map.of();
            var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return languageConfigurationLoader.getTranslations(reader.lines().toList(), logger);
        } catch (IOException | java.io.UncheckedIOException failure) {
            logger.warning("Cannot load bundled " + locale + " messages. Using English for missing keys.");
            return Map.of();
        }
    }

    @NotNull
    private ItemNameManager loadItemNameManager() {
        final String itemSavePath = getSavePath(getLocalizedFileName(ITEMS_FILENAME, locale));
        final String itemsResourcePath = getResourcePath(getFullFileName(ITEMS_FILENAME));
        final File itemsFile;
        try {
            itemsFile = fileLoader.loadFile(itemSavePath, shopChestPlugin, itemsResourcePath);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        final Map<String, String> storedItems = languageConfigurationLoader.getTranslations(itemsFile, logger);
        final LocalizedItemNameManager itemNameManager = new LocalizedItemNameManager(storedItems);
        final ItemNameDiagnostics diagnostics = itemNameManager.auditRuntimeItems();
        logger.info("Item naming: " + diagnostics.translatableItems() + "/"
                + diagnostics.runtimeItems() + " runtime items have translation keys; "
                + diagnostics.localeOverrides() + " locale override(s) loaded"
                + (diagnostics.ignoredOverrides() > 0
                        ? "; " + diagnostics.ignoredOverrides() + " invalid override(s) ignored"
                        : ""));
        if (!diagnostics.complete()) {
            logger.warning("Items without usable runtime translation keys: "
                    + String.join(", ", diagnostics.missingTranslationKeys()));
        }
        return itemNameManager;
    }

    @NotNull
    private String getFullFileName(@NotNull String fileName) {
        return fileName + ".lang";
    }

    @NotNull
    private String getLocalizedFileName(@NotNull String baseName, @NotNull String locale) {
        return getFullFileName(baseName + "-" + locale);
    }

    @NotNull
    private String getResourcePath(@NotNull String fileName) {
        return "lang/" + fileName;
    }

    @NotNull
    private String getSavePath(@NotNull String fileName) {
        return "lang" + File.separator + fileName;
    }

}
