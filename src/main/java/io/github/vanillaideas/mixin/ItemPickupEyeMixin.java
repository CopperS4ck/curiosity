package io.github.vanillaideas.mixin;

import io.github.vanillaideas.endersent.EndersentEyeManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
abstract class ItemPickupEyeMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$preventPickupWhileViewing(Player player, CallbackInfo ci) {
        if (player instanceof ServerPlayer sp && EndersentEyeManager.isViewing(sp)) {
            ci.cancel();
        }
    }
}
