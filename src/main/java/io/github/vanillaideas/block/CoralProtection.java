package io.github.vanillaideas.block;

import io.github.vanillaideas.config.IdeasConfig;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.minecraft.world.level.block.entity.ConduitBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

import java.util.IdentityHashMap;

public final class CoralProtection {
    private static final int RADIUS = 50;
    private static final int BUCKET_SHIFT = 6;
    private static final IdentityHashMap<ServerLevel, Long2ObjectOpenHashMap<LongOpenHashSet>> ACTIVE = new IdentityHashMap<>();

    private CoralProtection() {}

    public static void register() {
        ServerLevelEvents.UNLOAD.register((server, level) -> ACTIVE.remove(level));
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof ConduitBlockEntity conduit && conduit.isActive()) {
                update(level, conduit.getBlockPos(), false);
            }
        });
    }

    private static long bucket(int x, int z) {
        return ChunkPos.pack(x >> BUCKET_SHIFT, z >> BUCKET_SHIFT);
    }

    public static void update(ServerLevel level, BlockPos pos, boolean active) {
        long key = bucket(pos.getX(), pos.getZ());
        if (active) {
            var buckets = ACTIVE.computeIfAbsent(level, world -> new Long2ObjectOpenHashMap<>());
            var positions = buckets.get(key);
            if (positions == null) {
                positions = new LongOpenHashSet();
                buckets.put(key, positions);
            }
            positions.add(pos.asLong());
        } else {
            var buckets = ACTIVE.get(level);
            if (buckets == null) return;
            var positions = buckets.get(key);
            if (positions != null && positions.remove(pos.asLong()) && positions.isEmpty()) {
                buckets.remove(key);
            }
            if (buckets.isEmpty()) ACTIVE.remove(level);
        }
    }

    public static boolean protects(ServerLevel level, BlockPos pos) {
        if (!IdeasConfig.enabled(IdeasConfig.Feature.CONDUIT_CORAL_PROTECTION)) return false;
        var buckets = ACTIVE.get(level);
        if (buckets == null) return false;
        int minX = (pos.getX() - RADIUS) >> BUCKET_SHIFT;
        int maxX = (pos.getX() + RADIUS) >> BUCKET_SHIFT;
        int minZ = (pos.getZ() - RADIUS) >> BUCKET_SHIFT;
        int maxZ = (pos.getZ() + RADIUS) >> BUCKET_SHIFT;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                var positions = buckets.get(ChunkPos.pack(x, z));
                if (positions == null) continue;
                for (var it = positions.iterator(); it.hasNext();) {
                    long conduit = it.nextLong();
                    int dx = BlockPos.getX(conduit) - pos.getX();
                    int dy = BlockPos.getY(conduit) - pos.getY();
                    int dz = BlockPos.getZ(conduit) - pos.getZ();
                    if (Math.abs(dy) <= RADIUS && dx * dx + dy * dy + dz * dz <= RADIUS * RADIUS) return true;
                }
            }
        }
        return false;
    }
}
