package io.github.vanillaideas.mixin;

import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.structures.JungleTemplePiece;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(JungleTemplePiece.class)
abstract class JungleTempleLootMixin {
    @Unique private static final ResourceKey<LootTable> vanillaIdeas$HIDDEN_CHEST =
        ResourceKey.create(Registries.LOOT_TABLE, VanillaIdeas.id("chests/jungle_temple_hidden"));

    // The temple uses the same vanilla table for both chests. Only its second call is the hidden chest.
    @ModifyArg(method = "postProcess", at = @At(value = "INVOKE", ordinal = 1,
        target = "Lnet/minecraft/world/level/levelgen/structure/structures/JungleTemplePiece;createChest(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/levelgen/structure/BoundingBox;Lnet/minecraft/util/RandomSource;IIILnet/minecraft/resources/ResourceKey;)Z"),
        index = 6)
    private ResourceKey<LootTable> vanillaIdeas$hiddenChestLoot(ResourceKey<LootTable> original) {
        return BuiltInLootTables.JUNGLE_TEMPLE.equals(original) ? vanillaIdeas$HIDDEN_CHEST : original;
    }
}
