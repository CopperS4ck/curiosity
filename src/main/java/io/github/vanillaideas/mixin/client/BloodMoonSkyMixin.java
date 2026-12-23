package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import io.github.vanillaideas.client.BloodMoonClient;
import io.github.vanillaideas.client.FogClient;
import io.github.vanillaideas.client.BloodMoonShaderMoon;
import java.util.function.Supplier;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Mth;
import net.minecraft.world.level.MoonPhase;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
abstract class BloodMoonSkyMixin {
    @Unique private static final Vector3f vanillaIdeas$AZURE_SKY = new Vector3f(0.055F, 0.22F, 0.44F);
    @Unique private static final Supplier<String> vanillaIdeas$GLOW_NAME = () -> "Blood Moon glow";
    @Shadow @Final private RenderSystem.AutoStorageIndexBuffer quadIndices;
    @Shadow @Final private GpuBuffer moonBuffer;
    @Shadow @Final private TextureAtlas celestialsAtlas;
    @Shadow protected abstract Matrix4f applyCelestialBodyTransform(PoseStack pose, float height, float scale);
    @Shadow protected abstract void drawCelestialBody(Supplier<String> name, RenderPass pass, GpuBufferSlice transforms,
        GpuBuffer indices, GpuBuffer vertices, int baseVertex);
    @Unique private float vanillaIdeas$moonFade;
    @Unique private float vanillaIdeas$fogStrength;
    @Unique private boolean vanillaIdeas$azure;
    @Unique private boolean vanillaIdeas$shadersActive;
    @Unique private boolean vanillaIdeas$moonPass;
    @Unique private BloodMoonShaderMoon vanillaIdeas$shaderMoon;
    @Unique private GpuTextureView vanillaIdeas$shaderTexture;
    @Unique private final Vector3f vanillaIdeas$scratchSky = new Vector3f();
    @Unique private final Vector4f vanillaIdeas$scratchSunset = new Vector4f();
    @Unique private final Vector4f vanillaIdeas$scratchGlow = new Vector4f();

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void vanillaIdeas$tintSky(ClientLevel level, float tick, Camera camera, SkyRenderState state, CallbackInfo callback) {
        vanillaIdeas$moonFade = BloodMoonClient.strength(tick);
        vanillaIdeas$azure = BloodMoonClient.azure();
        vanillaIdeas$shadersActive = vanillaIdeas$moonFade > 0 && BloodMoonShaderMoon.shadersActive();
        vanillaIdeas$shaderTexture = null;
        if (vanillaIdeas$shadersActive) {
            if (vanillaIdeas$shaderMoon == null) {
                vanillaIdeas$shaderMoon = new BloodMoonShaderMoon();
            }
            // Cache the texture before the sky render pass starts.
            vanillaIdeas$shaderTexture = vanillaIdeas$shaderMoon.texture(celestialsAtlas, vanillaIdeas$moonFade, vanillaIdeas$azure);
        } else if (vanillaIdeas$moonFade <= 0F && vanillaIdeas$shaderMoon != null) {
            vanillaIdeas$shaderMoon.close();
        }

        float fog = vanillaIdeas$fogStrength = FogClient.visualStrength(tick);
        if (fog > 0F && state.skyColor != null && vanillaIdeas$moonFade <= 0F) {
            var sky = state.skyColor;
            float light = camera.attributeProbe().getValue(net.minecraft.world.attribute.EnvironmentAttributes.SKY_LIGHT_FACTOR, tick);
            float daylight = Math.clamp((light - 0.15F) / 0.75F, 0F, 1F);
            state.skyColor = vanillaIdeas$scratchSky.set(
                Mth.lerp(fog, sky.x(), Mth.lerp(daylight, 0.13F, 0x77 / 255F)),
                Mth.lerp(fog, sky.y(), Mth.lerp(daylight, 0.16F, 0x7F / 255F)),
                Mth.lerp(fog, sky.z(), Mth.lerp(daylight, 0.19F, 0x84 / 255F)));
            state.starBrightness *= 1F - 0.97F * fog;
            var sunset = state.sunriseAndSunsetColor;
            if (sunset != null && sunset.w() > 0F) {
                state.sunriseAndSunsetColor = vanillaIdeas$scratchSunset.set(
                    sunset.x(), sunset.y(), sunset.z(), sunset.w() * (1F - fog));
            }
        }
        float tint = BloodMoonClient.lighting(tick);
        if (tint > 0 && state.skyColor != null) {
            var sky = state.skyColor;
            if (vanillaIdeas$azure) {
                state.skyColor = vanillaIdeas$scratchSky.set(sky).lerp(vanillaIdeas$AZURE_SKY, tint);
                return;
            }
            float amount = tint * 0.67F;
            float brightness = Math.max(0.11F, Math.max(sky.x(), Math.max(sky.y(), sky.z())));
            state.skyColor = vanillaIdeas$scratchSky.set(
                Mth.lerp(amount, sky.x(), brightness * 0.98F),
                Mth.lerp(amount, sky.y(), brightness * 0.21F),
                Mth.lerp(amount, sky.z(), brightness * 0.32F));
        }
    }

