package io.github.vanillaideas.mixin;

import io.github.vanillaideas.moon.MoonRitual;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Intercept before the fire queues ignition and damage for the item entity.
@Mixin(BaseFireBlock.class)
abstract class LunarOfferingMixin {
    @Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$lunarOffering(BlockState state, Level level, BlockPos pos, Entity entity,
            InsideBlockEffectApplier effects, boolean inside, CallbackInfo callback) {
        if (level instanceof ServerLevel server && state.is(Blocks.SOUL_FIRE) && entity instanceof ItemEntity item
            && MoonRitual.handle(server, pos, item)) {
            callback.cancel();
        }
    }
}
