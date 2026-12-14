package io.github.yiyetang555.pocketgrid.client;

import io.github.yiyetang555.pocketgrid.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import static io.github.yiyetang555.pocketgrid.client.StationRenderer.label;

/** All drafts belong to one screen. The server only receives a confirmed operation. */
final class AnvilView {
    private final Inventory bag;
    private final WorkPanel panel;
    private final Draft[] drafts = new Draft[Workshop.ANCHORS];
    private EditBox editor;
    private int editing = -1;
    private record Draft(ItemStack left, ItemStack right, String name, AnvilAction.Quote quote) {}

    AnvilView(Inventory bag, WorkPanel panel) {
        this.bag = bag;
        this.panel = panel;
    }

    boolean editing() { return editor != null; }

    private Draft calculate(ItemStack left, ItemStack right, String name) {
        return new Draft(left.copy(), right.copy(), name, AnvilAction.preview(bag, left, right, name));
    }

    AnvilAction.Quote quote(int c) {
        var left = panel.pack.getItem(Workshop.index(c, 0));
        var right = panel.pack.getItem(Workshop.index(c, 2));
        var current = drafts[c];
        if (current == null || !ItemStack.matches(left, current.left)) {
            drafts[c] = calculate(left, right, null);
            if (c == editing) close(false);
        } else if (!ItemStack.matches(right, current.right)) {
            drafts[c] = calculate(left, right, current.name);
        }
        return drafts[c].quote;
    }

    boolean click(Font font, int c, int x, int y) {
        var menu = bag.player.containerMenu;
        var view = ExtraView.view(menu);
        if (!menu.getCarried().isEmpty() || (!(menu instanceof WorkshopMenu) && view==null)) return false;
        if (x < 18 && y >= 18 && y < 36) {
            quote(c);
            var d = drafts[c];
            if (!d.left.isEmpty()) {
                editing = c;
                editor = new EditBox(font, 11, 99, 154, 15, label("rename"));
                editor.setMaxLength(AnvilMenu.MAX_NAME_LENGTH);
                editor.setValue(d.name != null ? d.name : d.left.has(DataComponents.CUSTOM_NAME)
                        ? d.left.getHoverName().getString() : "");
                editor.setHint(d.left.getItem().getDescription());
                editor.setFocused(true);
                editor.setHighlightPos(0);
            }
            return true;
        }
        if (x >= 36 && y >= 36) {
            if (quote(c).ready(bag.player.experienceLevel) && panel.pack.getItem(Workshop.index(c, 7)).isEmpty()) {
                var name = drafts[c].name;
                if(view!=null && !ExtraView.begin(menu))return true;
                if(view!=null) PacketDistributor.sendToServer(new ExtraView.Click(menu.containerId,view.token(),menu.getStateId(),c,name==null?3:4,name==null?"":name));
                else PacketDistributor.sendToServer(new AnvilAction(menu.containerId, menu.getStateId(), c,
                        name != null, name == null ? "" : name));
            }
            return true;
        }
        return false;
    }

    private void close(boolean accept) {
        if (accept && editing >= 0) {
            var d = drafts[editing];
            if (ItemStack.matches(panel.pack.getItem(Workshop.index(editing, 0)), d.left))
                drafts[editing] = calculate(d.left, d.right, editor.getValue());
        }
        editing = -1;
        editor = null;
    }

    void type(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) close(false);
        else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) close(true);
        else editor.keyPressed(key, scan, mods);
    }

    void character(char chr, int mods) { editor.charTyped(chr, mods); }

    void editClick(double x, double y, int button) {
        if (button != 0) close(false);
        else if (x >= 11 && x < 165 && y >= 116 && y < 134) close(x < 88);
        else if (editor.isMouseOver(x,y)) editor.mouseClicked(x, y, button);
        else close(false);
    }

    void drawEditor(GuiGraphics g, Font font, int x, int y) {
        g.fill(7,83,169,137,0xff272727);
        g.drawCenteredString(font, label("rename_title"),88,87,0xfff5da94);
        editor.render(g,x,y,0);
        for (int i = 0; i < 2; i++) {
            int u = 11 + i * 78;
            boolean hover = x >= u && x < u + 76 && y >= 116 && y < 134;
            g.fill(u,116,u+76,134,hover ? 0xff5679a5 : 0xff626262);
            g.renderOutline(u,116,76,18,hover ? 0xffffffff : 0xff909090);
            g.drawCenteredString(font, label(i == 0 ? "save_name" : "cancel"), u + 38,121,0xffffffff);
        }
    }
}

