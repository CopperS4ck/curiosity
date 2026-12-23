package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.VanillaIdeas;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.irisshaders.iris.shaderpack.materialmap.BlockMaterialMapping;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.RedStoneOreBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lets Curiosity light blocks inherit shaderpack material/LPV IDs from matching vanilla blocks
 * when the active shaderpack does not explicitly list them in {@code block.properties}.
 * Runs once per shaderpack reload (zero per-frame overhead).
 */
@Mixin(value = BlockMaterialMapping.class, remap = false)
abstract class IrisBlockMaterialMappingMixin {
    @ModifyReturnValue(method = "createBlockStateIdMap", at = @At("RETURN"))
    private static Object2IntMap<BlockState> vanillaIdeas$inheritBlockIds(Object2IntMap<BlockState> map) {
        if (map == null || map.isEmpty()) {
            return map;
        }
        BlockState jackOLantern = Blocks.JACK_O_LANTERN.defaultBlockState();
        BlockState soulLantern = Blocks.SOUL_LANTERN.defaultBlockState();
        BlockState cryingObsidian = Blocks.CRYING_OBSIDIAN.defaultBlockState();
        BlockState redstoneTorch = Blocks.REDSTONE_TORCH.defaultBlockState().setValue(RedstoneTorchBlock.LIT, true);
        BlockState redstoneWallTorch = Blocks.REDSTONE_WALL_TORCH.defaultBlockState().setValue(RedstoneWallTorchBlock.LIT, true);
        BlockState redstoneBlock = Blocks.REDSTONE_BLOCK.defaultBlockState();
        BlockState redstoneOreLit = Blocks.REDSTONE_ORE.defaultBlockState().setValue(RedStoneOreBlock.LIT, true);
        BlockState diamondOre = Blocks.DIAMOND_ORE.defaultBlockState();
        BlockState pearlescentFroglight = Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState();
        BlockState amethystCluster = Blocks.AMETHYST_CLUSTER.defaultBlockState();
        BlockState torch = Blocks.TORCH.defaultBlockState();
        BlockState lantern = Blocks.LANTERN.defaultBlockState();
        BlockState campfireLit = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true);
        BlockState campfireUnlit = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false);

        // Map jack-o'-lantern variants and colored lights to LPV / shaderpack colored light IDs.
        // In Photon (jack_o_lantern == 10042, soul_lantern == 10043), use Photon's dedicated modded
        // LPV colored light IDs (10069 Red, 10070 Orange, 10075 Light Blue, 10077 Purple, 10079 Pink),
        // paired with IrisMoonShaderPatcher's flame/opening-only surface emission masks.
        boolean photonBlockMap = map.getInt(jackOLantern) == 10042 && map.getInt(soulLantern) == 10043;
        if (photonBlockMap) {
            vanillaIdeas$mapAllId(map, VanillaIdeas.ID, "pale_jack_o_lantern", 10070);
            vanillaIdeas$mapAllId(map, VanillaIdeas.ID, "soul_pale_jack_o_lantern", 10075);
            vanillaIdeas$mapAllId(map, VanillaIdeas.ID, "night_jack_o_lantern", 10079);
            vanillaIdeas$mapExternal(map, "subtlyd", "soul_jack_o_lantern", soulLantern, jackOLantern);

            vanillaIdeas$mapAllId(map, VanillaIdeas.ID, "scarlet_torch", 10069);
            vanillaIdeas$mapAllId(map, VanillaIdeas.ID, "scarlet_wall_torch", 10069);
            vanillaIdeas$mapAllId(map, VanillaIdeas.ID, "scarlet_lantern", 10069);
            vanillaIdeas$mapCampfireId(map, "scarlet_campfire", map.getInt(campfireUnlit), 10069);
            vanillaIdeas$mapAll(map, "scarlet_dust_block", redstoneBlock);

            vanillaIdeas$mapAllId(map, VanillaIdeas.ID, "dragon_torch", 10077);
            vanillaIdeas$mapAllId(map, VanillaIdeas.ID, "dragon_wall_torch", 10077);
            vanillaIdeas$mapAllId(map, VanillaIdeas.ID, "dragon_lantern", 10077);
            vanillaIdeas$mapCampfireId(map, "dragon_campfire", map.getInt(campfireUnlit), 10077);
        } else {
            vanillaIdeas$mapAll(map, "pale_jack_o_lantern", jackOLantern);
            vanillaIdeas$mapAll(map, "soul_pale_jack_o_lantern", soulLantern, jackOLantern);
            vanillaIdeas$mapAll(map, "night_jack_o_lantern", cryingObsidian, jackOLantern);
            vanillaIdeas$mapExternal(map, "subtlyd", "soul_jack_o_lantern", soulLantern, jackOLantern);

            vanillaIdeas$mapAll(map, "scarlet_torch", redstoneTorch, torch);
            vanillaIdeas$mapAll(map, "scarlet_wall_torch", redstoneWallTorch, redstoneTorch, torch);
            vanillaIdeas$mapAll(map, "scarlet_lantern", redstoneTorch, lantern);
            vanillaIdeas$mapCampfire(map, "scarlet_campfire", campfireUnlit, redstoneTorch, campfireLit);
            vanillaIdeas$mapAll(map, "scarlet_dust_block", redstoneBlock);

            vanillaIdeas$mapAll(map, "dragon_torch", cryingObsidian, amethystCluster, torch);
            vanillaIdeas$mapAll(map, "dragon_wall_torch", cryingObsidian, amethystCluster, torch);
            vanillaIdeas$mapAll(map, "dragon_lantern", cryingObsidian, amethystCluster, lantern);
            vanillaIdeas$mapCampfire(map, "dragon_campfire", campfireUnlit, cryingObsidian, amethystCluster, campfireLit);
        }

        vanillaIdeas$mapAll(map, "levethite_torch", pearlescentFroglight, amethystCluster, torch);
        vanillaIdeas$mapAll(map, "levethite_wall_torch", pearlescentFroglight, amethystCluster, torch);
        vanillaIdeas$mapAll(map, "levethite_lantern", pearlescentFroglight, amethystCluster, lantern);
        vanillaIdeas$mapAll(map, "levethite_block", pearlescentFroglight, amethystCluster);
        vanillaIdeas$mapCampfire(map, "levethite_campfire", campfireUnlit, pearlescentFroglight, amethystCluster, campfireLit);

        vanillaIdeas$mapAll(map, "ruby_ore", redstoneOreLit, diamondOre);
        vanillaIdeas$mapAll(map, "ruby_stone_ore", redstoneOreLit, diamondOre);
        vanillaIdeas$mapAll(map, "ruby_deepslate_ore", redstoneOreLit, diamondOre);
        vanillaIdeas$mapAll(map, "crystal_cage", amethystCluster, cryingObsidian);
        return map;
    }

    @Unique
    private static void vanillaIdeas$mapAll(Object2IntMap<BlockState> map, String path, BlockState... fallbacks) {
        vanillaIdeas$mapExternal(map, VanillaIdeas.ID, path, fallbacks);
    }

    @Unique
    private static void vanillaIdeas$mapExternal(Object2IntMap<BlockState> map, String namespace, String path,
                                                 BlockState... fallbacks) {
        int id = vanillaIdeas$resolveId(map, fallbacks);
        if (id == -1) {
            return;
        }
        vanillaIdeas$mapAllId(map, namespace, path, id);
    }

    @Unique
    private static void vanillaIdeas$mapAllId(Object2IntMap<BlockState> map, String namespace, String path, int id) {
        if (id == -1) {
            return;
        }
        Block block = BuiltInRegistries.BLOCK.getOptional(
            net.minecraft.resources.Identifier.fromNamespaceAndPath(namespace, path)).orElse(null);
        if (block == null) {
            return;
        }
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            if (map.getInt(state) == -1) {
                map.put(state, id);
            }
        }
    }

    @Unique
    private static void vanillaIdeas$mapCampfire(Object2IntMap<BlockState> map, String path,
                                                 BlockState unlitFallback, BlockState... litFallbacks) {
        vanillaIdeas$mapCampfireId(map, path, map.getInt(unlitFallback), vanillaIdeas$resolveId(map, litFallbacks));
    }

    @Unique
    private static void vanillaIdeas$mapCampfireId(Object2IntMap<BlockState> map, String path, int unlitId, int litId) {
        Block block = BuiltInRegistries.BLOCK.getOptional(VanillaIdeas.id(path)).orElse(null);
        if (block == null) {
            return;
        }
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            if (map.getInt(state) != -1) {
                continue;
            }
            boolean lit = state.hasProperty(CampfireBlock.LIT) && state.getValue(CampfireBlock.LIT);
            int id = lit ? litId : unlitId;
            if (id != -1) {
                map.put(state, id);
            }
        }
    }

    @Unique
    private static int vanillaIdeas$resolveId(Object2IntMap<BlockState> map, BlockState... fallbacks) {
        for (BlockState fallback : fallbacks) {
            int id = map.getInt(fallback);
            if (id != -1) {
                return id;
            }
        }
        return -1;
    }
}
