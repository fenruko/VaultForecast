package dev.yae.vaultforecast.mixin.client;

import dev.yae.vaultforecast.observation.VaultDropObserver;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ClientWorldMixin {
    @Inject(method = "levelEvent", at = @At("HEAD"))
    private void vaultforecast$onWorldEvent(
            Entity source,
            int eventId,
            BlockPos pos,
            int data,
            CallbackInfo info
    ) {
        VaultDropObserver.getInstance().onWorldEvent((ClientLevel) (Object) this, eventId, pos);
    }
}
