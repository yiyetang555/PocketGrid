package io.github.yiyetang555.pocketgrid;

import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.neoforged.neoforge.event.EventHooks;

import static io.github.yiyetang555.pocketgrid.Workshop.ANCHORS;

/**
 * A separate device layer matching every visible storage row.
 * Never reuse a window slot ID for two different backing containers.
 */
public final class WorkPanel implements ContainerData {
    public static final int REMOVE = 11, GRIND = 13, FORGE = 16, ENCHANT = 17;
    public static final int FIRST_SLOT = 51;
    public static final int SORT = 200;
    public final Expansion tier;
    public final Workshop pack;
    private final Inventory inventory;
    private final PocketEnchanting[] rolls = new PocketEnchanting[ANCHORS];
    private final int[][] offers = new int[6][9];
    private final int[][] clientValues = new int[6][5];
    private final int[] meters = new int[6];

    public WorkPanel(Inventory inventory, Expansion tier) {
        this.tier = tier;
        this.inventory = inventory;
        pack = inventory.player instanceof ServerPlayer server
                ? server.getData(PocketGrid.WORKSHOP) : new Workshop();
    }

    public boolean conflict(int start) { return !pack.vacant(inventory, start); }
    // Every possible 3x3 contains exactly one point of the (2,5,8) x (2,5) lattice.
    // Non-overlapping devices therefore need at most six sets of live data.
    private int lanes() { return tier.rows() == 6 ? 6 : 3; }
    private static int lane(int c) { return c / 21 * 3 + c % 7 / 3; }
    private int device(int lane) { return pack.covering(20 + (lane / 3) * 27 + (lane % 3) * 3); }
    public int progress(int start) { return get(tier.anchors() + lane(start)) % 101; }
    public int energy(int start) { return get(tier.anchors() + lane(start)) / 101; }
    @Override public int getCount() {
        return offset()+4+5*lanes();
    }
    int offset(){return tier.anchors()+lanes()*(tier.allows(Station.ENCHANTER)?10:1);}
    public int offer(int c, int choice, int field) {
        return get(tier.anchors() + (1 + choice * 3 + field) * lanes() + lane(c));
    }

    private PocketEnchanting roll(int c) {
        var player = inventory.player;
        var item = pack.getItem(Workshop.index(c, 0));
        var shelves = pack.getItem(Workshop.index(c, 2));
        int power = shelves.is(Items.BOOKSHELF) ? Math.min(15, shelves.getCount()) : 0;
        if (rolls[c] == null || !rolls[c].matches(player, item, power))
            rolls[c] = new PocketEnchanting(player, item, power);
        return rolls[c];
    }

    @Override public int get(int id) {
        if(id>=offset()){
            int n=id-offset();if(n<4)return pack.word(n);
            int c=device((n-4)/5),f=(n-4)%5;
            return c<0?0:f==0?pack.flags(c):pack.meter(c,f-1);
        }
        int field = id - tier.anchors();
        if (field < 0) return pack.code(id);
        int lane = field % lanes(), i = field / lanes();
        if (inventory.player.level().isClientSide) return i == 0 ? meters[lane] : offers[lane][i-1];
        int c = device(lane);
        if (c < 0) return 0;
        if (i == 0) return pack.progress(c) + 101 * pack.energy(c);
        return pack.at(c) == Station.ENCHANTER ? roll(c).fields[i-1] : 0;
    }

    @Override public void set(int id, int value) {
        if(id>=offset()){
            int n=id-offset();if(n<4){pack.word(n,value);return;}
            int c=device((n-4)/5),f=(n-4)%5;
            clientValues[(n-4)/5][f]=value;
            if(c>=0){if(f==0)pack.flags(c,value);else pack.meter(c,f-1,value);}
            return;
        }
        int field = id - tier.anchors();
        if (field < 0) {
            pack.syncDevice(id, value);
            // Menu deltas omit unchanged fields even when a device moves inside one lane.
            if(value!=0){
                int[] previous=clientValues[lane(id)];
                pack.flags(id,previous[0]);
                for(int i=0;i<4;i++)pack.meter(id,i,previous[i+1]);
            }
            return;
        }
        int lane = field % lanes(), i = field / lanes();
        if (i == 0) meters[lane] = value;
        else offers[lane][i-1] = value;
    }

    public static int button(int action, int start) {
        if (action < 1 || action > 32100 || start < 0 || start >= ANCHORS) return -1;
        return 256 + action * 32 + start;
    }

    boolean handle(ServerPlayer player, int id, boolean emptyCursor) {
        if (player != inventory.player || !emptyCursor || id < 0 || Expansion.equipped(player) != tier) return false;
        if (id == SORT) return pack.sortStorage(inventory, tier) || fail(player, "conflict");
        if (id < 256 || id > button(32100, ANCHORS - 1)) return false;
        int c = (id - 256) % 32, action = (id - 256) / 32;
        if(action>=40)return c<28 && player.containerMenu instanceof EquippedMenu &&
                (pack.control(player,tier,action,c)||fail(player,"refused"));
        if(action>=21&&action<=29&&c<tier.anchors()&&!conflict(c)){
            var m=pack.machine(c);
            if(m==null||m.tier()>tier.code||m.limit(action-21)!=0)return false;
            m.click(pack.context(player,c),action-21);return true;
        }
        if(action>19)return false;
        if (c >= tier.anchors() || action == 0 || action == 8 || action == 9) return false;
        if (action <= REMOVE || action == Station.GRINDSTONE.code) {
            if (player.containerMenu instanceof ExpandedChestMenu) return false;
            if (action == REMOVE) {
                if (pack.at(c) == Station.NONE) return false;
                if (conflict(c)) return fail(player, "conflict");
                if (!pack.emptyArea(c)) return fail(player, "not_empty");
                if (!pack.unmount(c, inventory)) return fail(player, "no_space");
            } else {
                if (!tier.allows(Station.fromCode(action))) return false;
                if (!pack.free(c)) return fail(player, "overlap");
                if (!pack.vacant(inventory, c)) return fail(player, "occupied");
                if (!pack.mount(c, Station.fromCode(action), inventory, tier)) return fail(player, "missing");
            }
            return true;
        }
        if (conflict(c)) return fail(player, "conflict");
        if (!tier.allows(pack.at(c))) return false;
        if (action >= ENCHANT) {
            return pack.at(c) == Station.ENCHANTER && roll(c).apply(player, pack, c, action - ENCHANT);
        }
        if (action == FORGE) return pack.smith(player, c) || fail(player, "blocked");
        return action == GRIND && pack.grind(player, c);
    }

