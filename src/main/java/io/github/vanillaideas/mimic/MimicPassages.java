package io.github.vanillaideas.mimic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.vanillaideas.VanillaIdeas;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;

@SuppressWarnings("UnstableApiUsage")
public final class MimicPassages {
    private static final TagKey<net.minecraft.world.level.block.Block> DENIED =
        TagKey.create(Registries.BLOCK, VanillaIdeas.id("mimic_passage_denied"));
    private static final TagKey<net.minecraft.world.level.block.Block> GLASS =
        TagKey.create(Registries.BLOCK, VanillaIdeas.id("mimic_passage_glass"));
    private static final int CAP = 4096;

    private static final Object SERVER_LOCK = new Object();
    private static final IdentityHashMap<ServerLevel, LongOpenHashSet> SERVER_CHUNKS = new IdentityHashMap<>();
    // Immutable after publication. Only chunk membership changes copy the affected set.
    private static volatile IdentityHashMap<ServerLevel, LongOpenHashSet> serverIndex = new IdentityHashMap<>();
    private static final LongOpenHashSet CLIENT_CHUNKS = new LongOpenHashSet();
    private static volatile LongOpenHashSet clientPositions = new LongOpenHashSet();
    private static volatile boolean anyClientPassages;
    private static volatile java.util.function.LongConsumer clientDirtyCallback;

    public static void setClientDirtyCallback(java.util.function.LongConsumer callback) {
        clientDirtyCallback = callback;
    }


    private static final Codec<Entry> ENTRY = RecordCodecBuilder.create(instance -> instance.group(
        Codec.LONG.fieldOf("pos").forGetter(Entry::pos),
        BlockState.CODEC.fieldOf("state").forGetter(Entry::state)
    ).apply(instance, Entry::new));
    private static final Codec<Long2ObjectMap<BlockState>> CODEC = ENTRY.sizeLimitedListOf(CAP)
        .xmap(entries -> {
            var map = new Long2ObjectOpenHashMap<BlockState>(entries.size());
            for (Entry entry : entries) map.put(entry.pos(), entry.state());
            return Long2ObjectMaps.unmodifiable(map);
        }, map -> {
            List<Entry> result = new ArrayList<>(map.size());
            for (var entry : map.long2ObjectEntrySet()) result.add(new Entry(entry.getLongKey(), entry.getValue()));
            return result;
        });
    // Persistent disk decoding also happens on integrated servers. Only a network
    // decode should enable the client collision and camera hooks.
    private static final Codec<Long2ObjectMap<BlockState>> CLIENT_CODEC = CODEC.xmap(map -> {
        if (!map.isEmpty()) {
            onClientPositionsSynced(map);
        }
        return map;
    }, map -> map);
    private static final AttachmentType<Long2ObjectMap<BlockState>> MARKS = AttachmentRegistry
        .<Long2ObjectMap<BlockState>>builder().persistent(CODEC)
        .syncWith(ByteBufCodecs.fromCodecWithRegistries(CLIENT_CODEC), AttachmentSyncPredicate.all())
        .buildAndRegister(VanillaIdeas.id("mimic_passages"));

    private MimicPassages() {}

    static void register() {
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            var marks = chunk.getAttached(MARKS);
            if (marks != null && !marks.isEmpty()) {
                trackServerChunk(level, chunk.getPos().pack());
            }
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> untrackServerChunk(level, chunk.getPos().pack()));
        ServerLevelEvents.UNLOAD.register((server, level) -> {
            synchronized (SERVER_LOCK) {
                if (SERVER_CHUNKS.remove(level) != null) publish(level, null);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            synchronized (SERVER_LOCK) {
                SERVER_CHUNKS.clear();
                serverIndex = new IdentityHashMap<>();
            }
        });
    }

    private static void markClientKnown() {
        anyClientPassages = true;
    }

    public static boolean hasClientPassages() {
        return anyClientPassages;
    }

    public static boolean isClientPassage(BlockPos pos) {
        return anyClientPassages && clientPositions.contains(pos.asLong());
    }

    private static void onClientPositionsSynced(Long2ObjectMap<BlockState> marks) {
        var dirty = clientDirtyCallback;
        synchronized (CLIENT_CHUNKS) {
            var next = new LongOpenHashSet(clientPositions);
            boolean changed = next.addAll(marks.keySet());
            if (changed) {
                clientPositions = next;
            }
            anyClientPassages = !next.isEmpty();
            if (dirty != null) {
                for (long pos : marks.keySet()) {
                    dirty.accept(pos);
                }
            }
        }
    }

