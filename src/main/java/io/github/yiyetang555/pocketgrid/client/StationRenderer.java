package io.github.yiyetang555.pocketgrid.client;

import io.github.yiyetang555.pocketgrid.PocketGrid;
import io.github.yiyetang555.pocketgrid.Station;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.item.SmithingTemplateItem;
import io.github.yiyetang555.pocketgrid.WorkPanel;
import io.github.yiyetang555.pocketgrid.Workshop;
import java.util.List;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Pure client view. Only the menu owns slots, progress and recipe selection. */
final class StationRenderer {
    final AddonPages pages = new AddonPages();
    private static final ResourceLocation BREWING_GUI =
        ResourceLocation.withDefaultNamespace("textures/gui/container/brewing_stand.png");
    private static final ResourceLocation INGREDIENT_HINT =
        PocketGrid.id("empty_slot_brewing_ingredient");
    static final int FACE = 0xffcdcac3;
    private static final int EDGE = 0xff515151;
    private static final int LIGHT = 0xffffffff;
    private static final int TRACK = 0xff737373;
    private static final int DARK = 0xff303030;
    private final Inventory inventory;
    private final WorkPanel panel;
    final AnvilView anvil;
    private final int[] choices;
    private final GrindView[] grinds = new GrindView[Workshop.ANCHORS];
    private record GrindView(ItemStack a, ItemStack b, ItemStack preview) {}

    StationRenderer(Inventory inventory, WorkPanel panel) {
        this.inventory = inventory;
        this.panel = panel;
        this.anvil = new AnvilView(inventory, panel);
        var options=new java.util.ArrayList<Integer>();
        for(int n:new int[]{1,5,6,12,2,4,7,10})if(Workshop.allowed(n,panel.tier))options.add(n);
        for(var e:io.github.yiyetang555.pocketgrid.api.Machines.entries())
            if(e.machine().tier()<=panel.tier.code)options.add(e.code());
        options.add(WorkPanel.REMOVE);
        choices=options.stream().mapToInt(Integer::intValue).toArray();
    }


    static Component label(String key, Object... values) {
        return Component.translatable("pocketgrid.panel." + key, values);
    }

