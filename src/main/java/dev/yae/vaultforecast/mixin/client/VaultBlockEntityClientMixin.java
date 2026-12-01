package dev.yae.vaultforecast.mixin.client;

import dev.yae.vaultforecast.observation.VaultDropObserver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.vault.VaultBlockEntity;
import net.minecraft.world.level.block.entity.vault.VaultClientData;
import net.minecraft.world.level.block.entity.vault.VaultSharedData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VaultBlockEntity.Client.class)
public class VaultBlockEntityClientMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private static void vaultforecast$observeVault(
            Level world,
            BlockPos pos,
            BlockState state,
            VaultClientData clientData,
            VaultSharedData sharedData,
            CallbackInfo info
    ) {
        VaultDropObserver.getInstance().onVaultTick(world, pos, state);
    }
}
