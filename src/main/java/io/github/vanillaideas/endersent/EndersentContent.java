package io.github.vanillaideas.endersent;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeActionC2S;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeLookC2S;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeStateS2C;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeViewerSyncS2C;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registers Endersent boss, illusions, Stronghold sanctum structure piece, sounds, spawn egg,
 * networking payloads, minion death tracking, and portal activation guard.
 */
public final class EndersentContent {
    private static final ResourceKey<EntityType<?>> ENDERSENT_KEY =
        ResourceKey.create(Registries.ENTITY_TYPE, VanillaIdeas.id("endersent"));
    private static final ResourceKey<EntityType<?>> ILLUSION_KEY =
        ResourceKey.create(Registries.ENTITY_TYPE, VanillaIdeas.id("endersent_illusion"));
    private static final ResourceKey<EntityType<?>> EYE_ENTITY_KEY =
        ResourceKey.create(Registries.ENTITY_TYPE, VanillaIdeas.id("endersent_eye"));

    public static final EntityType<EndersentEntity> ENDERSENT = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        ENDERSENT_KEY,
        EntityType.Builder.<EndersentEntity>of(EndersentEntity::new, MobCategory.MONSTER)
            .sized(1.15F, 4.25F)
            .clientTrackingRange(10)
            .fireImmune()
            .build(ENDERSENT_KEY)
    );

    public static final EntityType<EndersentIllusionEntity> ENDERSENT_ILLUSION = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        ILLUSION_KEY,
        EntityType.Builder.<EndersentIllusionEntity>of(EndersentIllusionEntity::new, MobCategory.MONSTER)
            .sized(1.15F, 4.25F)
            .clientTrackingRange(8)
            .fireImmune()
            .noSave()
            .build(ILLUSION_KEY)
    );

    public static final EntityType<EndersentEyeEntity> ENDERSENT_EYE_ENTITY = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        EYE_ENTITY_KEY,
        EntityType.Builder.<EndersentEyeEntity>of(EndersentEyeEntity::new, MobCategory.MISC)
            .sized(0.45F, 0.45F)
            .clientTrackingRange(8)
            .updateInterval(1)
            .fireImmune()
            .noSummon()
            .build(EYE_ENTITY_KEY)
    );

    public static final StructurePieceType SANCTUM_PIECE = Registry.register(
        BuiltInRegistries.STRUCTURE_PIECE,
        VanillaIdeas.id("endersent_sanctum"),
        (StructurePieceType.ContextlessType) EndersentSanctumPiece::new
    );

    private static final ResourceKey<Item> EGG_KEY =
        ResourceKey.create(Registries.ITEM, VanillaIdeas.id("endersent_spawn_egg"));
    public static final Item ENDERSENT_SPAWN_EGG = Registry.register(
        BuiltInRegistries.ITEM,
        EGG_KEY,
        new SpawnEggItem(new Item.Properties().setId(EGG_KEY)
            .component(DataComponents.ENTITY_DATA, TypedEntityData.of(ENDERSENT, new CompoundTag())))
    );

    private static final ResourceKey<Item> EYE_ITEM_KEY =
        ResourceKey.create(Registries.ITEM, VanillaIdeas.id("endersent_eye"));
    public static final Item ENDERSENT_EYE = Registry.register(
        BuiltInRegistries.ITEM,
        EYE_ITEM_KEY,
        new EndersentEyeItem(new Item.Properties().setId(EYE_ITEM_KEY).stacksTo(1).rarity(Rarity.EPIC))
    );

    public static final SoundEvent SOUND_AMBIENT = registerSound("endersent_ambient");
    public static final SoundEvent SOUND_STEP = registerSound("endersent_step");
    public static final SoundEvent SOUND_ATTACK = registerSound("endersent_attack");
    public static final SoundEvent SOUND_ATTACK_ALT = registerSound("endersent_attack_alt");
    public static final SoundEvent SOUND_SLAM = registerSound("endersent_slam");
    public static final SoundEvent SOUND_TELEPORT_SMASH = registerSound("endersent_teleport_smash");
    public static final SoundEvent SOUND_COUNTER = registerSound("endersent_counter");
    public static final SoundEvent SOUND_ROAR = registerSound("endersent_roar");
    public static final SoundEvent SOUND_HURT = registerSound("endersent_hurt");
    public static final SoundEvent SOUND_DEATH = registerSound("endersent_death");
    public static final SoundEvent MUSIC_PRE = registerSound("endersent_music_pre");
    public static final SoundEvent MUSIC_LOOP = registerSound("endersent_music_loop");
    public static final SoundEvent MUSIC_POST = registerSound("endersent_music_post");

    // Tracks summoned 50%-trial Endermen -> parent Endersent UUID so real death vs chunk unload is exact.
    private static final Map<UUID, UUID> ACTIVE_TRIAL_MINIONS = new ConcurrentHashMap<>();

    private EndersentContent() {}

    public static void register() {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_GENERATE
            .register(EndersentSanctumPiece::protectGeneratedInterior);
        FabricDefaultAttributeRegistry.register(ENDERSENT, EndersentEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(ENDERSENT_ILLUSION, EndersentIllusionEntity.createAttributes());
        PayloadTypeRegistry.clientboundPlay().register(MusicSyncPayload.TYPE, MusicSyncPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ShockwavePayload.TYPE, ShockwavePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EyeStateS2C.TYPE, EyeStateS2C.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EyeSleepThreats.TYPE, EyeSleepThreats.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EndersentEyePayloads.EyeTargetsS2C.TYPE, EndersentEyePayloads.EyeTargetsS2C.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EyeViewerSyncS2C.TYPE, EyeViewerSyncS2C.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EyeActionC2S.TYPE, EyeActionC2S.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EyeLookC2S.TYPE, EyeLookC2S.CODEC);
        // Ensure DataComponentType is statically initialized during mod bootstrap.
        var ignored = EndersentEyeData.TYPE;
        EndersentEyeManager.register();
        UseBlockCallback.EVENT.register(EndersentPortalProtection::onUseBlock);
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            UUID bossId = ACTIVE_TRIAL_MINIONS.remove(entity.getUUID());
            if (bossId != null && entity.level() instanceof ServerLevel serverLevel) {
                Entity owner = serverLevel.getEntity(bossId);
                if (owner instanceof EndersentEntity boss) {
                    boss.onTrialMinionKilled(entity.getUUID(), damageSource);
                }
            }
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            var reason = entity.getRemovalReason();
            if (reason == Entity.RemovalReason.DISCARDED || reason == Entity.RemovalReason.KILLED) {
                ACTIVE_TRIAL_MINIONS.remove(entity.getUUID());
            }
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(
            server -> ACTIVE_TRIAL_MINIONS.clear()
        );
    }

    public static void trackTrialMinion(UUID minionId, UUID bossId) {
        ACTIVE_TRIAL_MINIONS.put(minionId, bossId);
    }

    public static void untrackTrialMinion(UUID minionId) {
        if (minionId != null) {
            ACTIVE_TRIAL_MINIONS.remove(minionId);
        }
    }

    public static void sendMusicState(ServerPlayer player, int entityId, byte state) {
        if (ServerPlayNetworking.canSend(player, MusicSyncPayload.TYPE)) {
            ServerPlayNetworking.send(player, new MusicSyncPayload(entityId, state));
        }
    }

    public static void sendShockwave(ServerPlayer player, int entityId, double x, double y, double z, float maxRadius, float speedPerTick, long startTick) {
        if (ServerPlayNetworking.canSend(player, ShockwavePayload.TYPE)) {
            ServerPlayNetworking.send(player, new ShockwavePayload(entityId, x, y, z, maxRadius, speedPerTick, startTick));
        }
    }

    private static SoundEvent registerSound(String path) {
        var id = VanillaIdeas.id(path);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public record MusicSyncPayload(int entityId, byte state) implements CustomPacketPayload {
        public static final Type<MusicSyncPayload> TYPE = new Type<>(VanillaIdeas.id("endersent_music"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MusicSyncPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeVarInt(v.entityId());
                buf.writeByte(v.state());
            },
            buf -> new MusicSyncPayload(buf.readVarInt(), buf.readByte())
        );

        @Override
        public Type<MusicSyncPayload> type() {
            return TYPE;
        }
    }

    public record ShockwavePayload(
        int entityId,
        double x,
        double y,
        double z,
        float maxRadius,
        float speedPerTick,
        long startTick
    ) implements CustomPacketPayload {
        public static final Type<ShockwavePayload> TYPE = new Type<>(VanillaIdeas.id("endersent_shockwave_timed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ShockwavePayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeVarInt(v.entityId());
                buf.writeDouble(v.x());
                buf.writeDouble(v.y());
                buf.writeDouble(v.z());
                buf.writeFloat(v.maxRadius());
                buf.writeFloat(v.speedPerTick());
                buf.writeVarLong(v.startTick());
            },
            buf -> new ShockwavePayload(
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readVarLong()
            )
        );

        @Override
        public Type<ShockwavePayload> type() {
            return TYPE;
        }
    }
}
