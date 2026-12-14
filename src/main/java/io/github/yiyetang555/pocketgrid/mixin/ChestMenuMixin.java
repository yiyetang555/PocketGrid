package io.github.yiyetang555.pocketgrid.mixin;

import io.github.yiyetang555.pocketgrid.ExpandedChestMenu;
import io.github.yiyetang555.pocketgrid.Expansion;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChestMenu.class)
abstract class ChestMenuMixin {
    @Inject(method = "threeRows(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/Container;)Lnet/minecraft/world/inventory/ChestMenu;",
            at = @At("HEAD"), cancellable = true)
    private static void pocketgrid$single(int id, Inventory inv, Container chest, CallbackInfoReturnable<ChestMenu> result) {
        if (chest instanceof ChestBlockEntity || chest instanceof PlayerEnderChestContainer || chest instanceof BarrelBlockEntity)
            pocketgrid$open(id,inv,chest,3,result);
    }

    @Inject(method = "sixRows(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/Container;)Lnet/minecraft/world/inventory/ChestMenu;",
            at = @At("HEAD"), cancellable = true)
    private static void pocketgrid$double(int id, Inventory inv, Container chest, CallbackInfoReturnable<ChestMenu> result) {
        if (chest instanceof CompoundContainer) pocketgrid$open(id,inv,chest,6,result);
    }

    @Unique
    private static void pocketgrid$open(int id, Inventory inv, Container chest, int rows, CallbackInfoReturnable<ChestMenu> result) {
        if (!(inv.player instanceof ServerPlayer p) || p.isSpectator() || p.isCreative() || chest.getContainerSize()!=rows*9) return;
        Expansion tier = Expansion.equipped(p);
        if (tier != Expansion.NONE) result.setReturnValue(new ExpandedChestMenu(id,inv,chest,rows,tier));
    }
}
