package dev.yae.vaultforecast.observation;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class ClientMetadataHookTest {
    @Test
    void clientPacketListenerCanBeTransformedWithTheMetadataHook() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Loading without initialization exercises Fabric's mixin transformer,
        // but does not start a game client, window, network connection or world.
        assertDoesNotThrow(() -> Class.forName(
                "net.minecraft.client.multiplayer.ClientPacketListener", false,
                Thread.currentThread().getContextClassLoader()));
    }
}
