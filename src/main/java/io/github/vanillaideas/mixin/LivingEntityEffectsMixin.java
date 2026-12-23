package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import io.github.vanillaideas.moon.BloodMoon;
import io.github.vanillaideas.moon.BloodMoonEffects;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.cubemob.SulfurCube;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

/** Consolidated status-effect lifecycle hooks on LivingEntity (Sulfur Cube & lunar effects). */
@Mixin(LivingEntity.class)
abstract class LivingEntityEffectsMixin {
    @Inject(method = "canBeAffected", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$capSulfurLevitation(MobEffectInstance effect, CallbackInfoReturnable<Boolean> callback) {
        if (effect.getEffect().equals(MobEffects.LEVITATION) && (Object) this instanceof SulfurCube cube
            && !cube.level().isClientSide() && cube.getY() > cube.level().getMaxY() + 50) {
            callback.setReturnValue(false);
        }
    }

    @ModifyVariable(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
        at = @At("HEAD"), argsOnly = true)
    private MobEffectInstance vanillaIdeas$keepSulfurCubeEffects(MobEffectInstance effect) {
        if (!((Object) this instanceof SulfurCube cube) || cube.level().isClientSide()
            || !IdeasConfig.enabled(Feature.SULFUR_CUBE_POTIONS) || effect.getEffect().value().isInstantaneous()) {
            return effect;
        }
        return new MobEffectInstance(effect.getEffect(), MobEffectInstance.INFINITE_DURATION,
            effect.getAmplifier(), effect.isAmbient(), false, false);
    }

    @WrapOperation(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffectInstance;update(Lnet/minecraft/world/effect/MobEffectInstance;)Z"))
    private boolean vanillaIdeas$mergeMoonEffect(MobEffectInstance current, MobEffectInstance incoming, Operation<Boolean> original) {
        if (!current.isInfiniteDuration()) {
            return original.call(current, incoming);
        }
        return BloodMoonEffects.merge((LivingEntity) (Object) this, current, incoming, original);
    }

    @ModifyVariable(method = "forceAddEffect", at = @At("HEAD"), argsOnly = true)
    private MobEffectInstance vanillaIdeas$replaceMoonEffect(MobEffectInstance incoming) {
        return BloodMoonEffects.replace((LivingEntity) (Object) this, incoming);
    }

    @WrapOperation(method = "tickEffects", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/effect/MobEffectInstance;tickServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/Runnable;)Z"))
    private boolean vanillaIdeas$tickMoonEffect(MobEffectInstance effect, ServerLevel level, LivingEntity mob,
                                                Runnable update, Operation<Boolean> original) {
        boolean active = original.call(effect, level, mob, update);
        if (active && BloodMoon.isOverworldScarlet() && effect.isInfiniteDuration() && BloodMoonEffects.tickOverlay(mob, effect)) {
            update.run();
        }
        return active;
    }

    @Inject(method = "removeEffectNoUpdate", at = @At("RETURN"))
    private void vanillaIdeas$removeMoonEffect(Holder<MobEffect> type, CallbackInfoReturnable<MobEffectInstance> result) {
        var effect = result.getReturnValue();
        if (effect != null) {
            BloodMoonEffects.removed((LivingEntity) (Object) this, effect);
        }
    }

    @Inject(method = "onEffectsRemoved", at = @At("HEAD"))
    private void vanillaIdeas$removeMoonEffects(Collection<MobEffectInstance> effects, CallbackInfo callback) {
        for (var effect : effects) {
            BloodMoonEffects.removed((LivingEntity) (Object) this, effect);
        }
    }
}
