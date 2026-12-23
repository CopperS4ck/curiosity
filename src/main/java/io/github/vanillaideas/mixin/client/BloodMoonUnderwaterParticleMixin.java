package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.BloodMoonClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SuspendedParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SuspendedParticle.UnderwaterProvider.class)
abstract class BloodMoonUnderwaterParticleMixin {
    @Inject(method = "createParticle(Lnet/minecraft/core/particles/SimpleParticleType;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDDLnet/minecraft/util/RandomSource;)Lnet/minecraft/client/particle/Particle;",
        at = @At("RETURN"))
    private void vanillaIdeas$tintUnderwaterPixels(SimpleParticleType options, ClientLevel level,
                                                   double x, double y, double z,
                                                   double xAux, double yAux, double zAux,
                                                   RandomSource random, CallbackInfoReturnable<Particle> callback) {
        float tint = BloodMoonClient.waterFog(1.0F);
        if (tint > 0.0F && callback.getReturnValue() instanceof SingleQuadParticle particle) {
            if (BloodMoonClient.azure()) {
                particle.setColor(Mth.lerp(tint, 0.4F, 0.45F), Mth.lerp(tint, 0.4F, 0.79F), Mth.lerp(tint, 0.7F, 0.90F));
            } else {
                particle.setColor(Mth.lerp(tint, 0.4F, 0.65F), Mth.lerp(tint, 0.4F, 0.08F), Mth.lerp(tint, 0.7F, 0.12F));
            }
        }
    }
}
