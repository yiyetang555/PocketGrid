package io.github.yiyetang555.pocketgrid.mixin;

import io.github.yiyetang555.pocketgrid.Workshop;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.Container;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Inventory.class)
abstract class InventoryMixin implements Container {
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return !Workshop.reserved((Inventory)(Object)this, slot) && Container.super.canPlaceItem(slot, stack);
    }

    @Inject(method = "getFreeSlot", at = @At("RETURN"), cancellable = true)
    private void pocketgrid$free(CallbackInfoReturnable<Integer> result) {
        Inventory inv = (Inventory)(Object)this;
        if (!Workshop.reserved(inv, result.getReturnValueI())) return;
        for (int i = 0; i < inv.items.size(); i++) {
            if (inv.items.get(i).isEmpty() && !Workshop.reserved(inv, i)) {
                result.setReturnValue(i);
                return;
            }
        }
        result.setReturnValue(-1);
    }

    @Inject(method = "getSlotWithRemainingSpace", at = @At("RETURN"), cancellable = true)
    private void pocketgrid$merge(ItemStack stack, CallbackInfoReturnable<Integer> result) {
        Inventory inv = (Inventory)(Object)this;
        if (!Workshop.reserved(inv, result.getReturnValueI())) return;
        for (int i = 0; i < inv.items.size(); i++) {
            var existing = inv.items.get(i);
            if (existing.isStackable() && ItemStack.isSameItemSameComponents(existing, stack)
                    && existing.getCount() < inv.getMaxStackSize(existing) && !Workshop.reserved(inv, i)) {
                result.setReturnValue(i);
                return;
            }
        }
        result.setReturnValue(-1);
    }

    @Inject(method = "add(ILnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true)
    private void pocketgrid$insert(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> result) {
        if (Workshop.reserved((Inventory)(Object)this, slot)) result.setReturnValue(false);
    }

    @Inject(method = "add(ILnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"), cancellable = true)
    private void pocketgrid$overflow(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> result) {
        if (slot == -1 && !stack.isEmpty() && ((Inventory)(Object)this).player instanceof net.minecraft.server.level.ServerPlayer server
                && Workshop.acceptOverflow(server, stack)) result.setReturnValue(true);
    }

    @Inject(method = "pickSlot", at = @At("HEAD"), cancellable = true)
    private void pocketgrid$pick(int slot, CallbackInfo ci) {
        if (Workshop.reserved((Inventory)(Object)this, slot)) ci.cancel();
    }
}
