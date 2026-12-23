package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.vanillaideas.moon.BloodMoonSpawns;
import net.minecraft.world.entity.MobCategory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.world.level.LocalMobCapCalculator$MobCounts")
abstract class BloodMoonLocalCapMixin {
    @ModifyExpressionValue(method = "canSpawn", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/MobCategory;getMaxInstancesPerChunk()I"))
    private int vanillaIdeas$monsterCap(int cap, MobCategory category) {
        return BloodMoonSpawns.cap(cap, category);
    }
}
