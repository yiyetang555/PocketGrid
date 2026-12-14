package io.github.yiyetang555.pocketgrid.client;

import io.github.yiyetang555.pocketgrid.PocketGrid;
import net.minecraft.client.gui.GuiGraphics;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ImageButton;
import io.github.yiyetang555.pocketgrid.*;
import net.minecraft.client.gui.components.Tooltip;
import static io.github.yiyetang555.pocketgrid.client.StationRenderer.label;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CraftingMenu;

/** Keep the vanilla recipe book, ghost recipes, key bindings and narrow-layout behavior. */
final class EquippedScreen extends CraftingScreen {
    private static final ResourceLocation BACKGROUND = PocketGrid.id("textures/gui/pocketgrid_inventory.png");
    private ImageButton recipeButton, curiosButton;
    private final WorkPanel panel;
    private final Inventory bag;
    private final StationRenderer renderer;
    private Button edit, sort;
    private int mode; // 0 inventory, -1 palette, positive device or remove
    private boolean consumed;
    private static final int X = 7, Y = 83;
    private final StationGrid grid;

    @Override protected void renderSlot(GuiGraphics g, net.minecraft.world.inventory.Slot slot) {
        if (slot.container != panel.pack) { super.renderSlot(g,slot); return; }
        grid.inset(g,slot);
        super.renderSlot(g,slot);
        g.pose().popPose();
    }

    @Override protected void renderSlotHighlight(GuiGraphics g, net.minecraft.world.inventory.Slot slot,
                                                  int x, int y, float dt) {
        if (mode != 0 || renderer.anvil.editing()) return;
        if (slot.container != panel.pack) { super.renderSlotHighlight(g,slot,x,y,dt); return; }
        grid.inset(g,slot);
        super.renderSlotHighlight(g,slot,x,y,dt);
        g.pose().popPose();
    }

    @Override protected boolean isHovering(int x, int y, int w, int h, double mx, double my) {
        int c = grid.hoveredAnchor(x-X, y-Y, w, h);
        if (c >= 0 && !narrow()) return grid.hit(c,x-X,y-Y,mx-leftPos-X,my-topPos-Y);
        return super.isHovering(x,y,w,h,mx,my);
    }

    EquippedScreen(CraftingMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        bag = inventory;
        panel = ((EquippedMenu) menu).panel;
        grid = new StationGrid(inventory,panel);
        renderer = grid.renderer;
        imageHeight = 166 + panel.tier.slots * 2;
    }

    @Override public void containerTick() {
        super.containerTick();
        if (menu.getSlot(0).hasItem() && menu.getSlot(1).container.isEmpty())
            menu.getSlot(0).set(net.minecraft.world.item.ItemStack.EMPTY);
    }

