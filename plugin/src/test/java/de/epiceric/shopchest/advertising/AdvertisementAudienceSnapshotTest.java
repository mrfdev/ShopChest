package de.epiceric.shopchest.advertising;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AdvertisementAudienceSnapshotTest {
    private static final UUID JAVA = UUID.fromString("98e15927-4dd2-4b2b-91b8-928f402d9871");
    private static final UUID BEDROCK = UUID.fromString("00000000-0000-0000-0009-01faeaf01111");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0009-01faeaf02222");

    @Test
    void countsActualJavaAndBedrockIdentitiesWithoutNameResolution() {
        List<UUID> observed = new ArrayList<>();
        Map<UUID, Boolean> afk = Map.of(JAVA, false, BEDROCK, true);
        var result = AdvertisementAudienceSnapshot.collect(List.of(JAVA, BEDROCK), id -> {
            observed.add(id);
            return afk.get(id);
        });
        assertEquals(List.of(JAVA, BEDROCK), observed);
        assertEquals(2, result.onlinePlayers());
        assertEquals(1, result.activePlayers());
        assertTrue(result.known());
        assertTrue(result.ownerOnline(BEDROCK), "An AFK owner is still online");
        assertFalse(result.ownerOnline(OTHER));
    }

    @Test
    void missingOrFailedAfkLookupsRemainUnknownInsteadOfBecomingActive() {
        var result = AdvertisementAudienceSnapshot.collect(List.of(JAVA, BEDROCK, OTHER), id -> {
            if (id.equals(JAVA)) return false;
            if (id.equals(BEDROCK)) return null;
            throw new IllegalStateException("Provider unavailable");
        });
        assertEquals(1, result.activePlayers());
        assertEquals(2, result.unknownPlayers());
        assertEquals(AdvertisementAudienceSnapshot.Status.UNKNOWN_AFK_STATE, result.status());
        assertFalse(result.known());
    }

    @Test
    void snapshotsDoNotRetainMutableOnlineCollectionsOrDuplicatePlayers() {
        var online = new ArrayList<>(List.of(JAVA, BEDROCK, JAVA));
        var result = AdvertisementAudienceSnapshot.collect(online, id -> false);
        online.clear();
        assertEquals(2, result.onlinePlayers());
        assertEquals(2, result.activePlayers());
        assertThrows(UnsupportedOperationException.class, () -> result.onlinePlayerIds().clear());
    }
}
