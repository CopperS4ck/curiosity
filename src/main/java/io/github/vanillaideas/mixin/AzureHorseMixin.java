package io.github.vanillaideas.mixin;

import io.github.vanillaideas.moon.AzureMoon;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.ai.goal.RunAroundLikeCrazyGoal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RunAroundLikeCrazyGoal.class)
abstract class AzureHorseMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/animal/equine/AbstractHorse;modifyTemper(I)I"))
    private int vanillaIdeas$buildTrust(AbstractHorse horse, int amount, Operation<Integer> original) {
        return original.call(horse, AzureMoon.active(horse.level()) ? amount * 2 : amount);
    }
}