    public static void onClientChunkLoad(LevelChunk chunk) {
        var marks = chunk.getAttached(MARKS);
        if (marks != null && !marks.isEmpty()) {
            synchronized (CLIENT_CHUNKS) {
                CLIENT_CHUNKS.add(chunk.getPos().pack());
                var next = new LongOpenHashSet(clientPositions);
                next.addAll(marks.keySet());
                clientPositions = next;
                anyClientPassages = !next.isEmpty();
            }
        }
    }

    public static void onClientChunkUnload(LevelChunk chunk) {
        long packedChunk = chunk.getPos().pack();
        synchronized (CLIENT_CHUNKS) {
            if (!CLIENT_CHUNKS.remove(packedChunk)) {
                return;
            }
            var marks = chunk.getAttached(MARKS);
            if (marks != null && !marks.isEmpty()) {
                var next = new LongOpenHashSet(clientPositions);
                next.removeAll(marks.keySet());
                clientPositions = next;
                anyClientPassages = !next.isEmpty();
            } else if (CLIENT_CHUNKS.isEmpty()) {
                clientPositions = new LongOpenHashSet();
                anyClientPassages = false;
            }
        }
    }

    public static void clearClientTracking() {
        synchronized (CLIENT_CHUNKS) {
            CLIENT_CHUNKS.clear();
            clientPositions = new LongOpenHashSet();
            anyClientPassages = false;
        }
    }

    private static void publish(ServerLevel level, LongOpenHashSet chunks) {
        var next = new IdentityHashMap<>(serverIndex);
        if (chunks == null) next.remove(level);
        else next.put(level, chunks.clone());
        serverIndex = next;
    }

    private static void trackServerChunk(ServerLevel level, long packedChunk) {
        synchronized (SERVER_LOCK) {
            var chunks = SERVER_CHUNKS.computeIfAbsent(level, ignored -> new LongOpenHashSet());
            if (chunks.add(packedChunk)) publish(level, chunks);
        }
    }

    private static void untrackServerChunk(ServerLevel level, long packedChunk) {
        synchronized (SERVER_LOCK) {
            var chunks = SERVER_CHUNKS.get(level);
            if (chunks == null || !chunks.remove(packedChunk)) return;
            if (chunks.isEmpty()) SERVER_CHUNKS.remove(level);
            publish(level, chunks.isEmpty() ? null : chunks);
        }
    }

    public static boolean hasTrackedChunk(ServerLevel level, long packedChunk) {
        var chunks = serverIndex.get(level);
        return chunks != null && chunks.contains(packedChunk);
    }

    public static boolean hasAnyKnown() {
        return anyClientPassages || !serverIndex.isEmpty();
    }

    public static Object snapshot(BlockGetter access) {
        return access instanceof ChunkAccess chunk ? chunk.getAttached(MARKS) : null;
    }

    public static boolean marked(BlockGetter world, BlockPos pos, BlockState state) {
        if (!hasAnyKnown() || state.isAir()) return false;
        // Vanilla also calls this during block cache bootstrap, before block tags are bound.
        // A saved entry already identifies the exact eligible state, so no tag check is needed.
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        BlockGetter access;
        if (world instanceof ServerLevel server) {
            if (!hasTrackedChunk(server, ChunkPos.pack(chunkX, chunkZ))) return false;
            access = server.getChunkSource().getChunkNow(chunkX, chunkZ);
        } else if (world instanceof CollisionGetter level) {
            if (!anyClientPassages && level instanceof Level clientLevel && clientLevel.isClientSide()) return false;
            access = level.getChunkForCollisions(chunkX, chunkZ);
        } else {
            access = world;
        }
        if (!(access instanceof ChunkAccess chunk)) return false;
        var marks = chunk.getAttached(MARKS);
        return marks != null && marks.get(pos.asLong()) == state;
    }

    /** Fast lookup for pathfinding and camera overlays without fetching BlockState unless pos is marked. */
    public static boolean isMarkedAt(BlockGetter world, BlockPos pos) {
        if (!hasAnyKnown()) return false;
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        BlockGetter access;
        if (world instanceof ServerLevel server) {
            if (!hasTrackedChunk(server, ChunkPos.pack(chunkX, chunkZ))) return false;
            access = server.getChunkSource().getChunkNow(chunkX, chunkZ);
        } else if (world instanceof CollisionGetter level) {
            if (!anyClientPassages && level instanceof Level clientLevel && clientLevel.isClientSide()) return false;
            access = level.getChunkForCollisions(chunkX, chunkZ);
        } else {
            access = world;
        }
        if (!(access instanceof ChunkAccess chunk)) return false;
        var marks = chunk.getAttached(MARKS);
        if (marks == null) return false;
        BlockState expected = marks.get(pos.asLong());
        return expected != null && chunk.getBlockState(pos) == expected;
    }

