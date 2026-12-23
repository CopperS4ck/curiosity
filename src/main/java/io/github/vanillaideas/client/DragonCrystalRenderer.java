package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.crystal.DragonCrystals;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EndCrystalRenderer;
import net.minecraft.client.renderer.entity.state.EndCrystalRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders crisp 1:1 vanilla-style 2D ring/halo extensions for reworked dragon End Crystals
 * using exact vanilla tiles extracted from end_crystal.png, plus expanding white shockwaves.
 */
@Environment(EnvType.CLIENT)
public final class DragonCrystalRenderer {
    public static final RenderStateDataKey<DragonCrystals.CrystalData> CRYSTAL_DATA =
        RenderStateDataKey.create(() -> "Curiosity dragon crystal data");
    private static final Identifier RING_TEXTURE = VanillaIdeas.id("textures/entity/crystal_ring.png");
    private static final RenderType RING_RENDER_TYPE = RenderTypes.entityCutout(RING_TEXTURE);

    private static final int WAVE_DURATION_TICKS = 7;
    private static final int MAX_ACTIVE_WAVES = 6;
    private static final List<ActiveWave> WAVES = new ArrayList<>(MAX_ACTIVE_WAVES);

    private static ClientLevel waveLevel;

    private DragonCrystalRenderer() {}

