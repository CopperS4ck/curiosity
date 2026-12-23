package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.BloodMoonClient;
import io.github.vanillaideas.client.FogClient;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "net.mehvahdjukaar.polytone.content.shaders.ExpressionUniformBuffers", remap = false)
abstract class BloodMoonSunbathingUniformMixin {
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, require = 0)
    private static Map<String, Object> vanillaIdeas$moonPhase(Map<String, Object> uniforms) {
        if (!uniforms.containsKey("MoonRayIntensity") || !uniforms.containsKey("SunRayIntensity") || !uniforms.containsKey("RayDecay")) {
            return uniforms;
        }
        try {
            Class<?> expression = Class.forName("net.mehvahdjukaar.polytone.common.expressions.impl.ISimpleExp");
            var result = new LinkedHashMap<>(uniforms);
            Object sun = uniforms.get("SunRayIntensity");
            result.put("SunRayIntensity", vanillaIdeas$fogRay(expression, sun));
            Object original = uniforms.get("MoonRayIntensity");
            result.put("MoonRayIntensity", Proxy.newProxyInstance(expression.getClassLoader(), new Class<?>[]{expression},
                (proxy, method, args) -> switch (method.getName()) {
                    case "evaluate" -> {
                        double intensity = ((Number) method.invoke(original, args)).doubleValue();
                        yield BloodMoonClient.strength(1) > 0
                            ? (BloodMoonClient.azure() ? -1024.0 - intensity : -intensity) : intensity * (1F - FogClient.visualStrength(1));
                    }
                    case "toString" -> "Curiosity Scarlet Moon";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                }));
            return result;
        } catch (ClassNotFoundException ignored) {
            return uniforms;
        }
    }

    @Unique
    private static Object vanillaIdeas$fogRay(Class<?> expression, Object original) {
        return Proxy.newProxyInstance(expression.getClassLoader(), new Class<?>[]{expression},
            (proxy, method, args) -> switch (method.getName()) {
                case "evaluate" -> ((Number) method.invoke(original, args)).doubleValue() * (1F - FogClient.visualStrength(1));
                case "toString" -> "Curiosity fog ray";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new UnsupportedOperationException(method.getName());
            });
    }
}
