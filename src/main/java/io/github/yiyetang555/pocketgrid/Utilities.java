package io.github.yiyetang555.pocketgrid;
import io.github.yiyetang555.pocketgrid.api.Machines;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.player.Player;
final class Utilities {
    // The next menu replaces the current screen directly, without grabbing the mouse in between.
    private record EnderProvider(net.minecraft.network.chat.Component title) implements MenuProvider {
        public net.minecraft.network.chat.Component getDisplayName(){return title;}
        public boolean shouldTriggerClientSideContainerClosingOnOpen(){return false;}
        public ChestMenu createMenu(int window,net.minecraft.world.entity.player.Inventory inv,Player owner){
            return ChestMenu.threeRows(window,inv,owner.getEnderChestInventory());
        }
    }
    private static final java.util.Set<AbstractContainerMenu> opened=
        java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    static boolean portable(AbstractContainerMenu menu){return opened.contains(menu);}
    static void install(){
        Item[] items={Items.STONECUTTER,Items.CARTOGRAPHY_TABLE,Items.LOOM,Items.ENDER_CHEST,Items.JUKEBOX,Items.BEACON};
        for(int i=0;i<items.length;i++)add(32+i,items[i],i<3?2:i<5?3:4);
    }
    static void add(int id,Item item,int tier){
        Machines.register(id,PocketGrid.id("utility_"+id),new Machines.Machine(){
            public Item block(){return item;}
            public int tier(){return tier;}
            public int limit(int i){return id>=36&&i==0?1:0;}
            public boolean accepts(int i,ItemStack stack){
                return id==36?stack.has(DataComponents.JUKEBOX_PLAYABLE):stack.is(ItemTags.BEACON_PAYMENT_ITEMS);
            }
            public void click(Machines.Context ctx,int i){
                var p=ctx.player();
                if(id==36){
                    var song=JukeboxSong.fromStack(p.registryAccess(),ctx.get(0));
                    p.connection.send(new ClientboundStopSoundPacket(null,SoundSource.RECORDS));
                    if(i!=8&&song.isPresent())p.playNotifySound(song.get().value().soundEvent().value(),SoundSource.RECORDS,1,1);
                    return;
                }
                if(id==37){
                    if(i<3||!accepts(0,ctx.get(0)))return;
                    var effect=switch(i){
                        case 3->MobEffects.MOVEMENT_SPEED;
                        case 4->MobEffects.DIG_SPEED;
                        case 5->MobEffects.DAMAGE_RESISTANCE;
                        case 6->MobEffects.JUMP;
                        case 7->MobEffects.DAMAGE_BOOST;
                        default->MobEffects.REGENERATION;
                    };
                    if(p.addEffect(new MobEffectInstance(effect,3600,0)))ctx.set(0,ItemStack.EMPTY);
                    return;
                }
                if (id==35 && p.containerMenu instanceof ExpandedChestMenu chest && chest.portableEnder()) {
                    chest.returnToBag(p);
                    return;
                }
                var access=ContainerLevelAccess.create(p.level(),p.blockPosition());
                var result=p.openMenu(id==35 ? new EnderProvider(item.getDescription()) : new net.minecraft.world.SimpleMenuProvider((window,inv,owner)->switch(id){
                    case 32->new StonecutterMenu(window,inv,access){public boolean stillValid(Player who){return who==owner&&who.isAlive();}};
                    case 33->new CartographyTableMenu(window,inv,access){public boolean stillValid(Player who){return who==owner&&who.isAlive();}};
                    case 34->new LoomMenu(window,inv,access){public boolean stillValid(Player who){return who==owner&&who.isAlive();}};
                    default->throw new IllegalStateException("Unknown utility "+id);
                },item.getDescription()));
                if(result.isPresent() && p.containerMenu.containerId==result.getAsInt()){
                    opened.add(p.containerMenu);
                    if(id==35 && p.containerMenu instanceof ExpandedChestMenu chest) chest.markPortableEnder();
                }
            }
        });
    }
}
