package io.github.vanillaideas.client;

import io.github.vanillaideas.config.IdeasConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.joml.Vector4f;

/**
 * Zero-allocation frame snapshot of Blood/Azure Moon state fed into Iris shaders via three
 * packed {@code vec4} uniforms inside {@code iris_FrameUniforms}:
 * <ul>
 *   <li>{@code curiosityMoonParams}: {@code x = lightingMix}, {@code y = waterMix},
 *       {@code z = fade}, {@code w = +1 azure / -1 blood / 0 inactive}</li>
 *   <li>{@code curiosityMoonLight}: {@code rgb = target sRGB moon light color},
 *       {@code w = moon exposure multiplier}</li>
 *   <li>{@code curiosityMoonWater}: {@code rgb = target Rec.709 water absorption},
 *       {@code w = water scattering multiplier}</li>
 * </ul>
 */
public final class IrisBloodMoonState {
    private static final Vector4f PARAMS = new Vector4f();
    private static final Vector4f LIGHT = new Vector4f(1F, 1F, 1F, 1F);
    private static final Vector4f WATER = new Vector4f(0.39F, 0.25F, 0.14F, 1F);
    private static final Vector4f FOG = new Vector4f(0F, 1F, 84F, 0F);
    private static long lastMoonRefreshNanos;
    private static long lastFogRefreshNanos;
    private static long lastShaderCheckNanos;
    private static boolean cachedShadersActive;

    private IrisBloodMoonState() {}

    public static boolean isShaderPackActive() {
        long now = System.nanoTime();
        if (now - lastShaderCheckNanos >= 2_000_000L) {
            lastShaderCheckNanos = now;
            cachedShadersActive = BloodMoonShaderMoon.shadersActive();
        }
        return cachedShadersActive;
    }

    public static Vector4f fog() {
        refreshFog();
        return FOG;
    }

    private static void refreshFog() {
        long now = System.nanoTime();
        if (now - lastFogRefreshNanos < 2_000_000L) {
            return;
        }
        lastFogRefreshNanos = now;
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.level.dimension() != Level.OVERWORLD) {
            FOG.set(0F, 1F, 84F, 0F);
            return;
        }
        float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float strength = Math.clamp(FogClient.visualStrength(partialTick), 0F, 1F);
        if (strength <= 0.0001F) {
            FOG.set(0F, 1F, 84F, 0F);
            return;
        }
        float d = Math.clamp(FogClient.densityValue(partialTick), 0.35F, 3.0F);
        float horizon = client.options.getEffectiveRenderDistance() * 16F;
        float end = FogClient.fogEnd(horizon, partialTick);
        FOG.set(strength, d, end, 0F);
    }

    public static Vector4f params() {
        refresh();
        return PARAMS;
    }

    public static Vector4f light() {
        refresh();
        return LIGHT;
    }

    public static Vector4f water() {
        refresh();
        return WATER;
    }

    private static void refresh() {
        long now = System.nanoTime();
        if (now - lastMoonRefreshNanos < 2_000_000L) {
            return;
        }
        lastMoonRefreshNanos = now;
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.level.dimension() != Level.OVERWORLD || !IdeasConfig.client().moonVisuals) {
            PARAMS.set(0F, 0F, 0F, 0F);
            LIGHT.set(1F, 1F, 1F, 1F);
            WATER.set(0.39F, 0.25F, 0.14F, 1F);
            return;
        }
        float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float fade = Math.clamp(BloodMoonClient.strength(partialTick), 0F, 1F);
        if (fade <= 0.0001F) {
            PARAMS.set(0F, 0F, 0F, 0F);
            LIGHT.set(1F, 1F, 1F, 1F);
            WATER.set(0.39F, 0.25F, 0.14F, 1F);
            return;
        }
        float lighting = Math.clamp(BloodMoonClient.lighting(partialTick), 0F, 1F);
        float water = Math.clamp(BloodMoonClient.waterFog(partialTick), 0F, 1F);
        boolean azure = BloodMoonClient.azure();
        PARAMS.set(lighting * 0.92F, water * 0.92F, fade, azure ? 1F : -1F);
        if (azure) {
            LIGHT.set(0.18F, 0.76F, 1.00F, Mth.lerp(lighting, 1.0F, 2.25F));
            WATER.set(0.64F, 0.06F, 0.015F, Mth.lerp(water, 1.0F, 2.60F));
        } else {
            LIGHT.set(1.00F, 0.11F, 0.14F, Mth.lerp(lighting, 1.0F, 1.65F));
            WATER.set(0.03F, 0.80F, 0.74F, Mth.lerp(water, 1.0F, 2.20F));
        }
    }

    public static boolean isActive() {
        refresh();
        return PARAMS.x > 0.0001F;
    }

    public static void tintSkyColor(Vector3d sky) {
        if (sky == null) {
            return;
        }
        refresh();
        float k = PARAMS.x;
        if (k <= 0.0001F) {
            return;
        }
        if (PARAMS.w > 0F) {
            sky.x = Mth.lerp(k, sky.x, 0.075);
            sky.y = Mth.lerp(k, sky.y, 0.16);
            sky.z = Mth.lerp(k, sky.z, 0.28);
        } else {
            float amount = k * 0.67F;
            double brightness = Math.max(0.11, Math.max(sky.x, Math.max(sky.y, sky.z)));
            sky.x = Mth.lerp(amount, sky.x, brightness * 0.98);
            sky.y = Mth.lerp(amount, sky.y, brightness * 0.21);
            sky.z = Mth.lerp(amount, sky.z, brightness * 0.32);
        }
    }
}
