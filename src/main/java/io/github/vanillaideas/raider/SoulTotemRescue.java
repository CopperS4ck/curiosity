package io.github.vanillaideas.raider;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

public final class SoulTotemRescue {
    public record RescuePayload() implements CustomPacketPayload {
        public static final Type<RescuePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("vanilla_ideas", "soul_totem_rescue"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RescuePayload> CODEC = StreamCodec.unit(new RescuePayload());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final Map<ServerPlayer, SafeGround> SAFE_GROUND = new WeakHashMap<>();

    private SoulTotemRescue() {}

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(RescuePayload.TYPE, RescuePayload.CODEC);
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) ->
            !(entity instanceof ServerPlayer player && source.is(DamageTypes.FELL_OUT_OF_WORLD) && rescue(player)));
        ServerTickEvents.START_LEVEL_TICK.register(level -> {
            if (!IdeasConfig.enabled(Feature.VOID_RESCUE)) return;
            for (ServerPlayer player : level.players()) {
                if ((player.tickCount & 7) != 0 || !player.onGround()
                    || !player.isAlive() || player.isCreative() || player.isSpectator()
                    || !player.getOffhandItem().is(RaiderContent.SOUL_AMULET)) {
                    continue;
                }
                BlockPos feet = player.blockPosition();
                SafeGround prior = SAFE_GROUND.get(player);
                if (prior == null || !prior.dimension().equals(level.dimension()) || !prior.feet().equals(feet)) {
                    SAFE_GROUND.put(player, new SafeGround(level.dimension(), feet));
                }
            }
        });
    }

    private static boolean rescue(ServerPlayer player) {
        var stack = player.getOffhandItem();
        if (!IdeasConfig.enabled(Feature.VOID_RESCUE) || !stack.is(RaiderContent.SOUL_AMULET) || player.isSpectator()) {
            return false;
        }

        ServerLevel level = player.level();
        SafeGround lastGround = SAFE_GROUND.get(player);
        BlockPos landing = lastGround != null && lastGround.dimension().equals(level.dimension())
            && isSafeLanding(level, lastGround.feet()) ? lastGround.feet() : findLanding(level, player.blockPosition(),
                lastGround != null && lastGround.dimension().equals(level.dimension()) ? lastGround.feet().getY() : null);
        if (landing == null || !player.teleportTo(level, landing.getX() + 0.5, landing.getY() + 3.0,
                landing.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), true)) {
            return false;
        }
        stack.shrink(1);
        player.getInventory().setChanged();
        player.setHealth(1.0F);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.setOnGround(false);
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100, 0, true, false));
        level.playSound(null, landing, SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.8F, 1.0F);
        level.playSound(null, landing, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0F, 1.0F);
        level.sendParticles(ParticleTypes.SOUL, player.getX(), player.getY(0.35), player.getZ(),
            18, 0.30, 0.35, 0.30, 0.045);
        if (ServerPlayNetworking.canSend(player, RescuePayload.TYPE)) {
            ServerPlayNetworking.send(player, new RescuePayload());
        }
        return true;
    }

    private static BlockPos findLanding(ServerLevel level, BlockPos center, Integer preferredY) {
        var columns = new ArrayList<LandingColumn>();
        for (BlockPos column : BlockPos.spiralAround(center, 8, Direction.EAST, Direction.SOUTH)) {
            var chunk = level.getChunkSource().getChunkNow(column.getX() >> 4, column.getZ() >> 4);
            if (chunk != null && level.getWorldBorder().isWithinBounds(column.getX() + 0.5, column.getZ() + 0.5)) {
                columns.add(new LandingColumn(chunk, column.immutable()));
            }
        }
        int minY = level.getMinY() + 1;
        int maxY = level.getMaxY() - 5;
        int budget = 8192;
        if (preferredY != null) {
            for (int step = 0; step <= 24; step++) {
                int offset = (step + 1) / 2;
                int y = preferredY + (step % 2 == 0 ? offset : -offset);
                if (y < minY || y > maxY) {
                    continue;
                }
                for (LandingColumn column : columns) {
                    if (budget-- == 0) {
                        return null;
                    }
                    var feet = column.pos().atY(y);
                    if (hasSafeFloorAndClearance(level, column.chunk(), feet)) {
                        return feet;
                    }
                }
            }
        }
        for (LandingColumn column : columns) {
            int surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                column.pos().getX(), column.pos().getZ());
            for (int y = Math.min(maxY, surface); y >= Math.max(minY, surface - 16); y--) {
                if (budget-- == 0) {
                    return null;
                }
                var feet = column.pos().atY(y);
                if (hasSafeFloorAndClearance(level, column.chunk(), feet)) {
                    return feet;
                }
            }
        }
        return null;
    }

    private record LandingColumn(LevelChunk chunk, BlockPos pos) {}

    private static boolean isSafeLanding(ServerLevel level, BlockPos feet) {
        var chunk = level.getChunkSource().getChunkNow(feet.getX() >> 4, feet.getZ() >> 4);
        if (chunk == null || feet.getY() <= level.getMinY() || feet.getY() + 4 >= level.getMaxY()
            || !level.getWorldBorder().isWithinBounds(feet.getX() + 0.5, feet.getZ() + 0.5)) {
            return false;
        }
        return hasSafeFloorAndClearance(level, chunk, feet);
    }

    private static boolean hasSafeFloorAndClearance(ServerLevel level, LevelChunk chunk, BlockPos feet) {
        BlockPos below = feet.below();
        var floor = chunk.getBlockState(below);
        return floor.isFaceSturdy(level, below, Direction.UP) && floor.getFluidState().isEmpty()
            && !floor.is(Blocks.MAGMA_BLOCK) && !floor.is(Blocks.CACTUS)
            && chunk.getBlockState(feet).isAir() && chunk.getBlockState(feet.above()).isAir()
            && chunk.getBlockState(feet.above(2)).isAir() && chunk.getBlockState(feet.above(3)).isAir()
            && chunk.getBlockState(feet.above(4)).isAir();
    }

    private record SafeGround(ResourceKey<Level> dimension, BlockPos feet) {}
}
