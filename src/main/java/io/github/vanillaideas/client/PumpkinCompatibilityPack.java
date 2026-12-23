package io.github.vanillaideas.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class PumpkinCompatibilityPack implements PackResources {
    private static final PackLocationInfo LOCATION = new PackLocationInfo("vanilla_ideas:pumpkin_variants",
        Component.literal("Curiosity Pumpkin Variants"), PackSource.BUILT_IN, Optional.empty());
    private final Map<Identifier, byte[]> resources = new HashMap<>();

    public static List<PackResources> addTo(List<PackResources> packs) {
        for (int i = packs.size() - 1; i >= 0; i--) {
            PackResources source = packs.get(i);
            if (source.getRootResource("pumpkin_credits.txt") == null
                || !hasResource(source, "models/block/carved_pumpkin_creeper.json")
                || !hasResource(source, "models/block/jack_o_lantern_creeper.json")) continue;
            var generated = new PumpkinCompatibilityPack();
            try {
                Map<String, BufferedImage> inputTextures = new HashMap<>();
                if (!overridden(packs, i, "carved_pumpkin")) {
                    generated.convert(source, inputTextures, "carved_pumpkin", "carved_pale_pumpkin");
                }
                if (!overridden(packs, i, "jack_o_lantern")) {
                    generated.convert(source, inputTextures, "jack_o_lantern", "pale_jack_o_lantern");
                    generated.convert(source, inputTextures, "jack_o_lantern", "night_jack_o_lantern");
                    generated.convert(source, inputTextures, "jack_o_lantern", "soul_pale_jack_o_lantern");
                }
            } catch (IOException | RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(VanillaIdeas.ID).warn("Could not adapt pumpkin variants from {}", source.packId(), e);
                return packs;
            }
            if (generated.resources.isEmpty()) return packs;
            List<PackResources> result = new ArrayList<>(packs);
            result.add(i, generated);
            return result;
        }
        return packs;
    }

    private static boolean overridden(List<PackResources> packs, int index, String block) {
        for (int i = index + 1; i < packs.size(); i++) {
            if (hasResource(packs.get(i), "blockstates/" + block + ".json")) return true;
        }
        return false;
    }

    private static boolean hasResource(PackResources source, String path) {
        return source.getResource(PackType.CLIENT_RESOURCES, Identifier.withDefaultNamespace(path)) != null;
    }

    private void convert(PackResources source, Map<String, BufferedImage> inputTextures, String vanilla, String pale) throws IOException {
        JsonObject state = json(source, "blockstates/" + vanilla + ".json");
        if (state == null) return;
        for (var entry : state.getAsJsonObject("variants").entrySet()) {
            if (!entry.getValue().isJsonArray()) return;
            var candidates = entry.getValue().getAsJsonArray();
            for (var candidate : candidates) {
                JsonObject variant = candidate.getAsJsonObject();
                Identifier id = Identifier.parse(variant.get("model").getAsString());
                String path = id.getPath();
                String original = "block/" + vanilla;
                String target = "block/" + pale;
                if (id.getNamespace().equals("minecraft") && path.startsWith(original + "_")) {
                    String alternative = target + path.substring(original.length());
                    if (convertModel(source, inputTextures, path, alternative, vanilla, pale)) target = alternative;
                }
                variant.addProperty("model", "vanilla_ideas:" + target);
            }
        }
        putJson("blockstates/" + pale + ".json", state);
    }

    private boolean convertModel(PackResources source, Map<String, BufferedImage> inputTextures,
                                 String path, String target, String vanilla, String pale) throws IOException {
        String output = "models/" + target + ".json";
        if (resources.containsKey(id(output))) return true;
        JsonObject model = json(source, "models/" + path + ".json");
        if (model == null || !model.has("textures")) return false;
        if (model.has("parent") && Identifier.parse(model.get("parent").getAsString()).getPath().equals("block/" + vanilla)) {
            model.addProperty("parent", "vanilla_ideas:block/" + pale);
        }
        for (var entry : model.getAsJsonObject("textures").entrySet()) {
            String texture = entry.getValue().getAsString();
            if (texture.startsWith("#")) continue;
            Identifier id = Identifier.parse(texture);
            String from = id.getPath();
            if (!id.getNamespace().equals("minecraft")) continue;
            if (from.equals("block/pumpkin_side") || from.equals("block/pumpkin_top")) {
                String prefix = pale.startsWith("night_") ? "night_" : "pale_";
                entry.setValue(new JsonPrimitive("vanilla_ideas:block/" + prefix + from.substring(6)));
            } else if (from.startsWith("block/" + vanilla + "_")) {
                String alternate = "block/" + pale + from.substring(("block/" + vanilla).length());
                if (!convertTexture(source, inputTextures, from, alternate, vanilla.equals("jack_o_lantern"))) return false;
                entry.setValue(new JsonPrimitive("vanilla_ideas:" + alternate));
            }
        }
        putJson(output, model);
        return true;
    }

    private boolean convertTexture(PackResources source, Map<String, BufferedImage> inputTextures,
                                   String path, String target, boolean lit) throws IOException {
        Identifier output = id("textures/" + target + ".png");
        if (resources.containsKey(output)) return true;
        BufferedImage image = png(source, inputTextures, path);
        if (image == null) return false;
        BufferedImage unlit = lit ? png(source, inputTextures, path.replace("jack_o_lantern", "carved_pumpkin")) : null;
        boolean compare = unlit != null && unlit.getWidth() == image.getWidth() && unlit.getHeight() == image.getHeight();
        BufferedImage result = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        BufferedImage emissive = lit ? new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB) : null;
        BufferedImage specular = lit ? new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB) : null;
        BufferedImage emissiveSpecular = lit ? new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB) : null;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                int light = luminance(argb);
                int value = Math.min(244, 30 + light * 5 / 4);
                boolean opening = lit && isLanternLight(argb, light, compare ? unlit.getRGB(x, y) : argb);
                int neutral = value << 16 | Math.max(0, value - 5) << 8 | Math.max(0, value - 13);
                int color = neutral;
                if (target.startsWith("block/night_")) {
                    color = opening ? blend(light, 100, 235, 0xBE385F, 0xFFABC0)
                        : light < 128 ? blend(light, 32, 128, 0x192956, 0x3B66BE)
                        : blend(light, 128, 211, 0x3B66BE, 0x91BEFF);
                } else if (opening) {
                    color = target.startsWith("block/soul_") ? blend(light, 40, 220, 0x177D87, 0x9EFFEF) : argb & 0xFFFFFF;
                }
                int outArgb = (argb & 0xFF000000) | color;
                result.setRGB(x, y, outArgb);
                if (lit && (argb >>> 24) > 0) {
                    if (opening) {
                        int em = Math.clamp(165 + light * 80 / 255, 165, 245);
                        emissive.setRGB(x, y, 0xFF000000 | color);
                        specular.setRGB(x, y, (em << 24) | (28 << 16) | (10 << 8));
                        emissiveSpecular.setRGB(x, y, em << 24);
                    } else {
                        specular.setRGB(x, y, 0xFF000000 | (14 << 16) | (10 << 8));
                    }
                }
            }
        }
        var buffer = new ByteArrayOutputStream();
        if (!ImageIO.write(result, "png", buffer)) return false;
        resources.put(output, buffer.toByteArray());
        if (lit) {
            putPng("textures/" + target + "_e.png", emissive);
            putPng("textures/" + target + "_s.png", specular);
            putPng("textures/" + target + "_e_s.png", emissiveSpecular);
        }
        return true;
    }

    private void putPng(String path, BufferedImage image) throws IOException {
        var buffer = new ByteArrayOutputStream();
        if (ImageIO.write(image, "png", buffer)) {
            resources.put(id(path), buffer.toByteArray());
        }
    }

    // Vanilla Tweaks also changes rind shading between carved and lit faces.
    // Allow small channel differences introduced by palette conversion.
    private static boolean isLanternLight(int argb, int light, int carved) {
        if (near(argb, 0xD4AA37) || near(argb, 0xFFC264) || near(argb, 0xFFE156)
                || near(argb, 0xFEFFA1) || near(argb, 0xFFE868)) return true;
        if (light <= luminance(carved) + 12) return false;
        return !(near(argb, 0x7E3D0E) || near(argb, 0xA05A0B) || near(argb, 0xA0560B)
            || near(argb, 0xA46312) || near(argb, 0xAB6112) || near(argb, 0xC46F14)
            || near(argb, 0xC47614) || near(argb, 0xC3793F) || near(argb, 0xE38A1D)
            || near(argb, 0xE3901D) || near(argb, 0xE3A64B));
    }

    private static boolean near(int argb, int rgb) {
        return Math.abs((argb >> 16 & 255) - (rgb >> 16 & 255)) <= 2
            && Math.abs((argb >> 8 & 255) - (rgb >> 8 & 255)) <= 2
            && Math.abs((argb & 255) - (rgb & 255)) <= 2;
    }

    private static int luminance(int argb) {
        return (54 * (argb >> 16 & 255) + 183 * (argb >> 8 & 255) + 19 * (argb & 255)) >> 8;
    }

    private static int blend(int light, int low, int high, int shadow, int highlight) {
        int weight = Math.clamp((light - low) * 255 / (high - low), 0, 255);
        int result = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = shadow >> shift & 255;
            int b = highlight >> shift & 255;
            result |= ((a * (255 - weight) + b * weight) / 255) << shift;
        }
        return result;
    }

    private static BufferedImage png(PackResources source, Map<String, BufferedImage> inputTextures, String path) throws IOException {
        if (inputTextures.containsKey(path)) return inputTextures.get(path);
        var resource = source.getResource(PackType.CLIENT_RESOURCES, Identifier.withDefaultNamespace("textures/" + path + ".png"));
        BufferedImage image = null;
        if (resource != null) {
            try (InputStream stream = resource.get()) {
                image = ImageIO.read(stream);
            }
        }
        inputTextures.put(path, image);
        return image;
    }

    private static JsonObject json(PackResources source, String path) throws IOException {
        var resource = source.getResource(PackType.CLIENT_RESOURCES, Identifier.withDefaultNamespace(path));
        if (resource == null) return null;
        try (var reader = new InputStreamReader(resource.get(), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private void putJson(String path, JsonObject model) {
        resources.put(id(path), model.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(VanillaIdeas.ID, path);
    }

    @Override public PackLocationInfo location() { return LOCATION; }
    @Override public IoSupplier<InputStream> getRootResource(String... path) { return null; }
    @Override public <T> T getMetadataSection(MetadataSectionType<T> type) { return null; }
    @Override public void close() {}

    @Override
    public IoSupplier<InputStream> getResource(PackType type, Identifier location) {
        byte[] data = type == PackType.CLIENT_RESOURCES ? resources.get(location) : null;
        return data == null ? null : () -> new ByteArrayInputStream(data);
    }

    @Override
    public void listResources(PackType type, String namespace, String directory, ResourceOutput output) {
        if (type != PackType.CLIENT_RESOURCES || !namespace.equals(VanillaIdeas.ID)) return;
        resources.forEach((id, data) -> {
            if (id.getPath().startsWith(directory + "/")) output.accept(id, () -> new ByteArrayInputStream(data));
        });
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Set.of(VanillaIdeas.ID) : Set.of();
    }
}
