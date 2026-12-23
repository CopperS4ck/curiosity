package io.github.vanillaideas.weather;

import net.minecraft.core.BlockPos;
import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class FogMysteries {
    public static final List<Item> MYSTERY_ITEMS = List.of(
        Items.DIAMOND,
        Items.EMERALD,
        Items.REDSTONE,
        Items.QUARTZ,
        Items.SALMON_BUCKET,
        Items.GOLD_NUGGET,
        Items.SPIDER_EYE,
        Items.BONE,
        Items.CLOCK,
        Items.COMPASS,
        Items.FEATHER,
        Items.POISONOUS_POTATO,
        Items.AMETHYST_SHARD,
        Items.INK_SAC,
        Items.APPLE,
        Items.LEAD,
        Items.BOOK
    );

    private static final int TORCH_PLAYER_COOLDOWN_TICKS = 3600; // 3 minutes
    private static final int ITEM_PLAYER_COOLDOWN_TICKS = 12000; // 10 minutes
    private static final int GROUP_PROTECTION_RADIUS_SQ = 36 * 36;
    private static final int VIEW_CHECK_RADIUS_SQ = 32 * 32;
    private static final int SEARCH_ATTEMPTS = 8;

    private static final Direction[] DIRECTIONS = Direction.values();
    private static final AttachmentType<MysterySession> SESSION = AttachmentRegistry.create(VanillaIdeas.id("fog_mysteries_session"));

    private FogMysteries() {}

    static void onFogEnded(ServerLevel level) {
        MysterySession session = level.getAttached(SESSION);
        if (session != null) {
            session.activeFogId = Long.MIN_VALUE;
        }
    }

    static void pruneExpired(ServerLevel level, boolean fogActive) {
        MysterySession session = level.getAttached(SESSION);
        if (session == null) {
            return;
        }
        long now = level.getGameTime();
        session.players.values().removeIf(state -> state.nextEligibleTick <= now
            && state.nextItemTick <= now && state.nextTorchTick <= now
            && (!fogActive || state.lastItemFogId != session.activeFogId));
        if (!fogActive && session.players.isEmpty()) {
            level.removeAttached(SESSION);
        }
    }

    static void tick(ServerLevel level, long fogStart, FogConfig settings) {
        if (!settings.horror || settings.mysteryFrequency <= 0F) {
            return;
        }
        long gameTime = level.getGameTime();
        // Do not trigger physical mysteries during the initial fade-in (first 15 seconds).
        if (gameTime - fogStart < 300) {
            return;
        }
        MysterySession session = level.getAttachedOrCreate(SESSION, MysterySession::new);
        if (session.activeFogId != fogStart) {
            session.activeFogId = fogStart;
            session.nextAttemptTick = gameTime + scaledInterval(level.getRandom(), settings);
            return;
        }
        if (gameTime < session.nextAttemptTick) {
            return;
        }
        session.nextAttemptTick = gameTime + scaledInterval(level.getRandom(), settings);

        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) {
            return;
        }

        // Pick one eligible player without scanning the whole world.
        int startIdx = level.getRandom().nextInt(players.size());
        ServerPlayer chosen = null;
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer candidate = players.get((startIdx + i) % players.size());
            if (!candidate.isAlive() || candidate.isSpectator()) {
                continue;
            }
            PlayerMysteryState st = session.players.get(candidate.getUUID());
            if (st == null || gameTime >= st.nextEligibleTick) {
                chosen = candidate;
                break;
            }
        }
        if (chosen == null) {
            return;
        }

        PlayerMysteryState chosenState = session.players.computeIfAbsent(chosen.getUUID(), k -> new PlayerMysteryState());
        long perPlayerGap = scaledInterval(level.getRandom(), settings);
        chosenState.nextEligibleTick = gameTime + perPlayerGap;

        // Share group cooldown with nearby players in multiplayer so events do not double-fire.
        for (ServerPlayer other : players) {
            if (other != chosen && other.distanceToSqr(chosen) <= GROUP_PROTECTION_RADIUS_SQ) {
                PlayerMysteryState otherState = session.players.computeIfAbsent(other.getUUID(), k -> new PlayerMysteryState());
                if (otherState.nextEligibleTick < gameTime + perPlayerGap) {
                    otherState.nextEligibleTick = gameTime + perPlayerGap;
                }
            }
        }

        var random = level.getRandom();
        float itemChance = Math.clamp(settings.mysteryItemChance * settings.mysteryFrequency, 0F, 0.95F);
        float torchChance = Math.clamp(settings.redstoneTorchChance * settings.mysteryFrequency, 0F, 0.95F);

        boolean canItem = gameTime >= chosenState.nextItemTick && chosenState.lastItemFogId != fogStart;
        boolean canTorch = gameTime >= chosenState.nextTorchTick;

        if (canItem && random.nextFloat() < itemChance) {
            if (trySpawnMysteryItem(level, chosen) != null) {
                chosenState.nextItemTick = gameTime + ITEM_PLAYER_COOLDOWN_TICKS;
                chosenState.lastItemFogId = fogStart;
                return;
            }
        }

        if (canTorch && random.nextFloat() < torchChance) {
            if (tryPlaceMysteryTorch(level, chosen) != null) {
                chosenState.nextTorchTick = gameTime + TORCH_PLAYER_COOLDOWN_TICKS;
            }
        }
    }

    private static long scaledInterval(RandomSource random, FogConfig settings) {
        int minTicks = Math.max(200, Math.round(settings.mysteryMinIntervalSeconds * 20F / settings.mysteryFrequency));
        int maxTicks = Math.max(minTicks, Math.round(settings.mysteryMaxIntervalSeconds * 20F / settings.mysteryFrequency));
        return random.nextIntBetweenInclusive(minTicks, maxTicks);
    }

    @Nullable
    public static BlockPos tryPlaceMysteryTorch(ServerLevel level, ServerPlayer player) {
        BlockPos pos = findHiddenSurfaceSpot(level, player, 10, 22, true);
        if (pos == null) {
            return null;
        }
        BlockState torch = Blocks.REDSTONE_TORCH.defaultBlockState();
        if (!torch.canSurvive(level, pos)) {
            return null;
        }
        // Silently place block without player sound/particles.
        level.setBlock(pos, torch, Block.UPDATE_ALL);
        return pos;
    }

    @Nullable
    public static ItemEntity trySpawnMysteryItem(ServerLevel level, ServerPlayer player) {
        BlockPos pos = findHiddenSurfaceSpot(level, player, 8, 20, false);
        if (pos == null) {
            return null;
        }
        Item item = MYSTERY_ITEMS.get(level.getRandom().nextInt(MYSTERY_ITEMS.size()));
        ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.05, pos.getZ() + 0.5,
            new ItemStack(item, 1), 0.0, 0.0, 0.0);
        entity.setDefaultPickUpDelay();
        level.addFreshEntity(entity);
        return entity;
    }

    @Nullable
    private static BlockPos findHiddenSurfaceSpot(ServerLevel level, ServerPlayer player,
                                                  int minDist, int maxDist, boolean checkRedstoneSafety) {
        RandomSource random = level.getRandom();
        Vec3 look = player.getLookAngle();
        double baseYaw = Math.atan2(-look.x, look.z);
        var pos = new BlockPos.MutableBlockPos();
        var below = new BlockPos.MutableBlockPos();
        var neighbor = new BlockPos.MutableBlockPos();
        int playerY = Mth.floor(player.getY());

        for (int attempt = 0; attempt < SEARCH_ATTEMPTS; attempt++) {
            // Pick an angle strictly behind or to the far side of the player (>= 100 degrees from look direction).
            double offsetAngle = Math.PI + (random.nextDouble() * 2.0 - 1.0) * (Math.PI * 0.42);
            double angle = baseYaw + offsetAngle;
            double dist = minDist + random.nextDouble() * (maxDist - minDist);

            int x = Mth.floor(player.getX() - Math.sin(angle) * dist);
            int z = Mth.floor(player.getZ() + Math.cos(angle) * dist);
            int chunkX = x >> 4;
            int chunkZ = z >> 4;

            // Never trigger chunk loading/generation.
            var chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null || !level.getWorldBorder().isWithinBounds(x, z)) {
                continue;
            }

            int surfaceY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
            if (Math.abs(surfaceY - playerY) <= 10) {
                pos.set(x, surfaceY, z);
            } else {
                // Player might be under a roof/trees; probe a compact vertical band around player Y.
                boolean foundY = false;
                for (int dy = 4; dy >= -4; dy--) {
                    pos.set(x, playerY + dy, z);
                    below.set(x, playerY + dy - 1, z);
                    if (chunk.getBlockState(pos).isAir() && chunk.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
                        foundY = true;
                        break;
                    }
                }
                if (!foundY) {
                    continue;
                }
            }

            BlockState targetState = chunk.getBlockState(pos);
            if (!targetState.isAir()) {
                continue;
            }
            below.set(pos.getX(), pos.getY() - 1, pos.getZ());
            BlockState belowState = chunk.getBlockState(below);
            if (!belowState.isFaceSturdy(level, below, Direction.UP)) {
                continue;
            }
            if (checkRedstoneSafety && !isSafeForRedstoneTorch(level, pos, below, belowState, neighbor)) {
                continue;
            }
            if (!isOutsidePlayersSight(level, pos)) {
                continue;
            }
            return pos.immutable();
        }
        return null;
    }

    private static boolean isSafeForRedstoneTorch(ServerLevel level, BlockPos pos, BlockPos below,
                                                    BlockState belowState, BlockPos.MutableBlockPos neighbor) {
        if (isSensitiveBlock(belowState)) {
            return false;
        }
        for (Direction dir : DIRECTIONS) {
            neighbor.setWithOffset(pos, dir);
            if (!level.hasChunkAt(neighbor) || isSensitiveBlock(level.getBlockState(neighbor))) {
                return false;
            }
            if (dir.getAxis().isHorizontal()) {
                neighbor.setWithOffset(below, dir);
                if (!level.hasChunkAt(neighbor) || isSensitiveBlock(level.getBlockState(neighbor))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isSensitiveBlock(BlockState state) {
        if (state.isAir()) {
            return false;
        }
        return state.is(BlockTags.DOORS)
            || state.is(BlockTags.TRAPDOORS)
            || state.is(BlockTags.RAILS)
            || state.is(Blocks.REDSTONE_WIRE)
            || state.is(Blocks.REPEATER)
            || state.is(Blocks.COMPARATOR)
            || state.is(Blocks.TNT)
            || state.is(Blocks.OBSERVER)
            || state.is(Blocks.PISTON)
            || state.is(Blocks.STICKY_PISTON)
            || state.is(Blocks.DISPENSER)
            || state.is(Blocks.DROPPER)
            || state.is(Blocks.HOPPER)
            || state.is(Blocks.REDSTONE_LAMP)
            || state.is(Blocks.DAYLIGHT_DETECTOR)
            || state.is(Blocks.SCULK_SENSOR)
            || state.is(Blocks.CALIBRATED_SCULK_SENSOR);
    }

    private static boolean isOutsidePlayersSight(ServerLevel level, BlockPos pos) {
        Vec3 target = Vec3.atCenterOf(pos);
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || !player.isAlive()) {
                continue;
            }
            Vec3 eye = player.getEyePosition();
            double distSq = eye.distanceToSqr(target);
            if (distSq > VIEW_CHECK_RADIUS_SQ) {
                continue;
            }
            if (distSq < 9.0) {
                return false;
            }
            Vec3 toTarget = target.subtract(eye).normalize();
            if (player.getLookAngle().dot(toTarget) > 0.15) {
                return false;
            }
        }
        return true;
    }

    private static final class MysterySession {
        final Map<UUID, PlayerMysteryState> players = new HashMap<>();
        long nextAttemptTick;
        long activeFogId = Long.MIN_VALUE;
    }

    private static final class PlayerMysteryState {
        long nextEligibleTick;
        long nextTorchTick;
        long nextItemTick;
        long lastItemFogId = Long.MIN_VALUE;
    }
}
