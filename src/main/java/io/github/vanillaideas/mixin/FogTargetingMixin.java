package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.weather.FogWeather;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TargetingConditions.class)
abstract class FogTargetingMixin {
    @ModifyExpressionValue(method = "test", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;checkLineOfSight:Z"))
    private boolean vanillaIdeas$requireVisibility(boolean already,
        @Local(argsOnly = true, ordinal = 0) LivingEntity targeter,
        @Local(argsOnly = true, ordinal = 1) LivingEntity target) {
        return already || target instanceof Player && targeter instanceof Mob mob && FogWeather.affectsDetection(mob);
    }
}
