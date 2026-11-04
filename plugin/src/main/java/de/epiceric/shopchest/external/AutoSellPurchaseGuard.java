package de.epiceric.shopchest.external;

import de.epiceric.shopchest.ShopChest;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/**
 * Optional bridge to 1MB Library's public RewardDeliveryGuard contract.
 * Reflection keeps its unpublished API optional: only public methods and the
 * MANUAL_CLAIM enum are used, never plugin fields, files, commands, or internals.
 * The contract is checked on every attempt so provider reloads cannot leave a
 * stale allowance. An enabled provider with an incompatible API fails closed.
 */
public final class AutoSellPurchaseGuard {
    private final ShopChest plugin;
    private Plugin lastFailedProvider;

    public AutoSellPurchaseGuard(ShopChest plugin) {
        this.plugin = plugin;
    }

    public Result check(Player player) {
        if (!Bukkit.isPrimaryThread()) return Result.UNAVAILABLE;
        Plugin provider = plugin.getServer().getPluginManager().getPlugin("1MB-CMIAPI-AutoSell");
        if (provider == null) {
            provider = plugin.getServer().getPluginManager().getPlugin("1MB-Lib-AutoSell");
        }
        if (provider == null || !provider.isEnabled()) {
            lastFailedProvider = null;
            return Result.ALLOWED;
        }

        try {
            // Preview is read-only and identifies the opt-in state independently
            // of item filters, world restrictions, caps, and temporary cooldowns.
            Object preview = provider.getClass().getMethod("preview", Player.class).invoke(provider, player);
            Result state = decision(preview, true);
            if (state == Result.ALLOWED) {
                Class<?> modeType = Class.forName("com.onemb.cmiapi.lib.RewardDeliveryMode",
                        false, provider.getClass().getClassLoader());
                Object manual = null;
                if (modeType.isEnum()) {
                    for (Object value : modeType.getEnumConstants()) {
                        if (((Enum<?>) value).name().equals("MANUAL_CLAIM")) manual = value;
                    }
                }
                if (manual == null) throw new ReflectiveOperationException("Missing MANUAL_CLAIM mode");
                Method prepare = provider.getClass().getMethod("prepare", Player.class, modeType, String.class);
                // Manual mode blocks while enabled. Never request automatic
                // delivery, which would switch AutoSell off for the player.
                state = decision(prepare.invoke(provider, player, manual, "ShopChest purchase"), false);
            }
            if (state == Result.UNAVAILABLE) {
                throw new ReflectiveOperationException("Unrecognized AutoSell safety decision");
            }
            lastFailedProvider = null;
            return state;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (lastFailedProvider != provider) {
                lastFailedProvider = provider;
                plugin.getLogger().warning("Cannot check 1MB AutoSell purchase safety; purchases are blocked "
                        + "until its public reward-safety API is available (" + failure.getClass().getSimpleName() + ").");
                plugin.debug(failure);
            }
            return Result.UNAVAILABLE;
        }
    }

    private static Result decision(Object decision, boolean preview) throws ReflectiveOperationException {
        if (decision == null) return Result.UNAVAILABLE;
        Class<?> type = decision.getClass();
        Object allowed = type.getMethod("allowed").invoke(decision);
        Object changed = type.getMethod("stateChanged").invoke(decision);
        Object readiness = type.getMethod("readiness").invoke(decision);
        Object command = type.getMethod("actionCommand").invoke(decision);
        if (!(allowed instanceof Boolean) || !Boolean.FALSE.equals(changed)) return Result.UNAVAILABLE;
        if (readiness != null) {
            return !preview && Boolean.FALSE.equals(allowed)
                    && readiness instanceof java.util.concurrent.CompletionStage<?> ? Result.BUSY : Result.UNAVAILABLE;
        }
        if (Boolean.TRUE.equals(allowed)) return Result.ALLOWED;
        if ("/autosell".equals(command) || "/autosell toggle".equals(command)) return Result.ENABLED;
        return Result.UNAVAILABLE;
    }

    public enum Result { ALLOWED, ENABLED, BUSY, UNAVAILABLE }
}
