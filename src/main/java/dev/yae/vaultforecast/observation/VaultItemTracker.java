package dev.yae.vaultforecast.observation;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Captures the first non-empty item data, before pickup/merging can mutate it. */
final class VaultItemTracker {
    static final long STACK_RESOLVE_TIMEOUT_TICKS = 40;

    private record EntityKey(ResourceKey<Level> world, int id) {
    }

    record Spawn(ResourceKey<Level> world, int entityId, Vec3 position, long tick,
                 Supplier<ItemStack> readStack) {
    }

    record Captured(ResourceKey<Level> world, int entityId, Vec3 position, long spawnTick, ItemStack stack) {
    }

    private final Map<EntityKey, Spawn> pending = new HashMap<>();

    Optional<Captured> onSpawn(Spawn spawn) {
        EntityKey key = new EntityKey(spawn.world(), spawn.entityId());
        pending.put(key, spawn);
        return onItemData(spawn.world(), spawn.entityId());
    }

    Optional<Captured> onItemData(ResourceKey<Level> world, int entityId) {
        EntityKey key = new EntityKey(world, entityId);
        Spawn spawn = pending.get(key);
        if (spawn == null) {
            return Optional.empty();
        }
        Optional<Captured> captured = capture(spawn);
        if (captured.isPresent()) {
            pending.remove(key);
        }
        return captured;
    }

    void tick(long tick, Consumer<Captured> output, Consumer<Spawn> expired) {
        Iterator<Spawn> spawns = pending.values().iterator();
        while (spawns.hasNext()) {
            Spawn spawn = spawns.next();
            Optional<Captured> captured = capture(spawn);
            if (captured.isPresent()) {
                spawns.remove();
                output.accept(captured.get());
            } else if (tick - spawn.tick() > STACK_RESOLVE_TIMEOUT_TICKS) {
                spawns.remove();
                expired.accept(spawn);
            }
        }
    }

    boolean hasPendingNear(ResourceKey<Level> world, BlockPos vault) {
        return pending.values().stream().anyMatch(spawn -> spawn.world().equals(world)
                && VaultEjectionCorrelator.spawnPosition(vault).distanceToSqr(spawn.position()) <= 4.0);
    }

    void clear() {
        pending.clear();
    }

    private static Optional<Captured> capture(Spawn spawn) {
        ItemStack stack = spawn.readStack().get();
        return stack.isEmpty() ? Optional.empty() : Optional.of(new Captured(
                spawn.world(), spawn.entityId(), spawn.position(), spawn.tick(), stack.copy()));
    }
}
