package io.github.yiyetang555.pocketgrid.api.client;
import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
public final class MachineFaces {
    public interface View {
        ItemStack item(int cell);
        int meter(int index);
    }
    public interface Face {
        void draw(View view,GuiGraphics g,Font f,int mx,int my,boolean active);
        default Component hint(View view,int cell){return null;}
    }
    private static final java.util.Map<ResourceLocation,Face> faces=new java.util.concurrent.ConcurrentHashMap<>();
    public static void register(ResourceLocation id,Face face){
        if(faces.putIfAbsent(id,face)!=null)throw new IllegalArgumentException(id.toString());
    }
    public static Face get(ResourceLocation id){return faces.get(id);}
}
