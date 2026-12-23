package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.BloodMoonClient;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "pigcart.particlerain.particle.CustomParticle", remap = false)
abstract class BloodMoonParticleRainMixin implements BloodMoonClient.RainParticle {
    @Unique private boolean vanillaIdeas$rain;

    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void vanillaIdeas$identifyRain(ClientLevel level, double x, double y, double z, @Coerce Object data, CallbackInfo callback) {
        vanillaIdeas$rain = data instanceof BloodMoonClient.RainPreset preset && preset.vanillaIdeas$isRainPreset();
    }

    @Override
    public boolean vanillaIdeas$isRain() {
        return vanillaIdeas$rain;
    }
}
