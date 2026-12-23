package io.github.vanillaideas.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.MapCodec;
import io.github.vanillaideas.mixin.client.BloodMoonSpriteAccessor;
import java.io.IOException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.TreeSet;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.server.packs.resources.ResourceManager;

final class SnowLeafSpriteSource implements SpriteSource {
    static final MapCodec<SnowLeafSpriteSource> CODEC = MapCodec.unit(SnowLeafSpriteSource::new);

    @Override
    public MapCodec<SnowLeafSpriteSource> codec() {
        return CODEC;
    }

    @Override
    public void run(ResourceManager resources, SpriteSource.Output output) {
        var snow = resources.getResource(Identifier.withDefaultNamespace("textures/block/snow.png"));
        if (snow.isEmpty()) return;
        var shades = new TreeSet<Integer>(Comparator.comparingInt(SnowLeafSpriteSource::luma)
            .thenComparingInt(Integer::intValue));
        try (var stream = snow.get().open(); var image = NativeImage.read(stream)) {
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int pixel = image.getPixel(x, y);
                    if ((pixel >>> 24) != 0) shades.add(pixel);
                }
            }
        } catch (IOException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Cannot read snow palette", e);
            return;
        }
        int[] palette = shades.stream().mapToInt(Integer::intValue).toArray();
        if (palette.length == 0) return;
        var namespaces = new HashSet<String>();
        BuiltInRegistries.BLOCK.keySet().forEach(block -> namespaces.add(block.getNamespace()));
        resources.listResources("textures/block", id -> {
            String path = id.getPath();
            return path.endsWith(".png") && (path.contains("leaves") || path.contains("leaf"))
                && !path.endsWith("_n.png") && !path.endsWith("_s.png") && !path.endsWith("_e.png")
                && namespaces.contains(id.getNamespace());
        }).forEach((file, resource) -> {
            var id = SpriteSource.TEXTURE_ID_CONVERTER.fileToId(file).withSuffix("_vi_snow");
            boolean vanillaLeaves = file.getNamespace().equals("minecraft") && resource.sourcePackId().equals("vanilla");
            output.add(id, loader -> {
                var sprite = loader.loadSprite(id, resource);
                if (sprite == null) return null;
                var pixels = ((BloodMoonSpriteAccessor) (Object) sprite).vanillaIdeas$originalImage();
                if (vanillaLeaves) {
                    frostVanillaLeaves(pixels, palette);
                    return sprite;
                }
                boolean poplar = file.getPath().contains("poplar");
                int accentLimit = -1;
                float accentWeight = file.getPath().contains("yellow_poplar") ? 0.72F :
                    file.getPath().contains("orange_poplar") ? 0.65F : 0.58F;
                if (poplar) {
                    int[] tones = new int[256];
                    int count = 0;
                    for (int y = 0; y < pixels.getHeight(); y++) {
                        for (int x = 0; x < pixels.getWidth(); x++) {
                            int pixel = pixels.getPixel(x, y);
                            if ((pixel >>> 24) != 0) {
                                tones[luma(pixel)]++;
                                count++;
                            }
                        }
                    }
                    int covered = 0;
                    while (accentLimit < 255 && covered * 3 < count)
                        covered += tones[++accentLimit];
                }
                for (int y = 0; y < pixels.getHeight(); y++) {
                    for (int x = 0; x < pixels.getWidth(); x++) {
                        int old = pixels.getPixel(x, y);
                        if ((old >>> 24) == 0) continue;
                        int light = luma(old);
                        int color = palette[light * (palette.length - 1) / 255];
                        if (poplar && light <= accentLimit) color = net.minecraft.util.ARGB.srgbLerp(accentWeight, color, old);
                        pixels.setPixel(x, y, (old & 0xff000000) | (color & 0xffffff));
                    }
                }
                return sprite;
            });
        });
    }

    private static void frostVanillaLeaves(NativeImage image, int[] palette) {
        int[] tones = new int[256];
        int opaque = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getPixel(x, y);
                if (ARGB.alpha(pixel) != 0) {
                    tones[luma(pixel)]++;
                    opaque++;
                }
            }
        }
        if (opaque == 0) return;
        int shadowLimit = 0;
        int shadows = tones[0];
        while (shadowLimit < 255 && shadows * 5 < opaque) shadows += tones[++shadowLimit];

        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int leaf = image.getPixel(x, y);
                int alpha = ARGB.alpha(leaf);
                if (alpha == 0) continue;
                int value = luma(leaf);
                int snow = palette[value * (palette.length - 1) / 255];
                // Reuse the leaf sprite's dark clusters as foliage peeking through the frost.
                int tint = value <= shadowLimit ? 0xFF536B65 : 0xFF81968F;
                float coverage = value <= shadowLimit ? 0.47F : 0.92F;
                image.setPixel(x, y, ARGB.color(alpha, ARGB.srgbLerp(coverage, tint, snow)));
            }
        }
    }

    private static int luma(int color) {
        return (54 * (color >> 16 & 255) + 183 * (color >> 8 & 255) + 19 * (color & 255)) >> 8;
    }
}


