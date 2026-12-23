package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.crystal.CrystalShieldEntity;
import io.github.vanillaideas.crystal.DragonCrystals;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** Renders a crisp flat 2D vanilla-style crystal shield panel (1:1 with reference video). */
@Environment(EnvType.CLIENT)
public final class CrystalShieldRenderer extends EntityRenderer<CrystalShieldEntity, CrystalShieldRenderer.ShieldRenderState> {
    private static final Identifier SHIELD_TEXTURE = VanillaIdeas.id("textures/entity/crystal_shield.png");
    private static final float HALF_SIZE = 0.56F;

    public CrystalShieldRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    public static void register() {
        VanillaIdeasClient.registerEntityRenderer(DragonCrystals.CRYSTAL_SHIELD, CrystalShieldRenderer::new);
    }

    @Override
    public ShieldRenderState createRenderState() {
        return new ShieldRenderState();
    }

    @Override
    public void extractRenderState(CrystalShieldEntity entity, ShieldRenderState state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.yaw = entity.getYRot(partialTicks);
    }

    @Override
    public void submit(ShieldRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0.0F, 0.45F, 0.0F);
        poseStack.rotateDegrees(Axis.YP, -state.yaw);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(SHIELD_TEXTURE), (pose, out) -> {
            float s = HALF_SIZE;
            int light = state.lightCoords;
            out.addVertex(pose, -s, -s, 0.0F).setColor(-1).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 0.0F, 1.0F);
            out.addVertex(pose, s, -s, 0.0F).setColor(-1).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 0.0F, 1.0F);
            out.addVertex(pose, s, s, 0.0F).setColor(-1).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 0.0F, 1.0F);
            out.addVertex(pose, -s, s, 0.0F).setColor(-1).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 0.0F, 1.0F);
        });
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }

    public static final class ShieldRenderState extends EntityRenderState {
        public float yaw;
    }
}