    // Vanilla shares rainBrightness between the two discs. Weather fog should only hide the sun.
    @ModifyArg(method = "renderSunMoonAndStars", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/SkyRenderer;renderSun(Lcom/mojang/renderpearl/api/commands/RenderPass;FLcom/mojang/blaze3d/vertex/PoseStack;)V"), index = 1)
    private float vanillaIdeas$hideFogSun(float brightness) {
        return brightness * (1F - vanillaIdeas$fogStrength);
    }

    @ModifyArg(method = "renderSunMoonAndStars", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/SkyRenderer;renderMoon(Lcom/mojang/renderpearl/api/commands/RenderPass;Lnet/minecraft/world/level/MoonPhase;FLcom/mojang/blaze3d/vertex/PoseStack;)V"), index = 2)
    private float vanillaIdeas$keepEventMoonVisible(float brightness) {
        return Math.max(brightness, 0.8F * vanillaIdeas$moonFade);
    }

    @Inject(method = "renderMoon", at = @At("HEAD"))
    private void vanillaIdeas$moonGlow(RenderPass pass, MoonPhase phase, float rain, PoseStack pose, CallbackInfo callback) {
        vanillaIdeas$moonPass = true;
        float brightness = rain * vanillaIdeas$moonFade;
        if (brightness > 0 && !vanillaIdeas$shadersActive) {
            var indices = quadIndices.getBuffer(6);
            var matrix = applyCelestialBodyTransform(pose, 100, 23);
            var glow = RenderSystem.getDynamicUniforms().writeTransform(matrix, vanillaIdeas$azure
                ? vanillaIdeas$scratchGlow.set(0.5F, 0.83F, 1F, brightness * 0.08F)
                : vanillaIdeas$scratchGlow.set(1, 0.13F, 0.2F, brightness * 0.08F));
            drawCelestialBody(vanillaIdeas$GLOW_NAME, pass, glow, indices, moonBuffer, phase.index() * 4);
        }
    }

    @Inject(method = "renderMoon", at = @At("RETURN"))
    private void vanillaIdeas$restoreAtlas(RenderPass pass, MoonPhase phase, float rain, PoseStack pose, CallbackInfo callback) {
        vanillaIdeas$moonPass = false;
    }

    @WrapOperation(method = "drawCelestialBody", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/texture/TextureResources;textureView()Lcom/mojang/renderpearl/api/textures/GpuTextureView;"))
    private GpuTextureView vanillaIdeas$shaderAtlas(net.minecraft.client.renderer.texture.TextureResources resources,
                                                    Operation<GpuTextureView> original) {
        return vanillaIdeas$moonPass && vanillaIdeas$shaderTexture != null ? vanillaIdeas$shaderTexture : original.call(resources);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void vanillaIdeas$closeShaderAtlas(CallbackInfo callback) {
        if (vanillaIdeas$shaderMoon != null) {
            vanillaIdeas$shaderMoon.close();
        }
    }

    @ModifyArg(method = "renderMoon", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/DynamicGpuData;writeTransform(Lorg/joml/Matrix4f;Lorg/joml/Vector4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"), index = 1)
    private Vector4f vanillaIdeas$tintMoon(Vector4f color) {
        if (vanillaIdeas$moonFade <= 0F || vanillaIdeas$shaderTexture != null) {
            return color;
        }
        color.x = Mth.lerp(vanillaIdeas$moonFade, color.x, vanillaIdeas$azure ? 0.56F : 1F);
        color.y = Mth.lerp(vanillaIdeas$moonFade, color.y, vanillaIdeas$azure ? 0.88F : 0.23F);
        color.z = Mth.lerp(vanillaIdeas$moonFade, color.z, vanillaIdeas$azure ? 1F : 0.26F);
        return color;
    }
}
