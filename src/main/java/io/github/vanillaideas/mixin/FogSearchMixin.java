package io.github.vanillaideas.mixin;

import io.github.vanillaideas.weather.FogWeather;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(NearestAttackableTargetGoal.class)
abstract class FogSearchMixin extends TargetGoal {
    @Shadow @Final protected Class<?> targetType;

    protected FogSearchMixin(Mob mob, boolean mustSee) {
        super(mob, mustSee);
    }

    @ModifyArg(method = "getTargetConditions", index = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;range(D)Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;"))
    private double vanillaIdeas$fogSearchForPlayers(double current) {
        if ((targetType == Player.class || targetType == ServerPlayer.class) && FogWeather.affectsDetection(mob)) {
            return Math.max(current, mob.getAttributeValue(Attributes.FOLLOW_RANGE) * 1.25);
        }
        return current;
    }
}
