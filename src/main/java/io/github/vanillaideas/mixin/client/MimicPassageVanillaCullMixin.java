package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.mimic.MimicPassages;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla counterpart to MimicPassageSodiumCullMixin: keeps neighbor block faces rendered
 * next to phantom blocks so standing inside one never reveals caves underneath.
 */
@Mixin(ModelBlockRenderer.class)
abstract class MimicPassageVanillaCullMixin {
    @Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$keepFacesNearPassage(BlockAndTintGetter level, BlockState state, Direction direction,
                                                   BlockPos neighborPos, CallbackInfoReturnable<Boolean> cir) {
        if (MimicPassages.isClientPassage(neighborPos)
            && !MimicPassages.isClientPassage(neighborPos.relative(direction.getOpposite()))) {
            cir.setReturnValue(true);
        }
    }
}
