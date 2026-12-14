package io.github.yiyetang555.pocketgrid.client;

import io.github.yiyetang555.pocketgrid.ExpandedChestMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** Keep the storage grid contiguous, including on a large chest at high GUI scale. */
final class ExpandedChestScreen extends AbstractContainerScreen<ExpandedChestMenu> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    private final StationGrid grid;
    private final int chestHeight, bagHeight;
    private int bagX, bagY, chestY;
    private boolean beside, compact, consumed;

    ExpandedChestScreen(ExpandedChestMenu menu, Inventory inventory, Component title) {
        super(menu,inventory,title);
        grid = new StationGrid(inventory,menu.workPanel());
        chestHeight = menu.getRowCount()*18;
        bagHeight = menu.workPanel().tier.rows()*18;
    }

    @Override protected void init() {
        int normal = 60 + chestHeight + bagHeight;
        beside = normal > height && width >= 352;
        compact = normal > height && !beside;
        imageWidth = beside ? 352 : 176;
        imageHeight = beside ? Math.max(24+chestHeight,46+bagHeight)
                : compact ? chestHeight + bagHeight + 24 : normal;
        chestY = compact ? 0 : 17;
        bagX = beside ? 183 : 7;
        bagY = beside ? 17 : chestHeight + (compact ? 1 : 30);
        inventoryLabelX = bagX + 1;
        inventoryLabelY = bagY - 11;
        menu.arrange(7,chestY,bagX,bagY);
        super.init();
        if (!compact) {
            var back = addRenderableWidget(net.minecraft.client.gui.components.Button.builder(
                    Component.translatable("pocketgrid.panel.back"), button -> {
                        if (minecraft.gameMode!=null && minecraft.player!=null && minecraft.player.containerMenu==menu
                                && menu.portableEnder() && menu.getCarried().isEmpty() && !grid.renderer.anvil.editing())
                            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,ExpandedChestMenu.BACK);
                    }).bounds(leftPos+112,topPos+3,56,13).build());
            back.visible = menu.portableEnder();
            backButton = back;
        }
    }
    private net.minecraft.client.gui.components.Button backButton;
    @Override protected void containerTick() {
        super.containerTick();
        if(backButton!=null){
            backButton.visible=menu.portableEnder();
            backButton.active=menu.getCarried().isEmpty() && !grid.renderer.anvil.editing();
        }
    }

    @Override public void render(GuiGraphics g, int x, int y, float dt) {
        super.render(g,x,y,dt);
        if (grid.renderer.anvil.editing()) return;
        Component tip = menu.getCarried().isEmpty() ? grid.hint(x-leftPos-bagX,y-topPos-bagY) : null;
        if (tip == null) renderTooltip(g,x,y);
        else g.renderTooltip(font,tip,x,y);
    }

    @Override protected void renderBg(GuiGraphics g, float dt, int mx, int my) {
        int u = leftPos, v = topPos;
        if (compact) {
            g.fill(u,v,u+176,v+imageHeight,0xffc6c6c6);
            g.blit(TEXTURE,u,v,0,17,176,chestHeight);
            g.fill(u+7,v+chestHeight,u+169,v+chestHeight+1,0xff353535);
            g.blit(TEXTURE,u,v+bagY,0,17,176,bagHeight);
            g.blit(TEXTURE,u,v+bagY+bagHeight,0,193,176,23);
        } else if (beside) {
            g.blit(TEXTURE,u,v,0,0,176,17+chestHeight);
            g.blit(TEXTURE,u,v+17+chestHeight,0,215,176,7);
            g.blit(TEXTURE,u+176,v,0,0,176,17+bagHeight);
            g.blit(TEXTURE,u+176,v+17+bagHeight,0,193,176,29);
        } else {
            g.blit(TEXTURE,u,v,0,0,176,17+chestHeight);
            g.blit(TEXTURE,u,v+17+chestHeight,0,126,176,13);
            g.blit(TEXTURE,u,v+bagY,0,17,176,bagHeight);
            g.blit(TEXTURE,u,v+bagY+bagHeight,0,193,176,29);
        }
        grid.background(g,font,u+bagX,v+bagY,mx,my,true);
    }

    @Override protected void renderLabels(GuiGraphics g,int mx,int my) {
        if (!compact) super.renderLabels(g,mx,my);
        grid.frames(g,bagX,bagY);
        if (grid.renderer.anvil.editing()) {
            g.pose().pushPose();
            g.pose().translate(bagX-7,bagY-83,310);
            grid.renderer.anvil.drawEditor(g,font,mx-leftPos-bagX+7,my-topPos-bagY+83);
            g.pose().popPose();
            hoveredSlot = null;
        }
    }

    @Override protected void renderSlot(GuiGraphics g,Slot slot) {
        boolean inset = slot.container == grid.panel.pack;
        if (inset) grid.inset(g,slot);
        super.renderSlot(g,slot);
        if (inset) g.pose().popPose();
    }

    @Override protected void renderSlotHighlight(GuiGraphics g,Slot slot,int x,int y,float dt) {
        if (grid.renderer.anvil.editing()) return;
        boolean inset = slot.container == grid.panel.pack;
        if (inset) grid.inset(g,slot);
        super.renderSlotHighlight(g,slot,x,y,dt);
        if (inset) g.pose().popPose();
    }

    @Override protected boolean isHovering(int x,int y,int w,int h,double mx,double my) {
        int c = grid.hoveredAnchor(x-bagX,y-bagY,w,h);
        return c < 0 ? super.isHovering(x,y,w,h,mx,my)
                : grid.hit(c,x-bagX,y-bagY,mx-leftPos-bagX,my-topPos-bagY);
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        consumed = false;
        double x = mx-leftPos-bagX, y = my-topPos-bagY;
        if (grid.renderer.anvil.editing()) {
            grid.renderer.anvil.editClick(x+7,y+83,button);
            consumed = true;
            return true;
        }
        if (button == 0 && grid.click(font,(int)Math.floor(x),(int)Math.floor(y),id -> {
            if (minecraft.gameMode != null && minecraft.player != null && minecraft.player.containerMenu == menu
                    && menu.getCarried().isEmpty()) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);
        })) {
            consumed = true;
            return true;
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        if (consumed) { consumed=false; return true; }
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean charTyped(char ch,int mods) {
        if (grid.renderer.anvil.editing()) { grid.renderer.anvil.character(ch,mods); return true; }
        return super.charTyped(ch,mods);
    }
    @Override public boolean keyPressed(int key,int scanCode,int mods) {
        if (grid.renderer.anvil.editing()) { grid.renderer.anvil.type(key,scanCode,mods); return true; }
        return super.keyPressed(key,scanCode,mods);
    }
}
