package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.moon.AzureMoon;
import io.github.vanillaideas.moon.AzureFishingWeight;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntry;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(LootPool.class)
abstract class AzureFishingLootMixin {
    @Shadow @Final private List<LootPoolEntryContainer> entries;

    // Reweight the original roll after its conditions, including the open-water requirement.
    @WrapOperation(method = "addRandomItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/storage/loot/entries/LootPoolEntryContainer;expand(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)Z"))
    private boolean vanillaIdeas$reweightFishing(LootPoolEntryContainer container, LootContext context,
            Consumer<LootPoolEntry> output, Operation<Boolean> original) {
        if (!(container instanceof NestedLootTable) || !vanillaIdeas$isAzureFishing(context)) {
            return original.call(container, context, output);
        }
        int group = vanillaIdeas$fishingGroup(container);
        // Only junk needs a sibling check. A treasure entry identifies its own pool.
        if (group == AzureFishingWeight.OTHER || (group == AzureFishingWeight.JUNK && !vanillaIdeas$hasTreasure())) {
            return original.call(container, context, output);
        }
        return original.call(container, context, (Consumer<LootPoolEntry>) entry ->
            output.accept(new AzureFishingWeight(entry, group)));
    }

    @ModifyArg(method = "addRandomItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/util/RandomSource;nextInt(I)I"))
    private int vanillaIdeas$boostTreasure(int total, @Local List<LootPoolEntry> entries, @Local(argsOnly = true) LootContext context) {
        return vanillaIdeas$isAzureFishing(context)
            ? AzureFishingWeight.redistribute(entries, total, context.getLuck()) : total;
    }

    @Unique
    private static boolean vanillaIdeas$isAzureFishing(LootContext context) {
        return AzureMoon.active(context.getLevel()) && context.getOptional(LootContextParams.THIS_ENTITY) instanceof FishingHook;
    }

    @Unique
    private boolean vanillaIdeas$hasTreasure() {
        for (var entry : entries) {
            if (vanillaIdeas$fishingGroup(entry) == AzureFishingWeight.TREASURE) return true;
        }
        return false;
    }

    @Unique
    private static int vanillaIdeas$fishingGroup(LootPoolEntryContainer entry) {
        if (!(entry instanceof NestedLootTable)) return AzureFishingWeight.OTHER;
        int group = AzureFishingWeight.OTHER;
        for (var holder : ((AzureNestedLootAccessor) entry).vanillaIdeas$tables()) {
            if (holder.is(BuiltInLootTables.FISHING_TREASURE)) return AzureFishingWeight.TREASURE;
            if (holder.is(BuiltInLootTables.FISHING_JUNK)) group = AzureFishingWeight.JUNK;
        }
        return group;
    }
}
