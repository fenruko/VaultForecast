package dev.yae.vaultforecast.mixin.client;

import dev.yae.vaultforecast.observation.VaultDropObserver;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleSetEntityData", at = @At("TAIL"))
    private void vaultforecast$captureItemMetadata(ClientboundSetEntityDataPacket packet, CallbackInfo info) {
        ClientLevel level = ((ClientPacketListener) (Object) this).getLevel();
        if (level != null && level.getEntity(packet.id()) instanceof ItemEntity item) {
            // A following pickup/removal packet can run before END_CLIENT_TICK.
            VaultDropObserver.getInstance().onItemEntityData(level, item);
        }
    }
}
