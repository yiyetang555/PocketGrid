package io.github.yiyetang555.pocketgrid.mixin;

import io.github.yiyetang555.pocketgrid.Workshop;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.recipebook.ServerPlaceRecipe;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ServerPlaceRecipe.class)
abstract class RecipeBookMixin {
    @Shadow protected Inventory inventory;

    @Inject(method = "getAmountOfFreeSlotsInInventory", at = @At("RETURN"), cancellable = true)
    private void pocketgrid$count(CallbackInfoReturnable<Integer> result) {
        int slots = 0;
        for (int i = 0; i < inventory.items.size(); i++) {
            if (inventory.items.get(i).isEmpty() && !Workshop.reserved(inventory, i)) slots++;
        }
        if (slots < result.getReturnValueI()) result.setReturnValue(slots);
    }
}
