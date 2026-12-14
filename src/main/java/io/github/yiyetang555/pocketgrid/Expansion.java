package io.github.yiyetang555.pocketgrid;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;

/** The level comes from the actual equipped stack. It is never requested by the client. */
public enum Expansion {
    NONE(0, 0), BASIC(1, 0), INTERMEDIATE(2, 9), ADVANCED(3, 18), ULTIMATE(4, 27);

    public final int code, slots;
    Expansion(int code, int slots) {
        this.code = code;
        this.slots = slots;
    }

    public static Expansion decode(int code) {
        return switch (code) {
            case 1 -> BASIC;
            case 2 -> INTERMEDIATE;
            case 3 -> ADVANCED;
            case 4 -> ULTIMATE;
            default -> NONE;
        };
    }

    public int rows() { return this == NONE ? 0 : 3 + slots / 9; }
    public int anchors() { return Math.max(0, rows() - 2) * 7; }

    public boolean allows(Station station) {
        return switch (station) {
            case MODULE, FURNACE -> this != NONE;
            case BREWER, GRINDSTONE, SMOKER, BLAST -> code >= INTERMEDIATE.code;
            case SMITH, ANVIL, CHIPPED, DAMAGED, ENCHANTER -> code >= ADVANCED.code;
            default -> false;
        };
    }

    public static Expansion of(ItemStack stack) {
        if (stack.isEmpty()) return NONE;
        if (stack.is(PocketGrid.BASIC.get())) return BASIC;
        if (stack.is(PocketGrid.INTERMEDIATE.get())) return INTERMEDIATE;
        if (stack.is(PocketGrid.ADVANCED.get())) return ADVANCED;
        if (stack.is(PocketGrid.ULTIMATE.get())) return ULTIMATE;
        return NONE;
    }

    public static Expansion equipped(Player player) {
        return CuriosApi.getCuriosInventory(player).map(handler ->
            handler.getStacksHandler(PocketGrid.SLOT).map(slots -> {
                var items = slots.getStacks();
                Expansion result = NONE;
                for (int i = 0; i < items.getSlots(); i++) {
                    var current = of(items.getStackInSlot(i));
                    if (current.code > result.code && handler.isSlotActive(PocketGrid.SLOT, i))
                        result = current;
                }
                return result;
            }).orElse(NONE)).orElse(NONE);
    }
}
