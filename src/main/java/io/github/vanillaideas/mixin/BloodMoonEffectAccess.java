package io.github.vanillaideas.mixin;

import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MobEffectInstance.class)
public interface BloodMoonEffectAccess {
    @Accessor("hiddenEffect")
    MobEffectInstance vanillaIdeas$hidden();

    @Accessor("hiddenEffect")
    void vanillaIdeas$hidden(MobEffectInstance effect);

    @Accessor("amplifier")
    void vanillaIdeas$amplifier(int amplifier);

    @Accessor("ambient")
    void vanillaIdeas$ambient(boolean ambient);

    @Accessor("visible")
    void vanillaIdeas$visible(boolean visible);

    @Accessor("showIcon")
    void vanillaIdeas$showIcon(boolean showIcon);
}
