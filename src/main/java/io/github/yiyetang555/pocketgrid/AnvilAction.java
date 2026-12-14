package io.github.yiyetang555.pocketgrid;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** No stacks or XP values can be supplied by the client. Names are local drafts until confirmed. */
public record AnvilAction(int window, int revision, int start, boolean rename, String name) implements CustomPacketPayload {
    static final Type<AnvilAction> TYPE = new Type<>(PocketGrid.id("anvil"));
    static final StreamCodec<RegistryFriendlyByteBuf, AnvilAction> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AnvilAction::window, ByteBufCodecs.VAR_INT, AnvilAction::revision,
            ByteBufCodecs.VAR_INT, AnvilAction::start, ByteBufCodecs.BOOL, AnvilAction::rename,
            ByteBufCodecs.stringUtf8(AnvilMenu.MAX_NAME_LENGTH), AnvilAction::name, AnvilAction::new);

    @Override public Type<AnvilAction> type() { return TYPE; }

    void handle(IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof WorkshopMenu
                && window == player.containerMenu.containerId) {
            var menu = player.containerMenu;
            if (apply(player)) menu.broadcastChanges();
            else menu.sendAllDataToRemote();
        }
    }

    public record Quote(ItemStack result, int cost, int materials) {
        public static final Quote EMPTY = new Quote(ItemStack.EMPTY, 0, 0);
        public boolean ready(int level) { return !result.isEmpty() && cost > 0 && level >= cost; }
    }

    public static Quote preview(Inventory inventory, ItemStack left, ItemStack right, String newName) {
        if (left.isEmpty()) return Quote.EMPTY;
        var calculation = new AnvilMenu(-1, inventory);
        String original = left.has(DataComponents.CUSTOM_NAME) ? left.getHoverName().getString() : "";
        String requested = newName == null ? original : newName;
        if (!calculation.setItemName(requested)) return Quote.EMPTY;
        if (!right.isEmpty()) calculation.getSlot(1).container.setItem(1, right.copy());
        calculation.getSlot(0).container.setItem(0, left.copy());
        return new Quote(calculation.getSlot(2).getItem().copy(), calculation.getCost(),
                calculation.repairItemCountCost);
    }

    public boolean apply(ServerPlayer player) {
        var menu = player.containerMenu;
        return menu instanceof WorkshopMenu host && applyTo(player,host.workPanel());
    }

    boolean applyTo(ServerPlayer player, WorkPanel panel) {
        var menu=player.containerMenu;
        if (menu.containerId != window
                || menu.getStateId() != revision || !menu.stillValid(player) || !menu.getCarried().isEmpty()
                || start < 0 || start >= panel.tier.anchors() || !panel.tier.allows(Station.ANVIL)
                || !panel.pack.at(start).anvil() || panel.conflict(start)
                || name.length() > AnvilMenu.MAX_NAME_LENGTH || !name.equals(StringUtil.filterText(name))) return false;

        var pack = panel.pack;
        int leftSlot = Workshop.index(start, 0), rightSlot = Workshop.index(start, 2), out = Workshop.index(start, 7);
        var left = pack.getItem(leftSlot);
        var right = pack.getItem(rightSlot);
        if (left.isEmpty() || !pack.getItem(out).isEmpty()) return false;
        var quote = preview(player.getInventory(), left, right, rename ? name : null);
        if (!quote.ready(player.experienceLevel) || quote.materials < 0 || quote.materials > right.getCount()
                || quote.result.getCount() > pack.getMaxStackSize(quote.result)
                || !quote.result.isItemEnabled(player.level().enabledFeatures())) return false;

        // The original onTake would affect a world block. Apply its cost and NeoForge hook here instead.
        float wear = CommonHooks.onAnvilRepair(player, quote.result, left.copy(), right.copy());
        player.giveExperienceLevels(-quote.cost);
        pack.removeItemNoUpdate(leftSlot);
        if (quote.materials > 0) pack.removeItem(rightSlot, quote.materials);
        else pack.removeItemNoUpdate(rightSlot);
        pack.setItem(out, quote.result);
        pack.finishAnvil(player, start, wear);
        return true;
    }
}

