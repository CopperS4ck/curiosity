package io.github.vanillaideas.weather;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import io.github.vanillaideas.moon.BloodMoon;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.TimeArgument;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntityTypes;

public final class FogWeather {
    public static final int FADE_TICKS = 300;
    private static final AttachmentType<Period> STATE = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("fog_weather"), Period.CODEC);
    private static volatile boolean overworldFogActive;

    private FogWeather() {}

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Visual.TYPE, Visual.CODEC);
        ServerLevelEvents.LOAD.register((server, level) -> {
            if (level.dimension() == Level.OVERWORLD) {
                overworldFogActive = level.hasAttached(STATE);
            }
        });
        ServerLevelEvents.UNLOAD.register((server, level) -> {
            if (level.dimension() == Level.OVERWORLD) {
                overworldFogActive = false;
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> overworldFogActive = false);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sync(handler.player));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> sync(player));
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> {
            // Weather already has the vanilla gamemaster requirement.
            dispatcher.register(Commands.literal("weather").requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)))
                .then(Commands.literal("fog")
                .executes(command -> commandFog(command.getSource(), 0))
                .then(Commands.argument("duration", TimeArgument.time(1)).executes(command ->
                    commandFog(command.getSource(), commandDuration(command))))));
        });
    }

    private static int commandDuration(CommandContext<CommandSourceStack> context) {
        // Reuse vanilla units and suggestions. A bare number for fog is in seconds.
        var range = context.getNodes().getLast().getRange();
        String argument = range.get(context.getInput());
        char suffix = argument.charAt(argument.length() - 1);
        if (suffix == 't' || suffix == 's' || suffix == 'd') {
            return IntegerArgumentType.getInteger(context, "duration");
        }
        return (int) Math.min(Integer.MAX_VALUE, Math.round(Double.parseDouble(argument) * 20));
    }

    private static int commandFog(CommandSourceStack source, int duration) {
        var server = source.getServer();
        var level = server.overworld();
        if (!IdeasConfig.enabled(Feature.FOG)) {
            source.sendFailure(Component.translatable("config.vanilla_ideas.feature_disabled"));
            return 0;
        }
        if (BloodMoon.moon(level) != BloodMoon.Moon.NORMAL) {
            source.sendFailure(message("unavailable"));
            return 0;
        }
        int ticks = duration == 0 ? randomDuration(level) : duration;
        server.setWeatherParameters(ticks, 0, false, false);
        start(level, ticks);
        return 1;
    }

    public static boolean active(ServerLevel level) {
        return overworldFogActive && level.dimension() == Level.OVERWORLD;
    }

    public static boolean affectsDetection(Mob mob) {
        if (!overworldFogActive) {
            return false;
        }
        var type = mob.getType();
        return IdeasConfig.enabled(Feature.FOG_DETECTION) && (type == EntityTypes.ZOMBIE || type == EntityTypes.SKELETON || type == EntityTypes.SPIDER)
            && mob.level() instanceof ServerLevel level && active(level);
    }

    public static void beforeWeatherTick(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD) {
            return;
        }
        var weather = level.getWeatherData();
        if (!overworldFogActive) {
            if (level.getGameTime() % 1200 == 0) {
                FogMysteries.pruneExpired(level, false);
            }
            if (!IdeasConfig.enabled(Feature.FOG)) {
                return;
            }
            // Decide only when a natural clear period is about to turn into rain.
            if (weather.getClearWeatherTime() == 0 && weather.getRainTime() == 1
                && level.getGameRules().get(GameRules.ADVANCE_WEATHER)) {
                var settings = IdeasConfig.server().fog;
                if (settings.chance > 0 && clearAndAvailable(level) && level.getRandom().nextDouble() < settings.chance) {
                    start(level, randomDuration(level));
                }
            }
            return;
        }
        var current = level.getAttached(STATE);
        if (current == null) {
            overworldFogActive = false;
            return;
        }
        if (!IdeasConfig.enabled(Feature.FOG)) {
            end(level);
            return;
        }
        var settings = IdeasConfig.server().fog;
        if (level.getGameTime() % 1200 == 0) {
            FogMysteries.pruneExpired(level, true);
        }
        long remaining = current.end() - level.getGameTime();
        if (remaining <= 0 || weather.isRaining() || BloodMoon.moon(level) != BloodMoon.Moon.NORMAL) {
            end(level);
        } else {
            if (weather.getClearWeatherTime() == 0) {
                weather.setClearWeatherTime((int) remaining);
            }
            FogMysteries.tick(level, current.start(), settings);
        }
    }

    public static void end(ServerLevel level) {
        if (!active(level)) {
            return;
        }
        level.removeAttached(STATE);
        overworldFogActive = false;
        var weather = level.getWeatherData();
        weather.setClearWeatherTime(0);
        weather.setRainTime(0);
        weather.setThunderTime(0);
        FogMysteries.onFogEnded(level);
        broadcast(level);
    }

    private static boolean clearAndAvailable(ServerLevel level) {
        return BloodMoon.moon(level) == BloodMoon.Moon.NORMAL && !level.getWeatherData().isRaining()
            && level.getRainLevel(1F) == 0 && !level.isThundering();
    }

    private static int randomDuration(ServerLevel level) {
        var settings = IdeasConfig.server().fog;
        return level.getRandom().nextIntBetweenInclusive(settings.minimumSeconds, settings.maximumSeconds) * 20;
    }

    private static void start(ServerLevel level, int ticks) {
        long now = level.getGameTime();
        level.setAttached(STATE, new Period(now, now + ticks));
        overworldFogActive = true;
        level.getWeatherData().setClearWeatherTime(ticks);
        broadcast(level);
    }

    private static void broadcast(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            sync(player);
        }
    }

    public static void refreshConfig(ServerLevel level) {
        if (!IdeasConfig.enabled(Feature.FOG)) end(level);
        else if (active(level)) broadcast(level);
    }

    private static void sync(ServerPlayer player) {
        var settings = IdeasConfig.server().fog;
        if (!ServerPlayNetworking.canSend(player, Visual.TYPE)) {
            return;
        }
        var level = player.level();
        Period fog = active(level) ? level.getAttached(STATE) : null;
        ServerPlayNetworking.send(player, fog == null ? Visual.OFF : new Visual(fog.start(),
            (int) (level.getGameTime() - fog.start()), (int) (fog.end() - level.getGameTime()),
            settings.density, settings.ambientVolume, settings.horror ? settings.shadowChance : 0, settings.horror,
            settings.horror ? settings.mysteryFrequency : 0F,
            settings.footstepsChance, settings.breathingChance, settings.mysteriousSoundChance,
            settings.footprintTrailChance, settings.mysteryMinIntervalSeconds, settings.mysteryMaxIntervalSeconds));
    }

    private static Component message(String key) {
        return Component.translatable("commands.vanilla_ideas.fog." + key);
    }

    private record Period(long start, long end) {
        static final Codec<Period> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("start").forGetter(Period::start),
            Codec.LONG.fieldOf("end").forGetter(Period::end)).apply(i, Period::new));
    }

    public record Visual(long id, int elapsed, int remaining, float density, float volume,
                         float shadowChance, boolean horror,
                         float mysteryFrequency, float footstepsChance, float breathingChance,
                         float mysteriousSoundChance, float footprintTrailChance,
                         int mysteryMinIntervalSeconds, int mysteryMaxIntervalSeconds) implements CustomPacketPayload {
        private static final Visual OFF = new Visual(0, 0, 0, 1, 0, 0, false, 0, 0, 0, 0, 0, 45, 110);
        public static final Type<Visual> TYPE = new Type<>(VanillaIdeas.id("fog_weather"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Visual> CODEC = StreamCodec.of((buf, v) -> {
            buf.writeLong(v.id);
            buf.writeVarInt(v.elapsed);
            buf.writeVarInt(v.remaining);
            buf.writeFloat(v.density);
            buf.writeFloat(v.volume);
            buf.writeFloat(v.shadowChance);
            buf.writeBoolean(v.horror);
            buf.writeFloat(v.mysteryFrequency);
            buf.writeFloat(v.footstepsChance);
            buf.writeFloat(v.breathingChance);
            buf.writeFloat(v.mysteriousSoundChance);
            buf.writeFloat(v.footprintTrailChance);
            buf.writeVarInt(v.mysteryMinIntervalSeconds);
            buf.writeVarInt(v.mysteryMaxIntervalSeconds);
        }, b -> new Visual(b.readLong(), b.readVarInt(), b.readVarInt(), b.readFloat(), b.readFloat(), b.readFloat(), b.readBoolean(),
            b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readVarInt(), b.readVarInt()));

        @Override public Type<Visual> type() { return TYPE; }
    }
}
