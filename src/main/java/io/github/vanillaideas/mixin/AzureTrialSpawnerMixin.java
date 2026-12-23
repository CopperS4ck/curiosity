package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.moon.AzureMoon;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.entity.trialspawner.TrialSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TrialSpawner.class)
abstract class AzureTrialSpawnerMixin {
    @WrapOperation(method = "spawnMob", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Mob;setPersistenceRequired()V"))
    private void vanillaIdeas$recognizeTrialMob(Mob mob, Operation<Void> original) {
        original.call(mob);
        AzureMoon.markTrialMob(mob);
    }
}
