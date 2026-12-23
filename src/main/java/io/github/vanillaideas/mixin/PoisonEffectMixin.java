package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.FangPoison;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MobEffectInstance.class)
abstract class PoisonEffectMixin implements FangPoison.Dose {
    @Unique private int vanillaIdeas$poisonDamage;
    @Unique private int vanillaIdeas$duration;
    @Unique private int vanillaIdeas$expectedDuration;
    @Unique private int vanillaIdeas$damageProgress;

    @Override
    public void vanillaIdeas$setDose(int duration, int damage) {
        vanillaIdeas$duration = duration;
        vanillaIdeas$expectedDuration = duration;
        vanillaIdeas$poisonDamage = damage;
    }

    @WrapOperation(method = "tickServer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/effect/MobEffect;shouldApplyEffectTickThisTick(II)Z"))
    private boolean vanillaIdeas$controlledPoison(MobEffect effect, int remaining, int amplifier,
                                                Operation<Boolean> vanilla, ServerLevel level, LivingEntity target) {
        if (vanillaIdeas$poisonDamage == 0) {
            return vanilla.call(effect, remaining, amplifier);
        }
        // A vanilla poison application can replace the details of the existing effect instance.
        if (remaining != vanillaIdeas$expectedDuration || amplifier != 0) {
            vanillaIdeas$poisonDamage = 0;
            return vanilla.call(effect, remaining, amplifier);
        }
        vanillaIdeas$expectedDuration--;
        // Spread whole points across the full duration, even when the damage does not divide 100 ticks.
        vanillaIdeas$damageProgress += vanillaIdeas$poisonDamage;
        if (vanillaIdeas$damageProgress >= vanillaIdeas$duration) {
            vanillaIdeas$damageProgress -= vanillaIdeas$duration;
            FangPoison.damage(level, target);
        }
        return false;
    }
}
