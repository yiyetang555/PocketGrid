package io.github.yiyetang555.pocketgrid;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

import java.util.Arrays;
import io.github.yiyetang555.pocketgrid.api.Machines;
import net.minecraft.world.item.Item;
import java.util.Comparator;
import java.util.List;

/**
 * One persistent workshop per player. The equipment is the key, never a second copy
 * of the contents. No block entity or chunk is ticked at the player's position.
 */
public final class Workshop extends SimpleContainer implements INBTSerializable<CompoundTag> {
    public static final int ANCHORS = 28;
    public static final int CELLS = 54;
    // Independent of machine cells. ContainerHelper keeps the exact slot indices on disk.
    public final SimpleContainer extra = new SimpleContainer(Expansion.ULTIMATE.slots);
    private static final int BREW_TIME = 400;
    // Server-only, never serialized or sent to the client. These copies are for
    // comparison only. No inventory operation ever restores an old ItemStack.
    private final ItemStack[] observed = new ItemStack[27];
    private boolean observedClean;
    private boolean conflictShown;
    private final Station[] devices = new Station[ANCHORS];
    private final int[] work = new int[ANCHORS], duration = new int[ANCHORS];
    private final int[] fuel = new int[ANCHORS], capacity = new int[ANCHORS];
    private final ResourceLocation[] active = new ResourceLocation[ANCHORS];
    private final RecipeManager.CachedCheck<SingleRecipeInput, SmeltingRecipe> smelting =
            RecipeManager.createCheck(RecipeType.SMELTING);
    private final RecipeManager.CachedCheck<SingleRecipeInput, SmokingRecipe> smoking =
            RecipeManager.createCheck(RecipeType.SMOKING);
    private final RecipeManager.CachedCheck<SingleRecipeInput, BlastingRecipe> blasting =
            RecipeManager.createCheck(RecipeType.BLASTING);

    private final int[] codes=new int[ANCHORS], flags=new int[ANCHORS];
    private final CompoundTag[] state=new CompoundTag[ANCHORS];
    private final int[][] values=new int[ANCHORS][4], plans=new int[3][];
    private long locks;
    private final java.util.List<CompoundTag> archived=new java.util.ArrayList<>();
    private final java.util.ArrayList<ItemStack> pending=new java.util.ArrayList<>();
    public boolean locked(int i){return i>=0 && i<54 && (locks&(1L<<i))!=0;}
    int word(int i){return (int)(locks>>>(15*i))&32767;}
    void word(int i,int v){locks=(locks&~(32767L<<(15*i)))|((long)(v&32767)<<(15*i));}
    public boolean unlocked(int c){
        for(int i=0;i<9;i++)if(locked(index(c,i)))return false;
        return true;
    }
    public int code(int c){return at(c)==Station.MODULE?codes[c]:at(c).code;}
    public static Item block(int id){
        var entry=Machines.find(id);
        return entry==null?Station.fromCode(id).block:entry.machine().block();
    }
    public static boolean allowed(int id,Expansion tier){
        var entry=Machines.find(id);
        return entry==null?tier.allows(Station.fromCode(id)):tier.code>=entry.machine().tier();
    }
    public Machines.Machine machine(int c){
        var e=Machines.find(code(c));return e==null?null:e.machine();
    }
    private void clearBay(int c){
        devices[c]=Station.NONE;
        codes[c]=flags[c]=work[c]=fuel[c]=capacity[c]=duration[c]=0;
        active[c]=null;state[c]=null;values[c]=new int[4];
    }
    public int flags(int c){return flags[c];}
    void flags(int c,int n){flags[c]=n;}
    public int meter(int c,int i){return values[c][i];}
    void meter(int c,int i,int n){values[c][i]=n;}
    public Machines.Context context(ServerPlayer p,int c){
        if(machine(c)==null || p.getData(PocketGrid.WORKSHOP)!=this)throw new IllegalArgumentException();
        return new Machines.Context(){
            public ServerPlayer player(){return p;}
            public int limit(int i){return machine(c).limit(java.util.Objects.checkIndex(i,9));}
            public int anchor(){return c;}
            public CompoundTag data(){if(state[c]==null)state[c]=new CompoundTag();return state[c];}
            public void meter(int i,int n){values[c][i]=Math.clamp(n,0,32767);}
            public ItemStack get(int i){return getItem(index(c,java.util.Objects.checkIndex(i,9))).copy();}
            public void set(int i,ItemStack item){
                int limit=machine(c).limit(java.util.Objects.checkIndex(i,9));
                if(!item.isEmpty()&&item.getCount()>Math.min(limit,item.getMaxStackSize()))throw new IllegalArgumentException();
                setItem(index(c,i),item.copy());
            }
        };
    }
    public int material(Inventory inv,int id,Expansion tier){
        for(int i=0;i<36+tier.slots;i++){
            if(i>=9&&(covering(i-9)>=0||locked(i-9)))continue;
            var s=i<36?inv.getItem(i):extra.getItem(i-36);
            if(!s.isEmpty()&&s.isComponentsPatchEmpty()&&(id>=32?s.is(block(id)):Station.fromCode(id).matchesBlock(s)))return i;
        }
        return -1;
    }
    public boolean movable(Inventory inv,Expansion tier,int a,int b){
        if(a<0||a>=tier.anchors()||b<0||b>=tier.anchors()||a==b||at(a)==Station.NONE||
           !vacant(inv,a)||!vacant(inv,b)||!unlocked(b))return false;
        for(int i=0;i<9;i++){
            int slot=index(b,i),other=covering(slot);
            if(other!=a&&(other>=0||!getItem(slot).isEmpty()))return false;
        }
        return true;
    }
    private void move(int a,int b){
        var stacks=new ItemStack[9];
        for(int i=0;i<9;i++)stacks[i]=removeItemNoUpdate(index(a,i));
        devices[b]=devices[a];codes[b]=codes[a];flags[b]=flags[a];state[b]=state[a];values[b]=values[a];
        duration[b]=duration[a];work[b]=work[a];fuel[b]=fuel[a];capacity[b]=capacity[a];active[b]=active[a];
        clearBay(a);
        for(int i=0;i<9;i++)setItem(index(b,i),stacks[i]);
    }
    void claim(ServerPlayer p){
        var inv=p.getInventory();
        for(var stack:pending){
            for(int pass=0;pass<2;pass++)for(int nSlot=0;nSlot<36&&!stack.isEmpty();nSlot++){
                int i=(nSlot+9)%36;
                if(i>=9&&(covering(i-9)>=0||locked(i-9)))continue;
                var dst=inv.getItem(i);
                if(pass==0&&ItemStack.isSameItemSameComponents(dst,stack)){
                    int n=Math.clamp(inv.getMaxStackSize(dst)-dst.getCount(),0,stack.getCount());
                    dst.grow(n);stack.shrink(n);
                }else if(pass==1&&dst.isEmpty())inv.setItem(i,stack.split(stack.getMaxStackSize()));
            }
            if(!stack.isEmpty())acceptOverflow(p,stack);
        }
        pending.removeIf(ItemStack::isEmpty);
        inv.setChanged();
        if(!pending.isEmpty())p.displayClientMessage(net.minecraft.network.chat.Component.translatable("pocketgrid.panel.pending",pending.size()),true);
    }

