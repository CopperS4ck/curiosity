package io.github.vanillaideas.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.endersent.EndersentEyeManager;
import io.github.vanillaideas.moon.BloodMoon;
import io.github.vanillaideas.moon.BloodMoonConfig;
import io.github.vanillaideas.weather.FogConfig;
import io.github.vanillaideas.weather.FogWeather;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumSet;

public final class IdeasConfig {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int SCHEMA = 3;
    private static volatile Server server = new Server();
    private static volatile Client client = new Client();
    private static volatile Abilities remote;

    private IdeasConfig() {}

    public enum Feature {
        SCARLET_MOON, AZURE_MOON, MOON_RITUALS, FOG, FLETCHING, SPECIAL_ARROWS,
        VENOM_FANG, PARRY, ILLAGER_TRADING, RAIDER_HORN, SOUL_ABILITIES, VOID_RESCUE,
        GAUNTLET_ACTIONS, VEIN_MINER, LUMBERJACK, EXCAVATOR, CRUCIBLE, STICKINESS,
        COUNTERATTACK, AGILITY, LAST_STAND, WISDOM, SNOWMAN,
        ENDERSENT_EYE, CRIMSONFISH, EXPERIENCE_POUCH, FOG_DETECTION, SULFUR_CUBE_POTIONS,
        RESTRICT_ELYTRA_FIREWORKS, GOLDEN_ARMOR_FOOD, STAR_RAIN, PAINTING_BRUSH, LEVETHITE_BLOCK_EFFECT,
        CONDUIT_CORAL_PROTECTION, THROW_MUSIC_DISCS, END_CRYSTAL_REWORK,
        CHAINMAIL_HELMET_BLOCKS, SLIME_BLOCK_DEFLECT, INFINITY_NO_ARROW,
        TURTLE_HELMET_FALLING_BLOCKS
    }

    public static final class Server {
        public int version = SCHEMA;
        public EnumSet<Feature> disabled = EnumSet.of(Feature.RESTRICT_ELYTRA_FIREWORKS);
        public BloodMoonConfig lunar = new BloodMoonConfig();
        public FogConfig fog = new FogConfig();
        public int starRainMinDays = 2;
        public int starRainMaxDays = 5;
        public int starRainFallChance = 65;
        public boolean passiveAggression = false;
        public int ritualCooldownNights = 3;
        public int fangDamage = 12;
        public int fangCooldownSeconds = 15;
        public int hornCooldownSeconds = 600;
        public int amuletCooldownSeconds = 30;
        public double bossDamageMultiplier = 1;
        public double levethiteKnockback = 1;

        public boolean enabled(Feature feature) {
            return !disabled.contains(feature);
        }

        public void setEnabled(Feature feature, boolean enabled) {
            if (enabled) disabled.remove(feature);
            else disabled.add(feature);
        }

        private Server validate() {
            if (version > SCHEMA) throw new IllegalArgumentException("Unsupported config schema " + version);
            if (disabled == null) disabled = EnumSet.of(Feature.RESTRICT_ELYTRA_FIREWORKS);
            if (version < 2) disabled.add(Feature.RESTRICT_ELYTRA_FIREWORKS);
            if (version < 3 && starRainFallChance == 100) starRainFallChance = 65;
            version = SCHEMA;
            if (lunar == null) lunar = new BloodMoonConfig();
            if (fog == null) fog = new FogConfig();
            lunar.validate();
            fog.validate();
            starRainMinDays = Math.clamp(starRainMinDays, 1, 30);
            starRainMaxDays = Math.clamp(starRainMaxDays, starRainMinDays, 30);
            starRainFallChance = Math.clamp(starRainFallChance, 0, 100);
            ritualCooldownNights = Math.clamp(ritualCooldownNights, 1, 100);
            fangDamage = Math.clamp(fangDamage, 1, 40);
            fangCooldownSeconds = Math.clamp(fangCooldownSeconds, 1, 120);
            hornCooldownSeconds = Math.clamp(hornCooldownSeconds, 1, 3600);
            amuletCooldownSeconds = Math.clamp(amuletCooldownSeconds, 1, 600);
            bossDamageMultiplier = range(bossDamageMultiplier, 1, 0.25, 4);
            levethiteKnockback = range(levethiteKnockback, 1, 0.5, 2);
            return this;
        }
    }

    public enum FogAudioMode { FULL, SOUNDS, OFF }

    public static final class Client {
        public int version = SCHEMA;
        public boolean moonVisuals = true;
        public boolean snowyLeaves = true;
        public boolean fogVisuals = true;
        public FogAudioMode fogAudio = FogAudioMode.FULL;
        public boolean bossEffects = true;
        public boolean itemTooltips = true;
        public double moonIntensity = 1;
        public double fogAudioIntensity = 1;

