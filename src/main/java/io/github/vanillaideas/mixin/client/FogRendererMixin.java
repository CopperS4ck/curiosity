package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.BloodMoonClient;
import io.github.vanillaideas.client.FogClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Consolidated FogRenderer setupFog hook applying weather fog first, then Blood/Azure Moon tinting. */
@Mixin(value = FogRenderer.class, priority = 790)
abstract class FogRendererMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private void vanillaIdeas$setupFog(Camera camera, int viewDistance, DeltaTracker ticks, float darken,
                                       ClientLevel level, boolean isPanoramic, CallbackInfoReturnable<FogData> callback) {
        if (level.dimension() != Level.OVERWORLD) {
            return;
        }
        if (!FogClient.isVisuallyActive() && !BloodMoonClient.isVisuallyActive()) {
            return;
        }
        if (camera.entity() instanceof LivingEntity living
            && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) {
            return;
        }
        float partialTick = ticks.getGameTimeDeltaPartialTick(false);
        FogType medium = camera.getFogType();
        FogData fog = callback.getReturnValue();
        vanillaIdeas$applyWeatherFog(camera, viewDistance, partialTick, darken, medium, fog);
        vanillaIdeas$applyMoonFog(camera, level, partialTick, darken, medium, fog);
    }

    @Unique
    private static void vanillaIdeas$applyWeatherFog(Camera camera, int viewDistance, float partialTick,
                                                       float darken, FogType medium, FogData fog) {
        float amount = FogClient.visualStrength(partialTick);
        if (amount <= 0F || medium != FogType.NONE) {
            return;
        }
        var color = fog.color;
        float end = FogClient.fogEnd(Math.min(viewDistance * 16F, fog.renderDistanceEnd), partialTick);
        float start = FogClient.fogStart(end);
        // Keep fog consistent regardless of trees/overhangs while blending sky and clouds smoothly into the haze.
        fog.environmentalStart = Mth.lerp(amount, fog.environmentalStart, start);
        fog.environmentalEnd = Mth.lerp(amount, fog.environmentalEnd, end);
        fog.skyEnd = Mth.lerp(amount, fog.skyEnd, end * 1.15F);
        fog.cloudEnd = Mth.lerp(amount, fog.cloudEnd, end * 1.45F);

        float day = Math.clamp((camera.attributeProbe().getValue(EnvironmentAttributes.SKY_LIGHT_FACTOR, partialTick) - 0.12F) / 0.72F, 0F, 1F);
        float twilight = Math.clamp(1F - Math.abs(day - 0.35F) / 0.35F, 0F, 1F);
        float r = Mth.lerp(day, 0x2C / 255F, 0x9A / 255F);
        float g = Mth.lerp(day, 0x35 / 255F, 0xA3 / 255F);
        float b = Mth.lerp(day, 0x40 / 255F, 0xA8 / 255F);
        // Subtle warm-lavender mist tint during sunrise and sunset.
        r = Mth.lerp(twilight * 0.45F, r, 0x7A / 255F);
        g = Mth.lerp(twilight * 0.45F, g, 0x72 / 255F);
        b = Mth.lerp(twilight * 0.45F, b, 0x80 / 255F);

        float exposure = 1F - 0.50F * Math.clamp(darken, 0F, 1F);
        color.set(Mth.lerp(amount, color.x, exposure * r),
            Mth.lerp(amount, color.y, exposure * g),
            Mth.lerp(amount, color.z, exposure * b), color.w);
    }

    @Unique
    private static void vanillaIdeas$applyMoonFog(Camera camera, ClientLevel level, float partialTick,
                                                    float darken, FogType medium, FogData fog) {
        float tint = medium == FogType.WATER ? BloodMoonClient.waterFog(partialTick)
            : medium == FogType.NONE ? BloodMoonClient.lighting(partialTick) : 0F;
        if (tint <= 0F) {
            return;
        }
        float exposure = medium == FogType.WATER ? 1.0F
            : 0.12F + 0.88F * level.getBrightness(LightLayer.SKY, camera.blockPosition()) / 15F;
        boolean azure = BloodMoonClient.azure();
        tint *= (azure ? 1F : exposure) * (1 - Math.clamp(darken, 0, 1));
        var color = fog.color;
        float brightness = Math.max(color.x, Math.max(color.y, color.z));
        float amount = tint * (azure ? 0.68F : medium == FogType.WATER ? 1.0F : 0.67F);
        // Lerp towards a color at the same light level so caves and weather keep their depth.
        float red = azure ? 0.26F : 0.98F;
        float green = azure ? 0.74F : medium == FogType.WATER ? 0.15F : 0.20F;
        float blue = azure ? 1F : medium == FogType.WATER ? 0.24F : 0.29F;
        color.set(Mth.lerp(amount, color.x, brightness * red), Mth.lerp(amount, color.y, brightness * green),
            Mth.lerp(amount, color.z, brightness * blue), color.w);
    }
}
