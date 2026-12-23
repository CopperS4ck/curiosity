package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.client.EndersentEyeClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class EyeMouseMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$scrollEyeZoom(long window, double xOffset, double yOffset, CallbackInfo callback) {
        Minecraft minecraft = Minecraft.getInstance();
        if (window == minecraft.getWindow().handle() && minecraft.gui.screen() == null && minecraft.gui.overlay() == null
            && EndersentEyeClient.isViewing() && yOffset != 0.0) {
            minecraft.getFramerateLimitTracker().onInputReceived();
            EndersentEyeClient.scrollZoom(yOffset);
            callback.cancel();
        }
    }

    @WrapOperation(
        method = "turnPlayer",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V")
    )
    private void vanillaIdeas$rotateEyeCameraInsteadOfBody(
        LocalPlayer player, double yawDelta, double pitchDelta, Operation<Void> original
    ) {
        if (EndersentEyeClient.isViewing()) {
            EndersentEyeClient.turnCamera(yawDelta, pitchDelta);
            return;
        }
        original.call(player, yawDelta, pitchDelta);
    }
}
