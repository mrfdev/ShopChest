package de.epiceric.shopchest.command;

import de.epiceric.shopchest.external.cmi.CmiCachedOwnerNames;
import org.bukkit.Server;

import java.util.HashSet;
import java.util.Optional;
import java.util.UUID;

/** Exact local names for staff queries. Explicit UUIDs remain usable after a rename or cache eviction. */
record StaffLookup(UUID id, String label) {
    static Optional<UUID> reference(String text) {
        try {
            UUID id = UUID.fromString(text);
            return id.toString().equalsIgnoreCase(text) ? Optional.of(id) : Optional.empty();
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    static Optional<StaffLookup> resolve(Server server, String input) {
        var explicit = reference(input);
        if (explicit.isPresent()) return Optional.of(new StaffLookup(explicit.get(), explicit.get().toString()));
        if (!input.matches("[.A-Za-z0-9_]{1,32}")) return Optional.empty();
        var ids = new HashSet<UUID>();
        var online = server.getPlayerExact(input);
        if (online != null && input.equalsIgnoreCase(online.getName())) ids.add(online.getUniqueId());
        var cached = server.getOfflinePlayerIfCached(input);
        if (cached != null && input.equalsIgnoreCase(cached.getName())) ids.add(cached.getUniqueId());
        if (server.getPluginManager().isPluginEnabled("CMI")) {
            try {
                ids.addAll(CmiCachedOwnerNames.matching(input));
                if (ids.size() != 1) return Optional.empty();
                String currentName = CmiCachedOwnerNames.find(ids.iterator().next());
                if (currentName != null && !input.equalsIgnoreCase(currentName)) return Optional.empty();
            } catch (RuntimeException | LinkageError unavailable) {
                return Optional.empty();
            }
        }
        if (ids.size() != 1) return Optional.empty();
        UUID id = ids.iterator().next();
        var current = server.getPlayer(id);
        if (current != null && !input.equalsIgnoreCase(current.getName())) return Optional.empty();
        return Optional.of(new StaffLookup(id, input + " (" + id + ")"));
    }
}
