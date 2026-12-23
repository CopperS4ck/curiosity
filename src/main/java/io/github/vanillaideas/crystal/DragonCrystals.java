package io.github.vanillaideas.crystal;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.config.IdeasConfig;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Reworked End Crystals for the Ender Dragon fight.
 * Five distinct variants inspired by vanilla End Crystal geometry:
 * 1) SHIELDED  - 4 orbiting crystal shields; each must be shattered before the core can be hit.
 * 2) RINGED    - 3 orbiting tilted glass rings; requires 3 hits to destroy.
 * 3) SHOCKWAVE - large outer ring; charges & unleashes strong knockback shockwaves (proximity & on death).
 * 4) CHARGED   - enlarged volatile crystal; triggers a massive explosion that breaks obsidian.
 * 5) ENCASED   - sealed inside a mineable translucent Crystal Cage block; must be mined with a pickaxe first.
 */
public final class DragonCrystals {
    public static final int VARIANT_NORMAL = 0;
    public static final int VARIANT_SHIELDED = 1;
    public static final int VARIANT_RINGED = 2;
    public static final int VARIANT_SHOCKWAVE = 3;
    public static final int VARIANT_CHARGED = 4;
    public static final int VARIANT_ENCASED = 5;

    public static final int SHIELD_FULL_MASK = 0b1111;
    public static final int RING_MAX_HITS = 3;

    private static final int HIT_COOLDOWN_TICKS = 5;
    private static final int SHOCKWAVE_CHARGE_TICKS = 14;
    private static final int SHOCKWAVE_COOLDOWN_TICKS = 68;
    private static final double SHOCKWAVE_TRIGGER_RADIUS = 7.5;
    private static final double SHOCKWAVE_PUSH_RADIUS = 8.5;
    private static final double SHOCKWAVE_DEATH_RADIUS = 10.5;
    private static final double CHARGED_OBSIDIAN_RADIUS = 3.25;

    // 8 unguarded spikes -> 2x ENCASED, 2x SHIELDED, 2x SHOCKWAVE, 1x RINGED, 1x CHARGED
    private static final int[] UNGUARDED_POOL = {
        VARIANT_SHIELDED, VARIANT_ENCASED, VARIANT_SHOCKWAVE, VARIANT_RINGED,
        VARIANT_CHARGED, VARIANT_ENCASED, VARIANT_SHIELDED, VARIANT_SHOCKWAVE
    };

    public static final ResourceKey<Block> CRYSTAL_CAGE_KEY =
        ResourceKey.create(Registries.BLOCK, VanillaIdeas.id("crystal_cage"));
    public static final ResourceKey<EntityType<?>> CRYSTAL_SHIELD_KEY =
        ResourceKey.create(Registries.ENTITY_TYPE, VanillaIdeas.id("crystal_shield"));

