package dev.yae.vaultforecast.loot.rarity;

import dev.yae.vaultforecast.loot.model.LootEntry;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.Holder;

import java.util.Set;

public final class LootRarityClassifier {

    private static final Set<Item> VALUABLE_ITEMS = Set.of(
            Items.ENCHANTED_GOLDEN_APPLE,
            Items.HEAVY_CORE,
            Items.TRIDENT
    );

    private static final Set<Item> RARE_ITEMS = Set.of(
            Items.FLOW_ARMOR_TRIM_SMITHING_TEMPLATE,
            Items.FLOW_BANNER_PATTERN,
            Items.MUSIC_DISC_CREATOR,
            Items.BOLT_ARMOR_TRIM_SMITHING_TEMPLATE,
            Items.GUSTER_BANNER_PATTERN,
            Items.MUSIC_DISC_PRECIPICE,
            Items.GOLDEN_APPLE,
            Items.DIAMOND_BLOCK,
            Items.OMINOUS_BOTTLE,
            Items.GOLDEN_CARROT,
            Items.HONEY_BOTTLE
    );

    private static final ResourceKey<Enchantment> VALUABLE_ENCHANTMENT = Enchantments.WIND_BURST;

    public LootRarity classify(LootEntry entry) {
        DataComponentMap components = entry.components();

        if (VALUABLE_ITEMS.contains(entry.item()) || hasValuableEnchantment(components)) {
            return LootRarity.VALUABLE;
        }

        if (RARE_ITEMS.contains(entry.item()) || isEnchanted(components) || hasPotion(components)) {
            return LootRarity.RARE;
        }

        return LootRarity.COMMON;
    }

    private static boolean hasValuableEnchantment(DataComponentMap components) {
        return contains(components.get(DataComponents.STORED_ENCHANTMENTS), VALUABLE_ENCHANTMENT)
                || contains(components.get(DataComponents.ENCHANTMENTS), VALUABLE_ENCHANTMENT);
    }

    private static boolean isEnchanted(DataComponentMap components) {
        return isPresent(components.get(DataComponents.STORED_ENCHANTMENTS))
                || isPresent(components.get(DataComponents.ENCHANTMENTS));
    }

    private static boolean hasPotion(DataComponentMap components) {
        PotionContents potion = components.get(DataComponents.POTION_CONTENTS);
        return potion != null && potion.potion().isPresent();
    }

    private static boolean contains(ItemEnchantments enchantments, ResourceKey<Enchantment> wanted) {
        if (enchantments == null) {
            return false;
        }

        for (Holder<Enchantment> enchantment : enchantments.getEnchantments()) {
            if (enchantment.is(wanted)) {
                return true;
            }
        }

        return false;
    }

    private static boolean isPresent(ItemEnchantments enchantments) {
        return enchantments != null && !enchantments.isEmpty();
    }
}
