package io.github.yiyetang555.pocketgrid.client;

import io.github.yiyetang555.pocketgrid.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import java.util.function.IntConsumer;

/** Pixel transforms shared by the inventory and chest. All inputs are grid-relative. */
final class StationGrid {
    private static final float SCALE = 48F / 54F;
    final WorkPanel panel;
    final StationRenderer renderer;

    StationGrid(Inventory bag, WorkPanel panel) {
        this.panel = panel;
        renderer = new StationRenderer(bag,panel);
    }

    boolean contains(int x, int y) { return x>=0 && y>=0 && x<162 && y<panel.tier.rows()*18; }
    int covering(int x, int y) { return contains(x,y) ? panel.pack.covering(y/18*9+x/18) : -1; }
    static int x(int c) { return c%7*18; }
    static int y(int c) { return c/7*18; }
    private static int local(int pixel) { return Math.floorDiv((pixel - 3) * 9, 8); }

    void inset(GuiGraphics g, Slot slot) {
        int i = slot.getContainerSlot(), c = panel.pack.covering(i);
        int dx = 2*(1 - (i%9 - c%7)), dy = 2*(1 - (i/9 - c/7));
        g.pose().pushPose();
        g.pose().translate(slot.x + 8 + dx, slot.y + 8 + dy, 0);
        g.pose().scale(.875F,.875F,1);
        g.pose().translate(-slot.x - 8,-slot.y - 8,0);
    }

    int hoveredAnchor(int x, int y, int w, int h) {
        if (w != 16 || h != 16) return -1;
        int c = covering(x,y);
        return c >= 0 && !panel.conflict(c) ? c : -1;
    }

    boolean hit(int c, int slotX, int slotY, double mouseX, double mouseY) {
        int u = x(c)+3+(slotX-x(c))/18*16;
        int v = y(c)+3+(slotY-y(c))/18*16;
        return mouseX>=u && mouseX<u+16 && mouseY>=v && mouseY<v+16;
    }

    void background(GuiGraphics g, Font font, int u, int v, int mx, int my, boolean active) {
        for (int c = 0; c < panel.tier.anchors(); c++) {
            if (panel.pack.at(c) == Station.NONE) continue;
            int x = u+x(c), y = v+y(c);
            if (panel.conflict(c)) {
                renderer.draw(g,font,c,x,y,mx-x,my-y,false);
                continue;
            }
            g.fill(x,y,x+54,y+54,StationRenderer.FACE);
            g.pose().pushPose();
            g.pose().translate(x+3,y+3,0);
            g.pose().scale(SCALE,SCALE,1);
            renderer.draw(g,font,c,0,0,local(mx-x),local(my-y),active && !renderer.anvil.editing());
            g.pose().popPose();
        }
    }

    void frames(GuiGraphics g, int u, int v) {
        g.pose().pushPose();
        g.pose().translate(0,0,235);
        for (int c = 0; c < panel.tier.anchors(); c++)
            if (panel.pack.at(c) != Station.NONE) renderer.frame(g,c,u+x(c),v+y(c));
        g.pose().popPose();
    }

    Component hint(int x, int y) {
        int c = covering(x,y);
        return c < 0 ? null : renderer.hint(c,local(x-x(c)),local(y-y(c)));
    }

    boolean click(Font font, int x, int y, IntConsumer send) {
        int c = covering(x,y);
        if (c < 0 || panel.conflict(c)) return false;
        int dx = local(x-x(c)), dy = local(y-y(c));
        if (dx < 0 || dx >= 54 || dy < 0 || dy >= 54) return true;
        if (renderer.pages.click(panel,c,dx,dy)) return true;
        Station device = panel.pack.at(c);
        if(device==Station.MODULE){
            int cell=dy/18*3+dx/18;
            if(panel.pack.port(Workshop.index(c,cell))!=Station.Port.UNUSED)return false;
            if(panel.pack.code(c)==37) {
                renderer.beaconClick(c,cell,send);
                return true;
            }
            if(panel.pack.code(c)==35 && cell!=4)return true;
            send.accept(WorkPanel.button(21+cell,c));
            return true;
        }
        if (device.anvil() && renderer.anvil.click(font,c,dx,dy)) return true;
        int action = switch (device) {
            case ENCHANTER -> {
                int option = StationRenderer.enchantChoice(dx,dy);
                yield option < 0 ? 0 : WorkPanel.ENCHANT + option;
            }
            case GRINDSTONE -> dx >= 18 && dy >= 36 ? WorkPanel.GRIND : 0;
            case SMITH -> dx >= 36 && dy >= 18 ? WorkPanel.FORGE : 0;
            default -> 0;
        };
        if (action == 0) return false;
        send.accept(WorkPanel.button(action,c));
        return true;
    }
}
