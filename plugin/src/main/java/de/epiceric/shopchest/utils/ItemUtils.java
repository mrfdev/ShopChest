package de.epiceric.shopchest.utils;

import java.util.Arrays;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

public class ItemUtils {

    private static final LegacyComponentSerializer LEGACY_COMPONENT_SERIALIZER = LegacyComponentSerializer.legacySection();

    public static Map<Enchantment, Integer> getEnchantments(ItemStack itemStack) {
        if (itemStack.getItemMeta() instanceof EnchantmentStorageMeta) {
            EnchantmentStorageMeta esm = (EnchantmentStorageMeta) itemStack.getItemMeta();
            return esm.getStoredEnchants();
        } else {
            return itemStack.getEnchantments();
        }
    }

    public static PotionType getPotionEffect(ItemStack itemStack) {
        if (itemStack.getItemMeta() instanceof PotionMeta) {    
            return ((PotionMeta)itemStack.getItemMeta()).getBasePotionType();
        }

        return null;
    }

    public static boolean isExtendedPotion(ItemStack itemStack) {
        // Potion extension is represented by the selected base potion type on modern Paper.
        return false;
    }

    public static boolean isBannerPattern(ItemStack itemStack) {
        return itemStack.getType().name().endsWith("BANNER_PATTERN");
    }

    public static boolean isAir(Material type) {
        return Arrays.asList("AIR", "CAVE_AIR", "VOID_AIR").contains(type.name());
    }

    public static int getDamage(ItemStack itemStack) {
        if (itemStack == null || !itemStack.hasItemMeta()) {
            return 0;
        }
        final ItemMeta itemMeta = itemStack.getItemMeta();
        if (itemMeta instanceof Damageable) {
            final Damageable damageable = (Damageable) itemMeta;
            return damageable.hasDamage() ? damageable.getDamage() : 0;
        }
        return 0;
    }

    public static void setDamage(ItemStack itemStack, int damage) {
        if (itemStack == null || damage <= 0) {
            return;
        }
        final ItemMeta itemMeta = itemStack.getItemMeta();
        if (itemMeta == null) {
            return;
        }
        if (itemMeta instanceof Damageable) {
            final Damageable damageable = (Damageable) itemMeta;
            damageable.setDamage(damage);
            itemStack.setItemMeta(damageable);
        }
    }

    public static boolean isSameTypeAndDamage(ItemStack first, ItemStack second) {
        return first != null
                && second != null
                && first.getType() == second.getType()
                && getDamage(first) == getDamage(second);
    }

    public static String serializePlainly(Component component) {
        return component == null ? null : LEGACY_COMPONENT_SERIALIZER.serialize(component);
    }

    /**
     * Get the {@link ItemStack} from a String
     * @param item Serialized ItemStack e.g. {@code "STONE"} or {@code "STONE:1"}
     * @return The de-serialized ItemStack or {@code null} if the serialized item is invalid
     */
    public static ItemStack getItemStack(String item) {
        if (item == null || item.isBlank()) return null;
        String key = item.trim().toUpperCase(java.util.Locale.ROOT);
        if (key.startsWith("MINECRAFT:")) key = key.substring("MINECRAFT:".length());
        String[] parts = key.split(":", -1);
        if (parts.length > 2) return null;
        Material material = Material.getMaterial(parts[0]);
        if (material == null || isAir(material) || !material.isItem()) return null;
        ItemStack stack = ItemStack.of(material);
        if (parts.length == 2) {
            try {
                int damage = Integer.parseInt(parts[1]);
                if (damage < 0) return null;
                setDamage(stack, damage);
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
        return stack;
    }
}
