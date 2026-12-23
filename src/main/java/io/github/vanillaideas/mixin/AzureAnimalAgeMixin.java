package io.github.vanillaideas.mixin;

import io.github.vanillaideas.moon.AzureMoon;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.AgeableWaterCreature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(AgeableMob.class)
abstract class AzureAnimalAgeMixin {
    @ModifyArg(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/AgeableMob;setAge(I)V"))
    private int vanillaIdeas$advanceAge(int age) {
        AgeableMob mob = (AgeableMob) (Object) this;
        if (age != 0 && (mob instanceof Animal || mob instanceof AgeableWaterCreature) && AzureMoon.active(mob.level())) {
            return age - Integer.signum(age);
        }
        return age;
    }
}
