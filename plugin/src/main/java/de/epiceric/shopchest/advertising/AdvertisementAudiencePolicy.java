package de.epiceric.shopchest.advertising;

import java.util.UUID;

/** Requires a sufficient online audience with at least half confirmed non-AFK. */
public final class AdvertisementAudiencePolicy {

    public static final int DEFAULT_MINIMUM_ONLINE_PLAYERS = 16;

    private final int minimumOnlinePlayers;

    private AdvertisementAudiencePolicy(int minimumOnlinePlayers) {
        if (minimumOnlinePlayers < 1) {
            throw new IllegalArgumentException("minimumOnlinePlayers must be positive");
        }
        this.minimumOnlinePlayers = minimumOnlinePlayers;
    }

    public static AdvertisementAudiencePolicy standard() {
        return requiring(DEFAULT_MINIMUM_ONLINE_PLAYERS);
    }

    public static AdvertisementAudiencePolicy requiring(int minimumOnlinePlayers) {
        return new AdvertisementAudiencePolicy(minimumOnlinePlayers);
    }

    public int minimumOnlinePlayers() {
        return minimumOnlinePlayers;
    }

    public boolean canBroadcastTo(AdvertisementAudienceSnapshot audience) {
        return audience.known() && audience.onlinePlayers() >= minimumOnlinePlayers
                && audience.activePlayers() >= requiredActivePlayers(audience.onlinePlayers());
    }

    public boolean canBroadcastFor(UUID ownerId, boolean allowOffline, AdvertisementAudienceSnapshot audience) {
        return canBroadcastTo(audience) && (allowOffline || audience.ownerOnline(ownerId));
    }

    public static int requiredActivePlayers(int onlinePlayers) {
        if (onlinePlayers < 0) throw new IllegalArgumentException("onlinePlayers cannot be negative");
        return onlinePlayers / 2 + onlinePlayers % 2;
    }
}
