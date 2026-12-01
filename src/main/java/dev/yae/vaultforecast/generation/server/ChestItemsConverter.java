package dev.yae.vaultforecast.generation.server;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.DataResult;
import dev.yae.vaultforecast.loot.model.LootDrop;
import dev.yae.vaultforecast.generation.VaultGenerationException;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;

import java.util.ArrayList;
import java.util.List;

public final class ChestItemsConverter {
    private final RegistryOps<Tag> ops;

    public ChestItemsConverter(HolderLookup.Provider registries) {
        this.ops = RegistryOps.create(NbtOps.INSTANCE, registries);
    }

    public ListTag parseItems(String snbt, int index) throws VaultGenerationException {
        Tag parsed;
        try {
            parsed = TagParser.create(NbtOps.INSTANCE).parseFully(snbt);
        } catch (CommandSyntaxException exception) {
            throw new VaultGenerationException(
                    "Could not read the loot the vanilla server reported for drop %d.".formatted(index + 1), exception);
        }

        if (!(parsed instanceof ListTag items)) {
            throw new VaultGenerationException(
                    "The vanilla server reported drop %d as %s instead of an item list."
                            .formatted(index + 1, parsed.getClass().getSimpleName()));
        }

        if (items.isEmpty()) {
            throw new VaultGenerationException(
                    "The vanilla server produced an empty chest for drop %d, so a loot command must have failed."
                            .formatted(index + 1));
        }

        return items;
    }

    public LootDrop toDrop(ListTag items, int index) throws VaultGenerationException {
        List<ItemStack> stacks = new ArrayList<>(items.size());

        for (Tag element : items) {
            DataResult<ItemStack> result = ItemStack.CODEC.parse(ops, element);
            ItemStack stack = result.result().orElse(null);

            if (stack == null) {
                throw new VaultGenerationException(
                        "Could not read an item of drop %d from the vanilla server: %s"
                                .formatted(index + 1, result.error().map(DataResult.Error::message).orElse("unknown error")));
            }

            stacks.add(stack);
        }

        return LootDrop.canonical(stacks);
    }
}
