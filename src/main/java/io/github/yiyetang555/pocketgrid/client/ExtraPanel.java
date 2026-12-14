package io.github.yiyetang555.pocketgrid.client;

import io.github.yiyetang555.pocketgrid.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Foreign menus keep their original geometry. Only cover confirmed player cells. */
public final class ExtraPanel {
    private static ExtraPanel current;
    private static int captured=-1;
    private final AbstractContainerScreen<?> screen;
    private final WorkPanel panel;
    private final StationGrid grid;
    private ExtraView.State state;
    private final List<Tile> tiles=new ArrayList<>();
    private final List<Rect2i> backgrounds=new ArrayList<>();
    private int editorX,editorY;
    private boolean overlay,hidden;

    private record Tile(int x,int y,int size,int anchor,int extra) {
        boolean device(){return anchor>=0;}
        int local(int v){return v*(device()?54:18)/size;}
        boolean hit(int u,int v){return u>=x && v>=y && u<x+size && v<y+size;}
        int cell(int u,int v){
            if(!device())return extra;
            int dx=local(u-x)-3,dy=local(v-y)-3;
            return dx<0||dy<0||dx>=48||dy>=48 ? -1 : 27+Workshop.index(anchor,dy/16*3+dx/16);
        }
    }
    private ExtraPanel(AbstractContainerScreen<?> s,Expansion tier) {
        screen=s;
        var bag=Minecraft.getInstance().player.getInventory();
        panel=new WorkPanel(bag,tier);
        grid=new StationGrid(bag,panel);
    }
    static void close(ScreenEvent.Closing event){
        if(current!=null && current.screen==event.getScreen()){current=null;captured=-1;}
    }
    private static ExtraPanel get(AbstractContainerScreen<?> s){
        var player=Minecraft.getInstance().player;
        if(player==null || player.containerMenu!=s.getMenu())return null;
        var snapshot=ExtraView.view(s.getMenu());
        if(snapshot==null)return null;
        if(current==null || current.screen!=s || current.panel.tier.code!=snapshot.level())
            current=new ExtraPanel(s,Expansion.decode(snapshot.level()));
        if(current.state!=snapshot){
            current.state=snapshot;
            snapshot.load(current.panel);
        }
        current.layout();
        return current;
    }
    private void layout(){
        tiles.clear(); backgrounds.clear();overlay=false;
        int left=screen.getGuiLeft(),top=screen.getGuiTop(),w=screen.getXSize(),h=screen.getYSize();
        editorX=(screen.width-176)/2-left;
        editorY=(screen.height-54)/2-top-83;
        Slot[] cells=new Slot[27];
        var bag=Minecraft.getInstance().player.getInventory();
        for(var slot:screen.getMenu().slots){
            int i=slot.getContainerSlot()-9;
            if(slot.container==bag && i>=0 && i<27 && slot.isActive())cells[i]=slot;
        }
        if(screen.width<170 || screen.height<64)return;
        int ex=Math.clamp(cells[0]==null?(w-162)/2:cells[0].x-1,4-left,screen.width-left-166);
        int ey=h+7, height=panel.tier.slots*2;
        boolean below=height>0 && top+ey+height+4<=screen.height;
        var dock=new ArrayList<Integer>();
        for(int c=0;c<panel.tier.anchors();c++){
            if(panel.pack.at(c)==Station.NONE || panel.conflict(c))continue;
            int first=Workshop.index(c,0);
            if(c<7 && aligned(c,cells,left,top)){
                tiles.add(new Tile(cells[first].x-1,cells[first].y-1,54,c,-1));
            }else if(below && first>=27){
                tiles.add(new Tile(ex+first%9*18,ey+(first/9-3)*18,54,c,-1));
            }else dock.add(c);
        }
        var free=new ArrayList<Integer>();
        if(below) backgrounds.add(new Rect2i(ex-4,ey-4,170,height+8));
        for(int i=0;i<panel.tier.slots;i++){
            int c=panel.pack.covering(27+i);
            if(below){
                if(c>=21 && !panel.conflict(c))continue;
                tiles.add(new Tile(ex+i%9*18,ey+i/9*18,18,-1,i));
            }else if(c<0 || panel.conflict(c))free.add(i);
        }
        if(dock.isEmpty() && free.isEmpty())return;
        // Keep a full 3x3 together even when the device straddles two inventory sections.
        int right=screen.width-left-w;
        // Avoid the host menu's auxiliary tabs and clickable controls.
        for(var child:screen.children()){
            if(child instanceof net.minecraft.client.gui.components.AbstractWidget button && button.visible){
                if(button.getX()<screen.getGuiLeft() && button.getX()+button.getWidth()>screen.getGuiLeft()-90)
                    left=Math.min(left,Math.max(0,screen.getGuiLeft()-button.getX()-button.getWidth()));
                if(button.getX()>=screen.getGuiLeft()+w)
                    right=Math.min(right,button.getX()-screen.getGuiLeft()-w);
            }
        }
        boolean useRight=left<64 && right>left;
        int space=useRight?right:left;
        int gap=space>=89?30:6;
        int unit=Math.min(18,(space-gap-4)/3);
        int rows=dock.size()*3+(free.size()+2)/3;
        unit=Math.min(unit,(screen.height-10)/rows);
        if(unit<12){overlay=true;unit=Math.min(18,(screen.height-10)/rows);}
        if(unit<1)return;
        if(overlay && hidden)return;
        int x=overlay?5-screen.getGuiLeft():useRight?w+gap:-gap-3*unit;
        int y=Math.clamp(top+h-rows*unit,5,screen.height-5-rows*unit)-top;
        backgrounds.add(new Rect2i(x-4,y-4,unit*3+8,rows*unit+8));
        for(int c:dock){
            tiles.add(new Tile(x,y,3*unit,c,-1)); y+=3*unit;
        }
        for(int i=0;i<free.size();i++)tiles.add(new Tile(x+i%3*unit,y+i/3*unit,unit,-1,free.get(i)));
    }
    private boolean aligned(int c,Slot[] cells,int left,int top){
        var first=cells[c];
        if(first==null || first.x+left<1 || first.y+top<1 || first.x+left+53>screen.width || first.y+top+53>screen.height)return false;
        for(int i=0;i<9;i++){
            var slot=cells[Workshop.index(c,i)];
            if(slot==null || slot.x!=first.x+18*(i%3) || slot.y!=first.y+18*(i/3))return false;
        }
        return true;
    }
    public static List<Rect2i> areas(AbstractContainerScreen<?> screen){
        var v=get(screen);
        if(v==null)return List.of();
        return v.backgrounds.stream().map(b->new Rect2i(b.getX()+screen.getGuiLeft(),b.getY()+screen.getGuiTop(),b.getWidth(),b.getHeight())).toList();
    }
    static void render(ContainerScreenEvent.Render.Foreground e){
        var s=e.getContainerScreen();var v=get(s);
        if(v!=null)v.draw(e.getGuiGraphics(),e.getMouseX()-s.getGuiLeft(),e.getMouseY()-s.getGuiTop());
    }
    private ItemStack item(int cell){
        if(cell<0)return ItemStack.EMPTY;
        return cell<27?panel.pack.extra.getItem(cell):panel.pack.getItem(cell-27);
    }
    private void draw(GuiGraphics g,int mx,int my){
        var font=Minecraft.getInstance().font;
        g.pose().pushPose();
        g.pose().translate(0,0,30);
        for(var b:backgrounds){
            int x=b.getX(),y=b.getY(),w=b.getWidth(),h=b.getHeight();
            g.fill(x,y,x+w,y+h,0xff151515);
            g.fill(x+1,y+1,x+w-1,y+h-1,0xffc6c6c6);
            g.renderOutline(x+1,y+1,w-2,h-2,0xfff5f5f5);
            g.fill(x+2,y+1,x+w-2,y+3,0xff80b6ba);
        }
        Tile hovered=null;
        for(var t:tiles){
            boolean hit=t.hit(mx,my);
            if(hit)hovered=t;
            g.pose().pushPose();
            g.pose().translate(t.x,t.y,0);
            float scale=t.size/(t.device()?54f:18f);
            g.pose().scale(scale,scale,1);
            if(t.device()){
                int c=t.anchor;
                int dx=hit?t.local(mx-t.x):-1,dy=hit?t.local(my-t.y):-1;
                g.fill(0,0,54,54,StationRenderer.FACE);
                g.pose().pushPose();
                g.pose().translate(3,3,0);g.pose().scale(48f/54,48f/54,1);
                grid.renderer.draw(g,font,c,0,0,Math.floorDiv((dx-3)*9,8),Math.floorDiv((dy-3)*9,8),!grid.renderer.anvil.editing());
                g.pose().popPose();
                grid.renderer.frame(g,c,0,0);
                for(int i=0;i<9;i++){
                    int n=Workshop.index(c,i);
                    if(panel.pack.port(n)==Station.Port.UNUSED)continue;
                    g.pose().pushPose();g.pose().translate(4+i%3*16,4+i/3*16,0);
                    g.pose().scale(.875f,.875f,1);
                    stack(g,panel.pack.getItem(n),hit && t.cell(mx,my)==27+n);
                    g.pose().popPose();
                }
            }else{
                StationRenderer.well(g,0,0);
                g.pose().translate(1,1,0);
                if(panel.pack.covering(27+t.extra)>=0 && item(t.extra).isEmpty())StationRenderer.lock(g,0,0);
                else stack(g,item(t.extra),hit);
            }
            g.pose().popPose();
        }
        if(overlay){
            int x=2-screen.getGuiLeft(),y=2-screen.getGuiTop();
            g.fill(x,y,x+16,y+16,0xff293338);
            g.drawCenteredString(font,hidden?"+":"−",x+8,y+4,0xffffffff);
        }
        g.pose().translate(0,0,280);
        if(grid.renderer.anvil.editing()){
            g.pose().translate(editorX,editorY,0);
            grid.renderer.anvil.drawEditor(g,font,mx-editorX,my-editorY);
        }else if(hovered!=null && screen.getMenu().getCarried().isEmpty()){
            var t=hovered;var it=item(t.cell(mx,my));
            if(!it.isEmpty())g.renderTooltip(font,it,mx,my);
            else {
                var hint=t.device()?grid.hint(StationGrid.x(t.anchor)+t.local(mx-t.x),StationGrid.y(t.anchor)+t.local(my-t.y))
                     :StationRenderer.label(panel.pack.covering(t.extra+27)>=0?"reserved_extra":"extra");
                if(hint!=null)g.renderTooltip(font,hint,mx,my);
            }
        }
        g.pose().popPose();
    }
    private void stack(GuiGraphics g,ItemStack it,boolean hover){
        if(!it.isEmpty()){
            g.renderItem(it,0,0);
            g.renderItemDecorations(Minecraft.getInstance().font,it,0,0);
        }
        if(hover)g.fill(0,0,16,16,0x70ffffff);
    }
    private void send(int cell,int button){
        var menu=screen.getMenu();
        if(!ExtraView.begin(menu))return;
        PacketDistributor.sendToServer(new ExtraView.Click(menu.containerId,Math.abs(state.token()),menu.getStateId(),cell,button,""));
    }
    private boolean click(int x,int y,int button){
        if(grid.renderer.anvil.editing()){
            grid.renderer.anvil.editClick(x-editorX,y-editorY,button);return true;
        }
        if(overlay && x+screen.getGuiLeft()>=2 && y+screen.getGuiTop()>=2 && x+screen.getGuiLeft()<18 && y+screen.getGuiTop()<18){hidden=!hidden;return true;}
        for(var t:tiles)if(t.hit(x,y)){
            if(button>1)return true;
            if(t.device() && button==0 && grid.click(Minecraft.getInstance().font,
                    StationGrid.x(t.anchor)+t.local(x-t.x),StationGrid.y(t.anchor)+t.local(y-t.y),id->send(id,0)))return true;
            int cell=t.cell(x,y);
            if(cell<0 || (cell>=27 && panel.pack.port(cell-27)==Station.Port.UNUSED))return true;
            if(cell<27 && panel.pack.covering(cell+27)>=0 && item(cell).isEmpty())return true;
            send(cell,Screen.hasShiftDown() && screen.getMenu().getCarried().isEmpty()?2:button);
            return true;
        }
        for(var b:backgrounds)if(b.contains(x,y))return true;
        return false;
    }
    static void press(ScreenEvent.MouseButtonPressed.Pre e){
        captured=-1;
        if(!(e.getScreen() instanceof AbstractContainerScreen<?> s))return;
        var v=get(s);
        if(v!=null && v.click((int)e.getMouseX()-s.getGuiLeft(),(int)e.getMouseY()-s.getGuiTop(),e.getButton())){
            captured=e.getButton();e.setCanceled(true);
        }
    }
    static void release(ScreenEvent.MouseButtonReleased.Pre e){
        if(e.getButton()==captured){captured=-1;e.setCanceled(true);}
    }
    static void key(ScreenEvent.KeyPressed.Pre e){
        if(current!=null && current.screen==e.getScreen() && current.grid.renderer.anvil.editing()){
            current.grid.renderer.anvil.type(e.getKeyCode(),e.getScanCode(),e.getModifiers());e.setCanceled(true);
        }
    }
    static void character(ScreenEvent.CharacterTyped.Pre e){
        if(current!=null && current.screen==e.getScreen() && current.grid.renderer.anvil.editing()){
            current.grid.renderer.anvil.character(e.getCodePoint(),e.getModifiers());e.setCanceled(true);
        }
    }
}
