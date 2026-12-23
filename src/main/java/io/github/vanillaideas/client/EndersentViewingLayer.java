package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;

/**
 * Displays the item sprite at the center of the avatar's face while the remote camera is active.
 */
@SuppressWarnings("UnstableApiUsage")
@Environment(EnvType.CLIENT)
public final class EndersentViewingLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    public static final RenderStateDataKey<Float> VIEWING_INTENSITY = RenderStateDataKey.create(() -> "Endersent Eye viewing intensity");
    public static final ModelLayerLocation GLYPH_LAYER = new ModelLayerLocation(VanillaIdeas.id("endersent_eye_glyph"), "main");
    private static final Identifier GLYPH_TEX = VanillaIdeas.id("textures/item/endersent_eye.png");
    private static final RenderType GLYPH_RENDER_TYPE = RenderTypes.entityTranslucentEmissive(GLYPH_TEX);

    private final GlyphModel glyphModel;

    private EndersentViewingLayer(AvatarRenderer<?> parent, ModelPart glyphRoot) {
        super(parent);
        this.glyphModel = new GlyphModel(glyphRoot);
    }

    public static void register() {
        ModelLayerRegistry.registerModelLayer(GLYPH_LAYER, GlyphModel::createLayer);
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new EndersentViewingLayer(avatar, context.bakeLayer(GLYPH_LAYER)));
            }
        });
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
        float intensity = state.getDataOrDefault(VIEWING_INTENSITY, 0.0F);
        if (intensity <= 0.01F || state.isInvisible) {
            return;
        }

        float pulse = 1.0F + 0.05F * Mth.sin(state.ageInTicks * 0.22F);
        float baseScale = (0.20F + 0.045F * intensity) * pulse;
        int alpha = Math.round(intensity * 92.0F);

        pose.pushPose();
        this.getParentModel().root().translateAndRotate(pose);
        this.getParentModel().translateToHead(pose);
        // Offset just clear of the outer hat/hair layer (-4.5px) at the center of the face to avoid z-fighting.
        pose.translate(0.0F, -4.0F / 16.0F, -4.58F / 16.0F);

        pose.scale(baseScale, baseScale, baseScale);
        collector.submitModel(this.glyphModel, Unit.INSTANCE, pose, GLYPH_RENDER_TYPE, light,
            OverlayTexture.NO_OVERLAY, ARGB.color(alpha, 255, 255, 255), null, state.outlineColor);
        pose.popPose();
    }

    public static final class GlyphModel extends Model<Unit> {
        GlyphModel(ModelPart root) {
            super(root, RenderTypes::entityTranslucentEmissive);
        }

        static LayerDefinition createLayer() {
            var mesh = new MeshDefinition();
            var root = mesh.getRoot();
            root.addOrReplaceChild("quad", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-8.0F, -8.0F, 0.0F, 16.0F, 16.0F, 0.0F,
                    java.util.Set.of(net.minecraft.core.Direction.NORTH)),
                PartPose.ZERO);
            return LayerDefinition.create(mesh, 16, 16);
        }
    }
}
