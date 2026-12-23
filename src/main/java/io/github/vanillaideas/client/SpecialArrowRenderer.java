package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.arrow.ModArrows;
import io.github.vanillaideas.arrow.SpecialArrow;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.model.object.projectile.ArrowModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;

public final class SpecialArrowRenderer extends EntityRenderer<SpecialArrow, ArrowRenderState> {
    private static final ModelLayerLocation TORCH_FLAME = new ModelLayerLocation(VanillaIdeas.id("torch_arrow"), "flame");
    private final ArrowModel model;
    private final ArrowModel flame;
    private final Identifier texture;

    private SpecialArrowRenderer(EntityRendererProvider.Context context, String id, ModelLayerLocation layer, boolean glowingTip) {
        super(context);
        this.model = new ArrowModel(context.bakeLayer(layer));
        this.texture = VanillaIdeas.id("textures/entity/projectiles/" + id + ".png");
        this.flame = glowingTip ? new ArrowModel(context.bakeLayer(TORCH_FLAME)) : null;
    }

    static void register() {
        register(ModArrows.GALE_TYPE, "gale_arrow", ModelLayers.ARROW);
        registerTipped(ModArrows.EXPLOSIVE_TYPE, "explosive_arrow", 5);
        ModelLayerRegistry.registerModelLayer(TORCH_FLAME, () -> {
            MeshDefinition mesh = new MeshDefinition();
            mesh.getRoot().addOrReplaceChild("flame", CubeListBuilder.create().texOffs(0, 16)
                .addBox(2.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F), PartPose.ZERO);
            return LayerDefinition.create(mesh.transformed(pose -> pose.scaled(0.9F)), 32, 32);
        });
        VanillaIdeasClient.registerEntityRenderer(ModArrows.TORCH_TYPE, context -> new SpecialArrowRenderer(
            context, "torch_arrow", ModelLayers.ARROW, true));
        register(ModArrows.PRISMARINE_TYPE, "prismarine_arrow", ModelLayers.ARROW);
        registerTipped(ModArrows.POUCH_TYPE, "pouch_arrow", 5);
        registerTipped(ModArrows.SLIME_TYPE, "slime_arrow", 4);
    }

    private static void registerTipped(EntityType<SpecialArrow> type, String id, int tipSize) {
        ModelLayerLocation layer = new ModelLayerLocation(VanillaIdeas.id(id), "main");
        ModelLayerRegistry.registerModelLayer(layer, () -> ArrowModel.createBodyLayer().apply(mesh -> {
            float edge = -tipSize / 2.0F;
            mesh.getRoot().addOrReplaceChild("tip", CubeListBuilder.create().texOffs(0, 16)
                .addBox(1.5F, edge, edge, tipSize, tipSize, tipSize), PartPose.ZERO);
            return mesh;
        }));
        register(type, id, layer);
    }

    private static void register(EntityType<SpecialArrow> type, String id, ModelLayerLocation layer) {
        VanillaIdeasClient.registerEntityRenderer(type, context -> new SpecialArrowRenderer(context, id, layer, false));
    }

    @Override public ArrowRenderState createRenderState() { return new ArrowRenderState(); }

    @Override
    public void extractRenderState(SpecialArrow arrow, ArrowRenderState state, float partialTick) {
        super.extractRenderState(arrow, state, partialTick);
        state.xRot = arrow.getXRot(partialTick);
        state.yRot = arrow.getYRot(partialTick);
        state.shake = arrow.shakeTime - partialTick;
    }

    @Override
    public void submit(ArrowRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, state.yRot - 90.0F);
        pose.rotateDegrees(Axis.ZP, state.xRot);
        collector.submitModel(model, state, pose, texture, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        if (flame != null) {
            collector.submitModel(flame, state, pose, texture, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, state.outlineColor);
        }
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }
}
