package io.github.yiyetang555.pocketgrid.client;

import io.github.yiyetang555.pocketgrid.*;
import io.github.yiyetang555.pocketgrid.api.client.PocketGridPanels;
import io.github.yiyetang555.pocketgrid.api.client.PocketGridPanels.*;
import java.util.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** One session per renderer. No page state is stored in a player's save. */
final class AddonPages {
    private static final java.util.Map<String,net.minecraft.resources.ResourceLocation> remembered=new java.util.HashMap<>();
    private final List<Entry> entries = PocketGridPanels.entries();
    private final Active[] selected = new Active[Workshop.ANCHORS];
    private record Active(Entry entry, Page page) {}
    private record Snapshot(Station station, int anchor, int progress, int energy, ItemStack[] stacks) implements View {
        public ItemStack item(int cell) { return stacks[Objects.checkIndex(cell,9)].copy(); }
    }
    private static View view(WorkPanel p,int c) {
        ItemStack[] stacks = new ItemStack[9];
        for (int i=0;i<9;i++) stacks[i] = p.pack.getItem(Workshop.index(c,i)).copy();
        return new Snapshot(p.pack.at(c),c,p.progress(c),p.energy(c),stacks);
    }
    private Active active(WorkPanel p,int c) {
        Active a = selected[c];
        if(a==null&&!entries.isEmpty()&&!p.conflict(c)){
            var id=remembered.get(p.pack.at(c).name()+":"+c);
            if(id!=null)for(Entry e:entries)if(e.host()==p.pack.at(c)&&e.id().equals(id)){
                try{a=selected[c]=new Active(e,Objects.requireNonNull(e.factory().get()));}
                catch(RuntimeException ex){failed(c,e,ex);}
                break;
            }
        }
        if (a != null && (a.entry.host() != p.pack.at(c) || p.conflict(c))) selected[c] = null;
        return selected[c];
    }
    private void failed(int c, Entry e, RuntimeException ex) {
        selected[c] = null;
        remembered.remove(e.host().name()+":"+c);
        System.getLogger("pocketgrid").log(System.Logger.Level.WARNING,"Disabled page " + e.id(),ex);
    }

    boolean click(WorkPanel p,int c,int x,int y) {
        if (entries.isEmpty() || p.conflict(c)) return false;
        Station host = p.pack.at(c);
        if (host.port(y/18*3+x/18) != Station.Port.UNUSED) return false;
        Active old = active(p,c);
        if (Screen.hasAltDown()) {
            int first = old == null ? 0 : entries.indexOf(old.entry)+1;
            for (int i=first;i<entries.size();i++) {
                Entry e = entries.get(i);
                if (e.host() == host) {
                    try { selected[c] = new Active(e,Objects.requireNonNull(e.factory().get())); remembered.put(host.name()+":"+c,e.id()); }
                    catch (RuntimeException ex) { failed(c,e,ex); }
                    return true;
                }
            }
            selected[c] = null;
            remembered.remove(host.name()+":"+c);return old != null;
        }
        if (old == null) return false;
        try { old.page.click(view(p,c),x,y); }
        catch (RuntimeException ex) { failed(c,old.entry,ex); }
        return true;
    }
    boolean draw(WorkPanel p,GuiGraphics g,Font font,int c,int x,int y,int mx,int my,boolean interactive) {
        Active a = active(p,c);
        if (a == null) return false;
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate((float)x,(float)y,0F);
            g.fill(0,0,54,54,StationRenderer.FACE);
            a.page.draw(view(p,c),g,font,mx,my,interactive);
            for(int i=0;i<9;i++) if(a.entry.host().port(i)!=Station.Port.UNUSED)
                StationRenderer.well(g,i%3*18,i/3*18);
        } catch (RuntimeException ex) {
            failed(c,a.entry,ex);
            return false;
        } finally { pose.popPose(); }
        return true;
    }
    Component hint(WorkPanel p,int c,int x,int y) {
        if (x<0 || y<0 || x>=54 || y>=54) return null;
        Active a = active(p,c);
        if (entries.isEmpty() || p.conflict(c)) return null;
        Station host = p.pack.at(c);
        if (host.port(y/18*3+x/18)!=Station.Port.UNUSED) return null;
        if (Screen.hasAltDown()) {
            for (Entry e : entries) if (e.host()==host) return Component.translatable("pocketgrid.panel.cycle_page");
        }
        if (a == null) return null;
        try {
            Component tip = a.page.hint(view(p,c),x,y);
            return tip == null ? Component.literal(a.entry.id().toString()) : tip;
        } catch (RuntimeException ex) {
            failed(c,a.entry,ex);
            return null;
        }
    }
}
