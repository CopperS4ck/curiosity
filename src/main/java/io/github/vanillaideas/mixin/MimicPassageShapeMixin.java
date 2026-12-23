package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.mimic.MimicPassages;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class MimicPassageShapeMixin {
    // The uncached branch delegates to the overload below. Check each lookup only once.
    @ModifyExpressionValue(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
        at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase$Cache;collisionShape:Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape vanillaIdeas$cachedShape(VoxelShape shape, BlockGetter level, BlockPos pos) {
        return vanillaIdeas$passageShape(shape, level, pos);
    }

    @ModifyReturnValue(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
        at = @At("RETURN"))
    private VoxelShape vanillaIdeas$entityShape(VoxelShape shape, BlockGetter level, BlockPos pos, CollisionContext context) {
        return vanillaIdeas$passageShape(shape, level, pos);
    }

    @Unique
    private VoxelShape vanillaIdeas$passageShape(VoxelShape shape, BlockGetter level, BlockPos pos) {
        return shape != Shapes.empty() && MimicPassages.marked(level, pos, (BlockState) (Object) this)
            ? Shapes.empty() : shape;
    }

    @ModifyReturnValue(method = "isSuffocating", at = @At("RETURN"))
    private boolean vanillaIdeas$noSuffocation(boolean original, BlockGetter level, BlockPos pos) {
        return original && !MimicPassages.marked(level, pos, (BlockState) (Object) this);
    }
}
