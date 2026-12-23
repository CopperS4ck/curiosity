package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.mimic.MimicPassages;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lets players standing inside a phantom block (mimic passage) mine and attack through it
 * instead of targeting the phantom block itself. Checked lazily once per ClipContext.
 */
@Mixin(ClipContext.class)
abstract class MimicPassageClipMixin {
    @Shadow @Final private Vec3 from;
    @Shadow @Final private ClipContext.Block block;
    @Unique private byte vanillaIdeas$fromPassage;

    @ModifyReturnValue(method = "getBlockShape", at = @At("RETURN"))
    private VoxelShape vanillaIdeas$passThroughWhenInside(VoxelShape shape, BlockState state, BlockGetter level, BlockPos pos) {
        if (shape == Shapes.empty() || this.block != ClipContext.Block.OUTLINE || !MimicPassages.hasAnyKnown()) {
            return shape;
        }
        if (vanillaIdeas$fromPassage == 0) {
            vanillaIdeas$fromPassage = MimicPassages.isMarkedAt(level, BlockPos.containing(this.from)) ? (byte) 2 : (byte) 1;
        }
        return vanillaIdeas$fromPassage == 2 && MimicPassages.marked(level, pos, state) ? Shapes.empty() : shape;
    }
}