    public record CrystalData(int variant, int charges, int pulseTick) {
        public static final CrystalData DEFAULT = new CrystalData(VARIANT_NORMAL, 0, 0);
        public static final StreamCodec<RegistryFriendlyByteBuf, CrystalData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CrystalData::variant,
            ByteBufCodecs.VAR_INT, CrystalData::charges,
            ByteBufCodecs.VAR_INT, CrystalData::pulseTick,
            CrystalData::new
        );
    }

    @SuppressWarnings("UnstableApiUsage")
    public static final AttachmentType<CrystalData> CRYSTAL_DATA = AttachmentRegistry.<CrystalData>builder()
        .initializer(() -> CrystalData.DEFAULT)
        .syncWith(CrystalData.STREAM_CODEC, AttachmentSyncPredicate.all())
        .buildAndRegister(VanillaIdeas.id("dragon_crystal_data"));

    public static Block CRYSTAL_CAGE;
    public static EntityType<CrystalShieldEntity> CRYSTAL_SHIELD;

    private DragonCrystals() {}

    public static void register() {
        CRYSTAL_CAGE = Registry.register(
            BuiltInRegistries.BLOCK,
            CRYSTAL_CAGE_KEY,
            new CrystalCageBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS)
                .setId(CRYSTAL_CAGE_KEY)
                .mapColor(MapColor.COLOR_MAGENTA)
                .strength(3.8F, 1200.0F)
                .sound(BlockSoundSets.AMETHYST_BLOCK)
                .noOcclusion()
                .lightLevel(state -> 7))
        );
        CRYSTAL_SHIELD = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            CRYSTAL_SHIELD_KEY,
            EntityType.Builder.<CrystalShieldEntity>of(CrystalShieldEntity::new, MobCategory.MISC)
                .sized(0.9F, 0.9F)
                .fireImmune()
                .clientTrackingRange(10)
                .updateInterval(1)
                .build(CRYSTAL_SHIELD_KEY)
        );
        PayloadTypeRegistry.clientboundPlay().register(CrystalWavePayload.TYPE, CrystalWavePayload.CODEC);
    }

    public static boolean isEnabled() {
        return IdeasConfig.enabled(IdeasConfig.Feature.END_CRYSTAL_REWORK);
    }

    /**
     * Automatically assigns a balanced variant to any pillar/arena End Crystal in the End.
     * Works with vanilla End generation, existing worlds, dragon respawns, and ANY mods/datapacks
     * that modify End pillars or the dragon arena (since it checks showsBottom() and dragon fight context
     * rather than hooking EndSpikeFeature). Player-placed crystals have showsBottom() == false and stay vanilla.
     */
    private static void tryAssignInArena(EndCrystal crystal, CrystalAccess access, ServerLevel level) {
        access.vanillaIdeas$setAssigned(true);
        if (!isEnabled() || level.getDragonFight() == null || !crystal.showsBottom()) {
            return;
        }
        double distSq = crystal.getX() * crystal.getX() + crystal.getZ() * crystal.getZ();
        // Exclude center exit portal (r < 10) and far outer End islands (r > 160)
        if (distSq < 100.0 || distSq > 25600.0) {
            return;
        }

        boolean guarded = isIronBarGuarded(level, crystal.blockPosition());
        int variant = chooseVariant(level, crystal.getX(), crystal.getZ(), guarded);
        access.vanillaIdeas$setVariant(variant);
        switch (variant) {
            case VARIANT_SHIELDED -> {
                access.vanillaIdeas$setCharges(SHIELD_FULL_MASK);
                ensureShieldEntities(crystal, SHIELD_FULL_MASK, level);
            }
            case VARIANT_RINGED -> access.vanillaIdeas$setCharges(RING_MAX_HITS);
            case VARIANT_SHOCKWAVE -> {
                access.vanillaIdeas$setCharges(0);
                access.vanillaIdeas$setPulseTick(0);
            }
            case VARIANT_CHARGED -> access.vanillaIdeas$setCharges(1);
            case VARIANT_ENCASED -> {
                BlockPos pos = crystal.blockPosition();
                BlockState existing = level.getBlockState(pos);
                if (existing.isAir() || existing.is(Blocks.FIRE) || existing.is(Blocks.SOUL_FIRE) || existing.is(CRYSTAL_CAGE)) {
                    level.setBlock(pos, CRYSTAL_CAGE.defaultBlockState(), Block.UPDATE_ALL);
                    access.vanillaIdeas$setCharges(1);
                } else {
                    // Custom arena already placed a solid block here -> fall back to SHIELDED
                    access.vanillaIdeas$setVariant(VARIANT_SHIELDED);
                    access.vanillaIdeas$setCharges(SHIELD_FULL_MASK);
                }
            }
            default -> access.vanillaIdeas$setCharges(0);
        }
    }

    private static boolean isIronBarGuarded(ServerLevel level, BlockPos crystalPos) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx += 2) {
            for (int dz = -2; dz <= 2; dz += 2) {
                if (dx == 0 && dz == 0) continue;
                cursor.set(crystalPos.getX() + dx, crystalPos.getY() + 1, crystalPos.getZ() + dz);
                if (level.getBlockState(cursor).is(Blocks.IRON_BARS)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int chooseVariant(ServerLevel level, double x, double z, boolean guarded) {
        // Compute deterministic slot 0..9 from angle around (0, 0)
        double angle = Math.atan2(z, x);
        int slot = Mth.floor(((angle + Math.PI) / (2.0 * Math.PI)) * 10.0 + 0.5) % 10;
        if (slot < 0) slot += 10;
        int seedOffset = (int) Math.floorMod(level.getSeed() ^ 0x5EED1234L, 10);
        int idx = (slot + seedOffset) % 10;

        if (guarded) {
            // Iron-bar guarded spikes get RINGED and CHARGED so they never double-cage with ENCASED.
            return (idx & 1) == 0 ? VARIANT_RINGED : VARIANT_CHARGED;
        }
        return UNGUARDED_POOL[idx % UNGUARDED_POOL.length];
    }

    /** Per-tick server behavior for special crystals. Runs with cheap early exits. */
    public static void tickServer(EndCrystal crystal, ServerLevel level) {
        if (!(crystal instanceof CrystalAccess access)) {
            return;
        }
        if (!access.vanillaIdeas$isAssigned()) {
            tryAssignInArena(crystal, access, level);
        }
        int cd = access.vanillaIdeas$getHitCooldown();
        if (cd > 0) {
            access.vanillaIdeas$setHitCooldown(cd - 1);
        }
        int variant = access.vanillaIdeas$getVariant();
        if (variant == VARIANT_NORMAL || !isEnabled()) {
            return;
        }

        switch (variant) {
            case VARIANT_SHIELDED -> {
                int mask = access.vanillaIdeas$getCharges() & SHIELD_FULL_MASK;
                if (mask != 0 && (crystal.tickCount % 15) == 0) {
                    ensureShieldEntities(crystal, mask, level);
                }
            }
            case VARIANT_SHOCKWAVE -> tickShockwave(crystal, access, level);
            case VARIANT_CHARGED -> {
                if ((crystal.tickCount & 7) == 0) {
                    level.sendParticles(
                        ParticleTypes.PORTAL,
                        crystal.getX(), crystal.getY() + 1.1, crystal.getZ(),
                        2, 0.55, 0.55, 0.55, 0.04
                    );
                }
            }
            case VARIANT_ENCASED -> {
                // Keep charges synced with whether the crystal cage block is still intact
                boolean encased = level.getBlockState(crystal.blockPosition()).is(CRYSTAL_CAGE);
                int expected = encased ? 1 : 0;
                if (access.vanillaIdeas$getCharges() != expected) {
                    access.vanillaIdeas$setCharges(expected);
                }
            }
            default -> {}
        }
    }

    private static void tickShockwave(EndCrystal crystal, CrystalAccess access, ServerLevel level) {
        int pulse = access.vanillaIdeas$getPulseTick();
        if (pulse < 0) {
            // Cooldown ticking up toward 0
            access.vanillaIdeas$setPulseTick(pulse + 1);
            return;
        }
        if (pulse > 0) {
            int next = pulse + 1;
            if (next >= SHOCKWAVE_CHARGE_TICKS) {
                access.vanillaIdeas$setPulseTick(-SHOCKWAVE_COOLDOWN_TICKS);
                triggerShockwave(crystal, level, SHOCKWAVE_PUSH_RADIUS, 1.55, 0.58);
            } else {
                access.vanillaIdeas$setPulseTick(next);
                if ((next & 1) == 0) {
                    level.sendParticles(
                        ParticleTypes.END_ROD,
                        crystal.getX(), crystal.getY() + 1.0, crystal.getZ(),
                        3, 0.45, 0.35, 0.45, 0.05
                    );
                }
            }
            return;
        }

        // Idle: scan for nearby survival/adventure player only every 5 ticks
        if ((crystal.tickCount % 5) != 0) {
            return;
        }
        Player nearest = level.getNearestPlayer(crystal.getX(), crystal.getY() + 1.0, crystal.getZ(), SHOCKWAVE_TRIGGER_RADIUS, true);
        if (nearest != null) {
            access.vanillaIdeas$setPulseTick(1);
            level.playSound(null, crystal.getX(), crystal.getY() + 1.0, crystal.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.15F, 1.55F);
        }
    }

    /**
     * Intercepts EndCrystal.hurtServer before destruction.
     * Returns true if the hit was fully handled by a crystal variant (vanilla hurtServer should return true without destroying).
     * Returns false to let vanilla hurtServer proceed normally.
     */
    public static boolean handleHurt(EndCrystal crystal, ServerLevel level, DamageSource source) {
        if (!isEnabled() || !(crystal instanceof CrystalAccess access)) {
            return false;
        }
        int variant = access.vanillaIdeas$getVariant();
        if (variant == VARIANT_NORMAL) {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }

        // Prevent multi-hits in a short window (e.g. sweep + arrow or rapid ticks)
        if (access.vanillaIdeas$getHitCooldown() > 0) {
            return true;
        }

        return switch (variant) {
            case VARIANT_SHIELDED -> handleShieldedHit(crystal, access, level, source);
            case VARIANT_RINGED -> handleRingedHit(crystal, access, level, source);
            case VARIANT_ENCASED -> handleEncasedHit(crystal, access, level, source);
            case VARIANT_SHOCKWAVE -> {
                // On destruction, unleash a powerful knockback shockwave before vanilla explosion!
                triggerShockwave(crystal, level, SHOCKWAVE_DEATH_RADIUS, 1.85, 0.68);
                yield false;
            }
            case VARIANT_CHARGED -> {
                handleChargedDestruction(crystal, level, source);
                yield true;
            }
            default -> false;
        };
    }

    private static void ensureShieldEntities(EndCrystal crystal, int mask, ServerLevel level) {
        if (mask == 0 || CRYSTAL_SHIELD == null) return;
        AABB searchBox = crystal.getBoundingBox().inflate(3.0);
        int existingMask = 0;
        for (CrystalShieldEntity shield : level.getEntitiesOfClass(CrystalShieldEntity.class, searchBox)) {
            if (crystal.getUUID().equals(shield.getParentUuid())) {
                existingMask |= (1 << shield.getSlot());
            }
        }
        for (int slot = 0; slot < 4; slot++) {
            int bit = 1 << slot;
            if ((mask & bit) != 0 && (existingMask & bit) == 0) {
                CrystalShieldEntity shield = new CrystalShieldEntity(CRYSTAL_SHIELD, level);
                shield.attach(crystal, slot);
                level.addFreshEntity(shield);
            }
        }
    }

    private static boolean handleShieldedHit(EndCrystal crystal, CrystalAccess access, ServerLevel level, DamageSource source) {
        int mask = access.vanillaIdeas$getCharges() & SHIELD_FULL_MASK;
        if (mask == 0) {
            return false; // All 4 shields shattered -> destroy crystal normally
        }
        // Core is invulnerable while any shield panel remains alive! Player must hit the shield panels directly.
        access.vanillaIdeas$setHitCooldown(4);
        double cx = crystal.getX();
        double cy = crystal.getY() + 1.05;
        double cz = crystal.getZ();
        level.playSound(null, cx, cy, cz, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 1.2F, 1.35F);
        level.sendParticles(ParticleTypes.WITCH, cx, cy, cz, 6, 0.35, 0.35, 0.35, 0.03);

        Entity direct = source.getDirectEntity();
        if (direct != null && direct != source.getEntity()) {
            direct.discard();
        }
        return true;
    }

    public static double shieldWorldAngle(EndCrystal crystal, int shieldIndex) {
        // Use synchronized world gameTime (not EndCrystal.time which is randomized per side!)
        double orbitRad = Math.toRadians((crystal.level().getGameTime() + (crystal.getId() * 17L)) * 1.15);
        return orbitRad + shieldIndex * (Math.PI * 0.5);
    }

    private static boolean handleRingedHit(EndCrystal crystal, CrystalAccess access, ServerLevel level, DamageSource source) {
        int rings = access.vanillaIdeas$getCharges();
        if (rings <= 1) {
            return false; // Final (3rd) hit destroys crystal normally
        }
        access.vanillaIdeas$setCharges(rings - 1);
        access.vanillaIdeas$setHitCooldown(HIT_COOLDOWN_TICKS);

        double cx = crystal.getX();
        double cy = crystal.getY() + 1.05;
        double cz = crystal.getZ();
        float pitch = 1.0F + (RING_MAX_HITS - rings) * 0.2F;
        SoundEvents.AMETHYST_BLOCK.breakSound().ifPresent(s ->
            level.playSound(null, cx, cy, cz, s.value(), SoundSource.HOSTILE, 1.4F, pitch));
        SoundEvents.GLASS.breakSound().ifPresent(s ->
            level.playSound(null, cx, cy, cz, s.value(), SoundSource.HOSTILE, 1.1F, pitch + 0.1F));
        level.sendParticles(ParticleTypes.END_ROD, cx, cy, cz, 14, 0.5, 0.45, 0.5, 0.1);
        level.sendParticles(ParticleTypes.WITCH, cx, cy, cz, 10, 0.45, 0.45, 0.45, 0.06);

        Entity direct = source.getDirectEntity();
        if (direct != null && direct != source.getEntity()) {
            direct.discard();
        }
        return true;
    }

    private static boolean handleEncasedHit(EndCrystal crystal, CrystalAccess access, ServerLevel level, DamageSource source) {
        boolean encased = level.getBlockState(crystal.blockPosition()).is(CRYSTAL_CAGE);
        access.vanillaIdeas$setCharges(encased ? 1 : 0);
        if (!encased) {
            return false; // Cage already mined -> break normally
        }
        access.vanillaIdeas$setHitCooldown(4);
        double cx = crystal.getX();
        double cy = crystal.getY() + 0.7;
        double cz = crystal.getZ();
        level.playSound(null, cx, cy, cz, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.25F, 1.3F);
        level.sendParticles(ParticleTypes.WITCH, cx, cy, cz, 6, 0.4, 0.4, 0.4, 0.02);

        Entity direct = source.getDirectEntity();
        if (direct != null && direct != source.getEntity()) {
            direct.discard();
        }
        return true;
    }

    private static void handleChargedDestruction(EndCrystal crystal, ServerLevel level, DamageSource source) {
        if (crystal.isRemoved()) {
            return;
        }
        double cx = crystal.getX();
        double cy = crystal.getY();
        double cz = crystal.getZ();
        crystal.remove(Entity.RemovalReason.KILLED);

        if (!source.is(DamageTypeTags.IS_EXPLOSION)) {
            DamageSource explosionSource = source.getEntity() != null
                ? crystal.damageSources().explosion(crystal, source.getEntity()) : null;
            // Enlarged explosion (8.5F vs vanilla 6.0F)
            level.explode(crystal, explosionSource, null, cx, cy, cz, 8.5F, false, Level.ExplosionInteraction.BLOCK);

            // Shatter nearby obsidian blocks (preserving bedrock under the crystal)
            BlockPos center = crystal.blockPosition();
            int r = Mth.ceil(CHARGED_OBSIDIAN_RADIUS);
            double rSq = CHARGED_OBSIDIAN_RADIUS * CHARGED_OBSIDIAN_RADIUS;
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -r; dy <= r; dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (dx * dx + dy * dy + dz * dz > rSq) continue;
                        cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                        BlockState state = level.getBlockState(cursor);
                        if (state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN)) {
                            level.destroyBlock(cursor.immutable(), false);
                        }
                    }
                }
            }
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, cx, cy + 1.0, cz, 2, 0.6, 0.6, 0.6, 0.0);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, cx, cy + 1.0, cz, 28, 1.2, 1.2, 1.2, 0.15);
        }

        var fight = level.getDragonFight();
        if (fight != null) {
            fight.onCrystalDestroyed(crystal, source);
        }
    }

    private static void triggerShockwave(EndCrystal crystal, ServerLevel level, double radius, double horizontalForce, double verticalForce) {
        double cx = crystal.getX();
        double cy = crystal.getY() + 1.0;
        double cz = crystal.getZ();

        level.playSound(null, cx, cy, cz, SoundEvents.WIND_CHARGE_BURST, SoundSource.HOSTILE, 1.6F, 0.72F);
        level.playSound(null, cx, cy, cz, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 0.85F, 1.55F);

        AABB box = new AABB(cx - radius, cy - radius, cz - radius, cx + radius, cy + radius, cz + radius);
        double radiusSq = radius * radius;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (target instanceof EnderDragon || !target.isAlive()) continue;
            if (target instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            double dx = target.getX() - cx;
            double dy = (target.getY() + target.getBbHeight() * 0.5) - cy;
            double dz = target.getZ() - cz;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq > radiusSq) continue;
            double dist = Math.sqrt(distSq);
            double falloff = 1.0 - (dist / radius) * 0.55;
            double hLen = Math.hypot(dx, dz);
            double nx = hLen > 1.0E-4 ? dx / hLen : 1.0;
            double nz = hLen > 1.0E-4 ? dz / hLen : 0.0;
            target.push(nx * horizontalForce * falloff, verticalForce * falloff, nz * horizontalForce * falloff);
            target.needsSync = true;
        }

        // Send crisp expanding white shockwave ring to tracking players
        CrystalWavePayload payload = new CrystalWavePayload(cx, cy, cz, (float) radius);
        for (ServerPlayer player : PlayerLookup.around(level, new Vec3(cx, cy, cz), 96.0)) {
            if (ServerPlayNetworking.canSend(player, CrystalWavePayload.TYPE)) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    public record CrystalWavePayload(double x, double y, double z, float radius) implements CustomPacketPayload {
        public static final Type<CrystalWavePayload> TYPE = new Type<>(VanillaIdeas.id("crystal_shockwave"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CrystalWavePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, CrystalWavePayload::x,
            ByteBufCodecs.DOUBLE, CrystalWavePayload::y,
            ByteBufCodecs.DOUBLE, CrystalWavePayload::z,
            ByteBufCodecs.FLOAT, CrystalWavePayload::radius,
            CrystalWavePayload::new
        );

        @Override
        public Type<CrystalWavePayload> type() {
            return TYPE;
        }
    }
}
