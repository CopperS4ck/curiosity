package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;

import java.util.Set;

/** Renders the Tool Belt as a flat 2D skin-layer wrap around the player's waist (with a separate flat buckle). */
@SuppressWarnings("UnstableApiUsage")
@Environment(EnvType.CLIENT)
public final class ToolBeltLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    public static final RenderStateDataKey<Boolean> WORN = RenderStateDataKey.create(() -> "Worn tool belt");

    private static final RenderType BELT_RENDER_TYPE =
        RenderTypes.armorCutoutNoCull(VanillaIdeas.id("textures/entity/tool_belt.png"));

    private static final Set<Direction> BAND_FACES = Set.of(
        Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST);

    private final ModelPart skinBand;
    private final ModelPart jacketBand;
    private final ModelPart armorBand;

    private ToolBeltLayer(AvatarRenderer<?> parent) {
        super(parent);
        LayerDefinition layer = createLayer();
        this.skinBand = bakeBand(layer, 0.07F);
        this.jacketBand = bakeBand(layer, 0.31F);
        this.armorBand = bakeBand(layer, 0.55F);
    }

    static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new ToolBeltLayer(avatar));
            }
        });
    }

    private static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition r = mesh.getRoot();

        // One row on each side of the torso/leg seam. The buckle extends half a texel above and below the leather.
        r.addOrReplaceChild("band",
            CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, 11.0F, -2.0F, 8.0F, 2.0F, 4.0F, BAND_FACES),
            PartPose.ZERO);

        r.addOrReplaceChild("buckle",
            CubeListBuilder.create().texOffs(6, 10).addBox(-2.0F, 10.5F, -2.015F, 4.0F, 3.0F, 0.0F,
                Set.of(Direction.NORTH)),
            PartPose.ZERO);

        return LayerDefinition.create(mesh, 32, 16);
    }

    private static ModelPart bakeBand(LayerDefinition layer, float clearance) {
        ModelPart band = layer.bakeRoot();
        band.xScale = (4.0F + clearance) / 4.0F;
        band.zScale = (2.0F + clearance) / 2.0F;
        return band;
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
        if (!state.getDataOrDefault(WORN, false) || state.isInvisible) {
            return;
        }
        ModelPart band = !state.legsEquipment.isEmpty() ? this.armorBand
            : state.showJacket ? this.jacketBand : this.skinBand;
        pose.pushPose();
        getParentModel().root().translateAndRotate(pose);
        getParentModel().body.translateAndRotate(pose);
        collector.order(1).submitModelPart(band, pose, BELT_RENDER_TYPE, light, OverlayTexture.NO_OVERLAY,
            null, -1, state.outlineColor);
        pose.popPose();
    }
}
