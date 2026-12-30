package de.epiceric.shopchest.external.cmi;

import com.Zrips.CMI.CMI;
import com.Zrips.CMI.Containers.CMIUser;
import de.epiceric.shopchest.advertising.AdvertisementAudienceSnapshot;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Reads CMI's local user and AFK maps only; never resolves an identity or loads an offline user. */
public final class CmiAdvertisementAudience {
    private CmiAdvertisementAudience() { }

    public static AdvertisementAudienceSnapshot capture(Plugin plugin) {
        if (!plugin.getServer().isPrimaryThread()) {
            throw new IllegalStateException("Advertising audience must be observed on the server thread");
        }
        final Set<UUID> online = new LinkedHashSet<>();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (player.isOnline()) online.add(player.getUniqueId());
        }
        final Plugin cmi = plugin.getServer().getPluginManager().getPlugin("CMI");
        if (cmi == null || !cmi.isEnabled()) return unavailable(online);
        try {
            final CMI instance = CMI.getInstance();
            if (instance == null || instance.getPlayerManager() == null) return unavailable(online);
            final Map<UUID, CMIUser> users = instance.getPlayerManager().getAllUsers();
            if (users == null) return unavailable(online);
            return AdvertisementAudienceSnapshot.collect(online, id -> {
                final CMIUser user = users.get(id);
                return user != null && id.equals(user.getUniqueId()) ? user.isAfk() : null;
            });
        } catch (RuntimeException | LinkageError unavailable) {
            return unavailable(online);
        }
    }

    private static AdvertisementAudienceSnapshot unavailable(Set<UUID> online) {
        return new AdvertisementAudienceSnapshot(online, 0, online.size(),
                AdvertisementAudienceSnapshot.Status.CMI_UNAVAILABLE);
    }
}
