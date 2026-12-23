package io.github.vanillaideas.mixin;

import io.github.vanillaideas.moon.AzureMoon;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Creeper.class)
abstract class AzureCreeperMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void vanillaIdeas$defuse(CallbackInfo callback) {
        Creeper creeper = (Creeper) (Object) this;
        if (creeper.getSwellDir() > 0 && !creeper.isIgnited() && AzureMoon.active(creeper.level())
            && AzureMoon.ordinaryEnemy(creeper) && (creeper.getTarget() == null
                || creeper.getTarget() != creeper.getLastHurtByMob())) {
            creeper.setSwellDir(-1);
        }
    }
}
