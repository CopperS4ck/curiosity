package io.github.vanillaideas.mixin.client;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.vanillaideas.client.EndersentEyeClient;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class EyeGameRendererMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$hideHandWhileViewingEye(
        CameraRenderState cameraState, PlayerRenderState playerState, GpuTextureView depthTextureView, CallbackInfo ci
    ) {
        if (!cameraState.isPanoramicMode && EndersentEyeClient.shouldSuppressFirstPersonVisuals()) {
            ci.cancel();
        }
    }

    @Inject(method = {"bobView", "bobHurt"}, at = @At("HEAD"), cancellable = true, require = 2)
    private void vanillaIdeas$skipBobbingInEye(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
        if (!cameraState.isPanoramicMode && EndersentEyeClient.shouldSuppressFirstPersonVisuals()) {
            ci.cancel();
        }
    }
}
