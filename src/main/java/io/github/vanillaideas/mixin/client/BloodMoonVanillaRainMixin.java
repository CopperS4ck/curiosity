package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.BloodMoonClient;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.spongepowered.asm.mixin.Mixin;

import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ParticleEngine.class)
abstract class BloodMoonVanillaRainMixin {
    @Inject(method = "createParticle", at = @At("RETURN"))
    private void vanillaIdeas$markSplash(ParticleOptions options, double x, double y, double z, double dx, double dy, double dz,
            CallbackInfoReturnable<Particle> result) {
        if (options == ParticleTypes.RAIN && result.getReturnValue() instanceof BloodMoonClient.MarkedRainParticle mark) {
            mark.vanillaIdeas$markRain();
        } else if ((options == ParticleTypes.SPLASH || options == ParticleTypes.BUBBLE
            || options == ParticleTypes.BUBBLE_POP || options == ParticleTypes.BUBBLE_COLUMN_UP
            || options == ParticleTypes.FISHING || options == ParticleTypes.DRIPPING_WATER
            || options == ParticleTypes.FALLING_WATER) && !BloodMoonClient.azure()
            && result.getReturnValue() instanceof net.minecraft.client.particle.SingleQuadParticle particle) {
            float tint = BloodMoonClient.waterFog(1.0F);
            if (tint > 0.0F) {
                particle.setColor(net.minecraft.util.Mth.lerp(tint, 1, 0.68F),
                    net.minecraft.util.Mth.lerp(tint, 1, 0.18F), net.minecraft.util.Mth.lerp(tint, 1, 0.26F));
            }
        }
    }
}
