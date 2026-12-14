package io.github.yiyetang555.pocketgrid.mixin;

import io.github.yiyetang555.pocketgrid.PocketGrid;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Covers direct, same-level waypoint warps which may bypass EntityTeleportEvent. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class TeleportMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "teleport(DDDFFLjava/util/Set;)V", at = @At("HEAD"))
    private void pocketgrid$beforeWarp(CallbackInfo ci) {
        PocketGrid.closePortable(player);
    }
}
