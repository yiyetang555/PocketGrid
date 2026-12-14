package io.github.yiyetang555.pocketgrid;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The only custom message carries a dimension key. No stacks, slots or player IDs. */
public record OpenInventory(ResourceLocation dimension) implements CustomPacketPayload {
    static final Type<OpenInventory> TYPE = new Type<>(PocketGrid.id("open_inventory"));
    static final StreamCodec<RegistryFriendlyByteBuf, OpenInventory> CODEC =
            StreamCodec.composite(ResourceLocation.STREAM_CODEC, OpenInventory::dimension, OpenInventory::new);

    @Override
    public Type<OpenInventory> type() {
        return TYPE;
    }

    void handle(IPayloadContext context) {
        // NeoForge dispatches this playToServer payload on the main thread.
        if (context.player() instanceof ServerPlayer player) open(player);
    }

    public boolean open(ServerPlayer player) {
        var tier = Expansion.equipped(player);
        if (!dimension.equals(player.level().dimension().location())
                || !PortableMenu.canOpen(player) || player.isCreative()
                || tier == Expansion.NONE) return false;

        return player.openMenu(new SimpleMenuProvider(
                (id, inventory, owner) -> new EquippedMenu(id, inventory, tier),
                Component.translatable("container.crafting")), buf -> buf.writeByte(tier.code)).isPresent();
    }
}
