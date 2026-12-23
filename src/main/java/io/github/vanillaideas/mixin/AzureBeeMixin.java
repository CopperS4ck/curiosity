package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.moon.AzureMoon;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Bee.class)
abstract class AzureBeeMixin {
    @WrapOperation(method = "wantsToEnterHive", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/world/phys/Vec3;)Ljava/lang/Object;"))
    private Object vanillaIdeas$allowNightPollination(EnvironmentAttributeSystem attributes, EnvironmentAttribute<?> key,
            Vec3 pos, Operation<Object> original) {
        var level = ((Bee) (Object) this).level();
        return AzureMoon.active(level) ? level.isRaining() : original.call(attributes, key, pos);
    }
}
