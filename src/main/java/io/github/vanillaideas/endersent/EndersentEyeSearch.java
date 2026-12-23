package io.github.vanillaideas.endersent;

import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeTargetsS2C;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayDeque;
import java.util.Comparator;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class EndersentEyeSearch {
    static final double RANGE = 64.0;
    private static final int CHECKS_PER_TICK = 10;
    private static final int GRACE_TICKS = 20;
    private static final double VIEW_COSINE = 0.43;

    private final ArrayDeque<Mob> candidates = new ArrayDeque<>();
    private final Int2IntOpenHashMap deadlines = new Int2IntOpenHashMap();
    private final IntOpenHashSet published = new IntOpenHashSet();
    private final IntOpenHashSet scratchOld = new IntOpenHashSet();
    private final SightRay ray = new SightRay();
    private int clock;
    private int nextScan;

    boolean tracks(int entityId) {
        return published.contains(entityId);
    }

    void tick(ServerPlayer player, EndersentEyeEntity eye, float yaw, float pitch, long session) {
        if (!ServerPlayNetworking.canSend(player, EyeTargetsS2C.TYPE)) return;
        ServerLevel level = player.level();
        Vec3 origin = eye.position();
        Vec3 forward = Entity.calculateViewVector(pitch, yaw);
        clock++;
        if (candidates.isEmpty() && clock >= nextScan) {
            nextScan = clock + 8;
            var mobs = level.getEntitiesOfClass(Mob.class, new AABB(origin, origin).inflate(RANGE),
                mob -> inView(mob, origin, forward));
            mobs.sort(Comparator.comparingDouble(mob -> mob.distanceToSqr(origin)));
            candidates.addAll(mobs);
        }

        for (int checked = 0; checked < CHECKS_PER_TICK && !candidates.isEmpty(); checked++) {
            Mob mob = candidates.removeFirst();
            int id = mob.getId();
            if (!inView(mob, origin, forward)) {
                deadlines.remove(id);
            } else if (ray.sees(level, origin, mob.getBoundingBox())) {
                if (deadlines.containsKey(id) || deadlines.size() < EyeTargetsS2C.MAX_TARGETS) {
                    deadlines.put(id, Integer.MAX_VALUE);
                }
            } else if (deadlines.containsKey(id) && deadlines.get(id) == Integer.MAX_VALUE) {
                deadlines.put(id, clock + GRACE_TICKS);
            }
        }

        var iterator = deadlines.int2IntEntrySet().fastIterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (!(level.getEntity(entry.getIntKey()) instanceof Mob mob) || !inView(mob, origin, forward)
                || clock >= entry.getIntValue()) {
                iterator.remove();
            }
        }
        publish(player, session);
    }

    void clear(ServerPlayer player, long session) {
        candidates.clear();
        deadlines.clear();
        publish(player, session);
    }

    private void publish(ServerPlayer player, long session) {
        if (published.equals(deadlines.keySet())) return;
        scratchOld.clear();
        scratchOld.addAll(published);
        published.clear();
        published.addAll(deadlines.keySet());
        if (player.level().getChunkSource().chunkMap instanceof EndersentEyeManager.EyeChunkMapAccess map) {
            for (int id : scratchOld) if (!published.contains(id)) map.vanillaIdeas$refreshEyeEntity(player, id);
            for (int id : published) {
                if (!scratchOld.contains(id)) map.vanillaIdeas$refreshEyeEntity(player, id);
            }
        }
        if (ServerPlayNetworking.canSend(player, EyeTargetsS2C.TYPE)) {
            ServerPlayNetworking.send(player, new EyeTargetsS2C(session, published.toIntArray()));
        }
    }

    private static boolean inView(Mob mob, Vec3 origin, Vec3 forward) {
        if (!mob.isAlive() || mob.isInvisible()) return false;
        AABB box = mob.getBoundingBox();
        if (box.distanceToSqr(origin) > RANGE * RANGE) return false;
        double x = (box.minX + box.maxX) * 0.5 - origin.x;
        double y = (box.minY + box.maxY) * 0.5 - origin.y;
        double z = (box.minZ + box.maxZ) * 0.5 - origin.z;
        return x * forward.x + y * forward.y + z * forward.z + Math.max(box.getXsize(), box.getYsize()) * 0.5
            >= VIEW_COSINE * Math.sqrt(x * x + y * y + z * z);
    }

    static final class SightRay {
        private ServerLevel level;
        private Vec3 from;
        private Vec3 to;
        private long chunkKey = Long.MIN_VALUE;
        private LevelChunk chunk;

        boolean sees(ServerLevel level, Vec3 origin, AABB box) {
            this.level = level;
            this.from = origin;
            double x = (box.minX + box.maxX) * 0.5;
            double z = (box.minZ + box.maxZ) * 0.5;
            try {
                double height = box.getYsize();
                if (clear(x, box.minY + height * 0.5, z) || clear(x, box.minY + height * 0.85, z)) return true;
                double sideX = Math.abs(origin.z - z) > Math.abs(origin.x - x) ? box.getXsize() * 0.4 : 0;
                double sideZ = sideX == 0 ? box.getZsize() * 0.4 : 0;
                return clear(x + sideX, box.minY + height * 0.4, z + sideZ)
                    || clear(x - sideX, box.minY + height * 0.3, z - sideZ);
            } finally {
                this.level = null;
                this.chunk = null;
                this.chunkKey = Long.MIN_VALUE;
                this.from = this.to = null;
            }
        }

        private boolean clear(double x, double y, double z) {
            to = new Vec3(x, y, z);
            return BlockGetter.traverseBlocks(from, to, this, (ray, pos) -> {
                int chunkX = pos.getX() >> 4;
                int chunkZ = pos.getZ() >> 4;
                long key = ChunkPos.pack(chunkX, chunkZ);
                if (ray.chunkKey != key) {
                    ray.chunkKey = key;
                    ray.chunk = ray.level.getChunkSource().getChunkNow(chunkX, chunkZ);
                }
                if (ray.chunk == null) return Boolean.FALSE;
                var state = ray.chunk.getBlockState(pos);
                if (!state.canOcclude()) return null;
                return state.getOcclusionShape().clip(ray.from, ray.to, pos) == null ? null : Boolean.FALSE;
            }, ray -> Boolean.TRUE);
        }
    }
}
