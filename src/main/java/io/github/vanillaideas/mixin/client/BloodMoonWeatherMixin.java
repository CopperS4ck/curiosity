package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.vanillaideas.client.BloodMoonClient;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(WeatherEffectRenderer.class)
abstract class BloodMoonWeatherMixin {
    @ModifyExpressionValue(method = "prepareInstances", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;white(F)I"))
    private int vanillaIdeas$tintRain(int original, com.mojang.blaze3d.vertex.VertexConsumer builder,
            java.util.List<?> columns, Vec3 camera, float maxAlpha) {
        return maxAlpha == 1F ? BloodMoonClient.rainColor(original, 1F) : original;
    }
}
