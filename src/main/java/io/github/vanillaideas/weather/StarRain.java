package io.github.vanillaideas.weather;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public final class StarRain {
    public static final int FALL_TICKS = 34;
    private static final AttachmentType<Schedule> SCHEDULE = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("star_rain_schedule"), Schedule.CODEC);
    private static final AttachmentType<List<Impact>> IMPACTS = AttachmentRegistry.create(VanillaIdeas.id("star_rain_impacts"));
    private static final int MAX_ACTIVE_IMPACTS = 4;
    private static final DustParticleOptions LAND_DUST = new DustParticleOptions(0xDCC4FF, 1.4F);

    private StarRain() {}

    public static void register() {
        Levethite.register();
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("weather").requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)))
                .then(Commands.literal("star_rain").executes(context -> {
                    var source = context.getSource();
                    ServerLevel end = source.getServer().getLevel(Level.END);
                    if (end == null || !IdeasConfig.enabled(Feature.STAR_RAIN)) {
                        source.sendFailure(Component.translatable("commands.vanilla_ideas.star_rain.unavailable"));
                        return 0;
                    }
                    start(end, end.getGameTime());
                    source.sendSuccess(() -> Component.translatable("commands.vanilla_ideas.star_rain.started"), true);
                    return 1;
                }))));
        PayloadTypeRegistry.clientboundPlay().register(Weather.TYPE, Weather.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FallingStar.TYPE, FallingStar.CODEC);
        ServerTickEvents.END_LEVEL_TICK.register(StarRain::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sync(handler.player, handler.player.level()));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> sync(player, to));
    }

    private static void tick(ServerLevel level) {
        if (level.dimension() != Level.END) return;
        var schedule = level.getAttached(SCHEDULE);
        long now = level.getGameTime();
        if (!IdeasConfig.enabled(Feature.STAR_RAIN)) {
            if (schedule != null && schedule.ends > 0) stop(level, now);
            return;
        }
        if (schedule == null) {
            level.setAttached(SCHEDULE, idle(level, now));
            return;
        }
        if (schedule.ends == 0) {
            if (now >= schedule.next && !level.players().isEmpty()) {
                start(level, now);
            }
            return;
        }
        if (now >= schedule.ends) {
            stop(level, now);
            return;
        }
        List<Impact> impacts = level.getAttached(IMPACTS);
        if (impacts != null && !impacts.isEmpty()) {
            List<Impact> remaining = null;
            boolean landedAny = false;
            for (int i = 0; i < impacts.size(); i++) {
                Impact impact = impacts.get(i);
                if (now >= impact.when) {
                    landedAny = true;
                    land(level, impact.position);
                } else {
                    if (remaining == null) {
                        remaining = new ArrayList<>(impacts.size());
                    }
                    remaining.add(impact);
                }
            }
            if (landedAny) {
                if (remaining == null || remaining.isEmpty()) {
                    level.removeAttached(IMPACTS);
                } else {
                    level.setAttached(IMPACTS, List.copyOf(remaining));
                }
                impacts = remaining;
            }
        }
        if (now >= schedule.next) {
            var random = level.getRandom();
            level.setAttached(SCHEDULE, new Schedule(schedule.ends, now + random.nextIntBetweenInclusive(210, 360)));
            int activeCount = impacts == null ? 0 : impacts.size();
            if (activeCount < MAX_ACTIVE_IMPACTS
                && schedule.ends - now > FALL_TICKS && !level.players().isEmpty()
                && (IdeasConfig.server().starRainFallChance == 100 || random.nextInt(100) < IdeasConfig.server().starRainFallChance)) {
                var target = findImpact(level);
                if (target != null) {
                    long landingTick = now + FALL_TICKS;
                    List<Impact> updated = new ArrayList<>(activeCount + 1);
                    if (impacts != null) {
                        updated.addAll(impacts);
                    }
                    updated.add(new Impact(target, landingTick));
                    level.setAttached(IMPACTS, List.copyOf(updated));
                    FallingStar packet = new FallingStar(target, landingTick);
                    for (var player : PlayerLookup.around(level, Vec3.atCenterOf(target), 96)) {
                        if (ServerPlayNetworking.canSend(player, FallingStar.TYPE)) {
                            ServerPlayNetworking.send(player, packet);
                        }
                    }
                }
            }
        }
    }

    private static BlockPos findImpact(ServerLevel level) {
        var random = level.getRandom();
        var players = level.players();
        var player = players.get(random.nextInt(players.size()));
        if (player.isSpectator()) return null;
        var pos = new BlockPos.MutableBlockPos();
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            int distance = random.nextIntBetweenInclusive(8, 24);
            int x = Mth.floor(player.getX() + Math.cos(angle) * distance);
            int z = Mth.floor(player.getZ() + Math.sin(angle) * distance);
            if (!level.hasChunk(x >> 4, z >> 4) || !level.getWorldBorder().isWithinBounds(x, z)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y <= level.getMinY() || y >= level.getMaxY() || Math.abs(y - player.getY()) > 60) continue;
            pos.set(x, y, z);
            if (validLanding(level, pos)) return pos.immutable();
        }
        return null;
    }

    private static boolean validLanding(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.getBlockState(pos).isAir()) return false;
        BlockPos floor = pos.below();
        return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    private static void land(ServerLevel level, BlockPos pos) {
        if (!validLanding(level, pos)) return;
        double x = pos.getX() + 0.5;
        double y = pos.getY() + 0.15;
        double z = pos.getZ() + 0.5;
        var stack = new ItemStack(Levethite.ITEM, level.getRandom().nextIntBetweenInclusive(2, 4));
        var drop = new ItemEntity(level, x, y, z, stack);
        drop.setDefaultPickUpDelay();
        if (!level.addFreshEntity(drop)) return;
        level.playSound(null, x, y, z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 2.0F, 1.10F);
        level.playSound(null, x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.8F, 1.52F);
        SoundEvents.AMETHYST_CLUSTER.breakSound().ifPresent(s ->
            level.playSound(null, x, y, z, s.value(), SoundSource.BLOCKS, 1.3F, 0.92F));
        level.sendParticles(ParticleTypes.END_ROD, x, y, z, 18, 0.45, 0.35, 0.45, 0.06);
        level.sendParticles(ParticleTypes.FIREWORK, x, y, z, 10, 0.35, 0.25, 0.35, 0.08);
        level.sendParticles(LAND_DUST, x, y, z, 14, 0.50, 0.22, 0.50, 0.03);
    }

    private static Schedule idle(ServerLevel level, long now) {
        var config = IdeasConfig.server();
        return new Schedule(0, now + level.getRandom().nextIntBetweenInclusive(
            config.starRainMinDays * 24000, config.starRainMaxDays * 24000));
    }

    private static void start(ServerLevel level, long now) {
        var schedule = level.getAttached(SCHEDULE);
        if (schedule != null && schedule.ends > now) return;
        var random = level.getRandom();
        level.setAttached(SCHEDULE, new Schedule(now + random.nextIntBetweenInclusive(1400, 2400),
            now + random.nextIntBetweenInclusive(110, 210)));
        broadcast(level);
    }

    private static void stop(ServerLevel level, long now) {
        level.removeAttached(IMPACTS);
        level.setAttached(SCHEDULE, idle(level, now));
        broadcast(level);
    }

    private static void broadcast(ServerLevel level) {
        for (var player : level.players()) sync(player, level);
    }

    private static void sync(ServerPlayer player, ServerLevel level) {
        if (!ServerPlayNetworking.canSend(player, Weather.TYPE)) return;
        var schedule = level.dimension() == Level.END && IdeasConfig.enabled(Feature.STAR_RAIN)
            ? level.getAttached(SCHEDULE) : null;
        ServerPlayNetworking.send(player, new Weather(schedule != null && schedule.ends > level.getGameTime() ? schedule.ends : 0));
    }

    private record Schedule(long ends, long next) {
        static final Codec<Schedule> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("ends").forGetter(Schedule::ends),
            Codec.LONG.fieldOf("next").forGetter(Schedule::next)
        ).apply(instance, Schedule::new));
    }

    private record Impact(BlockPos position, long when) {}

    public record Weather(long ends) implements CustomPacketPayload {
        public static final Type<Weather> TYPE = new Type<>(VanillaIdeas.id("star_rain_weather"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Weather> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_LONG, Weather::ends, Weather::new);
        @Override public Type<Weather> type() { return TYPE; }
    }

    public record FallingStar(BlockPos position, long when) implements CustomPacketPayload {
        public static final Type<FallingStar> TYPE = new Type<>(VanillaIdeas.id("falling_star"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FallingStar> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, FallingStar::position, ByteBufCodecs.VAR_LONG,
                FallingStar::when, FallingStar::new);
        @Override public Type<FallingStar> type() { return TYPE; }
    }
}
