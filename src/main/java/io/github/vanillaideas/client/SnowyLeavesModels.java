package io.github.vanillaideas.client;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.config.IdeasConfig;

import java.util.Arrays;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadTransform;
import net.fabricmc.fabric.api.client.renderer.v1.sprite.SpriteFinder;
import net.fabricmc.fabric.api.client.rendering.v1.ColorResolverRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.SpriteSourceRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

final class SnowyLeavesModels extends WrapperBlockStateModel {
    private static final int[] CLIMATE_BAND_Y = {48, 80, 112, 144, 176, 224};
    private static final ColorResolver[] SNOW_CLIMATES = createClimateResolvers();
    private static final ThreadLocal<SliceCache> SLICE_CACHE = ThreadLocal.withInitial(SliceCache::new);

    private static ColorResolver[] createClimateResolvers() {
        var resolvers = new ColorResolver[CLIMATE_BAND_Y.length];
        for (int i = 0; i < resolvers.length; i++) {
            // Climate is cached by resolver identity, including in Sodium's render slice.
            // 6 bands (sea level + mountain snowline steps) instead of 33 saves ~82% of BlockTintCache memory.
            int y = CLIMATE_BAND_Y[i];
            resolvers[i] = (biome, x, z) -> {
                if (!biome.hasPrecipitation() || biome.getBaseTemperature() >= 0.95F) {
                    return 0;
                }
                return biome.getPrecipitationAt(BlockPos.containing(x, y, z), 63)
                    == Biome.Precipitation.SNOW ? 0xFFFFFF : 0;
            };
        }
        return resolvers;
    }

