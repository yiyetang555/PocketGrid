package io.github.yiyetang555.heatdial;

import io.github.yiyetang555.pocketgrid.Station;
import io.github.yiyetang555.pocketgrid.api.client.PocketGridPanels;
import io.github.yiyetang555.pocketgrid.api.client.PocketGridPanels.View;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

@Mod(value = "heatdial", dist = Dist.CLIENT)
public final class HeatDial {
    public HeatDial() {
        for (Station host : new Station[]{Station.FURNACE, Station.SMOKER, Station.BLAST}) {
            PocketGridPanels.register(ResourceLocation.fromNamespaceAndPath("heatdial","meter_" + host.code),
                                      host, Meter::new);
        }
    }

    private static final class Meter implements PocketGridPanels.Page {
        private boolean fuel;
        private int value(View view) { return fuel ? view.energy() : view.progress(); }

        @Override public void draw(View view, GuiGraphics g, Font font, int mx, int my, boolean active) {
            g.fill(0,0,54,54,0xff26303b);
            int color = fuel ? 0xffffab54 : 0xff75ebd4;
            g.drawString(font, Component.literal(fuel ? "FUEL" : "COOK"),20,5,color,false);
            for (int i=0;i<10;i++) {
                int y=45-4*i;
                g.fill(21,y,33,y+3,i*10<value(view) ? color : 0xff465464);
            }
            g.drawString(font,Component.literal(Integer.toString(value(view))),35,40,color,false);
        }

        @Override public void click(View view,int x,int y) { fuel = !fuel; }
        @Override public Component hint(View view,int x,int y) {
            return Component.literal((fuel ? "Fuel " : "Cook ") + value(view) + "%  ·  Click ⇄  ·  Alt + click ↩");
        }
    }
}
