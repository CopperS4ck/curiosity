package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.config.IdeasConfig;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.cubemob.SulfurCube;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SulfurCube.class)
abstract class LevethiteSulfurCubeMixin {
    @Unique private static final ResourceKey<Item> vanillaIdeas$LEVETHITE_BLOCK =
        ResourceKey.create(Registries.ITEM, VanillaIdeas.id("levethite_block"));

    @WrapOperation(method = "knockback", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/monster/cubemob/SulfurCube;addDeltaMovement(DDD)V"))
    private void vanillaIdeas$limitLevethiteImpulse(SulfurCube cube, double dx, double dy, double dz, Operation<Void> original) {
        if (cube.getItemBySlot(EquipmentSlot.BODY).is(vanillaIdeas$LEVETHITE_BLOCK)) {
            Vec3 previous = cube.getDeltaMovement();
            double strength = IdeasConfig.server().levethiteKnockback;
            double x = previous.x + dx * strength;
            double z = previous.z + dz * strength;
            double horizontal = Math.hypot(x, z);
            if (horizontal > 2.2) {
                x *= 2.2 / horizontal;
                z *= 2.2 / horizontal;
            }
            double y = Math.clamp(previous.y + dy * strength, -1.7, 1.7);
            dx = x - previous.x;
            dy = y - previous.y;
            dz = z - previous.z;
        }
        original.call(cube, dx, dy, dz);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void vanillaIdeas$endHighLevitation(CallbackInfo callback) {
        SulfurCube cube = (SulfurCube) (Object) this;
        if ((cube.tickCount & 15) == 0 && !cube.level().isClientSide() && cube.hasEffect(MobEffects.LEVITATION)
            && cube.getY() > cube.level().getMaxY() + 50) {
            cube.removeEffect(MobEffects.LEVITATION);
        }
    }
}
