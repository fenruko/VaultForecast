package dev.yae.vaultforecast.observation;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Items;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VaultEjectionCorrelatorTest {
    private static final BlockPos VAULT = new BlockPos(-5771, -22, 3017);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // Correlation treats stacks as opaque payloads. EMPTY avoids booting the
    // datapack component loader merely to exercise packet ordering and matching.
    @Test
    void matchesAnEntityAfterItsEjectionEvent() {
        var correlator = new VaultEjectionCorrelator();
        var stack = new ItemStack(Holder.direct(Items.DIAMOND), 2);
        assertTrue(correlator.onEjection(Level.OVERWORLD, VAULT, 10).isEmpty());
        var match = correlator.onItemEntity(Level.OVERWORLD, 1,
                VaultEjectionCorrelator.spawnPosition(VAULT), stack, 11).orElseThrow();
        assertEquals(VAULT, match.vault());
        assertSame(stack, match.stack());
        assertEquals(2, match.stack().getCount());
        assertFalse(correlator.hasPendingEvents(VAULT));
        assertTrue(correlator.expire(100).isEmpty());
    }

    @Test
    void handlesAnEntityArrivingBeforeTheAnimationPacket() {
        var correlator = new VaultEjectionCorrelator();
        assertTrue(correlator.onItemEntity(Level.OVERWORLD, 1,
                VaultEjectionCorrelator.spawnPosition(VAULT), ItemStack.EMPTY, 10).isEmpty());
        assertEquals(VAULT, correlator.onEjection(Level.OVERWORLD, VAULT, 11).orElseThrow().vault());
        assertTrue(correlator.expire(100).isEmpty());
    }

    @Test
    void neverCountsTheSameEntityTwice() {
        var correlator = new VaultEjectionCorrelator();
        correlator.onEjection(Level.OVERWORLD, VAULT, 10);
        assertTrue(correlator.onItemEntity(Level.OVERWORLD, 1,
                VaultEjectionCorrelator.spawnPosition(VAULT), ItemStack.EMPTY, 11).isPresent());
        correlator.onEjection(Level.OVERWORLD, VAULT, 12);
        assertTrue(correlator.onItemEntity(Level.OVERWORLD, 1,
                VaultEjectionCorrelator.spawnPosition(VAULT), ItemStack.EMPTY, 13).isEmpty());
        assertEquals(List.of(VAULT), correlator.expire(100));
    }

    @Test
    void genuinelyMissingItemsStillExpireAsIncomplete() {
        var correlator = new VaultEjectionCorrelator();
        correlator.onEjection(Level.OVERWORLD, VAULT, 10);
        assertTrue(correlator.expire(10 + VaultEjectionCorrelator.EXPIRY_TICKS).isEmpty());
        assertEquals(List.of(VAULT), correlator.expire(11 + VaultEjectionCorrelator.EXPIRY_TICKS));
        assertFalse(correlator.hasPendingEvents(VAULT));
    }

    @Test
    void doesNotMatchAnItemInAnotherDimensionOrFarFromTheVault() {
        var correlator = new VaultEjectionCorrelator();
        correlator.onEjection(Level.OVERWORLD, VAULT, 10);
        assertTrue(correlator.onItemEntity(Level.NETHER, 1,
                VaultEjectionCorrelator.spawnPosition(VAULT), ItemStack.EMPTY, 11).isEmpty());
        assertTrue(correlator.onItemEntity(Level.OVERWORLD, 2,
                VaultEjectionCorrelator.spawnPosition(VAULT).add(10, 0, 0), ItemStack.EMPTY, 11).isEmpty());
        assertEquals(List.of(VAULT), correlator.expire(100));
    }
}