    private static boolean snowyCanopy(BlockAndTintGetter world, BlockPos pos, SliceCache cache) {
        int py = pos.getY();
        int band = py <= 64 ? 0 : Math.clamp(1 + ((py - 65) >> 5), 1, SNOW_CLIMATES.length - 1);
        if (cache.isSnowyClimate(world, pos, band)) {
            return true;
        }

        // A snow layer above or below a nearby branch also covers the intervening tier.
        int bx = pos.getX(), by = pos.getY(), bz = pos.getZ();
        for (int dy : SNOW_OFFSETS_Y) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0 && (dy == 0 || dy == 1)) continue;
                    if (cache.isSnow(world, bx + dx, by + dy, bz + dz)) return true;
                }
            }
        }
        return false;
    }

    private static final class SliceCache {
        private static final int GRID_XZ = 18; // [-1..16]
        private static final int GRID_Y = 20;  // [-2..17]
        private static final int BIT_WORDS = (GRID_XZ * GRID_XZ * GRID_Y + 63) >>> 6;

        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        // Biome climate has 4x4 quart resolution: 16 cells per section instead of 256 BlockTintCache lookups.
        final int[] climateKey = new int[16];
        final byte[] climateVal = new byte[16];
        // Lazy per-section snow bitset for [-1..16] x [-2..17] x [-1..16], avoiding up to 45x duplicate getBlockState calls.
        final long[] snowChecked = new long[BIT_WORDS];
        final long[] snowPresent = new long[BIT_WORDS];
        BlockAndTintGetter lastWorld;
        int lastSectionX = Integer.MIN_VALUE;
        int lastSectionY = Integer.MIN_VALUE;
        int lastSectionZ = Integer.MIN_VALUE;

        void ensureSection(BlockAndTintGetter world, int x, int y, int z) {
            int sx = x >> 4;
            int sy = y >> 4;
            int sz = z >> 4;
            if (world != lastWorld || sx != lastSectionX || sy != lastSectionY || sz != lastSectionZ) {
                if (world != lastWorld || sx != lastSectionX || sz != lastSectionZ) {
                    Arrays.fill(climateKey, 0);
                }
                Arrays.fill(snowChecked, 0L);
                lastWorld = world;
                lastSectionX = sx;
                lastSectionY = sy;
                lastSectionZ = sz;
            }
        }

        boolean isSnow(BlockAndTintGetter world, int x, int y, int z) {
            int lx = x - (lastSectionX << 4) + 1;
            int ly = y - (lastSectionY << 4) + 2;
            int lz = z - (lastSectionZ << 4) + 1;
            if ((lx | (GRID_XZ - 1 - lx) | ly | (GRID_Y - 1 - ly) | lz | (GRID_XZ - 1 - lz)) < 0) {
                return snow(world.getBlockState(cursor.set(x, y, z)));
            }
            int bit = (ly * GRID_XZ + lz) * GRID_XZ + lx;
            int word = bit >>> 6;
            long mask = 1L << bit;
            if ((snowChecked[word] & mask) != 0L) {
                return (snowPresent[word] & mask) != 0L;
            }
            boolean result = snow(world.getBlockState(cursor.set(x, y, z)));
            snowChecked[word] |= mask;
            if (result) snowPresent[word] |= mask;
            else snowPresent[word] &= ~mask;
            return result;
        }

        boolean isSnowyClimate(BlockAndTintGetter world, BlockPos pos, int band) {
            int cellIdx = ((pos.getX() & 15) >> 2) | (((pos.getZ() & 15) >> 2) << 2);
            int key = band + 1;
            if (climateKey[cellIdx] == key) {
                return climateVal[cellIdx] != 0;
            }
            boolean snowy = (world.getBlockTint(pos, SNOW_CLIMATES[band]) & 255) != 0;
            climateKey[cellIdx] = key;
            climateVal[cellIdx] = (byte) (snowy ? 1 : 0);
            return snowy;
        }
    }

    private static final int[] SNOW_OFFSETS_Y = {1, -1, 0, 2, -2};
    private final java.util.concurrent.ConcurrentMap<TextureAtlasSprite, TextureAtlasSprite> variants =
        new java.util.concurrent.ConcurrentHashMap<>();
    private volatile TextureAtlas cachedAtlas;
    private volatile SpriteFinder cachedFinder;
    private final QuadTransform snowTint = quad -> {
        var atlas = cachedAtlas;
        var finder = cachedFinder;
        if (atlas == null || finder == null) {
            atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(QuadAtlas.BLOCK.getId());
            finder = atlas.spriteFinder();
            cachedAtlas = atlas;
            cachedFinder = finder;
        }
        var original = finder.find(quad);
        var target = variants.get(original);
        if (target == null) {
            TextureAtlas finalAtlas = atlas;
            target = variants.computeIfAbsent(original, sprite ->
                finalAtlas.getSprite(sprite.contents().name().withSuffix("_vi_snow")));
        }
        if (target == atlas.missingSprite()) return true;
        for (int i = 0; i < 4; i++) {
            float u = (quad.u(i) - original.getU0()) / (original.getU1() - original.getU0());
            float v = (quad.v(i) - original.getV0()) / (original.getV1() - original.getV0());
            quad.uv(i, target.getU(u), target.getV(v));
        }
        quad.tintIndex(-1);
        quad.color(-1,-1,-1,-1);
        return true;
    };
    private static final QuadTransform UNDER_SNOW = quad -> {
        for (int i = 0; i < 4; i++)
            if (quad.y(i) > 1) quad.pos(i, quad.x(i), 0.999F, quad.z(i));
        return true;
    };
    private SnowyLeavesModels(BlockStateModel wrapped) {
        super(wrapped);
    }

    static void register() {
        for (var resolver : SNOW_CLIMATES) {
            ColorResolverRegistry.register(resolver);
        }
        SpriteSourceRegistry.register(VanillaIdeas.id("snowy_leaves"), SnowLeafSpriteSource.CODEC);
        ModelLoadingPlugin.register(context -> context.modifyBlockModelAfterBake().register(
            ModelModifier.WRAP_LAST_PHASE, (model, bake) -> {
                var state = bake.state();
                return leaves(state)
                    ? new SnowyLeavesModels(model) : model;
            }));
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter world, BlockPos pos, BlockState state,
                          RandomSource random, Predicate<Direction> cullTest) {
        if (!IdeasConfig.client().snowyLeaves) {
            super.emitQuads(emitter, world, pos, state, random, cullTest);
            return;
        }
        var cache = SLICE_CACHE.get();
        cache.ensureSection(world, pos.getX(), pos.getY(), pos.getZ());
        boolean underSnow = cache.isSnow(world, pos.getX(), pos.getY() + 1, pos.getZ());
        boolean snowy = underSnow || snowyCanopy(world, pos, cache);
        if (snowy) emitter.pushTransform(snowTint);
        if (underSnow) emitter.pushTransform(UNDER_SNOW);
        try {
            super.emitQuads(emitter, world, pos, state, random, cullTest);
        } finally {
            if (underSnow) emitter.popTransform();
            if (snowy) emitter.popTransform();
        }
    }

    private static boolean leaves(BlockState state) {
        return state.getBlock() instanceof LeavesBlock || state.is(BlockTags.LEAVES);
    }

    private static boolean snow(BlockState state) {
        return state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK);
    }
}




