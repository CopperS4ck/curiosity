package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.weather.FogWeather;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TargetGoal.class)
abstract class FogDetectionMixin {
    @Shadow @Final protected Mob mob;

    @ModifyReturnValue(method = "getFollowDistance", at = @At("RETURN"))
    private double vanillaIdeas$fogFollowRange(double original) {
        return mob.getTargetUnchecked() instanceof Player && FogWeather.affectsDetection(mob) ? original * 1.25 : original;
    }
}
