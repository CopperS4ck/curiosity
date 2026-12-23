package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.moon.BloodMoonSpawns;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Monster.class)
abstract class BloodMoonSpawnLightMixin {
    @WrapOperation(method = "isDarkEnoughToSpawn", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/ServerLevelAccessor;getBrightness(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/BlockPos;)I"))
    private static int vanillaIdeas$dimBlockLight(ServerLevelAccessor level, LightLayer layer, BlockPos pos, Operation<Integer> original) {
        int value = original.call(level, layer, pos);
        return layer == LightLayer.BLOCK && BloodMoonSpawns.isSpawning(level.getLevel()) ? value / 2 : value;
    }

    @WrapOperation(method = "isDarkEnoughToSpawn", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/ServerLevelAccessor;getMaxLocalRawBrightness(Lnet/minecraft/core/BlockPos;)I"))
    private static int vanillaIdeas$rawLight(ServerLevelAccessor level, BlockPos pos, Operation<Integer> original) {
        return BloodMoonSpawns.isSpawning(level.getLevel()) ? vanillaIdeas$effective(level, pos, level.getSkyDarken()) : original.call(level, pos);
    }

    @WrapOperation(method = "isDarkEnoughToSpawn", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/ServerLevelAccessor;getMaxLocalRawBrightness(Lnet/minecraft/core/BlockPos;I)I"))
    private static int vanillaIdeas$stormLight(ServerLevelAccessor level, BlockPos pos, int darken, Operation<Integer> original) {
        return BloodMoonSpawns.isSpawning(level.getLevel()) ? vanillaIdeas$effective(level, pos, darken) : original.call(level, pos, darken);
    }

    @Unique
    private static int vanillaIdeas$effective(ServerLevelAccessor level, BlockPos pos, int darken) {
        return Math.max(level.getBrightness(LightLayer.SKY, pos) - darken, level.getBrightness(LightLayer.BLOCK, pos) / 2);
    }
}
