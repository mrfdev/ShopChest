package de.epiceric.shopchest.external.cmi;

import com.Zrips.CMI.CMI;
import com.Zrips.CMI.Containers.CMIUser;

import java.util.UUID;

/** Kept separate so CMI remains optional. No getUser fallback, database read, or offline player lookup. */
public final class CmiCachedOwnerNames {
    private CmiCachedOwnerNames() {
    }

    /** Do not use CMI's nickname matching or a lookup that can trigger an offline load. */
    public static java.util.Set<UUID> matching(String name) {
        var ids = new java.util.HashSet<UUID>();
        for (var entry : CMI.getInstance().getPlayerManager().getAllUsers().entrySet()) {
            CMIUser user = entry.getValue();
            if (user != null && name.equalsIgnoreCase(user.getName(false))) {
                if (!entry.getKey().equals(user.getUniqueId())) throw new IllegalStateException("Conflicting CMI owner");
                ids.add(user.getUniqueId());
                if (ids.size() > 1) break;
            }
        }
        return ids;
    }

    public static String find(UUID ownerId) {
        CMIUser user = CMI.getInstance().getPlayerManager().getAllUsers().get(ownerId);
        if (user == null) return null;
        if (!ownerId.equals(user.getUniqueId())) throw new IllegalStateException("Conflicting CMI owner");
        return user.getName(false);
    }
}
