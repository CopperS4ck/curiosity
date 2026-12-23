package io.github.vanillaideas.mixin;

import io.github.vanillaideas.moon.BloodMoonSpawns;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Wolf.class)
abstract class BloodMoonWolfMixin {
    @ModifyArg(method = "registerGoals", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ai/goal/target/NearestAttackableTargetGoal;<init>(Lnet/minecraft/world/entity/Mob;Ljava/lang/Class;IZZLnet/minecraft/world/entity/ai/targeting/TargetingConditions$Selector;)V"), index = 5)
    private TargetingConditions.Selector vanillaIdeas$targetPlayers(TargetingConditions.Selector original) {
        return (target, level) -> BloodMoonSpawns.isHostile((Wolf) (Object) this, level) || original.test(target, level);
    }

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void vanillaIdeas$calmWolf(CallbackInfo callback) {
        Wolf wolf = (Wolf) (Object) this;
        if (wolf.level() instanceof ServerLevel level) {
            BloodMoonSpawns.refreshWolf(wolf, level);
        }
    }
}
