package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.worldgen.SnowmanStructure;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.StructureAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkGenerator.class)
abstract class SnowVillageStartMixin {
    @WrapOperation(
        method = "lambda$createStructuresForSets$0",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/StructureManager;setStartForStructure(Lnet/minecraft/world/level/levelgen/structure/Structure;Lnet/minecraft/world/level/levelgen/structure/StructureStart;Lnet/minecraft/world/level/chunk/StructureAccess;)V"
        )
    )
    private void vanillaIdeas$decorateSnowVillage(
            StructureManager instance, Structure structure, StructureStart start, StructureAccess access,
            Operation<Void> original,
            HolderGetter.Provider registries, ChunkGeneratorStructureState state, ChunkAccess chunk,
            StructureTemplateManager templates, ResourceKey<Level> dimension, Climate.Sampler climate,
            StructureManager manager, Holder<StructureSet> structureSet) {
        original.call(instance, structure, start, access);
        if (structureSet.value().structures().stream().anyMatch(entry ->
                entry.structure().value() == structure && entry.structure().is(SnowmanStructure.SNOWY_VILLAGE))) {
            SnowmanStructure.attach(manager, registries, chunk, structure);
        }
    }
}

