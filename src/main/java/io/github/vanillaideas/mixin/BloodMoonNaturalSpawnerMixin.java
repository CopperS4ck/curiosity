package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.moon.BloodMoonSpawns;
import io.github.vanillaideas.moon.BloodMoonMobs;
import io.github.vanillaideas.moon.AzureMoon;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.tags.FluidTags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NaturalSpawner.class)
abstract class BloodMoonNaturalSpawnerMixin {
    @WrapOperation(method = "getRandomSpawnMobAt", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/util/random/WeightedList;getRandom(Lnet/minecraft/util/RandomSource;)Ljava/util/Optional;"))
    private static Optional<MobSpawnSettings.SpawnerData> vanillaIdeas$preferDrowned(
            WeightedList<MobSpawnSettings.SpawnerData> pool, RandomSource random,
            Operation<Optional<MobSpawnSettings.SpawnerData>> original,
            @Local(argsOnly = true) ServerLevel level, @Local(argsOnly = true) MobCategory category,
            @Local(argsOnly = true) BlockPos pos) {
        if (category == MobCategory.MONSTER && BloodMoonSpawns.isSpawning(level)
            && level.getFluidState(pos).is(FluidTags.WATER) && random.nextFloat() < 0.30F) {
            for (var entry : pool.unwrap()) {
                if (entry.value().type() == EntityTypes.DROWNED) {
                    return Optional.of(entry.value());
                }
            }
        }
        return original.call(pool, random);
    }
    // Use the original spawn entry for habitat, light, distance and budget checks.
    @WrapOperation(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/NaturalSpawner;getMobForSpawn(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/EntityType;)Lnet/minecraft/world/entity/Mob;"))
    private static Mob vanillaIdeas$createVariant(ServerLevel level, EntityType<?> type, Operation<Mob> original,
            @Local BlockPos.MutableBlockPos pos) {
        if (type == EntityTypes.SQUID && AzureMoon.active(level) && level.getBrightness(LightLayer.BLOCK, pos) <= 7
            && level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.WATER)
            && level.getRandom().nextFloat() < (pos.getY() < level.getSeaLevel() - 5 ? 0.65F : 0.12F)) {
            Mob mob = original.call(level, EntityTypes.GLOW_SQUID);
            if (mob != null) {
                AzureMoon.markSurfaceSquid(mob);
                return mob;
            }
        }
        return original.call(level, BloodMoonSpawns.variant(level, type));
    }

    @ModifyArg(method = "lambda$createState$0", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/biome/MobSpawnSettings;getMobSpawnCost(Lnet/minecraft/world/entity/EntityType;)Lnet/minecraft/world/level/biome/MobSpawnSettings$MobSpawnCost;"))
    private static EntityType<?> vanillaIdeas$loadedVariantCost(EntityType<?> type, @Local(argsOnly = true) Entity entity) {
        return entity instanceof Mob mob && AzureMoon.isSurfaceSquid(mob) ? EntityTypes.SQUID : BloodMoonMobs.vanillaType(type);
    }
    @ModifyExpressionValue(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V", at = @At(value = "CONSTANT", args = "intValue=3"))
    private static int vanillaIdeas$attempts(int vanilla, @Local(argsOnly = true) MobCategory category, @Local(argsOnly = true) ServerLevel level) {
        if (category != MobCategory.MISC && category.isFriendly() && AzureMoon.active(level)) {
            int half = vanilla / 2;
            // Randomize only the fractional half-attempt so odd inputs average exactly ×1.5.
            return vanilla + half + ((vanilla & 1) != 0 && level.getRandom().nextBoolean() ? 1 : 0);
        }
        return BloodMoonSpawns.attempts(vanilla, level, category);
    }

    @Inject(method = "getRandomSpawnMobAt", at = @At("HEAD"), cancellable = true)
    private static void vanillaIdeas$chooseWolf(ServerLevel level, StructureManager structures, ChunkGenerator generator,
            MobCategory category, RandomSource random, BlockPos pos, CallbackInfoReturnable<Optional<MobSpawnSettings.SpawnerData>> result) {
        if (category == MobCategory.MONSTER && BloodMoonSpawns.chooseWolf(level, pos)) {
            result.setReturnValue(Optional.of(BloodMoonSpawns.WOLF_PACK));
        }
    }

    @Inject(method = "canSpawnMobAt", at = @At("HEAD"), cancellable = true)
    private static void vanillaIdeas$wolfHabitat(ServerLevel level, StructureManager structures, ChunkGenerator generator,
            MobCategory category, MobSpawnSettings.SpawnerData data, BlockPos pos, CallbackInfoReturnable<Boolean> result) {
        if (data == BloodMoonSpawns.WOLF_PACK) {
            result.setReturnValue(BloodMoonSpawns.wolfHabitat(level, pos));
        }
    }

    @WrapOperation(method = "isValidSpawnPostitionForType", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/SpawnPlacements;checkSpawnRules(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/ServerLevelAccessor;Lnet/minecraft/world/entity/EntitySpawnReason;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)Z"))
    private static boolean vanillaIdeas$wolfDarkness(EntityType<?> type, ServerLevelAccessor level, EntitySpawnReason reason,
            BlockPos pos, RandomSource random, Operation<Boolean> original, @Local(argsOnly = true) MobSpawnSettings.SpawnerData data) {
        if (level instanceof ServerLevel server && AzureMoon.suppressSpawner(server, type)) {
            return false;
        }
        return data == BloodMoonSpawns.WOLF_PACK ? Monster.isDarkEnoughToSpawn(level, pos, random)
            : original.call(type, level, reason, pos, random);
    }

    @WrapOperation(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Mob;finalizeSpawn(Lnet/minecraft/world/level/ServerLevelAccessor;Lnet/minecraft/world/DifficultyInstance;Lnet/minecraft/world/entity/EntitySpawnReason;Lnet/minecraft/world/entity/SpawnGroupData;)Lnet/minecraft/world/entity/SpawnGroupData;"))
    private static SpawnGroupData vanillaIdeas$equip(Mob mob, ServerLevelAccessor access, DifficultyInstance difficulty,
            EntitySpawnReason reason, SpawnGroupData data, Operation<SpawnGroupData> original,
            @Local(argsOnly = true) MobCategory category, @Local(argsOnly = true) ServerLevel level) {
        SpawnGroupData group = original.call(mob, access, difficulty, reason, data);
        BloodMoonSpawns.finish(mob, level, category, difficulty);
        return group;
    }

    @ModifyExpressionValue(method = "createState", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/EntityType;getCategory()Lnet/minecraft/world/entity/MobCategory;"))
    private static MobCategory vanillaIdeas$countWolf(MobCategory original, @Local Entity entity) {
        return BloodMoonSpawns.category(entity, original);
    }
}
