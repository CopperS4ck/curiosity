package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.client.BloodMoonClient;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FluidRenderer.class)
abstract class BloodMoonWaterMixin {
    @ModifyExpressionValue(method = "tesselate", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/color/block/BlockTintSource;colorInWorld(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I"))
    private int vanillaIdeas$tintWater(int color, @Local(argsOnly = true) FluidState state) {
        return BloodMoonClient.tintsWater() && state.is(FluidTags.WATER) ? BloodMoonClient.waterColor(color) : color;
    }
}

