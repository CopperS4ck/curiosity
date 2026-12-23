package io.github.vanillaideas.endersent;

import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;

import java.util.function.Consumer;

/** Combined chunk tracking window covering both the player's body and an active Endersent's Eye. */
public record CompositeEyeTrackingView(
    ChunkPos bodyCenter,
    int bodyDistance,
    ChunkPos eyeCenter,
    int eyeDistance
) implements ChunkTrackingView {
    public ChunkPos cacheCenter() {
        return new ChunkPos(
            (this.bodyCenter.x() + this.eyeCenter.x()) >> 1,
            (this.bodyCenter.z() + this.eyeCenter.z()) >> 1
        );
    }

    @Override
    public boolean contains(int chunkX, int chunkZ, boolean includeNeighbors) {
        return ChunkTrackingView.isWithinDistance(this.bodyCenter.x(), this.bodyCenter.z(), this.bodyDistance, chunkX, chunkZ, includeNeighbors)
            || ChunkTrackingView.isWithinDistance(this.eyeCenter.x(), this.eyeCenter.z(), this.eyeDistance, chunkX, chunkZ, includeNeighbors);
    }

    @Override
    public void forEach(Consumer<ChunkPos> consumer) {
        emitBox(this.bodyCenter, this.bodyDistance, false, consumer);
        emitBox(this.eyeCenter, this.eyeDistance, true, consumer);
    }

    private void emitBox(ChunkPos center, int dist, boolean skipIfInBody, Consumer<ChunkPos> consumer) {
        int pad = dist + 1;
        int minX = center.x() - pad;
        int maxX = center.x() + pad;
        int minZ = center.z() - pad;
        int maxZ = center.z() + pad;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (skipIfInBody && ChunkTrackingView.isWithinDistance(this.bodyCenter.x(), this.bodyCenter.z(), this.bodyDistance, x, z, true)) {
                    continue;
                }
                if (ChunkTrackingView.isWithinDistance(center.x(), center.z(), dist, x, z, true)) {
                    consumer.accept(new ChunkPos(x, z));
                }
            }
        }
    }
}
