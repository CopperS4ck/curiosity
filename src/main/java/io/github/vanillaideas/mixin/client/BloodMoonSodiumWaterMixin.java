package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.client.BloodMoonClient;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.DefaultFluidRenderer", remap = false)
abstract class BloodMoonSodiumWaterMixin {
    @Shadow @Final private int[] quadColors;

    @Inject(method = "updateQuad", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/caffeinemc/mods/sodium/client/model/color/ColorProvider;getColors(Lnet/caffeinemc/mods/sodium/client/world/LevelSlice;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos$MutableBlockPos;Ljava/lang/Object;Lnet/caffeinemc/mods/sodium/client/model/quad/ModelQuadView;[IZ)V"), require = 0)
    private void vanillaIdeas$tintWater(CallbackInfo callback, @Local(argsOnly = true) FluidState state) {
        if (BloodMoonClient.tintsWater() && state.is(FluidTags.WATER)) {
            for (int i = 0; i < quadColors.length; i++) {
                quadColors[i] = BloodMoonClient.waterColor(quadColors[i]);
            }
        }
    }
}

