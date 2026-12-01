package dev.yae.vaultforecast.loot.display;

import dev.yae.vaultforecast.loot.model.LootDrop;
import dev.yae.vaultforecast.loot.model.LootEntry;
import dev.yae.vaultforecast.loot.rarity.LootRarity;
import dev.yae.vaultforecast.loot.rarity.LootRarityClassifier;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class LootDropChatFormatter {
    private static final String SEPARATOR = "────────────────────────";
    private static final String BULLET = "• ";

    private final LootRarityClassifier classifier;

    public LootDropChatFormatter() {
        this(new LootRarityClassifier());
    }

    public LootDropChatFormatter(LootRarityClassifier classifier) {
        this.classifier = classifier;
    }

    public List<Component> format(LootDrop drop, int globalDropNumber, int openingsAway) {
        List<Component> lines = new ArrayList<>();
        lines.add(separator());
        lines.add(header(globalDropNumber, openingsAway));

        for (DisplayEntry entry : displayEntries(drop)) {
            lines.add(itemLine(entry));
        }

        return List.copyOf(lines);
    }

    public Component separator() {
        return Component.literal(SEPARATOR).withStyle(ChatFormatting.DARK_GRAY);
    }

    private static Component header(int globalDropNumber, int openingsAway) {
        return Component.literal("#" + globalDropNumber)
                .withStyle(ChatFormatting.WHITE)
                .append(Component.literal("  (%d opening%s away)".formatted(openingsAway, openingsAway == 1 ? "" : "s"))
                        .withStyle(ChatFormatting.GRAY));
    }

    private static Component itemLine(DisplayEntry entry) {
        MutableComponent name = entry.stack().getHoverName().copy().setStyle(nameStyle(entry));

        return Component.literal(BULLET)
                .withStyle(ChatFormatting.DARK_GRAY)
                .append(name)
                .append(Component.literal(" x").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(String.valueOf(entry.count())).withStyle(ChatFormatting.WHITE));
    }

    private static Style nameStyle(DisplayEntry entry) {
        Style style = Style.EMPTY.withHoverEvent(new HoverEvent.ShowItem(ItemStackTemplate.fromNonEmptyStack(entry.stack())));

        return switch (entry.rarity()) {
            case VALUABLE -> style.withColor(ChatFormatting.WHITE).withBold(true);
            case RARE -> style.withColor(ChatFormatting.WHITE);
            case COMMON -> style.withColor(ChatFormatting.GRAY);
        };
    }

    private List<DisplayEntry> displayEntries(LootDrop drop) {
        Map<MergeKey, Integer> totals = new LinkedHashMap<>();
        Map<MergeKey, LootEntry> examples = new LinkedHashMap<>();

        for (LootEntry entry : drop.items()) {
            MergeKey key = new MergeKey(entry.item(), entry.components());
            totals.merge(key, entry.count(), Integer::sum);
            examples.putIfAbsent(key, entry);
        }

        List<DisplayEntry> entries = new ArrayList<>(totals.size());
        totals.forEach((key, count) -> {
            LootEntry example = examples.get(key);
            LootEntry merged = new LootEntry(example.item(), count, example.components());
            entries.add(new DisplayEntry(merged.toStack(), count, classifier.classify(merged), key));
        });

        entries.sort(ORDER);
        return entries;
    }

    private static final Comparator<DisplayEntry> ORDER = Comparator
            .comparingInt((DisplayEntry entry) -> entry.rarity().ordinal())
            .thenComparing(entry -> BuiltInRegistries.ITEM.getKey(entry.key().item()).toString())
            .thenComparingInt(DisplayEntry::count)
            .thenComparingInt(entry -> entry.key().components().hashCode());

    private record MergeKey(Item item, DataComponentMap components) {
    }

    private record DisplayEntry(ItemStack stack, int count, LootRarity rarity, MergeKey key) {
    }
}
