package io.github.vanillaideas.mixin.client;

import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SingleQuadParticle.class)
public interface SweepRollAccessor {
    @Accessor("roll")
    void vanillaIdeas$setRoll(float angle);

    @Accessor("oRoll")
    void vanillaIdeas$setPreviousRoll(float angle);
}
