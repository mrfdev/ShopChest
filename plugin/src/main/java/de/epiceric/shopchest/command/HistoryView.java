package de.epiceric.shopchest.command;

import de.epiceric.shopchest.utils.Permissions;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;

/** The caller authorizes the operation. Only the target determines the transaction perspective. */
record HistoryView(StaffLookup target, boolean staff) {
    boolean allowed(CommandSender sender) {
        if (staff) return privateAccess(sender, Permissions.ADMIN_RECENT);
        return sender instanceof Player p && p.isOnline() && p.getUniqueId().equals(target.id())
                && sender.hasPermission(Permissions.RECENT);
    }

    static boolean privateAccess(CommandSender sender, String permission) {
        return (sender instanceof ConsoleCommandSender || sender instanceof Player p && p.isOnline())
                && sender.hasPermission(permission);
    }

    String command(String root, int page) {
        return "/" + root + (staff ? " admin recent " + target.id() : " recent") + " " + page;
    }
}
