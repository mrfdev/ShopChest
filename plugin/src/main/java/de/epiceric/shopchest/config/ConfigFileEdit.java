package de.epiceric.shopchest.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;

/** Worker-only file transaction. The live configuration remains server-thread confined. */
final class ConfigFileEdit {
    private ConfigFileEdit() {}

    static boolean save(Path file, String expected, ConfigEdit edit) throws IOException, InvalidConfigurationException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing config.yml");
        String original = Files.readString(file);
        YamlConfiguration copy = new YamlConfiguration();
        copy.loadFromString(original);
        if (!copy.saveToString().equals(expected)) return false;
        copy.set(edit.property(), edit.value());
        Path temporary = Files.createTempFile(file.getParent(), ".shopchest-", ".tmp");
        try {
            Files.writeString(temporary, copy.saveToString());
            if (Files.getFileAttributeView(file, PosixFileAttributeView.class) != null) {
                Files.setPosixFilePermissions(temporary, Files.getPosixFilePermissions(file));
            }
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !Files.readString(file).equals(original)) {
                return false;
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
