package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.moon.AzureMoon;
import io.github.vanillaideas.moon.BloodMoon;
import io.github.vanillaideas.weather.FogWeather;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Consolidated ServerLevel weather and Azure Moon random-tick hooks. */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Inject(method = "advanceWeatherCycle", at = @At("HEAD"))
    private void vanillaIdeas$chooseFog(CallbackInfo callback) {
        FogWeather.beforeWeatherTick((ServerLevel) (Object) this);
    }

    // The fluid lookup follows vanilla's block tick. This hook delegates no calls through varargs.
    @ModifyExpressionValue(method = "tickChunk", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;"))
    private FluidState vanillaIdeas$grow(FluidState fluid, @Local BlockState state, @Local BlockPos pos) {
        if (BloodMoon.isOverworldAzure() && state.isRandomlyTicking()) {
            ServerLevel level = (ServerLevel) (Object) this;
            if (AzureMoon.active(level)) {
                AzureMoon.afterRandomTick(level, pos, state, level.getRandom());
            }
        }
        return fluid;
    }
}
