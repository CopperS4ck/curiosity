package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.vanillaideas.moon.BloodMoonSpawns;
import io.github.vanillaideas.moon.BloodMoonMobs;
import io.github.vanillaideas.moon.AzureMoon;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NaturalSpawner.SpawnState.class)
abstract class BloodMoonSpawnStateMixin {
    @Shadow private boolean canSpawnForCategoryGlobal(MobCategory category) { throw new AssertionError(); }
    @Shadow private boolean canSpawnForCategoryLocal(MobCategory category, ChunkPos pos) { throw new AssertionError(); }

    @Inject(method = "canSpawn", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$keepPeacefulCaps(EntityType<?> type, Level level, BlockPos pos, ChunkAccess chunk,
            CallbackInfoReturnable<Boolean> callback) {
        if (AzureMoon.active(level)) {
            MobCategory category = type.getCategory();
            if (category.isFriendly() && (!canSpawnForCategoryGlobal(category) || !canSpawnForCategoryLocal(category, chunk.getPos()))) {
                callback.setReturnValue(false);
            }
        }
    }

    @ModifyExpressionValue(method = "afterSpawn", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Mob;getType()Lnet/minecraft/world/entity/EntityType;"))
    private EntityType<?> vanillaIdeas$spawnedVariantCost(EntityType<?> type, Mob mob) {
        return AzureMoon.isSurfaceSquid(mob) ? EntityTypes.SQUID : BloodMoonMobs.vanillaType(type);
    }

    @ModifyExpressionValue(method = "canSpawnForCategoryGlobal", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/MobCategory;getMaxInstancesPerChunk()I"))
    private int vanillaIdeas$monsterCap(int cap, MobCategory category) {
        return BloodMoonSpawns.cap(cap, category);
    }

    @ModifyExpressionValue(method = "afterSpawn", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/EntityType;getCategory()Lnet/minecraft/world/entity/MobCategory;"))
    private MobCategory vanillaIdeas$countWolf(MobCategory original, Mob mob) {
        MobCategory category = BloodMoonSpawns.category(mob, original);
        // Both counters still exclude this mob. Reuse the checks without our bonus.
        if (category == MobCategory.MONSTER && BloodMoonSpawns.cap(category.getMaxInstancesPerChunk(), category)
                > category.getMaxInstancesPerChunk()) {
            var level = BloodMoonSpawns.suspendBonus();
            if (level != null) {
                try {
                    if (mob.level() == level && (!canSpawnForCategoryGlobal(category)
                            || !canSpawnForCategoryLocal(category, mob.chunkPosition()))) {
                        io.github.vanillaideas.moon.BloodMoonEffects.markSurplus(level, mob);
                    }
                } finally {
                    BloodMoonSpawns.resumeBonus(level);
                }
            }
        }
        return category;
    }
}