    @Override protected void init() {
        super.init();
        recipeButton = children().stream().filter(ImageButton.class::isInstance)
                .map(ImageButton.class::cast).findFirst().orElse(null);
        curiosButton = addRenderableWidget(new ImageButton(0, 0, 10, 10,
                top.theillusivec4.curios.client.gui.CuriosButton.SMALL, button -> {
            var player = minecraft.player;
            if (player == null || player.containerMenu != menu || !menu.getCarried().isEmpty() || mode != 0) return;
            player.closeContainer();
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new top.theillusivec4.curios.common.network.client.CPacketOpenCurios(
                            net.minecraft.world.item.ItemStack.EMPTY));
        }));
        curiosButton.setTooltip(Tooltip.create(Component.translatable("curios.name")));
        var binding = ClientEvents.SORT.getTranslatedKeyMessage();
        sort = addRenderableWidget(Button.builder(label("sort_button"), b -> send(WorkPanel.SORT))
                .size(26, 18).tooltip(Tooltip.create(label("sort", binding))).build());
        edit = addRenderableWidget(Button.builder(label("edit"), b -> {
            if(mode==0)mode=-1;else cancelMode();
            alignButtons();
        }).size(26, 18).tooltip(Tooltip.create(label("edit_hint"))).build());
        alignButtons();
    }

    private boolean narrow() {
        return width < 379 && getRecipeBookComponent().isVisible();
    }

    private void alignButtons() {
        if (mode == WorkPanel.REMOVE && !panel.pack.any()) mode = 0;
        if (recipeButton != null) recipeButton.setPosition(leftPos + 95, topPos + 61);
        curiosButton.setPosition(leftPos + 28, topPos + 10);
        curiosButton.active = mode == 0 && menu.getCarried().isEmpty();
        sort.setPosition(leftPos + 116, topPos + 61);
        sort.active = mode == 0 && menu.getCarried().isEmpty();
        edit.setPosition(leftPos + 143, topPos + 61);
        edit.active = menu.getCarried().isEmpty();
        edit.setMessage(label(mode == 0 ? "edit" : "cancel"));
    }

    private void send(int id) {
        if (minecraft.gameMode != null && minecraft.player != null && minecraft.player.containerMenu == menu
                && menu.getCarried().isEmpty()) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    private int moving=-1,settings=-1;
    private boolean drag;
    private int dragX,dragY;
    private void cancelMode(){moving=settings=-1;drag=false;mode=0;}
    private int anchor(int x, int y) {
        if (mode == 40002 || mode==WorkPanel.REMOVE) return grid.covering(x,y);
        return Math.clamp(y/18-1,0,panel.tier.rows()-3)*7 + Math.clamp(x/18-1,0,6);
    }

    private String issue(int c) {
        if(mode==40002)return c<0?"tool2":null;
        if(mode==40009)return panel.pack.movable(bag,panel.tier,moving,c)?null:"refused";
        if(mode==40007)return null;
        if (mode == WorkPanel.REMOVE) {
            if (c < 0) return "pick_remove";
            if (panel.conflict(c)) return "conflict";
            return panel.pack.emptyArea(c) ? null : "not_empty";
        }
        if(!panel.pack.unlocked(c))return "refused";
        if (!panel.pack.free(c)) return "overlap";
        if (!panel.pack.vacant(bag, c)) return "occupied";
        return panel.pack.material(bag,mode,panel.tier) < 0 ? "missing" : null;
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        consumed = false;
        if (renderer.anvil.editing()) {
            consumed = true;
            renderer.anvil.editClick(mouseX - leftPos, mouseY - topPos, button);
            return true;
        }
        if (narrow()) return super.mouseClicked(mouseX, mouseY, button);
        int x = (int)mouseX - leftPos - X, y = (int)mouseY - topPos - Y;
        if (mode != 0) {
            consumed = true;
            if(button!=0||!grid.contains(x,y))cancelMode();
            else if(settings>=0){
                if(y<50)send(WorkPanel.button(73+y/10,settings));
                cancelMode();
            }
            else if(mode==40002){
                moving=grid.covering(x,y);
                if(moving>=0){mode=40009;drag=true;dragX=x;dragY=y;}
            }
            else if(mode==40009){
                int dest=anchor(x,y);
                if(issue(dest)==null){send(WorkPanel.button(40+moving,dest));cancelMode();}
            }
            else if(mode==40007){
                int i=y/18*9+x/18;
                send(WorkPanel.button(68+i/27,i%27));
            }
            else if (mode < 0) {
                int picked = renderer.pick(x, y);
                if(picked==40000||picked==40001)renderer.cycle(picked==40000?-1:1);
                else if(picked==40003){send(WorkPanel.button(72,0));cancelMode();}
                else if(picked>=40004&&picked<=40006){
                    send(WorkPanel.button(hasShiftDown()?70:71,picked-40004));cancelMode();
                }else if(picked==40008)cancelMode();
                else if(picked>=0&&renderer.available(picked))mode=picked;
            } else {
                int c = anchor(x,y);
                if (issue(c) == null) {
                    send(WorkPanel.button(mode>=32?100+mode:mode,c));
                    if (mode != WorkPanel.REMOVE) mode = 0;
                }
            }
            return true;
        }
        if(button==1&&grid.contains(x,y)&&menu.getCarried().isEmpty()){
            int c=grid.covering(x,y),i=y/18*9+x/18;
            if(hasAltDown()&&c<0){send(WorkPanel.button(68+i/27,i%27));consumed=true;return true;}
            if(c>=0&&panel.pack.at(c).furnace()&&x-StationGrid.x(c)>=35&&y-StationGrid.y(c)<19){
                settings=c;mode=-2;consumed=true;return true;
            }
        }
        if (button >= 2 && menu.getCarried().isEmpty()
                && ClientEvents.SORT.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(button))) {
            send(WorkPanel.SORT);
            consumed = true;
            return true;
        }
        if (button == 0 && grid.click(font,x,y,this::send)) {
            consumed = true;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if(drag&&mode==40009){
            drag=false;
            int u=(int)x-leftPos-X,v=(int)y-topPos-Y;
            if((Math.abs(u-dragX)>4||Math.abs(v-dragY)>4)&&grid.contains(u,v)&&issue(anchor(u,v))==null){
                send(WorkPanel.button(40+moving,anchor(u,v)));cancelMode();
            }
        }
        if (consumed) { consumed = false; return true; }
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean charTyped(char ch, int mods) {
        if (renderer.anvil.editing()) { renderer.anvil.character(ch, mods); return true; }
        return super.charTyped(ch, mods);
    }

    @Override public boolean keyPressed(int key, int scanCode, int mods) {
        if (renderer.anvil.editing()) { renderer.anvil.type(key, scanCode, mods); return true; }
        if (mode == 0) {
            // Let text fields, the recipe book and vanilla slot shortcuts handle their own input.
            if (super.keyPressed(key, scanCode, mods)) return true;
            if (narrow() || !menu.getCarried().isEmpty()
                    || !ClientEvents.SORT.isActiveAndMatches(InputConstants.getKey(key, scanCode))) return false;
            send(WorkPanel.SORT);
            return true;
        }
        if (key == 256 || minecraft.options.keyInventory.matches(key, scanCode)) cancelMode();
        return true;
    }

    @Override public void render(GuiGraphics g, int mx, int my, float dt) {
        alignButtons();
        super.render(g, mx, my, dt);
    }

    @Override protected void renderBg(GuiGraphics g, float dt, int mx, int my) {
        g.blit(BACKGROUND, leftPos, topPos, 0, 0, imageWidth, 137);
        for (int row = 0; row < panel.tier.slots / 9; row++) {
            g.blit(BACKGROUND, leftPos, topPos + 137 + row * 18, 0, 101, imageWidth, 18);
        }
        g.blit(BACKGROUND, leftPos, topPos + 137 + panel.tier.slots * 2, 0, 137, imageWidth, 29);
        InventoryScreen.renderEntityInInventoryFollowsMouse(g,
                leftPos + 26, topPos + 8, leftPos + 75, topPos + 78,
                30, 0.0625F, mx, my, minecraft.player);
        grid.background(g,font,leftPos+X,topPos+Y,mx,my,mode==0);
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {
        if (renderer.anvil.editing()) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 310);
            renderer.anvil.drawEditor(g, font, mx - leftPos, my - topPos);
            g.pose().popPose();
            hoveredSlot = null;
            return;
        }
        if(mode>=0){
            grid.frames(g,X,Y);
            for(int i=0;i<panel.tier.rows()*9;i++)if(panel.pack.locked(i)){
                int a=X+i%9*18,b=Y+i/9*18;
                g.renderOutline(a,b,18,18,0xff40ced3);
                g.fill(a+1,b+1,a+5,b+5,0xff40ced3);
            }
        }
        if (mode == 0) return;
        int x = mx - leftPos - X, y = my - topPos - Y;
        g.pose().pushPose();
        g.pose().translate(0, 0, 310);
        if(settings>=0){
            for(int i=0;i<5;i++){
                boolean on=(panel.pack.flags(settings)&(1<<i))!=0;
                g.fill(X,Y+i*10,X+162,Y+i*10+10,y/10==i?0xff4a5962:0xff303337);
                g.drawString(font,label("auto"+i),X+3,Y+1+10*i,0xffffffff,false);
                g.drawString(font,on?"ON":"OFF",X+140,Y+1+10*i,on?0xff86efaa:0xffe39988,false);
            }
        }else if(mode==40007){
            if(grid.contains(x,y))g.renderOutline(X+x/18*18,Y+y/18*18,18,18,0xff3eefff);
        }else if (mode < 0) renderer.palette(g, font, X, Y, x, y);
        else if (grid.contains(x, y)) {
            int c = anchor(x,y);
            if (c >= 0) {
                int u = X + StationGrid.x(c), v = Y + StationGrid.y(c);
                boolean ok = issue(c) == null;
                g.fill(u, v, u + 54, v + 54, ok ? 0x5042ef78 : 0x60ff4444);
                g.renderOutline(u, v, 54, 54, ok ? 0xff54ff82 : 0xffff4545);
                if (ok && mode < 40000 && mode != WorkPanel.REMOVE) {
                    g.renderFakeItem(Workshop.block(mode).getDefaultInstance(),u+19,v+19);
                }
            }
        }
        g.pose().popPose();
        hoveredSlot = null;
    }

    @Override protected void renderTooltip(GuiGraphics g, int mx, int my) {
        if (narrow() || renderer.anvil.editing()) return;
        int x = mx - leftPos - X, y = my - topPos - Y;
        if (!grid.contains(x, y)) {
            if (mode == 0) super.renderTooltip(g, mx, my);
            return;
        }
        Component tip = null;
        if(settings>=0)return;
        if(mode==40007)tip=label("tool7");
        else if (mode < 0) tip = renderer.paletteHint(x, y);
        else if (mode > 0) {
            String problem = issue(anchor(x,y));
            if (mode == WorkPanel.REMOVE && (problem == null || "pick_remove".equals(problem)))
                tip = label(problem == null ? "refund" : "remaining", panel.pack.installedCount());
            else tip = label(problem == null ? "place" : problem);
            // Keep all nine cells visible while choosing a location.
            int w = Math.min(font.width(tip), width-16);
            if (font.width(tip) <= w) {
                int tx = Math.clamp(leftPos + 88 - w / 2,8,width-w-8);
                int ty = Math.max(4,topPos - 15);
                g.pose().pushPose();
                g.pose().translate(0,0,580);
                g.fill(tx-5,ty-3,tx+w+5,ty+11,0xf0191919);
                g.renderOutline(tx-5,ty-3,w+10,14,problem == null ? 0xffbfa064 : 0xffb15741);
                g.drawString(font,tip,tx,ty,0xffffffff,true);
                g.pose().popPose();
                return;
            }
        } else {
            if (menu.getCarried().isEmpty()) tip = grid.hint(x,y);
        }
        if (tip == null) { if (mode==0) super.renderTooltip(g, mx, my); }
        else {
            g.pose().pushPose();
            g.pose().translate(0, 0, 250);
            g.renderTooltip(font, tip, mx, my);
            g.pose().popPose();
        }
    }
}

