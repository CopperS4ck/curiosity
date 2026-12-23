package io.github.vanillaideas.mixin;

import io.github.vanillaideas.mining.TreeHarvest;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
abstract class PlacedLogMixin {
    @Inject(method = "placeBlock", at = @At("RETURN"))
    private void vanillaIdeas$rememberPlacedLog(BlockPlaceContext context, BlockState state,
                                                CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && context.getLevel() instanceof ServerLevel server) {
            TreeHarvest.markPlaced(server, context.getClickedPos(), state);
        }
    }
}
