package io.github.yiyetang555.pocketgrid.gametest;

import com.mojang.authlib.GameProfile;
import io.github.yiyetang555.pocketgrid.Station;
import io.github.yiyetang555.pocketgrid.ExpandedChestMenu;
import io.github.yiyetang555.pocketgrid.AnvilAction;
import io.github.yiyetang555.pocketgrid.WorkPanel;
import io.github.yiyetang555.pocketgrid.Workshop;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import io.github.yiyetang555.pocketgrid.EquippedMenu;
import io.github.yiyetang555.pocketgrid.PocketGrid;
import io.github.yiyetang555.pocketgrid.OpenInventory;
import io.github.yiyetang555.pocketgrid.PortableMenu;
import io.netty.channel.embedded.EmbeddedChannel;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder(PocketGrid.ID)
@PrefixGameTestTemplate(false)
public final class InventoryTests {
    /** Real ServerPlayer and menus, capturing outbound packets instead of using a client socket. */
    private static final class Session implements AutoCloseable {
        final ServerPlayer player;
        final EmbeddedChannel channel;
        int clientCloses;
        final Inventory inventory;
        final List<ClientboundContainerSetContentPacket> updates = new ArrayList<>();

        Session(GameTestHelper helper) {
            var level = helper.getLevel();
            var server = level.getServer();
            var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "PocketGridTest"), false);
            player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            new ServerGamePacketListenerImpl(server, connection, player, cookie) {
                @Override public void send(Packet<?> packet) {
                    if (packet instanceof net.minecraft.network.protocol.game.ClientboundContainerClosePacket) clientCloses++;
                    if (packet instanceof ClientboundContainerSetContentPacket update) updates.add(update);
                }
            };
            player.moveTo(helper.absolutePos(new BlockPos(1, 1, 1)), 0, 0);
            level.addNewPlayer(player);
            player.setGameMode(GameType.SURVIVAL);
            player.initInventoryMenu();
            inventory = player.getInventory();
        }

        void equip(boolean enabled) {
            wear(enabled ? PocketGrid.BASIC.get() : Items.AIR);
        }

        void wear(net.minecraft.world.item.Item module) {
            var handler = CuriosApi.getCuriosInventory(player).orElseThrow();
            handler.setEquippedCurio(PocketGrid.SLOT, 0,
                    module == Items.AIR ? ItemStack.EMPTY : module.getDefaultInstance());
        }

        boolean open() {
            return new OpenInventory(player.level().dimension().location()).open(player);
        }

        @Override public void close() {
            if (player.containerMenu != player.inventoryMenu) player.doCloseContainer();
            player.serverLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            channel.finishAndReleaseAll();
        }
    }

    @GameTest(template = "test_room")
    public static void separateWindows(GameTestHelper h) {
        try (Session s = new Session(h)) {
            var p = s.player;
            var original = p.inventoryMenu;
            h.assertTrue(!s.open(), "Allowed a request without Curios equipment");
            s.equip(true);
            h.assertTrue(s.open(), "Equipped request rejected");
            h.assertTrue(p.containerMenu instanceof EquippedMenu && p.containerMenu.containerId > 0, "Wrong window");
            h.assertTrue(!s.open(), "Reentrant request accepted");
            h.assertTrue(p.containerMenu.getType() == PocketGrid.EQUIPPED.get(), "Wrong menu type");
            h.assertTrue(p.containerMenu.slots.size() == 78 && original.slots.size() == 46, "Wrong slot counts");
            for (int i = 0; i < 41; i++) {
                h.assertTrue(p.containerMenu.findSlot(s.inventory, i).isPresent(), "Missing slot " + i);
            }
            p.closeContainer();
            h.assertTrue(p.inventoryMenu == original && p.containerMenu == original, "Menu identity changed");
            h.assertTrue(s.updates.stream().anyMatch(u -> u.getContainerId() > 0 && u.getItems().size() == 78),
                    "No 78-slot packet on private window");
            h.assertTrue(s.updates.stream().noneMatch(u -> u.getContainerId() == 0 && u.getItems().size() != 46),
                    "Non-vanilla packet targeted window 0");
        }
        h.succeed();
    }

    @GameTest(template = "test_room", timeoutTicks = 300)
    public static void netherRoundTrip(GameTestHelper h) {
        try (Session s = new Session(h)) {
            var p = s.player;
            var home = p.serverLevel();
            var destination = home.getServer().getLevel(Level.NETHER);
            var original = p.inventoryMenu;
            var inv = s.inventory;
            s.equip(true);
            inv.selected = 7;
            for (int i = 0; i < 36; i++) {
                ItemStack item = new ItemStack(Items.COBBLESTONE, i + 1);
                item.set(DataComponents.CUSTOM_NAME, Component.literal("slot " + i));
                inv.setItem(i, item);
            }
            inv.setItem(36, new ItemStack(Items.IRON_BOOTS));
            inv.setItem(37, new ItemStack(Items.IRON_LEGGINGS));
            inv.setItem(38, new ItemStack(Items.IRON_CHESTPLATE));
            inv.setItem(39, new ItemStack(Items.IRON_HELMET));
            inv.setItem(40, new ItemStack(Items.SHIELD));
            var before = inv.save(new ListTag());

            for (int pass = 0; pass < 4; pass++) {
                var target = pass % 2 == 0 ? destination : home;
                h.assertTrue(s.open(), "Could not open on pass " + pass);
                var menu = p.containerMenu;
                int oldId = menu.containerId;
                // Lift two real stacks, leaving exactly two free slots.
                menu.clicked(38, 0, ClickType.PICKUP, p);
                menu.clicked(9, 0, ClickType.PICKUP, p);
                menu.clicked(37, 0, ClickType.PICKUP, p);
                h.assertTrue(!menu.getCarried().isEmpty() && menu.getSlot(9).hasItem(), "Fixture failed");
                p.teleportTo(target, 8.5, 85, 8.5, 0, 0);
                h.assertTrue(p.serverLevel() == target, "Teleport did not complete");
                p.hasChangedDimension();
                h.assertTrue(p.getInventory() == inv && p.inventoryMenu == original && p.containerMenu == original,
                        "Replaced the player's inventory or failed to close the portable window");
                h.assertTrue(menu.getCarried().isEmpty() && !menu.getSlot(9).hasItem(), "Unsettled temporary stack");
                h.assertTrue(inv.selected == 7, "Hotbar selection changed");
                for (int i = 2; i < 36; i++) {
                    h.assertTrue(inv.getItem(i).getCount() == i + 1
                            && inv.getItem(i).getHoverName().getString().equals("slot " + i), "Moved stack " + i);
                }
                h.assertTrue(inv.save(new ListTag()).equals(before), "Inventory contents changed on pass " + pass);
                p.connection.handleContainerClick(new ServerboundContainerClickPacket(
                        oldId, menu.getStateId(), 37, 0, ClickType.PICKUP, ItemStack.EMPTY, new Int2ObjectOpenHashMap<>()));
                h.assertTrue(original.getCarried().isEmpty() && inv.save(new ListTag()).equals(before),
                        "A late click from the old dimension reached window 0");
            }
            h.assertTrue(s.updates.stream().filter(u -> u.getContainerId() == 0).allMatch(u -> u.getItems().size() == 46),
                    "Wrong slot count on a dimension transfer");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void sameDimensionCommand(GameTestHelper h) {
        try (Session s = new Session(h)) {
            var p = s.player;
            p.setItemInHand(InteractionHand.OFF_HAND, PocketGrid.BASIC.get().getDefaultInstance());
            p.getOffhandItem().use(p.level(), p, InteractionHand.OFF_HAND);
            var m = p.containerMenu;
            h.assertTrue(m instanceof PortableMenu && m.getType() == MenuType.CRAFTING, "Offhand did not open crafting");
            m.getSlot(1).set(new ItemStack(Items.OAK_LOG, 3));
            m.setCarried(new ItemStack(Items.APPLE, 4));
            h.assertTrue(m.getSlot(0).getItem().is(Items.OAK_PLANKS), "Recipe was not resolved");
            NeoForge.EVENT_BUS.post(new EntityTeleportEvent.TeleportCommand(p, 10, 80, 10));
            p.teleportTo(10, 80, 10);
            m.removed(p);
            h.assertTrue(p.containerMenu == p.inventoryMenu, "Command left a ghost container");
            h.assertTrue(s.inventory.countItem(Items.OAK_LOG) == 3 && s.inventory.countItem(Items.APPLE) == 4,
                    "Inputs or cursor lost/duplicated by multiple close paths");
            h.assertTrue(s.inventory.countItem(Items.OAK_PLANKS) == 0, "Preview result returned as an item");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void overlayCursorRoundTrip(GameTestHelper h) {
        try (Session s=new Session(h)) {
            s.wear(PocketGrid.ULTIMATE.get());
            io.github.yiyetang555.pocketgrid.CursorRegression.run(h,s.player,s.updates);
        }
        h.succeed();
    }

    @GameTest(template="test_room")
    public static void slabShiftResult(GameTestHelper h) {
        try (Session s = new Session(h)) {
            s.wear(PocketGrid.ULTIMATE.get());
            h.assertTrue(s.open(), "Open");
            var m=s.player.containerMenu;
            for(int i=1;i<=3;i++) m.getSlot(i).set(new ItemStack(Items.OAK_PLANKS,5));
            h.assertTrue(m.getSlot(0).getItem().getCount()==6, "Wrong preview");
            m.clicked(0,0,ClickType.QUICK_MOVE,s.player);
            h.assertTrue(!m.getSlot(0).hasItem() && m.getSlot(1).container.isEmpty(), "Stale result");
            m.clicked(0,0,ClickType.PICKUP,s.player);
            h.assertTrue(m.getCarried().isEmpty() && s.inventory.countItem(Items.OAK_SLAB)==30, "Duplicate slab batch");
            for(int i=1;i<=3;i++) m.getSlot(i).set(new ItemStack(Items.OAK_PLANKS,2));
            for(int i=0;i<36;i++)s.inventory.setItem(i,new ItemStack(Items.STONE,64));
            var pack=((EquippedMenu)m).panel.pack;
            for(int i=0;i<27;i++)pack.extra.setItem(i,new ItemStack(Items.STONE,64));
            m.clicked(0,0,ClickType.QUICK_MOVE,s.player);
            h.assertTrue(m.getSlot(0).getItem().getCount()==6 && m.getSlot(1).getItem().getCount()==2,"Valid result lost");
        }
        h.succeed();
    }

    @GameTest(template="test_room")
    public static void recipeAndEquipment(GameTestHelper h) {
        try (Session s = new Session(h)) {
            s.equip(true);
            h.assertTrue(s.open(), "Open failed");
            var p = s.player;
            var m = p.containerMenu;
            m.getSlot(1).set(new ItemStack(Items.OAK_LOG, 3));
            m.clicked(0, 0, ClickType.QUICK_MOVE, p);
            h.assertTrue(!m.getSlot(1).hasItem() && s.inventory.countItem(Items.OAK_PLANKS) == 12,
                    "Repeated shift-crafting failed");
            s.inventory.setItem(9, new ItemStack(Items.IRON_HELMET));
            m.clicked(10, 0, ClickType.QUICK_MOVE, p);
            h.assertTrue(s.inventory.getItem(39).is(Items.IRON_HELMET) && !m.getSlot(10).hasItem(), "Helmet misplaced");
            m.clicked(46, 0, ClickType.QUICK_MOVE, p);
            h.assertTrue(s.inventory.getItem(39).isEmpty() && s.inventory.getItem(9).is(Items.IRON_HELMET),
                    "Helmet did not return to main inventory");
            s.inventory.setItem(10, new ItemStack(Items.SHIELD));
            m.clicked(11, 0, ClickType.QUICK_MOVE, p);
            h.assertTrue(p.getOffhandItem().is(Items.SHIELD), "Shield missed offhand");
            m.getSlot(1).set(new ItemStack(Items.CRAFTING_TABLE));
            m.getSlot(2).set(new ItemStack(Items.FURNACE));
            m.getSlot(4).set(new ItemStack(Items.STICK));
            m.getSlot(5).set(new ItemStack(Items.STRING));
            h.assertTrue(m.getSlot(0).getItem().is(PocketGrid.BASIC.get()), "2x2 basic recipe broken");
            m.clicked(0, 0, ClickType.PICKUP, p);
            p.closeContainer();
            h.assertTrue(s.inventory.countItem(PocketGrid.BASIC.get()) == 1, "Wrong crafted item count");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void guardTransitions(GameTestHelper h) {
        try (Session s = new Session(h)) {
            var p = s.player;
            s.equip(true);
            h.assertTrue(!new OpenInventory(Level.NETHER.location()).open(p), "Stale dimension request succeeded");
            p.inventoryMenu.setCarried(new ItemStack(Items.EMERALD));
            h.assertTrue(!s.open(), "Opened over cursor");
            p.inventoryMenu.setCarried(ItemStack.EMPTY);
            p.inventoryMenu.getSlot(3).set(new ItemStack(Items.DIAMOND));
            h.assertTrue(!s.open(), "Opened over 2x2 recipe");
            p.inventoryMenu.getSlot(3).set(ItemStack.EMPTY);
            h.assertTrue(s.open(), "Valid request rejected");
            p.containerMenu.getSlot(5).set(new ItemStack(Items.GOLD_INGOT, 7));
            s.equip(false);
            h.assertTrue(!p.containerMenu.stillValid(p), "Unequipped menu still valid");
            p.closeContainer();
            h.assertTrue(s.inventory.countItem(Items.GOLD_INGOT) == 7, "Lost inputs after unequip");
            s.equip(true);
            h.assertTrue(s.open(), "Re-equip failed");
            p.containerMenu.setCarried(new ItemStack(Items.EMERALD, 5));
            p.setGameMode(GameType.CREATIVE);
            h.assertTrue(!s.open() && p.containerMenu == p.inventoryMenu && s.inventory.countItem(Items.EMERALD) == 5,
                    "Creative transition changed the cursor or menu");
            p.setGameMode(GameType.SPECTATOR);
            h.assertTrue(!s.open(), "Spectator was allowed to craft");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void logoutBeforeSave(GameTestHelper h) {
        try (Session s = new Session(h)) {
            s.equip(true);
            h.assertTrue(s.open(), "Open failed");
            var p = s.player;
            p.containerMenu.getSlot(9).set(new ItemStack(Items.REDSTONE, 11));
            p.containerMenu.setCarried(new ItemStack(Items.DIAMOND, 5));
            p.disconnect();
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(p));
            h.assertTrue(p.containerMenu == p.inventoryMenu, "Window still open before save");
            ListTag saved = s.inventory.save(new ListTag());
            var reloaded = new Inventory(p);
            reloaded.load(saved);
            h.assertTrue(reloaded.countItem(Items.REDSTONE) == 11 && reloaded.countItem(Items.DIAMOND) == 5,
                    "Disconnect lost transient stacks before save");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void fullInventoryOverflow(GameTestHelper h) {
        try (Session s = new Session(h)) {
            s.equip(true);
            h.assertTrue(s.open(), "Open failed");
            for (int i = 0; i < 36; i++) s.inventory.setItem(i, new ItemStack(Items.STONE, 64));
            var m = s.player.containerMenu;
            m.setCarried(new ItemStack(Items.AMETHYST_SHARD, 13));
            m.getSlot(1).set(new ItemStack(Items.EMERALD, 5));
            s.player.closeContainer();
            m.removed(s.player);
            var drops = h.findEntities(net.minecraft.world.entity.EntityType.ITEM, 1, 1, 1, 3);
            int shards = 0;
            int emeralds = 0;
            for (var entity : drops) {
                if (entity.getItem().is(Items.AMETHYST_SHARD)) shards += entity.getItem().getCount();
                if (entity.getItem().is(Items.EMERALD)) emeralds += entity.getItem().getCount();
            }
            h.assertTrue(shards == 13 && emeralds == 5 && s.inventory.countItem(Items.STONE) == 36 * 64,
                    "Full inventory lost or duplicated dropped overflow");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void keepInventoryOnDeath(GameTestHelper h) {
        var rule = h.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean original = rule.get();
        rule.set(true, h.getLevel().getServer());
        try (Session s = new Session(h); Session respawn = new Session(h)) {
            s.equip(true);
            h.assertTrue(s.open(), "Open failed");
            var p = s.player;
            p.containerMenu.getSlot(1).set(new ItemStack(Items.DIAMOND, 2));
            p.containerMenu.setCarried(new ItemStack(Items.GOLD_INGOT, 5));
            p.setHealth(0);
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(p, p.damageSources().generic()));
            respawn.player.restoreFrom(p, false);
            h.assertTrue(respawn.inventory.countItem(Items.DIAMOND) == 2
                    && respawn.inventory.countItem(Items.GOLD_INGOT) == 5, "Death lost items with keepInventory");
        } finally {
            rule.set(original, h.getLevel().getServer());
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void otherContainersUntouched(GameTestHelper h) {
        try (Session s = new Session(h)) {
            var p = s.player;
            s.equip(true);
            p.openMenu(new net.minecraft.world.SimpleMenuProvider(
                    (id, inventory, owner) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory),
                    Component.literal("Test chest")));
            var chest = p.containerMenu;
            h.assertTrue(chest instanceof net.minecraft.world.inventory.ChestMenu, "Chest fixture failed");
            h.assertTrue(!s.open(), "Took over an existing container");
            NeoForge.EVENT_BUS.post(new EntityTeleportEvent.TeleportCommand(p, 8, 80, 8));
            h.assertTrue(p.containerMenu == chest, "Closed an unrelated container");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void workshopLayout(GameTestHelper h) {
        try (var s = new Session(h)) {
            s.equip(true);
            var p = s.player;
            var bag = p.getInventory();
            bag.setItem(0, new ItemStack(Items.FURNACE, 2));
            bag.setItem(9, new ItemStack(Items.STONE, 9));
            h.assertTrue(s.open(), "Equipment menu failed to open");
            var menu = (EquippedMenu) p.containerMenu;
            var pack = menu.panel.pack;
            menu.clickMenuButton(p, WorkPanel.button(1, 0));
            h.assertTrue(!pack.any() && bag.getItem(0).getCount() == 2 && bag.getItem(9).getCount() == 9,
                    "Occupied area was overwritten or charged");
            bag.setItem(9, ItemStack.EMPTY);
            for (int c = 0; c <= 6; c++) {
                menu.clickMenuButton(p, WorkPanel.button(1, c));
                h.assertTrue(pack.at(c) == Station.FURNACE, "Anchor rejected " + c);
                h.assertTrue(bag.getItem(0).getCount() == 1, "Incorrect installation cost");
                menu.clickMenuButton(p, WorkPanel.button(1, c == 6 ? 5 : c + 1));
                h.assertTrue(bag.getItem(0).getCount() == 1, "Overlap charged twice");
                for (int j = 0; j < 27; j++) {
                    boolean hidden = c <= j % 9 && j % 9 < c + 3;
                    h.assertTrue(menu.getSlot(10 + j).isActive() != hidden, "Wrong slot " + j);
                    if (hidden) menu.clicked(10 + j, 0, ClickType.PICKUP, p);
                    h.assertTrue(menu.getCarried().isEmpty(), "Clicked a covered slot");
                }
                var probe = new ItemStack(Items.DIAMOND, 7);
                var target = 9 + c;
                h.assertTrue(!bag.add(target, probe) && probe.getCount() == 7, "Indexed add in reserved slot");
                h.assertTrue(!p.inventoryMenu.getSlot(target).mayPlace(probe), "Vanilla inventory insertion");
                var wrapper = new net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper(bag);
                h.assertTrue(!wrapper.isItemValid(target, probe) && wrapper.insertItem(target, probe, false).getCount() == 7,
                        "Item handler bypassed reservation");
                int input = Workshop.index(c, 0);
                h.assertTrue(!menu.getSlot(51 + input).mayPlace(probe)
                        && menu.getSlot(51 + input).mayPlace(new ItemStack(Items.BEEF)), "Furnace input filter");
                h.assertTrue(!menu.getSlot(51 + Workshop.index(c, 5)).mayPlace(new ItemStack(Items.COOKED_BEEF)),
                        "Writable output");
                pack.setItem(input, new ItemStack(Items.BEEF));
                menu.clickMenuButton(p, WorkPanel.button(WorkPanel.REMOVE, c));
                h.assertTrue(pack.at(c) == Station.FURNACE && pack.getItem(input).is(Items.BEEF),
                        "Nonempty machine was removed");
                pack.setItem(input, ItemStack.EMPTY);
                menu.clickMenuButton(p, WorkPanel.button(WorkPanel.REMOVE, c));
                h.assertTrue(pack.at(c) == Station.NONE && bag.getItem(0).getCount() == 2,
                        "Removal did not refund exactly one block");
                for (int i = 9; i < 36; i++) h.assertTrue(bag.getItem(i).isEmpty(), "Unexpected shift");
            }
            menu.clickMenuButton(p, WorkPanel.button(1, 0));
            for (int i = 0; i < 36; i++) {
                if (!Workshop.reserved(bag, i)) bag.setItem(i, new ItemStack(Items.STONE, 64));
            }
            h.assertTrue(bag.getFreeSlot() == -1, "Reserved space counted as free");
            var found = new ItemStack(Items.DIAMOND);
            h.assertTrue(!bag.add(found) && found.getCount() == 1, "Filled a reserved cell on pickup");
            menu.clickMenuButton(p, WorkPanel.button(WorkPanel.REMOVE, 0));
            h.assertTrue(bag.getItem(9).is(Items.FURNACE) && !pack.any(), "Refund in freed cell missing");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void workshopProcessing(GameTestHelper h) {
        try (var s = new Session(h)) {
            s.wear(PocketGrid.INTERMEDIATE.get());
            var p = s.player;
            var bag = p.getInventory();
            bag.setItem(0, new ItemStack(Items.FURNACE));
            bag.setItem(1, new ItemStack(Items.BREWING_STAND));
            bag.setItem(2, new ItemStack(Items.GRINDSTONE));
            bag.setItem(7, new ItemStack(Items.DIAMOND, 11));
            h.assertTrue(s.open(), "Equipment menu failed to open");
            var m = (EquippedMenu) p.containerMenu;
            for (int i = 0; i < 3; i++) m.clickMenuButton(p, WorkPanel.button(i == 2 ? 12 : i + 1, i * 3));
            var pack = m.panel.pack;
            h.assertTrue(pack.at(0) == Station.FURNACE && pack.at(3) == Station.BREWER
                         && pack.at(6) == Station.GRINDSTONE, "Cannot install three stations");
            pack.setItem(Workshop.index(0, 0), new ItemStack(Items.BEEF));
            pack.setItem(Workshop.index(0, 6), new ItemStack(Items.COAL));
            pack.setItem(Workshop.index(3, 0), new ItemStack(Items.BLAZE_POWDER));
            pack.setItem(Workshop.index(3, 1), new ItemStack(Items.NETHER_WART));
            for (int i = 6; i < 9; i++) {
                pack.setItem(Workshop.index(3, i), PotionContents.createItemStack(Items.POTION, Potions.WATER));
            }
            int input = Workshop.index(6, 0);
            int output = Workshop.index(6, 5);
            var axe = new ItemStack(Items.IRON_AXE);
            axe.setDamageValue(150);
            pack.setItem(input, axe.copy());
            pack.setItem(Workshop.index(6,6), axe.copy());
            var sample = pack.grindPreview(bag, 6);
            h.assertTrue(pack.getItem(output).isEmpty() && sample.getDamageValue()<150 && !sample.isEmpty()
                    && pack.getItem(input).getDamageValue()==150,"Grindstone preview mutated input");
            h.assertTrue(m.clickMenuButton(p, WorkPanel.button(WorkPanel.GRIND,6))
                    && ItemStack.matches(pack.getItem(output),sample) && pack.getItem(input).isEmpty()
                    && pack.getItem(Workshop.index(6,6)).isEmpty(),"Repair failed");
            h.assertTrue(!m.clickMenuButton(p, WorkPanel.button(WorkPanel.GRIND,6)),"Duplicated output");
            p.closeContainer();
            for (int tick = 0; tick < 100; tick++) Workshop.tick(p);
            var snapshot = pack.serializeNBT(p.registryAccess());
            var restored = new Workshop();
            restored.deserializeNBT(p.registryAccess(), snapshot);
            p.setData(PocketGrid.WORKSHOP, restored);
            for (int tick = 0; tick < 110; tick++) Workshop.tick(p);
            h.assertTrue(restored.getItem(Workshop.index(0, 5)).is(Items.COOKED_BEEF),
                    "Furnace progress lost across save");
            var destination = p.getServer().getLevel(Level.NETHER);
            h.assertTrue(destination != null && s.open(), "Cannot open before travel");
            p.teleportTo(destination, 8.5, 85, 8.5, 0, 0);
            p.hasChangedDimension();
            h.assertTrue(p.level() == destination, "Travel failed");
            h.assertTrue(p.containerMenu == p.inventoryMenu, "Stale workstation menu");
            var after = p.getData(PocketGrid.WORKSHOP);
            for (int tick = 0; tick < 200; tick++) Workshop.tick(p);
            for (int i = 6; i < 9; i++) {
                var contents = after.getItem(Workshop.index(3, i)).get(DataComponents.POTION_CONTENTS);
                h.assertTrue(contents != null && contents.potion().filter(Potions.AWKWARD::equals).isPresent(),
                        "Brewing failed in bottle " + i);
            }
            h.assertTrue(ItemStack.matches(after.getItem(output),sample), "Lost repair output");
            h.assertTrue(after.getItem(Workshop.index(0, 5)).is(Items.COOKED_BEEF), "Lost furnace output");
            h.assertTrue(bag.getItem(7).is(Items.DIAMOND) && bag.getItem(7).getCount() == 11,
                    "Underlying stack changed in transit");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void externalLayoutAndWaypoint(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            var bag = s.inventory;
            s.equip(true);
            bag.setItem(0, new ItemStack(Items.FURNACE));
            bag.setItem(2, new ItemStack(Items.CLOCK));
            bag.setItem(12, new ItemStack(Items.STONE, 24));
            bag.setItem(35, new ItemStack(Items.APPLE, 5));
            h.assertTrue(s.open(), "Cannot open");
            var m = (EquippedMenu)p.containerMenu;
            m.clickMenuButton(p, WorkPanel.button(1, 0));
            var pack = m.panel.pack;
            pack.setItem(0, new ItemStack(Items.BEEF, 7));
            h.assertTrue(!m.clickMenuButton(p, 110) && bag.getItem(12).is(Items.STONE), "Retired button must be inert");
            for (int i = 0; i < 50; i++) {
                // Emulate a third party writing a packed prefix directly to the raw inventory.
                int appleSlot = i == 0 ? 35 : 12;
                int stoneSlot = i == 0 ? 12 : 13;
                ItemStack apples = bag.getItem(appleSlot), stone = bag.getItem(stoneSlot);
                bag.items.set(appleSlot, ItemStack.EMPTY);
                bag.items.set(stoneSlot, ItemStack.EMPTY);
                bag.items.set(9, apples);
                bag.items.set(10, stone);
                Workshop.tick(p);
                h.assertTrue(bag.getItem(12) == apples && bag.getItem(13) == stone
                        && pack.vacant(bag, 0) && !m.panel.conflict(0), "Raw prefix not mapped");
            }
            h.assertTrue(bag.getItem(12).is(Items.APPLE) && bag.getItem(13).getCount() == 24
                    && bag.getItem(2).is(Items.CLOCK) && pack.getItem(0).getCount() == 7, "Sort touched wrong slot");
            bag.setItem(1, new ItemStack(Items.COAL, 5));
            m.quickMoveStack(p, 38);
            h.assertTrue(bag.getItem(14).is(Items.COAL) && pack.vacant(bag, 0), "Shift into locked area");
            bag.setItem(18, new ItemStack(Items.EMERALD, 4));
            h.assertTrue(m.getSlot(19).isActive() && !m.getSlot(19).mayPlace(new ItemStack(Items.STONE))
                    && !m.getSlot(51).isActive(), "External write did not enter recovery");
            m.clicked(19, 0, ClickType.PICKUP, p);
            h.assertTrue(m.getCarried().getCount() == 4 && m.getSlot(51).isActive(), "Recovery failed");
            h.assertTrue(!m.clickMenuButton(p, WorkPanel.button(WorkPanel.REMOVE, 0)), "Removed with cursor stack");
            m.getSlot(4).set(new ItemStack(Items.OAK_LOG, 3));
            p.connection.teleport(p.getX() + 150, 85, p.getZ() + 45, 0, 0);
            h.assertTrue(p.containerMenu == p.inventoryMenu && bag.countItem(Items.EMERALD) == 4
                    && bag.countItem(Items.OAK_LOG) == 3 && pack.vacant(bag, 0), "Same-level direct warp");
            m.clicked(51, 0, ClickType.PICKUP, p);
            h.assertTrue(!m.clickMenuButton(p, WorkPanel.button(WorkPanel.REMOVE, 0)) && pack.getItem(0).getCount() == 7, "Stale actions");
            h.assertTrue(s.open(), "Reopen after warp");
            var reopened = (EquippedMenu)p.containerMenu;
            h.assertTrue(reopened.panel.pack == pack && !reopened.getSlot(10).isActive(), "Lost reservation");
            p.closeContainer();
            var chest = net.minecraft.world.inventory.ChestMenu.threeRows(75, bag);
            for (int i = 0; i < 9; i++) bag.setItem(i, new ItemStack(Items.STONE,64));
            chest.getSlot(0).set(new ItemStack(Items.BREAD, 11));
            chest.quickMoveStack(p, 0);
            h.assertTrue(bag.countItem(Items.BREAD) == 11 && pack.vacant(bag, 0), "Chest transfer");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void smithUpgrade(GameTestHelper h) {
        try (var s = new Session(h)) {
            s.wear(PocketGrid.ADVANCED.get());
            s.inventory.setItem(0, new ItemStack(Items.SMITHING_TABLE));
            h.assertTrue(s.open(), "Cannot open");
            var p = s.player;
            var menu = (EquippedMenu)p.containerMenu;
            var pack = menu.panel.pack;
            menu.clickMenuButton(p, WorkPanel.button(4, 2));
            var tool = new ItemStack(Items.DIAMOND_PICKAXE);
            tool.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
            ItemStack[] input = {new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
                                tool, new ItemStack(Items.NETHERITE_INGOT)};
            for (int i = 0; i < 3; i++) {
                var slot = menu.getSlot(51 + Workshop.index(2, i));
                h.assertTrue(slot.mayPlace(input[i]) && !slot.mayPlace(new ItemStack(Items.DIRT)), "Smith filter");
                slot.set(input[i]);
            }
            h.assertTrue(pack.smithPreview(p.level(), 2).is(Items.NETHERITE_PICKAXE) && !tool.isEmpty(), "Preview");
            h.assertTrue(menu.clickMenuButton(p, WorkPanel.button(WorkPanel.FORGE, 2)), "No smith result");
            var result = pack.getItem(Workshop.index(2, 7));
            h.assertTrue(result.is(Items.NETHERITE_PICKAXE) && result.getHoverName().getString().equals("Mine"),
                    "Smithing lost components");
            for (int i = 0; i < 3; i++) h.assertTrue(pack.getItem(Workshop.index(2, i)).isEmpty(), "Free smith");
            h.assertTrue(!menu.clickMenuButton(p, WorkPanel.button(WorkPanel.FORGE, 2)), "Duplicated upgrade");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void externalOrderAndNameSafety(GameTestHelper h) {
        try (var s = new Session(h)) {
            s.wear(PocketGrid.INTERMEDIATE.get());
            var p = s.player;
            var bag = s.inventory;
            bag.setItem(0, new ItemStack(Items.BREWING_STAND));
            h.assertTrue(s.open(), "Cannot open");
            var menu = (EquippedMenu)p.containerMenu;
            var pack = menu.panel.pack;
            h.assertTrue(menu.clickMenuButton(p, WorkPanel.button(2, 2)), "Mount");
            pack.setItem(Workshop.index(2, 0), new ItemStack(Items.BLAZE_POWDER, 3));
            // Use the ordinary slot and click contract used by external sorters.
            var free = menu.slots.stream().filter(slot -> slot.container == bag
                    && slot.getContainerSlot() >= 9 && slot.getContainerSlot() < 36
                    && slot.isActive() && slot.mayPlace(new ItemStack(Items.STONE))).toList();
            h.assertTrue(free.size() == 18, "An occupied cell was advertised to a client");
            for (int i = 0; i < 5; i++) {
                var stack = new ItemStack(Items.STONE, i + 1);
                stack.set(DataComponents.CUSTOM_NAME, Component.literal("stack" + i));
                free.get(i).set(stack);
            }
            menu.clicked(free.get(0).index, 0, ClickType.PICKUP, p);
            menu.clicked(free.get(4).index, 0, ClickType.PICKUP, p);
            menu.clicked(free.get(0).index, 0, ClickType.PICKUP, p);
            Workshop.tick(p);
            h.assertTrue(menu.getCarried().isEmpty() && bag.getItem(9).getCount() == 5
                    && bag.getItem(16).getCount() == 1, "External swaps changed order");
            var order = free.stream().limit(5).map(slot -> slot.getItem()).toList();
            for (int i = 0; i < 5; i++) free.get(i).set(ItemStack.EMPTY);
            for (int i = 0; i < 5; i++) bag.items.set(9 + i, order.get(i));
            Workshop.tick(p);
            for (int i = 0; i < 5; i++)
                h.assertTrue(free.get(i).getItem() == order.get(i), "External order changed");
            h.assertTrue(pack.getItem(Workshop.index(2, 0)).getCount() == 3, "Device stack changed");
            for (int i = 0; i < 5; i++) free.get(i).set(ItemStack.EMPTY);
            for (int i = 0; i < 5; i++) bag.items.set(9 + i, order.get(i));
            bag.getItem(11).set(DataComponents.CUSTOM_NAME, Component.literal("changed"));
            Workshop.tick(p);
            h.assertTrue(menu.panel.conflict(2) && bag.getItem(11).getHoverName().getString().equals("changed")
                    && !menu.getSlot(12).mayPlace(new ItemStack(Items.STONE)), "Unverified write moved");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void unequipRefundsOnce(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            var bag = s.inventory;
            s.wear(PocketGrid.ADVANCED.get());
            for (int i = 0; i < 9; i++) bag.setItem(i, new ItemStack(Items.APPLE, 64));
            bag.setItem(0, new ItemStack(Items.FURNACE));
            bag.setItem(1, new ItemStack(Items.BREWING_STAND));
            bag.setItem(2, new ItemStack(Items.SMITHING_TABLE));
            h.assertTrue(s.open(), "Open");
            var m = (EquippedMenu)p.containerMenu;
            m.clickMenuButton(p, WorkPanel.button(1, 0));
            m.clickMenuButton(p, WorkPanel.button(2, 3));
            m.clickMenuButton(p, WorkPanel.button(4, 6));
            var pack = m.panel.pack;
            pack.setItem(0, new ItemStack(Items.BEEF, 15));
            pack.setItem(18, new ItemStack(Items.COAL, 9));
            pack.setItem(11, new ItemStack(Items.COOKED_BEEF, 2));
            pack.setItem(4, new ItemStack(Items.NETHER_WART, 3));
            pack.setItem(22, PotionContents.createItemStack(Items.POTION, Potions.WATER));
            var tool = new ItemStack(Items.DIAMOND_PICKAXE);
            tool.set(DataComponents.CUSTOM_NAME, Component.literal("keep-me"));
            pack.setItem(7, tool);
            for (int i = 0; i < 3; i++) bag.setItem(i, new ItemStack(Items.APPLE, 64));
            s.equip(false);
            Workshop.tick(p);
            Workshop.tick(p);
            h.assertTrue(p.containerMenu == p.inventoryMenu && !pack.any() && pack.isEmpty(), "Still locked");
            for (int i = 9; i < 36; i++) h.assertTrue(!Workshop.reserved(bag, i), "Reservation retained");
            s.equip(true);
            Workshop.tick(p);
            h.assertTrue(!pack.any() && bag.countItem(Items.FURNACE) == 1
                    && bag.countItem(Items.BREWING_STAND) == 1 && bag.countItem(Items.SMITHING_TABLE) == 1
                    && bag.countItem(Items.BEEF) == 15 && bag.countItem(Items.COAL) == 9
                    && bag.countItem(Items.COOKED_BEEF) == 2 && bag.countItem(Items.NETHER_WART) == 3
                    && bag.countItem(Items.POTION) == 1 && bag.getItem(16).getHoverName().getString().equals("keep-me")
                    && bag.countItem(Items.APPLE) == 576, "Refund or component mismatch");
        }
        h.succeed();
    }
    @GameTest(template = "test_room")
    public static void levelsAndRecipes(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            var basic = PocketGrid.BASIC.get();
            var mid = PocketGrid.INTERMEDIATE.get();
            var high = PocketGrid.ADVANCED.get();
            var levels = List.of(basic, mid, high);
            for (int n = 0; n < 3; n++) {
                s.wear(levels.get(n));
                h.assertTrue(s.open(), "Cannot open tier " + n);
                var m = (EquippedMenu)p.containerMenu;
                h.assertTrue(m.slots.size() == 78 + 18 * n && m.getSlot(37).y == 142 + 18 * n,
                        "Wrong storage count or hotbar " + n);
                if (n < 2) {
                    s.inventory.setItem(2, new ItemStack(Items.SMITHING_TABLE));
                    h.assertTrue(!m.clickMenuButton(p, WorkPanel.button(4, 0)), "Early smithing access");
                    if (n == 0) {
                        s.inventory.setItem(3, new ItemStack(Items.GRINDSTONE));
                        h.assertTrue(!m.clickMenuButton(p, WorkPanel.button(12, 0)), "Early grindstone access");
                    }
                    var l = Items.LEATHER; var i = Items.IRON_INGOT; var c = Items.CHEST;
                    var g = Items.GOLD_INGOT; var d = Items.DIAMOND;
                    var ingredients = n == 0 ? List.of(l,i,l,c,basic,c,l,i,l) :
                            List.of(g,Items.AMETHYST_SHARD,g,d,mid,d,g,Items.SMITHING_TABLE,g);
                    for (int j = 0; j < 9; j++) m.getSlot(j+1).set(new ItemStack(ingredients.get(j)));
                    h.assertTrue(m.getSlot(0).getItem().is(levels.get(n+1)), "Upgrade recipe " + n);
                    m.clicked(0, 0, ClickType.PICKUP, p);
                    h.assertTrue(m.getCarried().is(levels.get(n+1)) && !m.getSlot(5).hasItem(), "Upgrade cost");
                }
                p.closeContainer();
            }
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void sortOnlyRealStorage(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            var inv = s.inventory;
            s.wear(PocketGrid.ADVANCED.get());
            h.assertTrue(s.open(), "Cannot open");
            var m = (EquippedMenu)p.containerMenu;
            var pack = m.panel.pack;
            pack.extra.setItem(1, new ItemStack(Items.FURNACE));
            h.assertTrue(m.clickMenuButton(p, WorkPanel.button(1, 0)), "Install from extra");
            pack.setItem(0, new ItemStack(Items.BEEF, 9));
            m.getSlot(1).set(new ItemStack(Items.STRING));
            inv.setItem(0, new ItemStack(Items.CLOCK));
            inv.setItem(35, new ItemStack(Items.STONE, 45));
            pack.extra.setItem(17, new ItemStack(Items.STONE, 21));
            pack.extra.setItem(16, new ItemStack(Items.APPLE, 3));
            var special = new ItemStack(Items.APPLE, 4);
            special.set(DataComponents.CUSTOM_NAME, Component.literal("unique"));
            pack.extra.setItem(15, special);
            m.setCarried(new ItemStack(Items.DIAMOND));
            h.assertTrue(!m.clickMenuButton(p, WorkPanel.SORT), "Sorted with cursor");
            m.setCarried(ItemStack.EMPTY);
            for (int i = 0; i < 50; i++) h.assertTrue(m.clickMenuButton(p, WorkPanel.SORT), "Sort rejected");
            h.assertTrue(inv.getItem(12).is(Items.APPLE) && inv.countItem(Items.APPLE) == 7
                    && inv.countItem(Items.STONE) == 66 && inv.getItem(14).getCount() == 64
                    && inv.getItem(15).getCount() == 2 && pack.extra.isEmpty(), "Sort merge failed");
            h.assertTrue((ItemStack.matches(inv.getItem(12), special) || ItemStack.matches(inv.getItem(13), special))
                    && pack.getItem(0).getCount() == 9 && pack.vacant(inv,0)
                    && inv.getItem(0).is(Items.CLOCK) && m.getSlot(1).getItem().is(Items.STRING), "Wrong area sorted");
            p.closeContainer();
            h.assertTrue(!m.clickMenuButton(p, WorkPanel.SORT), "Stale sort accepted");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void extraStorageLifecycle(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            var inv = s.inventory;
            s.wear(PocketGrid.ADVANCED.get());
            h.assertTrue(s.open(), "Open");
            var m = (EquippedMenu)p.containerMenu;
            var pack = m.panel.pack;
            for (int i = 0; i < 36; i++) inv.setItem(i,new ItemStack(Items.STONE,64));
            var a = new ItemStack(Items.DIAMOND,17);
            h.assertTrue(inv.add(a) && a.isEmpty() && pack.extra.getItem(0).getCount()==17,"Overflow pickup failed");
            var named = new ItemStack(Items.LEATHER,3);
            named.set(DataComponents.CUSTOM_NAME,Component.literal("carry"));
            m.getSlot(95).set(named);
            p.closeContainer();
            inv.clearContent();
            var saved = pack.serializeNBT(p.registryAccess());
            var loaded = new Workshop();
            loaded.deserializeNBT(p.registryAccess(), saved);
            p.setData(PocketGrid.WORKSHOP,loaded);
            Workshop.tick(p);
            h.assertTrue(s.open() && ItemStack.matches(p.containerMenu.getSlot(95).getItem(),named), "Wrong saved slot");
            s.wear(PocketGrid.INTERMEDIATE.get());
            h.assertTrue(!p.containerMenu.stillValid(p), "Window survived change");
            Workshop.tick(p);
            h.assertTrue(loaded.extra.getItem(17).isEmpty() && loaded.extra.getItem(0).getCount()==17
                    && ItemStack.matches(inv.getItem(9),named), "Downgrade lost stacks");
            s.equip(false);
            Workshop.tick(p);
            Workshop.tick(p);
            h.assertTrue(loaded.extra.isEmpty() && inv.countItem(Items.DIAMOND)==17 && inv.countItem(Items.LEATHER)==3,
                    "Uninstall lost or duplicated storage");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void specializedFurnaces(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            var bag = s.inventory;
            s.equip(true);
            bag.setItem(0,new ItemStack(Items.SMOKER));
            bag.setItem(1,new ItemStack(Items.BLAST_FURNACE));
            bag.setItem(2,new ItemStack(Items.ANVIL));
            h.assertTrue(s.open(), "Open basic");
            h.assertTrue(!p.containerMenu.clickMenuButton(p, WorkPanel.button(5,0)), "Early smoker");
            p.closeContainer();
            s.wear(PocketGrid.INTERMEDIATE.get());
            h.assertTrue(s.open(), "Open middle");
            var m = (EquippedMenu)p.containerMenu;
            var pack = m.panel.pack;
            h.assertTrue(m.clickMenuButton(p, WorkPanel.button(5,0)) && m.clickMenuButton(p, WorkPanel.button(6,3))
                    && !m.clickMenuButton(p, WorkPanel.button(7,6)), "Tier permissions");
            var food = m.getSlot(WorkPanel.FIRST_SLOT);
            var ore = m.getSlot(WorkPanel.FIRST_SLOT+3);
            var beef = new ItemStack(Items.BEEF,9);
            var iron = new ItemStack(Items.RAW_IRON,9);
            h.assertTrue(food.mayPlace(beef) && !food.mayPlace(iron) && ore.mayPlace(iron)
                    && !ore.mayPlace(beef) && !ore.mayPlace(new ItemStack(Items.COBBLESTONE)), "Wrong filter");
            food.set(beef);
            ore.set(iron);
            pack.setItem(18,new ItemStack(Items.COAL));
            pack.setItem(21,new ItemStack(Items.COAL));
            for(int i=0;i<99;i++) Workshop.tick(p);
            h.assertTrue(pack.getItem(11).isEmpty() && pack.getItem(14).isEmpty(), "Cooked early");
            Workshop.tick(p);
            h.assertTrue(pack.getItem(11).is(Items.COOKED_BEEF) && pack.getItem(14).is(Items.IRON_INGOT), "Cook time");
            for(int i=0;i<800;i++) Workshop.tick(p);
            h.assertTrue(pack.getItem(11).getCount()==8 && pack.getItem(14).getCount()==8
                    && food.getItem().getCount()==1 && ore.getItem().getCount()==1, "Fuel efficiency");
            s.equip(true);
            Workshop.tick(p);
            h.assertTrue(!pack.any() && bag.countItem(Items.SMOKER)==1 && bag.countItem(Items.BLAST_FURNACE)==1
                    && bag.countItem(Items.COOKED_BEEF)==8 && bag.countItem(Items.IRON_INGOT)==8,"Downgrade refunds");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void anvilRepairAndRename(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            s.wear(PocketGrid.ADVANCED.get());
            s.inventory.setItem(0,new ItemStack(Items.ANVIL));
            h.assertTrue(s.open(), "Open");
            var m = (EquippedMenu)p.containerMenu;
            var pack = m.panel.pack;
            h.assertTrue(m.clickMenuButton(p, WorkPanel.button(7,6)), "Mount anvil");
            var pick = new ItemStack(Items.IRON_PICKAXE);
            pick.setDamageValue(60);
            pack.setItem(6,pick);
            var right = m.getSlot(WorkPanel.FIRST_SLOT+8);
            h.assertTrue(!right.mayPlace(new ItemStack(Items.DIRT)) && right.mayPlace(new ItemStack(Items.IRON_INGOT)),
                    "Invalid donor filter");
            right.set(new ItemStack(Items.IRON_INGOT,4));
            int out = Workshop.index(6,7);
            var quote = AnvilAction.preview(s.inventory, pick, right.getItem(), "Pocket");
            h.assertTrue(quote.cost()==2 && quote.materials()==1 && pick.getDamageValue()==60, "Preview or cost");
            var action = new AnvilAction(m.containerId,m.getStateId(),6,true,"Pocket");
            h.assertTrue(!action.apply(p) && pack.getItem(6)==pick && right.getItem().getCount()==4,"Free repair");
            p.giveExperienceLevels(20);
            h.assertTrue(!new AnvilAction(m.containerId,m.getStateId()+1,6,true,"stale").apply(p),"Stale revision");
            h.assertTrue(!new AnvilAction(m.containerId,m.getStateId(),6,true,"x".repeat(51)).apply(p),"Long name");
            h.assertTrue(action.apply(p) && !action.apply(p) && p.experienceLevel==18 && pack.getItem(6).isEmpty()
                    && right.getItem().getCount()==3 && pack.getItem(out).getDamageValue()==0
                    && pack.getItem(out).getHoverName().getString().equals("Pocket"),"Commit mismatch");
            pack.setItem(6,pack.removeItemNoUpdate(out));
            right.set(ItemStack.EMPTY);
            h.assertTrue(new AnvilAction(m.containerId,m.getStateId(),6,true,"").apply(p)
                    && !pack.getItem(out).has(DataComponents.CUSTOM_NAME) && p.experienceLevel==16,"Name removal and prior-work penalty");
            h.assertTrue(!m.getSlot(WorkPanel.FIRST_SLOT+out).mayPlace(new ItemStack(Items.APPLE)),"Output insert");
            p.closeContainer();
            h.assertTrue(!action.apply(p),"Accepted closed window");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void anvilWearsAndBreaks(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            s.wear(PocketGrid.ADVANCED.get());
            s.inventory.setItem(0,new ItemStack(Items.CHIPPED_ANVIL));
            h.assertTrue(s.open(), "Open");
            var m = (EquippedMenu)p.containerMenu;
            var pack = m.panel.pack;
            h.assertTrue(m.clickMenuButton(p, WorkPanel.button(7,0)) && pack.at(0)==Station.CHIPPED,"Wear on install");
            java.util.function.Consumer<net.neoforged.neoforge.event.entity.player.AnvilRepairEvent> wear =
                    e -> { if (e.getEntity()==p) e.setBreakChance(1.0F); };
            NeoForge.EVENT_BUS.addListener(wear);
            try {
                p.giveExperienceLevels(12);
                pack.setItem(0,new ItemStack(Items.APPLE,2));
                h.assertTrue(new AnvilAction(m.containerId,m.getStateId(),0,true,"One").apply(p)
                        && pack.at(0)==Station.DAMAGED,"Wear did not advance");
                var restored = new Workshop();
                restored.deserializeNBT(p.registryAccess(), pack.serializeNBT(p.registryAccess()));
                h.assertTrue(restored.at(0)==Station.DAMAGED,"Wear not saved");
                pack.setItem(0,pack.removeItemNoUpdate(Workshop.index(0,7)));
                h.assertTrue(new AnvilAction(m.containerId,m.getStateId(),0,true,"Two").apply(p)
                        && !pack.any() && pack.isEmpty() && s.inventory.countItem(Items.APPLE)==2
                        && s.inventory.countItem(Items.DAMAGED_ANVIL)==0 && !Workshop.reserved(s.inventory,9),
                        "Broken station lost output or duplicated block");
            } finally {
                NeoForge.EVENT_BUS.unregister(wear);
            }
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void ultimateAndStorage(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            var advanced = PocketGrid.ADVANCED.get();
            var ultimate = PocketGrid.ULTIMATE.get();
            s.wear(advanced);
            s.inventory.setItem(0,new ItemStack(Items.SMITHING_TABLE));
            h.assertTrue(s.open(),"Open");
            var m = (EquippedMenu)p.containerMenu;
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(4,0)), "Smith");
            var named = new ItemStack(advanced);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("my pack"));
            var inputs = List.of(new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), named,
                    new ItemStack(Items.NETHERITE_INGOT));
            for(int i=0;i<3;i++) {
                var slot = m.getSlot(51+i);
                h.assertTrue(slot.mayPlace(inputs.get(i)),"Wrong upgrade slot");
                slot.set(inputs.get(i));
            }
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(WorkPanel.FORGE,0)), "Upgrade recipe");
            var pack = m.panel.pack;
            var output = pack.removeItemNoUpdate(Workshop.index(0,7));
            h.assertTrue(output.is(ultimate) && "my pack".equals(output.getHoverName().getString())
                    && pack.emptyArea(0),"Upgrade did not consume or preserve name");
            p.closeContainer();
            s.wear(ultimate);
            h.assertTrue(s.open(), "Cannot open ultimate");
            var u = (EquippedMenu)p.containerMenu;
            h.assertTrue(u.slots.size()==132 && u.getSlot(37).y==196 && p.inventoryMenu.slots.size()==46,
                    "Incorrect ultimate layout");
            for (var station: Station.values()) h.assertTrue(m.panel.tier.allows(station)==u.panel.tier.allows(station),
                    "Ultimate changed permissions");
            u.getSlot(104).set(new ItemStack(Items.EMERALD,33));
            pack.extra.setItem(17,new ItemStack(Items.DIAMOND,16));
            var restored = new Workshop();
            restored.deserializeNBT(p.registryAccess(),pack.serializeNBT(p.registryAccess()));
            h.assertTrue(restored.extra.getItem(26).getCount()==33,"Last slot not persisted");
            s.wear(advanced);
            Workshop.tick(p);
            h.assertTrue(s.inventory.countItem(Items.EMERALD)==33 && pack.extra.getItem(17).getCount()==16
                    && pack.extra.getItem(26).isEmpty() && pack.at(0)==Station.SMITH,"Downgrade refund");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void portableEnchantments(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            s.wear(PocketGrid.INTERMEDIATE.get());
            s.inventory.setItem(0,new ItemStack(Items.ENCHANTING_TABLE));
            h.assertTrue(s.open() && !p.containerMenu.clickMenuButton(p,WorkPanel.button(10,3)),"Early table");
            p.closeContainer();
            s.wear(PocketGrid.ADVANCED.get());
            h.assertTrue(s.open(),"Open");
            var m = (EquippedMenu)p.containerMenu;
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(10,3)),"Mount table");
            var item = m.getSlot(54); var lapis = m.getSlot(55); var shelves = m.getSlot(56);
            h.assertTrue(item.mayPlace(new ItemStack(Items.BOOK)) && !item.mayPlace(new ItemStack(Items.DIRT))
                    && !lapis.mayPlace(new ItemStack(Items.DIAMOND)) && !shelves.mayPlace(new ItemStack(Items.BOOK))
                    && shelves.getMaxStackSize()==15 && item.getMaxStackSize()==1,"Input filters");
            item.set(new ItemStack(Items.BOOK));
            h.assertTrue(m.panel.offer(3,2,0)<30,"Unpowered level 30");
            var remaining = shelves.safeInsert(new ItemStack(Items.BOOKSHELF,20));
            h.assertTrue(remaining.getCount()==5 && shelves.getItem().getCount()==15,"Bookshelf limit");
            int cost=m.panel.offer(3,2,0);
            h.assertTrue(cost==30 && m.panel.offer(3,2,1)>0 && m.panel.offer(3,2,2)>0,"Missing level 30");
            int action=WorkPanel.button(WorkPanel.ENCHANT+2,3);
            lapis.set(new ItemStack(Items.LAPIS_LAZULI,5));
            p.setExperienceLevels(29);
            h.assertTrue(!m.clickMenuButton(p,action) && lapis.getItem().getCount()==5,"Insufficient level");
            p.setExperienceLevels(30);
            lapis.set(new ItemStack(Items.LAPIS_LAZULI,2));
            h.assertTrue(!m.clickMenuButton(p,action) && p.experienceLevel==30,"Insufficient lapis");
            lapis.set(new ItemStack(Items.LAPIS_LAZULI,5));
            h.assertTrue(m.clickMenuButton(p,action) && !m.clickMenuButton(p,action)
                    && item.getItem().is(Items.ENCHANTED_BOOK) && p.experienceLevel==27 && lapis.getItem().getCount()==2
                    && shelves.getItem().getCount()==15,"Payment or duplicate");
            s.equip(false);
            Workshop.tick(p);
            h.assertTrue(s.inventory.countItem(Items.BOOKSHELF)==15 && s.inventory.countItem(Items.ENCHANTED_BOOK)==1
                    && s.inventory.countItem(Items.LAPIS_LAZULI)==2 && s.inventory.countItem(Items.ENCHANTING_TABLE)==1,
                    "Missing enchantment refunds");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void allAnchors(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            var inv = s.inventory;
            int tested = 0;
            for (var module : List.of(PocketGrid.BASIC.get(),PocketGrid.INTERMEDIATE.get(),
                    PocketGrid.ADVANCED.get(),PocketGrid.ULTIMATE.get())) {
                s.wear(module);
                inv.setItem(0,new ItemStack(Items.FURNACE,2));
                h.assertTrue(s.open(),"Cannot open");
                var m = (EquippedMenu)p.containerMenu;
                var pack = m.panel.pack;
                int rows = 3 + tested;
                h.assertTrue(m.panel.tier.rows()==rows,"Row count");
                for (int c = 0; c < 28; c++) {
                    boolean fits = c/7 + 3 <= rows;
                    boolean ok = m.clickMenuButton(p,WorkPanel.button(1,c));
                    h.assertTrue(ok==fits,"Wrong tier or bounds at "+c);
                    if (!fits) continue;
                    for (int cell = 0; cell < rows*9; cell++) {
                        boolean covered = cell/9>=c/7 && cell/9<c/7+3 && cell%9>=c%7 && cell%9<c%7+3;
                        var storage = m.getSlot(cell<27 ? 10+cell : EquippedMenu.EXTRA+cell-27);
                        var device = m.getSlot(cell<27 ? 51+cell : EquippedMenu.EXTRA+m.panel.tier.slots+cell-27);
                        h.assertTrue(storage.isActive()!=covered && storage.mayPlace(new ItemStack(Items.APPLE))!=covered,
                                "Reservation mismatch "+cell+" at "+c);
                        if (cell < 27) h.assertTrue(Workshop.reserved(inv,9+cell)==covered,"Vanilla reservation");
                        h.assertTrue(device.isActive()==(cell==Workshop.index(c,0)||cell==Workshop.index(c,5)
                                ||cell==Workshop.index(c,6)),"Wrong port "+cell+" at "+c);
                    }
                    if (c>=7) h.assertTrue(!m.clickMenuButton(p,WorkPanel.button(1,c-7)),"Vertical overlap");
                    h.assertTrue(m.clickMenuButton(p, WorkPanel.button(WorkPanel.REMOVE,c))
                            && !pack.any() && inv.getItem(0).getCount()==2,"Uninstall cost "+c);
                }
                p.closeContainer();
                tested++;
            }
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void sixDevices(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p = s.player;
            s.wear(PocketGrid.ULTIMATE.get());
            s.inventory.setItem(0,new ItemStack(Items.FURNACE,6));
            h.assertTrue(s.open(),"Open");
            var m = (EquippedMenu)p.containerMenu;
            var pack = m.panel.pack;
            pack.extra.setItem(26,new ItemStack(Items.DIAMOND));
            h.assertTrue(!m.clickMenuButton(p,WorkPanel.button(1,27)),"Occupied extension");
            pack.extra.setItem(26,ItemStack.EMPTY);
            for (int c : new int[]{0,3,6,21,24,27}) {
                h.assertTrue(m.clickMenuButton(p,WorkPanel.button(1,c)),"Mount "+c);
                pack.setItem(Workshop.index(c,0),new ItemStack(Items.BEEF,c+1));
                pack.setItem(Workshop.index(c,6),new ItemStack(Items.COAL,2));
            }
            for (int i=0;i<9;i++) s.inventory.setItem(i,new ItemStack(Items.STONE,64));
            var probe = new ItemStack(Items.DIAMOND,3);
            h.assertTrue(!s.inventory.add(probe) && probe.getCount()==3 && pack.extra.isEmpty(),"Overflow into machine");
            h.assertTrue(m.clickMenuButton(p,WorkPanel.SORT) && pack.extra.isEmpty(),"Sort into machine");
            for(int t=0;t<100;t++) Workshop.tick(p);
            p.closeContainer();
            var loaded = new Workshop();
            loaded.deserializeNBT(p.registryAccess(),pack.serializeNBT(p.registryAccess()));
            p.setData(PocketGrid.WORKSHOP,loaded);
            for(int t=0;t<100;t++) Workshop.tick(p);
            for(int c : new int[]{0,3,6,21,24,27})
                h.assertTrue(loaded.at(c)==Station.FURNACE && loaded.getItem(Workshop.index(c,5)).is(Items.COOKED_BEEF)
                        && loaded.getItem(Workshop.index(c,0)).getCount()==c,"Crossed devices "+c);
            h.assertTrue(s.open(),"Reopen");
            h.assertTrue(p.containerMenu.clickMenuButton(p,WorkPanel.button(WorkPanel.REMOVE,24))==false,"Nonempty removal");
            s.inventory.clearContent();
            s.wear(PocketGrid.ADVANCED.get());
            Workshop.tick(p);
            h.assertTrue(loaded.at(0)==Station.FURNACE && loaded.at(21)==Station.NONE && loaded.at(27)==Station.NONE
                    && s.inventory.countItem(Items.FURNACE)==3 && loaded.getItem(0).isEmpty(),"Resize");
            s.equip(false);
            Workshop.tick(p);
            h.assertTrue(!loaded.any() && loaded.isEmpty() && loaded.extra.isEmpty()
                    && s.inventory.countItem(Items.FURNACE)==6 && s.inventory.countItem(Items.BEEF)==81
                    && s.inventory.countItem(Items.COOKED_BEEF)==6 && s.inventory.countItem(Items.COAL)==6,"Refund total");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void legacyCutterRefund(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p=s.player;
            s.wear(PocketGrid.INTERMEDIATE.get());
            var old = new Workshop();
            var named = new ItemStack(Items.STONE,11);
            named.set(DataComponents.CUSTOM_NAME,Component.literal("remain"));
            old.setItem(Workshop.index(0,3),named);
            old.setItem(Workshop.index(0,5),new ItemStack(Items.STONE_SLAB,6));
            old.setItem(Workshop.index(4,0),new ItemStack(Items.IRON_ORE,4));
            old.extra.setItem(7,new ItemStack(Items.EMERALD,15));
            var nbt=old.serializeNBT(p.registryAccess());
            var bay=new net.minecraft.nbt.CompoundTag();
            bay.putInt("Type",3);
            nbt.put("Bay0",bay);
            var furnace=new net.minecraft.nbt.CompoundTag();
            furnace.putInt("Type",1);
            nbt.put("Bay4",furnace);
            var pack = new Workshop();
            pack.deserializeNBT(p.registryAccess(),nbt);
            p.setData(PocketGrid.WORKSHOP,pack);
            Workshop.tick(p);
            Workshop.tick(p);
            h.assertTrue(pack.at(0)==Station.NONE && pack.at(4)==Station.FURNACE
                    && pack.extra.getItem(7).getCount()==15 && pack.getItem(4).getCount()==4,"Damaged surrounding data");
            h.assertTrue(s.inventory.countItem(Items.STONECUTTER)==1 && s.inventory.countItem(Items.GRINDSTONE)==0
                    && ItemStack.matches(named,s.inventory.getItem(18))
                    && s.inventory.countItem(Items.STONE_SLAB)==6,"Loss or duplicate in legacy refund");
            h.assertTrue(s.open() && !p.containerMenu.clickMenuButton(p,WorkPanel.button(3,0)), "Legacy mounting");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void grindstoneCurses(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p=s.player;
            s.wear(PocketGrid.INTERMEDIATE.get());
            s.inventory.setItem(1,new ItemStack(Items.GRINDSTONE));
            h.assertTrue(s.open(),"Open");
            var m=(EquippedMenu)p.containerMenu;
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(12,9)),"Mount crossing row boundary");
            var pack=m.panel.pack;
            var reg=p.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
            var curse=reg.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.VANISHING_CURSE);
            var efficiency=reg.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY);
            var stack=new ItemStack(Items.DIAMOND_PICKAXE);
            stack.enchant(curse,1);
            stack.enchant(efficiency,3);
            var port=m.getSlot(51+11);
            h.assertTrue(!port.mayPlace(new ItemStack(Items.DIRT)) && port.mayPlace(stack),"Bad grind filter");
            port.set(stack);
            int action=WorkPanel.button(WorkPanel.GRIND,9);
            h.assertTrue(m.clickMenuButton(p,action),"Disenchant rejected");
            var out=pack.getItem(Workshop.index(9,5));
            h.assertTrue(out.is(Items.DIAMOND_PICKAXE) && out.getEnchantments().getLevel(curse)==1
                    && out.getEnchantments().getLevel(efficiency)==0,"Curse lost or normal enchant retained");
            var book=new ItemStack(Items.ENCHANTED_BOOK);
            book.enchant(efficiency,2);
            port.set(book);
            h.assertTrue(!m.clickMenuButton(p,action) && port.hasItem(),"Overwrote output");
            pack.removeItemNoUpdate(Workshop.index(9,5));
            h.assertTrue(m.clickMenuButton(p,action) && pack.getItem(Workshop.index(9,5)).is(Items.BOOK)
                    && !port.hasItem() && !m.clickMenuButton(p,action),"Book conversion");
        }
        h.succeed();
    }

    @GameTest(template = "test_room")
    public static void expandedChestTransfer(GameTestHelper h) {
        try (var s = new Session(h)) {
            var p=s.player;
            var inv=s.inventory;
            var box=p.getEnderChestInventory();
            h.assertTrue(!(net.minecraft.world.inventory.ChestMenu.threeRows(31,inv,box) instanceof ExpandedChestMenu),
                    "Unequipped chest changed");
            s.wear(PocketGrid.ULTIMATE.get());
            inv.setItem(0,new ItemStack(Items.FURNACE,2));
            h.assertTrue(s.open(),"Open");
            var m=(EquippedMenu)p.containerMenu;
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(1,9))
                    && m.clickMenuButton(p,WorkPanel.button(1,27)),"Install");
            var pack=m.panel.pack;
            pack.setItem(Workshop.index(27,0),new ItemStack(Items.BEEF,20));
            pack.setItem(Workshop.index(27,5),new ItemStack(Items.COOKED_BEEF,11));
            p.closeContainer();
            for (int cell=0;cell<54;cell++) {
                if (pack.covering(cell)>=0 || cell==48) continue;
                if (cell<27) inv.setItem(cell+9,new ItemStack(Items.DIRT,64));
                else pack.extra.setItem(cell-27,new ItemStack(Items.DIRT,64));
            }
            for (int i=0;i<9;i++) inv.setItem(i,new ItemStack(Items.DIRT,64));
            for (int rows : new int[]{3,6}) {
                var a = new net.minecraft.world.SimpleContainer(27);
                var b = new net.minecraft.world.SimpleContainer(27);
                var both = new net.minecraft.world.CompoundContainer(a,b);
                p.openMenu(new net.minecraft.world.SimpleMenuProvider((id,bag,owner) ->
                        rows==3 ? net.minecraft.world.inventory.ChestMenu.threeRows(id,bag,box)
                                : net.minecraft.world.inventory.ChestMenu.sixRows(id,bag,both),
                        Component.literal("test")));
                var chest=(ExpandedChestMenu)p.containerMenu;
                int n=rows*9;
                var container=chest.getContainer();
                container.setItem(n-1,new ItemStack(Items.BEEF,15));
                h.assertTrue(chest.slots.size()==n+117 && chest.getSlot(n+36+21).isActive()
                        && !chest.getSlot(n+36+26).isActive(),"Inventory size or activity");
                chest.quickMoveStack(p,n-1);
                h.assertTrue(container.getItem(n-1).isEmpty() && pack.extra.getItem(21).getCount()==15
                        && pack.getItem(Workshop.index(27,0)).getCount()==20,"Merged into station");
                chest.quickMoveStack(p,n+36+21);
                h.assertTrue(container.getItem(0).getCount()==15 && pack.extra.getItem(21).isEmpty(),"Export extra");
                if (rows==6) {
                    h.assertTrue(a.countItem(Items.BEEF)==15 && b.isEmpty(),"Compound order");
                    chest.quickMoveStack(p,n+63+Workshop.index(27,5));
                    h.assertTrue(a.countItem(Items.COOKED_BEEF)==11 && pack.getItem(Workshop.index(27,5)).isEmpty(),"Machine shift");
                }
                chest.setCarried(new ItemStack(Items.DIAMOND,4));
                chest.clicked(n+36+26,0,ClickType.PICKUP,p);
                h.assertTrue(chest.getCarried().getCount()==4 && pack.extra.getItem(26).isEmpty(),"Hidden chest slot");
                chest.setCarried(ItemStack.EMPTY);
                p.closeContainer();
                h.assertTrue(chest.quickMoveStack(p,0).isEmpty() && container.countItem(Items.BEEF)==15,"Stale chest");
            }
        }
        h.succeed();
    }

    @GameTest(template="test_room")
    public static void movingAndLocks(GameTestHelper h){
        try(var s=new Session(h)){
            var p=s.player;
            s.wear(PocketGrid.ULTIMATE.get());
            s.inventory.setItem(0,new ItemStack(Items.FURNACE));
            h.assertTrue(s.open(),"Open");
            var m=(EquippedMenu)p.containerMenu;
            var w=m.panel.pack;
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(1,0)),"Mount");
            w.setItem(0,new ItemStack(Items.IRON_ORE,3));
            w.setItem(18,new ItemStack(Items.COAL,2));
            for(int i=0;i<40;i++)Workshop.tick(p);
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(74,0)),"Enable refill");
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(40,8)),"Overlapping move");
            h.assertTrue(w.getItem(10).getCount()==3 && w.getItem(28).getCount()==1 &&
                w.progress(8)==20 && w.energy(8)>0 && w.flags(8)==2 && w.at(0)==Station.NONE,"Lost state");
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(69,26)),"Lock last cell");
            h.assertTrue(!m.clickMenuButton(p,WorkPanel.button(48,27)) && w.at(8)==Station.FURNACE,"Moved onto lock");
            w.extra.setItem(26,new ItemStack(Items.EMERALD,11));
            h.assertTrue(m.clickMenuButton(p,WorkPanel.SORT)&&w.extra.getItem(26).getCount()==11,"Lock ignored by sort");
            var copy=new Workshop();
            copy.deserializeNBT(p.registryAccess(),w.serializeNBT(p.registryAccess()));
            h.assertTrue(copy.locked(53)&&copy.flags(8)==2&&copy.progress(8)==20,"Missing saved state");
            w.extra.setItem(26,ItemStack.EMPTY);
            m.clickMenuButton(p,WorkPanel.button(69,26));
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(48,27)),"Move to expansion");
            for(int i=0;i<160;i++)Workshop.tick(p);
            h.assertTrue(w.getItem(Workshop.index(27,5)).is(Items.IRON_INGOT),"Progress lost");
        }
        h.succeed();
    }

    @GameTest(template="test_room")
    public static void overflowRecovery(GameTestHelper h){
        try(var s=new Session(h)){
            var p=s.player;
            s.wear(PocketGrid.ULTIMATE.get());
            var w=p.getData(PocketGrid.WORKSHOP);
            w.extra.setItem(26,new ItemStack(Items.DIAMOND,19));
            for(int i=0;i<36;i++)s.inventory.setItem(i,new ItemStack(Items.COBBLESTONE,64));
            s.equip(false);Workshop.tick(p);
            var tag=w.serializeNBT(p.registryAccess());
            h.assertTrue(w.extra.isEmpty()&&tag.getList("Recovery",10).size()==1,"Lost overflow");
            var copy=new Workshop();
            copy.deserializeNBT(p.registryAccess(),tag);p.setData(PocketGrid.WORKSHOP,copy);
            s.inventory.setItem(12,ItemStack.EMPTY);s.equip(true);
            h.assertTrue(s.open(),"Reopen");
            for(int i=0;i<2;i++)p.containerMenu.clickMenuButton(p,WorkPanel.button(72,0));
            h.assertTrue(s.inventory.countItem(Items.DIAMOND)==19 &&
                    copy.serializeNBT(p.registryAccess()).getList("Recovery",10).isEmpty(),"Duplicate claim");
        }
        h.succeed();
    }

    @GameTest(template="test_room")
    public static void enderCursorContinuity(GameTestHelper h){
        try(var s=new Session(h)){
            var p=s.player;
            s.wear(PocketGrid.ADVANCED.get());
            s.inventory.setItem(0,new ItemStack(Items.ENDER_CHEST));
            h.assertTrue(s.open() && p.containerMenu.clickMenuButton(p,WorkPanel.button(135,0)),"Mount ender");
            int count=s.clientCloses;
            for(int n=0;n<6;n++){
                var bag=p.containerMenu;
                h.assertTrue(bag.clickMenuButton(p,WorkPanel.button(25,0)) && p.containerMenu instanceof ExpandedChestMenu
                        && s.clientCloses==count,"Intermediate close on opening");
                var chest=p.containerMenu;
                h.assertTrue(chest.clickMenuButton(p,n%2==0?WorkPanel.button(25,0):ExpandedChestMenu.BACK)
                        && p.containerMenu instanceof EquippedMenu && p.containerMenu!=bag
                        && s.clientCloses==count,"Intermediate close on return");
                h.assertTrue(!chest.clickMenuButton(p,ExpandedChestMenu.BACK),"Stale return");
            }
            p.closeContainer();
            h.assertTrue(s.clientCloses==count+1 && p.containerMenu==p.inventoryMenu,"Normal close suppressed");
        }
        h.succeed();
    }

    @GameTest(template="test_room")
    public static void creativeWorkshop(GameTestHelper h){
        var tab=net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.get(PocketGrid.id("workshop"));
        h.assertTrue(tab!=null && tab.getIconItem().is(PocketGrid.ULTIMATE.get()),"Creative tab icon");
        tab.buildContents(new net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters(
                h.getLevel().enabledFeatures(),true,h.getLevel().registryAccess()));
        var items=tab.getDisplayItems().stream().map(ItemStack::getItem).toList();
        h.assertTrue(items.subList(0,4).equals(java.util.List.of(PocketGrid.BASIC.get(),PocketGrid.INTERMEDIATE.get(),
                PocketGrid.ADVANCED.get(),PocketGrid.ULTIMATE.get())),"Expansion order");
        h.assertTrue(items.contains(Items.ENDER_CHEST)&&items.contains(Items.BEACON)
                &&items.stream().distinct().count()==items.size(),"Device list");
        if(net.neoforged.fml.ModList.get().isLoaded("pocketcrusher"))
            h.assertTrue(items.contains(Items.PISTON),"Addon missing");
        h.succeed();
    }

    @GameTest(template="test_room")
    public static void utilityMenus(GameTestHelper h){
        var blocks=new net.minecraft.world.item.Item[]{Items.STONECUTTER,Items.CARTOGRAPHY_TABLE,Items.LOOM,Items.ENDER_CHEST};
        Class<?>[] menus={net.minecraft.world.inventory.StonecutterMenu.class,net.minecraft.world.inventory.CartographyTableMenu.class,
                net.minecraft.world.inventory.LoomMenu.class,net.minecraft.world.inventory.ChestMenu.class};
        for(int i=0;i<4;i++)try(var s=new Session(h)){
            var p=s.player;s.wear(PocketGrid.ADVANCED.get());
            s.inventory.setItem(0,new ItemStack(blocks[i]));
            h.assertTrue(s.open(),"Open");
            var m=(EquippedMenu)p.containerMenu;
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(132+i,0)),"Install "+i);
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(25,0))&&menus[i].isInstance(p.containerMenu)
                    &&p.containerMenu.stillValid(p),"Menu "+i);
            if(i==3){
                var ender=(ExpandedChestMenu)p.containerMenu;
                h.assertTrue(ender.portableEnder(),"Portable ender chest flag");
                ender.setCarried(new ItemStack(Items.STICK));
                h.assertTrue(!ender.clickMenuButton(p,ExpandedChestMenu.BACK)&&p.containerMenu==ender
                        &&ender.getCarried().is(Items.STICK),"Cursor protection");
                ender.setCarried(ItemStack.EMPTY);
                p.getEnderChestInventory().setItem(1,new ItemStack(Items.DIAMOND,5));
                h.assertTrue(ender.clickMenuButton(p,WorkPanel.button(25,0))&&p.containerMenu instanceof EquippedMenu,"Toggle back");
                h.assertTrue(p.containerMenu.clickMenuButton(p,WorkPanel.button(25,0))&&p.containerMenu instanceof ExpandedChestMenu,"Reopen");
                h.assertTrue(p.containerMenu.clickMenuButton(p,ExpandedChestMenu.BACK)&&p.containerMenu instanceof EquippedMenu
                        &&p.getEnderChestInventory().getItem(1).getCount()==5,"Header back");
            }
            p.closeContainer();
        }
        h.succeed();
    }

    @GameTest(template="test_room")
    public static void moduleRuntime(GameTestHelper h){
        try(var s=new Session(h)){
            var p=s.player;s.wear(PocketGrid.ULTIMATE.get());
            s.inventory.setItem(0,new ItemStack(Items.BEACON));
            h.assertTrue(s.open(),"Open");
            var m=(EquippedMenu)p.containerMenu;
            var w=m.panel.pack;
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(137,0)),"Install beacon");
            w.setItem(0,new ItemStack(Items.DIAMOND));
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(24,0))&&w.getItem(0).isEmpty()
                    &&p.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED),"Beacon payment");
            if(net.neoforged.fml.ModList.get().isLoaded("pocketcrusher")){
                s.inventory.setItem(0,new ItemStack(Items.PISTON));
                h.assertTrue(m.clickMenuButton(p,WorkPanel.button(1101,3))&&w.code(3)==1001,"Install crusher");
                w.setItem(Workshop.index(3,3),new ItemStack(Items.COBBLESTONE,2));
                for(int i=0;i<100;i++)Workshop.tick(p);
                h.assertTrue(m.clickMenuButton(p,WorkPanel.button(28,3)),"Pause");
                h.assertTrue(m.clickMenuButton(p,WorkPanel.button(43,27)),"Move crusher");
                p.closeContainer();
                var copy=new Workshop();copy.deserializeNBT(p.registryAccess(),w.serializeNBT(p.registryAccess()));
                p.setData(PocketGrid.WORKSHOP,copy);
                for(int i=0;i<220;i++)Workshop.tick(p);
                h.assertTrue(copy.code(27)==1001&&copy.getItem(Workshop.index(27,5)).isEmpty(),"Pause persisted");
                h.assertTrue(s.open()&&p.containerMenu.clickMenuButton(p,WorkPanel.button(28,27)),"Resume");
                for(int i=0;i<100;i++)Workshop.tick(p);
                var result=copy.getItem(Workshop.index(27,5));
                h.assertTrue(result.is(Items.GRAVEL)&&result.getCount()==1&&copy.getItem(Workshop.index(27,3)).getCount()==1,"Recipe state");
            }
        }
        h.succeed();
    }

    @GameTest(template="test_room")
    public static void modulePlans(GameTestHelper h){
        try(var s=new Session(h)){
            var p=s.player;s.wear(PocketGrid.ULTIMATE.get());
            s.inventory.setItem(0,new ItemStack(Items.JUKEBOX));
            h.assertTrue(s.open(),"Open");
            var m=(EquippedMenu)p.containerMenu;
            var w=m.panel.pack;
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(136,0))&&w.code(0)==36,"Module installation");
            var slot=m.getSlot(51);
            h.assertTrue(slot.isActive()&&slot.mayPlace(new ItemStack(Items.MUSIC_DISC_CAT))&&!slot.mayPlace(new ItemStack(Items.STICK)),"Module filtering");
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(70,1)),"Save layout");
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(40,27)),"Move module");
            w.setItem(Workshop.index(27,0),new ItemStack(Items.MUSIC_DISC_CAT));
            h.assertTrue(!m.clickMenuButton(p,WorkPanel.button(71,1))&&w.code(27)==36,"Overwrote disc");
            w.setItem(Workshop.index(27,0),ItemStack.EMPTY);
            var copy=new Workshop();copy.deserializeNBT(p.registryAccess(),w.serializeNBT(p.registryAccess()));
            h.assertTrue(copy.code(27)==36,"Module not persisted");
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(71,1))&&w.code(0)==36&&w.code(27)==0&&
                s.inventory.countItem(Items.JUKEBOX)==0,"Plan cost");
        }
        h.succeed();
    }

    @GameTest(template="test_room")
    public static void bucketsAndAutomation(GameTestHelper h){
        try(var s=new Session(h)){
            var p=s.player;s.equip(true);
            s.inventory.setItem(0,new ItemStack(Items.FURNACE));h.assertTrue(s.open(),"Open");
            var m=(EquippedMenu)p.containerMenu;var w=m.panel.pack;
            h.assertTrue(m.clickMenuButton(p,WorkPanel.button(1,0)),"Mount");
            var bucket=new ItemStack(Items.BUCKET,16);
            h.assertTrue(m.getSlot(69).getMaxStackSize(bucket)==1,"Bucket limit");
            w.setItem(0,new ItemStack(Items.WET_SPONGE));
            s.inventory.setItem(12,new ItemStack(Items.COAL,4));
            s.inventory.setItem(13,new ItemStack(Items.WET_SPONGE,2));
            for(int op:new int[]{73,74,75})m.clickMenuButton(p,WorkPanel.button(op,0));
            p.tickCount=20;Workshop.tick(p);
            h.assertTrue(w.getItem(0).getCount()==3&&s.inventory.countItem(Items.COAL)==3,"Automatic inputs");
            w.setItem(18,bucket);
            for(int i=0;i<200;i++)Workshop.tick(p);
            h.assertTrue(w.getItem(18).getCount()==16 && s.inventory.countItem(Items.SPONGE)==1,"Lost bucket stack or output");
        }
        h.succeed();
    }
}