    private static boolean fail(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("pocketgrid.panel." + key), true);
        return false;
    }

    Slot storage(int cell, int x, int y) {
        return new Slot(cell < 27 ? inventory : pack.extra, cell < 27 ? 9 + cell : cell - 27, x, y) {
            @Override public boolean isActive() {
                int c = pack.covering(cell);
                return c < 0 || (conflict(c) && hasItem());
            }
            @Override public boolean mayPlace(ItemStack stack) { return pack.covering(cell) < 0; }
            @Override public boolean mayPickup(Player player) { return isActive(); }
        };
    }

    Slot machine(int slot, int x, int y) {
        return new Slot(pack, slot, x, y) {
            private int local(){
                int delta=slot-Workshop.index(pack.covering(slot),0);
                return delta/9*3+delta%9;
            }
            @Override public int getMaxStackSize(ItemStack item){
                return port()==Station.Port.FUEL&&item.is(Items.BUCKET)?1:Math.min(getMaxStackSize(),super.getMaxStackSize(item));
            }
            private Station.Port port() { return pack.port(slot); }
            @Override public boolean isActive() { return tier.allows(pack.at(pack.covering(slot))) && port() != Station.Port.UNUSED && !conflict(pack.covering(slot)); }
            @Override public boolean mayPickup(Player player) { return isActive(); }
            @Override public int getMaxStackSize() {
                return switch (port()) {
                    case BOTTLE, ENCHANTABLE, GRIND -> 1;
                    case CUSTOM -> pack.machine(pack.covering(slot)).limit(local());
                    case SHELVES -> 15;
                    default -> super.getMaxStackSize();
                };
            }
            @Override public boolean mayPlace(ItemStack stack) {
                if (!isActive() || stack.isEmpty()) return false;
                var level = inventory.player.level();
                return switch (port()) {
                    case CUSTOM -> pack.machine(pack.covering(slot)).accepts(local(),stack.copy());
                    case ENCHANTABLE -> stack.isEnchantable();
                    case LAPIS -> stack.is(Items.LAPIS_LAZULI);
                    case SHELVES -> stack.is(Items.BOOKSHELF);
                    case REPAIR -> true; // Any stack can be renamed.
                    case DONOR -> {
                        var first = pack.getItem(Workshop.index(pack.covering(slot), 0));
                        yield stack.has(DataComponents.STORED_ENCHANTMENTS) || (!first.isEmpty()
                                && ((first.isDamageableItem() && first.is(stack.getItem()))
                                || first.getItem().isValidRepairItem(first, stack)));
                    }
                    case FUEL -> pack.at(pack.covering(slot)).burnTime(stack) > 0 || stack.is(Items.BUCKET);
                    case SMELT -> level.getRecipeManager().getRecipeFor(pack.at(pack.covering(slot)).cookingType(),
                            new SingleRecipeInput(stack), level).isPresent();
                    case POWDER -> stack.is(Items.BLAZE_POWDER);
                    case BOTTLE -> level.potionBrewing().isInput(stack) || stack.is(Items.GLASS_BOTTLE);
                    case REAGENT -> level.potionBrewing().isIngredient(stack);
                    case GRIND -> {
                        int c = pack.covering(slot);
                        int other = Workshop.index(c, Workshop.index(c,0) == slot ? 6 : 0);
                        var partner = pack.getItem(other);
                        yield (partner.isEmpty() || partner.is(stack.getItem()))
                                && (stack.isDamageableItem() || stack.canGrindstoneRepair()
                                || net.minecraft.world.item.enchantment.EnchantmentHelper.hasAnyEnchantments(stack));
                    }
                    case TEMPLATE, BASE, ADDITION -> level.getRecipeManager().getAllRecipesFor(RecipeType.SMITHING)
                            .stream().anyMatch(r -> switch (port()) {
                                case TEMPLATE -> r.value().isTemplateIngredient(stack);
                                case BASE -> r.value().isBaseIngredient(stack);
                                case ADDITION -> r.value().isAdditionIngredient(stack);
                                default -> false;
                            });
                    default -> false;
                };
            }

            @Override public void onTake(Player player, ItemStack stack) {
                if (port() == Station.Port.BOTTLE && player instanceof ServerPlayer server) {
                    stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion().ifPresent(potion -> {
                        EventHooks.onPlayerBrewedPotion(player, stack);
                        CriteriaTriggers.BREWED_POTION.trigger(server, potion);
                    });
                }
                super.onTake(player, stack);
            }
        };
    }
}

