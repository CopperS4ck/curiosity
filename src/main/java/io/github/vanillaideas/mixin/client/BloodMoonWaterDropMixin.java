package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.BloodMoonClient;
import net.minecraft.client.particle.WaterDropParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(WaterDropParticle.class)
abstract class BloodMoonWaterDropMixin implements BloodMoonClient.MarkedRainParticle {
    @Unique private boolean vanillaIdeas$rain;

    @Override
    public void vanillaIdeas$markRain() {
        vanillaIdeas$rain = true;
    }

    @Override
    public boolean vanillaIdeas$isRain() {
        return vanillaIdeas$rain;
    }
}