    private boolean restore(ServerPlayer p,Expansion tier,int slot){
        int[] plan=plans[slot];
        if(plan==null||plan.length!=ANCHORS)return false;
        var inv=p.getInventory();
        var stock=new ItemStack[36+tier.slots];
        for(int i=0;i<stock.length;i++)stock[i]=(i<36?inv.getItem(i):extra.getItem(i-36)).copy();
        var refund=new java.util.ArrayList<ItemStack>();
        long used=0;
        for(int c=0;c<ANCHORS;c++){
            if(code(c)!=plan[c]&&at(c)!=Station.NONE){
                if(!emptyArea(c)||!vacant(inv,c)||work[c]>0||fuel[c]>0||(state[c]!=null&&!state[c].isEmpty()))return false;
                refund.add(block(code(c)).getDefaultInstance());
            }
            if(plan[c]==0)continue;
            if(c>=tier.anchors()||!allowed(plan[c],tier)||!vacant(inv,c)||!unlocked(c))return false;
            for(int i=0;i<9;i++){
                long bit=1L<<index(c,i);
                if((used&bit)!=0)return false;
                used|=bit;
            }
        }
        for(int c=0;c<ANCHORS;c++){
            if(plan[c]==0||code(c)==plan[c])continue;
            Item cost=block(plan[c]);
            boolean found=false;
            for(var r:refund)if(!r.isEmpty()&&r.is(cost)){r.shrink(1);found=true;break;}
            if(!found)for(int i=0;i<stock.length;i++){
                if(i>=9&&(locked(i-9)||covering(i-9)>=0))continue;
                if(!stock[i].isEmpty()&&stock[i].is(cost)&&stock[i].isComponentsPatchEmpty()){
                    stock[i].shrink(1);found=true;break;
                }
            }
            if(!found)return false;
        }
        for(int i=0;i<stock.length;i++){
            var live=i<36?inv.getItem(i):extra.getItem(i-36);
            if(live.getCount()>stock[i].getCount())live.shrink(live.getCount()-stock[i].getCount());
        }
        for(int c=0;c<ANCHORS;c++)if(plan[c]!=code(c)){clearBay(c);syncDevice(c,plan[c]);}
        for(var r:refund)if(!r.isEmpty())pending.add(r);
        claim(p);return true;
    }

    boolean control(ServerPlayer p,Expansion tier,int op,int arg){
        var inv=p.getInventory();
        if(op>=40&&op<68){
            if(!movable(inv,tier,op-40,arg))return false;
            move(op-40,arg);
        }else if(op==68||op==69){
            int i=arg+(op-68)*27;
            if(arg>=27||i>=27+tier.slots||covering(i)>=0)return false;
            locks^=1L<<i;
        }else if(op==70&&arg<3){
            plans[arg]=new int[ANCHORS];
            for(int c=0;c<ANCHORS;c++)plans[arg][c]=code(c);
        }else if(op==71&&arg<3){
            if(!restore(p,tier,arg))return false;
        }else if(op==72)claim(p);
        else if(op>=73&&op<=77&&arg<tier.anchors()&&at(arg).furnace())flags[arg]^=1<<(op-73);
        else if(op>=132&&arg<tier.anchors()){
            int id=op-100;
            if(!allowed(id,tier)||!free(arg)||!unlocked(arg)||!vacant(inv,arg)||!emptyArea(arg))return false;
            int i=material(inv,id,tier);if(i<0)return false;
            var paid=i<36?inv.removeItem(i,1):extra.removeItem(i-36,1);
            if(paid.isEmpty())return false;
            syncDevice(arg,id);
        }else return false;
        observe(inv);p.syncData(PocketGrid.WORKSHOP);return true;
    }

