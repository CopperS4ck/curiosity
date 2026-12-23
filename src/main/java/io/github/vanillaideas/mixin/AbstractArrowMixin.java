package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.arrow.ArrowBaseDamage;
import io.github.vanillaideas.arrow.SpecialArrow;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(AbstractArrow.class)
abstract class AbstractArrowMixin implements ArrowBaseDamage {
    @Shadow private double baseDamage;

    @Override
    public double vanillaIdeas$getBaseDamage() {
        return baseDamage;
    }

    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/projectile/arrow/AbstractArrow;isInWater()Z"), require = 2)
    private boolean vanillaIdeas$useAirPhysicsForPrismarine(boolean inWater) {
        return inWater && !((Object) this instanceof SpecialArrow arrow && arrow.ignoresWaterResistance());
    }

    // The faster flight changes trajectory without granting an extra damage multiplier.
    @ModifyExpressionValue(method = "onHitEntity", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/phys/Vec3;length()D"))
    private double vanillaIdeas$normalizeHitSpeed(double speed) {
        return (Object) this instanceof SpecialArrow arrow ? arrow.vanillaImpactSpeed(speed) : speed;
    }

    // Scale the finished vanilla hit, after Power and critical damage but before target defenses.
    @ModifyArg(method = "onHitEntity", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"),
        index = 1)
    private float vanillaIdeas$scaleGaleDamage(float damage, @Local(argsOnly = true) EntityHitResult hit) {
        return (Object) this instanceof SpecialArrow arrow ? arrow.scaleHitDamage(damage, hit.getLocation()) : damage;
    }
}
