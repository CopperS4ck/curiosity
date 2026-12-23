package io.github.vanillaideas.mixin;

import io.github.vanillaideas.moon.AzureMoon;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BaseSpawner.class)
abstract class AzureSpawnerMixin {
    // The selected type is known here, including spawners with randomized entries and custom rules.
    @WrapOperation(method = "serverTick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/EntityType;loadEntityRecursive(Lnet/minecraft/world/level/storage/ValueInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnReason;Lnet/minecraft/world/entity/EntityProcessor;)Lnet/minecraft/world/entity/Entity;"))
    private Entity vanillaIdeas$pauseMonsterSpawn(ValueInput input, Level level, EntitySpawnReason reason,
            EntityProcessor afterLoad, Operation<Entity> original, @Local Optional<EntityType<?>> selected) {
        return selected.isPresent() && AzureMoon.suppressSpawner(level, selected.get()) ? null
            : original.call(input, level, reason, afterLoad);
    }
}