    private void automate(ServerPlayer p,int c,Expansion tier){
        int f=flags[c];if((f&7)==0)return;
        var inv=p.getInventory();
        var input=getItem(index(c,0));var output=getItem(index(c,5));int burner=index(c,6);
        boolean changed=false;
        for(int pass=0;pass<2;pass++)for(int i=0;i<27+tier.slots;i++){
            if(locked(i)||covering(i)>=0)continue;
            var item=storageItem(inv,i);
            if((f&4)!=0&&!output.isEmpty()){
                if(pass==1&&item.isEmpty()){
                    setStorageItem(inv,i,output.split(output.getCount()));changed=true;continue;
                }else if(pass==0&&ItemStack.isSameItemSameComponents(item,output)){
                    int n=Math.clamp(item.getMaxStackSize()-item.getCount(),0,output.getCount());
                    item.grow(n);output.shrink(n);changed|=n>0;
                }
            }
            if(pass!=0||item.isEmpty()||input.isEmpty())continue;
            if((f&2)!=0&&ItemStack.isSameItemSameComponents(item,input)){
                int n=Math.clamp(input.getMaxStackSize()-input.getCount(),0,item.getCount());
                input.grow(n);item.shrink(n);changed|=n>0;
            }else if((f&1)!=0&&fuel[c]==0&&getItem(burner).isEmpty()&&!item.isDamageableItem()&&item.isComponentsPatchEmpty()&&
               ((f&8)!=0||item.is(Items.COAL)||item.is(Items.CHARCOAL)||item.is(Items.COAL_BLOCK))&&at(c).burnTime(item)>0){
                setItem(burner,item.split(1));changed=true;
            }
        }
        if(changed){inv.setChanged();extra.setChanged();setChanged();}
    }
    public Workshop() {
        super(CELLS);
        Arrays.fill(devices, Station.NONE);
    }

    public static int index(int start, int cell) {
        return start / 7 * 9 + start % 7 + cell % 3 + 9 * (cell / 3);
    }

    public Station at(int start) {
        return start < 0 || start >= ANCHORS ? Station.NONE : devices[start];
    }

    void syncDevice(int start, int code) {
        codes[start]=code;devices[start]=code>=32?Station.MODULE:Station.fromCode(code);
    }

    /** A storage cell is row * 9 + column. A device anchor is row * 7 + column.
     * Existing saves use the same ids 0..6 for the first row. */
    public int covering(int cell) {
        if (cell < 0 || cell >= CELLS) return -1;
        int x = cell % 9, y = cell / 9;
        for (int row = Math.max(0, y - 2); row <= Math.min(3, y); row++) {
            for (int col = Math.max(0, x - 2); col <= Math.min(6, x); col++) {
                int c = row * 7 + col;
                if (devices[c] != Station.NONE) return c;
            }
        }
        return -1;
    }

    public Station.Port port(int slot) {
        int start = covering(slot);
        if (start < 0) return Station.Port.UNUSED;
        int delta = slot - index(start, 0);
        int cell=(delta/9)*3+delta%9;
        if(at(start)==Station.MODULE){
            var m=machine(start);
            return m!=null&&m.limit(cell)>0?Station.Port.CUSTOM:Station.Port.UNUSED;
        }
        return at(start).port(cell);
    }

    public ItemStack storageItem(Inventory inv, int cell) {
        return cell < 27 ? inv.getItem(9 + cell) : extra.getItem(cell - 27);
    }

    private void setStorageItem(Inventory inv, int cell, ItemStack stack) {
        if (cell < 27) inv.setItem(9 + cell, stack);
        else extra.setItem(cell - 27, stack);
    }

    public int installedCount() {
        int count = 0;
        for (var station : devices) if (station != Station.NONE) count++;
        return count;
    }

    public boolean any() {
        for (var type : devices) if (type != Station.NONE) return true;
        return false;
    }

    public boolean free(int start) {
        if (start < 0 || start >= ANCHORS) return false;
        for (int i = 0; i < 9; i++) if (covering(index(start, i)) >= 0) return false;
        return true;
    }

    public boolean emptyArea(int start) {
        for (int i = 0; i < 9; i++) if (!getItem(index(start, i)).isEmpty()) return false;
        return true;
    }

    public static int findBlock(Inventory inventory, Station device) {
        if (device == Station.NONE) return -1;
        for (int i = 0; i < 36; i++) {
            if (reserved(inventory, i)) continue;
            var stack = inventory.getItem(i);
            if (device.matchesBlock(stack) && stack.isComponentsPatchEmpty()) return i;
        }
        return -1;
    }

    public int blockSlot(Inventory inventory, Station device, Expansion tier) {
        int slot = findBlock(inventory, device);
        if (slot >= 0 || !tier.allows(device)) return slot;
        for (int i = 0; i < tier.slots; i++) {
            if (covering(27 + i) >= 0) continue;
            var stack = extra.getItem(i);
            if (device.matchesBlock(stack) && stack.isComponentsPatchEmpty()) return 36 + i;
        }
        return -1;
    }

    public boolean vacant(Inventory inventory, int start) {
        if (start < 0 || start >= ANCHORS) return false;
        for (int i = 0; i < 9; i++) if (!storageItem(inventory, index(start, i)).isEmpty()) return false;
        return true;
    }

