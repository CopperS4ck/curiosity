package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;

final class FogShadowModel extends Model<FogClient.Shadow> {
    private static final Identifier SHADOW_TEXTURE = Identifier.withDefaultNamespace("textures/block/black_concrete.png");
    private static FogShadowModel model;

    private final ModelPart head = root.getChild("head");
    private final ModelPart leftLeg = root.getChild("left_leg");
    private final ModelPart rightLeg = root.getChild("right_leg");
    private final ModelPart leftArm = root.getChild("left_arm");
    private final ModelPart rightArm = root.getChild("right_arm");

    private FogShadowModel() {
        super(LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0F), 64, 64).bakeRoot(),
            RenderTypes::entitySolid);
    }

    @Override
    public void setupAnim(FogClient.Shadow shadow) {
        super.setupAnim(shadow);
        int time = FogClient.age() - shadow.appears();
        if (shadow.turns()) {
            head.yRot = Math.clamp((time - 8) / 25F, 0F, 1F) * 0.26F;
        }
        float stride = stride(shadow);
        leftLeg.xRot = stride;
        rightLeg.xRot = -stride;
        leftArm.xRot = -0.45F * stride;
        rightArm.xRot = 0.45F * stride;
    }

    static void submit(PoseStack pose, LevelRenderState state, SubmitNodeCollector collector) {
        var client = Minecraft.getInstance();
        var shadow = FogClient.shadow();
        if (shadow == null || shadow.level() != client.level
            || state.cameraRenderState.fogType != FogType.NONE
            || FogClient.visualStrength(0) < 0.5F || FogClient.age() < shadow.appears()) {
            return;
        }
        float tick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float age = FogClient.age() + tick;
        float fade = Math.clamp(Math.min((age - shadow.appears()) / 32F, (shadow.until() - age) / 20F), 0F, 1F);
        if (fade <= 0F) {
            return;
        }
        if (model == null) {
            model = new FogShadowModel();
        }
        var camera = state.cameraRenderState.pos;
        var position = shadow.pos();
        pose.pushPose();
        pose.translate(position.x - camera.x, position.y - camera.y, position.z - camera.z);
        pose.rotateDegrees(Axis.YP, shadow.yaw());
        pose.translate(0F, Math.abs(stride(shadow)) * 0.12F, 0F);
        pose.scale(-0.87F, -1.12F, 0.87F);
        pose.translate(0F, -1.5F, 0F);
        collector.submitModel(model, shadow, pose, RenderTypes.entityTranslucent(SHADOW_TEXTURE, false),
            LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, (Math.round(255F * fade) << 24) | 0x444854, null, 0);
        pose.popPose();
    }

    private static float stride(FogClient.Shadow shadow) {
        if (!shadow.walks()) {
            return 0F;
        }
        float cycle = Math.clamp((FogClient.age() - shadow.appears() - 16) / 30F, 0F, 1F);
        return Mth.sin(cycle * Mth.TWO_PI * 2F) * Mth.sin(cycle * Mth.PI) * 0.24F;
    }
}
