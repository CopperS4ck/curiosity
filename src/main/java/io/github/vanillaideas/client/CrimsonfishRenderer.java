package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.fish.Crimsonfish;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

public final class CrimsonfishRenderer extends MobRenderer<Crimsonfish, LivingEntityRenderState, CrimsonfishRenderer.Model> {
    private static final Identifier TEXTURE = VanillaIdeas.id("textures/entity/crimsonfish.png");

    public CrimsonfishRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(CrimsonfishMesh.layer().bakeRoot()), 0.23F);
    }

    @Override public LivingEntityRenderState createRenderState() { return new LivingEntityRenderState(); }
    @Override public Identifier getTextureLocation(LivingEntityRenderState state) { return TEXTURE; }

    @Override
    protected void setupRotations(LivingEntityRenderState state, PoseStack pose, float bodyRot, float scale) {
        super.setupRotations(state, pose, bodyRot, scale);
        pose.rotateDegrees(Axis.YP, 4.3F * Mth.sin(0.6F * state.ageInTicks));
        if (!state.isInWater) {
            pose.translate(0.1F, 0.1F, -0.1F);
            pose.rotateDegrees(Axis.ZP, 90.0F);
        }
    }

    public static final class Model extends EntityModel<LivingEntityRenderState> {
        private final ModelPart tail;

        Model(ModelPart root) {
            super(root);
            tail = root.getChild("tail");
        }

        @Override
        public void setupAnim(LivingEntityRenderState state) {
            super.setupAnim(state);
            float phase = 0.6F * state.ageInTicks;
            float panic = state.hasRedOverlay ? 1.35F : 1.0F;
            tail.yRot = panic * (state.isInWater ? 0.43F : 0.7F) * Mth.sin(phase);
        }
    }
}
