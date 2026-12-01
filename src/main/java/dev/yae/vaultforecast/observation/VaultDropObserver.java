package dev.yae.vaultforecast.observation;

import dev.yae.vaultforecast.config.VaultForecastConfig;
import dev.yae.vaultforecast.loot.VaultType;
import dev.yae.vaultforecast.loot.model.LootDrop;
import dev.yae.vaultforecast.prediction.LootFinder;
import dev.yae.vaultforecast.session.VaultSessionManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.entity.vault.VaultState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LevelEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class VaultDropObserver {
    private static final Logger LOGGER = LoggerFactory.getLogger("vaultforecast");

    private static final VaultDropObserver INSTANCE = new VaultDropObserver();

    private static final long FINALIZE_GRACE_TICKS = 10;

    private static final double SPAWN_INTEREST_RADIUS = 2.0;

    private final Map<BlockPos, Watch> watching = new HashMap<>();
    private final VaultEjectionCorrelator correlator = new VaultEjectionCorrelator();
    private final VaultItemTracker itemTracker = new VaultItemTracker();

    private long tick;

    public static VaultDropObserver getInstance() {
        return INSTANCE;
    }

    public static Optional<VaultType> getVaultType(BlockState state) {
        if (!state.is(Blocks.VAULT)) {
            return Optional.empty();
        }

        return Optional.of(state.getValue(VaultBlock.OMINOUS) ? VaultType.OMINOUS : VaultType.NORMAL);
    }

    public void onBlockInteract(Level world, BlockPos pos, ItemStack heldStack) {
        VaultType type = getVaultType(world.getBlockState(pos)).orElse(null);
        if (type == null || !isKeyFor(type, heldStack)) {
            return;
        }

        watching.computeIfAbsent(pos.immutable(), ignored -> new Watch(world.dimension(), type));
        LOGGER.debug("Watching the {} vault at {}", type.id(), pos);
    }

    private static boolean isKeyFor(VaultType type, ItemStack heldStack) {
        return switch (type) {
            case NORMAL -> heldStack.is(Items.TRIAL_KEY);
            case OMINOUS -> heldStack.is(Items.OMINOUS_TRIAL_KEY);
        };
    }

    public Component addWatching(Level world, BlockPos pos) {
        BlockPos immutablePos = pos.immutable();
        VaultType type = getVaultType(world.getBlockState(immutablePos)).orElse(null);

        Component positionComponent = Component.literal("[" + immutablePos.toShortString() + "]").withStyle(ChatFormatting.WHITE);

        if (type == null) {
            return Component.literal("No trial vault found at ").withStyle(ChatFormatting.GRAY).append(positionComponent);
        }

        Watch previousWatch = watching.putIfAbsent(immutablePos, new Watch(world.dimension(), type));

        String verb = previousWatch != null ? "Already watching " : "Now watching ";
        return Component.literal(verb + type.displayName() + " vault at ")
                .withStyle(ChatFormatting.GRAY)
                .append(positionComponent);
    }

    public void onVaultTick(Level world, BlockPos pos, BlockState state) {
        Watch watch = watching.get(pos);
        if (watch == null || !watch.world().equals(world.dimension()) || getVaultType(state).filter(watch.type()::equals).isEmpty()) {
            return;
        }

        VaultState vaultState = state.getValue(VaultBlock.STATE);
        boolean ejecting = vaultState == VaultState.UNLOCKING || vaultState == VaultState.EJECTING;

        if (ejecting) {
            watch.markOpening();
        } else if (watch.isOpening()) {
            watch.markFinished(tick);
        }
    }

    public void onWorldEvent(Level world, int eventId, BlockPos pos) {
        if (eventId != LevelEvent.ANIMATION_VAULT_EJECT_ITEM || !watching.containsKey(pos)) {
            return;
        }

        Watch watch = watching.get(pos);
        if (!watch.world().equals(world.dimension())) {
            return;
        }
        watch.ejections++;
        correlator.onEjection(world.dimension(), pos, tick).ifPresent(this::record);
    }

    public void onItemEntitySpawned(Level world, ItemEntity entity) {
        Vec3 spawnPosition = entity.position();
        if (!isNearWatchedVault(world.dimension(), spawnPosition)) {
            return;
        }

        itemTracker.onSpawn(new VaultItemTracker.Spawn(world.dimension(), entity.getId(),
                spawnPosition, tick, entity::getItem)).ifPresent(this::onCapturedItem);
    }

    /** Called immediately after the network handler applies entity metadata. */
    public void onItemEntityData(Level world, ItemEntity entity) {
        itemTracker.onItemData(world.dimension(), entity.getId()).ifPresent(this::onCapturedItem);
    }

    private void onCapturedItem(VaultItemTracker.Captured captured) {
        // Match against the arrival of the entity, not the later arrival of its metadata.
        correlator.onItemEntity(captured.world(), captured.entityId(), captured.position(),
                captured.stack(), captured.spawnTick()).ifPresent(this::record);
    }

    private boolean isNearWatchedVault(ResourceKey<Level> world, Vec3 position) {
        return watching.entrySet().stream().filter(entry -> entry.getValue().world().equals(world))
                .anyMatch(entry ->
                VaultEjectionCorrelator.spawnPosition(entry.getKey()).distanceToSqr(position)
                        <= SPAWN_INTEREST_RADIUS * SPAWN_INTEREST_RADIUS);
    }

    public void onClientTick() {
        tick++;

        itemTracker.tick(tick, this::onCapturedItem, spawn -> LOGGER.warn(
                "No item data arrived for entity {} near a watched vault within {} ticks",
                spawn.entityId(), VaultItemTracker.STACK_RESOLVE_TIMEOUT_TICKS));

        for (BlockPos abandoned : correlator.expire(tick)) {
            Watch watch = watching.get(abandoned);
            if (watch != null) {
                watch.markIncomplete();
                LOGGER.warn("A vault ejection at {} produced no item entity within {} ticks (tick {}); "
                                + "the observation is incomplete",
                        abandoned, VaultEjectionCorrelator.EXPIRY_TICKS, tick);
            }
        }

        finalizeFinishedOpenings();
    }

    private void record(VaultEjectionCorrelator.Match match) {
        Watch watch = watching.get(match.vault());
        if (watch == null) {
            return;
        }

        watch.add(match.stack());
    }

    private void finalizeFinishedOpenings() {
        Iterator<Map.Entry<BlockPos, Watch>> entries = watching.entrySet().iterator();
        List<Runnable> completions = new ArrayList<>();

        while (entries.hasNext()) {
            Map.Entry<BlockPos, Watch> entry = entries.next();
            BlockPos pos = entry.getKey();
            Watch watch = entry.getValue();

            if (!watch.isFinished() || tick - watch.finishedAt() < FINALIZE_GRACE_TICKS) {
                continue;
            }

            if (correlator.hasPendingEvents(pos) || itemTracker.hasPendingNear(watch.world(), pos)) {
                continue;
            }

            entries.remove();
            correlator.forget(pos);
            completions.add(() -> complete(pos, watch));
        }

        completions.forEach(Runnable::run);
    }

    private void complete(BlockPos pos, Watch watch) {
        if (watch.isIncomplete() || watch.collected().isEmpty()) {
            LOGGER.warn("Discarding the {} vault observation at {}: {} stack(s) collected for {} ejection event(s), marked incomplete={}",
                    watch.type().id(), pos, watch.collected().size(), watch.ejections, watch.isIncomplete());
            message(Component.literal("Missed part of the vault drop at " + pos.toShortString()
                    + " - observation discarded. Stand a few blocks back to avoid immediate pickup, then watch a new vault.").withStyle(ChatFormatting.GRAY));
            return;
        }

        LootDrop drop = LootDrop.canonical(watch.collected());
        LOGGER.info("Observed a {} vault drop at {}: {}", watch.type().id(), pos, drop);

        LootFinder finder = VaultSessionManager.getInstance().session().finder(watch.type()).orElse(null);
        if (finder == null) {
            LOGGER.warn("No {} sequence is loaded; the observation was dropped", watch.type().id());
            return;
        }

        Set<Integer> candidates = finder.observe(drop, VaultForecastConfig.getInstance().getMaxGap());
        report(watch.type(), candidates);
    }

    private void report(VaultType type, Set<Integer> candidates) {
        int candidateCount = candidates.size();
        Component prefix = Component.literal(type.displayName() + " vault: ").withStyle(ChatFormatting.GRAY);
        Component message;

        if (candidateCount == 0) {
            message = prefix.copy().append(
                    Component.literal("could not synchronize the sequence").withStyle(ChatFormatting.GRAY));
        } else if (candidateCount == 1) {
            int currentIndex = candidates.iterator().next();
            message = prefix.copy()
                    .append(Component.literal("synchronized at drop ").withStyle(ChatFormatting.GRAY))
                    .append(Component.literal("#" + (currentIndex + 1)).withStyle(ChatFormatting.WHITE));
        } else {
            message = prefix.copy()
                    .append(Component.literal("multiple candidates remain: ").withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(String.valueOf(candidateCount)).withStyle(ChatFormatting.WHITE));
        }

        message(message);
    }

    private static void message(Component text) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.gui.hud.getChat().addClientSystemMessage(text);
        }
    }

    public int forget() {
        int watched = watching.size();

        watching.clear();
        correlator.clear();
        itemTracker.clear();

        return watched;
    }

    private static final class Watch {
        private final ResourceKey<Level> world;
        private final VaultType type;
        private int ejections;
        private final List<ItemStack> stacks = new ArrayList<>();

        private boolean opening;
        private boolean finished;
        private boolean incomplete;
        private long finishedAt;

        Watch(ResourceKey<Level> world, VaultType type) {
            this.world = world;
            this.type = type;
        }

        ResourceKey<Level> world() {
            return world;
        }

        VaultType type() {
            return type;
        }

        void add(ItemStack stack) {
            stacks.add(stack);
        }

        void markOpening() {
            opening = true;
        }

        void markFinished(long tick) {
            opening = false;
            finished = true;
            finishedAt = tick;
        }

        void markIncomplete() {
            incomplete = true;
        }

        boolean isOpening() {
            return opening;
        }

        boolean isFinished() {
            return finished;
        }

        boolean isIncomplete() {
            return incomplete;
        }

        long finishedAt() {
            return finishedAt;
        }

        List<ItemStack> collected() {
            return List.copyOf(stacks);
        }
    }

    private VaultDropObserver() {
    }
}
