package de.epiceric.shopchest.advertising;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** Immutable observation of online identities and CMI's known AFK states. */
public record AdvertisementAudienceSnapshot(
        Set<UUID> onlinePlayerIds,
        int activePlayers,
        int unknownPlayers,
        Status status
) {
    public AdvertisementAudienceSnapshot {
        onlinePlayerIds = Set.copyOf(onlinePlayerIds);
        Objects.requireNonNull(status, "status");
        if (activePlayers < 0 || unknownPlayers < 0
                || activePlayers > onlinePlayerIds.size() - unknownPlayers) {
            throw new IllegalArgumentException("Invalid audience counts");
        }
        if (status == Status.READY && unknownPlayers != 0) {
            throw new IllegalArgumentException("Unknown AFK states cannot be ready");
        }
    }

    /** The lookup is local and returns null for an unverified identity/state. */
    public static AdvertisementAudienceSnapshot collect(
            Collection<UUID> onlinePlayerIds,
            Function<UUID, Boolean> afkLookup
    ) {
        final Set<UUID> ids = new LinkedHashSet<>(onlinePlayerIds);
        int active = 0;
        int unknown = 0;
        for (UUID id : ids) {
            final Boolean afk;
            try {
                afk = afkLookup.apply(id);
            } catch (RuntimeException | LinkageError unavailable) {
                unknown++;
                continue;
            }
            if (afk == null) unknown++;
            else if (!afk) active++;
        }
        return new AdvertisementAudienceSnapshot(ids, active, unknown,
                unknown == 0 ? Status.READY : Status.UNKNOWN_AFK_STATE);
    }

    public int onlinePlayers() {
        return onlinePlayerIds.size();
    }

    public boolean ownerOnline(UUID ownerId) {
        return onlinePlayerIds.contains(ownerId);
    }

    public boolean known() {
        return status == Status.READY;
    }

    public String detail() {
        return switch (status) {
            case READY -> activePlayers + " of " + onlinePlayers() + " online players are non-AFK";
            case CMI_UNAVAILABLE -> "Waiting for CMI AFK information";
            case UNKNOWN_AFK_STATE -> "Waiting for verified AFK information for " + unknownPlayers + " online player(s)";
        };
    }

    public enum Status {
        READY,
        CMI_UNAVAILABLE,
        UNKNOWN_AFK_STATE
    }
}
