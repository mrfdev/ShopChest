package de.epiceric.shopchest.advertising;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AdvertisementAudiencePolicyTest {

    private final AdvertisementAudiencePolicy policy =
            AdvertisementAudiencePolicy.standard();

    @Test
    void requiresSixteenOnlinePlayersBeforeBroadcasting() {
        assertEquals(16, policy.minimumOnlinePlayers());
        assertFalse(policy.canBroadcastTo(audience(0, 0)));
        assertFalse(policy.canBroadcastTo(audience(15, 15)));
        assertTrue(policy.canBroadcastTo(audience(16, 8)));
        assertTrue(policy.canBroadcastTo(audience(20, 10)));
    }

    @Test
    void supportsAConfiguredMinimum() {
        final AdvertisementAudiencePolicy configured =
                AdvertisementAudiencePolicy.requiring(10);

        assertFalse(configured.canBroadcastTo(audience(9, 9)));
        assertTrue(configured.canBroadcastTo(audience(10, 5)));
    }

    @Test
    void halfTheAudienceMustBeConfirmedActiveIncludingOddOnlineCounts() {
        assertFalse(policy.canBroadcastTo(audience(16, 7)));
        assertTrue(policy.canBroadcastTo(audience(16, 8)));
        assertFalse(policy.canBroadcastTo(audience(17, 8)));
        assertTrue(policy.canBroadcastTo(audience(17, 9)));
        assertFalse(policy.canBroadcastTo(audience(20, 9)));
        assertEquals(1_073_741_824, AdvertisementAudiencePolicy.requiredActivePlayers(Integer.MAX_VALUE));
    }

    @Test
    void missingProviderOrUnknownAfkStateNeverPassesTheAudienceGate() {
        Set<UUID> ids = ids(16);
        assertFalse(policy.canBroadcastTo(new AdvertisementAudienceSnapshot(ids, 0, 16,
                AdvertisementAudienceSnapshot.Status.CMI_UNAVAILABLE)));
        assertFalse(policy.canBroadcastTo(new AdvertisementAudienceSnapshot(ids, 15, 1,
                AdvertisementAudienceSnapshot.Status.UNKNOWN_AFK_STATE)));
    }

    @Test
    void offlineConsentControlsOnlyOwnerPresenceAndNeverBypassesAudienceRules() {
        UUID onlineOwner = new UUID(0L, 1L);
        UUID offlineOwner = new UUID(0L, 100L);
        assertTrue(policy.canBroadcastFor(onlineOwner, false, audience(16, 8)));
        assertFalse(policy.canBroadcastFor(offlineOwner, false, audience(16, 8)));
        assertTrue(policy.canBroadcastFor(offlineOwner, true, audience(16, 8)));
        assertFalse(policy.canBroadcastFor(offlineOwner, true, audience(15, 15)));
        assertFalse(policy.canBroadcastFor(offlineOwner, true, audience(16, 7)));
    }

    @Test
    void rejectsInvalidConfigurationAndObservations() {
        assertThrows(IllegalArgumentException.class, () -> AdvertisementAudiencePolicy.requiring(0));
        assertThrows(IllegalArgumentException.class, () -> AdvertisementAudiencePolicy.requiredActivePlayers(-1));
        assertThrows(IllegalArgumentException.class, () -> audience(6, 7));
        assertThrows(IllegalArgumentException.class, () -> new AdvertisementAudienceSnapshot(ids(6), 2, 1,
                AdvertisementAudienceSnapshot.Status.READY));
    }

    private static AdvertisementAudienceSnapshot audience(int online, int active) {
        return new AdvertisementAudienceSnapshot(ids(online), active, 0, AdvertisementAudienceSnapshot.Status.READY);
    }

    private static Set<UUID> ids(int count) {
        return IntStream.range(0, count).mapToObj(index -> new UUID(0L, index + 1L)).collect(Collectors.toSet());
    }
}
