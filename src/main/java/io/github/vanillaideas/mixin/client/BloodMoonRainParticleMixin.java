package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.client.BloodMoonClient;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.BubbleParticle;
import net.minecraft.client.particle.BubbleColumnUpParticle;
import net.minecraft.client.particle.BubblePopParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SingleQuadParticle.class)
abstract class BloodMoonRainParticleMixin {
    @ModifyExpressionValue(method = "extractRotatedQuad(Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;Lorg/joml/Quaternionf;FFFF)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;colorFromFloat(FFFF)I"))
    private int vanillaIdeas$tintSplash(int original, @Local(argsOnly = true, ordinal = 3) float tick) {
        if (!BloodMoonClient.tintsAnyParticles()) {
            return original;
        }
        Object particle = this;
        if (particle instanceof BloodMoonClient.RainParticle rain && rain.vanillaIdeas$isRain()) {
            return BloodMoonClient.rainColor(original, tick);
        }
        if (BloodMoonClient.tintsWater() && (particle instanceof BubbleParticle
            || particle instanceof BubbleColumnUpParticle || particle instanceof BubblePopParticle)) {
            return BloodMoonClient.waterColor(original);
        }
        return original;
    }
}
