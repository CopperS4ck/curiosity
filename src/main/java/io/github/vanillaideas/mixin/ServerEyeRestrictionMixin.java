package io.github.vanillaideas.mixin;

import io.github.vanillaideas.endersent.EndersentEyeManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Authoritative server guards while a player is viewing through Endersent's Eye:
 * locks world interactions, mining, and containers during remote viewing.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerEyeRestrictionMixin {
    @Unique
    private static final String vanillaIdeas$THREAD_CHECK =
        "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;"
            + "Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    @Shadow public ServerPlayer player;

    @Shadow public abstract void ackBlockChangesUpTo(int sequence);

    @Shadow public abstract boolean hasClientLoaded();

    @Inject(method = "handlePlayerAction",
        at = @At(value = "INVOKE", target = vanillaIdeas$THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void vanillaIdeas$blockViewingPlayerActions(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (this.hasClientLoaded() && EndersentEyeManager.isViewing(this.player)) {
            this.ackBlockChangesUpTo(packet.getSequence());
            ci.cancel();
        }
    }

    @Inject(method = "handleUseItemOn",
        at = @At(value = "INVOKE", target = vanillaIdeas$THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void vanillaIdeas$blockViewingUseItemOn(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        if (this.hasClientLoaded() && EndersentEyeManager.isViewing(this.player)) {
            this.ackBlockChangesUpTo(packet.sequence());
            var hit = packet.hitResult();
            BlockPos pos = hit.getBlockPos();
            if (this.player.isWithinBlockInteractionRange(pos, 1.0)) {
                ServerLevel level = this.player.level();
                vanillaIdeas$resyncLoadedBlock(level, pos);
                vanillaIdeas$resyncLoadedBlock(level, pos.relative(hit.getDirection()));
            }
            ci.cancel();
        }
    }

    @Unique
    private void vanillaIdeas$resyncLoadedBlock(ServerLevel level, BlockPos pos) {
        if (level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos)) {
            this.player.connection.send(new ClientboundBlockUpdatePacket(level, pos));
        }
    }

    @Inject(method = "handleUseItem",
        at = @At(value = "INVOKE", target = vanillaIdeas$THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void vanillaIdeas$blockViewingUseItem(ServerboundUseItemPacket packet, CallbackInfo ci) {
        if (this.hasClientLoaded() && EndersentEyeManager.isViewing(this.player)) {
            this.ackBlockChangesUpTo(packet.sequence());
            ci.cancel();
        }
    }

    @Inject(method = {"handleAttack", "handleInteract"},
        at = @At(value = "INVOKE", target = vanillaIdeas$THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void vanillaIdeas$blockViewingEntityInteractions(CallbackInfo ci) {
        if (EndersentEyeManager.isViewing(this.player)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleSetCarriedItem", at = @At("TAIL"))
    private void vanillaIdeas$exitViewOnHotbarChange(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        EndersentEyeManager.handleHotbarSlotChange(this.player);
    }

    @Inject(method = "handleContainerClick",
        at = @At(value = "INVOKE", target = vanillaIdeas$THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void vanillaIdeas$blockViewingContainerClick(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        if (EndersentEyeManager.isViewing(this.player)) {
            if (this.player.containerMenu.containerId == packet.containerId()) {
                this.player.containerMenu.sendAllDataToRemote();
            }
            ci.cancel();
        }
    }

    @Inject(method = "handleContainerClick", at = @At("TAIL"))
    private void vanillaIdeas$sanitizeMovedEyeStack(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        EndersentEyeManager.sanitizeAfterContainerClick(this.player);
    }
}
