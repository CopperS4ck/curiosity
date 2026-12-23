package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.client.IrisMoonShaderPatcher;
import net.irisshaders.iris.gl.blending.BlendModeOverride;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.properties.ShaderProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies {@link IrisMoonShaderPatcher} once when Iris builds each {@link ProgramSource}
 * during shaderpack load. Includes and preprocessor macros are already expanded by Iris
 * at this stage.
 */
@Mixin(value = ProgramSet.class, remap = false)
abstract class IrisMoonShaderPatchMixin {
    @Unique
    private static final Logger vanillaIdeas$LOGGER = LoggerFactory.getLogger(VanillaIdeas.ID);

    @WrapOperation(
        method = "readProgramSource(Lnet/irisshaders/iris/shaderpack/include/AbsolutePackPath;Ljava/util/function/Function;Ljava/lang/String;Lnet/irisshaders/iris/shaderpack/programs/ProgramSet;Lnet/irisshaders/iris/shaderpack/properties/ShaderProperties;Lnet/irisshaders/iris/gl/blending/BlendModeOverride;Z)Lnet/irisshaders/iris/shaderpack/programs/ProgramSource;",
        at = @At(
            value = "NEW",
            target = "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/irisshaders/iris/shaderpack/programs/ProgramSet;Lnet/irisshaders/iris/shaderpack/properties/ShaderProperties;Lnet/irisshaders/iris/gl/blending/BlendModeOverride;)Lnet/irisshaders/iris/shaderpack/programs/ProgramSource;"
        )
    )
    private static ProgramSource vanillaIdeas$patchProgramSource(
            String name, String vertexSource, String geometrySource,
            String tessControlSource, String tessEvalSource, String fragmentSource,
            ProgramSet parent, ShaderProperties properties, BlendModeOverride blendMode,
            Operation<ProgramSource> original) {
        String patchedVertex = vanillaIdeas$safePatch(name, vertexSource, false);
        String patchedFragment = vanillaIdeas$safePatch(name, fragmentSource, true);
        return original.call(name, patchedVertex, geometrySource, tessControlSource, tessEvalSource,
            patchedFragment, parent, properties, blendMode);
    }

    @Unique
    private static String vanillaIdeas$safePatch(String name, String source, boolean fragment) {
        try {
            return IrisMoonShaderPatcher.patchSource(name, source, fragment);
        } catch (Throwable throwable) {
            vanillaIdeas$LOGGER.warn("Skipped Iris moon shader patch for {} ({})", name, fragment ? "fsh" : "vsh", throwable);
            return source;
        }
    }
}