    public static boolean reserved(Inventory inventory, int slot) {
        if (slot < 9 || slot >= 36 || inventory.player == null) return false;
        var p = inventory.player;
        if (p.level().isClientSide && p.containerMenu instanceof WorkshopMenu m && m.workPanel() != null)
            return m.workPanel().pack.covering(slot - 9) >= 0;
        return p.hasData(PocketGrid.WORKSHOP)
                && p.getData(PocketGrid.WORKSHOP).covering(slot - 9) >= 0;
    }

    // Only the owner needs the layout outside the station menu. Never send the contents twice.
    static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Workshop> LAYOUT =
            new net.minecraft.network.codec.StreamCodec<>() {
                @Override public void encode(io.netty.buffer.ByteBuf buf, Workshop pack) {
                    for(int c=0;c<ANCHORS;c++)buf.writeShort(pack.code(c));
                }
                @Override public Workshop decode(io.netty.buffer.ByteBuf buf){
                    var view=new Workshop();
                    for(int c=0;c<ANCHORS;c++)view.syncDevice(c,buf.readUnsignedShort());
                    return view;
                }
            };

    boolean mount(int start, Station device, Inventory inventory, Expansion tier) {
        if (!tier.allows(device) || start >= tier.anchors()) return false;
        if (!free(start) || !emptyArea(start) || !vacant(inventory, start)) return false;
        if(!unlocked(start)||device==Station.MODULE)return false;
        int slot = material(inventory,device.code,tier);
        if (slot < 0) return false;
        var block = slot < 36 ? inventory.removeItem(slot, 1) : extra.removeItem(slot - 36, 1);
        if (block.isEmpty()) return false;
        if (block.is(Items.CHIPPED_ANVIL)) device = Station.CHIPPED;
        if (block.is(Items.DAMAGED_ANVIL)) device = Station.DAMAGED;
        devices[start] = device;
        observe(inventory);
        inventory.player.syncData(PocketGrid.WORKSHOP);
        return true;
    }

    boolean unmount(int start, Inventory inventory) {
        if (at(start) == Station.NONE || !emptyArea(start)) return false;
        var block = block(code(start)).getDefaultInstance();
        if(block.isEmpty())return false;
        // Reserve a deterministic destination before changing either container.
        int slot = inventory.getSlotWithRemainingSpace(block);
        if (slot < 0) slot = inventory.getFreeSlot();
        if (slot < 0 && !vacant(inventory, start)) return false;
        clearBay(start);
        if (slot < 0) setStorageItem(inventory, index(start, 0), block);
        else if (inventory.getItem(slot).isEmpty()) inventory.setItem(slot, block);
        else inventory.getItem(slot).grow(1);
        inventory.setChanged();
        observe(inventory);
        inventory.player.syncData(PocketGrid.WORKSHOP);
        work[start] = duration[start] = fuel[start] = capacity[start] = 0;
        active[start] = null;
        return true;
    }

    public int progress(int c) { return percent(work[c], duration[c]); }
    public int energy(int c) { return percent(fuel[c], capacity[c]); }

    private static int percent(int value, int max) {
        return max <= 0 || value <= 0 ? 0 : (int) Math.clamp(100L * value / max, 1, 100);
    }

    private boolean hasConflict(Inventory inv) {
        for (int i = 0; i < observed.length; i++)
            if (!inv.getItem(9 + i).isEmpty() && covering(i) >= 0) return true;
        for (int i = 0; i < extra.getContainerSize(); i++)
            if (!extra.getItem(i).isEmpty() && covering(27 + i) >= 0) return true;
        return false;
    }

