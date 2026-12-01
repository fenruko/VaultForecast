package dev.yae.vaultforecast.observation;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class VaultItemTrackerTest {
    private static final BlockPos VAULT = new BlockPos(10, 20, 30);
    private static final Vec3 POSITION = VaultEjectionCorrelator.spawnPosition(VAULT);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ItemStack stack(int count) {
        // Direct holders have no datapack-bound prototype; tests only need item/count.
        return new ItemStack(Holder.direct(Items.DIAMOND), count);
    }

    @Test
    void capturesAlreadyAvailableDataAtSpawnWithoutWaitingForTheNextTick() {
        var tracker = new VaultItemTracker();
        var source = stack(3);
        var captured = tracker.onSpawn(new VaultItemTracker.Spawn(Level.OVERWORLD, 1,
                POSITION, 10, () -> source)).orElseThrow();
        source.setCount(0); // Pickup before END_CLIENT_TICK.
        assertEquals(3, captured.stack().getCount());
        assertEquals(10, captured.spawnTick());
        assertFalse(tracker.hasPendingNear(Level.OVERWORLD, VAULT));
        assertTrue(tracker.onItemData(Level.OVERWORLD, 1).isEmpty());
    }

    @Test
    void capturesMetadataImmediatelyEvenIfPickupRunsInTheSameClientTick() {
        var tracker = new VaultItemTracker();
        var source = new AtomicReference<>(ItemStack.EMPTY);
        assertTrue(tracker.onSpawn(new VaultItemTracker.Spawn(Level.OVERWORLD, 1,
                POSITION, 10, source::get)).isEmpty());
        source.set(stack(4));
        var captured = tracker.onItemData(Level.OVERWORLD, 1).orElseThrow();
        source.get().setCount(0);
        tracker.tick(11, ignored -> fail("Captured twice"), ignored -> fail("Already captured"));
        assertEquals(4, captured.stack().getCount());
        assertEquals(10, captured.spawnTick());
    }

    @Test
    void delayedMetadataMatchesUsingTheOriginalSpawnTime() {
        var tracker = new VaultItemTracker();
        var correlator = new VaultEjectionCorrelator();
        var source = new AtomicReference<>(ItemStack.EMPTY);
        correlator.onEjection(Level.OVERWORLD, VAULT, 10);
        tracker.onSpawn(new VaultItemTracker.Spawn(Level.OVERWORLD, 1, POSITION, 11, source::get));
        tracker.tick(25, ignored -> fail("Still empty"), ignored -> fail("Must survive the old 10-tick cutoff"));
        assertTrue(tracker.hasPendingNear(Level.OVERWORLD, VAULT));
        source.set(stack(2));
        var captures = new ArrayList<VaultItemTracker.Captured>();
        tracker.tick(45, captures::add, ignored -> fail("Metadata arrived within budget"));
        var captured = captures.getFirst();
        assertTrue(correlator.onItemEntity(captured.world(), captured.entityId(), captured.position(),
                captured.stack(), captured.spawnTick()).isPresent());
        assertTrue(correlator.expire(100).isEmpty());
    }

    @Test
    void eventSurvivesUntilMetadataAtTheEdgeOfBothTimingWindows() {
        var tracker = new VaultItemTracker();
        var correlator = new VaultEjectionCorrelator();
        var source = new AtomicReference<>(ItemStack.EMPTY);
        correlator.onEjection(Level.OVERWORLD, VAULT, 0);
        long spawnTick = VaultEjectionCorrelator.MATCH_WINDOW_TICKS;
        tracker.onSpawn(new VaultItemTracker.Spawn(Level.OVERWORLD, 1, POSITION, spawnTick, source::get));
        assertTrue(correlator.expire(VaultEjectionCorrelator.EXPIRY_TICKS).isEmpty());
        source.set(stack(1));
        var captures = new ArrayList<VaultItemTracker.Captured>();
        tracker.tick(spawnTick + VaultItemTracker.STACK_RESOLVE_TIMEOUT_TICKS, captures::add,
                ignored -> fail("Within metadata budget"));
        var captured = captures.getFirst();
        assertTrue(correlator.onItemEntity(captured.world(), captured.entityId(), captured.position(),
                captured.stack(), captured.spawnTick()).isPresent());
    }

    @Test
    void neverInventsAnItemWhenMetadataDoesNotArrive() {
        var tracker = new VaultItemTracker();
        var correlator = new VaultEjectionCorrelator();
        correlator.onEjection(Level.OVERWORLD, VAULT, 10);
        tracker.onSpawn(new VaultItemTracker.Spawn(Level.OVERWORLD, 1, POSITION, 11, () -> ItemStack.EMPTY));
        var expired = new ArrayList<VaultItemTracker.Spawn>();
        tracker.tick(100, ignored -> fail("Missing data must not become loot"), expired::add);
        assertEquals(1, expired.size());
        assertEquals(List.of(VAULT), correlator.expire(100));
        assertFalse(tracker.hasPendingNear(Level.OVERWORLD, VAULT));
    }

    @Test
    void doesNotResolveAnotherDimensionsEntityWithTheSameId() {
        var tracker = new VaultItemTracker();
        var source = new AtomicReference<>(ItemStack.EMPTY);
        tracker.onSpawn(new VaultItemTracker.Spawn(Level.OVERWORLD, 1, POSITION, 10, source::get));
        source.set(stack(1));
        assertTrue(tracker.onItemData(Level.NETHER, 1).isEmpty());
        assertTrue(tracker.onItemData(Level.OVERWORLD, 1).isPresent());
    }

    @Test
    void clearingDropsPendingEntityReferences() {
        var tracker = new VaultItemTracker();
        var source = new AtomicReference<>(ItemStack.EMPTY);
        tracker.onSpawn(new VaultItemTracker.Spawn(Level.OVERWORLD, 1, POSITION, 10, source::get));
        tracker.clear();
        source.set(stack(1));
        assertTrue(tracker.onItemData(Level.OVERWORLD, 1).isEmpty());
        tracker.tick(100, ignored -> fail("Cleared"), ignored -> fail("Cleared"));
    }
}
