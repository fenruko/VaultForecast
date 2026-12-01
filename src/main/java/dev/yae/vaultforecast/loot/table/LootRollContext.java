package dev.yae.vaultforecast.loot.table;

import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.HolderLookup;
import net.minecraft.util.RandomSource;

public record LootRollContext(RandomSource random, HolderLookup.Provider registries) {
    public HolderLookup.RegistryLookup<Enchantment> enchantments() {
        return registries.lookup(Registries.ENCHANTMENT).orElseThrow();
    }
}
