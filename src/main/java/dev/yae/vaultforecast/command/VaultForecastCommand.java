package dev.yae.vaultforecast.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import dev.yae.vaultforecast.config.VaultForecastConfig;
import dev.yae.vaultforecast.generation.GeneratorContext;
import dev.yae.vaultforecast.generation.VaultGenerationRequest;
import dev.yae.vaultforecast.generation.VaultGenerationResult;
import dev.yae.vaultforecast.generation.VaultGenerationService;
import dev.yae.vaultforecast.generation.VaultSequenceGenerator;
import dev.yae.vaultforecast.loot.FindableItem;
import dev.yae.vaultforecast.loot.VaultType;
import dev.yae.vaultforecast.loot.display.LootDropChatFormatter;
import dev.yae.vaultforecast.loot.model.LootDrop;
import dev.yae.vaultforecast.observation.VaultDropObserver;
import dev.yae.vaultforecast.prediction.LootFinder;
import dev.yae.vaultforecast.session.VaultSession;
import dev.yae.vaultforecast.session.VaultSessionManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;

public final class VaultForecastCommand {
    private static final LootDropChatFormatter FORMATTER = new LootDropChatFormatter();

    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(VaultForecastCommandTree.build(new VaultForecastCommandTree.InteractionHandlers<>(
                VaultForecastCommand::seed,
                VaultForecastCommand::load,
                VaultForecastCommand::count,
                VaultForecastCommand::watch,
                VaultForecastCommand::get,
                VaultForecastCommand::find,
                VaultForecastCommand::resetAll,
                VaultForecastCommand::resetType,
                VaultForecastCommand::maxGap,
                VaultForecastCommand::forget)));
    }

    private static int maxGap(CommandContext<FabricClientCommandSource> context) {
        FabricClientCommandSource source = context.getSource();
        int gap = VaultForecastCommandTree.readMaxGap(context);

        VaultForecastConfig.getInstance().setMaxGap(gap);

        source.sendFeedback(Component.literal("Max gap set to ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(String.valueOf(gap)).withStyle(ChatFormatting.WHITE)));

        return Command.SINGLE_SUCCESS;
    }

    private static int forget(CommandContext<FabricClientCommandSource> context) {
        FabricClientCommandSource source = context.getSource();
        int forgotten = VaultDropObserver.getInstance().forget();

        source.sendFeedback(forgotten == 0
                ? Component.literal("No vaults were being watched").withStyle(ChatFormatting.GRAY)
                : Component.literal("Stopped watching ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(String.valueOf(forgotten)).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(forgotten == 1 ? " vault" : " vaults").withStyle(ChatFormatting.GRAY)));

        return Command.SINGLE_SUCCESS;
    }

    public static VaultSession session() {
        return VaultSessionManager.getInstance().session();
    }

    private static int get(CommandContext<FabricClientCommandSource> context, VaultType type, int count) {
        FabricClientCommandSource source = context.getSource();

        OptionalInt synced = syncedIndex(source, type);
        if (synced.isEmpty()) {
            return 0;
        }

        int currentIndex = synced.getAsInt();
        List<LootDrop> future = session().finder(type).orElseThrow().getFutureDrops(count);

        source.sendFeedback(header(type));

        for (int offset = 0; offset < future.size(); offset++) {
            int globalDropNumber = currentIndex + offset + 2;
            FORMATTER.format(future.get(offset), globalDropNumber, offset + 1).forEach(source::sendFeedback);
        }

        if (!future.isEmpty()) {
            source.sendFeedback(FORMATTER.separator());
        }

        if (future.size() < count) {
            source.sendFeedback(Component.literal("The loaded sequence ends here - %d of %d requested drops were available."
                    .formatted(future.size(), count)).withStyle(ChatFormatting.DARK_GRAY));
        }

        return Command.SINGLE_SUCCESS;
    }

    private static int changeGap(int value) {
        return 0;
    }

    private static int find(CommandContext<FabricClientCommandSource> context, VaultType type) {
        FabricClientCommandSource source = context.getSource();

        FindableItem target;
        try {
            target = VaultForecastCommandTree.readFindTarget(context, type);
        } catch (IllegalArgumentException exception) {
            source.sendFeedback(Component.literal(exception.getMessage()).withStyle(ChatFormatting.GRAY));
            return 0;
        }

        OptionalInt synced = syncedIndex(source, type);
        if (synced.isEmpty()) {
            return 0;
        }

        int currentIndex = synced.getAsInt();
        List<LootDrop> drops = session().drops(type);
        OptionalInt hit = target.firstMatch(drops, currentIndex + 1);

        if (hit.isEmpty()) {
            source.sendFeedback(Component.literal("No ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(target.id()).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" in the rest of the loaded %s sequence - try /vaultp load for a longer one"
                            .formatted(type.displayName())).withStyle(ChatFormatting.GRAY)));
            return 0;
        }

        int index = hit.getAsInt();
        source.sendFeedback(header(type));
        FORMATTER.format(drops.get(index), index + 1, index - currentIndex).forEach(source::sendFeedback);
        source.sendFeedback(FORMATTER.separator());

        return Command.SINGLE_SUCCESS;
    }

    private static Component header(VaultType type) {
        String name = type.displayName();
        return Component.literal(Character.toUpperCase(name.charAt(0)) + name.substring(1) + " vault forecast")
                .withStyle(ChatFormatting.GRAY);
    }

    private static OptionalInt syncedIndex(FabricClientCommandSource source, VaultType type) {
        if (!session().isLoaded()) {
            source.sendFeedback(Component.literal("No vault sequence is currently loaded").withStyle(ChatFormatting.GRAY));
            return OptionalInt.empty();
        }

        LootFinder finder = session().finder(type).orElse(null);
        if (finder == null) {
            source.sendFeedback(Component.literal("No %s vault sequence is currently loaded".formatted(type.displayName()))
                    .withStyle(ChatFormatting.GRAY));
            return OptionalInt.empty();
        }

        Set<Integer> candidates = finder.getCandidates();
        if (candidates.isEmpty()) {
            source.sendFeedback(Component.literal("The %s vault sequence is not synchronized".formatted(type.displayName()))
                    .withStyle(ChatFormatting.GRAY));
            return OptionalInt.empty();
        }

        if (candidates.size() > 1) {
            source.sendFeedback(Component.literal("Cannot predict exact drops while multiple candidates remain: ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(String.valueOf(candidates.size())).withStyle(ChatFormatting.WHITE)));
            return OptionalInt.empty();
        }

        return OptionalInt.of(candidates.iterator().next());
    }

    private static int count(CommandContext<FabricClientCommandSource> context) {
        FabricClientCommandSource source = context.getSource();

        if (!session().isLoaded()) {
            source.sendFeedback(Component.literal("No vault sequence is currently loaded").withStyle(ChatFormatting.GRAY));
            return 0;
        }

        for (VaultType type : VaultType.values()) {
            MutableComponent line = Component.literal("Loaded %s drops: ".formatted(type.displayName()))
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(String.valueOf(session().drops(type).size())).withStyle(ChatFormatting.WHITE));

            int candidates = session().finder(type).map(finder -> finder.getCandidates().size()).orElse(0);
            line.append(Component.literal("  candidates: ").withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(String.valueOf(candidates)).withStyle(ChatFormatting.WHITE));

            source.sendFeedback(line);
        }

        return Command.SINGLE_SUCCESS;
    }

    private static int resetAll(CommandContext<FabricClientCommandSource> context) {
        for (VaultType type : VaultType.values()) {
            session().finder(type).ifPresent(finder -> finder.setCandidates(Set.of()));
        }

        VaultSessionManager.getInstance().save();
        context.getSource().sendFeedback(
                Component.literal("Cleared synchronization for both vault types").withStyle(ChatFormatting.GRAY));
        return Command.SINGLE_SUCCESS;
    }

    private static int resetType(CommandContext<FabricClientCommandSource> context, VaultType type) {
        session().finder(type).ifPresent(finder -> finder.setCandidates(Set.of()));

        VaultSessionManager.getInstance().save();
        context.getSource().sendFeedback(
                Component.literal("Cleared %s vault synchronization".formatted(type.displayName()))
                        .withStyle(ChatFormatting.GRAY));
        return Command.SINGLE_SUCCESS;
    }

    private static int watch(CommandContext<FabricClientCommandSource> context) {
        FabricClientCommandSource source = context.getSource();
        Minecraft client = source.getClient();

        if (client.level == null) {
            source.sendFeedback(Component.literal("No world is currently loaded").withStyle(ChatFormatting.GRAY));
            return 0;
        }

        HitResult target = client.hitResult;
        if (!(target instanceof BlockHitResult blockTarget)) {
            source.sendFeedback(Component.literal("You are not looking at a block").withStyle(ChatFormatting.GRAY));
            return 0;
        }

        BlockPos pos = blockTarget.getBlockPos();
        source.sendFeedback(VaultDropObserver.getInstance().addWatching(client.level, pos));

        return Command.SINGLE_SUCCESS;
    }

    private static int seed(CommandContext<FabricClientCommandSource> context) {
        FabricClientCommandSource source = context.getSource();

        VaultGenerationRequest request;
        try {
            request = VaultForecastCommandTree.readRequest(context);
        } catch (IllegalArgumentException exception) {
            source.sendFeedback(Component.literal(exception.getMessage()).withStyle(ChatFormatting.GRAY));
            return 0;
        }

        return start(source, request, Map.of());
    }

    private static int load(CommandContext<FabricClientCommandSource> context) {
        FabricClientCommandSource source = context.getSource();

        VaultGenerationRequest current = session().request().orElse(null);
        if (current == null) {
            source.sendFeedback(Component.literal(
                            "No seed is loaded for this session - run /vaultp seed <seed> <count> <method> first")
                    .withStyle(ChatFormatting.GRAY));
            return 0;
        }

        VaultGenerationRequest request;
        try {
            request = VaultForecastCommandTree.readRequest(context, current.seed());
        } catch (IllegalArgumentException exception) {
            source.sendFeedback(Component.literal(exception.getMessage()).withStyle(ChatFormatting.GRAY));
            return 0;
        }

        Map<VaultType, Set<Integer>> carried = new EnumMap<>(VaultType.class);
        for (VaultType type : VaultType.values()) {
            session().finder(type).ifPresent(finder -> carried.put(type, finder.getCandidates()));
        }

        return start(source, request, carried);
    }

    private static int start(
            FabricClientCommandSource source,
            VaultGenerationRequest request,
            Map<VaultType, Set<Integer>> carriedCandidates
    ) {
        Minecraft client = source.getClient();
        GeneratorContext generatorContext = new GeneratorContext(
                source.getLevel().registryAccess(),
                VaultSessionManager.directory());
        VaultSequenceGenerator generator = request.method().createGenerator(generatorContext);

        return VaultSessionManager.getInstance().service(client)
                .start(request, generator, new ChatSink(client, Map.copyOf(carriedCandidates)))
                ? Command.SINGLE_SUCCESS
                : 0;
    }

    private record ChatSink(Minecraft client, Map<VaultType, Set<Integer>> carriedCandidates)
            implements VaultGenerationService.Sink {
        @Override
        public void message(VaultGenerationService.MessageKind kind, String text) {
            ChatFormatting colour = switch (kind) {
                case INFO -> ChatFormatting.GRAY;
                case PROGRESS -> ChatFormatting.DARK_GRAY;
                case SUCCESS -> ChatFormatting.WHITE;
                case ERROR -> ChatFormatting.RED;
            };
            send(Component.literal(text).withStyle(colour));
        }

        @Override
        public void completed(VaultGenerationResult result) {
            session().load(result);
            restoreCandidates(result.countPerType());
            VaultSessionManager.getInstance().save();

            send(Component.literal("Loaded ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(String.valueOf(result.countPerType())).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" normal drops and ").withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(String.valueOf(result.countPerType())).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" ominous drops.").withStyle(ChatFormatting.GRAY)));
            send(Component.literal("Seed: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(String.valueOf(result.seed())).withStyle(ChatFormatting.WHITE)));
            send(Component.literal("Method: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(result.method().displayName()).withStyle(ChatFormatting.WHITE)));
        }

        private void restoreCandidates(int sequenceSize) {
            if (carriedCandidates.isEmpty()) {
                return;
            }

            int kept = 0;
            for (VaultType type : VaultType.values()) {
                Set<Integer> stillValid = carriedCandidates.getOrDefault(type, Set.of()).stream()
                        .filter(index -> index < sequenceSize)
                        .collect(Collectors.toSet());

                session().finder(type).ifPresent(finder -> finder.setCandidates(stillValid));
                kept += stillValid.size();
            }

            send(kept == 0
                    ? Component.literal("The new sequences no longer cover where you were - sync was lost.")
                    .withStyle(ChatFormatting.GRAY)
                    : Component.literal("Kept %d candidate%s from the previous sequences."
                    .formatted(kept, kept == 1 ? "" : "s")).withStyle(ChatFormatting.GRAY));
        }

        private void send(Component text) {
            if (client.player != null) {
                client.player.displayClientMessage(text, false);
            }
        }
    }

    private VaultForecastCommand() {
    }
}
