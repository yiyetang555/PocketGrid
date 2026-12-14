package dev.pocketexample;

import io.github.yiyetang555.pocketgrid.api.client.MachineFaces;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

@Mod(value="pocketcrusher",dist=Dist.CLIENT)
public final class CrusherClient implements MachineFaces.Face {
    public CrusherClient(){ MachineFaces.register(Crusher.ID,this); }
    public void draw(MachineFaces.View v,GuiGraphics g,Font f,int x,int y,boolean active){
        g.fill(0,0,54,54,0xff393e43);
        g.renderFakeItem(new ItemStack(Items.PISTON),19,1);
        g.fill(19,25,35,29,0xff1e2428);
        g.fill(19,25,19+16*v.meter(0)/100,29,0xff6bddcc);
        boolean hover=active && x>=18 && x<36 && y>=36 && y<54;
        g.fill(19,37,35,53,hover?0xff81969c:0xff566870);
        g.drawCenteredString(f,v.meter(1)==0?"II":">",27,41,0xffffffff);
    }
    public Component hint(MachineFaces.View v,int cell){
        if(cell==3)return Items.COBBLESTONE.getDescription();
        if(cell==5)return Items.GRAVEL.getDescription();
        return Component.literal(v.meter(0)+"%  "+(v.meter(1)==0?"II":">"));
    }
}
