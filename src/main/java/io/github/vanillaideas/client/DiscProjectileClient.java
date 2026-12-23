package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.vanillaideas.disc.DiscProjectile;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;

final class DiscProjectileClient extends ThrownItemRenderer<DiscProjectile> {
    private DiscProjectileClient(EntityRendererProvider.Context context) {
        super(context);
    }

    static void register() {
        VanillaIdeasClient.registerEntityRenderer(DiscProjectile.TYPE, DiscProjectileClient::new);
    }

    @Override
    public void submit(ThrownItemRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.rotateDegrees(Axis.XP, 75.0F);
        pose.rotateDegrees(Axis.ZP, state.ageInTicks * 36.0F);
        state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
    }

}
