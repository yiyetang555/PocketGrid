package io.github.yiyetang555.pocketgrid;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A separate owner-only view. The host retains its slot indices, cursor and window ID. */
public final class ExtraView {
    private static final Map<AbstractContainerMenu, State> sent = new WeakHashMap<>();
    private static final Map<AbstractContainerMenu, State> received = new WeakHashMap<>();
    private static int sequence;
    public static State view(AbstractContainerMenu menu) { return received.get(menu); }

    private static final Map<AbstractContainerMenu,Integer> pending=new WeakHashMap<>();
    public static boolean begin(AbstractContainerMenu menu){
        if(pending.containsKey(menu))return false;
        pending.put(menu,menu.containerId);return true;
    }
    public record State(int window,int token,int level,List<Integer> data,List<ItemStack> stacks) implements CustomPacketPayload {
        static final Type<State> TYPE=new Type<>(PocketGrid.id("extra_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,State> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,State::window,ByteBufCodecs.VAR_INT,State::token,
            ByteBufCodecs.VAR_INT,State::level, ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(128)),State::data,
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(81)),State::stacks,State::new);
        public Type<State> type(){return TYPE;}
        void handle(IPayloadContext ctx) {
            var menu=ctx.player().containerMenu;
            if(menu.containerId!=window)return;
            if(token<0)pending.remove(menu);
            var tier=Expansion.decode(level);
            if(tier==Expansion.NONE) received.remove(menu);
            else if(stacks.size()==27+2*tier.slots)received.put(menu,token<0?new State(window,-token,level,data,stacks):this);
        }
        public void load(WorkPanel panel){
            if(data.size()!=panel.getCount())return;
            for(int i=0;i<data.size();i++)panel.set(i,data.get(i));
            int n=panel.tier.slots;
            for(int i=0;i<n;i++)panel.pack.extra.setItem(i,stacks.get(i).copy());
            for(int i=0;i<n+27;i++)panel.pack.setItem(i,stacks.get(n+i).copy());
        }
        boolean matches(WorkPanel panel) {
            if(level!=panel.tier.code)return false;
            for(int i=0;i<panel.tier.anchors();i++) if(data.get(i)!=panel.get(i))return false;
            for(int i=0;i<stacks.size();i++)if(!ItemStack.matches(stacks.get(i),stack(panel,i)))return false;
            return true;
        }
    }
    private static ItemStack stack(WorkPanel panel,int i){
        int n=panel.tier.slots;
        return i<n?panel.pack.extra.getItem(i):panel.pack.getItem(i-n);
    }
    private static Expansion eligible(ServerPlayer p) {
        var menu=p.containerMenu;
        if(menu==p.inventoryMenu || menu instanceof WorkshopMenu || !p.isAlive() || p.isSpectator()
                || p.isCreative() || p.isChangingDimension() || p.hasDisconnected())return Expansion.NONE;
        var tier=Expansion.equipped(p);
        if(tier==Expansion.NONE)return tier;
        // Accept wrapped inventories, including terminals with their own slot implementation.
        return menu.slots.size()>=9?tier:Expansion.NONE;
    }
    static State snapshot(WorkPanel panel,int window,State old) {
        boolean same=old!=null && old.matches(panel);
        var data=new ArrayList<Integer>(panel.getCount());
        for(int i=0;i<panel.getCount();i++)data.add(panel.get(i));
        if(same && old.data.equals(data))return old;
        // Progress alone must not invalidate a click already in flight.
        if(same)return new State(window,old.token,panel.tier.code,data,old.stacks);
        var list=new ArrayList<ItemStack>();
        for(int i=0;i<27+panel.tier.slots*2;i++)list.add(stack(panel,i).copy());
        return new State(window,++sequence,panel.tier.code,data,list);
    }
    static void sync(ServerPlayer p){sync(p,false);}
    private static void sync(ServerPlayer p,boolean force) {
        var menu=p.containerMenu;
        if(menu==p.inventoryMenu || menu instanceof WorkshopMenu)return;
        var old=sent.get(menu);
        if(!force && old!=null && p.tickCount%4!=0)return;
        var tier=eligible(p);
        State state;
        if(tier==Expansion.NONE || (tier.slots==0 && !p.getData(PocketGrid.WORKSHOP).any())){
            if(old==null)return;
            sent.remove(menu);
            state=new State(menu.containerId,++sequence,0,List.of(),List.of());
        }else{
            var panel=new WorkPanel(p.getInventory(),tier);
            state=snapshot(panel,menu.containerId,old);
            if(state==old && !force)return;
            sent.put(menu,state);
        }
        if(force)state=new State(state.window,-Math.abs(state.token),state.level,state.data,state.stacks);
        PacketDistributor.sendToPlayer(p,state);
    }

    // 0..26 extra storage, 27..80 machine cells, >=256 validated station buttons.
    public record Click(int window,int token,int revision,int cell,int button,String name) implements CustomPacketPayload {
        static final Type<Click> TYPE=new Type<>(PocketGrid.id("extra_click"));
        static final StreamCodec<RegistryFriendlyByteBuf,Click> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Click::window,ByteBufCodecs.VAR_INT,Click::token,
            ByteBufCodecs.VAR_INT,Click::revision,ByteBufCodecs.VAR_INT,Click::cell,
            ByteBufCodecs.VAR_INT,Click::button,ByteBufCodecs.stringUtf8(50),Click::name,Click::new);
        public Type<Click> type(){return TYPE;}
        void handle(IPayloadContext ctx) {
            if(!(ctx.player() instanceof ServerPlayer p) || window!=p.containerMenu.containerId)return;
            dispatch(p,sent.get(p.containerMenu));
            if(p.containerMenu.containerId==window)sync(p,true);
        }
        void dispatch(ServerPlayer p,State state) {
            var menu=p.containerMenu;
            var before=menu.getCarried().copy();
            boolean applied=apply(p,state);
            if(p.containerMenu!=menu)return;
            // A vanilla cursor-only packet (-1) advances the server state ID but the
            // client only updates its cursor. Send both in the same window packet.
            if(!applied)menu.sendAllDataToRemote();
            else if(!ItemStack.matches(before,menu.getCarried()))menu.broadcastFullState();
            else menu.broadcastChanges();

        }
        boolean apply(ServerPlayer p, State state) {
            var menu=p.containerMenu;
            if(state==null || state.window!=window || window!=menu.containerId || state.token!=Math.abs(token)
                    || revision!=menu.getStateId() || cell<0 || button<0 || button>4
                    || !menu.stillValid(p))return false;
            var tier=eligible(p);
            if(tier==Expansion.NONE || tier.code!=state.level)return false;
            var panel=new WorkPanel(p.getInventory(),tier);
            if(!state.matches(panel))return false;
            var cursor=menu.getCarried();
            if(button>=3) {
                return new AnvilAction(window,revision,cell,button==4,name).applyTo(p,panel);
            }
            if(cell>=256) {
                int action=(cell-256)/32;
                if(button!=0 || !(action==WorkPanel.GRIND || action==WorkPanel.FORGE
                    || action>=WorkPanel.ENCHANT && action<=WorkPanel.ENCHANT+2 || action>=21 && action<=29))return false;
                if(action>=WorkPanel.ENCHANT && action<=19) {
                    for(int i=tier.anchors()+(tier.rows()==6?6:3);i<panel.offset();i++)
                        if(state.data.get(i)!=panel.get(i))return false;
                }
                return panel.handle(p,cell,cursor.isEmpty());
            }
            Slot slot;
            if(cell<27){
                if(cell>=tier.slots)return false;
                if(panel.pack.covering(27+cell)>=0 && !cursor.isEmpty())return false;
                slot=new Slot(panel.pack.extra,cell,0,0);
            }else{
                if(cell>=54+tier.slots)return false;
                slot=panel.machine(cell-27,0,0);
            }
            if(!slot.isActive() || !slot.mayPickup(p))return false;
            ItemStack item=slot.getItem();
            if(button==2){
                if(!cursor.isEmpty() || item.isEmpty())return false;
                var before=item.copy();
                for(int pass=0;pass<2 && !item.isEmpty();pass++) for(var dst:menu.slots){
                    int i=dst.getContainerSlot();
                    if(dst.container!=p.getInventory() || i<0 || i>=36 || !dst.isActive()
                        || Workshop.reserved(p.getInventory(),i) || dst.hasItem()!=(pass==0))continue;
                    dst.safeInsert(item);
                    if(item.isEmpty())break;
                }
                int moved=before.getCount()-item.getCount();
                if(moved<=0)return false;
                if(item.isEmpty())slot.set(ItemStack.EMPTY);
                slot.onTake(p,before.copyWithCount(moved));
            }else if(cursor.isEmpty()){
                if(item.isEmpty())return false;
                menu.setCarried(slot.safeTake(button==1?(item.getCount()+1)/2:item.getCount(),Integer.MAX_VALUE,p));
            }else if(slot.mayPlace(cursor)){
                if(item.isEmpty() || ItemStack.isSameItemSameComponents(item,cursor)){
                    menu.setCarried(slot.safeInsert(cursor,button==1?1:cursor.getCount()));
                }else{
                    if(cursor.getCount()>slot.getMaxStackSize(cursor))return false;
                    slot.setByPlayer(cursor,item);
                    menu.setCarried(item);
                    slot.onTake(p,item);
                }
            }else if(ItemStack.isSameItemSameComponents(cursor,item)){
                var take=slot.safeTake(item.getCount(),cursor.getMaxStackSize()-cursor.getCount(),p);
                cursor.grow(take.getCount());
            }else return false;
            slot.setChanged();
            return true;
        }
    }
}


