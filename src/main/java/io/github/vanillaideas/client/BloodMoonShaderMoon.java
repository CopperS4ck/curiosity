package io.github.vanillaideas.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import io.github.vanillaideas.mixin.client.BloodMoonSpriteAccessor;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.MoonPhase;

/** Shader packs using the celestial atlas can read the tint directly from its texels. */
public final class BloodMoonShaderMoon implements AutoCloseable {
    private static final int STEPS = 4;
    private static final int MAX_CACHED_PIXELS = 1_048_576;
    private static final MethodHandle SHADERS_ACTIVE = findShaderStatus();
    private final TextureResources[] textures = new TextureResources[STEPS * 2];
    private GpuTextureView sourceAtlasView;

    public static boolean shadersActive() {
        if (SHADERS_ACTIVE == null) {
            return false;
        }
        try {
            return (boolean) SHADERS_ACTIVE.invokeExact();
        } catch (Throwable exception) {
            return false;
        }
    }

    public GpuTextureView texture(TextureAtlas atlas, float fade, boolean azure) {
        GpuTextureView currentAtlasView = atlas.getTexture().textureView();
        if (currentAtlasView != sourceAtlasView) {
            close();
            sourceAtlasView = currentAtlasView;
        }
        int step = Float.isFinite(fade) ? Math.round(Math.clamp(fade, 0, 1) * STEPS) : 0;
        if (step == 0) {
            return null;
        }
        int width = atlas.getTexture().texture().getWidth(0);
        int height = atlas.getTexture().texture().getHeight(0);
        if ((long) width * height * textures.length > MAX_CACHED_PIXELS * 2L) {
            return null;
        }

        int index = step - 1 + (azure ? STEPS : 0);
        var texture = textures[index];
        if (texture == null) {
            float strength = step / (float) STEPS;
            float redScale = Mth.lerp(strength, 1, azure ? 0.56F : 1F);
            float greenScale = Mth.lerp(strength, 1, azure ? 0.88F : 0.23F);
            float blueScale = Mth.lerp(strength, 1, azure ? 1F : 0.26F);
            try (var pixels = new NativeImage(width, height, true)) {
                for (var phase : MoonPhase.values()) {
                    var sprite = atlas.getSprite(Identifier.withDefaultNamespace("moon/" + phase.getSerializedName()));
                    var contents = sprite.contents();
                    var original = ((BloodMoonSpriteAccessor) (Object) contents).vanillaIdeas$originalImage();
                    for (int y = 0; y < contents.height(); y++) {
                        for (int x = 0; x < contents.width(); x++) {
                            int color = original.getPixel(x, y);
                            pixels.setPixel(sprite.getX() + x, sprite.getY() + y, ARGB.color(ARGB.alpha(color), Math.round(ARGB.red(color) * redScale),
                                Math.round(ARGB.green(color) * greenScale),
                                Math.round(ARGB.blue(color) * blueScale)));
                        }
                    }
                }
                texture = TextureResources.from2dImage(() -> "Blood Moon celestial atlas", pixels);
                textures[index] = texture;
            }
        }
        return texture.textureView();
    }

    private static MethodHandle findShaderStatus() {
        if (!FabricLoader.getInstance().isModLoaded("iris")) {
            return null;
        }
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var lookup = MethodHandles.publicLookup();
            Object instance = lookup.findStatic(api, "getInstance", MethodType.methodType(api)).invoke();
            return lookup.findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (Throwable exception) {
            return null;
        }
    }

    @Override
    public void close() {
        sourceAtlasView = null;
        for (int i = 0; i < textures.length; i++) {
            var texture = textures[i];
            if (texture != null) {
                texture.close();
                textures[i] = null;
            }
        }
    }
}
