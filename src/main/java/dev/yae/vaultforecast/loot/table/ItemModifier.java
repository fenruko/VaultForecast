package dev.yae.vaultforecast.loot.table;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.OminousBottleAmplifier;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Util;
import net.minecraft.util.Mth;

import java.util.List;

@FunctionalInterface
public interface ItemModifier {
    ItemStack apply(ItemStack stack, LootRollContext context);

    static ItemModifier setCount(LootNumber count) {
        return (stack, context) -> {
            stack.setCount(count.nextInt(context));
            return stack;
        };
    }

    static ItemModifier setPotion(Holder<Potion> potion) {
        return (stack, context) -> {
            stack.update(
                    DataComponents.POTION_CONTENTS,
                    PotionContents.EMPTY,
                    potion,
                    PotionContents::withPotion
            );
            return stack;
        };
    }

    static ItemModifier setOminousBottleAmplifier(LootNumber amplifier) {
        return (stack, context) -> {
            int value = Mth.clamp(amplifier.nextInt(context), 0, 4);
            stack.set(DataComponents.OMINOUS_BOTTLE_AMPLIFIER, new OminousBottleAmplifier(value));
            return stack;
        };
    }

    static ItemModifier setDamage(LootNumber damage) {
        return (stack, context) -> {
            float rolled = damage.nextFloat(context);
            if (stack.isDamageableItem()) {
                int maxDamage = stack.getMaxDamage();
                float remaining = 1.0F - Mth.clamp(rolled, 0.0F, 1.0F);
                stack.setDamageValue(Mth.floor(remaining * maxDamage));
            }
            return stack;
        };
    }

    static ItemModifier enchantWithLevels(LootNumber levels, TagKey<Enchantment> options) {
        return (stack, context) -> EnchantmentHelper.enchantItem(
                context.random(),
                stack,
                levels.nextInt(context),
                context.enchantments().getOrThrow(options).stream()
        );
    }

    static ItemModifier enchantRandomly(List<ResourceKey<Enchantment>> options) {
        return (stack, context) -> {
            List<Holder.Reference<Enchantment>> candidates = options.stream()
                    .map(key -> context.enchantments().getOrThrow(key))
                    .toList();

            Holder<Enchantment> enchantment = Util.getRandom(candidates, context.random());
            int level = Mth.nextInt(
                    context.random(),
                    enchantment.value().getMinLevel(),
                    enchantment.value().getMaxLevel()
            );

            ItemStack result = stack.is(Items.BOOK) ? new ItemStack(Items.ENCHANTED_BOOK) : stack;
            result.enchant(enchantment, level);
            return result;
        };
    }

    static ItemModifier setEnchantment(ResourceKey<Enchantment> enchantment, int level) {
        return (stack, context) -> {
            ItemStack result = stack.is(Items.BOOK) ? new ItemStack(Items.ENCHANTED_BOOK) : stack;
            Holder<Enchantment> entry = context.enchantments().getOrThrow(enchantment);
            EnchantmentHelper.updateEnchantments(result, builder -> builder.set(entry, Mth.clamp(level, 0, 255)));
            return result;
        };
    }
}
