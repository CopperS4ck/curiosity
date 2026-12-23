package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.vanillaideas.moon.BloodMoonMobs;
import io.github.vanillaideas.moon.AzureMoon;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.zombie.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Keep vanilla reinforcement behavior without allowing it to spawn further lunar variants.
@Mixin(Zombie.class)
abstract class BloodMoonZombieReinforcementMixin {
    @WrapOperation(method = "hurtServer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;isSpawningMonsters()Z"))
    private boolean vanillaIdeas$preventAzureReinforcements(ServerLevel level, Operation<Boolean> original) {
        return !AzureMoon.active(level) && original.call(level);
    }
    @ModifyExpressionValue(method = "hurtServer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/monster/zombie/Zombie;getType()Lnet/minecraft/world/entity/EntityType;"))
    private EntityType<?> vanillaIdeas$vanillaReinforcement(EntityType<?> type) {
        return BloodMoonMobs.vanillaType(type);
    }
}
