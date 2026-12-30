package de.epiceric.shopchest.catalog;

import de.epiceric.shopchest.config.hologram.HologramItemDetails;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.PotionMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Only vanilla registry paths and numeric values cross the public variant boundary. */
public record ProductVariant(Map<String, Integer> enchantments, List<Effect> effects) {
    private static final Pattern PATH = Pattern.compile("[a-z0-9_]{1,48}");
    public static final ProductVariant NONE = new ProductVariant(Map.of(), List.of());

    public ProductVariant {
        enchantments = Map.copyOf(enchantments);
        effects = List.copyOf(effects);
        if (enchantments.keySet().stream().anyMatch(key -> !PATH.matcher(key).matches()))
            throw new IllegalArgumentException("Expected a vanilla enchantment path");
    }

    /** -1 is infinite. Instant effects have no duration. */
    public record Effect(String key, int level, int ticks) {
        public Effect {
            if (!PATH.matcher(key).matches() || ticks < -1)
                throw new IllegalArgumentException("Invalid potion effect");
        }
    }

    /** Read once per decoded shop, on the server thread. Never traverse container contents. */
    public static ProductVariant from(ItemStack product) {
        var meta = product.getItemMeta();
        if (meta == null) return NONE;
        Map<String, Integer> enchants = new HashMap<>();
        collect(meta.getEnchants(), enchants);
        if (meta instanceof EnchantmentStorageMeta book) collect(book.getStoredEnchants(), enchants);
        List<Effect> effects = new ArrayList<>();
        if (meta instanceof PotionMeta potion) {
            for (var effect : potion.getAllEffects()) {
                var type = effect.getType();
                NamespacedKey key = Registry.MOB_EFFECT.getKey(type);
                if (!safe(key)) continue;
                int ticks = type.isInstant() ? 0 : effect.isInfinite() ? -1 : Math.max(0, effect.getDuration());
                effects.add(new Effect(key.getKey(), effect.getAmplifier() + 1, ticks));
            }
        }
        return enchants.isEmpty() && effects.isEmpty() ? NONE : new ProductVariant(enchants, effects);
    }

    private static void collect(Map<Enchantment, Integer> source, Map<String, Integer> target) {
        source.forEach((enchantment, level) -> {
            NamespacedKey key = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT).getKey(enchantment);
            if (safe(key)) target.merge(key.getKey(), level, Math::max);
        });
    }

    private static boolean safe(NamespacedKey key) {
        return key != null && key.getNamespace().equals("minecraft") && PATH.matcher(key.getKey()).matches();
    }

    public boolean matches(ShopSearchRequest request) {
        var enchant = request.enchantment();
        if (enchant != null) {
            Integer level = enchantments.get(enchant.key());
            if (level == null || !enchant.matches(enchant.key(), level)) return false;
        }
        var effect = request.effect();
        return effect == null || effects.stream().anyMatch(value ->
                effect.matches(value.key(), value.level())
                        && (value.ticks() == -1 || value.ticks() >= 20L * request.minimumSeconds()));
    }

    public String summary() {
        if (effects.isEmpty() && enchantments.isEmpty()) return "";
        List<String> visible = new ArrayList<>();
        enchantments.entrySet().stream().sorted(Map.Entry.comparingByKey()).limit(3)
                .forEach(entry -> visible.add(label(entry.getKey(), entry.getValue())));
        effects.stream().sorted(Comparator.comparing(Effect::key).thenComparingInt(Effect::level)
                        .thenComparingInt(Effect::ticks)).limit(3 - visible.size())
                .forEach(effect -> visible.add(label(effect.key(), effect.level()) + switch (effect.ticks()) {
                    case 0 -> "";
                    case -1 -> " (∞)";
                    default -> " (" + HologramItemDetails.formatDuration(effect.ticks()) + ")";
                }));
        int hidden = effects.size() + enchantments.size() - visible.size();
        return String.join(", ", visible) + (hidden == 0 ? "" : " +" + hidden);
    }

    private static String label(String key, int level) {
        String name = key.replace('_', ' ');
        return Character.toUpperCase(name.charAt(0)) + name.substring(1) + " "
                + HologramItemDetails.toRomanNumeral(level);
    }
}
