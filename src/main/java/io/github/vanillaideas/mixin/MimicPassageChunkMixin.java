package io.github.vanillaideas.mixin;

import io.github.vanillaideas.mimic.MimicPassages;
import io.github.vanillaideas.mining.TreeHarvest;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class MimicPassageChunkMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void vanillaIdeas$forgetReplacedPassage(BlockPos pos, BlockState state, int flags,
                                                    CallbackInfoReturnable<BlockState> result) {
        BlockState previous = result.getReturnValue();
        if (previous == null || previous == state) return;
        var chunk = (LevelChunk) (Object) this;
        if (chunk.getLevel() instanceof net.minecraft.server.level.ServerLevel server) {
            if (MimicPassages.hasTrackedChunk(server, chunk.getPos().pack())) {
                MimicPassages.onReplacement(chunk, pos, previous);
            }
            TreeHarvest.onReplacement(chunk, pos, previous, state);
        }
    }
}