    public static void onReplacement(LevelChunk chunk, BlockPos pos, BlockState previous) {
        if (!(chunk.getLevel() instanceof ServerLevel server)) return;
        var marks = chunk.getAttached(MARKS);
        if (marks == null || marks.get(pos.asLong()) != previous) return;
        var copy = new Long2ObjectOpenHashMap<>(marks);
        copy.remove(pos.asLong());
        if (copy.isEmpty()) {
            chunk.removeAttached(MARKS);
            untrackServerChunk(server, chunk.getPos().pack());
        } else {
            chunk.setAttached(MARKS, Long2ObjectMaps.unmodifiable(copy));
        }
        chunk.markUnsaved();
    }

    static InteractionResult restore(Player player, Level level, BlockPos pos) {
        if (!hasAnyKnown() || player.isSpectator() || !level.mayInteract(player, pos)
            || !(level.getChunkForCollisions(pos.getX() >> 4, pos.getZ() >> 4) instanceof LevelChunk chunk)
            || !marked(chunk, pos, chunk.getBlockState(pos))) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            BlockState state = chunk.getBlockState(pos);
            onReplacement(chunk, pos, state);
            player.getInventory().placeItemBackInInventory(new ItemStack(StoneMimics.HIDE),
                net.minecraft.util.Prediction.SERVER_ONLY);
            server.playSound(null, pos, net.minecraft.sounds.SoundEvents.BRUSH_GRAVEL_COMPLETED,
                net.minecraft.sounds.SoundSource.BLOCKS, 0.78F, 0.92F);
            server.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                net.minecraft.core.particles.ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.5,
                pos.getZ() + 0.5, 20, 0.42, 0.42, 0.42, 0.085);
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean eligible(BlockState state, Level level, BlockPos pos) {
        return !state.hasBlockEntity() && !state.is(DENIED) && !state.is(Blocks.BEDROCK)
            && !state.isRandomlyTicking() && state.getFluidState().isEmpty()
            && state.getPistonPushReaction() == PushReaction.PUSH_PULL
            && state.getRenderShape() == RenderShape.MODEL && state.getDestroySpeed(level, pos) >= 0
            && (state.isSolidRender() || state.is(GLASS)) && net.minecraft.world.level.block.Block.isShapeFullBlock(
                state.getCollisionShape(level, pos, CollisionContext.empty()));
    }

    static boolean mark(LevelChunk chunk, BlockPos pos, BlockState state) {
        if (chunk.getBlockState(pos) != state || marked(chunk, pos, state) || !eligible(state, chunk.getLevel(), pos)) {
            return false;
        }
        var old = chunk.getAttached(MARKS);
        if (old != null && old.size() >= CAP) return false;
        var copy = old == null ? new Long2ObjectOpenHashMap<BlockState>() : new Long2ObjectOpenHashMap<>(old);
        copy.put(pos.asLong(), state);
        if (chunk.getLevel() instanceof ServerLevel server) {
            trackServerChunk(server, chunk.getPos().pack());
        } else {
            synchronized (CLIENT_CHUNKS) {
                CLIENT_CHUNKS.add(chunk.getPos().pack());
                var next = new LongOpenHashSet(clientPositions);
                next.add(pos.asLong());
                clientPositions = next;
                anyClientPassages = true;
            }
        }
        chunk.setAttached(MARKS, Long2ObjectMaps.unmodifiable(copy));
        chunk.markUnsaved();
        return true;
    }

    public static final class HideItem extends Item {
        public HideItem(Properties properties) { super(properties); }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            var level = context.getLevel();
            var pos = context.getClickedPos();
            var player = context.getPlayer();
            if (player == null || player.isSpectator() || !player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand())
                || !level.mayInteract(player, pos)) return InteractionResult.PASS;
            if (!(level.getChunkForCollisions(pos.getX() >> 4, pos.getZ() >> 4) instanceof LevelChunk chunk)) {
                return InteractionResult.PASS;
            }
            var state = chunk.getBlockState(pos);
            if (marked(chunk, pos, state) || !eligible(state, level, pos)) return InteractionResult.PASS;
            if (!level.isClientSide()) {
                if (!mark(chunk, pos, state)) return InteractionResult.FAIL;
                context.getItemInHand().consume(1, player);
                if (level instanceof ServerLevel server) {
                    server.playSound(null, pos, StoneMimics.BURROW, net.minecraft.sounds.SoundSource.BLOCKS, 0.65F, 1.0F);
                    server.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                        net.minecraft.core.particles.ParticleTypes.BLOCK, state), context.getClickLocation().x,
                        context.getClickLocation().y, context.getClickLocation().z, 14, 0.18, 0.18, 0.18, 0.06);
                }
            }
            return InteractionResult.SUCCESS;
        }
    }

    private record Entry(long pos, BlockState state) {}
}
