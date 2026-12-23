package io.github.vanillaideas.mixin;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Gates optional third-party compatibility mixins behind mod-loaded checks so absent
 * mods never trigger warnings or scan failures.
 */
public final class VanillaIdeasMixinPlugin implements IMixinConfigPlugin {
    private static final String CLIENT_PREFIX = "io.github.vanillaideas.mixin.client.";

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!mixinClassName.startsWith(CLIENT_PREFIX)) {
            return true;
        }
        String simple = mixinClassName.substring(CLIENT_PREFIX.length());
        return switch (simple) {
            case "VisualityRubyMixin" -> FabricLoader.getInstance().isModLoaded("visuality");
            case "BloodMoonSodiumWaterMixin", "MimicPassageSodiumCullMixin" ->
                FabricLoader.getInstance().isModLoaded("sodium");
            case "ScarletLeashPolytoneMixin", "BloodMoonSunbathingUniformMixin" ->
                FabricLoader.getInstance().isModLoaded("polytone");
            case "BloodMoonRainPresetMixin", "BloodMoonParticleRainMixin" ->
                FabricLoader.getInstance().isModLoaded("particlerain");
            case "EyeEntityCullingMixin" -> FabricLoader.getInstance().isModLoaded("entityculling");
            case "IrisBlockMaterialMappingMixin", "IrisIdMapMixin", "IrisMoonUniformsMixin", "IrisMoonShaderPatchMixin" ->
                FabricLoader.getInstance().isModLoaded("iris");
            default -> true;
        };
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
