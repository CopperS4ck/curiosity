package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.BloodMoonClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "pigcart.particlerain.config.ParticleData", remap = false)
abstract class BloodMoonRainPresetMixin implements BloodMoonClient.RainPreset {
    @Shadow public String id;

    @Override
    public boolean vanillaIdeas$isRainPreset() {
        return "rain".equals(id) || "heavy_rain".equals(id) || "splatter".equals(id) || "ripple".equals(id);
    }
}
