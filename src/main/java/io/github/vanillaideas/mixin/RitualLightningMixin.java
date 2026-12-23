package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.vanillaideas.moon.MoonRitual;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Vanilla visual-only lightning still powers rods and changes nearby copper.
@Mixin(LightningBolt.class)
abstract class RitualLightningMixin {
    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LightningBolt;powerLightningRod()V"))
    private boolean vanillaIdeas$powerRod(LightningBolt bolt) {
        return !(bolt instanceof MoonRitual.RitualLightning);
    }

    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LightningBolt;clearCopperOnLightningStrike(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V"))
    private boolean vanillaIdeas$changeCopper(Level level, BlockPos pos) {
        return !((Object) this instanceof MoonRitual.RitualLightning);
    }
}
