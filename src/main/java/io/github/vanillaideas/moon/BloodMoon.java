package io.github.vanillaideas.moon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import java.util.function.DoubleSupplier;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.clock.ClockTimeMarkers;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.level.Level;

@SuppressWarnings("UnstableApiUsage")
public final class BloodMoon {
    private static final long DAY_LENGTH = 24000;
    private static volatile Moon overworldMoon = Moon.NORMAL;
    private static final State INITIAL = new State(Long.MIN_VALUE, Long.MIN_VALUE, 0L);
    private static final AttachmentType<State> STATE = AttachmentRegistry.createPersistent(VanillaIdeas.id("blood_moon"), State.CODEC);

    static final AttachmentType<Long> WOLF_EVENT = AttachmentRegistry.createPersistent(VanillaIdeas.id("blood_moon_wolf"), Codec.LONG);

    private BloodMoon() {}

    public static void register() {
        BloodMoonMobs.register();
        BloodMoonEscorts.register();
        ScarletLights.register();
        BloodMoonEffects.register();
        PayloadTypeRegistry.clientboundPlay().register(VisualState.TYPE, VisualState.CODEC);
        ServerTickEvents.START_LEVEL_TICK.register(BloodMoon::tick);
        ServerLevelEvents.LOAD.register((server, level) -> {
            if (level.dimension() == Level.OVERWORLD) {
                overworldMoon = state(level).moon;
            }
        });
        ServerLevelEvents.UNLOAD.register((server, level) -> {
            if (level.dimension() == Level.OVERWORLD) {
                overworldMoon = Moon.NORMAL;
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> overworldMoon = Moon.NORMAL);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sync(handler.player));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> sync(player));
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) ->
        {
            registerCommand(dispatcher, "scarletmoon", Moon.BLOOD_MOON);
            registerCommand(dispatcher, "azuremoon", Moon.AZURE_MOON);
        });
    }

    private static void registerCommand(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher,
            String commandName, Moon moon) {
            String key = "commands.vanilla_ideas." + moon.key + ".";
            dispatcher.register(Commands.literal(commandName).requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)))
                .then(Commands.literal("start").executes(command -> {
                    var level = command.getSource().getServer().overworld();
                    if (!enabled(moon)) {
                        command.getSource().sendFailure(Component.translatable("config.vanilla_ideas.feature_disabled"));
                        return 0;
                    }
                    if (!nighttime(level.getOverworldClockTime())) {
                        level.clockManager().moveToTimeMarker(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), ClockTimeMarkers.NIGHT);
                    }
                    if (moon(level) != moon) {
                        // Manual restarts in the same tick must not reuse grants on unloaded mobs.
                        long event = level.getRandom().nextLong() | Long.MIN_VALUE;
                        change(level, state(level).start(level.getOverworldClockTime(), event, moon), true);
                    }
                    command.getSource().sendSuccess(() -> Component.translatable(key + "started"), true);
                    return 1;
                }))
                .then(Commands.literal("stop").executes(command -> {
                    var level = command.getSource().getServer().overworld();
                    if (moon(level) == moon) {
                        change(level, state(level).stop(), false);
                    }
                    command.getSource().sendSuccess(() -> Component.translatable(key + "stopped"), true);
                    return 1;
                })));
    }

    private static void tick(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD) {
            return;
        }
        if (overworldMoon == Moon.NORMAL && (level.getGameTime() % 20L) != 0L) {
            return;
        }
        var before = state(level);
        overworldMoon = before.moon;
        if (!enabled(before.moon)) {
            change(level, before.stop(), false);
            before = state(level);
        }
        long time = level.getOverworldClockTime();
        if (before.eventId == 0 && (!nighttime(time) || day(time) <= before.lastNight)) {
            return;
        }
        var settings = BloodMoonConfig.get();
        var after = before.advance(time, level.getGameTime() + 1,
            enabled(Moon.BLOOD_MOON) ? settings.nightChance : 0,
            enabled(Moon.AZURE_MOON) ? settings.azureChance : 0,
            level.getRandom()::nextDouble, IdeasConfig.enabled(Feature.MOON_RITUALS));
        if (after != before) {
            change(level, after, before.eventId != after.eventId && after.eventId != 0);
        }

        if (after.moon == Moon.AZURE_MOON && level.getGameTime() % 50 == 0) {
            AzureMoon.refreshPlayers(level);
        }
        if (after.moon == Moon.BLOOD_MOON && settings.ambientSounds && level.getGameTime() % 600 == 0
            && !level.players().isEmpty() && level.getRandom().nextInt(3) == 0) {
            var player = level.players().get(level.getRandom().nextInt(level.players().size()));
            double angle = level.getRandom().nextDouble() * 2 * Math.PI;
            level.registryAccess().lookupOrThrow(Registries.WOLF_SOUND_VARIANT).getOrThrow(WolfSoundVariants.CLASSIC).value().adultSounds().whineSound()
                .ifPresent(sound -> player.connection.send(new ClientboundSoundPacket(sound,
                    SoundSource.AMBIENT, player.getX() + 24 * Math.cos(angle), player.getY(),
                    player.getZ() + 24 * Math.sin(angle), 1.8F, 0.75F, level.getRandom().nextLong())));
        }
    }

    private static State state(ServerLevel level) {
        return level.getAttachedOrElse(STATE, INITIAL);
    }

    static MoonRitual.Result reserve(ServerLevel level, Moon moon) {
        var state = state(level);
        var result = state.ritual.check(level.getOverworldClockTime());
        if (result == MoonRitual.Result.SUCCESS) {
            // Reserve before consuming the offering. All ritual contacts run on the server thread.
            level.setAttached(STATE, state.withRitual(new Ritual(moon.key, IdeasConfig.server().ritualCooldownNights)));
        }
        return result;
    }

    private static void change(ServerLevel level, State next, boolean announce) {
        var previous = state(level);
        level.setAttached(STATE, next);
        if (level.dimension() == Level.OVERWORLD) {
            overworldMoon = next.moon;
        }
        if (previous.eventId == next.eventId) {
            return;
        }
        if (next.moon != Moon.NORMAL) {
            io.github.vanillaideas.weather.FogWeather.end(level);
        }
        BloodMoonEffects.endPreviousEvent(level, next.moon == Moon.BLOOD_MOON ? next.eventId : 0);
        if (next.moon == Moon.BLOOD_MOON) BloodMoonEffects.startRage(level, next.eventId);
        Component message = announce ? next.moon.notice("rise")
            : next.moon == Moon.NORMAL && previous.moon != Moon.NORMAL ? previous.moon.notice("end") : null;
        for (ServerPlayer player : level.players()) {
            sync(player);
            if (message != null) player.sendOverlayMessage(message);
            if (announce && next.moon == Moon.BLOOD_MOON && BloodMoonConfig.get().ambientSounds) {
                player.connection.send(new ClientboundSoundPacket(SoundEvents.AMBIENT_CAVE,
                    SoundSource.AMBIENT, player.getX(), player.getY(), player.getZ(), 0.4F, 0.76F, level.getRandom().nextLong()));
            }
        }
    }

    public static boolean enabled(Moon moon) {
        return switch (moon) {
            case NORMAL -> true;
            case BLOOD_MOON -> IdeasConfig.enabled(Feature.SCARLET_MOON);
            case AZURE_MOON -> IdeasConfig.enabled(Feature.AZURE_MOON);
        };
    }

    public static void refreshConfig(ServerLevel level) {
        var current = state(level);
        if (!enabled(current.moon)) {
            change(level, current.stop(), false);
            return;
        }
        if (current.moon == Moon.BLOOD_MOON && BloodMoonConfig.get().rageChance == 0F) {
            BloodMoonEffects.disableRage(level);
        }
        if (current.moon != Moon.NORMAL) {
            for (var player : level.players()) sync(player);
        }
    }

    private static void sync(ServerPlayer player) {
        Moon moon = moon(player.level());
        awardFirstMoon(player, moon);
        var settings = BloodMoonConfig.get();
        if (ServerPlayNetworking.canSend(player, VisualState.TYPE)) {
            ServerPlayNetworking.send(player, moon == Moon.AZURE_MOON
                ? new VisualState(moon, settings.azureLighting, settings.azureWater, settings.azureRain)
                : new VisualState(moon, settings.lighting, settings.water, settings.rain));
        }
    }

    private static void awardFirstMoon(ServerPlayer player, Moon moon) {
        if (moon == Moon.NORMAL) {
            return;
        }
        ServerLevel level = player.level();
        long time = level.getOverworldClockTime();
        if (!nighttime(time) || state(level).activeNight != day(time)) {
            return;
        }
        var advancement = level.getServer().getAdvancements().get(moon.advancement);
        var progress = player.getAdvancements();
        if (advancement != null && !progress.getOrStartProgress(advancement).isDone()) {
            progress.award(advancement, "witnessed_moon");
        }
    }

    public static long eventId(ServerLevel level) {
        return isActive(level) ? state(level).eventId : 0;
    }

    public static boolean isActive(ServerLevel level) {
        return moon(level) == Moon.BLOOD_MOON;
    }

    public static Moon moon(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD ? overworldMoon : Moon.NORMAL;
    }

    public static boolean isOverworldAzure() {
        return overworldMoon == Moon.AZURE_MOON;
    }

    public static boolean isOverworldScarlet() {
        return overworldMoon == Moon.BLOOD_MOON;
    }

    public static boolean preventsSleep(ServerLevel level) {
        return !BloodMoonConfig.get().allowSleep && isActive(level);
    }

    static long day(long time) {
        return Math.floorDiv(time, DAY_LENGTH);
    }

    static boolean nighttime(long time) {
        long phase = Math.floorMod(time, DAY_LENGTH);
        return phase >= 13000 && phase < 23000;
    }

    public enum Moon {
        NORMAL("normal", null, 0xFFFFFF),
        BLOOD_MOON("blood_moon", "scarlet_moon", 0xF05252),
        AZURE_MOON("azure_moon", "azure_moon", 0x59C7F5);

        final String key;
        final int messageColor;
        private final Identifier advancement;

        Moon(String key, String advancement, int messageColor) {
            this.key = key;
            this.messageColor = messageColor;
            this.advancement = advancement == null ? null : Identifier.fromNamespaceAndPath(VanillaIdeas.ID, advancement);
        }

        private Component notice(String phase) {
            return Component.translatable("event.vanilla_ideas." + key + "." + phase).withColor(messageColor);
        }
    }

    public record Ritual(String pending, int nightsLeft) {
        static final Ritual NONE = new Ritual(Moon.NORMAL.key, 0);
        static final Codec<Ritual> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            Codec.STRING.fieldOf("pending").forGetter(Ritual::pending),
            Codec.intRange(0, 100).fieldOf("nights_left").forGetter(Ritual::nightsLeft)
        ).apply(builder, Ritual::new));

        MoonRitual.Result check(long time) {
            if (nighttime(time)) return MoonRitual.Result.NIGHT;
            return nightsLeft == 0 ? MoonRitual.Result.SUCCESS : MoonRitual.Result.COOLDOWN;
        }

        Moon scheduledMoon() {
            if (nightsLeft == 0) return Moon.NORMAL;
            if (Moon.BLOOD_MOON.key.equals(pending)) return Moon.BLOOD_MOON;
            return Moon.AZURE_MOON.key.equals(pending) ? Moon.AZURE_MOON : Moon.NORMAL;
        }

        Ritual nextNight() {
            return nightsLeft <= 1 ? NONE : new Ritual(Moon.NORMAL.key, nightsLeft - 1);
        }
    }

    public record State(long lastNight, long activeNight, long eventId, Moon moon, Ritual ritual) {
        static final Codec<State> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            Codec.LONG.fieldOf("last_night").forGetter(State::lastNight),
            Codec.LONG.fieldOf("active_night").forGetter(State::activeNight),
            Codec.LONG.fieldOf("event_id").forGetter(State::eventId),
            Codec.STRING.optionalFieldOf("moon").forGetter(State::savedMoon),
            Ritual.CODEC.optionalFieldOf("ritual", Ritual.NONE).forGetter(State::ritual)
        ).apply(builder, State::load));

        public State(long lastNight, long activeNight, long eventId) {
            this(lastNight, activeNight, eventId, eventId == 0 ? Moon.NORMAL : Moon.BLOOD_MOON, Ritual.NONE);
        }

        private Optional<String> savedMoon() {
            return Optional.of(moon.key);
        }

        private static State load(long lastNight, long activeNight, long eventId, Optional<String> moon, Ritual ritual) {
            Moon active = eventId == 0 ? Moon.NORMAL
                : moon.filter(Moon.AZURE_MOON.key::equals).isPresent() ? Moon.AZURE_MOON : Moon.BLOOD_MOON;
            return new State(lastNight, activeNight, eventId, active, ritual);
        }

        State advance(long time, long token, double chance, DoubleSupplier roll) {
            return advance(time, token, chance, 0, roll);
        }

        State advance(long time, long token, double bloodChance, double azureChance, DoubleSupplier roll) {
            return advance(time, token, bloodChance, azureChance, roll, true);
        }

        State advance(long time, long token, double bloodChance, double azureChance, DoubleSupplier roll, boolean allowRitual) {
            State now = this;
            if (eventId != 0 && (!nighttime(time) || activeNight != day(time))) {
                now = stop();
            }
            if (now.eventId == 0 && nighttime(time) && day(time) > now.lastNight) {
                Moon scheduled = now.ritual.scheduledMoon();
                now = now.withRitual(now.ritual.nextNight());
                if (allowRitual && scheduled != Moon.NORMAL && enabled(scheduled)) return now.start(time, token, scheduled);
                double choice = roll.getAsDouble();
                if (choice < bloodChance) {
                    return now.start(time, token, Moon.BLOOD_MOON);
                }
                if (choice < bloodChance + azureChance) {
                    return now.start(time, token, Moon.AZURE_MOON);
                }
                return new State(day(time), Long.MIN_VALUE, 0, Moon.NORMAL, now.ritual);
            }
            return now;
        }

        State start(long time, long token) {
            return start(time, token, Moon.BLOOD_MOON);
        }

        State start(long time, long token, Moon moon) {
            return new State(Math.max(lastNight, day(time)), day(time), token, moon, ritual);
        }

        State stop() {
            return new State(lastNight, Long.MIN_VALUE, 0, Moon.NORMAL, ritual);
        }

        State withRitual(Ritual next) {
            return new State(lastNight, activeNight, eventId, moon, next);
        }
    }

    public record VisualState(Moon moon, float lighting, float water, float rain) implements CustomPacketPayload {
        public static final Type<VisualState> TYPE = new Type<>(VanillaIdeas.id("lunar_state"));
        private static final StreamCodec<RegistryFriendlyByteBuf, VisualState> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, state -> state.moon.ordinal(), ByteBufCodecs.FLOAT, VisualState::lighting,
            ByteBufCodecs.FLOAT, VisualState::water, ByteBufCodecs.FLOAT, VisualState::rain,
            (moon, lighting, water, rain) -> new VisualState(switch (moon) {
                case 1 -> Moon.BLOOD_MOON;
                case 2 -> Moon.AZURE_MOON;
                default -> Moon.NORMAL;
            }, lighting, water, rain));

        public VisualState(boolean active, float lighting, float water, float rain) {
            this(active ? Moon.BLOOD_MOON : Moon.NORMAL, lighting, water, rain);
        }

        public boolean active() {
            return moon != Moon.NORMAL;
        }

        @Override
        public Type<VisualState> type() {
            return TYPE;
        }
    }
}
