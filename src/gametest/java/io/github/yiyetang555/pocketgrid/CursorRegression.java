package io.github.yiyetang555.pocketgrid;

import java.util.List;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;

/** Replay the revision the client actually received, not the server-side counter. */
public final class CursorRegression {
    public static void run(GameTestHelper h, ServerPlayer p, List<ClientboundContainerSetContentPacket> updates) {
        p.openMenu(new SimpleMenuProvider((id,inv,owner)->new FurnaceMenu(id,inv),Component.literal("Test")));
        var menu=p.containerMenu;
        var panel=new WorkPanel(p.getInventory(),Expansion.ULTIMATE);
        panel.set(0,Station.FURNACE.code);
        panel.pack.setItem(0,new ItemStack(Items.RAW_IRON,10));
        panel.pack.extra.setItem(26,new ItemStack(Items.DIAMOND,9));
        menu.sendAllDataToRemote();
        int revision=updates.getLast().getStateId();
        var state=ExtraView.snapshot(panel,menu.containerId,null);
        for(int cell:new int[]{27,26}){
            int total=cell==27?10:9;
            for(int step=0;step<20;step++){
                int button=step%2==0?1:0;
                var click=new ExtraView.Click(menu.containerId,state.token(),revision,cell,button,"");
                int count=updates.size();
                click.dispatch(p,state);
                h.assertTrue(updates.size()>count,"Missing cursor acknowledgement");
                var ack=updates.getLast();
                revision=ack.getStateId();
                var stack=cell==27?panel.pack.getItem(0):panel.pack.extra.getItem(26);
                int hand=button==1?5:0;
                h.assertTrue(ack.getContainerId()==menu.containerId && revision==menu.getStateId()
                    && ack.getCarriedItem().getCount()==hand && menu.getCarried().getCount()==hand
                    && stack.getCount()==total-hand,"Cursor desync at step "+step);
                state=ExtraView.snapshot(panel,menu.containerId,state);
                h.assertTrue(!click.apply(p,state),"Stale click accepted");
            }
        }
        h.assertTrue(menu.slots.size()==39 && panel.pack.extra.getItem(26).is(Items.DIAMOND)
                && panel.pack.getItem(0).is(Items.RAW_IRON),"Host layout or item changed");
    }
}
