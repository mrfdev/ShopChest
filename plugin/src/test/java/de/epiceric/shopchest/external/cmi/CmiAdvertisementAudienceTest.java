package de.epiceric.shopchest.external.cmi;

import de.epiceric.shopchest.advertising.AdvertisementAudienceSnapshot;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CmiAdvertisementAudienceTest {
    @Test
    void missingCmiPreservesOnlineCountButDoesNotAssumeAnyoneIsActive() {
        Plugin plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        PluginManager manager = mock(PluginManager.class);
        Player player = mock(Player.class);
        UUID id = UUID.fromString("00000000-0000-0000-0009-01faeaf01111");
        when(plugin.getServer()).thenReturn(server);
        when(server.isPrimaryThread()).thenReturn(true);
        when(server.getPluginManager()).thenReturn(manager);
        doReturn(List.of(player)).when(server).getOnlinePlayers();
        when(player.isOnline()).thenReturn(true);
        when(player.getUniqueId()).thenReturn(id);

        var result = CmiAdvertisementAudience.capture(plugin);

        assertEquals(1, result.onlinePlayers());
        assertEquals(0, result.activePlayers());
        assertEquals(1, result.unknownPlayers());
        assertTrue(result.ownerOnline(id));
        assertEquals(AdvertisementAudienceSnapshot.Status.CMI_UNAVAILABLE, result.status());
        verify(server, never()).getOfflinePlayer(any(UUID.class));
        verify(server, never()).getOfflinePlayer(anyString());
        verify(player, never()).getName();
    }

    @Test
    void refusesAsynchronousPlayerInspection() {
        Plugin plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.isPrimaryThread()).thenReturn(false);
        assertThrows(IllegalStateException.class, () -> CmiAdvertisementAudience.capture(plugin));
        verify(server, never()).getOnlinePlayers();
        verify(server, never()).getPluginManager();
    }
}
