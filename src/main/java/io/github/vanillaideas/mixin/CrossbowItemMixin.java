package io.github.vanillaideas.mixin;

import io.github.vanillaideas.arrow.SpecialArrow;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CrossbowItem.class)
abstract class CrossbowItemMixin {
    @Inject(method = "shootProjectile", at = @At("HEAD"))
    private void vanillaIdeas$markSideProjectile(LivingEntity shooter, Projectile projectile, int index,
                                                float power, float spread, float angle,
                                                LivingEntity target, CallbackInfo callback) {
        if (index > 0 && projectile instanceof SpecialArrow arrow) {
            arrow.markSideProjectile();
        }
    }
}
