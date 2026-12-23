package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.endersent.EndersentContent;
import io.github.vanillaideas.endersent.EndersentEyeEntity;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Renders the floating Endersent's Eye orb in world with a base textured shell and separate emissive iris layer.
 */
@Environment(EnvType.CLIENT)
public final class EndersentEyeRenderer extends EntityRenderer<EndersentEyeEntity, EndersentEyeRenderer.EyeRenderState> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(VanillaIdeas.id("endersent_eye_orb"), "main");
    private static final Identifier ORB_TEX = VanillaIdeas.id("textures/entity/endersent/endersent_eye_orb.png");
    private static final Identifier ORB_EMISSIVE_TEX = VanillaIdeas.id("textures/entity/endersent/endersent_eye_orb_emissive.png");
    private static final RenderType BASE_RENDER_TYPE = RenderTypes.entityTranslucent(ORB_TEX);
    private static final RenderType EMISSIVE_RENDER_TYPE = RenderTypes.eyes(ORB_EMISSIVE_TEX);

    private static final RenderType SEARCH_RENDER_TYPE = RenderTypes.entityTranslucent(
        VanillaIdeas.id("textures/entity/endersent/endersent_eye_orbshift.png"));
    private static final RenderType SEARCH_EMISSIVE_RENDER_TYPE = RenderTypes.eyes(
        VanillaIdeas.id("textures/entity/endersent/endersent_eye_orb_emissiveshift.png"));

    private final EyeOrbModel model;

    public EndersentEyeRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = new EyeOrbModel(context.bakeLayer(LAYER));
        this.shadowRadius = 0.0F;
    }

    public static void register() {
        ModelLayerRegistry.registerModelLayer(LAYER, EyeOrbModel::createLayer);
        VanillaIdeasClient.registerEntityRenderer(EndersentContent.ENDERSENT_EYE_ENTITY, EndersentEyeRenderer::new);
    }

    @Override
    public EyeRenderState createRenderState() {
        return new EyeRenderState();
    }

    @Override
    public void extractRenderState(EndersentEyeEntity entity, EyeRenderState state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.mode = entity.getMode();
        state.searching = entity.isSearching();
        state.yaw = entity.getRenderYaw(partialTicks);
        state.pitch = entity.getRenderPitch(partialTicks);
        state.hideForLocalViewer = EndersentEyeClient.shouldHideOrbForViewer(entity.getId());
    }

    @Override
    public void submit(
        EyeRenderState state,
        PoseStack pose,
        SubmitNodeCollector collector,
        CameraRenderState cameraState
    ) {
        if (state.hideForLocalViewer) {
            return;
        }
        pose.pushPose();
        float bob = Mth.sin(state.ageInTicks * 0.14F) * 0.045F;
        float pulse = 0.44F * (1.0F + 0.045F * Mth.sin(state.ageInTicks * 0.2F));
        pose.translate(0.0, 0.225 + bob, 0.0);
        pose.rotateDegrees(Axis.YP, 180.0F - state.yaw);
        pose.rotateDegrees(Axis.XP, -state.pitch);
        if (state.mode != EndersentEyeEntity.MODE_HOVERING) {
            pose.rotateDegrees(Axis.ZP, state.ageInTicks * (state.mode == EndersentEyeEntity.MODE_RETURNING ? 16.0F : 7.0F));
        }
        pose.scale(pulse, pulse, pulse);

        collector.submitModel(this.model, state, pose, state.searching ? SEARCH_RENDER_TYPE : BASE_RENDER_TYPE, state.lightCoords,
            OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
        collector.order(1).submitModel(this.model, state, pose,
            state.searching ? SEARCH_EMISSIVE_RENDER_TYPE : EMISSIVE_RENDER_TYPE, state.lightCoords,
            OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
        pose.popPose();
        super.submit(state, pose, collector, cameraState);
    }

    public static final class EyeRenderState extends EntityRenderState {
        public byte mode;
        public float yaw;
        public float pitch;
        public boolean hideForLocalViewer;
        public boolean searching;
    }

    public static final class EyeOrbModel extends EntityModel<EyeRenderState> {
        public EyeOrbModel(ModelPart root) {
            super(root);
        }

        public static LayerDefinition createLayer() {
            var mesh = new MeshDefinition();
            var root = mesh.getRoot();
            root.addOrReplaceChild("orb", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4.0F, -4.0F, -4.0F, 8.0F, 8.0F, 8.0F),
                PartPose.ZERO);
            return LayerDefinition.create(mesh, 32, 16);
        }
    }
}
