package io.github.vanillaideas.mining;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class TreeCanopy {
    private static final int LEAF_LIMIT = 768;
    private static final int MAX_DISTANCE = 6;
    private static final int UNCHECKED = Integer.MIN_VALUE;
    private static final int OTHER = -1;
    private static final int OTHER_LOG_OR_UNLOADED = -2;
    private static final Direction[] FACES = Direction.values();

    private TreeCanopy() {}

    static boolean naturalLeaf(BlockState state) {
        return state != null && state.is(BlockTags.LEAVES)
            && !state.getOptionalValue(BlockStateProperties.PERSISTENT).orElse(true);
    }

    static List<BlockPos> find(TreeHarvest.Survey survey, BlockPos origin, List<BlockPos> logs) {
        var distance = new Long2IntOpenHashMap(256);
        distance.defaultReturnValue(UNCHECKED);
        var queue = new LongArrayList(256);
        long originKey = origin.asLong();
        queue.add(originKey);
        distance.put(originKey, 0);
        for (int i = 0; i < logs.size(); i++) {
            long logKey = logs.get(i).asLong();
            queue.add(logKey);
            distance.put(logKey, 0);
        }
        int firstLeaf = queue.size();
        var cursor = new BlockPos.MutableBlockPos();

        for (int head = 0; head < queue.size(); head++) {
            long posKey = queue.getLong(head);
            int nextDistance = distance.get(posKey) + 1;
            if (nextDistance > MAX_DISTANCE) {
                continue;
            }
            int px = BlockPos.getX(posKey);
            int py = BlockPos.getY(posKey);
            int pz = BlockPos.getZ(posKey);
            for (Direction face : FACES) {
                int nx = px + face.getStepX();
                int ny = py + face.getStepY();
                int nz = pz + face.getStepZ();
                long key = BlockPos.asLong(nx, ny, nz);
                if (distance.get(key) != UNCHECKED) {
                    continue;
                }
                cursor.set(nx, ny, nz);
                var state = survey.state(cursor);
                if (naturalLeaf(state)) {
                    if (queue.size() - firstLeaf >= LEAF_LIMIT) {
                        return List.of();
                    }
                    distance.put(key, nextDistance);
                    queue.add(key);
                } else {
                    distance.put(key, boundary(state));
                }
            }
        }

        // Ties and unloaded borders are kept with the standing canopy.
        var rival = new Long2IntOpenHashMap(128);
        var frontier = new LongArrayList(128);
        for (int i = firstLeaf; i < queue.size(); i++) {
            long posKey = queue.getLong(i);
            int px = BlockPos.getX(posKey);
            int py = BlockPos.getY(posKey);
            int pz = BlockPos.getZ(posKey);
            int posDist = distance.get(posKey);
            for (Direction face : FACES) {
                int nx = px + face.getStepX();
                int ny = py + face.getStepY();
                int nz = pz + face.getStepZ();
                long key = BlockPos.asLong(nx, ny, nz);
                int candidate = distance.get(key);
                if (candidate == UNCHECKED) {
                    cursor.set(nx, ny, nz);
                    candidate = boundary(survey.state(cursor));
                    distance.put(key, candidate);
                }
                if (candidate == OTHER_LOG_OR_UNLOADED || candidate < OTHER_LOG_OR_UNLOADED && -candidate - 2 <= posDist) {
                    rival.put(posKey, 1);
                    frontier.add(posKey);
                    break;
                }
            }
        }

        for (int head = 0; head < frontier.size(); head++) {
            long posKey = frontier.getLong(head);
            int nextDistance = rival.get(posKey) + 1;
            if (nextDistance > MAX_DISTANCE) {
                continue;
            }
            int px = BlockPos.getX(posKey);
            int py = BlockPos.getY(posKey);
            int pz = BlockPos.getZ(posKey);
            for (Direction face : FACES) {
                long key = BlockPos.asLong(px + face.getStepX(), py + face.getStepY(), pz + face.getStepZ());
                if (distance.get(key) > 0 && !rival.containsKey(key)) {
                    rival.put(key, nextDistance);
                    frontier.add(key);
                }
            }
        }

        var result = new ArrayList<BlockPos>(queue.size() - firstLeaf);
        for (int i = firstLeaf; i < queue.size(); i++) {
            long key = queue.getLong(i);
            if (!rival.containsKey(key) || distance.get(key) < rival.get(key)) {
                result.add(BlockPos.of(key));
            }
        }
        return result;
    }

    private static int boundary(BlockState state) {
        if (state == null || state.is(BlockTags.LOGS) || TreeHarvest.isLog(state)) {
            return OTHER_LOG_OR_UNLOADED;
        }
        return naturalLeaf(state) ? -3 - state.getOptionalValue(BlockStateProperties.DISTANCE).orElse(7) : OTHER;
    }
}
