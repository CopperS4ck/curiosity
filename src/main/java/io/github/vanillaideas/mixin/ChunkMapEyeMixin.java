package io.github.vanillaideas.mixin;

import io.github.vanillaideas.endersent.CompositeEyeTrackingView;
import io.github.vanillaideas.endersent.EndersentEyeManager;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Consumer;

/**
 * Streams remote chunks around an active Endersent's Eye while keeping the player's body chunks intact
 * and updating only local entities inside the affected Eye region.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapEyeMixin implements EndersentEyeManager.EyeChunkMapAccess {
    @Shadow @Final private Int2ObjectMap<?> entityMap;
    @Shadow @Final private ServerLevel level;

    @Shadow protected abstract int getPlayerViewDistance(ServerPlayer player);

    @Shadow protected abstract void markChunkPendingToSend(ServerPlayer player, ChunkPos pos);

    @Shadow
    private static void dropChunk(ServerPlayer player, ChunkPos pos) {
        throw new AssertionError();
    }

    @Invoker("updateChunkTracking")
    protected abstract void vanillaIdeas$invokeUpdateChunkTracking(ServerPlayer player);

    @Override
    public void vanillaIdeas$refreshEyeTracking(
        ServerPlayer player,
        @Nullable ChunkPos oldEyeChunk,
        @Nullable ChunkPos newEyeChunk
    ) {
        ChunkTrackingView previous = player.getChunkTrackingView();
        this.vanillaIdeas$invokeUpdateChunkTracking(player);
        ChunkTrackingView next = player.getChunkTrackingView();
        if (!previous.equals(next)) {
            Consumer<ChunkPos> refresh = pos -> vanillaIdeas$updateEntitiesInChunk(player, pos);
            vanillaIdeas$diffViews(previous, next, refresh, refresh);
        }
    }

    @Override
    public void vanillaIdeas$refreshEyeEntity(ServerPlayer player, int entityId) {
        if (this.entityMap.get(entityId) instanceof EndersentEyeManager.EyeTrackedEntityBridge tracked) {
            tracked.vanillaIdeas$updatePlayer(player);
        }
    }

    @Unique
    private void vanillaIdeas$updateEntitiesInChunk(ServerPlayer player, ChunkPos chunk) {
        if (!this.level.hasChunk(chunk.x(), chunk.z())) {
            return;
        }
        AABB box = new AABB(
            chunk.getMinBlockX(), this.level.getMinY(), chunk.getMinBlockZ(),
            chunk.getMinBlockX() + 16, this.level.getMaxY(), chunk.getMinBlockZ() + 16
        );
        List<Entity> nearby = this.level.getEntities((Entity) null, box,
            entity -> entity != player && entity.chunkPosition().equals(chunk));
        for (int i = 0; i < nearby.size(); i++) {
            Object tracked = this.entityMap.get(nearby.get(i).getId());
            if (tracked instanceof EndersentEyeManager.EyeTrackedEntityBridge bridge) {
                bridge.vanillaIdeas$updatePlayer(player);
            }
        }
    }

    @Inject(method = "updateChunkTracking", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$applyCompositeEyeView(ServerPlayer player, CallbackInfo ci) {
        ChunkPos eyeChunk = EndersentEyeManager.getTrackedEyeChunk(player);
        ChunkTrackingView previous = player.getChunkTrackingView();

        if (eyeChunk == null) {
            if (previous instanceof CompositeEyeTrackingView) {
                ChunkPos bodyChunk = player.chunkPosition();
                int dist = this.getPlayerViewDistance(player);
                ChunkTrackingView.Positioned bodyOnly = new ChunkTrackingView.Positioned(bodyChunk, dist);
                player.connection.send(new ClientboundSetChunkCacheCenterPacket(bodyChunk.x(), bodyChunk.z()));
                vanillaIdeas$diffViews(previous, bodyOnly,
                    pos -> this.markChunkPendingToSend(player, pos),
                    pos -> dropChunk(player, pos)
                );
                player.setChunkTrackingView(bodyOnly);
                ci.cancel();
            }
            return;
        }

        ChunkPos bodyChunk = player.chunkPosition();
        int bodyDist = this.getPlayerViewDistance(player);
        int eyeDist = Math.min(EndersentEyeManager.getTrackedEyeChunkRadius(player), bodyDist);
        CompositeEyeTrackingView next = new CompositeEyeTrackingView(bodyChunk, bodyDist, eyeChunk, eyeDist);

        if (!next.equals(previous)) {
            ChunkPos prevCenter = vanillaIdeas$centerOf(previous);
            ChunkPos nextCenter = next.cacheCenter();
            if (prevCenter == null || !prevCenter.equals(nextCenter)) {
                player.connection.send(new ClientboundSetChunkCacheCenterPacket(nextCenter.x(), nextCenter.z()));
            }
            vanillaIdeas$diffViews(previous, next,
                pos -> this.markChunkPendingToSend(player, pos),
                pos -> dropChunk(player, pos)
            );
            player.setChunkTrackingView(next);
        }
        ci.cancel();
    }

    @Unique
    private static @Nullable ChunkPos vanillaIdeas$centerOf(ChunkTrackingView view) {
        if (view instanceof ChunkTrackingView.Positioned pos) {
            return pos.center();
        }
        if (view instanceof CompositeEyeTrackingView comp) {
            return comp.cacheCenter();
        }
        return null;
    }

    @Unique
    private static void vanillaIdeas$diffViews(
        ChunkTrackingView from,
        ChunkTrackingView to,
        Consumer<ChunkPos> onEnter,
        Consumer<ChunkPos> onLeave
    ) {
        if (from instanceof CompositeEyeTrackingView prevComp && to instanceof CompositeEyeTrackingView nextComp
            && prevComp.bodyCenter().equals(nextComp.bodyCenter())
            && prevComp.bodyDistance() == nextComp.bodyDistance()) {
            // Body region is unchanged; diff only the Eye's bounding area.
            vanillaIdeas$diffEyeOnly(prevComp, nextComp, onEnter, onLeave);
            return;
        }
        from.forEach(pos -> {
            if (!to.contains(pos.x(), pos.z())) {
                onLeave.accept(pos);
            }
        });
        to.forEach(pos -> {
            if (!from.contains(pos.x(), pos.z())) {
                onEnter.accept(pos);
            }
        });
    }

    @Unique
    private static void vanillaIdeas$diffEyeOnly(
        CompositeEyeTrackingView prev,
        CompositeEyeTrackingView next,
        Consumer<ChunkPos> onEnter,
        Consumer<ChunkPos> onLeave
    ) {
        int prevPad = prev.eyeDistance() + 1;
        for (int x = prev.eyeCenter().x() - prevPad; x <= prev.eyeCenter().x() + prevPad; x++) {
            for (int z = prev.eyeCenter().z() - prevPad; z <= prev.eyeCenter().z() + prevPad; z++) {
                if (prev.contains(x, z) && !next.contains(x, z)) {
                    onLeave.accept(new ChunkPos(x, z));
                }
            }
        }
        int nextPad = next.eyeDistance() + 1;
        for (int x = next.eyeCenter().x() - nextPad; x <= next.eyeCenter().x() + nextPad; x++) {
            for (int z = next.eyeCenter().z() - nextPad; z <= next.eyeCenter().z() + nextPad; z++) {
                if (next.contains(x, z) && !prev.contains(x, z)) {
                    onEnter.accept(new ChunkPos(x, z));
                }
            }
        }
    }
}
