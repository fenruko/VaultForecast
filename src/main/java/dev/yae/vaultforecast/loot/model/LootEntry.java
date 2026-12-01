package dev.yae.vaultforecast.loot.model;

import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

public record LootEntry(Item item, int count, DataComponentMap components) {
    public static LootEntry fromStack(ItemStack stack) {
        return new LootEntry(
                stack.getItem(),
                stack.getCount(),
                DataComponentMap.builder().addAll(stack.getComponents()).build()
        );
    }

    public ItemStack toStack() {
        ItemStack stack = new ItemStack(item, count);
        DataComponentMap defaults = new ItemStack(item).getComponents();

        for (TypedDataComponent<?> component : components) {
            if (!Objects.equals(defaults.get(component.type()), component.value())) {
                apply(stack, component);
            }
        }

        return stack;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void apply(ItemStack stack, TypedDataComponent<?> component) {
        stack.set((DataComponentType) component.type(), component.value());
    }
}
