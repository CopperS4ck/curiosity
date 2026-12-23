package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.VanillaIdeas;
import it.unimi.dsi.fastutil.objects.Object2IntFunction;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.irisshaders.iris.shaderpack.IdMap;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lets glowing Curiosity held items inherit shaderpack handheld dynamic light IDs from
 * matching vanilla items when not explicitly defined in {@code item.properties}.
 */
@Mixin(value = IdMap.class, remap = false)
abstract class IrisIdMapMixin {
    @Unique
    private static final NamespacedId vanillaIdeas$MC_JACK_O_LANTERN = new NamespacedId("minecraft", "jack_o_lantern");
    @Unique
    private static final NamespacedId vanillaIdeas$MC_SOUL_LANTERN = new NamespacedId("minecraft", "soul_lantern");

    @Unique
    private static final String[][] vanillaIdeas$ITEM_FALLBACKS = {
        {"pale_jack_o_lantern", "jack_o_lantern"},
        {"soul_pale_jack_o_lantern", "soul_lantern", "jack_o_lantern"},
        {"night_jack_o_lantern", "crying_obsidian", "jack_o_lantern"},
        {"scarlet_torch", "redstone_torch", "torch"},
        {"scarlet_lantern", "redstone_torch", "lantern"},
        {"scarlet_campfire", "redstone_torch", "campfire"},
        {"scarlet_dust_block", "redstone_block", "redstone_torch"},
        {"dragon_torch", "crying_obsidian", "amethyst_cluster", "torch"},
        {"dragon_lantern", "crying_obsidian", "amethyst_cluster", "lantern"},
        {"dragon_campfire", "crying_obsidian", "amethyst_cluster", "campfire"},
        {"levethite_torch", "pearlescent_froglight", "amethyst_cluster", "torch"},
        {"levethite_lantern", "pearlescent_froglight", "amethyst_cluster", "lantern"},
        {"levethite_campfire", "pearlescent_froglight", "amethyst_cluster", "campfire"},
        {"levethite_block", "pearlescent_froglight", "amethyst_cluster", "glowstone"},
        {"crystal_cage", "amethyst_cluster", "crying_obsidian"},
        {"ruby_ore", "redstone_ore"},
        {"ruby_stone_ore", "redstone_ore"},
        {"ruby_deepslate_ore", "deepslate_redstone_ore", "redstone_ore"},
        {"endersent_eye", "ender_eye", "amethyst_cluster", "torch"},
        {"torch_arrow", "torch"},
        {"subtlyd:soul_jack_o_lantern", "soul_lantern", "jack_o_lantern"}
    };

    @Unique private Object2IntFunction<NamespacedId> vanillaIdeas$cachedSource;
    @Unique private Object2IntFunction<NamespacedId> vanillaIdeas$cachedResult;

    @ModifyReturnValue(method = "getItemIdMap", at = @At("RETURN"))
    private Object2IntFunction<NamespacedId> vanillaIdeas$inheritItemIds(Object2IntFunction<NamespacedId> original) {
        if (original == null) {
            return null;
        }
        if (original == vanillaIdeas$cachedSource) {
            return vanillaIdeas$cachedResult;
        }
        int defaultValue = original.defaultReturnValue();
        if (original instanceof Object2IntMap<NamespacedId> source) {
            if (source.isEmpty()) {
                vanillaIdeas$cachedSource = original;
                vanillaIdeas$cachedResult = original;
                return original;
            }
            boolean photonItemMap = source.getOrDefault(vanillaIdeas$MC_JACK_O_LANTERN, defaultValue) == 10042
                && source.getOrDefault(vanillaIdeas$MC_SOUL_LANTERN, defaultValue) == 10043;
            Object2IntOpenHashMap<NamespacedId> copy = null;
            for (String[] entry : vanillaIdeas$ITEM_FALLBACKS) {
                String raw = entry[0];
                int colon = raw.indexOf(':');
                NamespacedId target = colon >= 0
                    ? new NamespacedId(raw.substring(0, colon), raw.substring(colon + 1))
                    : new NamespacedId(VanillaIdeas.ID, raw);
                if (source.containsKey(target)) {
                    continue;
                }
                int id = photonItemMap ? vanillaIdeas$photonItemId(raw, defaultValue) : defaultValue;
                if (id == defaultValue) {
                    id = vanillaIdeas$resolveItemId(source, defaultValue, entry);
                }
                if (id != defaultValue) {
                    if (copy == null) {
                        copy = new Object2IntOpenHashMap<>(source);
                        copy.defaultReturnValue(defaultValue);
                    }
                    copy.put(target, id);
                }
            }
            Object2IntFunction<NamespacedId> result = copy != null ? copy : original;
            vanillaIdeas$cachedSource = original;
            vanillaIdeas$cachedResult = result;
            return result;
        }
        vanillaIdeas$cachedSource = original;
        vanillaIdeas$cachedResult = original;
        return original;
    }

    @Unique
    private static int vanillaIdeas$photonItemId(String raw, int fallback) {
        return switch (raw) {
            case "pale_jack_o_lantern" -> 10070;
            case "soul_pale_jack_o_lantern" -> 10075;
            case "night_jack_o_lantern" -> 10079;
            case "scarlet_torch", "scarlet_lantern", "scarlet_campfire" -> 10069;
            case "dragon_torch", "dragon_lantern", "dragon_campfire" -> 10077;
            default -> fallback;
        };
    }

    @Unique
    private static int vanillaIdeas$resolveItemId(Object2IntMap<NamespacedId> map, int defaultValue, String[] entry) {
        for (int i = 1; i < entry.length; i++) {
            int id = map.getOrDefault(new NamespacedId("minecraft", entry[i]), defaultValue);
            if (id != defaultValue) {
                return id;
            }
        }
        return defaultValue;
    }
}
