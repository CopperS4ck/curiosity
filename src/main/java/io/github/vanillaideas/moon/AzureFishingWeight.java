package io.github.vanillaideas.moon;

import java.util.function.Consumer;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntry;

public record AzureFishingWeight(LootPoolEntry entry, int group, int weight) implements LootPoolEntry {
    public static final int OTHER = 0;
    public static final int TREASURE = 1;
    public static final int JUNK = 2;

    public AzureFishingWeight(LootPoolEntry entry, int group) {
        this(entry, group, -1);
    }

    @Override
    public int getWeight(float luck) {
        return weight < 0 ? entry.getWeight(luck) : weight;
    }

    @Override
    public void createItemStack(Consumer<ItemStack> output, LootContext context) {
        entry.createItemStack(output, context);
    }

    public static int redistribute(List<LootPoolEntry> entries, int total, float luck) {
        if (total > Integer.MAX_VALUE / 2) {
            return total;
        }
        int[] original = new int[3];
        boolean fishingPool = false;
        for (var entry : entries) {
            int group = groupOf(entry);
            original[group] += entry.getWeight(luck);
            fishingPool |= group != OTHER;
        }
        if (!fishingPool) {
            return total;
        }

        int treasureBonus = Math.min(original[TREASURE], 2 * (total - original[TREASURE]));
        int junkReduction = original[JUNK] / 2;
        if (original[OTHER] == 0) {
            junkReduction = treasureBonus;
        } else {
            junkReduction = Math.max(junkReduction, treasureBonus - 2 * original[OTHER]);
        }
        int[] target = {
            2 * original[OTHER] + junkReduction - treasureBonus,
            2 * original[TREASURE] + treasureBonus,
            2 * original[JUNK] - junkReduction
        };
        int[] allocated = new int[3];
        int[] weightsSeen = new int[3];
        // Distribute any rounding remainder within each category in the original entry order.
        for (int i = 0; i < entries.size(); i++) {
            LootPoolEntry entry = entries.get(i);
            int group = groupOf(entry);
            weightsSeen[group] += entry.getWeight(luck);
            int cumulative = (int) ((long) weightsSeen[group] * target[group] / original[group]);
            int weight = cumulative - allocated[group];
            allocated[group] = cumulative;
            var delegate = entry instanceof AzureFishingWeight special ? special.entry : entry;
            entries.set(i, new AzureFishingWeight(delegate, group, weight));
        }
        return total * 2;
    }

    private static int groupOf(LootPoolEntry entry) {
        return entry instanceof AzureFishingWeight special ? special.group : OTHER;
    }
}
