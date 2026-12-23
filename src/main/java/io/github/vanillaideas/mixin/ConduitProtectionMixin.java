package io.github.vanillaideas.mixin;

import io.github.vanillaideas.block.CoralProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ConduitBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ConduitBlockEntity.class)
abstract class ConduitProtectionMixin {

    @Inject(method = "serverTick", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/block/entity/ConduitBlockEntity;isActive:Z", opcode = org.objectweb.asm.Opcodes.PUTFIELD, shift = At.Shift.AFTER))
    private static void vanillaIdeas$indexConduit(Level level, BlockPos pos, BlockState state,
                                                 ConduitBlockEntity conduit, CallbackInfo callback) {
        if (level instanceof ServerLevel serverLevel) {
            CoralProtection.update(serverLevel, pos, conduit.isActive());
        }
    }

}
