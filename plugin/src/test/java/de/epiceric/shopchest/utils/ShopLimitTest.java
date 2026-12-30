package de.epiceric.shopchest.utils;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ShopLimitTest {
    @Test
    void negativePermissionIsUnlimitedEvenBeforeAnyPositiveLimit() {
        ShopUtils shops = new ShopUtils(mock(ShopChest.class));
        Player player = mock(Player.class);
        Set<PermissionAttachmentInfo> nodes = new LinkedHashSet<>();
        when(player.getEffectivePermissions()).thenReturn(nodes);
        int original = Config.defaultLimit;
        try {
            Config.defaultLimit = 5;
            assertEquals(5, shops.getShopLimit(player));
            String unlimited = "shopchest.limit.-1";
            nodes.add(new PermissionAttachmentInfo(player, unlimited, null, true));
            when(player.hasPermission(unlimited)).thenReturn(true);
            assertEquals(-1, shops.getShopLimit(player));
            String numeric = "shopchest.limit.9";
            nodes.add(new PermissionAttachmentInfo(player, numeric, null, true));
            when(player.hasPermission(numeric)).thenReturn(true);
            assertEquals(-1, shops.getShopLimit(player));
            when(player.hasPermission(unlimited)).thenReturn(false);
            assertEquals(9, shops.getShopLimit(player));
        } finally {
            Config.defaultLimit = original;
        }
    }
}
