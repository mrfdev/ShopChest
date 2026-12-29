package de.epiceric.shopchest.command;

import de.epiceric.shopchest.external.cmi.CmiCachedOwnerNames;
import de.epiceric.shopchest.utils.Permissions;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StaffLookupTest {
    @Test
    void refusesAnOfflinePaperNameThatConflictsWithTheCurrentCmiRecord() {
        var server = mock(Server.class);
        when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
        when(server.getPluginManager().isPluginEnabled("CMI")).thenReturn(true);
        var target = mock(OfflinePlayer.class);
        UUID id = UUID.randomUUID();
        when(server.getOfflinePlayerIfCached(".Old")).thenReturn(target);
        when(target.getName()).thenReturn(".Old");
        when(target.getUniqueId()).thenReturn(id);
        try (var cmi = mockStatic(CmiCachedOwnerNames.class, withSettings().mockMaker(org.mockito.MockMakers.INLINE))) {
            cmi.when(() -> CmiCachedOwnerNames.find(id)).thenReturn(".New");
            assertTrue(StaffLookup.resolve(server, ".Old").isEmpty());
            cmi.when(() -> CmiCachedOwnerNames.matching(".new")).thenReturn(java.util.Set.of(id));
            assertEquals(id, StaffLookup.resolve(server, ".new").orElseThrow().id());
            assertEquals(id, StaffLookup.resolve(server, id.toString()).orElseThrow().id());
        }
        verify(server, never()).getOfflinePlayer(anyString());
    }

    @Test
    void cachedBedrockIdentityStaysOnEveryPageAndCannotUsePersonalPermission() {
        var server = mock(Server.class);
        when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
        var target = mock(OfflinePlayer.class);
        var id = UUID.fromString("00000000-0000-0000-0009-01faeaf01111");
        when(server.getOfflinePlayerIfCached(".BeDrock")).thenReturn(target);
        when(target.getName()).thenReturn(".bedrock");
        when(target.getUniqueId()).thenReturn(id);
        var found = StaffLookup.resolve(server, ".BeDrock").orElseThrow();
        assertEquals(id, found.id());
        assertTrue(StaffLookup.resolve(server, "bedrock").isEmpty());
        assertTrue(StaffLookup.resolve(server, "1-1-1-1-1").isEmpty());
        assertEquals(id, StaffLookup.resolve(server, id.toString()).orElseThrow().id());
        verify(server, never()).getOfflinePlayer(anyString());
        var view = new HistoryView(found, true);
        assertEquals("/market admin recent " + id + " 3", view.command("market", 3));
        var viewer = mock(Player.class);
        when(viewer.isOnline()).thenReturn(true);
        when(viewer.hasPermission(Permissions.RECENT)).thenReturn(true);
        assertFalse(view.allowed(viewer));
        when(viewer.hasPermission(Permissions.ADMIN_RECENT)).thenReturn(true, false);
        assertTrue(view.allowed(viewer));
        assertFalse(view.allowed(viewer));
        when(viewer.hasPermission(Permissions.ADMIN_RECENT)).thenReturn(true);
        when(viewer.isOnline()).thenReturn(false);
        assertFalse(view.allowed(viewer));
    }

    @Test
    void rejectsConflictingNamesAndOnlyAcceptsCanonicalReceiptReferences() {
        var server = mock(Server.class);
        when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
        var online = mock(Player.class);
        var stale = mock(OfflinePlayer.class);
        when(online.getName()).thenReturn("Owner");
        when(online.getUniqueId()).thenReturn(UUID.randomUUID());
        when(server.getPlayerExact("Owner")).thenReturn(online);
        assertEquals(online.getUniqueId(), StaffLookup.resolve(server, "Owner").orElseThrow().id());
        when(server.getOfflinePlayerIfCached("Owner")).thenReturn(stale);
        when(stale.getName()).thenReturn("owner");
        when(stale.getUniqueId()).thenReturn(UUID.randomUUID());
        assertTrue(StaffLookup.resolve(server, "Owner").isEmpty());
        assertTrue(StaffLookup.reference("a-a-a-a-a").isEmpty());
        assertTrue(StaffLookup.reference("owner").isEmpty());
        assertEquals(online.getUniqueId(), StaffLookup.reference(online.getUniqueId().toString()).orElseThrow());
    }
}
