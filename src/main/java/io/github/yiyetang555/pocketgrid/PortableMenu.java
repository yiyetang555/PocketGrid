package io.github.yiyetang555.pocketgrid;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

/** Hand use has the vanilla crafting wire format. The equipped subclass has its own MenuType. */
public class PortableMenu extends CraftingMenu {
    private final Player owner;
    private final Level openedIn;
    private boolean closed;

    public PortableMenu(int id, Inventory inventory) {
        super(id, inventory, inventory.player.level().isClientSide ? ContainerLevelAccess.NULL
                : ContainerLevelAccess.create(inventory.player.level(), inventory.player.blockPosition()));
        owner = inventory.player;
        openedIn = owner.level();
    }

    static boolean canOpen(ServerPlayer player) {
        // Never strand a cursor stack or inputs in the underlying 2x2 menu.
        return player.isAlive() && !player.isSpectator() && !player.isChangingDimension()
                && !player.hasDisconnected() && player.containerMenu == player.inventoryMenu
                && player.inventoryMenu.getCarried().isEmpty()
                && player.inventoryMenu.getCraftSlots().isEmpty();
    }

    @Override
    public boolean stillValid(Player player) {
        return !closed && player == owner && player.isAlive() && !player.isSpectator()
                && player.level() == openedIn && hasAccess(player);
    }

    protected boolean hasAccess(Player player) {
        return Expansion.of(player.getMainHandItem()) != Expansion.NONE
                || Expansion.of(player.getOffhandItem()) != Expansion.NONE;
    }

    // Publish the final result after the entire shift-craft loop, including recipe remainders.
    @Override public void clicked(int index, int button, net.minecraft.world.inventory.ClickType type, Player player) {
        super.clicked(index, button, type, player);
        if (index != 0 || type != net.minecraft.world.inventory.ClickType.QUICK_MOVE || closed
                || player.containerMenu != this) return;
        if (player instanceof ServerPlayer server) {
            slotsChanged(getSlot(1).container);
            if (getSlot(1).container.isEmpty()) getSlot(0).set(ItemStack.EMPTY);
            server.connection.send(new net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket(
                    containerId, incrementStateId(), 0, getSlot(0).getItem().copy()));
        } else if (getSlot(1).container.isEmpty()) {
            getSlot(0).set(ItemStack.EMPTY);
        }
    }

    @Override
    public void removed(Player player) {
        if (closed) return;
        closed = true;
        if (player instanceof ServerPlayer server) {
            boolean retainOnDeath = !player.isAlive()
                    && player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
            if ((server.hasDisconnected() && player.isAlive()) || retainOnDeath) {
                // Vanilla drops transient stacks for dead/disconnected players. Drain them
                // before save/clone instead. Full-inventory overflow still drops normally.
                Inventory inventory = player.getInventory();
                ItemStack cursor = getCarried();
                setCarried(ItemStack.EMPTY);
                inventory.placeItemBackInInventory(cursor, false);
                for (int i = 1; i < getSize(); i++) {
                    var slot = getSlot(i);
                    inventory.placeItemBackInInventory(slot.container.removeItemNoUpdate(slot.getContainerSlot()), false);
                }
            }
        }
        // For ordinary closes vanilla returns the cursor and the 9 inputs. Never return the result preview.
        super.removed(player);
    }
}
