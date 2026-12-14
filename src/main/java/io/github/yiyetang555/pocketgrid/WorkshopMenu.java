package io.github.yiyetang555.pocketgrid;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** Both screens use the owner's live workshop and the current menu's sync ID. */
public interface WorkshopMenu {
    WorkPanel workPanel();

    // Check both permissions even on the merge pass. A foreign stack in a
    // reserved cell may be extracted for recovery but must never grow.
    static boolean transfer(AbstractContainerMenu menu, ItemStack stack, int from, int end, boolean reverse) {
        int before = stack.getCount();
        for (int pass = 0; pass < 2; pass++) {
            for (int n = 0; n < end - from && !stack.isEmpty(); n++) {
                var slot = menu.getSlot(reverse ? end - 1 - n : from + n);
                if (!slot.isActive() || !slot.mayPlace(stack)) continue;
                var target = slot.getItem();
                if (pass == 0) {
                    if (target.isEmpty() || !ItemStack.isSameItemSameComponents(stack,target)) continue;
                    int amount = Math.min(stack.getCount(), slot.getMaxStackSize(target)-target.getCount());
                    if (amount <= 0) continue;
                    stack.shrink(amount);
                    target.grow(amount);
                    slot.setChanged();
                } else if (target.isEmpty()) {
                    slot.setByPlayer(stack.split(Math.min(stack.getCount(),slot.getMaxStackSize(stack))));
                    slot.setChanged();
                }
            }
        }
        return stack.getCount() != before;
    }
}
