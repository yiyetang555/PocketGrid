package io.github.yiyetang555.pocketgrid;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** A real ChestMenu, keeping the container's single open/close and distance checks.
 * The type identifies both sizes before any inventory packets reach the client. */
public final class ExpandedChestMenu extends ChestMenu implements WorkshopMenu {
    private record Layout(int rows, Expansion tier) {}
    private static final Map<Layout, Supplier<MenuType<ExpandedChestMenu>>> TYPES = new LinkedHashMap<>();
    public static Iterable<Supplier<MenuType<ExpandedChestMenu>>> types() { return TYPES.values(); }

    static void register(DeferredRegister<MenuType<?>> menus) {
        for (int rows : new int[]{3,6}) {
            for (var tier : Expansion.values()) {
                if (tier == Expansion.NONE) continue;
                var layout = new Layout(rows,tier);
                TYPES.put(layout, menus.<MenuType<ExpandedChestMenu>>register("chest_" + rows + "_" + tier.code,
                        () -> IMenuTypeExtension.create((id, inv, data) ->
                                new ExpandedChestMenu(id, inv, new SimpleContainer(rows*9), rows, tier))));
            }
        }
    }

    public static final int BACK = 200;
    private final net.minecraft.world.inventory.DataSlot portableEnder =
            net.minecraft.world.inventory.DataSlot.standalone();
    void markPortableEnder() {
        portableEnder.set(1);
        broadcastChanges();
    }
    public boolean portableEnder() { return portableEnder.get() == 1; }
    boolean returnToBag(ServerPlayer player) {
        if (!portableEnder() || player.containerMenu != this || !stillValid(player)
                || getContainer() != player.getEnderChestInventory() || !getCarried().isEmpty()
                || player.isChangingDimension() || !player.isAlive() || player.hasDisconnected()
                || !player.inventoryMenu.getCarried().isEmpty()
                || !player.inventoryMenu.getCraftSlots().isEmpty()) return false;
        var open = new OpenInventory(player.level().dimension().location());
        // Release the old server menu without closing the client screen between menus.
        player.doCloseContainer();
        if (open.open(player)) return true;
        if (player.containerMenu == player.inventoryMenu)
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundContainerClosePacket(containerId));
        return false;
    }

    private final Inventory inventory;
    private final WorkPanel panel;
    private final int chestSize, extraStart, deviceStart;
    @Override public WorkPanel workPanel() { return panel; }

    public ExpandedChestMenu(int id, Inventory inventory, Container chest, int rows, Expansion tier) {
        super(TYPES.get(new Layout(rows,tier)).get(), id, inventory, chest, rows);
        this.inventory = inventory;
        this.panel = new WorkPanel(inventory,tier);
        chestSize = rows*9;
        extraStart = chestSize+36;
        deviceStart = extraStart+tier.slots;
        arrange(7,17,7,30+rows*18);
        addDataSlots(panel);
        addDataSlot(portableEnder);
    }

    private void position(int id, Slot slot) {
        if (id == slots.size()) addSlot(slot);
        else {
            slot.index = id;
            slots.set(id,slot);
        }
    }

    // Client resizes reposition only local slots. The backing stores and wire order never change.
    public void arrange(int chestX, int chestY, int bagX, int bagY) {
        for (int i = 0; i < chestSize; i++) {
            position(i,new Slot(getContainer(),i,chestX+1+i%9*18,chestY+1+i/9*18));
        }
        for (int i = 0; i < 9; i++) {
            position(chestSize+27+i, new Slot(inventory,i,bagX+1+i*18,bagY+1+panel.tier.rows()*18+4));
        }
        for (int cell = 0; cell < 27+panel.tier.slots; cell++) {
            int x = bagX+1+cell%9*18, y = bagY+1+cell/9*18;
            position(cell < 27 ? chestSize+cell : extraStart+cell-27, panel.storage(cell,x,y));
        }
        for (int cell = 0; cell < 27+panel.tier.slots; cell++) {
            position(deviceStart+cell, panel.machine(cell,bagX+1+cell%9*18,bagY+1+cell/9*18));
        }
    }

    @Override public boolean stillValid(Player p) {
        return p == inventory.player && super.stillValid(p) && !p.isSpectator() && !p.isCreative()
                && (p.level().isClientSide || Expansion.equipped(p) == panel.tier);
    }

    @Override public boolean clickMenuButton(Player p, int id) {
        if (!(p instanceof ServerPlayer server) || p.containerMenu != this || !stillValid(p)) return false;
        if (id == BACK) return returnToBag(server);
        boolean handled = panel.handle(server, id, getCarried().isEmpty());
        if (handled && server.containerMenu==this) broadcastChanges();
        return handled;
    }

    @Override public void clicked(int index, int button, ClickType type, Player p) {
        if (p instanceof ServerPlayer && (p.containerMenu != this || !stillValid(p))) return;
        if (index >= 0 && (index >= slots.size() || !getSlot(index).isActive())) {
            if (p instanceof ServerPlayer) sendAllDataToRemote();
            return;
        }
        super.clicked(index,button,type,p);
    }

    @Override public boolean canDragTo(Slot slot) {
        return slot.isActive() && super.canDragTo(slot);
    }

    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return (slot == null || (slot.isActive() && slot.container != panel.pack))
                && super.canTakeItemForPickAll(stack,slot);
    }

    @Override public ItemStack quickMoveStack(Player p, int index) {
        if (index < 0 || index >= slots.size() || (p instanceof ServerPlayer
                && (p.containerMenu != this || !stillValid(p)))) return ItemStack.EMPTY;
        Slot source = getSlot(index);
        if (!source.isActive() || !source.hasItem() || !source.mayPickup(p)) return ItemStack.EMPTY;
        var stack = source.getItem();
        var before = stack.copy();
        if (index < chestSize) {
            if (!WorkshopMenu.transfer(this,stack,chestSize,deviceStart,true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack,0,chestSize,false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) source.setByPlayer(ItemStack.EMPTY, before);
        else source.setChanged();
        source.onTake(p, stack);
        return before;
    }
}
