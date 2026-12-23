package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.object.banner.BannerFlagModel;
import net.minecraft.client.model.object.banner.BannerModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Unit;

@SuppressWarnings("UnstableApiUsage")
public final class WornBannerLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    public static final RenderStateDataKey<Boolean> WORN = RenderStateDataKey.create(() -> "Worn ominous banner");
    private static final RenderType BANNER = RenderTypes.entitySolid(
        VanillaIdeas.id("textures/entity/worn_ominous_banner.png"));

    private final BannerModel pole = new BannerModel(BannerModel.createBodyLayer(true).bakeRoot());
    private final BannerFlagModel flag = new BannerFlagModel(BannerFlagModel.createFlagLayer(true).bakeRoot());

    private WornBannerLayer(AvatarRenderer<?> parent) {
        super(parent);
    }

    static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new WornBannerLayer(avatar));
            }
        });
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
        if (!state.getDataOrDefault(WORN, false) || state.isInvisible) {
            return;
        }
        pose.pushPose();
        getParentModel().root().translateAndRotate(pose);
        getParentModel().translateToHead(pose);
        CustomHeadLayer.translateToHead(pose, CustomHeadLayer.Transforms.DEFAULT);
        // Vanilla template_banner HEAD transform followed by the standing-banner special transform.
        pose.translate(0.0, 1.0, 7.0 / 16.0);
        pose.rotateDegrees(Axis.YP, 180.0F);
        pose.scale(1.0F, -1.0F, -1.0F);
        pose.translate(0.0, 0.75, 0.0);
        collector.submitModel(pole, Unit.INSTANCE, pose, BANNER, light, OverlayTexture.NO_OVERLAY,
            -1, null, state.outlineColor);
        collector.submitModel(flag, 0.0F, pose, BANNER, light, OverlayTexture.NO_OVERLAY,
            -1, null, state.outlineColor);
        pose.popPose();
    }
}
