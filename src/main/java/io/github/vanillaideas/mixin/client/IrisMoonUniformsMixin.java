package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.client.IrisBloodMoonState;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.shaderpack.IdMap;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Publishes precomputed Blood/Azure Moon uniforms ({@code curiosityMoonParams},
 * {@code curiosityMoonLight}, {@code curiosityMoonWater}) into Iris's shared
 * {@code iris_FrameUniforms} UBO once per frame and tints {@code skyColor}.
 */
@Mixin(value = CommonUniforms.class, remap = false)
abstract class IrisMoonUniformsMixin {
    @Inject(method = "addNonDynamicUniforms", at = @At("TAIL"))
    private static void vanillaIdeas$addMoonUniform(UniformHolder uniforms, IdMap idMap,
                                                    PackDirectives directives,
                                                    FrameUpdateNotifier notifier,
                                                    CallbackInfo ci) {
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "curiosityMoonParams", IrisBloodMoonState::params);
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "curiosityMoonLight", IrisBloodMoonState::light);
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "curiosityMoonWater", IrisBloodMoonState::water);
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "curiosityFogParams", IrisBloodMoonState::fog);
    }

    @ModifyReturnValue(method = "getSkyColor", at = @At("RETURN"))
    private static Vector3d vanillaIdeas$tintIrisSkyColor(Vector3d original) {
        if (original != null && IrisBloodMoonState.isActive()) {
            IrisBloodMoonState.tintSkyColor(original);
        }
        return original;
    }
}