        private Client validate() {
            if (version > SCHEMA) throw new IllegalArgumentException("Unsupported config schema " + version);
            version = SCHEMA;
            moonIntensity = range(moonIntensity, 1, 0, 1);
            if (fogAudio == null) fogAudio = FogAudioMode.FULL;
            fogAudioIntensity = range(fogAudioIntensity, 1, 0, 1);
            return this;
        }
    }

    public static Server server() { return server; }
    public static Client client() { return client; }
    public static boolean enabled(Feature feature) { return server.enabled(feature); }

    public static boolean forPlayer(net.minecraft.world.entity.player.Player player, Feature feature) {
        if (!player.level().isClientSide()) return enabled(feature);
        Abilities abilities = remote;
        return abilities == null || (abilities.bits & abilityMask(feature)) != 0;
    }

    public static void acceptRemote(Abilities abilities) { remote = abilities; }
    public static void clearRemoteFlags() { remote = null; }

    public static int fangDamageForTooltip() {
        Abilities abilities = remote;
        return abilities == null ? server.fangDamage : abilities.fangDamage;
    }

    public static int fangCooldownForTooltip() {
        Abilities abilities = remote;
        return abilities == null ? server.fangCooldownSeconds : abilities.fangCooldownSeconds;
    }

    public record EditRequest(String json) implements CustomPacketPayload {
        public static final Type<EditRequest> TYPE = new Type<>(VanillaIdeas.id("config_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EditRequest> CODEC =
            StreamCodec.composite(ByteBufCodecs.stringUtf8(8192), EditRequest::json, EditRequest::new);
        @Override public Type<EditRequest> type() { return TYPE; }
    }

    public record EditSnapshot(String json) implements CustomPacketPayload {
        public static final Type<EditSnapshot> TYPE = new Type<>(VanillaIdeas.id("config_edit_snapshot"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EditSnapshot> CODEC =
            StreamCodec.composite(ByteBufCodecs.stringUtf8(8192), EditSnapshot::json, EditSnapshot::new);
        @Override public Type<EditSnapshot> type() { return TYPE; }
    }

    public static String encodeServer(Server settings) { return JSON.toJson(settings); }

    public static Server decodeServer(String json) { return JSON.fromJson(json, Server.class).validate(); }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(EditRequest.TYPE, EditRequest.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EditSnapshot.TYPE, EditSnapshot.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(EditRequest.TYPE, (payload, context) -> {
            var player = context.player();
            if (!player.createCommandSourceStack().permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)
                || !ServerPlayNetworking.canSend(player, EditSnapshot.TYPE)) return;
            if (payload.json().isEmpty()) {
                ServerPlayNetworking.send(player, new EditSnapshot(encodeServer(server)));
                return;
            }
            boolean saved;
            try {
                saved = saveServer(decodeServer(payload.json()), context.server());
            } catch (RuntimeException e) {
                saved = false;
            }
            if (!saved) player.sendSystemMessage(Component.translatable("config.vanilla_ideas.save_error"));
        });
        PayloadTypeRegistry.clientboundPlay().register(Abilities.TYPE, Abilities.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(IdeasConfig::loadServer);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, instance) -> sync(handler.player, abilities(server)));
    }

    public static Server serverDraft() {
        return JSON.fromJson(JSON.toJsonTree(server), Server.class);
    }

    public static Client clientDraft() {
        return JSON.fromJson(JSON.toJsonTree(client), Client.class);
    }

    public static void loadClient() {
        try {
            var path = path("client");
            if (Files.exists(path)) client = read(path, Client.class).validate();
            else write(path, client);
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().warn("Could not load Curiosity client settings", e);
        }
    }

    private static void loadServer(MinecraftServer instance) {
        server = new Server();
        try {
            var path = path("server");
            if (Files.exists(path)) {
                server = read(path, Server.class).validate();
            } else {
                var defaults = new Server();
                defaults.lunar = legacyMoon();
                defaults.fog = legacyFog();
                server = defaults.validate();
                write(path, server);
            }
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().warn("Could not load Curiosity server settings", e);
        }
    }

    private static BloodMoonConfig legacyMoon() {
        try {
            var path = FabricLoader.getInstance().getConfigDir().resolve("vanilla-ideas-blood-moon.json");
            if (!Files.exists(path)) return new BloodMoonConfig();
            return migrateMoon(read(path, JsonObject.class));
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().warn("Could not migrate Curiosity lunar settings", e);
            return new BloodMoonConfig();
        }
    }

    private static BloodMoonConfig migrateMoon(JsonObject raw) {
        var moon = JSON.fromJson(raw, BloodMoonConfig.class);
        if (!raw.has("azureChance") && moon.nightChance == 0.03) {
            // Older versions interpreted this legacy default as the current default.
            moon.nightChance = new BloodMoonConfig().nightChance;
        }
        return moon;
    }

    private static FogConfig legacyFog() {
        try {
            var path = FabricLoader.getInstance().getConfigDir().resolve("vanilla-ideas-fog.json");
            return Files.exists(path) ? read(path, FogConfig.class) : new FogConfig();
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().warn("Could not migrate Curiosity fog settings", e);
            return new FogConfig();
        }
    }

    public static void loadLocalServerDraft() {
        // The title-screen editor reads preferences without starting a world.
        loadServer(null);
    }

    private static boolean reload(MinecraftServer instance) {
        try {
            updateServer(read(path("server"), Server.class).validate(), instance);
            return true;
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().warn("Could not reload Curiosity server settings", e);
            return false;
        }
    }

    public static boolean saveServer(Server draft, MinecraftServer instance) {
        try {
            draft.validate();
            write(path("server"), draft);
            updateServer(draft, instance);
            return true;
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().warn("Could not save Curiosity server settings", e);
            return false;
        }
    }

    public static boolean saveClient(Client draft) {
        try {
            draft.validate();
            write(path("client"), draft);
            client = draft;
            return true;
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().warn("Could not save Curiosity client settings", e);
            return false;
        }
    }

    private static void updateServer(Server next, MinecraftServer instance) {
        Server previous = server;
        server = next;
        if (instance == null) return;
        if (previous.enabled(Feature.SCARLET_MOON) != next.enabled(Feature.SCARLET_MOON)
            || previous.enabled(Feature.AZURE_MOON) != next.enabled(Feature.AZURE_MOON)
            || !JSON.toJsonTree(previous.lunar).equals(JSON.toJsonTree(next.lunar))) {
            BloodMoon.refreshConfig(instance.overworld());
        }
        if (previous.enabled(Feature.FOG) != next.enabled(Feature.FOG)
            || !JSON.toJsonTree(previous.fog).equals(JSON.toJsonTree(next.fog))) {
            FogWeather.refreshConfig(instance.overworld());
        }
        if (previous.enabled(Feature.ENDERSENT_EYE) && !next.enabled(Feature.ENDERSENT_EYE)) {
            EndersentEyeManager.closeActiveEyes(instance);
        }
        Abilities current = abilities(next);
        if (!abilities(previous).equals(current)) {
            for (var player : instance.getPlayerList().getPlayers()) sync(player, current);
        }
    }

    private static final Feature[] CLIENT_ABILITIES = {
        Feature.FLETCHING, Feature.VENOM_FANG, Feature.PARRY, Feature.ILLAGER_TRADING,
        Feature.RAIDER_HORN, Feature.SOUL_ABILITIES, Feature.GAUNTLET_ACTIONS, Feature.AGILITY,
        Feature.ENDERSENT_EYE, Feature.EXPERIENCE_POUCH, Feature.SULFUR_CUBE_POTIONS,
        Feature.RESTRICT_ELYTRA_FIREWORKS, Feature.GOLDEN_ARMOR_FOOD, Feature.THROW_MUSIC_DISCS,
        Feature.INFINITY_NO_ARROW
    };

    private static long abilityMask(Feature feature) {
        return 1L << feature.ordinal();
    }

    private static Abilities abilities(Server config) {
        long flags = 0L;
        for (Feature feature : CLIENT_ABILITIES) {
            if (config.enabled(feature)) flags |= abilityMask(feature);
        }
        return new Abilities(flags, config.fangDamage, config.fangCooldownSeconds);
    }

    private static void sync(ServerPlayer player, Abilities abilities) {
        if (ServerPlayNetworking.canSend(player, Abilities.TYPE)) {
            ServerPlayNetworking.send(player, abilities);
        }
    }

    private static Path path(String side) {
        return FabricLoader.getInstance().getConfigDir().resolve("vanilla-ideas-" + side + ".json");
    }

    private static <T> T read(Path path, Class<T> type) throws IOException {
        var result = JSON.fromJson(Files.readString(path), type);
        if (result == null) throw new IllegalArgumentException("Empty configuration");
        return result;
    }

    private static void write(Path path, Object value) throws IOException {
        Files.createDirectories(path.getParent());
        var temp = Files.createTempFile(path.getParent(), "vanilla-ideas-", ".tmp");
        try {
            Files.writeString(temp, JSON.toJson(value));
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static double range(double value, double fallback, double min, double max) {
        return Double.isFinite(value) ? Math.clamp(value, min, max) : fallback;
    }

    public record Abilities(long bits, int fangDamage, int fangCooldownSeconds) implements CustomPacketPayload {
        public static final Type<Abilities> TYPE = new Type<>(VanillaIdeas.id("config_abilities"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Abilities> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_LONG, Abilities::bits,
                ByteBufCodecs.VAR_INT, Abilities::fangDamage, ByteBufCodecs.VAR_INT, Abilities::fangCooldownSeconds,
                Abilities::new);
        @Override public Type<Abilities> type() { return TYPE; }
    }
}
