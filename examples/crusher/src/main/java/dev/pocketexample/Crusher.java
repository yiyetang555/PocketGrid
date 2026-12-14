package dev.pocketexample;

import io.github.yiyetang555.pocketgrid.api.Machines;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.fml.common.Mod;

@Mod("pocketcrusher")
public final class Crusher implements Machines.Machine {
    static final ResourceLocation ID=ResourceLocation.fromNamespaceAndPath("pocketcrusher","crusher");
    private final Machines.Recipe recipe = new Machines.Recipe(s -> s.is(Items.COBBLESTONE),
            () -> new ItemStack(Items.GRAVEL),200);
    public Crusher(){ Machines.register(1001,ID,this); }
    public Item block(){ return Items.PISTON; }
    public int tier(){ return 2; }
    public int limit(int i){ return i==3 || i==5 ? 64 : 0; }
    public boolean accepts(int i,ItemStack stack){ return i==3 && stack.is(Items.COBBLESTONE); }
    public void tick(Machines.Context ctx){
        if(!ctx.data().getBoolean("Paused"))recipe.run(ctx,3,5);
    }
    public void click(Machines.Context ctx,int cell){
        if(cell!=7)return;
        boolean pause=!ctx.data().getBoolean("Paused");
        ctx.data().putBoolean("Paused",pause);
        ctx.meter(1,pause?1:0);
    }
}