    /** Only runs in response to the current equipped menu, never on inventory ticks. */
    boolean sortStorage(Inventory inv, Expansion tier) {
        if (hasConflict(inv)) return false;
        var positions = new java.util.ArrayList<Integer>();
        for (int i = 9; i < 36; i++) if (!locked(i-9)&&covering(i - 9) < 0) positions.add(i);
        for (int i = 0; i < tier.slots; i++) if (!locked(27+i)&&covering(27 + i) < 0) positions.add(36 + i);
        var result = new java.util.ArrayList<ItemStack>();
        for (int slot : positions) {
            ItemStack input = slot < 36 ? inv.getItem(slot) : extra.getItem(slot - 36);
            if (input.isEmpty()) continue;
            if (input.getCount() > input.getMaxStackSize()) return false;
            ItemStack stack = input.copy();
            for (var existing : result) {
                if (!stack.isStackable() || !ItemStack.isSameItemSameComponents(stack, existing)) continue;
                int n = Math.min(stack.getCount(), existing.getMaxStackSize() - existing.getCount());
                existing.grow(n);
                stack.shrink(n);
                if (stack.isEmpty()) break;
            }
            if (!stack.isEmpty()) result.add(stack);
        }
        result.sort(Comparator.comparing((ItemStack a) -> BuiltInRegistries.ITEM.getKey(a.getItem()).toString())
                .thenComparing(a -> a.getHoverName().getString())
                .thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed()));
        for (int i = 0; i < positions.size(); i++) {
            int slot = positions.get(i);
            ItemStack item = i < result.size() ? result.get(i) : ItemStack.EMPTY;
            if (slot < 36) inv.setItem(slot, item);
            else extra.setItem(slot - 36, item);
        }
        inv.setChanged();
        if (any()) observe(inv);
        return true;
    }

    /** Vanilla has already tried all normal slots. Never redirect an indexed insert. */
    public static boolean acceptOverflow(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty() || !player.isAlive() || player.isCreative() || player.isSpectator()
                || player.isChangingDimension() || player.hasDisconnected()) return false;
        int size = Expansion.equipped(player).slots;
        if (size == 0) return false;
        var pack = player.getData(PocketGrid.WORKSHOP);
        var storage = pack.extra;
        int before = stack.getCount();
        for (int i = 0; i < size && !stack.isEmpty(); i++) {
            if (pack.locked(27+i)||pack.covering(27 + i) >= 0) continue;
            var target = storage.getItem(i);
            if (target.isEmpty() || !ItemStack.isSameItemSameComponents(target, stack)) continue;
            int n = Math.min(stack.getCount(), storage.getMaxStackSize(target) - target.getCount());
            if (n > 0) { target.grow(n); stack.shrink(n); }
        }
        for (int i = 0; i < size && !stack.isEmpty(); i++) {
            if (pack.locked(27+i)||pack.covering(27 + i) >= 0) continue;
            if (storage.getItem(i).isEmpty()) storage.setItem(i, stack.split(storage.getMaxStackSize(stack)));
        }
        if (stack.getCount() == before) return false;
        storage.setChanged();
        return true;
    }

    private void observe(Inventory inv) {
        observedClean = !hasConflict(inv);
        if (!observedClean) return;
        for (int i = 0; i < observed.length; i++) {
            ItemStack now = inv.getItem(i + 9);
            if (observed[i] == null || !ItemStack.matches(observed[i], now)) observed[i] = now.copy();
        }
    }

    // Some external tools write a packed prefix directly to Inventory.items.
    // Only translate that exact layout if its item totals and components match.
    // Nothing is sorted here. The caller's order and actual stack objects survive.
    private boolean remapPackedPrefix(Inventory inv) {
        if (!observedClean) return false;
        int[] remaining = new int[observed.length];
        for (int i = 0; i < remaining.length; i++) remaining[i] = observed[i].getCount();
        int count = 0;
        int capacity = 0;
        for (int i = 0; i < observed.length; i++) {
            if (covering(i) < 0) capacity++;
            var stack = inv.getItem(i + 9);
            if (stack.isEmpty()) continue;
            if (stack.getCount() > stack.getMaxStackSize()) return false;
            int needed = stack.getCount();
            for (int j = 0; j < remaining.length && needed > 0; j++) {
                if (remaining[j] == 0 || !ItemStack.isSameItemSameComponents(observed[j], stack)) continue;
                int n = Math.min(needed, remaining[j]);
                needed -= n;
                remaining[j] -= n;
            }
            if (needed != 0) return false;
            count++;
        }
        if (count == 0 || count > capacity) return false;
        for (int n : remaining) if (n != 0) return false;

        // We have proved multiset equality. Preserve the actual objects and the
        // requested sort order, reserving the original pinned stacks first.
        var sorted = new java.util.ArrayList<ItemStack>();
        for(int i=0;i<27;i++)if(!inv.getItem(i+9).isEmpty())sorted.add(inv.getItem(i+9));
        var next = new ItemStack[27];
        Arrays.fill(next,ItemStack.EMPTY);
        for(int i=0;i<27;i++)if(locked(i)){
            if(covering(i)<0)capacity--;
            if(observed[i].isEmpty())continue;
            int k=0;
            while(k<sorted.size()&&!ItemStack.matches(sorted.get(k),observed[i]))k++;
            if(k==sorted.size())return false;
            next[i]=sorted.remove(k);
        }
        if(sorted.size()>capacity)return false;
        int n=0;
        for(int i=0;i<27&&n<sorted.size();i++)if(!locked(i)&&covering(i)<0)next[i]=sorted.get(n++);
        for(int i=0;i<27;i++)inv.setItem(9+i,next[i]);
        inv.setChanged();
        return true;
    }

    private void checkExternalLayout(ServerPlayer player) {
        Inventory inv = player.getInventory();
        boolean blocked = hasConflict(inv);
        boolean mapped = false;
        boolean pinnedChanged=false;
        if(observedClean)for(int i=0;i<27;i++)if(locked(i)&&!ItemStack.matches(observed[i],inv.getItem(i+9)))pinnedChanged=true;
        if ((blocked||pinnedChanged) && player.containerMenu.getCarried().isEmpty()
                && (player.containerMenu == player.inventoryMenu || player.containerMenu instanceof WorkshopMenu)) {
            mapped = remapPackedPrefix(inv);
            if (mapped) blocked = hasConflict(inv);
        }
        if (mapped || blocked != conflictShown) player.containerMenu.sendAllDataToRemote();
        conflictShown = blocked;
        if (!blocked) observe(inv);
        else if(!player.containerMenu.getCarried().isEmpty()) observedClean = false;
    }

    public static void tick(ServerPlayer player) {
        if (!player.hasData(PocketGrid.WORKSHOP) || !player.isAlive()
                || player.hasDisconnected()
                || player.isChangingDimension()) return;
        var pack = player.getData(PocketGrid.WORKSHOP);
        if (!pack.any() && pack.extra.isEmpty()) return;
        var tier = Expansion.equipped(player);
        if (tier == Expansion.NONE && !PocketGrid.expansionRemoved(player)) return;
        if (pack.needsResize(tier)) pack.resize(player, tier, -1);
        if (!pack.any() || player.isSpectator()) return;
        pack.checkExternalLayout(player);
        for (int c = 0; c < ANCHORS; c++) {
            if (pack.at(c) == Station.NONE || !pack.vacant(player.getInventory(), c)) continue;
            switch (pack.at(c)) {
                case FURNACE, SMOKER, BLAST -> {
                    if(player.tickCount%10==0)pack.automate(player,c,tier);
                    pack.smelt(player,c);
                }
                case MODULE -> {
                    var m=pack.machine(c);
                    if(m!=null&&tier.code>=m.tier())m.tick(pack.context(player,c));
                }
                case BREWER -> pack.brew(player, c);
                default -> { }
            }
        }
    }

    private boolean needsResize(Expansion tier) {
        for (int c = 0; c < ANCHORS; c++)
            if (devices[c] != Station.NONE && (c >= tier.anchors() || !allowed(code(c),tier))) return true;
        for (int i = tier.slots; i < extra.getContainerSize(); i++) if (!extra.getItem(i).isEmpty()) return true;
        return false;
    }

    // Drain the actual stacks exactly once. Leave the Curios cursor untouched.
    private void resize(ServerPlayer player, Expansion tier, int broken) {
        var inv = player.getInventory();
        var refunds = new java.util.ArrayList<ItemStack>();
        for (int c = 0; c < ANCHORS; c++) {
            if (devices[c] == Station.NONE || (c != broken && c < tier.anchors() && allowed(code(c),tier))) continue;
            if (c != broken) refunds.add(block(code(c)).getDefaultInstance());
            clearBay(c);
            work[c] = duration[c] = fuel[c] = capacity[c] = 0;
            active[c] = null;
            for (int cell = 0; cell < 9; cell++) {
                int i = index(c, cell);
                var item = removeItemNoUpdate(i);
                if (item.isEmpty()) continue;
                if (i < 27 + tier.slots && storageItem(inv, i).isEmpty()) setStorageItem(inv, i, item);
                else refunds.add(item);
            }
        }
        for (int i = tier.slots; i < extra.getContainerSize(); i++) {
            var item = extra.removeItemNoUpdate(i);
            if (!item.isEmpty()) refunds.add(item);
        }
        observedClean = conflictShown = false;
        Arrays.fill(observed, null);
        player.syncData(PocketGrid.WORKSHOP);
        pending.addAll(refunds);
        claim(player);
        if (broken < 0 && player.containerMenu instanceof WorkshopMenu) player.closeContainer();
        player.containerMenu.sendAllDataToRemote();
    }

    void finishAnvil(ServerPlayer player, int c, float wear) {
        boolean broken = false;
        if (player.getRandom().nextFloat() < wear) {
            if (devices[c] == Station.DAMAGED) {
                broken = true;
                resize(player, Expansion.equipped(player), c);
            } else {
                devices[c] = devices[c] == Station.ANVIL ? Station.CHIPPED : Station.DAMAGED;
                player.syncData(PocketGrid.WORKSHOP);
            }
        }
        player.level().levelEvent(broken ? 1029 : 1030, player.blockPosition(), 0);
    }

    private void consume(ServerPlayer player, int index) {
        var stack = getItem(index);
        var remainder = stack.hasCraftingRemainingItem() ? stack.getCraftingRemainingItem() : ItemStack.EMPTY;
        removeItem(index, 1);
        if (remainder.isEmpty()) return;
        if (getItem(index).isEmpty()) setItem(index, remainder);
        else player.getInventory().placeItemBackInInventory(remainder);
    }

    private boolean fits(int index, ItemStack result) {
        ItemStack old = getItem(index);
        return !result.isEmpty() && (old.isEmpty() || ItemStack.isSameItemSameComponents(old, result))
                && result.getCount() <= Math.min(getMaxStackSize(), result.getMaxStackSize()) - old.getCount();
    }

    private void append(int index, ItemStack result) {
        if (getItem(index).isEmpty()) setItem(index, result.copy());
        else getItem(index).grow(result.getCount());
        setChanged();
    }

    private void smelt(ServerPlayer player, int c) {
        int material = index(c, 0), burner = index(c, 6), output = index(c, 5);
        if (fuel[c] > 0) fuel[c]--;
        if (getItem(material).isEmpty()) { reset(c); return; }
        var input = new SingleRecipeInput(getItem(material));
        RecipeHolder<? extends AbstractCookingRecipe> match = switch (at(c)) {
            case SMOKER -> smoking.getRecipeFor(input, player.level()).orElse(null);
            case BLAST -> blasting.getRecipeFor(input, player.level()).orElse(null);
            default -> smelting.getRecipeFor(input, player.level()).orElse(null);
        };
        if (match == null) { reset(c); return; }
        if (!match.id().equals(active[c])) { reset(c); active[c] = match.id(); }
        var result = match.value().assemble(input, player.registryAccess());
        if (!result.isItemEnabled(player.level().enabledFeatures()) || !fits(output, result)) {
            work[c] = 0;
            return;
        }
        if (fuel[c] <= 0) {
            int burn = at(c).burnTime(getItem(burner));
            if (burn <= 0) { work[c] = Math.max(0, work[c] - 2); return; }
            fuel[c] = capacity[c] = burn;
            consume(player, burner);
        }
        duration[c] = Math.max(1, match.value().getCookingTime());
        if (++work[c] < duration[c]) return;
        work[c] = 0;
        if (getItem(material).is(Items.WET_SPONGE) && getItem(burner).is(Items.BUCKET) && getItem(burner).getCount()==1) {
            setItem(burner, new ItemStack(Items.WATER_BUCKET));
        }
        removeItem(material, 1);
        append(output, result);
        if((flags[c]&16)!=0 && getItem(material).isEmpty())
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("pocketgrid.panel.finished",result.getHoverName()),true);
        float xp = match.value().getExperience();
        int points = (int) xp;
        if (player.getRandom().nextFloat() < xp - points) points++;
        if (points > 0) player.giveExperiencePoints(points);
        player.awardRecipes(List.of(match));
    }

    private void reset(int c) {
        work[c] = duration[c] = 0;
        active[c] = null;
    }

    private void brew(ServerPlayer player, int c) {
        int reagent = index(c, 1), powder = index(c, 0);
        ItemStack herb = getItem(reagent);
        var brewing = player.level().potionBrewing();
        if (herb.isEmpty() || !brewing.isIngredient(herb)) { reset(c); return; }
        boolean valid = false;
        for (int i = 6; i < 9; i++) {
            ItemStack bottle = getItem(index(c, i));
            if (!bottle.isEmpty() && brewing.hasMix(bottle, herb)) valid = true;
        }
        if (!valid) { reset(c); return; }
        var key = BuiltInRegistries.ITEM.getKey(herb.getItem());
        if (!key.equals(active[c])) reset(c);
        if (work[c] == 0) {
            if (fuel[c] == 0) {
                if (!getItem(powder).is(Items.BLAZE_POWDER)) return;
                removeItem(powder, 1);
                fuel[c] = capacity[c] = 20;
            }
            fuel[c]--;
            active[c] = key;
            duration[c] = BREW_TIME;
        }
        if (++work[c] < BREW_TIME) return;
        reset(c);
        // NeoForge's brewing hooks expect bottles, reagent, then powder.
        var batch = NonNullList.withSize(5, ItemStack.EMPTY);
        int[] ports = {index(c, 6), index(c, 7), index(c, 8), reagent, powder};
        for (int i = 0; i < 5; i++) batch.set(i, getItem(ports[i]).copy());
        boolean handled = EventHooks.onPotionAttemptBrew(batch);
        if (!handled) {
            for (int i = 0; i < 3; i++) batch.set(i, brewing.mix(batch.get(3), batch.get(i)));
            EventHooks.onPotionBrewed(batch);
        }
        for (int i = 0; i < 5; i++) setItem(ports[i], batch.get(i));
        if (!handled) consume(player, reagent);
        player.level().playSound(null, player.blockPosition(), SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.6f, 1);
    }

    private net.minecraft.world.inventory.GrindstoneMenu grinding(Inventory inv, int c, boolean take) {
        var access = take ? net.minecraft.world.inventory.ContainerLevelAccess.create(inv.player.level(), inv.player.blockPosition())
                          : net.minecraft.world.inventory.ContainerLevelAccess.NULL;
        var menu = new net.minecraft.world.inventory.GrindstoneMenu(-1, inv, access);
        menu.getSlot(0).set(getItem(index(c, 0)).copy());
        menu.getSlot(1).set(getItem(index(c, 6)).copy());
        return menu;
    }

    public ItemStack grindPreview(Inventory inv, int c) {
        return grinding(inv, c, false).getSlot(2).getItem().copy();
    }

    boolean grind(ServerPlayer player, int c) {
        if (at(c) != Station.GRINDSTONE || !getItem(index(c, 5)).isEmpty()) return false;
        var menu = grinding(player.getInventory(), c, true);
        var result = menu.getSlot(2).getItem().copy();
        if (result.isEmpty() || result.getCount() > result.getMaxStackSize()
                || !result.isItemEnabled(player.level().enabledFeatures())) return false;
        // Vanilla supplies rules, curse preservation and XP. Respect NeoForge take hooks
        // and copy their actual remainders back. An unchanged pair means cancellation.
        menu.getSlot(2).onTake(player, result);
        var a = menu.getSlot(0).getItem();
        var b = menu.getSlot(1).getItem();
        if (ItemStack.matches(a, getItem(index(c,0))) && ItemStack.matches(b, getItem(index(c,6)))) return false;
        setItem(index(c,0), a.copy());
        setItem(index(c,6), b.copy());
        setItem(index(c,5), result);
        return true;
    }

    public SmithingRecipeInput smithInput(int c) {
        return new SmithingRecipeInput(getItem(index(c, 0)), getItem(index(c, 1)), getItem(index(c, 2)));
    }

    public RecipeHolder<SmithingRecipe> smithRecipe(Level level, int c) {
        if (at(c) != Station.SMITH) return null;
        var input = smithInput(c);
        if (input.template().isEmpty() || input.base().isEmpty() || input.addition().isEmpty()) return null;
        return level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, input, level).orElse(null);
    }

    public ItemStack smithPreview(Level level, int c) {
        var recipe = smithRecipe(level, c);
        return recipe == null ? ItemStack.EMPTY : recipe.value().assemble(smithInput(c), level.registryAccess());
    }

    boolean smith(ServerPlayer player, int c) {
        var recipe = smithRecipe(player.level(), c);
        if (recipe == null) return false;
        var input = smithInput(c);
        var result = recipe.value().assemble(input, player.registryAccess());
        int output = index(c, 7);
        if (!getItem(output).isEmpty() || !result.isItemEnabled(player.level().enabledFeatures())
                || !fits(output, result)) return false;
        var ingredients = List.of(input.template().copy(), input.base().copy(), input.addition().copy());
        for (int i = 0; i < 3; i++) removeItem(index(c, i), 1);
        append(output, result);
        getItem(output).onCraftedBy(player.level(), player, result.getCount());
        player.triggerRecipeCrafted(recipe, ingredients);
        player.awardRecipes(List.of(recipe));
        player.level().playSound(null, player.blockPosition(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 0.6f, 1);
        return true;
    }

    public static void dropOnDeath(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;
        var pack = player.removeData(PocketGrid.WORKSHOP);
        if (pack == null) return;
        for (int i = 0; i < pack.extra.getContainerSize(); i++) drop(event, player, pack.extra.removeItemNoUpdate(i));
        for(int i=0;i<ANCHORS;i++)if(pack.at(i)!=Station.NONE)drop(event,player,block(pack.code(i)).getDefaultInstance());
        for(var item:pack.pending)drop(event,player,item);
        for (int i = 0; i < CELLS; i++) drop(event, player, pack.removeItemNoUpdate(i));
    }

    private static void drop(LivingDropsEvent event, ServerPlayer player, ItemStack item) {
        if (item.isEmpty()) return;
        var entity = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), item);
        entity.setDefaultPickUpDelay();
        event.getDrops().add(entity);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        var tag = ContainerHelper.saveAllItems(new CompoundTag(), getItems(), registries);
        var archive=new net.minecraft.nbt.ListTag();
        for(var data:archived)archive.add(data.copy());
        tag.put("ArchivedModules",archive);
        tag.putLong("Locks",locks);
        for(int i=0;i<3;i++)if(plans[i]!=null && plans[i].length==ANCHORS){
            tag.putIntArray("Plan"+i,plans[i]);
            for(int j=0;j<ANCHORS;j++)if(plans[i][j]>=32)
                tag.putString("Kind"+i+"_"+j,Machines.find(plans[i][j]).id().toString());
        }
        var list=new net.minecraft.nbt.ListTag();
        for(var item:pending)if(!item.isEmpty())list.add(item.save(registries));
        tag.put("Recovery",list);
        tag.put("Storage", ContainerHelper.saveAllItems(new CompoundTag(), extra.getItems(), registries));
        for (int c = 0; c < ANCHORS; c++) {
            if (devices[c] == Station.NONE) continue;
            var record = new CompoundTag();
            record.putInt("Type",code(c));
            if(devices[c]==Station.MODULE){
                record.putString("Module",Machines.find(code(c)).id().toString());
                record.putString("Paid",BuiltInRegistries.ITEM.getKey(block(code(c))).toString());
            }
            record.putInt("Auto",flags[c]);
            record.putIntArray("Meters",values[c]);
            if(state[c]!=null)record.put("Private",state[c].copy());
            record.putInt("Work", work[c]);
            record.putInt("Duration", duration[c]);
            record.putInt("Fuel", fuel[c]);
            record.putInt("Capacity", capacity[c]);
            if (active[c] != null) record.putString("Active", active[c].toString());
            tag.put("Bay" + c, record);
        }
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        clearContent();
        observedClean = conflictShown = false;
        Arrays.fill(observed, null);
        Arrays.fill(devices, Station.NONE);
        extra.clearContent();
        locks=tag.getLong("Locks");
        for(int i=0;i<3;i++){
            plans[i]=tag.getIntArray("Plan"+i);
            if(plans[i].length!=ANCHORS)continue;
            for(int j=0;j<ANCHORS;j++)if(plans[i][j]>=32){
                var e=Machines.find(ResourceLocation.tryParse(tag.getString("Kind"+i+"_"+j)));
                if(e==null){plans[i]=null;break;}
                plans[i][j]=e.code();
            }
        }
        pending.clear();
        archived.clear();
        for(var data:tag.getList("ArchivedModules",10))archived.add(((CompoundTag)data).copy());
        for(var t:tag.getList("Recovery",10))ItemStack.parse(registries,t).ifPresent(pending::add);
        for(int i=0;i<ANCHORS;i++)clearBay(i);
        ContainerHelper.loadAllItems(tag.getCompound("Storage"), extra.getItems(), registries);
        ContainerHelper.loadAllItems(tag, getItems(), registries);
        for (int c = 0; c < ANCHORS; c++) {
            var record = tag.getCompound("Bay" + c);
            if (!free(c)) continue;
            int id=record.getInt("Type");
            if(id>=32){
                var e=Machines.find(ResourceLocation.tryParse(record.getString("Module")));
                if(e==null){
                    var saved=record.copy();
                    var paid=ResourceLocation.tryParse(saved.getString("Paid"));
                    if(paid!=null)BuiltInRegistries.ITEM.getOptional(paid).ifPresent(item->{
                        pending.add(item.getDefaultInstance());
                        saved.remove("Paid");
                    });
                    archived.add(saved);
                    for(int j=0;j<9;j++){
                        var lost=removeItemNoUpdate(index(c,j));
                        if(!lost.isEmpty())pending.add(lost);
                    }
                    continue;
                }
                id=e.code();
            }
            syncDevice(c,id);
            flags[c]=record.getInt("Auto")&31;
            if(record.getIntArray("Meters").length==4)values[c]=record.getIntArray("Meters");
            state[c]=record.getCompound("Private").copy();
            duration[c] = Math.max(0, record.getInt("Duration"));
            work[c] = Math.clamp(record.getInt("Work"), 0, duration[c]);
            capacity[c] = Math.max(0, record.getInt("Capacity"));
            fuel[c] = Math.clamp(record.getInt("Fuel"), 0, capacity[c]);
            active[c] = ResourceLocation.tryParse(record.getString("Active"));
        }
    }
}