    public static void register() {
        CrystalShieldRenderer.register();
        ClientPlayNetworking.registerGlobalReceiver(DragonCrystals.CrystalWavePayload.TYPE, (payload, context) ->
            context.client().execute(() -> {
                ClientLevel level = context.client().level;
                if (level == null) return;
                if (level != waveLevel) {
                    WAVES.clear();
                    waveLevel = level;
                }
                if (WAVES.size() >= MAX_ACTIVE_WAVES) {
                    WAVES.removeFirst();
                }
                WAVES.add(new ActiveWave(payload.x(), payload.y(), payload.z(), payload.radius(), 0));
            })
        );
        ClientTickEvents.END_CLIENT_TICK.register(DragonCrystalRenderer::tickWaves);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            WAVES.clear();
            waveLevel = null;
        });
    }

    /** Adjusts the base vanilla crystal transform for enlarged (CHARGED) or encased (ENCASED) variants. */
    public static void applyBaseTransform(EndCrystalRenderState state, PoseStack poseStack) {
        DragonCrystals.CrystalData data = state.getDataOrDefault(CRYSTAL_DATA, DragonCrystals.CrystalData.DEFAULT);
        int variant = data.variant();
        if (variant == DragonCrystals.VARIANT_CHARGED) {
            // Pure enlarged vanilla crystal (1:1 with video 00:10 & 00:27, no extra boxy shell)
            poseStack.translate(0.0F, 0.72F, 0.0F);
            poseStack.scale(1.55F, 1.55F, 1.55F);
            poseStack.translate(0.0F, -0.72F, 0.0F);
        } else if (variant == DragonCrystals.VARIANT_ENCASED && data.charges() > 0) {
            // Fit neatly inside the 1x1x1 Crystal Cage block
            poseStack.translate(0.0F, 0.36F, 0.0F);
            poseStack.scale(0.60F, 0.60F, 0.60F);
            poseStack.translate(0.0F, -0.42F, 0.0F);
        }
    }

    /** Submits crisp flat 2D ring geometry for RINGED and SHOCKWAVE variants. */
    public static void submitExtras(EndCrystalRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
        DragonCrystals.CrystalData data = state.getDataOrDefault(CRYSTAL_DATA, DragonCrystals.CrystalData.DEFAULT);
        int variant = data.variant();
        if (variant != DragonCrystals.VARIANT_RINGED && variant != DragonCrystals.VARIANT_SHOCKWAVE) {
            return;
        }

        float age = state.ageInTicks;
        float bobY = EndCrystalRenderer.getY(age) + 2.4F;
        RenderType renderType = RING_RENDER_TYPE;

        if (variant == DragonCrystals.VARIANT_RINGED) {
            submitRings(data.charges(), age, bobY, state.lightCoords, poseStack, collector, renderType);
        } else {
            submitShockwaveHalo(data.pulseTick(), age, bobY, state.lightCoords, poseStack, collector, renderType);
        }
    }

    private static void submitRings(
        int ringsLeft, float age, float bobY, int light,
        PoseStack poseStack, SubmitNodeCollector collector, RenderType renderType
    ) {
        int count = Math.clamp(ringsLeft, 0, DragonCrystals.RING_MAX_HITS);
        if (count == 0) return;
        for (int i = 0; i < count; i++) {
            float half = 0.96F + i * 0.16F;
            float speed = (i == 0 ? 3.2F : i == 1 ? -4.0F : 4.8F);
            poseStack.pushPose();
            poseStack.translate(0.0F, bobY, 0.0F);
            poseStack.rotateDegrees(Axis.YP, age * speed + i * 55.0F);
            poseStack.rotateDegrees(Axis.XP, 72.0F + i * 26.0F + Mth.sin(age * 0.08F + i * 2.0F) * 10.0F);
            poseStack.rotateDegrees(Axis.ZP, i * 40.0F);
            emitFlatQuad(poseStack, collector, renderType, half, light);
            poseStack.popPose();
        }
    }

    private static void submitShockwaveHalo(
        int pulseTick, float age, float bobY, int light,
        PoseStack poseStack, SubmitNodeCollector collector, RenderType renderType
    ) {
        float chargeProgress = pulseTick > 0 ? Math.clamp(pulseTick / 14.0F, 0.0F, 1.0F) : 0.0F;
        float scale = 1.0F + Mth.sin(age * 0.15F) * 0.04F - chargeProgress * 0.22F;
        float spinSpeed = 2.4F + chargeProgress * 8.5F;

        // Large near-horizontal outer ring (matches video 00:08)
        poseStack.pushPose();
        poseStack.translate(0.0F, bobY - 0.15F, 0.0F);
        poseStack.rotateDegrees(Axis.YP, age * spinSpeed);
        poseStack.rotateDegrees(Axis.XP, 82.0F + Mth.sin(age * 0.08F) * 6.0F);
        poseStack.scale(scale, scale, scale);
        emitFlatQuad(poseStack, collector, renderType, 1.85F, light);
        poseStack.popPose();

        // Second tilted crossing outer ring (matches video 00:08)
        poseStack.pushPose();
        poseStack.translate(0.0F, bobY + 0.12F, 0.0F);
        poseStack.rotateDegrees(Axis.YP, -age * (spinSpeed * 0.85F) + 45.0F);
        poseStack.rotateDegrees(Axis.XP, 34.0F + Mth.cos(age * 0.07F) * 8.0F);
        poseStack.scale(scale, scale, scale);
        emitFlatQuad(poseStack, collector, renderType, 1.85F, light);
        poseStack.popPose();
    }

    private static void emitFlatQuad(
        PoseStack poseStack, SubmitNodeCollector collector, RenderType renderType, float half, int light
    ) {
        collector.submitCustomGeometry(poseStack, renderType, (pose, out) -> {
            out.addVertex(pose, -half, -half, 0.0F).setColor(-1).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 0.0F, 1.0F);
            out.addVertex(pose, half, -half, 0.0F).setColor(-1).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 0.0F, 1.0F);
            out.addVertex(pose, half, half, 0.0F).setColor(-1).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 0.0F, 1.0F);
            out.addVertex(pose, -half, half, 0.0F).setColor(-1).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 0.0F, 1.0F);
        });
    }

    private static void tickWaves(Minecraft client) {
        if (client.level != waveLevel) {
            WAVES.clear();
            waveLevel = client.level;
        }
        if (WAVES.isEmpty() || client.level == null || client.isPaused()) {
            return;
        }
        ParticleStatus status = client.options.particles().get();
        ClientLevel level = client.level;

        for (int i = WAVES.size() - 1; i >= 0; i--) {
            ActiveWave wave = WAVES.get(i);
            if (status != ParticleStatus.MINIMAL) {
                float progress = (wave.age + 1.0F) / WAVE_DURATION_TICKS;
                float r = Mth.lerp(progress, 0.9F, wave.maxRadius);
                int count = status == ParticleStatus.DECREASED ? 18 : 32;
                for (int k = 0; k < count; k++) {
                    double a = (k * (Math.PI * 2.0)) / count;
                    double cos = Math.cos(a);
                    double sin = Math.sin(a);
                    double px = wave.x + cos * r;
                    double pz = wave.z + sin * r;
                    level.addParticle(ParticleTypes.END_ROD, px, wave.y, pz, cos * 0.14, 0.02, sin * 0.14);
                    if ((k & 1) == 0) {
                        level.addParticle(ParticleTypes.CLOUD, px, wave.y - 0.15, pz, cos * 0.18, 0.03, sin * 0.18);
                    }
                }
            }
            wave.age++;
            if (wave.age >= WAVE_DURATION_TICKS) {
                WAVES.remove(i);
            }
        }
    }

    private static final class ActiveWave {
        final double x;
        final double y;
        final double z;
        final float maxRadius;
        int age;

        ActiveWave(double x, double y, double z, float maxRadius, int age) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.maxRadius = maxRadius;
            this.age = age;
        }
    }
}
