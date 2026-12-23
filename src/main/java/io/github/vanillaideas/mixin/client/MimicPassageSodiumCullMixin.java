package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.mimic.MimicPassages;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents Sodium from culling neighbor block faces adjacent to phantom blocks (MimicPassages),
 * eliminating X-ray holes when peeking from inside a phantom block under carpets/slabs.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.model.AbstractBlockRenderContext", remap = false)
abstract class MimicPassageSodiumCullMixin {
    @Shadow protected BlockAndTintGetter level;
    @Shadow protected BlockPos pos;
    @Shadow @Final private BlockPos.MutableBlockPos cachedPositionObject;

    @Inject(method = "shouldDrawSide", at = @At("HEAD"), cancellable = true, require = 0)
    private void vanillaIdeas$keepFacesNearPassage(Direction face, CallbackInfoReturnable<Boolean> cir) {
        if (!MimicPassages.hasClientPassages()) {
            return;
        }
        if (!MimicPassages.isClientPassage(pos)
            && MimicPassages.isClientPassage(cachedPositionObject.setWithOffset(pos, face))) {
            cir.setReturnValue(true);
        }
    }
}
