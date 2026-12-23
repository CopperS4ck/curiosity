package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.mimic.MimicPassages;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PathfindingContext.class)
abstract class MimicPassagePathMixin {
    @Shadow @Final private CollisionGetter level;
    @Shadow @Final private BlockPos.MutableBlockPos mutablePos;

    @ModifyReturnValue(method = "getPathTypeFromState", at = @At("RETURN"))
    private PathType vanillaIdeas$allowPathsThroughPassages(PathType original, int x, int y, int z) {
        if (original != PathType.BLOCKED || !MimicPassages.hasAnyKnown()) return original;
        return MimicPassages.isMarkedAt(level, mutablePos.set(x, y, z)) ? PathType.OPEN : original;
    }
}
