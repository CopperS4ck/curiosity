package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.raider.RaiderSummons;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.EvokerFangs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EvokerFangs.class)
abstract class AmuletFangsMixin {
    @Inject(method = "dealDamageTo", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$skipUnboundFangs(LivingEntity target, CallbackInfo callback) {
        EvokerFangs fangs = (EvokerFangs) (Object) this;
        if (RaiderSummons.isSummon(fangs) && fangs.getOwner() == null) {
            callback.cancel();
        }
    }

    @WrapOperation(method = "dealDamageTo", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/LivingEntity;hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean vanillaIdeas$amuletBite(LivingEntity target, ServerLevel level, DamageSource source,
                                            float damage, Operation<Boolean> original) {
        EvokerFangs fangs = (EvokerFangs) (Object) this;
        if (!RaiderSummons.isSummon(fangs)) {
            return original.call(target, level, source, damage);
        }
        if (RaiderSummons.fangCanHit(fangs, target) && original.call(target, level, source, 14.0F)) {
            RaiderSummons.fangHit(fangs, target);
            return true;
        }
        return false;
    }
}
