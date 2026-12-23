package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.BloodMoonClient;
import io.github.vanillaideas.client.EndersentEyeClient;
import io.github.vanillaideas.client.FogClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapRenderStateExtractor.class)
abstract class BloodMoonLightmapMixin {
    @Unique private static final Vector3f vanillaIdeas$BLOOD_TINT = new Vector3f(1.0F, 0.38F, 0.44F);
    @Unique private static final Vector3f vanillaIdeas$AZURE_TINT = new Vector3f(0.32F, 0.72F, 1.0F);
    @Unique private final Vector3f vanillaIdeas$scratchSkyLight = new Vector3f();

    @Inject(method = "extract", at = @At("TAIL"))
    private void vanillaIdeas$tintSkylight(LightmapRenderState state, float tick, CallbackInfo callback) {
        if (!state.needsUpdate) return;
        if (!EndersentEyeClient.isViewing() && !BloodMoonClient.isVisuallyActive() && !FogClient.isVisuallyActive()) return;
        var client = Minecraft.getInstance();
        if (client.level != null && EndersentEyeClient.isViewing() && EndersentEyeClient.getSmoothedBlend(tick) > 0.995F) {
            var camera = client.gameRenderer.mainCamera();
            var eyePosition = EndersentEyeClient.detectionOrigin(client.level);
            if (!camera.isPanoramicMode() && eyePosition != null && camera.position().distanceToSqr(eyePosition) < 20.25) {
                state.nightVisionEffectIntensity = 1F;
            }
        }
        boolean azure = BloodMoonClient.azure();
        if (!azure) {
            state.blockFactor *= 1F - 0.5F * BloodMoonClient.strength(tick);
        } else {
            state.blockFactor *= 1F - 0.22F * BloodMoonClient.strength(tick);
        }
        float tint = BloodMoonClient.lighting(tick);
        if (tint <= 0F) {
            state.skyFactor *= 1F - 0.30F * FogClient.visualStrength(tick);
        }
        if (tint > 0) {
            state.skyFactor = Math.min(1, state.skyFactor + (azure ? 0.38F : 0.18F) * tint);
            state.skyLightColor = vanillaIdeas$scratchSkyLight.set(state.skyLightColor)
                .lerp(azure ? vanillaIdeas$AZURE_TINT : vanillaIdeas$BLOOD_TINT, tint);
        }
    }
}
