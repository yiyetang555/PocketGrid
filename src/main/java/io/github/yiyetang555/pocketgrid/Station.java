package io.github.yiyetang555.pocketgrid;

import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Stable codes used by both the player save and the menu protocol. */
public enum Station {
    NONE(0, Items.AIR),
    FURNACE(1, Items.FURNACE),
    BREWER(2, Items.BREWING_STAND),
    LEGACY_CUTTER(3, Items.STONECUTTER),
    SMITH(4, Items.SMITHING_TABLE),
    SMOKER(5, Items.SMOKER),
    BLAST(6, Items.BLAST_FURNACE),
    ANVIL(7, Items.ANVIL),
    CHIPPED(8, Items.CHIPPED_ANVIL),
    DAMAGED(9, Items.DAMAGED_ANVIL),
    ENCHANTER(10, Items.ENCHANTING_TABLE),
    GRINDSTONE(12, Items.GRINDSTONE), MODULE(14,Items.AIR);

    public final int code;
    public final Item block;

    Station(int code, Item block) {
        this.code = code;
        this.block = block;
    }

    public static Station fromCode(int code) {
        return switch (code) {
            case 1 -> FURNACE;
            case 2 -> BREWER;
            case 3 -> LEGACY_CUTTER;
            case 12 -> GRINDSTONE;
            case 4 -> SMITH;
            case 5 -> SMOKER;
            case 6 -> BLAST;
            case 7 -> ANVIL;
            case 8 -> CHIPPED;
            case 9 -> DAMAGED;
            case 10 -> ENCHANTER;
            default -> NONE;
        };
    }

    public boolean anvil() { return this == ANVIL || this == CHIPPED || this == DAMAGED; }

    public boolean matchesBlock(ItemStack stack) {
        return stack.is(block) || (this == ANVIL && (stack.is(Items.CHIPPED_ANVIL) || stack.is(Items.DAMAGED_ANVIL)));
    }

    public boolean furnace() { return this == FURNACE || this == SMOKER || this == BLAST; }

    public RecipeType<? extends AbstractCookingRecipe> cookingType() {
        return switch (this) {
            case FURNACE -> RecipeType.SMELTING;
            case SMOKER -> RecipeType.SMOKING;
            case BLAST -> RecipeType.BLASTING;
            default -> throw new IllegalStateException("Not a furnace");
        };
    }

    public int burnTime(ItemStack fuel) {
        return fuel.getBurnTime(cookingType()) / (this == FURNACE ? 1 : 2);
    }

    public enum Port {
        CUSTOM, UNUSED, SMELT, FUEL, OUTPUT, POWDER, REAGENT, BOTTLE, GRIND, TEMPLATE, BASE, ADDITION, REPAIR, DONOR, ENCHANTABLE, LAPIS, SHELVES
    }

    /** Row-major index in the 3 by 3 work area, independent of the inventory behind it. */
    public Port port(int cell) {
        return switch (this) {
            case FURNACE, SMOKER, BLAST -> switch (cell) {
                case 0 -> Port.SMELT;
                case 6 -> Port.FUEL;
                case 5 -> Port.OUTPUT;
                default -> Port.UNUSED;
            };
            case BREWER -> switch (cell) {
                case 0 -> Port.POWDER;
                case 1 -> Port.REAGENT;
                case 6, 7, 8 -> Port.BOTTLE;
                default -> Port.UNUSED;
            };
            case ENCHANTER -> switch (cell) {
                case 0 -> Port.ENCHANTABLE;
                case 1 -> Port.LAPIS;
                case 2 -> Port.SHELVES;
                default -> Port.UNUSED;
            };
            case ANVIL, CHIPPED, DAMAGED -> switch (cell) {
                case 0 -> Port.REPAIR;
                case 2 -> Port.DONOR;
                case 7 -> Port.OUTPUT;
                default -> Port.UNUSED;
            };
            case SMITH -> switch (cell) {
                case 0 -> Port.TEMPLATE;
                case 1 -> Port.BASE;
                case 2 -> Port.ADDITION;
                case 7 -> Port.OUTPUT;
                default -> Port.UNUSED;
            };
            case GRINDSTONE -> switch (cell) {
                case 0, 6 -> Port.GRIND;
                case 5 -> Port.OUTPUT;
                default -> Port.UNUSED;
            };
            default -> Port.UNUSED;
        };
    }
}
