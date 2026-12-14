package io.github.yiyetang555.pocketgrid.mixin;

import io.github.yiyetang555.pocketgrid.Workshop;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.inventory.Slot;

@Mixin(Slot.class)
abstract class SlotMixin {
    // A covered empty cell cannot be a candidate for generic swaps.
    // Allow extraction of foreign stacks so a bypassing writer cannot strand items.
    @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
    private void pocketgrid$pickup(net.minecraft.world.entity.player.Player player, CallbackInfoReturnable<Boolean> result) {
        Slot slot = (Slot)(Object)this;
        if (slot.container instanceof Inventory inv && Workshop.reserved(inv, slot.getContainerSlot()) && !slot.hasItem())
            result.setReturnValue(false);
    }

    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
    private void pocketgrid$place(ItemStack item, CallbackInfoReturnable<Boolean> result) {
        Slot slot = (Slot)(Object)this;
        if (slot.container instanceof Inventory inv && Workshop.reserved(inv, slot.getContainerSlot()))
            result.setReturnValue(false);
    }
}
