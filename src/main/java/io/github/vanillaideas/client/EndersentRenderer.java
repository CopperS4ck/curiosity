package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.endersent.EndersentContent;
import io.github.vanillaideas.endersent.EndersentEntity;
import io.github.vanillaideas.endersent.EndersentIllusionEntity;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

@Environment(EnvType.CLIENT)
public final class EndersentRenderer extends MobRenderer<EndersentEntity, EndersentRenderState, EndersentModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(VanillaIdeas.id("endersent"), "main");
    private static final Identifier SKIN_TEX = VanillaIdeas.id("textures/entity/endersent/endersent.png");
    private static final Identifier PHASE_TWO_SKIN = VanillaIdeas.id("textures/entity/endersent/endersent_phase_2.png");
    private static final RenderType PHASE_TWO_TRANSITION = RenderTypes.entityTranslucent(PHASE_TWO_SKIN);

    private static final RenderType AWAKENED_GLOW = RenderTypes.entityTranslucentEmissive(
        VanillaIdeas.id("textures/entity/endersent/endersent_awakened_emissive.png"));
    private static final RenderType EYES_GREEN = RenderTypes.eyes(VanillaIdeas.id("textures/entity/endersent/endersent_eyes_green.png"));
    private static final RenderType EYES_PURPLE = RenderTypes.eyes(VanillaIdeas.id("textures/entity/endersent/endersent_eyes_purple.png"));

    private static final float MODEL_SCALE = 0.78F; // 90px * 0.78 / 16 = ~4.39 blocks tall
    private static final EndersentAnimTracker POSE_TRACKER = new EndersentAnimTracker();

    public EndersentRenderer(EntityRendererProvider.Context context) {
        super(context, new EndersentModel(context.bakeLayer(LAYER)), 0.75F);
        this.addLayer(new EndersentEyesLayer(this));
    }

    public static void register() {
        ModelLayerRegistry.registerModelLayer(LAYER, EndersentModel::createBodyLayer);
        VanillaIdeasClient.registerEntityRenderer(EndersentContent.ENDERSENT, EndersentRenderer::new);
        VanillaIdeasClient.registerEntityRenderer(EndersentContent.ENDERSENT_ILLUSION, IllusionRenderer::new);
        ClientTickEvents.END_CLIENT_TICK.register(client -> POSE_TRACKER.tickCleanup());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> POSE_TRACKER.clear());
    }

    @Override
    public EndersentRenderState createRenderState() {
        return new EndersentRenderState();
    }

    @Override
    public Identifier getTextureLocation(EndersentRenderState state) {
        return state.phase >= 2 && phaseTwoFade(state) >= 1F ? PHASE_TWO_SKIN : SKIN_TEX;
    }

    @Override
    protected void scale(EndersentRenderState state, PoseStack poseStack) {
        poseStack.scale(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE);
    }

    @Override
    protected boolean affectedByCulling(EndersentEntity entity) {
        return false;
    }

    @Override
    public void extractRenderState(EndersentEntity entity, EndersentRenderState state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        byte action = entity.currentAction();
        int seq = entity.actionSequence();
        state.action = action;
        state.actionAge = entity.clientActionAge(partialTicks);
        state.eyePurple = entity.phase() >= 3 || entity.isEyePurple();
        state.inCombat = entity.isInCombat();
        state.phase = entity.phase();
        state.isIllusion = false;
        float tintFade = phaseTwoFade(state);
        state.awakeningTint = switch (state.phase) {
            case 2 -> tintFade < 1F ? tintFade : 0F;

            default -> 0F;
        };
        float pulse = 0.64F + 0.055F * Mth.sin(state.ageInTicks * 0.105F);
        float surge = action == EndersentEntity.ACTION_RAGE_ROAR ? state.actionAge : 40.0F;
        state.awakeningGlow = state.phase >= 3 ? pulse + transitionPulse(surge, 0.0F) : 0.0F;
        POSE_TRACKER.populateState(
            state, entity.getId(), entity.tickCount, partialTicks,
            action, seq, state.walkAnimationSpeed, state.eyePurple
        );
    }

    private static float phaseTwoFade(EndersentRenderState state) {
        if (state.action != EndersentEntity.ACTION_PHASE_ROAR) return 1F;
        float fade = Math.clamp((state.actionAge - 2F) / 24F, 0F, 1F);
        return fade * fade * (3F - 2F * fade);
    }

    private static float transitionPulse(float age, float offset) {
        return 0.25F * Math.max(0.0F, 1.0F - Math.abs(age - offset - 6.0F) / 6.0F);
    }

    private static final class EndersentEyesLayer extends RenderLayer<EndersentRenderState, EndersentModel> {
        EndersentEyesLayer(RenderLayerParent<EndersentRenderState, EndersentModel> parent) {
            super(parent);
        }

        @Override
        public void submit(
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            int lightCoords,
            EndersentRenderState state,
            float yRot,
            float xRot
        ) {
            if (state.isInvisible) {
                return;
            }
            if (state.awakeningTint > 0.02F) {
                submitSkinOverlay(poseStack, submitNodeCollector, lightCoords, state,
                    PHASE_TWO_TRANSITION, state.awakeningTint, 0);
            }
            if (state.awakeningGlow > 0.02F) {
                submitSkinOverlay(poseStack, submitNodeCollector, lightCoords, state, AWAKENED_GLOW, state.awakeningGlow, 1);
            }
            if (state.greenEyeIntensity > 0.02F) {
                int c = scaleWhiteTint(state.greenEyeIntensity);
                submitNodeCollector.order(1).submitModel(
                    this.getParentModel(), state, poseStack, EYES_GREEN,
                    lightCoords, OverlayTexture.NO_OVERLAY, c, null, state.outlineColor
                );
            }
            if (state.purpleEyeIntensity > 0.02F) {
                int c = scaleWhiteTint(state.purpleEyeIntensity);
                submitNodeCollector.order(2).submitModel(
                    this.getParentModel(), state, poseStack, EYES_PURPLE,
                    lightCoords, OverlayTexture.NO_OVERLAY, c, null, state.outlineColor
                );
            }
        }

        private void submitSkinOverlay(PoseStack pose, SubmitNodeCollector collector, int light, EndersentRenderState state,
                                       RenderType layer, float intensity, int order) {
            int color = ARGB.color(Math.round(intensity * 255.0F), 255, 255, 255);
            collector.order(order).submitModel(this.getParentModel(), state, pose, layer, light,
                OverlayTexture.NO_OVERLAY, color, null, state.outlineColor);
        }

        private static int scaleWhiteTint(float intensity) {
            int ch = Math.clamp(Math.round(intensity * 255.0F), 0, 255);
            return ARGB.color(255, ch, ch, ch);
        }
    }

    private static final class IllusionRenderer extends MobRenderer<EndersentIllusionEntity, EndersentRenderState, EndersentModel> {
        IllusionRenderer(EntityRendererProvider.Context context) {
            super(context, new EndersentModel(context.bakeLayer(LAYER)), 0.75F);
            this.addLayer(new EndersentEyesLayer(this));
        }

        @Override
        public EndersentRenderState createRenderState() {
            return new EndersentRenderState();
        }

        @Override
        public Identifier getTextureLocation(EndersentRenderState state) {
            return SKIN_TEX;
        }

        @Override
        protected void scale(EndersentRenderState state, PoseStack poseStack) {
            poseStack.scale(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE);
        }

        @Override
        public void extractRenderState(EndersentIllusionEntity entity, EndersentRenderState state, float partialTicks) {
            super.extractRenderState(entity, state, partialTicks);
            byte action = entity.currentAction();
            int seq = entity.actionSequence();
            state.action = action;
            state.actionAge = action == EndersentEntity.ACTION_IDLE ? state.ageInTicks : entity.clientActionAge(partialTicks);
            state.eyePurple = true; // Clones always display a Purple Chest Eye
            state.inCombat = true;
            state.phase = 2;
            state.isIllusion = true;
            state.awakeningTint = 0.0F;
            state.awakeningGlow = 0.0F;
            POSE_TRACKER.populateState(
                state, entity.getId(), entity.tickCount, partialTicks,
                action, seq, state.walkAnimationSpeed, true
            );
        }
    }
}