    private static void bevel(GuiGraphics g, int x, int y, int w, int h,
                              int base, int top, int bottom) {
        g.fill(x, y, x + w, y + h, base);
        g.fill(x, y, x + w - 1, y + 1, top);
        g.fill(x, y + 1, x + 1, y + h - 1, top);
        g.fill(x + w - 1, y + 1, x + w, y + h, bottom);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, bottom);
    }

    static void well(GuiGraphics g, int x, int y) {
        bevel(g, x, y, 18, 18, 0xff8b8b8b, 0xff373737, LIGHT);
    }

    private static void key(GuiGraphics g, int x, int y, int w, int h,
                            boolean active, boolean hovered) {
        g.fill(x, y, x + w, y + h, 0xff242424);
        int face = !active ? 0xff525252 : hovered ? 0xff536da0 : 0xff808080;
        bevel(g, x + 1, y + 1, w - 2, h - 2, face,
              hovered && active ? 0xffcedefa : 0xffaaaaaa, 0xff404040);
    }

    private static void bar(GuiGraphics g, int x, int y, int width, int height,
                            int percent, int color) {
        g.fill(x, y, x + width, y + height, TRACK);
        int n = width * Mth.clamp(percent, 0, 100) / 100;
        if (n > 0) g.fill(x, y, x + n, y + height, color);
    }

    private static void arrow(GuiGraphics g, int x, int y, int progress) {
        for (int i = 0; i < 16; i++) {
            int dy = i < 9 ? 1 : 15 - i;
            int color = (i * 100 < 16 * progress) ? LIGHT : 0xff868686;
            g.fill(x + i, y - dy, x + i + 1, y + dy + 1, color);
        }
    }

    private static void check(GuiGraphics g, int cx, int cy, boolean ready) {
        int color = ready ? 0xffbcff84 : 0xffa4a4a4;
        for (int i = 0; i < 4; i++) g.fill(cx-5+i,cy-1+i,cx-3+i,cy+1+i,color);
        for (int i = 0; i < 8; i++) g.fill(cx-2+i,cy+2-i,cx+i,cy+4-i,color);
    }

    private static void center(GuiGraphics g, Font font, Component s, int cx, int y,
                               int available, int color, boolean shadow) {
        int w = font.width(s);
        if (w < 1) return;
        float scale = Math.min(1.0F, (float) available / w);
        g.pose().pushPose();
        g.pose().translate(cx, y + (1 - scale) * font.lineHeight / 2, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, s, -w / 2, 0, color, shadow);
        g.pose().popPose();
    }

    private static boolean inside(int x, int y) {
        return x >= 0 && x < 54 && y >= 0 && y < 54;
    }

    private ItemStack grindPreview(int c) {
        var a = panel.pack.getItem(Workshop.index(c,0));
        var b = panel.pack.getItem(Workshop.index(c,6));
        var cached = grinds[c];
        if (cached == null || !ItemStack.matches(cached.a,a) || !ItemStack.matches(cached.b,b)) {
            grinds[c] = new GrindView(a.copy(),b.copy(),panel.pack.grindPreview(inventory,c));
        }
        return grinds[c].preview;
    }

    private void shadow(GuiGraphics g, int x, int y, int c, int cell, String fallback,
                        List<ResourceLocation> options) {
        if (!panel.pack.getItem(Workshop.index(c, cell)).isEmpty()) return;
        var icon = options.isEmpty() ? ResourceLocation.withDefaultNamespace("item/empty_slot_" + fallback)
                : options.get(Math.floorMod(inventory.player.tickCount / 30, options.size()));
        var sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(icon);
        g.blit(x + 1 + (cell % 3) * 18, y + 1 + (cell / 3) * 18, 0, 16, 16, sprite);
    }

    /** Sample only the empty 16px interiors from the active brewing stand resource.
     * A reagent has no vanilla hint, so it gets a separate, replaceable GUI sprite. */
    private void brewingSlot(GuiGraphics g, int x, int y, int start, int cell) {
        well(g, x, y);
        if (!panel.pack.getItem(Workshop.index(start, cell)).isEmpty()) return;
        switch (Station.BREWER.port(cell)) {
            case POWDER -> g.blit(BREWING_GUI, x + 1, y + 1, 17, 17, 16, 16);
            case REAGENT -> g.blitSprite(INGREDIENT_HINT, x + 1, y + 1, 16, 16);
            case BOTTLE -> g.blit(BREWING_GUI, x + 1, y + 1, 56, 51, 16, 16);
            default -> { }
        }
    }

    private void smithShadows(GuiGraphics g, int x, int y, int start) {
        var stack = panel.pack.getItem(Workshop.index(start, 0));
        var template = stack.getItem() instanceof SmithingTemplateItem t ? t : null;
        shadow(g, x, y, start, 0, "smithing_template_netherite_upgrade", List.of());
        shadow(g, x, y, start, 1, "pickaxe", template == null
                ? List.of(net.minecraft.world.inventory.InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE)
                : template.getBaseSlotEmptyIcons());
        shadow(g, x, y, start, 2, "ingot", template == null ? List.of() : template.getAdditionalSlotEmptyIcons());
    }

    void draw(GuiGraphics g, Font font, int start, int x, int y,
              int mx, int my, boolean interactive) {
        if (pages.draw(panel,g,font,start,x,y,mx,my,interactive)) return;
        Station station = panel.pack.at(start);
        if (station == Station.NONE) return;
        if (panel.conflict(start)) {
            for (int i = 0; i < 9; i++) {
                int u = x + 18 * (i % 3), v = y + 18 * (i / 3);
                if (!panel.pack.storageItem(inventory, Workshop.index(start, i)).isEmpty()) {
                    bevel(g, u, v, 18, 18, 0xff996043, 0xff55331c, 0xffffd892);
                } else lock(g, u + 1, v + 1);
            }
            return;
        }
        g.fill(x, y, x + 54, y + 54, FACE);
        if(station==Station.MODULE){
            g.pose().pushPose();
            try {g.pose().translate(x,y,0);module(g,font,start,mx,my,interactive);}
            finally {g.pose().popPose();}
            return;
        }
        int progress = Mth.clamp(panel.progress(start), 0, 100);
        int power = Mth.clamp(panel.energy(start), 0, 100);
        if (station.furnace()) {
            well(g, x, y);
            well(g, x, y + 36);
            well(g, x + 36, y + 18);
            g.renderFakeItem(new ItemStack(station.block), x + 36, y + 1);
            FurnaceGauge.draw(g, station, x, y, power, progress);
            center(g, font, Component.literal(progress + "%"), x + 36, y + 41, 31, DARK, false);
        } else if (station == Station.BREWER) {
            brewingSlot(g, x, y, start, 0);
            brewingSlot(g, x + 18, y, start, 1);
            g.renderFakeItem(new ItemStack(Items.BREWING_STAND), x + 37, y + 1);
            bar(g, x + 3, y + 21, 12, 3, power, 0xffffb234);
            bar(g, x + 18, y + 20, 33, 5, progress, 0xffae53c4);
            g.fill(x + 9, y + 31, x + 46, y + 32, TRACK);
            g.fill(x + 27, y + 26, x + 28, y + 31, TRACK);
            for (int i = 0; i < 3; i++) {
                int u = x + i * 18;
                g.fill(u + 9, y + 32, u + 10, y + 36, TRACK);
                brewingSlot(g, u, y + 36, start, 6 + i);
            }
        } else if (station == Station.ENCHANTER) {
            for (int i = 0; i < 3; i++) well(g, x + 18*i, y);
            shadow(g, x, y, start, 0, "pickaxe", List.of());
            shadow(g, x, y, start, 1, "lapis_lazuli", List.of());
            var shelves = panel.pack.getItem(Workshop.index(start,2));
            if (shelves.isEmpty()) {
                g.fill(x + 39, y + 3, x + 51, y + 15, 0xff555555);
                for (int j = 0; j < 2; j++) g.fill(x + 40, y + 4 + 6*j, x + 50, y + 8 + 6*j, 0xff909090);
                for (int j = 0; j < 3; j++) g.fill(x + 42 + 3*j, y + 4, x + 43 + 3*j, y + 14, 0xff555555);
            }
            g.renderFakeItem(new ItemStack(Items.ENCHANTING_TABLE), x + 1, y + 21);
            center(g,font,Component.literal(shelves.getCount()+"/15"),x + 9,y + 40,17,DARK,false);
            var lapis = panel.pack.getItem(Workshop.index(start,1));
            for (int n = 0; n < 3; n++) {
                int cost = panel.offer(start,n,0), v = y + 19 + 12*n;
                boolean ready = cost > 0 && inventory.player.experienceLevel >= Math.max(cost,n+1)
                        && lapis.is(Items.LAPIS_LAZULI) && lapis.getCount() > n;
                key(g,x+19,v,35,11,ready,interactive && enchantChoice(mx,my)==n);
                center(g,font,Component.literal(new String[]{"I","II","III"}[n]),x+27,v+2,11,
                        ready ? 0xffc6deff : 0xffbbbbbb,true);
                center(g,font,Component.literal(cost == 0 ? "–" : String.valueOf(cost)),x+44,v+2,16,
                        ready ? 0xffb1ff63 : cost > 0 ? 0xffffa9a9 : 0xffaaaaaa,true);
            }
        } else if (station.anvil()) {
            well(g, x, y);
            well(g, x + 36, y);
            well(g, x + 18, y + 36);
            shadow(g, x, y, start, 0, "pickaxe", List.of());
            shadow(g, x, y, start, 2, "ingot", List.of());
            g.fill(x + 22, y + 8, x + 32, y + 10, EDGE);
            g.fill(x + 26, y + 4, x + 28, y + 14, EDGE);
            g.renderFakeItem(new ItemStack(station.block), x + 1, y + 37);
            var quote = anvil.quote(start);
            boolean rename = !panel.pack.getItem(Workshop.index(start, 0)).isEmpty();
            boolean room = panel.pack.getItem(Workshop.index(start, 7)).isEmpty();
            boolean ready = room && quote.ready(inventory.player.experienceLevel);
            key(g, x + 1, y + 19, 17, 16, rename, interactive && mx >= 0 && mx < 18 && my >= 18 && my < 36);
            // A pencil and a check mark leave space around the two small actions.
            int ink = rename ? 0xffffd574 : 0xffaaaaaa;
            for (int i = 0; i < 7; i++) g.fill(x+5+i,y+29-i,x+8+i,y+32-i,ink);
            g.fill(x+4,y+31,x+6,y+33,0xffeeeeee);
            g.fill(x+12,y+22,x+15,y+25,rename ? 0xffff9686 : 0xff888888);
            if (quote.cost() > 0) {
                bevel(g, x + 19, y + 20, 16, 14, 0xff383838, EDGE, LIGHT);
                center(g, font, Component.literal(quote.cost() >= 40 ? "40+" : String.valueOf(quote.cost())),
                        x + 27, y + 23, 14, ready ? 0xffa8ff5d : 0xffff8888, false);
            } else {
                g.fill(x + 26, y + 21, x + 28, y + 29, EDGE);
                for (int i = 0; i < 5; i++) g.fill(x + 22 + i, y + 28 + i, x + 32 - i, y + 29 + i, EDGE);
            }
            if (room && !quote.result().isEmpty()) {
                bevel(g, x + 36, y + 18, 18, 18, 0xff696969, EDGE, LIGHT);
                g.renderFakeItem(quote.result(), x + 37, y + 19);
            }
            key(g, x + 36, y + 36, 17, 17, ready, interactive && mx >= 36 && mx < 54 && my >= 36 && my < 54);
            check(g, x+44, y+45, ready);
        } else if (station == Station.SMITH) {
            for (int i = 0; i < 3; i++) well(g, x + 18 * i, y);
            smithShadows(g, x, y, start);
            well(g, x + 18, y + 36);
            g.renderFakeItem(new ItemStack(Items.SMITHING_TABLE), x + 1, y + 37);
            var result = panel.pack.smithPreview(inventory.player.level(), start);
            boolean ready = !result.isEmpty() && panel.pack.getItem(Workshop.index(start, 7)).isEmpty();
            if (!result.isEmpty()) {
                bevel(g, x + 1, y + 19, 16, 16, 0xff686868, EDGE, LIGHT);
                g.renderFakeItem(result, x + 1, y + 19);
            }
            int color = ready ? LIGHT : 0xff828282;
            g.fill(x + 25, y + 20, x + 29, y + 28, color);
            for (int i = 0; i < 7; i++) g.fill(x + 20 + i, y + 27 + i, x + 34 - i, y + 28 + i, color);
            key(g, x + 36, y + 19, 17, 34, ready, interactive && mx >= 36 && mx < 54 && my >= 18 && my < 54);
            check(g,x+44,y+36,ready);
        } else if (station == Station.GRINDSTONE) {
            well(g, x, y);
            well(g, x, y + 36);
            well(g, x + 36, y + 18);
            g.renderFakeItem(new ItemStack(Items.GRINDSTONE), x + 37, y + 1);
            g.fill(x + 4, y + 26, x + 14, y + 28, EDGE);
            g.fill(x + 8, y + 22, x + 10, y + 32, EDGE);
            ItemStack sample = grindPreview(start);
            boolean ready = !sample.isEmpty() && panel.pack.getItem(Workshop.index(start,5)).isEmpty();
            if (!sample.isEmpty()) {
                bevel(g,x+19,y+1,16,16,0xff717171,EDGE,LIGHT);
                g.renderFakeItem(sample,x+19,y+1);
            }
            arrow(g, x + 19, y + 26, ready ? 100 : 0);
            key(g, x + 19, y + 37, 34, 16, ready, interactive && mx >= 18 && mx < 54 && my >= 36 && my < 54);
            check(g,x+36,y+45,ready);
        }
    }

    static int enchantChoice(int x, int y) {
        return x >= 19 && x < 54 && y >= 19 && y < 54 && (y-19)%12 < 11 ? (y-19)/12 : -1;
    }

    /** The outer contour occupies its own two pixels. One more pixel separates the wells. */
    void frame(GuiGraphics g, int start, int x, int y) {
        boolean warning = panel.conflict(start);
        int edge = warning ? 0xff782200 : 0xff54412c;
        int accent = warning ? 0xffff7946 : 0xffedb754;
        g.renderOutline(x, y, 54, 54, edge);
        g.renderOutline(x + 1, y + 1, 52, 52, accent);
        if (!warning) {
            g.renderOutline(x + 2, y + 2, 50, 50, FACE);
            g.fill(x+1,y+1,x+53,y+2,0xffffdb82);
        }
    }

    static void lock(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 16, y + 16, 0x99373331);
        g.fill(x + 5, y + 3, x + 11, y + 4, 0xffbab3a6);
        g.fill(x + 5, y + 4, x + 6, y + 7, 0xffbab3a6);
        g.fill(x + 10, y + 4, x + 11, y + 7, 0xffbab3a6);
        g.fill(x + 4, y + 7, x + 12, y + 13, 0xffd1b06a);
        g.fill(x + 7, y + 9, x + 9, y + 11, EDGE);
    }

    private int page;
    void cycle(int step){page=Math.floorMod(page+step,(choices.length+17)/18);}
    int pick(int x,int y){
        if(x<0||y<0||x>=162||y>=54)return -1;
        if(y>=36)return 40000+x/18;
        int i=18*page+y/18*9+x/18;
        return i<choices.length?choices[i]:-1;
    }
    boolean available(int id){
        if(id>=40000)return true;
        if(id==WorkPanel.REMOVE)return panel.pack.any();
        if(panel.pack.material(inventory,id,panel.tier)<0)return false;
        for(int i=0;i<panel.tier.anchors();i++)if(panel.pack.free(i)&&panel.pack.unlocked(i)&&panel.pack.vacant(inventory,i))return true;
        return false;
    }
    private static Component name(int id){
        if(id>=40000)return label("tool"+(id-40000));
        return id==WorkPanel.REMOVE?label("remove"):Workshop.block(id).getDescription();
    }
    void palette(GuiGraphics g,Font font,int x,int y,int mx,int my){
        g.fill(x,y,x+162,y+panel.tier.rows()*18,0x99000000);
        String[] tools={"<",">","M","R","1","2","3","L","?"};
        for(int i=0;i<27;i++){
            int u=x+18*(i%9),v=y+18*(i/9),id=pick(u-x,v-y);
            if(id<0)continue;
            boolean ok=available(id);
            key(g,u,v,18,18,ok,id==pick(mx,my));
            if(id>=40000)center(g,font,Component.literal(tools[i-18]),u+9,v+5,15,LIGHT,true);
            else g.renderFakeItem(new ItemStack(id==WorkPanel.REMOVE?Items.IRON_PICKAXE:Workshop.block(id)),u+1,v+1);
            if(!ok)g.fill(u+1,v+1,u+17,v+17,0x88000000);
        }
    }
    Component paletteHint(int x,int y){
        int id=pick(x,y);
        return id<0?null:available(id)?name(id):label("needs",name(id));
    }

    private io.github.yiyetang555.pocketgrid.api.client.MachineFaces.View view(int c){
        return new io.github.yiyetang555.pocketgrid.api.client.MachineFaces.View(){
            public ItemStack item(int i){return panel.pack.getItem(Workshop.index(c,java.util.Objects.checkIndex(i,9))).copy();}
            public int meter(int i){return panel.pack.meter(c,i);}
        };
    }
    private static final List<net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect>> effects=List.of(
        MobEffects.MOVEMENT_SPEED,MobEffects.DIG_SPEED,MobEffects.DAMAGE_RESISTANCE,
        MobEffects.JUMP,MobEffects.DAMAGE_BOOST,MobEffects.REGENERATION);
    // A preview belongs to this screen only. Only confirmation sends an action.
    private final int[] selected = new int[Workshop.ANCHORS];
    private boolean paid(int c){return !panel.pack.getItem(Workshop.index(c,0)).isEmpty();}
    private boolean returning(){
        return inventory.player.containerMenu instanceof io.github.yiyetang555.pocketgrid.ExpandedChestMenu chest
                && chest.portableEnder();
    }
    void beaconClick(int c,int cell,java.util.function.IntConsumer send){
        if(!inventory.player.containerMenu.getCarried().isEmpty())return;
        if(cell>=3)selected[c]=cell;
        else if(cell==1)selected[c]=0;
        else if(cell==2 && selected[c]>=3 && paid(c)){
            send.accept(WorkPanel.button(21+selected[c],c));
            selected[c]=0;
        }
    }
    private void beacon(GuiGraphics g,int c,int mx,int my,boolean active){
        int hover=active && inside(mx,my)?my/18*3+mx/18:-1;
        int choice=selected[c];
        boolean ready=choice>=3 && paid(c);
        g.fill(0,0,54,54,0xff243637);
        key(g,19,1,16,16,choice!=0,hover==1);
        if(choice==0)g.renderFakeItem(new ItemStack(Items.BEACON),19,1);
        else for(int i=0;i<7;i++){
            g.fill(23+i,5+i,25+i,7+i,0xffffbbbb);
            g.fill(29-i,5+i,31-i,7+i,0xffffbbbb);
        }
        bevel(g,37,1,16,16,ready?(hover==2?0xff368c82:0xff266c61):0xff475153,
                ready?0xff92f8dc:0xff757f80,0xff142728);
        int ink=ready?0xffdefff2:0xff91999b;
        for(int i=0;i<4;i++)g.fill(39+i,8+i,41+i,10+i,ink);
        for(int i=0;i<8;i++)g.fill(42+i,11-i,44+i,13-i,ink);
        var atlas=Minecraft.getInstance().getMobEffectTextures();
        for(int i=0;i<6;i++){
            int x=18*(i%3)+1,y=18*(i/3)+19;
            boolean on=choice==3+i, hot=hover==3+i;
            bevel(g,x,y,16,16,on?0xff217d74:hot?0xff708b93:0xff48585c,
                    on?0xff95ffeb:hot?LIGHT:0xff809092,on?0xff54d9c3:0xff16262a);
            g.blit(x+2,y+2,0,12,12,atlas.get(effects.get(i)));
        }
    }
    private void module(GuiGraphics g,Font font,int c,int mx,int my,boolean active){
        int code=panel.pack.code(c);
        var entry=io.github.yiyetang555.pocketgrid.api.Machines.find(code);
        if(entry==null)return;
        var face=io.github.yiyetang555.pocketgrid.api.client.MachineFaces.get(entry.id());
        if(face!=null)face.draw(view(c),g,font,mx,my,active);
        else if(code==37){
            beacon(g,c,mx,my,active);
        }else{
            key(g,18,18,18,18,true,active&&mx>=18&&mx<36&&my>=18&&my<36);
            g.renderFakeItem(new ItemStack(entry.machine().block()),19,19);
            if(code==35 && returning()){
                g.fill(20,38,34,40,0xff245556);
                for(int i=0;i<5;i++)g.fill(19+i,38-i,21+i,40+i,0xff245556);
            }
            if(code==36)g.fill(41,41,49,49,0xff882222);
        }
        for(int i=0;i<9;i++)if(entry.machine().limit(i)>0)well(g,i%3*18,i/3*18);
    }

    Component hint(int start, int x, int y) {
        Component pageHint = pages.hint(panel,start,x,y);
        if (pageHint != null) return pageHint;
        if (!inside(x, y)) return null;
        Station s = panel.pack.at(start);
        if (s == Station.NONE) return null;
        if (panel.conflict(start)) return label("conflict");
        int cell = (y / 18) * 3 + x / 18;
        if (!panel.pack.getItem(Workshop.index(start, cell)).isEmpty()) return null;
        if(s==Station.MODULE){
            var entry=io.github.yiyetang555.pocketgrid.api.Machines.find(panel.pack.code(start));
            if(entry==null)return label("blocked");
            var face=io.github.yiyetang555.pocketgrid.api.client.MachineFaces.get(entry.id());
            if(face!=null)return face.hint(view(start),cell);
            if(entry.code()==35)return cell==4?(returning()?label("back"):entry.machine().block().getDescription()):null;
            if(entry.code()==37){
                if(cell==0)return label("beacon0");
                if(cell==1)return selected[start]==0?label("beacon1"):Component.translatable("gui.cancel");
                if(cell==2)return selected[start]==0?label("beacon2"):!paid(start)?label("beacon0"):
                        label("activate",label("beacon"+selected[start]));
                return label("duration",label("beacon"+cell));
            }
            if(entry.code()==36)return label("disc");
            return entry.machine().block().getDescription();
        }
        if (s.furnace()) return switch (cell) {
            case 0 -> label(s == Station.SMOKER ? "smoke_input" : s == Station.BLAST ? "blast_input" : "smelt");
            case 6 -> label("fuel");
            case 5 -> label("out");
            default -> label("heat_status", name(s.code), panel.progress(start), panel.energy(start));
        };
        if (s == Station.BREWER) return switch (cell) {
            case 0 -> label("powder");
            case 1 -> label("reagent", Items.NETHER_WART.getDescription());
            case 6, 7, 8 -> label("bottle");
            default -> label("brew_status", panel.progress(start), panel.energy(start) / 5);
        };
        if (s == Station.ENCHANTER) {
            if (y < 18) return label(cell == 0 ? "enchant_input" : cell == 1 ? "lapis" : "shelves");
            int n = enchantChoice(x,y);
            if (n < 0) return label("shelf_power", panel.pack.getItem(Workshop.index(start,2)).getCount());
            int cost = panel.offer(start,n,0);
            if (cost == 0) return label("no_offer");
            var registry = inventory.player.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
            var clue = registry.asHolderIdMap().byId(panel.offer(start,n,1) - 1);
            var hint = clue == null ? label("enchant") : net.minecraft.world.item.enchantment.Enchantment.getFullname(
                    clue, panel.offer(start,n,2));
            return label("offer", hint, cost, n+1, n+1);
        }
        if (s.anvil()) {
            var quote = anvil.quote(start);
            return switch (cell) {
                case 0 -> label("repair_input");
                case 2 -> label("repair_donor");
                case 3 -> label("rename_hint");
                case 6 -> new ItemStack(s.block).getHoverName();
                case 7 -> label("out");
                default -> !panel.pack.getItem(Workshop.index(start, 7)).isEmpty() ? label("take_first")
                        : quote.cost() >= 40 ? Component.translatable("container.repair.expensive")
                        : quote.result().isEmpty() ? label("repair_help")
                        : label(quote.ready(inventory.player.experienceLevel) ? "repair_price" : "repair_short",
                            quote.result().getHoverName(), quote.cost());
            };
        }
        if (s == Station.SMITH) return switch (cell) {
            case 0 -> label("template");
            case 1 -> label("base");
            case 2 -> label("addition");
            case 7 -> label("out");
            default -> {
                var result = panel.pack.smithPreview(inventory.player.level(), start);
                yield result.isEmpty() ? label("smith_help") : label("forge_preview", result.getHoverName());
            }
        };
        if (s == Station.GRINDSTONE) {
            if (cell == 0 || cell == 6) return label("grind_input");
            if (cell == 5) return label("out");
            if (!panel.pack.getItem(Workshop.index(start,5)).isEmpty()) return label("take_first");
            var sample = grindPreview(start);
            return sample.isEmpty() ? label("grind_help") : label("grind_preview", sample.getHoverName());
        }
        return null;
    }
}

