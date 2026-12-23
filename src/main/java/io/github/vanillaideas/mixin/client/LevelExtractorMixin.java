package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.client.EyeDetection;
import io.github.vanillaideas.client.FogClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.util.ARGB;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LevelExtractor.class, priority = 900)
abstract class LevelExtractorMixin {
    @Inject(method = "isEntityVisible", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$keepDetectedEntityVisible(Entity entity, Frustum frustum, double x, double y, double z,
                                                        float partialTick, long chunkFade, CallbackInfoReturnable<Boolean> callback) {
        if (EyeDetection.hasSearchTargets() && EyeDetection.isSearchTarget(entity) && frustum.isVisible(entity.getBoundingBox())) {
            callback.setReturnValue(true);
        }
    }

    @ModifyReturnValue(method = "extractEntity", at = @At("RETURN"))
    private EntityRenderState vanillaIdeas$outlineEyeTargets(EntityRenderState state, Entity entity, float tick) {
        if (EyeDetection.hasAnyOutline() && state != null && state.outlineColor == EntityRenderState.NO_OUTLINE) {
            int color = EyeDetection.outline(entity);
            if (color != 0) state.outlineColor = 0xFF000000 | color;
        }
        return state;
    }

    @ModifyExpressionValue(method = "extract", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/util/ARGB;colorFromVector4f(Lorg/joml/Vector4fc;)I"))
    private int vanillaIdeas$overcastClouds(int original, DeltaTracker delta, Camera camera, float tick) {
        float fog = FogClient.visualStrength(tick);
        if (fog <= 0F || ARGB.alpha(original) == 0) {
            return original;
        }
        float light = camera.attributeProbe().getValue(EnvironmentAttributes.SKY_LIGHT_FACTOR, tick);
        int tint = ARGB.srgbLerp(light, 0xFF2C3540, 0xFFA0A7AB);
        return ARGB.srgbLerp(fog * 0.85F, original, ARGB.color(ARGB.alpha(original), tint));
    }
}
