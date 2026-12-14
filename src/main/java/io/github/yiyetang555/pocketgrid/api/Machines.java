package io.github.yiyetang555.pocketgrid.api;
import java.util.*;
import java.util.function.*;
import net.minecraft.world.item.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
public final class Machines {
    public static final int VERSION=2;
    private Machines(){}
    public interface Context {
        ServerPlayer player();
        int anchor();
        int limit(int cell);
        ItemStack get(int cell);
        void set(int cell,ItemStack item);
        CompoundTag data();
        void meter(int index,int value);
    }
    public interface Machine {
        Item block();
        int tier();
        default int limit(int cell){return 0;}
        default boolean accepts(int cell,ItemStack stack){return false;}
        default void tick(Context ctx){}
        default void click(Context ctx,int cell){}
        default IEnergyStorage energy(Context ctx){return null;}
        default IFluidHandler fluid(Context ctx){return null;}
    }
    public record Entry(int code,ResourceLocation id,Machine machine){}
    private static final Map<Integer,Entry> all=new TreeMap<>();
    private static final Map<ResourceLocation,Entry> ids=new HashMap<>();
    public static synchronized void register(int code,ResourceLocation id,Machine machine){
        Objects.requireNonNull(id);
        if(code<32||code>32000||all.containsKey(code)||ids.containsKey(id)||machine.tier()<1||machine.tier()>4)
            throw new IllegalArgumentException("Machine "+id+" / "+code);
        for(int i=0;i<9;i++)if(machine.limit(i)<0||machine.limit(i)>64)throw new IllegalArgumentException("Slot limit");
        var entry=new Entry(code,id,machine);
        all.put(code,entry); ids.put(id,entry);
    }
    public static Entry find(int code){return all.get(code);}
    public static Entry find(ResourceLocation id){return ids.get(id);}
    public static List<Entry> entries(){return List.copyOf(all.values());}
    /** Resolve per operation on the server thread. Never cache handles across moves. */
    public static Optional<Context> access(ServerPlayer player,int anchor,ResourceLocation id){
        if(!player.isAlive()||player.isSpectator()||player.isChangingDimension()||player.hasDisconnected()
                ||!player.getServer().isSameThread())return Optional.empty();
        var pack=player.getData(io.github.yiyetang555.pocketgrid.PocketGrid.WORKSHOP);
        var tier=io.github.yiyetang555.pocketgrid.Expansion.equipped(player);
        var entry=find(id);
        if(entry==null||anchor<0||anchor>=tier.anchors()||entry.machine.tier()>tier.code||
                pack.code(anchor)!=entry.code||!pack.vacant(player.getInventory(),anchor))return Optional.empty();
        return Optional.of(pack.context(player,anchor));
    }
    public static Optional<IEnergyStorage> energy(ServerPlayer p,int c,ResourceLocation id){
        return access(p,c,id).map(ctx->find(id).machine.energy(ctx));
    }
    public static Optional<IFluidHandler> fluid(ServerPlayer p,int c,ResourceLocation id){
        return access(p,c,id).map(ctx->find(id).machine.fluid(ctx));
    }
    public record Recipe(Predicate<ItemStack> input,Supplier<ItemStack> output,int ticks){
        public boolean run(Context ctx,int src,int dst){
            if(src==dst||ticks<1)throw new IllegalArgumentException();
            var a=ctx.get(src);var b=ctx.get(dst);var result=output.get().copy();
            if(a.isEmpty()||!input.test(a)||result.isEmpty()||
              (!b.isEmpty()&&!ItemStack.isSameItemSameComponents(b,result))||
              result.getCount()+b.getCount()>Math.min(ctx.limit(dst),result.getMaxStackSize())){
                ctx.data().remove("Clock");ctx.meter(0,0);return false;
            }
            int n=ctx.data().getInt("Clock")+1;
            ctx.data().putInt("Clock",n>=ticks?0:n);
            ctx.meter(0,n>=ticks?0:(int)(100L*n/ticks));
            if(n<ticks)return false;
            result.grow(b.getCount());ctx.set(dst,result);
            a.shrink(1);ctx.set(src,a);return true;
        }
    }
}
