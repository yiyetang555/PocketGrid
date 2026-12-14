package io.github.yiyetang555.pocketgrid;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import top.theillusivec4.curios.api.CuriosApi;

import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

@Mod(PocketGrid.ID)
public final class PocketGrid {
    public static final String ID = "pocketgrid";
    public static final String SLOT = ID;
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredItem<Item> BASIC = ITEMS.register("basic_expansion", ExpansionItem::new);
    public static final DeferredItem<Item> INTERMEDIATE = ITEMS.register("intermediate_expansion", ExpansionItem::new);
    public static final DeferredItem<Item> ULTIMATE = ITEMS.register("ultimate_expansion", ExpansionItem::new);
    public static final DeferredItem<Item> ADVANCED = ITEMS.register("advanced_expansion", ExpansionItem::new);
    private static final DeferredRegister<net.minecraft.world.item.CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    static {
        TABS.register("workshop", () -> net.minecraft.world.item.CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.pocketgrid.workshop"))
                .icon(() -> ULTIMATE.get().getDefaultInstance())
                .displayItems((parameters, output) -> {
                    output.accept(BASIC.get());
                    output.accept(INTERMEDIATE.get());
                    output.accept(ADVANCED.get());
                    output.accept(ULTIMATE.get());
                    var blocks = new java.util.LinkedHashSet<Item>();
                    for (int code : new int[]{1,5,6,12,2,4,7,10}) blocks.add(Station.fromCode(code).block);
                    for (var e : io.github.yiyetang555.pocketgrid.api.Machines.entries())
                        blocks.add(e.machine().block());
                    blocks.remove(net.minecraft.world.item.Items.AIR);
                    blocks.forEach(block -> output.accept(block));
                }).build());
    }
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);
    public static final Supplier<MenuType<EquippedMenu>> EQUIPPED = MENUS.register("equipped",
            () -> IMenuTypeExtension.create((id, inv, data) -> new EquippedMenu(id, inv, Expansion.decode(data.readUnsignedByte()))));

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ID);
    public static final Supplier<AttachmentType<Workshop>> WORKSHOP = ATTACHMENTS.register("workshop",
            () -> AttachmentType.serializable(Workshop::new).copyOnDeath()
                    .sync((holder, owner) -> holder == owner, Workshop.LAYOUT).build());

    public PocketGrid(IEventBus bus) {
        Utilities.install();
        ATTACHMENTS.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
        ExpandedChestMenu.register(MENUS);
        MENUS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) {
                event.accept(BASIC.get());
                event.accept(INTERMEDIATE.get());
                event.accept(ADVANCED.get());
                event.accept(ULTIMATE.get());
            }
        });
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("11")
                .playToClient(ExtraView.State.TYPE, ExtraView.State.CODEC, ExtraView.State::handle)
                .playToServer(ExtraView.Click.TYPE, ExtraView.Click.CODEC, ExtraView.Click::handle)
                .playToServer(AnvilAction.TYPE, AnvilAction.CODEC, AnvilAction::handle)
                .playToServer(OpenInventory.TYPE, OpenInventory.CODEC, OpenInventory::handle));

        // Close while the original player, level and menu synchronizer are still live.
        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent event) ->
            event.getDispatcher().register(net.minecraft.commands.Commands.literal("pocketgrid")
                .then(net.minecraft.commands.Commands.literal("recover").executes(ctx->{
                    var p=ctx.getSource().getPlayerOrException();
                    if(!p.isAlive()||p.isSpectator()||p.isChangingDimension()||p.containerMenu!=p.inventoryMenu
                            ||!p.containerMenu.getCarried().isEmpty())return 0;
                    p.getData(WORKSHOP).claim(p);
                    p.inventoryMenu.sendAllDataToRemote();
                    return 1;
                }))));
        game.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player) { Workshop.tick(player); ExtraView.sync(player); }
        });
        game.addListener(EventPriority.HIGHEST, Workshop::dropOnDeath);
        game.addListener(EventPriority.LOWEST, (EntityTravelToDimensionEvent e) -> closePortable(e.getEntity()));
        game.addListener(EventPriority.LOWEST, (EntityTeleportEvent e) -> closePortable(e.getEntity()));
        game.addListener(EventPriority.LOWEST, (PlayerEvent.PlayerChangeGameModeEvent e) -> {
            if (e.getNewGameMode() != e.getCurrentGameMode()) closePortable(e.getEntity());
        });
        game.addListener(EventPriority.LOWEST, (LivingDeathEvent e) -> closePortable(e.getEntity()));
        game.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer player && (player.containerMenu instanceof PortableMenu || player.containerMenu instanceof ExpandedChestMenu || Utilities.portable(player.containerMenu))) {
                // Before PlayerList saves the player. There is no client left to notify.
                player.doCloseContainer();
            }
        });
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }

    public static boolean equipped(Player player) {
        return Expansion.equipped(player) != Expansion.NONE;
    }

    // Do not infer removal from a temporarily unavailable handler or a disabled slot.
    static boolean expansionRemoved(Player player) {
        return CuriosApi.getCuriosInventory(player).map(handler ->
                handler.getStacksHandler(SLOT).map(slots -> {
                    var items = slots.getStacks();
                    if (items.getSlots() == 0) return false;
                    for (int i = 0; i < items.getSlots(); i++)
                        if (Expansion.of(items.getStackInSlot(i)) != Expansion.NONE) return false;
                    return true;
                }).orElse(false)).orElse(false);
    }

    public static void closePortable(Entity entity) {
        if (entity instanceof ServerPlayer player && (player.containerMenu instanceof PortableMenu || player.containerMenu instanceof ExpandedChestMenu || Utilities.portable(player.containerMenu))) {
            player.closeContainer();
            if (player.containerMenu == player.inventoryMenu && player.isAlive()) {
                player.inventoryMenu.sendAllDataToRemote();
            }
        }
    }

    private static final class ExpansionItem extends Item {
        ExpansionItem() {
            super(new Properties().stacksTo(1));
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer server && PortableMenu.canOpen(server) && stack.is(this)) {
                server.openMenu(new SimpleMenuProvider(
                        (id, inventory, owner) -> new PortableMenu(id, inventory),
                        Component.translatable("container.crafting")));
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
    }
}


