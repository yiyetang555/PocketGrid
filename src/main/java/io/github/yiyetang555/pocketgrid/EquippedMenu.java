package io.github.yiyetang555.pocketgrid;

import com.mojang.datafixers.util.Pair;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A separately opened window. The first 46 slots retain CraftingMenu order, followed by
 * helmet, chest, legs, boots and offhand. The permanent window (id 0) is never changed.
 */
public final class EquippedMenu extends PortableMenu implements WorkshopMenu {
    @Override public WorkPanel workPanel() { return panel; }
    public final WorkPanel panel;
    public static final int EXTRA = WorkPanel.FIRST_SLOT + 27;
    private static final int MAIN = 10;
    private static final int HOTBAR = MAIN + 27;
    private static final int ARMOR = HOTBAR + 9;
    private static final int OFFHAND = ARMOR + 4;

    public EquippedMenu(int id, Inventory inventory) {
        this(id, inventory, Expansion.equipped(inventory.player));
    }

    EquippedMenu(int id, Inventory inventory, Expansion tier) {
        super(id, inventory);
        if (tier == Expansion.NONE) throw new IllegalArgumentException("Missing expansion tier");
        panel = new WorkPanel(inventory, tier);
        if (id == InventoryMenu.CONTAINER_ID || slots.size() != ARMOR) {
            throw new IllegalStateException("Unsupported crafting window " + id + " with " + slots.size() + " slots");
        }

        // The background is the original 176x166 layout. Only change the positions of
        // this new window's crafting slots, before a client or listener can see them.
        Player player = inventory.player;
        CraftingContainer grid = (CraftingContainer) getSlot(1).container;
        position(0, new ResultSlot(player, grid, getSlot(0).container, 0, 154, 24));
        for (int i = 0; i < 9; i++) {
            position(i + 1, new Slot(grid, i, 82 + 18 * (i % 3), 8 + 18 * (i / 3)));
        }

        for (int i = 0; i < 4; i++) {
            addSlot(new EquipmentView(player.inventoryMenu.getSlot(InventoryMenu.ARMOR_SLOT_START + i), 8, 8 + i * 18));
        }
        addSlot(new EquipmentView(player.inventoryMenu.getSlot(InventoryMenu.SHIELD_SLOT), 77, 62));
        for (int i = 0; i < 27; i++) {
            Slot original = getSlot(MAIN + i);
            position(MAIN + i, panel.storage(i, original.x, original.y));
            addSlot(panel.machine(i, original.x, original.y));
        }
        // New rows are appended on the wire, above the hotbar on screen.
        for (int i = 0; i < tier.slots; i++) {
            addSlot(panel.storage(27 + i, 8 + i % 9 * 18, 138 + i / 9 * 18));
        }
        for (int i = 0; i < tier.slots; i++) {
            addSlot(panel.machine(27 + i, 8 + i % 9 * 18, 138 + i / 9 * 18));
        }
        if (tier.slots > 0) {
            for (int i = 0; i < 9; i++) {
                var old = getSlot(HOTBAR + i);
                position(HOTBAR + i, new Slot(inventory, i, old.x, old.y + tier.slots * 2));
            }
        }
        addDataSlots(panel);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player instanceof ServerPlayer server) || server.containerMenu != this || !stillValid(server)) return false;
        boolean handled = panel.handle(server, id, getCarried().isEmpty());
        if (handled && server.containerMenu==this) broadcastChanges();
        return handled;
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        if (player instanceof ServerPlayer && (player.containerMenu != this || !stillValid(player))) return;
        if (slot >= 0 && (slot >= slots.size() || !getSlot(slot).isActive())) {
            if (player instanceof ServerPlayer) sendAllDataToRemote();
            return;
        }
        super.clicked(slot, button, type, player);
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return slot.isActive() && super.canDragTo(slot);
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return (slot == null || (slot.isActive() && slot.container != panel.pack)) && super.canTakeItemForPickAll(stack, slot);
    }

    private void position(int index, Slot replacement) {
        replacement.index = index;
        slots.set(index, replacement);
    }

    @Override
    public MenuType<?> getType() {
        return PocketGrid.EQUIPPED.get();
    }

    @Override
    protected boolean hasAccess(Player player) {
        return !player.isCreative() && Expansion.equipped(player) == panel.tier;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (player instanceof ServerPlayer && (player.containerMenu != this || !stillValid(player))) return ItemStack.EMPTY;
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        // Vanilla handles recipe remainders, repeated output crafting and grid -> inventory.
        if (index < MAIN) return super.quickMoveStack(player, index);

        Slot source = getSlot(index);
        if (!source.isActive() || !source.hasItem() || !source.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = source.getItem();
        ItemStack before = stack.copy();
        if (index >= EXTRA && index < EXTRA + panel.tier.slots) {
            if (!WorkshopMenu.transfer(this,stack, MAIN, ARMOR, false)) return ItemStack.EMPTY;
        } else if (index >= WorkPanel.FIRST_SLOT) {
            if (!moveItemStackTo(stack, MAIN, ARMOR, true)) return ItemStack.EMPTY;
        } else if (index >= ARMOR) {
            if (!moveItemStackTo(stack, MAIN, ARMOR, false)) return ItemStack.EMPTY;
        } else if (!equipIfPossible(player, stack)) {
            boolean moved = index < HOTBAR
                    ? moveItemStackTo(stack, HOTBAR, ARMOR, false)
                    : moveItemStackTo(stack, MAIN, HOTBAR, false);
            if (!moved && !moveToExtra(stack)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) source.setByPlayer(ItemStack.EMPTY, before);
        else source.setChanged();
        source.onTake(player, stack);
        return before;
    }

    private boolean moveToExtra(ItemStack stack) {
        return panel.tier.slots > 0 && WorkshopMenu.transfer(this,stack, EXTRA, EXTRA + panel.tier.slots, false);
    }

    @Override protected boolean moveItemStackTo(ItemStack stack, int start, int end, boolean backwards) {
        boolean moved = start >= MAIN && end <= ARMOR
                ? WorkshopMenu.transfer(this,stack,start,end,backwards)
                : super.moveItemStackTo(stack, start, end, backwards);
        if (!stack.isEmpty() && start == MAIN && end == ARMOR) moved |= moveToExtra(stack);
        return moved;
    }

    private boolean equipIfPossible(Player player, ItemStack stack) {
        EquipmentSlot kind = player.getEquipmentSlotForItem(stack);
        int index;
        if (kind.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
            index = OFFHAND - 1 - kind.getIndex();
        } else if (kind == EquipmentSlot.OFFHAND) {
            index = OFFHAND;
        } else {
            return false;
        }
        return !getSlot(index).hasItem() && moveItemStackTo(stack, index, index + 1, false);
    }

    /** Separate Slot.index, shared backing inventory. Preserve vanilla equip hooks and Binding rules. */
    private static final class EquipmentView extends Slot {
        private final Slot original;

        EquipmentView(Slot original, int x, int y) {
            super(original.container, original.getContainerSlot(), x, y);
            this.original = original;
        }

        @Override public boolean mayPlace(ItemStack stack) { return original.mayPlace(stack); }
        @Override public boolean mayPickup(Player player) { return original.mayPickup(player); }
        @Override public int getMaxStackSize() { return original.getMaxStackSize(); }
        @Override public int getMaxStackSize(ItemStack stack) { return original.getMaxStackSize(stack); }
        @Override public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() { return original.getNoItemIcon(); }
        @Override public void setByPlayer(ItemStack stack, ItemStack previous) { original.setByPlayer(stack, previous); }
    }
}
