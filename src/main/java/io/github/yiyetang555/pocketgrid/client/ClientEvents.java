package io.github.yiyetang555.pocketgrid.client;

import io.github.yiyetang555.pocketgrid.PocketGrid;
import io.github.yiyetang555.pocketgrid.OpenInventory;
import io.github.yiyetang555.pocketgrid.Expansion;
import io.github.yiyetang555.pocketgrid.ExpandedChestMenu;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;
import io.github.yiyetang555.pocketgrid.Workshop;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@Mod(value = PocketGrid.ID, dist = Dist.CLIENT)
public final class ClientEvents {
    static final KeyMapping SORT = new KeyMapping("key.pocketgrid.sort", KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.pocketgrid");

    public ClientEvents(IEventBus bus) {
        bus.addListener((RegisterKeyMappingsEvent event) -> event.register(SORT));
        bus.addListener((RegisterMenuScreensEvent event) -> {
            event.register(PocketGrid.EQUIPPED.get(), EquippedScreen::new);
            for (var type : ExpandedChestMenu.types()) event.register(type.get(), ExpandedChestScreen::new);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ClientEvents::opening);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ExtraPanel::render);
        NeoForge.EVENT_BUS.addListener(ExtraPanel::close);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ExtraPanel::key);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ExtraPanel::character);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ExtraPanel::press);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ExtraPanel::release);
        NeoForge.EVENT_BUS.addListener((ContainerScreenEvent.Render.Foreground e) -> {
            var screen = e.getContainerScreen();
            var player = Minecraft.getInstance().player;
            if (screen instanceof EquippedScreen || screen instanceof ExpandedChestScreen || player == null || !player.hasData(PocketGrid.WORKSHOP)) return;
            for (var slot : screen.getMenu().slots) {
                if (slot.container == player.getInventory() && slot.isActive() && !slot.hasItem()
                        && Workshop.reserved(player.getInventory(), slot.getContainerSlot())) {
                    StationRenderer.lock(e.getGuiGraphics(), slot.x, slot.y);
                }
            }
        });
        NeoForge.EVENT_BUS.addListener((ItemTooltipEvent event) -> {
            var tier = Expansion.of(event.getItemStack());
            if (tier != Expansion.NONE) {
                event.getToolTip().add(Component.translatable("pocketgrid.tier." + tier.code)
                        .withStyle(tier == Expansion.ULTIMATE ? ChatFormatting.LIGHT_PURPLE : tier == Expansion.ADVANCED ? ChatFormatting.AQUA :
                                tier == Expansion.INTERMEDIATE ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
                event.getToolTip().add(Component.translatable("pocketgrid.use").withStyle(ChatFormatting.GRAY));
                event.getToolTip().add(Component.translatable("pocketgrid.unequip").withStyle(ChatFormatting.GOLD));
                event.getToolTip().add(Component.translatable("pocketgrid.shift").withStyle(ChatFormatting.DARK_AQUA));
            }
        });
    }

    private static void opening(ScreenEvent.Opening event) {
        // Never take over creative, another mod's screen, or a return from Curios.
        if (event.getCurrentScreen() != null || event.getNewScreen() == null
                || event.getNewScreen().getClass() != InventoryScreen.class || Screen.hasShiftDown()) return;
        var player = Minecraft.getInstance().player;
        if (player == null || !player.isAlive() || player.isSpectator() || player.isCreative()
                || player.containerMenu != player.inventoryMenu || !player.inventoryMenu.getCarried().isEmpty()
                || !player.inventoryMenu.getCraftSlots().isEmpty() || !PocketGrid.equipped(player)) return;

        event.setNewScreen(new WaitingScreen());
    }

    /** No clickable slots until the server supplies the real window ID. */
    private static final class WaitingScreen extends Screen {
        private int ticks;

        WaitingScreen() {
            super(Component.translatable("pocketgrid.opening"));
        }

        @Override
        public void added() {
            var player = Minecraft.getInstance().player;
            if (player != null) {
                PacketDistributor.sendToServer(new OpenInventory(player.level().dimension().location()));
            }
        }

        @Override
        public void tick() {
            var player = minecraft.player;
            if (player == null || !player.isAlive()) {
                minecraft.setScreen(null);
            } else if (++ticks >= 40 && player.containerMenu == player.inventoryMenu) {
                // Curios state can have changed in flight. Return to a normal inventory on rejection.
                minecraft.setScreen(new InventoryScreen(player));
            }
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (ticks >= 5) {
                renderTransparentBackground(graphics);
                graphics.drawCenteredString(font, title, width / 2, height / 2 - 5, 0xFFFFFF);
            }
        }
    }
}


