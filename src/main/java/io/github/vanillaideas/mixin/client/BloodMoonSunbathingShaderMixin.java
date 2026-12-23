package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ShaderManager.class)
abstract class BloodMoonSunbathingShaderMixin {
    @WrapOperation(method = "loadShader", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/packs/resources/Resource;readAllAsString()Ljava/lang/String;"))
    private static String vanillaIdeas$moonRayColor(Resource resource, Operation<String> original,
            @Local(argsOnly = true) Identifier location) {
        String source = original.call(resource);
        if (!location.equals(Identifier.fromNamespaceAndPath("sunbathing", "shaders/post/godrays.fsh"))
            || !FabricLoader.getInstance().isModLoaded("polytone")) {
            return source;
        }
        String declaration = "const vec3 MOON_GLOW =";
        String call = "fade, MOON_GLOW, aspect) * moonW * uMoonRayIntensity";
        if (source.contains(declaration) && source.contains(call)) {
            return source.replace(call, "fade, (uMoonRayIntensity <= -1024.0 ? vec3(0.52, 0.81, 1.0)"
                + " : (uMoonRayIntensity < 0.0 ? vec3(1.0, 0.035, 0.085) : MOON_GLOW)), aspect)"
                + " * moonW * (uMoonRayIntensity <= -1024.0 ? -uMoonRayIntensity - 1024.0 : abs(uMoonRayIntensity))");
        }
        return source;
    }
}

