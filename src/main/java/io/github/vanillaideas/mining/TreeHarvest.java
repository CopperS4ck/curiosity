package io.github.vanillaideas.mining;

import com.mojang.serialization.Codec;
import io.github.vanillaideas.VanillaIdeas;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;

@SuppressWarnings("UnstableApiUsage")
public final class TreeHarvest {
    private static final int LIMIT = 256;
    private static final int ROOT_LIMIT = 96;
    private static final int MAX_HORIZONTAL = 32;
    private static final int MAX_VERTICAL = 48;
    private static final Direction[] FACES = Direction.values();
    private static final Direction[] HORIZONTAL_BEAMS = {Direction.EAST, Direction.SOUTH};
    private static final TagKey<Block> SOIL = TagKey.create(Registries.BLOCK, VanillaIdeas.id("lumberjack_soils"));
    private static final TagKey<Block> EXTRA_LOGS = TagKey.create(Registries.BLOCK, VanillaIdeas.id("lumberjack_logs"));
    private static final TagKey<Block> EXCLUDED_LOGS = TagKey.create(Registries.BLOCK, VanillaIdeas.id("lumberjack_excluded_logs"));
    private static final AttachmentType<LongOpenHashSet> PLACED = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("placed_logs"), Codec.LONG.listOf().xmap(LongOpenHashSet::new, List::copyOf));

    private TreeHarvest() {}

    public static boolean isLog(BlockState state) {
        if (state.is(EXCLUDED_LOGS)) {
            return false;
        }
        if (state.is(EXTRA_LOGS)) {
            return true;
        }
        if (!state.is(BlockTags.LOGS)) {
            return false;
        }
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return !name.startsWith("stripped_") && !name.endsWith("_wood") && !name.endsWith("_hyphae");
    }

    static boolean sameLog(BlockState first, BlockState other) {
        return other.is(first.getBlock());
    }

    public static void markPlaced(ServerLevel level, BlockPos pos, BlockState state) {
        if (!isLog(state)) {
            return;
        }
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null) {
            var marks = chunk.getAttached(PLACED);
            if (marks == null) {
                marks = new LongOpenHashSet();
                marks.add(pos.asLong());
                chunk.setAttached(PLACED, marks);
            } else if (marks.add(pos.asLong())) {
                chunk.setAttached(PLACED, marks);
            }
        }
    }

    static void unmark(ServerLevel level, BlockPos pos) {
        unmarkChunk(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4), pos);
    }

    public static void onReplacement(LevelChunk chunk, BlockPos pos, BlockState before, BlockState after) {
        // Only marked positions can require a tag check. In-place changes keep the same log type.
        if (before.isAir() || before.getBlock() == after.getBlock() || !placed(chunk, pos)) return;
        if (isLog(before) && !isLog(after)) unmarkChunk(chunk, pos);
    }

    public static void unmarkChunk(LevelChunk chunk, BlockPos pos) {
        if (chunk == null) {
            return;
        }
        var marks = chunk.getAttached(PLACED);
        if (marks != null && marks.remove(pos.asLong())) {
            if (marks.isEmpty()) {
                chunk.removeAttached(PLACED);
            } else {
                chunk.setAttached(PLACED, marks);
            }
        }
    }

    static boolean placed(LevelChunk chunk, BlockPos pos) {
        if (chunk == null) {
            return true;
        }
        var marks = chunk.getAttached(PLACED);
        return marks != null && marks.contains(pos.asLong());
    }

    static List<BlockPos> find(Survey survey, BlockPos start, BlockState log) {
        if (placed(survey.chunk(start), start)) {
            return List.of();
        }
        var visited = new LongOpenHashSet();
        var logs = new ArrayList<BlockPos>();
        var roots = new ArrayList<BlockPos>();
        var members = new LongOpenHashSet();
        var cursor = new BlockPos.MutableBlockPos();
        logs.add(start);
        visited.add(start.asLong());
        members.add(start.asLong());
        BlockPos lowestLog = start;
        for (int head = 0; head < logs.size(); head++) {
            BlockPos pos = logs.get(head);
            int px = pos.getX();
            int py = pos.getY();
            int pz = pos.getZ();
            if (py < lowestLog.getY()) {
                lowestLog = pos;
            }
            cursor.set(px, py - 1, pz);
            var below = survey.state(cursor);
            if (below != null && below.is(SOIL)) {
                roots.add(pos);
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        int nx = px + dx;
                        int ny = py + dy;
                        int nz = pz + dz;
                        long key = BlockPos.asLong(nx, ny, nz);
                        if (!visited.add(key)) {
                            continue;
                        }
                        cursor.set(nx, ny, nz);
                        var chunk = survey.chunk(cursor);
                        var next = chunk == null ? null : chunk.getBlockState(cursor);
                        if (next == null) {
                            // A disconnected or unloaded border must not produce a partial tree estimate.
                            return List.of();
                        }
                        if (sameLog(log, next) && !placed(chunk, cursor)) {
                            if (logs.size() == LIMIT || Math.abs(nx - start.getX()) > MAX_HORIZONTAL
                                || Math.abs(nz - start.getZ()) > MAX_HORIZONTAL
                                || Math.abs(ny - start.getY()) > MAX_VERTICAL) {
                                return List.of();
                            }
                            logs.add(cursor.immutable());
                            members.add(key);
                        }
                    }
                }
            }
        }
        if (logs.size() < 2) {
            return List.of();
        }
        if (roots.isEmpty() && log.is(Blocks.MANGROVE_LOG) && connectedMangroveSoil(survey, lowestLog)) {
            roots.add(lowestLog);
        }
        if (!oneTrunk(roots, members) || !hasRisingStem(roots, members)) {
            return List.of();
        }
        var canopy = new LongOpenHashSet();
        var supportedByLeaves = new LongOpenHashSet();
        int highestLeaf = Integer.MIN_VALUE;
        int ground = roots.getFirst().getY();
        for (int i = 1; i < roots.size(); i++) {
            ground = Math.min(ground, roots.get(i).getY());
        }
        for (int i = 0; i < logs.size(); i++) {
            BlockPos pos = logs.get(i);
            long posKey = pos.asLong();
            for (Direction face : FACES) {
                if (face == Direction.DOWN) {
                    continue;
                }
                cursor.setWithOffset(pos, face);
                if (foliage(survey.state(cursor), log)) {
                    canopy.add(cursor.asLong());
                    supportedByLeaves.add(posKey);
                    highestLeaf = Math.max(highestLeaf, cursor.getY());
                }
            }
        }
        if (canopy.size() < 3 || highestLeaf <= ground) {
            return List.of();
        }
        return hasConstructionShape(logs, members, supportedByLeaves) ? List.of() : logs;
    }

    private static boolean hasRisingStem(List<BlockPos> roots, LongOpenHashSet members) {
        for (int i = 0; i < roots.size(); i++) {
            BlockPos root = roots.get(i);
            int rx = root.getX();
            int ry = root.getY() + 1;
            int rz = root.getZ();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (members.contains(BlockPos.asLong(rx + dx, ry, rz + dz))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // Preserve ambiguous unmarked construction: bare beams and broad, solid vertical walls.
    private static boolean hasConstructionShape(List<BlockPos> logs, LongOpenHashSet members, LongOpenHashSet foliage) {
        for (int i = 0; i < logs.size(); i++) {
            BlockPos pos = logs.get(i);
            int px = pos.getX();
            int py = pos.getY();
            int pz = pos.getZ();
            long posKey = pos.asLong();
            for (var axis : HORIZONTAL_BEAMS) {
                if (members.size() >= 9 && solidPanel(px, py, pz, axis, members)) {
                    return true;
                }
                if (foliage.contains(posKey) || members.contains(BlockPos.asLong(px, py + 1, pz))) {
                    continue;
                }
                int bare = 1;
                int stepX = axis.getStepX();
                int stepZ = axis.getStepZ();
                for (int offset = 1; offset < 5; offset++) {
                    int nx = px + stepX * offset;
                    int nz = pz + stepZ * offset;
                    long nextKey = BlockPos.asLong(nx, py, nz);
                    if (!members.contains(nextKey) || foliage.contains(nextKey) || members.contains(BlockPos.asLong(nx, py + 1, nz))) {
                        break;
                    }
                    bare++;
                }
                if (bare == 5) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean solidPanel(int px, int py, int pz, Direction axis, LongOpenHashSet members) {
        int dx = axis.getStepX();
        int dz = axis.getStepZ();
        for (int side = 0; side < 3; side++) {
            int x = px + side * dx;
            int z = pz + side * dz;
            for (int height = 0; height < 3; height++) {
                if (!members.contains(BlockPos.asLong(x, py + height, z))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean foliage(BlockState state, BlockState log) {
        if (state == null) {
            return false;
        }
        if (log.is(Blocks.CRIMSON_STEM)) {
            return state.is(Blocks.NETHER_WART_BLOCK) || state.is(Blocks.SHROOMLIGHT);
        }
        if (log.is(Blocks.WARPED_STEM)) {
            return state.is(Blocks.WARPED_WART_BLOCK) || state.is(Blocks.SHROOMLIGHT);
        }
        return state.is(BlockTags.LEAVES) && !state.getOptionalValue(BlockStateProperties.PERSISTENT).orElse(false);
    }

    private static boolean connectedMangroveSoil(Survey survey, BlockPos foot) {
        var queue = new ArrayList<BlockPos>();
        var visited = new LongOpenHashSet();
        var cursor = new BlockPos.MutableBlockPos();
        queue.add(foot);
        visited.add(foot.asLong());
        for (int head = 0; head < queue.size(); head++) {
            BlockPos root = queue.get(head);
            int rx = root.getX();
            int ry = root.getY();
            int rz = root.getZ();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 0; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int nx = rx + dx;
                        int ny = ry + dy;
                        int nz = rz + dz;
                        long key = BlockPos.asLong(nx, ny, nz);
                        if (!visited.add(key)) {
                            continue;
                        }
                        cursor.set(nx, ny, nz);
                        var state = survey.state(cursor);
                        if (state == null) {
                            continue;
                        }
                        if (head == 0 && state.is(SOIL)) {
                            // The trunk alone does not prove these are roots. Revisit from actual root wood.
                            visited.remove(key);
                            continue;
                        }
                        if (ny < foot.getY() && (state.is(Blocks.MUDDY_MANGROVE_ROOTS) || head > 0 && state.is(SOIL))) {
                            return true;
                        }
                        if (state.is(Blocks.MANGROVE_ROOTS) && queue.size() < ROOT_LIMIT) {
                            queue.add(cursor.immutable());
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean oneTrunk(List<BlockPos> roots, LongOpenHashSet members) {
        if (roots.size() == 1) {
            return true;
        }
        if (roots.size() < 2 || roots.size() > 4) {
            return false;
        }
        // Require a full 2×2 lower stem, even if the ground only supports part of its footprint.
        var anchor = roots.getFirst();
        int minY = anchor.getY();
        for (BlockPos root : roots) {
            minY = Math.min(minY, root.getY());
        }
        for (int dx = -1; dx <= 0; dx++) {
            for (int dz = -1; dz <= 0; dz++) {
                int x = anchor.getX() + dx;
                int z = anchor.getZ() + dz;
                if (rootsFit(roots, x, z, minY)) {
                    for (int y = minY; y <= minY + 2; y++) {
                        if (members.contains(BlockPos.asLong(x, y, z)) && members.contains(BlockPos.asLong(x + 1, y, z))
                            && members.contains(BlockPos.asLong(x, y, z + 1)) && members.contains(BlockPos.asLong(x + 1, y, z + 1))) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean rootsFit(List<BlockPos> roots, int x, int z, int minY) {
        for (BlockPos pos : roots) {
            if (pos.getX() < x || pos.getX() > x + 1 || pos.getZ() < z || pos.getZ() > z + 1
                || pos.getY() - minY > 2) {
                return false;
            }
        }
        return true;
    }

    static final class Survey {
        private final ServerLevel level;
        private final Long2ObjectOpenHashMap<LevelChunk> chunks = new Long2ObjectOpenHashMap<>();
        private boolean hasLastChunk;
        private long lastChunkKey;
        private LevelChunk lastChunk;

        Survey(ServerLevel level) {
            this.level = level;
        }

        LevelChunk chunk(BlockPos pos) {
            int x = pos.getX() >> 4;
            int z = pos.getZ() >> 4;
            long key = ChunkPos.pack(x, z);
            if (hasLastChunk && lastChunkKey == key) {
                return lastChunk;
            }
            LevelChunk chunk = chunks.get(key);
            if (chunk == null && !chunks.containsKey(key)) {
                chunk = level.getChunkSource().getChunkNow(x, z);
                chunks.put(key, chunk);
            }
            lastChunkKey = key;
            lastChunk = chunk;
            hasLastChunk = true;
            return chunk;
        }

        BlockState state(BlockPos pos) {
            var chunk = chunk(pos);
            return chunk == null ? null : chunk.getBlockState(pos);
        }
    }
}
