package de.epiceric.shopchest.language.item;

import net.kyori.adventure.text.TranslatableComponent;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class LocalizedItemNameManagerTest {
    @Test
    void stackWithoutACraftDelegateCanStillRenderItsMaterial() {
        var type = mock(Material.class, withSettings().mockMaker(MockMakers.INLINE));
        when(type.getKey()).thenReturn(NamespacedKey.minecraft("stone"));
        when(type.name()).thenReturn("STONE");
        when(type.translationKey()).thenReturn("block.minecraft.stone");
        // A wrapper may supply its own material but inherit Paper's delegating translationKey().
        ItemStack wrapped = new ItemStack() {
            @Override public Material getType() { return type; }
            @Override public boolean hasItemMeta() { return false; }
            @Override public org.bukkit.inventory.meta.ItemMeta getItemMeta() { return null; }
        };
        var names = new LocalizedItemNameManager(Map.of());
        assertEquals("Stone", names.getItemName(wrapped));
        var translated = (TranslatableComponent) names.getItemNameComponent(wrapped);
        assertEquals("block.minecraft.stone", translated.key());
        assertEquals("Stone", translated.fallback());
    }

    @Test
    void aStackSpecificKeyIsReadOnceAndTakesPrecedenceOverTheBaseMaterial() {
        var stack = mock(ItemStack.class, withSettings().mockMaker(MockMakers.INLINE));
        when(stack.getType()).thenReturn(Material.POTION);
        when(stack.translationKey()).thenReturn("item.minecraft.potion.effect.healing");
        var names = new LocalizedItemNameManager(Map.of());
        var translated = (TranslatableComponent) names.getItemNameComponent(stack);
        assertEquals("item.minecraft.potion.effect.healing", translated.key());
        verify(stack).translationKey();
    }


    @Test
    void acceptsFullNamespacedAndSimpleOverrideKeys() {
        assertEquals(
                "Full key",
                LocalizedItemNameManager.findOverride(
                        Map.of("block.minecraft.oak_log", "Full key"),
                        "block.minecraft.oak_log",
                        NamespacedKey.minecraft("oak_log"),
                        "OAK_LOG"));
        assertEquals(
                "Namespaced key",
                LocalizedItemNameManager.findOverride(
                        Map.of("minecraft:oak_log", "Namespaced key"),
                        "block.minecraft.oak_log",
                        NamespacedKey.minecraft("oak_log"),
                        "OAK_LOG"));
        assertEquals(
                "Simple key",
                LocalizedItemNameManager.findOverride(
                        Map.of("oak_log", "Simple key"),
                        "block.minecraft.oak_log",
                        NamespacedKey.minecraft("oak_log"),
                        "OAK_LOG"));
    }

    @Test
    void futureTranslationKeysProduceReadableFallbacks() {
        assertEquals(
                "Golden Dandelion",
                LocalizedItemNameManager.getReadableName(
                        Material.DANDELION,
                        "item.minecraft.golden_dandelion"));
        assertEquals(
                "Sulfur",
                LocalizedItemNameManager.getReadableName(
                        Material.GUNPOWDER,
                        "item.minecraft.sulfur"));
    }

    @Test
    void ignoresValuesThatPreviouslyLeakedIntoHolograms() {
        assertFalse(LocalizedItemNameManager.isUsableOverride(""));
        assertFalse(LocalizedItemNameManager.isUsableOverride("ERROR"));
        assertFalse(LocalizedItemNameManager.isUsableOverride("unknown item"));
        assertFalse(LocalizedItemNameManager.isUsableOverride("Not Configured"));
        assertTrue(LocalizedItemNameManager.isUsableOverride("Oak Log"));
    }
}
