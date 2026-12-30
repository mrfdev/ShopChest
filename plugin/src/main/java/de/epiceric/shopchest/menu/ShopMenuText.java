package de.epiceric.shopchest.menu;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Short plain-text menu labels, never interpreted as formatting or commands. */
final class ShopMenuText {
    private ShopMenuText() { }

    static List<String> wrap(String value) {
        if (value == null || value.isBlank()) return List.of("Not set");
        final List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : value.split(" +")) {
            if (line.length() > 0 && line.length() + word.length() + 1 > 40) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return List.copyOf(lines);
    }

    static String time(Instant target) {
        long seconds = Duration.between(Instant.now(), target).getSeconds();
        if (seconds <= 0) return "now / elapsed";
        if (seconds < 60) return "in less than a minute";
        if (seconds < 3600) return "in " + (seconds / 60) + " minutes";
        if (seconds < 86400) return "in " + (seconds / 3600) + " hours";
        return "in " + (seconds / 86400) + " days";
    }
}
