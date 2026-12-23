package io.github.vanillaideas.mixin;

import io.github.vanillaideas.belt.ToolBeltContainer;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Allows Creative Mode inventory edits on Tool Belt slots (indices >= 46) to sync to the server. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerCreativeSlotMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handleSetCreativeModeSlot", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$allowCreativeToolBeltSlots(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo ci) {
        int slotNum = packet.slotNum();
        if (slotNum <= 45) {
            return;
        }
        PacketUtils.ensureRunningOnSameThread(packet, (ServerGamePacketListenerImpl) (Object) this, this.player.level());
        if (!this.player.hasInfiniteMaterials()) {
            return;
        }
        var invMenu = this.player.inventoryMenu;
        if (slotNum >= invMenu.slots.size()) {
            return;
        }
        Slot slot = invMenu.getSlot(slotNum);
        if (!(slot.container instanceof ToolBeltContainer)) {
            return;
        }
        ItemStack stack = packet.itemStack();
        if (!stack.isItemEnabled(this.player.level().enabledFeatures())) {
            ci.cancel();
            return;
        }
        boolean valid = stack.isEmpty() || (stack.getCount() <= stack.getMaxStackSize() && slot.mayPlace(stack));
        if (valid) {
            slot.setByPlayer(stack);
            invMenu.setRemoteSlot(slotNum, stack);
            invMenu.broadcastChanges();
        }
        ci.cancel();
    }
}
