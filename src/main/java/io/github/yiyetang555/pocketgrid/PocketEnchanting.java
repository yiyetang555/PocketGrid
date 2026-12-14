package io.github.yiyetang555.pocketgrid;

import java.util.List;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.EventHooks;

/** Server-owned offers. The client receives levels and one hint per offer, never the seed. */
final class PocketEnchanting {
    private final ItemStack input;
    private final int seed, power;
    final int[] fields = new int[9];

    PocketEnchanting(Player player, ItemStack target, int shelves) {
        input = target.copy();
        seed = player.getEnchantmentSeed();
        power = shelves;
        if (!valid()) return;
        var random = RandomSource.create(seed);
        for (int i = 0; i < 3; i++) {
            int cost = EnchantmentHelper.getEnchantmentCost(random, i, power, input);
            cost = EventHooks.onEnchantmentLevelSet(player.level(), player.blockPosition(), i, power, input,
                    cost < i + 1 ? 0 : cost);
            if (cost <= 0 || cost > Short.MAX_VALUE) continue;
            var choices = RandomSource.create((long)(seed + i));
            var list = enchantments(player, choices, cost);
            if (list.isEmpty()) continue;
            var clue = list.get(choices.nextInt(list.size()));
            fields[3*i] = cost;
            fields[3*i+1] = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                    .asHolderIdMap().getId(clue.enchantment) + 1;
            fields[3*i+2] = clue.level;
        }
    }

    boolean matches(Player player, ItemStack item, int shelves) {
        return seed == player.getEnchantmentSeed() && shelves == power && ItemStack.matches(input, item);
    }

    private boolean valid() { return input.getCount() == 1 && input.isEnchantable(); }

    private List<EnchantmentInstance> enchantments(Player player, RandomSource random, int cost) {
        var candidates = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getTag(EnchantmentTags.IN_ENCHANTING_TABLE);
        if (candidates.isEmpty()) return List.of();
        var result = EnchantmentHelper.selectEnchantment(random, input, cost, candidates.get().stream());
        if (input.is(Items.BOOK) && result.size() > 1) result.remove(random.nextInt(result.size()));
        return result;
    }

    boolean apply(ServerPlayer player, Workshop pack, int c, int option) {
        if (!valid() || option < 0 || option >= 3 || pack.at(c) != Station.ENCHANTER) return false;
        int target = Workshop.index(c,0), payment = Workshop.index(c,1);
        var lapis = pack.getItem(payment);
        var books = pack.getItem(Workshop.index(c,2));
        int required = fields[option*3], spend = option + 1;
        if (!matches(player, pack.getItem(target), books.is(Items.BOOKSHELF) ? Math.min(15, books.getCount()) : 0)
                || !lapis.is(Items.LAPIS_LAZULI) || lapis.getCount() < spend
                || required <= 0 || player.experienceLevel < Math.max(spend, required)) return false;
        var list = enchantments(player, RandomSource.create((long)(seed + option)), required);
        if (list.isEmpty()) return false;
        var result = input.getItem().applyEnchantments(input.copy(), list);
        if (result.isEmpty() || result.getCount() != 1 || !result.isItemEnabled(player.level().enabledFeatures())) return false;
        player.onEnchantmentPerformed(input.copy(), spend);
        pack.removeItem(payment, spend);
        pack.setItem(target, result);
        CommonHooks.onPlayerEnchantItem(player, result, list);
        player.awardStat(Stats.ENCHANT_ITEM);
        CriteriaTriggers.ENCHANTED_ITEM.trigger(player, result, spend);
        player.level().playSound(null, player.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1, 1);
        return true;
    }
}
