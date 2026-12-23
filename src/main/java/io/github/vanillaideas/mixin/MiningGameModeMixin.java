package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.injection.At;
import io.github.vanillaideas.mining.MiningEnchantments;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ServerPlayerGameMode.class)
abstract class MiningGameModeMixin {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;

    @WrapOperation(method = "destroyBlock", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemStack;mineBlock(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;)V"))
    private void vanillaIdeas$protectAxe(ItemStack stack, Level level, BlockState state, BlockPos pos, Player player, Operation<Void> original) {
        if (!MiningEnchantments.clearingLeaves(state, pos, player)) {
            original.call(stack, level, state, pos, player);
        }
    }

    @org.spongepowered.asm.mixin.Unique private BlockPos vanillaIdeas$digPos;
    @org.spongepowered.asm.mixin.Unique private net.minecraft.core.Direction vanillaIdeas$digFace;

    @org.spongepowered.asm.mixin.injection.Inject(method = "handleBlockBreakAction", at = @At("HEAD"))
    private void vanillaIdeas$rememberDigFace(BlockPos pos, net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action action,
        net.minecraft.core.Direction face, int maxY, int sequence, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (action == net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
            vanillaIdeas$digPos = pos.immutable();
            vanillaIdeas$digFace = face;
        }
    }

    @WrapMethod(method = "destroyBlock")
    private boolean vanillaIdeas$harvest(BlockPos pos, Operation<Boolean> original) {
        return MiningEnchantments.breakBlock(player, level, pos,
            pos.equals(vanillaIdeas$digPos) ? vanillaIdeas$digFace : null, target -> original.call(target));
    }
}
