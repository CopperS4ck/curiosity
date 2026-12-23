package io.github.vanillaideas.endersent;

import io.github.vanillaideas.VanillaIdeas;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Endersent boss — towering guardian of the Stronghold End Portal.
 * Uses a server-authoritative FSM with weighted combat decisions, 6-stage melee timings,
 * a jump-dodged Shockwave ring, purple-eye counterattack with 3 intelligent illusions,
 * an unskippable 50% Enderman trial, and a Delirium-inspired Rage Mode at 25% HP.
 */
public final class EndersentEntity extends Monster {
    public static final byte ACTION_IDLE = 0;
    public static final byte ACTION_IDLE_SMASH = 1;
    public static final byte ACTION_INTRO_ROAR = 2;
    public static final byte ACTION_ATTACK_RIGHT = 3;
    public static final byte ACTION_ATTACK_LEFT = 4;
    public static final byte ACTION_ATTACK_SWEEP = 5;
    public static final byte ACTION_ATTACK_OVERHEAD = 6;
    public static final byte ACTION_SLAM_BOTH = 7;
    public static final byte ACTION_FEINT = 8;
    public static final byte ACTION_TELEPORT_STRIKE = 9;
    public static final byte ACTION_COUNTER = 10;
    public static final byte ACTION_PHASE_ROAR = 11;
    public static final byte ACTION_RAGE_ROAR = 12;
    public static final byte ACTION_DYING = 13;
    public static final byte ACTION_SHOCKWAVE_SLAM = 14;
    public static final byte ACTION_COUNTER_TRIGGER = 15;

    // Rage combo IDs
    private static final int COMBO_NONE = 0;
    private static final int COMBO_PHANTOM_FLANK = 1;   // Feint -> side blink -> backstab strike
    private static final int COMBO_EYE_TRAP = 2;        // Front blink -> counter stance -> illusions/flank
    private static final int COMBO_CATACLYSM_RING = 3;  // Sweep -> center blink -> shockwave slam
    private static final int COMBO_DELIRIUM_BLINKS = 4; // Rapid decoy blinks -> reappear near player -> dual slam
    private static final int COMBO_ILLUSION_SURGE = 5;  // Chaos illusions + flank blink -> overhead crush
    private static final int COMBO_RELENTLESS_BLITZ = 6;// Right -> Left -> side blink -> Sweep

    private static final Identifier PHASE2_SPEED_ID = VanillaIdeas.id("endersent_awakening_speed");
    private static final Identifier PHASE3_SPEED_ID = VanillaIdeas.id("endersent_rage_speed");
    private static final AttributeModifier PHASE2_SPEED = new AttributeModifier(
        PHASE2_SPEED_ID, EndersentBalance.PHASE2_SPEED_BONUS, AttributeModifier.Operation.ADD_VALUE
    );
    private static final AttributeModifier PHASE3_SPEED = new AttributeModifier(
        PHASE3_SPEED_ID, EndersentBalance.PHASE3_SPEED_BONUS, AttributeModifier.Operation.ADD_VALUE
    );

    private static final int MAX_SAVED_CONTRIBUTORS = 128;
    private final java.util.Set<UUID> defeatContributors = new java.util.HashSet<>();
    private boolean suppressedAdvancement = false;
    private static final Identifier ADVANCEMENT_DEFEATED = VanillaIdeas.id("guardian_defeated");

    private static final EntityDataAccessor<Byte> DATA_ACTION = SynchedEntityData.defineId(EndersentEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_ACTION_SEQ = SynchedEntityData.defineId(EndersentEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_EYE_PURPLE = SynchedEntityData.defineId(EndersentEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_IN_COMBAT = SynchedEntityData.defineId(EndersentEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> DATA_PHASE = SynchedEntityData.defineId(EndersentEntity.class, EntityDataSerializers.BYTE);

    private static final EntityDataAccessor<Integer> DATA_PARTICIPANTS = SynchedEntityData.defineId(EndersentEntity.class, EntityDataSerializers.INT);
    private static final int MAX_SCALED_PARTICIPANTS = 16;

    private final ServerBossEvent bossEvent = (ServerBossEvent) new ServerBossEvent(
        UUID.randomUUID(),
        net.minecraft.network.chat.Component.translatable("entity.vanilla_ideas.endersent"),
        BossEvent.BossBarColor.PURPLE,
        BossEvent.BossBarOverlay.NOTCHED_6
    ).setDarkenScreen(false);

    // Reusable collections & mutable positions to eliminate per-tick heap allocations
    private final Set<UUID> activeMusicListeners = new HashSet<>(8);
    private final Set<UUID> trackedBossBarPlayers = new HashSet<>(8);
    private final IntOpenHashSet shockwaveHitPlayers = new IntOpenHashSet(8);
    private final List<UUID> activeIllusionIds = new ArrayList<>(3);
    private final List<UUID> scratchUuidRemoval = new ArrayList<>(8);
    private final BlockPos.MutableBlockPos scratchBelow = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos scratchCol = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos scratchWater = new BlockPos.MutableBlockPos();
    private static final int MAX_EVAPORATE_WATER_BLOCKS = 24;
    private static final int WATER_SCAN_RADIUS = 6;
    private final long[] waterQueue = new long[32];
    private final long[] waterFound = new long[32];
    private final LongOpenHashSet waterVisited = new LongOpenHashSet(48);

    private @Nullable BlockPos arenaCenter;
    private @Nullable BoundingBox arenaBounds;
    private @Nullable BoundingBox pendingPortalLock;
    private @Nullable UUID linkedSanctumId;
    private boolean hasArena;
    private boolean portalUnlocked;

    // FSM combat & cooldown state
    private int actionTicks;
    private boolean actionHitApplied;
    private int shockwaveSlamsRemaining;
    private int feintTicks;
    private int lastFlank = 1;
    private boolean flankAttackPending;
    private int globalCooldown;
    private int slamCooldown;
    private int shockwaveCooldown;
    private int teleportCooldown;
    private int feintCooldown;
    private int counterCooldown;
    private int projectileDodgeCooldown;
    private int idleSmashCooldown = 140;
    private int nextAttackVariant;
    private int recoveryPauseTicks;
    private int outOfCombatTicks;
    private int pathRecalcDelay;
    private int failedPathBackoff;
    private int targetSearchDelay;
    private int stuckPathTicks;
    private int targetSwitchCooldown;
    private int teleportsThisTick;
    private float lastSyncedBossProgress = -1.0F;
    private boolean lastSyncedBossVisible;

    // Step sound cadence synced to physical stride distance (~1.52 blocks/step)
    private double stepDistanceAccum;
    private double prevTickX;
    private double prevTickZ;
    private boolean hasPrevTickPos;

    // Rage multi-step combo state
    private int activeComboId = COMBO_NONE;
    private int activeComboStep;
    private int comboStepDelay;
    private int lastComboId = COMBO_NONE;
    private byte lastAttackChoice = ACTION_IDLE;

    // Expanding ground Shockwave state
    private boolean shockwaveActive;
    private double shockwaveCenterX;
    private double shockwaveCenterY;
    private double shockwaveCenterZ;
    private int shockwaveAge;
    private double shockwaveFront;

    // Phase & 50% Trial state (persisted)
    private boolean trialTriggered;
    private boolean trialPending;
    private boolean trialActive;
    private @Nullable UUID trialMinion1;
    private @Nullable UUID trialMinion2;
    private boolean trialMinion1Defeated;
    private boolean trialMinion2Defeated;
    private @Nullable BlockPos trialMinion1Pos;
    private @Nullable BlockPos trialMinion2Pos;
    private int minion1MissingLoadedTicks;
    private int minion2MissingLoadedTicks;
    private boolean rageTriggered;

    // Death state (persisted)
    private boolean dyingState;
    private int dyingTicks;
    private boolean eyeDropped;

    private static final byte[] MELEE_VARIANTS = {
        ACTION_ATTACK_RIGHT, ACTION_ATTACK_LEFT, ACTION_ATTACK_SWEEP, ACTION_ATTACK_OVERHEAD
    };
    private static final byte[] ILLUSION_ROLES = {
        EndersentIllusionEntity.ROLE_MIMIC,
        EndersentIllusionEntity.ROLE_RUSH_VANISH,
        EndersentIllusionEntity.ROLE_FLANK_SWAP
    };

    // Client-side animation timing anchor
    private int clientLastSeq = -1;
    private int clientActionStartTick;

    public EndersentEntity(EntityType<? extends EndersentEntity> type, Level level) {
        super(type, level);
        this.xpReward = EndersentBalance.XP_REWARD;
        this.setPathfindingMalus(PathType.WATER, -1.0F);
        this.setPathfindingMalus(PathType.LAVA, 0.0F);
    }

    private static float configuredAttackDamage(float damage) {
        return damage * (float) io.github.vanillaideas.config.IdeasConfig.server().bossDamageMultiplier;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, EndersentBalance.MAX_HEALTH)
            .add(Attributes.ATTACK_DAMAGE, EndersentBalance.BASE_ATTACK_DAMAGE)
            .add(Attributes.MOVEMENT_SPEED, EndersentBalance.BASE_MOVEMENT_SPEED)
            .add(Attributes.KNOCKBACK_RESISTANCE, EndersentBalance.KNOCKBACK_RESISTANCE)
            .add(Attributes.FOLLOW_RANGE, EndersentBalance.FOLLOW_RANGE)
            .add(Attributes.STEP_HEIGHT, EndersentBalance.STEP_HEIGHT);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ACTION, ACTION_IDLE);
        builder.define(DATA_ACTION_SEQ, 0);
        builder.define(DATA_EYE_PURPLE, false);
        builder.define(DATA_IN_COMBAT, false);
        builder.define(DATA_PHASE, (byte) 1);
        builder.define(DATA_PARTICIPANTS, 1);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(6, new IdleStrollGoal(this));
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 16.0F));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    public byte currentAction() {
        return this.entityData.get(DATA_ACTION);
    }

    public int actionSequence() {
        return this.entityData.get(DATA_ACTION_SEQ);
    }

    public boolean isEyePurple() {
        return this.entityData.get(DATA_EYE_PURPLE);
    }

    public boolean isInCombat() {
        return this.entityData.get(DATA_IN_COMBAT);
    }

    public float scaleEncounterHealth(float baseHealth) {
        return baseHealth * this.entityData.get(DATA_PARTICIPANTS);
    }

    private void updateEncounterHealth(ServerLevel level) {
        int previous = this.entityData.get(DATA_PARTICIPANTS);
        if (level.players().size() <= previous || previous == MAX_SCALED_PARTICIPANTS) {
            return;
        }
        double radius = EndersentBalance.ARENA_RADIUS;
        double radiusSq = radius * radius;
        double centerX = arenaCenter == null ? this.getX() : arenaCenter.getX() + 0.5;
        double centerY = arenaCenter == null ? this.getY() : arenaCenter.getY();
        double centerZ = arenaCenter == null ? this.getZ() : arenaCenter.getZ() + 0.5;
        double maxDy = radius + 12.0;
        int participants = 0;
        for (ServerPlayer player : level.players()) {
            double x = player.getX() - centerX;
            double z = player.getZ() - centerZ;
            if (canEngage(player)
                && Math.abs(player.getY() - centerY) <= maxDy
                && x * x + z * z <= radiusSq
                && isInsideArena(player.getX(), player.getZ())) {
                if (++participants == MAX_SCALED_PARTICIPANTS) {
                    break;
                }
            }
        }
        int peak = Math.clamp(participants, 1, MAX_SCALED_PARTICIPANTS);
        if (peak > previous) {
            float remaining = this.getHealth() / this.getMaxHealth();
            this.entityData.set(DATA_PARTICIPANTS, peak);
            this.setHealth(this.getMaxHealth() * remaining);
        }
    }

    public boolean isContactStrike() {
        return switch (currentAction()) {
            case ACTION_ATTACK_RIGHT, ACTION_ATTACK_LEFT, ACTION_ATTACK_SWEEP,
                ACTION_ATTACK_OVERHEAD, ACTION_TELEPORT_STRIKE, ACTION_SLAM_BOTH -> true;
            default -> false;
        };
    }

    public byte phase() {
        return this.entityData.get(DATA_PHASE);
    }

    public boolean isDyingState() {
        return dyingState || currentAction() == ACTION_DYING;
    }

    public boolean isTrialActive() {
        return trialActive;
    }

    public boolean isShockwaveActive() {
        return shockwaveActive;
    }

    void triggerShockwaveForTest(ServerLevel level) {
        performShockwaveImpact(level);
    }

    void setCounterStanceForTest() {
        setEyePurpleSynced(true);
        setAction(ACTION_COUNTER);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (DATA_ACTION_SEQ.equals(accessor) && this.level().isClientSide()) {
            int seq = actionSequence();
            if (seq != clientLastSeq) {
                clientLastSeq = seq;
                clientActionStartTick = this.tickCount;
            }
        }
    }

    public float clientActionAge(float partialTicks) {
        return Math.max(0.0F, (this.tickCount - clientActionStartTick) + partialTicks);
    }

    void bindPortalRoom(BoundingBox portalRoom) {
        pendingPortalLock = portalRoom;
    }

    public void bindSanctum(BlockPos center, UUID sanctumId) {
        bindSanctum(center, sanctumId, null);
    }

    public void bindSanctum(BlockPos center, UUID sanctumId, @Nullable BoundingBox bounds) {
        this.arenaBounds = bounds;
        this.arenaCenter = center.immutable();
        this.linkedSanctumId = sanctumId;
        this.hasArena = true;
    }

    public UUID portalGuardianId() {
        return this.linkedSanctumId != null ? this.linkedSanctumId : this.getUUID();
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(
        ServerLevelAccessor level,
        DifficultyInstance difficulty,
        EntitySpawnReason reason,
        @Nullable SpawnGroupData spawnData
    ) {
        this.setPersistenceRequired();
        if (!hasArena) {
            this.arenaCenter = this.blockPosition();
            this.hasArena = true;
        }
        return super.finalizeSpawn(level, difficulty, reason, spawnData);
    }

    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean startRiding(Entity vehicle, boolean force, boolean sendEvent) {
        return false;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean isSensitiveToWater() {
        return false;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return !trialActive && !trialPending && !isDyingState();
    }

    @Override
    protected void doPush(Entity entity) {
        if (!trialActive && !trialPending && !isDyingState()) {
            super.doPush(entity);
        }
    }

    /**
     * Called from ServerLivingEntityEvents.AFTER_DEATH when a summoned trial Enderman dies.
     */
    public void onTrialMinionKilled(UUID minionId, DamageSource source) {
        if (minionId.equals(trialMinion1)) {
            trialMinion1Defeated = true;
        } else if (minionId.equals(trialMinion2)) {
            trialMinion2Defeated = true;
        } else {
            return;
        }
        recordDefeatContributor(source);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (isDyingState()) {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurtServer(level, source, amount);
        }
        if (trialPending || trialActive || currentAction() == ACTION_PHASE_ROAR || this.isInvulnerableTo(level, source)) {
            return false;
        }
        if (source.is(DamageTypeTags.IS_DROWNING) || source.is(DamageTypeTags.IS_FIRE)) {
            return false;
        }

        byte action = currentAction();

        // Purple-Eye Counterattack window (3.0s) or active counter flash burst
        if (action == ACTION_COUNTER) {
            if (source.getEntity() instanceof Player p && !source.is(DamageTypeTags.IS_EXPLOSION) && !source.is(DamageTypeTags.BYPASSES_COOLDOWN)) {
                triggerCounterattackPenalty(level, p);
            }
            return false;
        }
        if (action == ACTION_COUNTER_TRIGGER) {
            return false;
        }

        // Enderman-style projectile dodge with fair cooldown & per-tick teleport cap
        if (source.is(DamageTypeTags.IS_PROJECTILE)) {
            if (projectileDodgeCooldown <= 0
                && teleportsThisTick < EndersentBalance.MAX_TELEPORTS_PER_TICK
                && recoveryPauseTicks == 0 && !isUninterruptibleAction(action)
                && trySafeArenaTeleport(level, getTarget(), false)) {
                projectileDodgeCooldown = phase() >= 3
                    ? EndersentBalance.PROJECTILE_DODGE_COOLDOWN_RAGE
                    : EndersentBalance.PROJECTILE_DODGE_COOLDOWN_NORMAL;
                return false;
            }
        }

        // Aggro immediately when damaged out of combat
        if (!isInCombat() && source.getEntity() instanceof LivingEntity attacker && canEngage(attacker)) {
            beginCombat(level, attacker, false);
        } else if (isInCombat() && targetSwitchCooldown <= 0 && source.getEntity() instanceof Player attacker && canEngage(attacker)) {
            // Switch attention fairly in multiplayer when another player hits from closer range
            LivingEntity cur = getTarget();
            if (cur == null || this.distanceToSqr(attacker) + 4.0 < this.distanceToSqr(cur)) {
                setTarget(attacker);
                targetSwitchCooldown = 40;
            }
        }

        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && !trialPending && !trialActive) {
            updatePhaseProgression(level);
        }
        return hurt;
    }

    /**
     * Intercepts actual post-mitigation damage (after armor, shield blocking, enchantments, and cooldown frames)
     * so 50% Trial phase threshold is evaluated accurately and cannot be bypassed or prematurely forced.
     */
    @Override
    protected void actuallyHurt(ServerLevel level, DamageSource source, float damage) {
        float priorHealth = this.getHealth();
        super.actuallyHurt(level, source, damage);
        if (this.getHealth() < priorHealth) recordDefeatContributor(source);
        if (!trialTriggered && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            float halfHp = this.getMaxHealth() * EndersentBalance.TRIAL_HP_RATIO;
            if (this.getHealth() <= halfHp) {
                this.setHealth(halfHp);
                this.trialTriggered = true;
                this.trialPending = true;
                beginTrialPhase(level);
            }
        }
    }

    @Override
    public void die(DamageSource source) {
        if (this.level() instanceof ServerLevel server) {
            if (source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)
                || source.is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD)) {
                defeatContributors.clear();
                suppressedAdvancement = true;
            } else {
                suppressedAdvancement = false;
                recordDefeatContributor(source);
            }
            if (!trialTriggered && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                float halfHp = this.getMaxHealth() * EndersentBalance.TRIAL_HP_RATIO;
                this.setHealth(halfHp);
                this.trialTriggered = true;
                this.trialPending = true;
                beginTrialPhase(server);
                return;
            }
            if (!isDyingState()) {
                beginCustomDeath(server);
                return;
            }
            super.die(source);
        }
    }

    @Override
    public void onBelowWorld() {
        if (this.level() instanceof ServerLevel server) {
            releasePortalAndMinions(server);
        }
        super.onBelowWorld();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (this.level() instanceof ServerLevel server && reason.shouldDestroy()) {
            releasePortalAndMinions(server);
        }
        super.remove(reason);
    }

    private void releasePortalAndMinions(ServerLevel server) {
        clearOwnedIllusions(server);
        EndersentContent.untrackTrialMinion(trialMinion1);
        EndersentContent.untrackTrialMinion(trialMinion2);
        if (!portalUnlocked) {
            portalUnlocked = true;
            EndersentPortalProtection.onGuardianDefeated(server, portalGuardianId());
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) {
            spawnClientAmbientParticles();
            return;
        }

        teleportsThisTick = 0;
        ServerLevel server = (ServerLevel) this.level();
        if (pendingPortalLock != null && arenaCenter != null && linkedSanctumId != null) {
            EndersentPortalProtection.registerGuardianLock(server, pendingPortalLock, arenaCenter, linkedSanctumId);
            pendingPortalLock = null;
        }

        if (isDyingState()) {
            tickCustomDeath(server);
            return;
        }

        if (isInCombat() && this.tickCount % 20 == 0) {
            updateEncounterHealth(server);
        }

        // Keep step sound synchronized with real physical stride distance
        updateSynchronizedFootsteps();

        // Advance active expanding ground shockwave even if boss starts a follow-up action
        if (shockwaveActive) {
            tickShockwave(server);
        }

        // Evaporate pure water every 4 ticks when touching water (never breaks waterlogged blocks)
        if (this.isInWater() && this.tickCount % 4 == 0) {
            clearNearbyPureWater(server);
        }

        // Enforce eye-color invariant: purple eye ONLY exists during counterattack or dying flicker
        byte act = currentAction();
        if (act != ACTION_COUNTER && act != ACTION_COUNTER_TRIGGER && isEyePurple()) {
            setEyePurpleSynced(false);
        }

        // Recover cleanly if reloaded mid-trial entry roar
        if (trialPending && !trialActive && act != ACTION_PHASE_ROAR) {
            beginTrialPhase(server);
        }

        if (trialActive) {
            tickTrialIntermission(server);
            syncBossBarAndMusic(server);
            return;
        }

        // Periodic arena tether check
        if (hasArena && arenaCenter != null && this.tickCount % 16 == 0) {
            double maxR = EndersentBalance.ARENA_RADIUS + 4.0;
            if (this.blockPosition().distSqr(arenaCenter) > maxR * maxR
                || !isInsideArena(this.getX(), this.getZ())) {
                teleportToSafeNearCenter(server);
            }
        }

        if (!isInCombat() && act != ACTION_COUNTER_TRIGGER) {
            tickIdle(server);
        } else {
            tickCombatFsm(server);
        }

        syncBossBarAndMusic(server);
    }

    private void updateSynchronizedFootsteps() {
        if (!hasPrevTickPos) {
            prevTickX = getX();
            prevTickZ = getZ();
            hasPrevTickPos = true;
            return;
        }
        double dx = getX() - prevTickX;
        double dz = getZ() - prevTickZ;
        prevTickX = getX();
        prevTickZ = getZ();

        if (!onGround() || trialActive || isInvisible()) {
            return;
        }
        double moved = Math.hypot(dx, dz);
        if (moved > 0.01 && moved < 1.5) {
            stepDistanceAccum += moved;
            if (stepDistanceAccum >= 1.52) {
                stepDistanceAccum -= 1.52;
                float pitch = 0.88F + random.nextFloat() * 0.14F;
                float vol = phase() >= 3 ? 0.90F : 0.78F;
                this.playSound(EndersentContent.SOUND_STEP, vol, pitch);
            }
        }
    }

    private void tickIdle(ServerLevel level) {
        if (currentAction() == ACTION_IDLE_SMASH) {
            actionTicks++;
            if (actionTicks == 13) {
                playSound(EndersentContent.SOUND_SLAM, 0.85F, 0.88F + random.nextFloat() * 0.12F);
                spawnFloorImpactParticles(level, this.position(), 8);
            }
            if (actionTicks >= 26) {
                setAction(ACTION_IDLE);
            }
        } else {
            if (--idleSmashCooldown <= 0) {
                idleSmashCooldown = 180 + random.nextInt(160);
                setAction(ACTION_IDLE_SMASH);
            }
        }

        if (this.tickCount % 5 == 0) {
            Player candidate = findEngageablePlayer(level, EndersentBalance.ENGAGE_RADIUS);
            if (candidate != null && (getSensing().hasLineOfSight(candidate) || distanceToSqr(candidate) < 8.5 * 8.5)) {
                beginCombat(level, candidate, true);
            }
        }
    }

    private void beginCombat(ServerLevel level, LivingEntity target, boolean withRoar) {
        setInCombatSynced(true);
        this.setTarget(target);
        updateEncounterHealth(level);
        this.outOfCombatTicks = 0;
        this.globalCooldown = 12;
        this.slamCooldown = 60;
        this.shockwaveCooldown = 140;
        this.teleportCooldown = 70;
        this.feintCooldown = 95;
        this.counterCooldown = 120;
        this.projectileDodgeCooldown = 0;
        this.activeComboId = COMBO_NONE;
        this.activeComboStep = 0;
        this.comboStepDelay = 0;
        if (withRoar) {
            setAction(ACTION_INTRO_ROAR);
            this.playSound(EndersentContent.SOUND_ROAR, 1.35F, 0.92F);
        } else {
            setAction(ACTION_IDLE);
        }
        syncBossBarAndMusicImmediate(level);
    }

    private void tickMeleeAttack(ServerLevel level, @Nullable LivingEntity target, byte action) {
        if (target != null) lookAtEntity(target);
        this.getNavigation().stop();
        boolean fast = phase() >= 3;
        int windupCueTick = fast ? 3 : 4;
        int hitTick = switch (action) {
            case ACTION_ATTACK_SWEEP, ACTION_ATTACK_OVERHEAD -> fast ? 9 : 12;
            default -> fast ? 8 : 11;
        };
        int totalTicks = switch (action) {
            case ACTION_ATTACK_SWEEP, ACTION_ATTACK_OVERHEAD -> fast ? 18 : 24;
            default -> fast ? 17 : 22;
        };
        if (actionTicks == windupCueTick) {
            playSound(EndersentContent.SOUND_ATTACK_ALT, 0.55F, 0.85F + random.nextFloat() * 0.1F);
        }
        if (actionTicks == hitTick && !actionHitApplied) {
            actionHitApplied = true;
            performMeleeStrike(level, action);
        }
        if (actionTicks >= totalTicks) {
            finishActionToComboOrIdle(phaseCooldown(13, 9, 6));
        }
    }

    private void tickDualSlam(ServerLevel level, @Nullable LivingEntity target) {
        if (target != null) lookAtEntity(target);
        this.getNavigation().stop();
        boolean fast = phase() >= 3;
        int slamTick = EndersentBalance.dualSlamImpact(fast);
        int endTick = fast ? 24 : 28;
        if (actionTicks == 4) {
            playSound(EndersentContent.SOUND_ATTACK_ALT, 0.85F, 0.78F);
        }
        if (actionTicks == slamTick && !actionHitApplied) {
            actionHitApplied = true;
            performDualSlamImpact(level, true);
        }
        if (actionTicks >= endTick) {
            finishActionToComboOrIdle(phaseCooldown(22, 16, 12));
        }
    }

    private void tickShockwaveAttack(ServerLevel level, @Nullable LivingEntity target) {
        this.getNavigation().stop();
        this.setDeltaMovement(0.0, this.getDeltaMovement().y, 0.0);
        if (actionTicks == 1 && target != null) {
            this.setYRot((float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90.0F);
        }
        boolean rage = phase() >= 3;
        int hitTick = rage ? EndersentBalance.SHOCKWAVE_WINDUP_RAGE_TICKS : EndersentBalance.SHOCKWAVE_WINDUP_NORMAL_TICKS;
        int endTick = rage ? EndersentBalance.SHOCKWAVE_TOTAL_RAGE_TICKS : EndersentBalance.SHOCKWAVE_TOTAL_NORMAL_TICKS;
        if (target != null && actionTicks < hitTick - 4) {
            lookAtEntity(target);
        }
        if (actionTicks == hitTick - EndersentBalance.SHOCKWAVE_CUE_LEAD) {
            float pitch = 0.82F + (3 - shockwaveSlamsRemaining) * 0.09F;
            this.playSound(EndersentContent.SOUND_ATTACK_ALT, 1.1F, pitch);
            level.sendParticles(
                ParticleTypes.REVERSE_PORTAL,
                getX(), getY() + 3.4, getZ(), 10, 0.85, 0.45, 0.85, 0.08
            );
        }
        if (actionTicks == hitTick && !actionHitApplied) {
            actionHitApplied = true;
            performShockwaveImpact(level);
        }
        if (actionTicks >= endTick) {
            if (target != null && shockwaveSlamsRemaining > 1) {
                shockwaveSlamsRemaining--;
                restartAction(ACTION_SHOCKWAVE_SLAM);
            } else {
                finishActionToComboOrIdle(phaseCooldown(24, 14, 9));
                recoveryPauseTicks = EndersentBalance.SHOCKWAVE_FINAL_RECOVERY;
            }
        }
    }

    private void tickCombatFsm(ServerLevel level) {
        LivingEntity target = validateOrFindTarget(level);
        if (target != null) {
            outOfCombatTicks = 0;
            if (phase() >= 3 && currentAction() != ACTION_RAGE_ROAR && this.tickCount % 30 == 0) {
                spawnIllusionTrio(level, target);
            }
        }

        if (projectileDodgeCooldown > 0) projectileDodgeCooldown--;
        if (targetSwitchCooldown > 0) targetSwitchCooldown--;

        byte action = currentAction();
        actionTicks++;

        if (tickActiveAction(level, target, action)) {
            return;
        }

        if (target == null) {
            if (++outOfCombatTicks >= 100) {
                exitCombatToIdle(level);
            }
            return;
        }

        // Decrement active cooldowns while idle/moving
        if (globalCooldown > 0) globalCooldown--;
        if (slamCooldown > 0) slamCooldown--;
        if (shockwaveCooldown > 0) shockwaveCooldown--;
        if (teleportCooldown > 0) teleportCooldown--;
        if (feintCooldown > 0) feintCooldown--;
        if (counterCooldown > 0) counterCooldown--;

        if (recoveryPauseTicks > 0) {
            recoveryPauseTicks--;
            this.getNavigation().stop();
            lookAtEntity(target);
            return;
        }

        // Execute multi-step Rage Mode combos
        if (activeComboId != COMBO_NONE) {
            if (comboStepDelay > 0) {
                comboStepDelay--;
                this.getNavigation().stop();
                lookAtEntity(target);
                return;
            }
            if (advanceRageCombo(level, target)) {
                return;
            }
        }

        // Anti-pillar & stuck navigation recovery
        double distSq = this.distanceToSqr(target);
        if (this.getNavigation().isDone() && distSq > 20.0) {
            stuckPathTicks++;
        } else {
            stuckPathTicks = 0;
        }
        if (teleportCooldown <= 0 && (target.getY() > this.getY() + 2.5 || stuckPathTicks > 22)) {
            if (tryTeleportNearHeight(level, target)) {
                teleportCooldown = 65;
                stuckPathTicks = 0;
                return;
            }
        }

        // Recalculate path efficiently with adaptive backoff when pathing repeatedly fails
        if (--pathRecalcDelay <= 0) {
            if (distSq > 7.5 || this.getNavigation().isDone()) {
                boolean started = this.getNavigation().moveTo(target, 1.0);
                if (started) {
                    failedPathBackoff = 0;
                    pathRecalcDelay = distSq > 64.0 ? 7 : 5;
                } else {
                    failedPathBackoff = Math.min(24, failedPathBackoff + 6);
                    pathRecalcDelay = 6 + failedPathBackoff;
                }
            } else {
                pathRecalcDelay = distSq > 64.0 ? 7 : 5;
            }
        }
        lookAtEntity(target);

        if (globalCooldown > 0) {
            return;
        }

        // Weighted decision logic
        byte phase = phase();
        if (phase >= 3 && distSq <= 225.0 && tryStartWeightedRageCombo(distSq)) {
            advanceRageCombo(level, target);
            return;
        }

        // Shockwave attack available in all phases with phase-scaled cooldown
        if (shockwaveCooldown <= 0 && distSq <= 121.0 && distSq >= 6.0 && random.nextFloat() < (phase >= 3 ? 0.34F : 0.28F)) {
            shockwaveCooldown = phase >= 3
                ? random.nextIntBetweenInclusive(EndersentBalance.SHOCKWAVE_COOLDOWN_RAGE_MIN, EndersentBalance.SHOCKWAVE_COOLDOWN_RAGE_MAX)
                : EndersentBalance.SHOCKWAVE_COOLDOWN_NORMAL;
            setAction(ACTION_SHOCKWAVE_SLAM);
            return;
        }

        // Counterattack provocation (3s Purple Chest Eye)
        if (counterCooldown <= 0 && distSq <= 56.0 && random.nextFloat() < (phase == 1 ? 0.22F : (phase == 2 ? 0.28F : 0.34F))) {
            counterCooldown = phaseCooldown(240, 175, 130);
            setEyePurpleSynced(true);
            setAction(ACTION_COUNTER);
            this.playSound(EndersentContent.SOUND_COUNTER, 1.15F, 0.96F);
            return;
        }

        // Gap-closing Teleport Strike
        if (teleportCooldown <= 0 && distSq > 19.0 && distSq <= 256.0 && random.nextFloat() < (phase == 1 ? 0.35F : 0.54F)) {
            teleportCooldown = phaseCooldown(105, 72, 48);
            setAction(ACTION_TELEPORT_STRIKE);
            return;
        }

        // Close-range melee decisions
        if (distSq <= 17.5) {
            if (feintCooldown <= 0 && random.nextFloat() < (phase == 1 ? 0.14F : 0.24F)) {
                feintCooldown = phaseCooldown(115, 77, 54);
                setAction(ACTION_FEINT);
                return;
            }
            if (slamCooldown <= 0 && random.nextFloat() < 0.34F) {
                slamCooldown = phaseCooldown(120, 85, 65);
                setAction(ACTION_SLAM_BOTH);
                return;
            }
            chooseNonRepeatingMeleeAttack();
        }
    }

    private boolean tickActiveAction(ServerLevel level, @Nullable LivingEntity target, byte action) {
        switch (action) {
            case ACTION_INTRO_ROAR -> {
                this.getNavigation().stop();
                if (target != null) lookAtEntity(target);
                if (actionTicks >= 8 && actionTicks <= 20 && (actionTicks & 3) == 0) {
                    level.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY() + 3.85, getZ(), 4, 0.35, 0.25, 0.35, 0.05);
                }
                if (actionTicks >= 28) {
                    setAction(ACTION_IDLE);
                    globalCooldown = 10;
                }
                return true;
            }
            case ACTION_PHASE_ROAR -> {
                this.getNavigation().stop();
                if (actionTicks == 15) {
                    performDualSlamImpact(level, false);
                }
                if (actionTicks >= 16 && actionTicks <= 24 && (actionTicks & 3) == 0) {
                    level.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY() + 3.85, getZ(), 5, 0.4, 0.25, 0.4, 0.06);
                }
                if (actionTicks >= 28) {
                    finishTrialEntry(level);
                }
                return true;
            }
            case ACTION_RAGE_ROAR -> {
                this.getNavigation().stop();
                if (actionTicks == 18) {
                    performDualSlamImpact(level, true);
                    spawnFloorImpactParticles(level, this.position(), 22);
                }
                if (actionTicks >= 19 && actionTicks <= 32 && (actionTicks & 3) == 0) {
                    level.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY() + 3.85, getZ(), 6, 0.45, 0.3, 0.45, 0.08);
                }
                if (actionTicks >= 38) {
                    setAction(ACTION_IDLE);
                    globalCooldown = 12;
                }
                return true;
            }
            case ACTION_ATTACK_RIGHT, ACTION_ATTACK_LEFT, ACTION_ATTACK_SWEEP, ACTION_ATTACK_OVERHEAD -> {
                tickMeleeAttack(level, target, action);
                return true;
            }
            case ACTION_SLAM_BOTH -> {
                tickDualSlam(level, target);
                return true;
            }
            case ACTION_SHOCKWAVE_SLAM -> {
                tickShockwaveAttack(level, target);
                return true;
            }
            case ACTION_FEINT -> {
                if (target != null) {
                    lookAtEntity(target);
                    if (actionTicks == 1) {
                        teleportBehindTarget(level, target);
                    }
                }
                this.getNavigation().stop();
                if (actionTicks == 2) {
                    this.playSound(EndersentContent.SOUND_ATTACK_ALT, 0.65F, 1.06F);
                }
                if (actionTicks >= feintTicks) {
                    if (activeComboId == COMBO_NONE && target != null) {
                        flankAttackPending = true;
                        setAction(ACTION_TELEPORT_STRIKE);
                    } else {
                        flankAttackPending = target != null;
                        finishActionToComboOrIdle(5);
                    }
                }
                return true;
            }
            case ACTION_TELEPORT_STRIKE -> {
                if (target != null) lookAtEntity(target);
                this.getNavigation().stop();
                if (actionTicks == 1 && target != null) {
                    if (!flankAttackPending || !teleportToFlank(level, target)) {
                        teleportBehindTarget(level, target);
                    }
                    flankAttackPending = false;
                }
                boolean fast = phase() >= 3;
                int strikeTick = fast ? 12 : 14;
                int finishTick = fast ? 20 : 24;
                if (actionTicks == 4) {
                    this.playSound(EndersentContent.SOUND_ATTACK_ALT, 0.86F, 0.89F);
                }
                if (actionTicks == strikeTick && !actionHitApplied) {
                    actionHitApplied = true;
                    performMeleeStrike(level, ACTION_TELEPORT_STRIKE);
                }
                if (actionTicks >= finishTick) {
                    finishActionToComboOrIdle(phaseCooldown(16, 11, 7));
                }
                return true;
            }
            case ACTION_COUNTER -> {
                this.getNavigation().stop();
                if (target != null) lookAtEntity(target);
                if (actionTicks % 5 == 0) {
                    level.sendParticles(
                        ParticleTypes.REVERSE_PORTAL,
                        getX(), getY() + 2.2, getZ(), 5, 0.65, 1.0, 0.65, 0.07
                    );
                }
                if (actionTicks >= EndersentBalance.COUNTER_DURATION_TICKS) {
                    setEyePurpleSynced(false);
                    finishActionToComboOrIdle(phaseCooldown(14, 10, 8));
                }
                return true;
            }
            case ACTION_COUNTER_TRIGGER -> {
                this.getNavigation().stop();
                if (target != null) lookAtEntity(target);
                if (actionTicks == 8) {
                    setEyePurpleSynced(false);
                    trySafeArenaTeleport(level, target, false);
                    spawnIllusionTrio(level, target != null ? target : this);
                }
                if (actionTicks >= EndersentBalance.COUNTER_TRIGGER_TICKS) {
                    finishActionToComboOrIdle(10);
                }
                return true;
            }
        }
        return false;
    }

    private void chooseNonRepeatingMeleeAttack() {
        byte chosen = MELEE_VARIANTS[(nextAttackVariant++) % MELEE_VARIANTS.length];
        if (chosen == lastAttackChoice) {
            chosen = MELEE_VARIANTS[(nextAttackVariant++) % MELEE_VARIANTS.length];
        }
        lastAttackChoice = chosen;
        setAction(chosen);
    }

    private void finishActionToComboOrIdle(int idleDelay) {
        setAction(ACTION_IDLE);
        if (activeComboId != COMBO_NONE) {
            activeComboStep++;
            comboStepDelay = 4; // Crisp readable beat between combo moves
        } else {
            globalCooldown = idleDelay;
        }
    }

    private boolean tryStartWeightedRageCombo(double distSq) {
        // Weighted candidates tailored to range, cooldowns, and avoiding back-to-back repeats
        int w1 = (feintCooldown <= 0 && teleportCooldown <= 0 && distSq <= 144.0) ? 24 : 0;
        int w2 = (counterCooldown <= 0 && distSq <= 81.0) ? 22 : 0;
        int w3 = (shockwaveCooldown <= 0 && distSq <= 144.0) ? 26 : 0;
        int w4 = (teleportCooldown <= 0 && slamCooldown <= 0 && distSq <= 196.0) ? 24 : 0;
        int w5 = (activeIllusionIds.isEmpty() && counterCooldown <= 40 && distSq <= 121.0) ? 20 : 0;
        int w6 = (distSq <= 25.0) ? 25 : 0;

        if (lastComboId == COMBO_PHANTOM_FLANK) w1 = 0;
        if (lastComboId == COMBO_EYE_TRAP) w2 = 0;
        if (lastComboId == COMBO_CATACLYSM_RING) w3 = 0;
        if (lastComboId == COMBO_DELIRIUM_BLINKS) w4 = 0;
        if (lastComboId == COMBO_ILLUSION_SURGE) w5 = 0;
        if (lastComboId == COMBO_RELENTLESS_BLITZ) w6 = 0;

        int total = w1 + w2 + w3 + w4 + w5 + w6;
        if (total <= 0 || random.nextFloat() > 0.62F) {
            return false;
        }
        int roll = random.nextInt(total);
        int chosen;
        if ((roll -= w1) < 0) chosen = COMBO_PHANTOM_FLANK;
        else if ((roll -= w2) < 0) chosen = COMBO_EYE_TRAP;
        else if ((roll -= w3) < 0) chosen = COMBO_CATACLYSM_RING;
        else if ((roll -= w4) < 0) chosen = COMBO_DELIRIUM_BLINKS;
        else if ((roll -= w5) < 0) chosen = COMBO_ILLUSION_SURGE;
        else chosen = COMBO_RELENTLESS_BLITZ;

        activeComboId = chosen;
        lastComboId = chosen;
        activeComboStep = 0;
        comboStepDelay = 0;
        return true;
    }

    private boolean advanceRageCombo(ServerLevel level, LivingEntity target) {
        switch (activeComboId) {
            case COMBO_PHANTOM_FLANK -> {
                switch (activeComboStep) {
                    case 0 -> {
                        feintCooldown = 110;
                        setAction(ACTION_FEINT);
                        return true;
                    }
                    case 1 -> {
                        teleportCooldown = 85;
                        setAction(ACTION_TELEPORT_STRIKE);
                        return true;
                    }
                    case 2 -> {
                        setAction(ACTION_ATTACK_OVERHEAD);
                        return true;
                    }
                    default -> endComboWithRecovery(22);
                }
            }
            case COMBO_EYE_TRAP -> {
                switch (activeComboStep) {
                    case 0 -> {
                        teleportInFrontOfTarget(level, target, 4.5);
                        lookAtEntity(target);
                        comboStepDelay = 5;
                        activeComboStep = 1;
                        return true;
                    }
                    case 1 -> {
                        counterCooldown = 140;
                        setEyePurpleSynced(true);
                        setAction(ACTION_COUNTER);
                        this.playSound(EndersentContent.SOUND_COUNTER, 1.2F, 0.96F);
                        return true;
                    }
                    case 2 -> {
                        setAction(ACTION_TELEPORT_STRIKE);
                        return true;
                    }
                    default -> endComboWithRecovery(20);
                }
            }
            case COMBO_CATACLYSM_RING -> {
                switch (activeComboStep) {
                    case 0 -> {
                        setAction(ACTION_ATTACK_SWEEP);
                        return true;
                    }
                    case 1 -> {
                        if (arenaCenter != null) {
                            teleportToSafeNearCenter(level);
                        }
                        comboStepDelay = 6;
                        activeComboStep = 2;
                        return true;
                    }
                    case 2 -> {
                        shockwaveCooldown = random.nextIntBetweenInclusive(
                            EndersentBalance.SHOCKWAVE_COOLDOWN_RAGE_MIN,
                            EndersentBalance.SHOCKWAVE_COOLDOWN_RAGE_MAX
                        );
                        setAction(ACTION_SHOCKWAVE_SLAM);
                        return true;
                    }
                    default -> endComboWithRecovery(26);
                }
            }
            case COMBO_DELIRIUM_BLINKS -> {
                switch (activeComboStep) {
                    case 0, 1 -> {
                        trySafeArenaTeleport(level, target, true);
                        comboStepDelay = 6;
                        activeComboStep++;
                        return true;
                    }
                    case 2 -> {
                        teleportInFrontOfTarget(level, target, 3.4);
                        lookAtEntity(target);
                        comboStepDelay = 7; // Clear brief telegraph before slamming
                        activeComboStep = 3;
                        return true;
                    }
                    case 3 -> {
                        slamCooldown = 75;
                        setAction(ACTION_SLAM_BOTH);
                        return true;
                    }
                    default -> endComboWithRecovery(26);
                }
            }
            case COMBO_ILLUSION_SURGE -> {
                switch (activeComboStep) {
                    case 0 -> {
                        spawnIllusionTrio(level, target);
                        trySafeArenaTeleport(level, target, true);
                        comboStepDelay = 7;
                        activeComboStep = 1;
                        return true;
                    }
                    case 1 -> {
                        setAction(ACTION_ATTACK_OVERHEAD);
                        return true;
                    }
                    default -> endComboWithRecovery(22);
                }
            }
            case COMBO_RELENTLESS_BLITZ -> {
                switch (activeComboStep) {
                    case 0 -> {
                        setAction(ACTION_ATTACK_RIGHT);
                        return true;
                    }
                    case 1 -> {
                        setAction(ACTION_ATTACK_LEFT);
                        return true;
                    }
                    case 2 -> {
                        trySafeArenaTeleport(level, target, true);
                        comboStepDelay = 5;
                        activeComboStep = 3;
                        return true;
                    }
                    case 3 -> {
                        setAction(ACTION_ATTACK_SWEEP);
                        return true;
                    }
                    default -> endComboWithRecovery(24);
                }
            }
            default -> endComboWithRecovery(18);
        }
        return false;
    }

    private void endComboWithRecovery(int pauseTicks) {
        activeComboId = COMBO_NONE;
        activeComboStep = 0;
        comboStepDelay = 0;
        recoveryPauseTicks = pauseTicks; // Vulnerability window after intense combo
    }

    private void performMeleeStrike(ServerLevel level, byte variant) {
        SoundEvent swingSound = (variant == ACTION_ATTACK_SWEEP || variant == ACTION_TELEPORT_STRIKE)
            ? EndersentContent.SOUND_ATTACK_ALT
            : EndersentContent.SOUND_ATTACK;
        float pitch = (phase() >= 3 ? 0.96F : 0.88F) + random.nextFloat() * 0.14F;
        this.playSound(swingSound, 1.15F, pitch);

        float damage = switch (variant) {
            case ACTION_TELEPORT_STRIKE -> EndersentBalance.DAMAGE_TELEPORT_STRIKE;
            case ACTION_ATTACK_SWEEP -> EndersentBalance.DAMAGE_SWEEP;
            case ACTION_ATTACK_OVERHEAD -> EndersentBalance.DAMAGE_OVERHEAD;
            default -> EndersentBalance.DAMAGE_MELEE;
        };

        double reach = (variant == ACTION_ATTACK_SWEEP || variant == ACTION_TELEPORT_STRIKE) ? 4.4 : 4.0;
        double reachSq = reach * reach;
        double minDot = (variant == ACTION_ATTACK_SWEEP || variant == ACTION_TELEPORT_STRIKE) ? -0.15 : 0.22;

        float yawRad = this.getYRot() * Mth.DEG_TO_RAD;
        double lookX = -Mth.sin(yawRad);
        double lookZ = Mth.cos(yawRad);

        for (ServerPlayer player : level.players()) {
            if (!canEngage(player) || Math.abs(player.getY() - this.getY()) > 3.5) continue;
            double dSq = this.distanceToSqr(player);
            if (dSq > reachSq) continue;

            double dx = player.getX() - this.getX();
            double dz = player.getZ() - this.getZ();
            double len = Math.hypot(dx, dz);
            double dot = len > 1.0E-4 ? ((dx / len) * lookX + (dz / len) * lookZ) : 1.0;
            if (dot >= minDot || dSq < 4.5) {
                if (!getSensing().hasLineOfSight(player)) {
                    continue;
                }
                boolean dealt = player.hurtServer(level, this.damageSources().mobAttack(this), configuredAttackDamage(damage));
                if (dealt && (variant == ACTION_ATTACK_SWEEP || variant == ACTION_TELEPORT_STRIKE)) {
                    double kbx = len > 1.0E-4 ? (dx / len) * 0.58 : lookX * 0.58;
                    double kbz = len > 1.0E-4 ? (dz / len) * 0.58 : lookZ * 0.58;
                    player.push(kbx, 0.20, kbz);
                    player.connection.send(new ClientboundSetEntityMotionPacket(player));
                }
            }
        }
    }

    private void performDualSlamImpact(ServerLevel level, boolean dealDamage) {
        this.playSound(EndersentContent.SOUND_SLAM, 1.38F, 0.84F + random.nextFloat() * 0.1F);
        spawnFloorImpactParticles(level, this.position(), 26);
        if (!dealDamage) {
            return;
        }
        double radiusSq = 4.9 * 4.9;
        for (ServerPlayer player : level.players()) {
            if (!canEngage(player)) continue;
            double dSq = this.distanceToSqr(player);
            if (dSq <= radiusSq && Math.abs(player.getY() - this.getY()) <= 3.2) {
                player.hurtServer(level, this.damageSources().mobAttack(this), configuredAttackDamage(EndersentBalance.DAMAGE_DUAL_SLAM));
                double dx = player.getX() - this.getX();
                double dz = player.getZ() - this.getZ();
                double len = Math.hypot(dx, dz);
                double kbx = len > 1.0E-4 ? (dx / len) * 0.85 : 0.45;
                double kbz = len > 1.0E-4 ? (dz / len) * 0.85 : 0.45;
                player.push(kbx, 0.38, kbz);
                player.connection.send(new ClientboundSetEntityMotionPacket(player));
            }
        }
    }

    private void performShockwaveImpact(ServerLevel level) {
        float yawRad = this.getYRot() * Mth.DEG_TO_RAD;
        double lookX = -Mth.sin(yawRad);
        double lookZ = Mth.cos(yawRad);
        // Always anchor the shockwave to the Endersent's current position (important after Rage teleports)
        Vec3 origin = this.position().add(lookX * 1.4, 0.0, lookZ * 1.4);
        double impactX = origin.x;
        double impactY = origin.y;
        double impactZ = origin.z;

        float pitch = 0.78F + Math.max(0, 3 - shockwaveSlamsRemaining) * 0.08F;
        this.playSound(EndersentContent.SOUND_SLAM, 1.38F, pitch);
        spawnFloorImpactParticles(level, new Vec3(impactX, impactY, impactZ), 23);

        shockwaveHitPlayers.clear();

        // Direct fist impact hit for players standing close in front/under fists
        double directRadiusSq = 3.8 * 3.8;
        if (phase() == 1) {
            for (ServerPlayer player : level.players()) {
                if (!canEngage(player)) continue;
                double dx = player.getX() - impactX;
                double dz = player.getZ() - impactZ;
                if (dx * dx + dz * dz <= directRadiusSq && Math.abs(player.getY() - impactY) <= 3.0) {
                    if (shockwaveHitPlayers.add(player.getId())) {
                        player.hurtServer(level, this.damageSources().mobAttack(this), configuredAttackDamage(EndersentBalance.DAMAGE_SHOCKWAVE_DIRECT));
                        double len = Math.hypot(dx, dz);
                        double kbx = len > 1.0E-4 ? (dx / len) * 0.80 : lookX * 0.80;
                        double kbz = len > 1.0E-4 ? (dz / len) * 0.80 : lookZ * 0.80;
                        player.push(kbx, 0.36, kbz);
                        player.connection.send(new ClientboundSetEntityMotionPacket(player));
                    }
                }
            }
        }

        // Launch expanding mathematical ground ring + notify nearby clients for ring particles
        this.shockwaveCenterX = impactX;
        this.shockwaveCenterY = impactY;
        this.shockwaveCenterZ = impactZ;
        this.shockwaveAge = 0;
        long shockwaveStartTick = level.getGameTime();
        this.shockwaveFront = 0.0;
        this.shockwaveActive = true;

        for (ServerPlayer sp : level.players()) {
            double dx = sp.getX() - impactX;
            double dz = sp.getZ() - impactZ;
            if (dx * dx + dz * dz <= 48.0 * 48.0 && Math.abs(sp.getY() - impactY) <= 24.0) {
                EndersentContent.sendShockwave(
                    sp,
                    this.getId(),
                    impactX,
                    impactY,
                    impactZ,
                    (float) EndersentBalance.SHOCKWAVE_MAX_RADIUS,
                    (float) EndersentBalance.SHOCKWAVE_SPEED_PER_TICK,
                    shockwaveStartTick
                );
            }
        }
        tickShockwave(level);
    }

    private void tickShockwave(ServerLevel level) {
        double inner = shockwaveFront;
        double outer = EndersentBalance.shockwaveFront(shockwaveAge++,
            EndersentBalance.SHOCKWAVE_MAX_RADIUS, EndersentBalance.SHOCKWAVE_SPEED_PER_TICK);
        if (outer <= inner) {
            return;
        }
        shockwaveFront = outer;
        double scanR = outer + 1.2;
        double minY = shockwaveCenterY - 3.0;
        double maxY = shockwaveCenterY + 4.5;

        for (ServerPlayer player : level.players()) {
            if (!canEngage(player) || shockwaveHitPlayers.contains(player.getId())) {
                continue;
            }
            AABB playerBox = player.getBoundingBox();
            if (playerBox.maxY < minY || playerBox.minY > maxY) {
                continue;
            }
            double dx = player.getX() - shockwaveCenterX;
            double dz = player.getZ() - shockwaveCenterZ;
            if (Math.abs(dx) > scanR + player.getBbWidth() || Math.abs(dz) > scanR + player.getBbWidth()) {
                continue;
            }
            double dist = Math.hypot(dx, dz);
            double playerHalfW = player.getBbWidth() * 0.45;
            if (dist + playerHalfW < inner || dist - playerHalfW > outer) {
                continue;
            }

            // Evaluate exact vertical hitbox clearance above local floor surface under the player
            double floorY = EndersentWaveSurface.find(level, Mth.floor(player.getX()), Mth.floor(player.getZ()),
                shockwaveCenterY, scratchCol);
            if (floorY == Double.NEGATIVE_INFINITY) {
                continue;
            }
            double clearance = player.getBoundingBox().minY - floorY;
            if (clearance < -0.2) {
                continue;
            }
            shockwaveHitPlayers.add(player.getId());
            if (clearance < EndersentBalance.SHOCKWAVE_CLEAR_HEIGHT) {
                player.hurtServer(level, this.damageSources().mobAttack(this), configuredAttackDamage(EndersentBalance.DAMAGE_SHOCKWAVE_RING));
                double nx = dist > 1.0E-4 ? dx / dist : 0.0;
                double nz = dist > 1.0E-4 ? dz / dist : 1.0;
                player.push(nx * EndersentBalance.SHOCKWAVE_KNOCKBACK_XZ, EndersentBalance.SHOCKWAVE_KNOCKBACK_Y, nz * EndersentBalance.SHOCKWAVE_KNOCKBACK_XZ);
                player.connection.send(new ClientboundSetEntityMotionPacket(player));
            }
        }

        if (outer >= EndersentBalance.SHOCKWAVE_MAX_RADIUS) {
            shockwaveActive = false;
            shockwaveHitPlayers.clear();
        }
    }

    private void spawnFloorImpactParticles(ServerLevel level, Vec3 center, int count) {
        scratchBelow.set(Mth.floor(center.x), Mth.floor(center.y - 0.2), Mth.floor(center.z));
        BlockState floorState = level.getBlockState(scratchBelow);
        if (floorState.isAir()) {
            floorState = Blocks.STONE_BRICKS.defaultBlockState();
        }
        level.sendParticles(
            new BlockParticleOption(ParticleTypes.BLOCK, floorState),
            center.x, center.y + 0.15, center.z, count, 1.4, 0.15, 1.4, 0.22
        );
        level.sendParticles(
            ParticleTypes.PORTAL,
            center.x, center.y + 0.35, center.z, count / 2, 1.4, 0.25, 1.4, 0.25
        );
    }

    private void triggerCounterattackPenalty(ServerLevel level, Player attacker) {
        // Ensure boss is engaged so the 10-tick counter recoil & vanish completes cleanly
        if (!isInCombat() && canEngage(attacker)) {
            setInCombatSynced(true);
            setTarget(attacker);
            outOfCombatTicks = 0;
        }
        // Enter expressive 10-tick counter recoil flash before vanishing & summoning 3 clones
        setAction(ACTION_COUNTER_TRIGGER);
        setEyePurpleSynced(true);
        this.playSound(EndersentContent.SOUND_COUNTER, 1.35F, 1.18F);
        this.playSound(EndersentContent.SOUND_ROAR, 0.85F, 1.15F);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY() + 2.2, getZ(), 28, 0.8, 1.2, 0.8, 0.18);

        if (this.distanceToSqr(attacker) <= 25.0) {
            double dx = attacker.getX() - this.getX();
            double dz = attacker.getZ() - this.getZ();
            double len = Math.hypot(dx, dz);
            double kbx = len > 1.0E-4 ? (dx / len) * 0.65 : 0.0;
            double kbz = len > 1.0E-4 ? (dz / len) * 0.65 : 0.65;
            attacker.push(kbx, 0.25, kbz);
            if (attacker instanceof ServerPlayer sp) {
                sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
            }
        }
    }

    private void spawnIllusionTrio(ServerLevel level, LivingEntity target) {
        int activeRoleMask = 0;
        for (int i = activeIllusionIds.size() - 1; i >= 0; i--) {
            UUID id = activeIllusionIds.get(i);
            if (!(level.getEntity(id) instanceof EndersentIllusionEntity illusion) || illusion.isRemoved()) {
                activeIllusionIds.remove(i);
            } else {
                activeRoleMask |= 1 << illusion.role();
            }
        }
        if (activeIllusionIds.size() >= EndersentBalance.MAX_ILLUSIONS) {
            return;
        }
        BlockPos center = arenaCenter != null ? arenaCenter : target.blockPosition();

        for (int i = 0; i < EndersentBalance.MAX_ILLUSIONS; i++) {
            byte role = ILLUSION_ROLES[i];
            if ((activeRoleMask & (1 << role)) != 0) {
                continue;
            }
            double baseAngle = (i * (Math.PI * 2.0 / 3.0)) + random.nextDouble() * 0.45;
            BlockPos spawnPos = findSafeFloorPosAround(level, target.blockPosition(), center, baseAngle, 5.0 + random.nextDouble() * 3.0, target);
            if (spawnPos == null) {
                spawnPos = findSafeFloorPos(level, center, 10, target);
            }
            if (spawnPos != null) {
                EndersentIllusionEntity clone = EndersentContent.ENDERSENT_ILLUSION.create(level, EntitySpawnReason.MOB_SUMMONED);
                if (clone != null) {
                    clone.setPos(spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5);
                    clone.setYRot((float) (Mth.atan2(target.getZ() - clone.getZ(), target.getX() - clone.getX()) * Mth.RAD_TO_DEG) - 90.0F);
                    clone.bindOwner(this, center, role, i * 7);
                    activeIllusionIds.add(clone.getUUID());
                    if (!level.addFreshEntity(clone)) {
                        activeIllusionIds.remove(clone.getUUID());
                        continue;
                    }
                    level.sendParticles(ParticleTypes.PORTAL, clone.getX(), clone.getY() + 2.0, clone.getZ(), 14, 0.5, 1.1, 0.5, 0.25);
                }
            }
        }
    }

    boolean ownsIllusion(UUID id) {
        return activeIllusionIds.contains(id);
    }

    private void clearOwnedIllusions(ServerLevel level) {
        if (!activeIllusionIds.isEmpty()) {
            for (UUID id : activeIllusionIds) {
                Entity e = level.getEntity(id);
                if (e instanceof EndersentIllusionEntity illusion) {
                    illusion.dissipate(level);
                }
            }
            activeIllusionIds.clear();
        }
    }

    private void updatePhaseProgression(ServerLevel level) {
        float ratio = this.getHealth() / this.getMaxHealth();
        if (ratio <= EndersentBalance.RAGE_HP_RATIO && !rageTriggered && trialTriggered && !trialActive && !trialPending) {
            rageTriggered = true;
            setPhaseSynced((byte) 3);
            applySpeedModifier(PHASE3_SPEED);
            activeComboId = COMBO_NONE;
            activeComboStep = 0;
            comboStepDelay = 0;
            recoveryPauseTicks = 0;
            setEyePurpleSynced(false);
            shockwaveActive = false;
            setAction(ACTION_RAGE_ROAR);
            this.playSound(EndersentContent.SOUND_ROAR, 1.75F, 0.76F);
        } else if (ratio <= EndersentBalance.TRIAL_HP_RATIO && phase() < 2) {
            setPhaseSynced((byte) 2);
            applySpeedModifier(PHASE2_SPEED);
        }
    }

    private void applySpeedModifier(AttributeModifier mod) {
        AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(PHASE2_SPEED_ID);
            speed.removeModifier(PHASE3_SPEED_ID);
            speed.addTransientModifier(mod);
        }
    }

    private void beginTrialPhase(ServerLevel level) {
        setPhaseSynced((byte) 2);
        setEyePurpleSynced(false);
        applySpeedModifier(PHASE2_SPEED);
        clearOwnedIllusions(level);
        activeComboId = COMBO_NONE;
        activeComboStep = 0;
        comboStepDelay = 0;
        recoveryPauseTicks = 0;
        shockwaveActive = false;
        setAction(ACTION_PHASE_ROAR);
        this.playSound(EndersentContent.SOUND_ROAR, 1.55F, 0.84F);
    }

    private void finishTrialEntry(ServerLevel level) {
        this.trialPending = false;
        this.trialActive = true;
        this.trialMinion1Defeated = false;
        this.trialMinion2Defeated = false;
        this.minion1MissingLoadedTicks = 0;
        this.minion2MissingLoadedTicks = 0;
        this.setInvisible(true);
        this.getNavigation().stop();
        setAction(ACTION_IDLE);

        BlockPos center = arenaCenter != null ? arenaCenter : this.blockPosition();
        BlockPos safePerch = findSafeFloorPos(level, center, 11, getTarget());
        if (safePerch != null) {
            teleportToExact(level, safePerch.getX() + 0.5, safePerch.getY(), safePerch.getZ() + 0.5);
        }

        Enderman m1 = spawnTrialEnderman(level, center, -3.5);
        if (m1 != null) {
            this.trialMinion1 = m1.getUUID();
            this.trialMinion1Pos = m1.blockPosition();
            EndersentContent.trackTrialMinion(this.trialMinion1, this.getUUID());
        } else {
            this.trialMinion1 = null;
            this.trialMinion1Defeated = true;
        }

        Enderman m2 = spawnTrialEnderman(level, center, 3.5);
        if (m2 != null) {
            this.trialMinion2 = m2.getUUID();
            this.trialMinion2Pos = m2.blockPosition();
            EndersentContent.trackTrialMinion(this.trialMinion2, this.getUUID());
        } else {
            this.trialMinion2 = null;
            this.trialMinion2Defeated = true;
        }
    }

    private @Nullable Enderman spawnTrialEnderman(ServerLevel level, BlockPos center, double xOff) {
        BlockPos pos = findSafeFloorPos(level, center.offset((int) Math.round(xOff), 0, 0), 5, getTarget());
        if (pos == null) {
            pos = center;
        }
        Enderman enderman = EntityTypes.ENDERMAN.create(level, EntitySpawnReason.MOB_SUMMONED);
        if (enderman == null) {
            return null;
        }
        enderman.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        enderman.setPersistenceRequired();
        LivingEntity target = getTarget();
        if (target == null) {
            target = findEngageablePlayer(level, EndersentBalance.DISENGAGE_RADIUS);
        }
        if (target != null) {
            enderman.setTarget(target);
        }
        level.addFreshEntity(enderman);
        level.sendParticles(ParticleTypes.PORTAL, enderman.getX(), enderman.getY() + 1.4, enderman.getZ(), 24, 0.4, 1.0, 0.4, 0.3);
        return enderman;
    }

    private void tickTrialIntermission(ServerLevel level) {
        if (this.tickCount % 5 != 0) {
            return;
        }

        // Distinguish real minion death vs temporary chunk unloading. Never skip trial by passive waiting!
        if (!trialMinion1Defeated) {
            trialMinion1Defeated = evaluateTrialMinionDefeated(level, trialMinion1, trialMinion1Pos, true);
        }
        if (!trialMinion2Defeated) {
            trialMinion2Defeated = evaluateTrialMinionDefeated(level, trialMinion2, trialMinion2Pos, false);
        }

        if (trialMinion1Defeated && trialMinion2Defeated) {
            endTrialPhase(level);
        }
    }

    private boolean evaluateTrialMinionDefeated(ServerLevel level, @Nullable UUID minionId, @Nullable BlockPos lastPos, boolean isFirst) {
        if (minionId == null) {
            return true;
        }
        Entity entity = level.getEntity(minionId);
        if (entity instanceof Enderman em) {
            if (!em.isAlive()) {
                EndersentContent.untrackTrialMinion(minionId);
                return true;
            }
            // Update last known position & reset unloaded-chunk counter
            BlockPos pos = em.blockPosition();
            if (isFirst) {
                trialMinion1Pos = pos;
                minion1MissingLoadedTicks = 0;
            } else {
                trialMinion2Pos = pos;
                minion2MissingLoadedTicks = 0;
            }
            enforceTrialMinionBounds(level, em);
            return false;
        }

        // Entity not currently in EntityLookup: check if its chunk & arena are loaded and non-peaceful
        BlockPos checkPos = lastPos != null ? lastPos : arenaCenter;
        boolean chunksLoaded = checkPos != null && level.isLoaded(checkPos) && (arenaCenter == null || level.isLoaded(arenaCenter));
        if (!chunksLoaded || level.getDifficulty() == Difficulty.PEACEFUL) {
            // Chunk temporarily unloaded or peaceful toggled: do NOT count as missing/defeated!
            if (isFirst) minion1MissingLoadedTicks = 0;
            else minion2MissingLoadedTicks = 0;
            return false;
        }

        // Only if missing continuously in a loaded non-peaceful chunk (e.g. removed via external void/kill), confirm loss after 3s
        int ticks = isFirst ? (minion1MissingLoadedTicks += 5) : (minion2MissingLoadedTicks += 5);
        if (ticks >= 60) {
            EndersentContent.untrackTrialMinion(minionId);
            return true;
        }
        return false;
    }

    private void enforceTrialMinionBounds(ServerLevel level, Enderman em) {
        if (arenaCenter != null) {
            double maxR = EndersentBalance.ARENA_RADIUS - 1.5;
            if (em.blockPosition().distSqr(arenaCenter) > maxR * maxR) {
                em.teleport(arenaCenter.getX() + 0.5, arenaCenter.getY(), arenaCenter.getZ() + 0.5);
            }
        }
        if (em.getTarget() == null) {
            Player p = findEngageablePlayer(level, EndersentBalance.DISENGAGE_RADIUS);
            if (p != null) {
                em.setTarget(p);
            }
        }
    }

    private void endTrialPhase(ServerLevel level) {
        EndersentContent.untrackTrialMinion(trialMinion1);
        EndersentContent.untrackTrialMinion(trialMinion2);
        this.trialActive = false;
        this.trialPending = false;
        this.trialMinion1 = null;
        this.trialMinion2 = null;
        this.setInvisible(false);

        Player p = findEngageablePlayer(level, EndersentBalance.DISENGAGE_RADIUS);
        BlockPos targetPos = arenaCenter != null ? findSafeFloorPos(level, arenaCenter, 4, p) : this.blockPosition();
        if (targetPos != null) {
            teleportToExact(level, targetPos.getX() + 0.5, targetPos.getY(), targetPos.getZ() + 0.5);
        }
        level.sendParticles(ParticleTypes.PORTAL, getX(), getY() + 2.0, getZ(), 36, 0.8, 1.4, 0.8, 0.4);
        this.playSound(EndersentContent.SOUND_ROAR, 1.55F, 0.9F);
        this.globalCooldown = 22;
    }

    private void beginCustomDeath(ServerLevel level) {
        this.dyingState = true;
        this.dyingTicks = 0;
        this.trialActive = false;
        this.trialPending = false;
        this.shockwaveActive = false;
        this.activeComboId = COMBO_NONE;
        this.setInvisible(false);
        this.getNavigation().stop();
        this.setDeltaMovement(Vec3.ZERO);
        setAction(ACTION_DYING);
        clearOwnedIllusions(level);
        EndersentContent.untrackTrialMinion(trialMinion1);
        EndersentContent.untrackTrialMinion(trialMinion2);
        sendMusicStopOrPostToListeners(level, (byte) 2);
        this.playSound(EndersentContent.SOUND_DEATH, 1.55F, 1.0F);
        if (!eyeDropped) {
            eyeDropped = true;
            this.spawnAtLocation(level, new ItemStack(EndersentContent.ENDERSENT_EYE), 1.0F);
        }
    }

    private void tickCustomDeath(ServerLevel level) {
        dyingTicks++;
        this.setDeltaMovement(0.0, this.getDeltaMovement().y, 0.0);
        if (dyingTicks % 4 == 0) {
            setEyePurpleSynced(!isEyePurple());
        }
        if (dyingTicks % 3 == 0) {
            level.sendParticles(
                ParticleTypes.PORTAL,
                getX(), getY() + 1.5, getZ(), 10, 0.7, 1.0, 0.7, 0.35
            );
        }

        if (dyingTicks >= EndersentBalance.DYING_DURATION_TICKS) {
            level.sendParticles(
                ParticleTypes.REVERSE_PORTAL,
                getX(), getY() + 2.0, getZ(), 70, 1.1, 1.4, 1.1, 0.3
            );
            level.sendParticles(
                ParticleTypes.PORTAL,
                getX(), getY() + 1.5, getZ(), 60, 1.0, 1.2, 1.0, 0.6
            );

            releasePortalAndMinions(level);
            if (!eyeDropped) {
                eyeDropped = true;
                this.spawnAtLocation(level, new ItemStack(EndersentContent.ENDERSENT_EYE));
            }
            this.dropExperience(level, null);
            awardDefeatAdvancement(level);

            this.bossEvent.removeAllPlayers();
            trackedBossBarPlayers.clear();
            activeMusicListeners.clear();
            this.discard();
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 96.0 * 96.0;
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource damageSource, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, damageSource, recentlyHit);
        if (!eyeDropped) {
            eyeDropped = true;
            this.spawnAtLocation(level, new ItemStack(EndersentContent.ENDERSENT_EYE));
        }
    }

    private void recordDefeatContributor(DamageSource source) {
        if (defeatContributors.size() >= MAX_SAVED_CONTRIBUTORS) {
            return;
        }
        Entity attacker = source.getEntity();
        if (attacker instanceof ServerPlayer player) {
            defeatContributors.add(player.getUUID());
        } else if (attacker instanceof net.minecraft.world.entity.OwnableEntity ownable
            && ownable.getOwner() instanceof ServerPlayer owner) {
            defeatContributors.add(owner.getUUID());
        }
    }

    private void awardDefeatAdvancement(ServerLevel level) {
        if (suppressedAdvancement) {
            return;
        }
        AdvancementHolder adv = level.getServer().getAdvancements().get(ADVANCEMENT_DEFEATED);
        if (adv == null) {
            return;
        }
        for (UUID id : defeatContributors) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) {
                grantAdvancement(player, adv);
            }
        }
        for (ServerPlayer player : this.bossEvent.getPlayers()) {
            if (!player.isSpectator()) {
                grantAdvancement(player, adv);
            }
        }
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator() && player.distanceToSqr(this) <= 32.0 * 32.0) {
                grantAdvancement(player, adv);
            }
        }
    }

    private static void grantAdvancement(ServerPlayer player, AdvancementHolder adv) {
        var progress = player.getAdvancements();
        if (!progress.getOrStartProgress(adv).isDone()) {
            progress.award(adv, "killed_endersent");
        }
    }

    private void exitCombatToIdle(ServerLevel level) {
        defeatContributors.clear();
        setInCombatSynced(false);
        setEyePurpleSynced(false);
        this.setTarget(null);
        setAction(ACTION_IDLE);
        activeComboId = COMBO_NONE;
        activeComboStep = 0;
        comboStepDelay = 0;
        recoveryPauseTicks = 0;
        shockwaveActive = false;
        clearOwnedIllusions(level);
        sendMusicStopOrPostToListeners(level, (byte) 0);
        teleportToSafeNearCenter(level);
    }

    private void syncBossBarAndMusicImmediate(ServerLevel level) {
        updateBossBarProgressAndVisibility();
        updateNearbyPlayersTracked(level);
    }

    private void syncBossBarAndMusic(ServerLevel level) {
        updateBossBarProgressAndVisibility();
        if (this.tickCount % 10 == 0) {
            updateNearbyPlayersTracked(level);
        }
    }

    private void updateBossBarProgressAndVisibility() {
        float progress = Math.clamp(this.getHealth() / this.getMaxHealth(), 0.0F, 1.0F);
        if (Math.abs(progress - lastSyncedBossProgress) > 0.0005F) {
            lastSyncedBossProgress = progress;
            bossEvent.setProgress(progress);
        }
        boolean show = isInCombat() && !isDyingState();
        if (show != lastSyncedBossVisible) {
            lastSyncedBossVisible = show;
            bossEvent.setVisible(show);
        }
    }

    private void updateNearbyPlayersTracked(ServerLevel level) {
        boolean show = isInCombat() && !isDyingState();
        if (!show && trackedBossBarPlayers.isEmpty() && activeMusicListeners.isEmpty()) {
            return;
        }
        double maxDistSq = EndersentBalance.DISENGAGE_RADIUS * EndersentBalance.DISENGAGE_RADIUS;
        BlockPos centerPos = arenaCenter != null ? arenaCenter : this.blockPosition();
        double cx = centerPos.getX() + 0.5;
        double cy = centerPos.getY();
        double cz = centerPos.getZ() + 0.5;

        // First prune tracked players that left, died, disconnected, or changed dimension
        if (!trackedBossBarPlayers.isEmpty()) {
            scratchUuidRemoval.clear();
            for (UUID uuid : trackedBossBarPlayers) {
                Player p = level.getServer().getPlayerList().getPlayer(uuid);
                boolean keep = show && p instanceof ServerPlayer sp
                    && sp.level() == level
                    && sp.position().distanceToSqr(cx, cy, cz) <= maxDistSq;
                if (!keep) {
                    if (p instanceof ServerPlayer sp) {
                        bossEvent.removePlayer(sp);
                    }
                    scratchUuidRemoval.add(uuid);
                }
            }
            for (UUID id : scratchUuidRemoval) {
                trackedBossBarPlayers.remove(id);
            }
        }

        if (!activeMusicListeners.isEmpty()) {
            scratchUuidRemoval.clear();
            for (UUID uuid : activeMusicListeners) {
                Player p = level.getServer().getPlayerList().getPlayer(uuid);
                boolean keep = show && p instanceof ServerPlayer sp
                    && sp.level() == level
                    && sp.isAlive()
                    && !sp.isSpectator()
                    && sp.position().distanceToSqr(cx, cy, cz) <= maxDistSq;
                if (!keep) {
                    if (p instanceof ServerPlayer sp) {
                        EndersentContent.sendMusicState(sp, this.getId(), (byte) 0);
                    }
                    scratchUuidRemoval.add(uuid);
                }
            }
            for (UUID id : scratchUuidRemoval) {
                activeMusicListeners.remove(id);
            }
        }

        if (!show) {
            return;
        }

        for (ServerPlayer sp : level.players()) {
            if (sp.position().distanceToSqr(cx, cy, cz) > maxDistSq) {
                continue;
            }
            if (trackedBossBarPlayers.add(sp.getUUID())) {
                bossEvent.addPlayer(sp);
            }
            if (sp.isAlive() && !sp.isSpectator() && activeMusicListeners.add(sp.getUUID())) {
                EndersentContent.sendMusicState(sp, this.getId(), (byte) 1);
            }
        }
    }

    private void sendMusicStopOrPostToListeners(ServerLevel level, byte state) {
        if (activeMusicListeners.isEmpty()) {
            return;
        }
        for (UUID uuid : activeMusicListeners) {
            Player p = level.getServer().getPlayerList().getPlayer(uuid);
            if (p instanceof ServerPlayer sp && sp.level() == level) {
                EndersentContent.sendMusicState(sp, this.getId(), state);
            }
        }
        activeMusicListeners.clear();
    }

    private void clearNearbyPureWater(ServerLevel level) {
        if (hasArena && arenaCenter != null && this.blockPosition().distSqr(arenaCenter) > EndersentBalance.ARENA_RADIUS * EndersentBalance.ARENA_RADIUS) {
            return;
        }
        int originX = Mth.floor(this.getX());
        int originY = Mth.floor(this.getY());
        int originZ = Mth.floor(this.getZ());
        int maxDistSq = WATER_SCAN_RADIUS * WATER_SCAN_RADIUS;

        waterVisited.clear();
        int head = 0;
        int tail = 0;
        int foundCount = 0;
        boolean tooMuchWater = false;

        AABB box = this.getBoundingBox().inflate(1.0, 0.5, 1.0);
        for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX) && !tooMuchWater; x++) {
            for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ) && !tooMuchWater; z++) {
                var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk == null) continue;
                for (int y = Mth.floor(box.minY); y <= Mth.floor(box.maxY) && !tooMuchWater; y++) {
                    scratchWater.set(x, y, z);
                    BlockState bs = chunk.getBlockState(scratchWater);
                    if (isEvaporableWater(bs)) {
                        long packed = scratchWater.asLong();
                        if (waterVisited.add(packed)) {
                            if (foundCount >= MAX_EVAPORATE_WATER_BLOCKS) {
                                tooMuchWater = true;
                                break;
                            }
                            waterFound[foundCount++] = packed;
                            if (tail < waterQueue.length) {
                                waterQueue[tail++] = packed;
                            }
                        }
                    }
                }
            }
        }
        if (foundCount == 0) {
            return;
        }

        // Bounded 6-neighbor BFS to catch the poured source block and detect large bodies of water (sea/river/lake).
        while (head < tail && !tooMuchWater) {
            long cur = waterQueue[head++];
            int cx = BlockPos.getX(cur);
            int cy = BlockPos.getY(cur);
            int cz = BlockPos.getZ(cur);
            if (cy <= originY - 3) {
                tooMuchWater = true;
                break;
            }
            for (Direction dir : Direction.values()) {
                int nx = cx + dir.getStepX();
                int ny = cy + dir.getStepY();
                int nz = cz + dir.getStepZ();
                int dx = nx - originX;
                int dy = ny - originY;
                int dz = nz - originZ;
                if (dx * dx + dy * dy + dz * dz > maxDistSq) {
                    continue;
                }
                scratchWater.set(nx, ny, nz);
                long packed = scratchWater.asLong();
                if (!waterVisited.add(packed)) {
                    continue;
                }
                var chunk = level.getChunkSource().getChunkNow(nx >> 4, nz >> 4);
                if (chunk == null) {
                    continue;
                }
                BlockState bs = chunk.getBlockState(scratchWater);
                if (!isEvaporableWater(bs)) {
                    continue;
                }
                if (foundCount >= MAX_EVAPORATE_WATER_BLOCKS || ny <= originY - 3) {
                    tooMuchWater = true;
                    break;
                }
                waterFound[foundCount++] = packed;
                if (tail < waterQueue.length) {
                    waterQueue[tail++] = packed;
                }
            }
        }

        if (tooMuchWater) {
            // Too much water (sea/lake/river): teleport away to dry land like an Enderman instead of draining it.
            if (hasArena && trySafeArenaTeleport(level, getTarget(), false)) {
                return;
            }
            tryDryLandTeleport(level);
            return;
        }

        int particlesSent = 0;
        for (int i = 0; i < foundCount; i++) {
            BlockPos pos = BlockPos.of(waterFound[i]);
            BlockState bs = level.getBlockState(pos);
            boolean wasSource = bs.getFluidState().isSource();
            if (bs.is(Blocks.WATER)) {
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            } else if (bs.hasProperty(BlockStateProperties.WATERLOGGED) && bs.getValue(BlockStateProperties.WATERLOGGED)) {
                level.setBlockAndUpdate(pos, bs.setValue(BlockStateProperties.WATERLOGGED, false));
            } else {
                continue;
            }
            if (particlesSent < 8 && (wasSource || i == 0)) {
                level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    wasSource ? 4 : 2, 0.25, 0.25, 0.25, 0.03);
                particlesSent++;
            }
        }
        level.playSound(null, this.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.65F, 1.15F);
    }

    private static boolean isEvaporableWater(BlockState bs) {
        return bs.is(Blocks.WATER)
            || (bs.hasProperty(BlockStateProperties.WATERLOGGED) && bs.getValue(BlockStateProperties.WATERLOGGED));
    }

    private boolean tryDryLandTeleport(ServerLevel level) {
        double oldX = this.getX();
        double oldY = this.getY();
        double oldZ = this.getZ();
        for (int attempt = 0; attempt < 12; attempt++) {
            double ang = random.nextDouble() * Math.PI * 2.0;
            double rad = 12.0 + random.nextDouble() * 12.0;
            int tx = Mth.floor(oldX + Math.cos(ang) * rad);
            int tz = Mth.floor(oldZ + Math.sin(ang) * rad);
            var chunk = level.getChunkSource().getChunkNow(tx >> 4, tz >> 4);
            if (chunk == null) continue;
            int startY = Math.clamp(Mth.floor(oldY) + 6, level.getMinY() + 1, level.getMaxY() - 3);
            for (int ty = startY; ty >= Math.max(level.getMinY() + 1, Mth.floor(oldY) - 10); ty--) {
                scratchWater.set(tx, ty - 1, tz);
                BlockState floor = chunk.getBlockState(scratchWater);
                if (!floor.isSolidRender() || floor.getFluidState().is(FluidTags.WATER)) {
                    continue;
                }
                scratchWater.set(tx, ty, tz);
                if (chunk.getFluidState(scratchWater).is(FluidTags.WATER)
                    || !chunk.getBlockState(scratchWater).getCollisionShape(chunk, scratchWater).isEmpty()) {
                    continue;
                }
                scratchWater.set(tx, ty + 1, tz);
                if (chunk.getFluidState(scratchWater).is(FluidTags.WATER)
                    || !chunk.getBlockState(scratchWater).getCollisionShape(chunk, scratchWater).isEmpty()) {
                    continue;
                }
                teleportToExact(level, tx + 0.5, ty, tz + 0.5);
                return true;
            }
        }
        return false;
    }

    private boolean teleportToFlank(ServerLevel level, LivingEntity target) {
        int side = random.nextFloat() < 0.72F ? -lastFlank : lastFlank;
        double yaw = target.getYRot() * Mth.DEG_TO_RAD;
        for (int attempt = 0; attempt < 6; attempt++) {
            double angle = yaw + side * (1.45 + 0.15 * (attempt % 3));
            double distance = 2.8 + (attempt % 3) * 0.45;
            int x = Mth.floor(target.getX() - Math.sin(angle) * distance);
            int z = Mth.floor(target.getZ() + Math.cos(angle) * distance);
            BlockPos pos = findSafeFloorAtXZ(level, x, target.getBlockY(), z, target);
            if (pos != null && pos.distSqr(this.blockPosition()) > 4.0) {
                lastFlank = side;
                teleportToExact(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                this.setYRot((float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90.0F);
                return true;
            }
            if (attempt == 2) {
                side = -side;
            }
        }
        return false;
    }

    private boolean teleportBehindTarget(ServerLevel level, LivingEntity target) {
        float targetYaw = target.getYRot() * Mth.DEG_TO_RAD;
        double backX = Mth.sin(targetYaw);
        double backZ = -Mth.cos(targetYaw);
        for (int attempt = 0; attempt < 8; attempt++) {
            double dist = 2.6 + attempt * 0.35;
            double spread = (attempt == 0) ? 0.0 : (random.nextDouble() - 0.5) * 1.4;
            double tx = target.getX() + backX * dist + (-backZ * spread);
            double tz = target.getZ() + backZ * dist + (backX * spread);
            if (!isInsideArena(tx, tz)) continue;
            BlockPos candidate = findSafeFloorAtXZ(level, Mth.floor(tx), Mth.floor(target.getY()), Mth.floor(tz), target);
            if (candidate != null) {
                teleportToExact(level, candidate.getX() + 0.5, candidate.getY(), candidate.getZ() + 0.5);
                this.getLookControl().setLookAt(target, 180.0F, 20.0F);
                this.setYRot((float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90.0F);
                return true;
            }
        }
        return trySafeArenaTeleport(level, target, true);
    }

    private boolean teleportInFrontOfTarget(ServerLevel level, LivingEntity target, double desiredDist) {
        float targetYaw = target.getYRot() * Mth.DEG_TO_RAD;
        double frontX = -Mth.sin(targetYaw);
        double frontZ = Mth.cos(targetYaw);
        for (int attempt = 0; attempt < 6; attempt++) {
            double spread = attempt == 0 ? 0.0 : (random.nextDouble() - 0.5) * 1.6;
            double dist = desiredDist + attempt * 0.35;
            double tx = target.getX() + frontX * dist + (-frontZ * spread);
            double tz = target.getZ() + frontZ * dist + (frontX * spread);
            if (!isInsideArena(tx, tz)) continue;
            BlockPos candidate = findSafeFloorAtXZ(level, Mth.floor(tx), Mth.floor(target.getY()), Mth.floor(tz), target);
            if (candidate != null) {
                teleportToExact(level, candidate.getX() + 0.5, candidate.getY(), candidate.getZ() + 0.5);
                return true;
            }
        }
        return trySafeArenaTeleport(level, target, true);
    }

    private void teleportToSafeNearCenter(ServerLevel level) {
        if (arenaCenter == null) return;
        BlockPos pos = findSafeFloorPos(level, arenaCenter, 3, getTarget());
        if (pos != null) {
            teleportToExact(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        }
    }

    private boolean tryTeleportNearHeight(ServerLevel level, LivingEntity target) {
        BlockPos targetPos = target.blockPosition();
        for (int i = 0; i < 8; i++) {
            double ang = random.nextDouble() * Math.PI * 2.0;
            double rad = 2.8 + random.nextDouble() * 4.2;
            int tx = Mth.floor(targetPos.getX() + Math.cos(ang) * rad);
            int tz = Mth.floor(targetPos.getZ() + Math.sin(ang) * rad);
            if (!isInsideArena(tx, tz)) continue;
            BlockPos floor = findSafeFloorAtXZ(level, tx, targetPos.getY(), tz, target);
            if (floor != null) {
                teleportToExact(level, floor.getX() + 0.5, floor.getY(), floor.getZ() + 0.5);
                return true;
            }
        }
        return false;
    }

    private boolean trySafeArenaTeleport(ServerLevel level, @Nullable LivingEntity anchorTarget, boolean nearTarget) {
        BlockPos origin = arenaCenter != null ? arenaCenter : (anchorTarget != null ? anchorTarget.blockPosition() : this.blockPosition());
        double baseX = (anchorTarget != null && nearTarget) ? anchorTarget.getX() : origin.getX();
        double baseZ = (anchorTarget != null && nearTarget) ? anchorTarget.getZ() : origin.getZ();

        for (int i = 0; i < 10; i++) {
            double ang = random.nextDouble() * Math.PI * 2.0;
            double rad = nearTarget ? (3.4 + random.nextDouble() * 4.2) : (4.0 + random.nextDouble() * 6.5);
            int tx = Mth.floor(baseX + Math.cos(ang) * rad);
            int tz = Mth.floor(baseZ + Math.sin(ang) * rad);
            if (!isInsideArena(tx, tz)) continue;
            BlockPos safe = findSafeFloorAtXZ(level, tx, origin.getY(), tz, anchorTarget);
            if (safe != null && safe.distSqr(this.blockPosition()) > 4.0) {
                teleportToExact(level, safe.getX() + 0.5, safe.getY(), safe.getZ() + 0.5);
                return true;
            }
        }
        return false;
    }

    private void teleportToExact(ServerLevel level, double x, double y, double z) {
        teleportsThisTick++;
        level.sendParticles(ParticleTypes.PORTAL, getX(), getY() + 1.9, getZ(), 14, 0.42, 0.85, 0.42, 0.18);
        this.playSound(EndersentContent.SOUND_TELEPORT_SMASH, 0.63F, 0.94F);
        this.teleportTo(x, y, z);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, x, y + 1.9, z, 14, 0.44, 0.9, 0.44, 0.11);
        this.playSound(EndersentContent.SOUND_TELEPORT_SMASH, 0.82F, 1.05F + random.nextFloat() * 0.12F);
    }

    private @Nullable BlockPos findSafeFloorPos(ServerLevel level, BlockPos center, int radius, @Nullable LivingEntity avoidEntity) {
        for (int i = 0; i < 10; i++) {
            int tx = center.getX() + random.nextIntBetweenInclusive(-radius, radius);
            int tz = center.getZ() + random.nextIntBetweenInclusive(-radius, radius);
            BlockPos safe = findSafeFloorAtXZ(level, tx, center.getY(), tz, avoidEntity);
            if (safe != null) return safe;
        }
        return null;
    }

    private @Nullable BlockPos findSafeFloorPosAround(
        ServerLevel level, BlockPos around, BlockPos arena, double angle, double dist, @Nullable LivingEntity avoidEntity
    ) {
        int tx = Mth.floor(around.getX() + Math.cos(angle) * dist);
        int tz = Mth.floor(around.getZ() + Math.sin(angle) * dist);
        if (!isInsideArena(tx, tz)) return null;
        return findSafeFloorAtXZ(level, tx, arena.getY(), tz, avoidEntity);
    }

    private @Nullable BlockPos findSafeFloorAtXZ(
        ServerLevel level, int x, int baseY, int z, @Nullable LivingEntity avoidEntity
    ) {
        double cx = x + 0.5;
        double cz = z + 0.5;
        var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null || !isInsideArena(cx, cz) || !level.getWorldBorder().isWithinBounds(cx, cz)) {
            return null;
        }
        if (avoidEntity != null) {
            double dx = cx - avoidEntity.getX();
            double dz = cz - avoidEntity.getZ();
            if (dx * dx + dz * dz < 1.85 * 1.85) {
                return null;
            }
        }
        AABB footprint = getDimensions(Pose.STANDING).makeBoundingBox(cx, baseY, cz);
        if (!level.getWorldBorder().isWithinBounds(footprint)
            || !level.hasChunksAt(Mth.floor(footprint.minX - 1), Mth.floor(footprint.minZ - 1),
                Mth.floor(footprint.maxX + 1), Mth.floor(footprint.maxZ + 1))) {
            return null;
        }

        for (int offset = 0; offset < 8; offset++) {
            int dy = switch (offset) {
                case 0 -> 0;
                case 1 -> -1;
                case 2 -> 1;
                case 3 -> -2;
                default -> offset - 2;
            };
            int y = baseY + dy;
            if (level.isOutsideBuildHeight(y - 1) || level.isOutsideBuildHeight(y + 4)
                || arenaBounds != null && (y <= arenaBounds.minY() || y + 4 > arenaBounds.maxY())) {
                continue;
            }
            scratchBelow.set(x, y - 1, z);
            BlockState floorState = chunk.getBlockState(scratchBelow);
            if (!floorState.isFaceSturdy(level, scratchBelow, Direction.UP) || !floorState.getFluidState().isEmpty()) {
                continue;
            }
            // Fast 4.25-block vertical clearance check BEFORE heavy voxel noCollision scan
            boolean columnClear = true;
            for (int h = 0; h <= 4; h++) {
                scratchCol.set(x, y + h, z);
                BlockState bs = chunk.getBlockState(scratchCol);
                if (!bs.getFluidState().isEmpty() || !bs.getCollisionShape(level, scratchCol).isEmpty()) {
                    columnClear = false;
                    break;
                }
            }
            if (!columnClear) {
                continue;
            }

            AABB aabb = footprint.move(0, dy, 0);
            if (!level.noCollision(this, aabb) || level.containsAnyLiquid(aabb)) {
                continue;
            }

            // Guarantee boss never teleports inside any nearby player's hitbox
            AABB playerSafe = aabb.inflate(0.65, 0.2, 0.65);
            boolean occupied = false;
            for (ServerPlayer player : level.players()) {
                if (playerSafe.intersects(player.getBoundingBox()) && canEngage(player)) {
                    occupied = true;
                    break;
                }
            }
            if (occupied) {
                continue;
            }
            return new BlockPos(x, y, z);
        }
        return null;
    }

    boolean isInsideArena(double x, double z) {
        if (!hasArena || arenaCenter == null) return true;
        if (arenaBounds != null && (x < arenaBounds.minX() + 1 || x >= arenaBounds.maxX()
            || z < arenaBounds.minZ() + 1 || z >= arenaBounds.maxZ())) {
            return false;
        }
        double dx = x - (arenaCenter.getX() + 0.5);
        double dz = z - (arenaCenter.getZ() + 0.5);
        return dx * dx + dz * dz <= EndersentBalance.ARENA_RADIUS * EndersentBalance.ARENA_RADIUS;
    }

    private @Nullable LivingEntity validateOrFindTarget(ServerLevel level) {
        LivingEntity current = this.getTarget();
        if (current != null && canEngage(current) && isWithinEngageZone(current)) {
            targetSearchDelay = 0;
            return current;
        }
        if (targetSearchDelay > 0) {
            targetSearchDelay--;
            return null;
        }
        targetSearchDelay = 8;
        Player replacement = findEngageablePlayer(level, EndersentBalance.DISENGAGE_RADIUS);
        if (replacement != null) {
            this.setTarget(replacement);
            return replacement;
        }
        return null;
    }

    private @Nullable Player findEngageablePlayer(ServerLevel level, double radius) {
        if (level.players().isEmpty()) {
            return null;
        }
        double bestSq = radius * radius;
        Player best = null;
        for (ServerPlayer p : level.players()) {
            if (!canEngage(p)) continue;
            double dSq = this.distanceToSqr(p);
            if (dSq < bestSq) {
                bestSq = dSq;
                best = p;
            }
        }
        return best;
    }

    private boolean canEngage(LivingEntity entity) {
        if (!entity.isAlive()) return false;
        if (entity instanceof Player p) {
            return !p.isSpectator() && !p.isCreative();
        }
        return true;
    }

    private boolean isWithinEngageZone(LivingEntity entity) {
        BlockPos center = arenaCenter != null ? arenaCenter : this.blockPosition();
        return entity.position().distanceToSqr(center.getX() + 0.5, center.getY(), center.getZ() + 0.5)
            <= EndersentBalance.DISENGAGE_RADIUS * EndersentBalance.DISENGAGE_RADIUS;
    }

    private static boolean isUninterruptibleAction(byte action) {
        return action == ACTION_INTRO_ROAR
            || action == ACTION_PHASE_ROAR
            || action == ACTION_RAGE_ROAR
            || action == ACTION_SHOCKWAVE_SLAM
            || action == ACTION_COUNTER_TRIGGER
            || action == ACTION_DYING;
    }

    private void lookAtEntity(LivingEntity target) {
        this.getLookControl().setLookAt(target, 35.0F, 35.0F);
    }

    private void setAction(byte action) {
        boolean awakened = phase() >= 2 && trialTriggered && !trialActive && !trialPending;
        if (action == ACTION_SLAM_BOTH && awakened) {
            action = ACTION_SHOCKWAVE_SLAM;
        }
        shockwaveSlamsRemaining = action == ACTION_SHOCKWAVE_SLAM ? (awakened ? 3 : 1) : 0;
        if (action == ACTION_FEINT) {
            feintTicks = random.nextIntBetweenInclusive(8, 12);
        } else if (action != ACTION_IDLE && action != ACTION_TELEPORT_STRIKE) {
            flankAttackPending = false;
        }
        restartAction(action);
    }

    private void restartAction(byte action) {
        if (this.entityData.get(DATA_ACTION) != action || action != ACTION_IDLE) {
            this.entityData.set(DATA_ACTION, action);
            this.entityData.set(DATA_ACTION_SEQ, actionSequence() + 1);
        }
        this.actionTicks = 0;
        this.actionHitApplied = false;
    }

    private void setEyePurpleSynced(boolean purple) {
        if (this.entityData.get(DATA_EYE_PURPLE) != purple) {
            this.entityData.set(DATA_EYE_PURPLE, purple);
        }
    }

    private void setInCombatSynced(boolean inCombat) {
        if (this.entityData.get(DATA_IN_COMBAT) != inCombat) {
            this.entityData.set(DATA_IN_COMBAT, inCombat);
        }
    }

    private void setPhaseSynced(byte phase) {
        if (this.entityData.get(DATA_PHASE) != phase) {
            this.entityData.set(DATA_PHASE, phase);
        }
    }

    private int phaseCooldown(int p1, int p2, int p3) {
        return switch (phase()) {
            case 2 -> p2;
            case 3 -> p3;
            default -> p1;
        };
    }

    private void spawnClientAmbientParticles() {
        byte action = currentAction();
        boolean intense = phase() >= 3 || action == ACTION_COUNTER || action == ACTION_SHOCKWAVE_SLAM;
        int interval = (action == ACTION_COUNTER || action == ACTION_DYING) ? 1 : (intense ? 2 : 4);
        if (this.tickCount % interval == 0) {
            this.level().addParticle(
                isEyePurple() ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.PORTAL,
                this.getRandomX(0.5),
                this.getY() + 0.4 + this.random.nextDouble() * 3.4,
                this.getRandomZ(0.5),
                (this.random.nextDouble() - 0.5) * 0.65,
                -0.3 * this.random.nextDouble(),
                (this.random.nextDouble() - 0.5) * 0.65
            );
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return EndersentContent.SOUND_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return EndersentContent.SOUND_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return EndersentContent.SOUND_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState block) {
        // Handled cleanly in updateSynchronizedFootsteps() so audio locks to visual foot contact
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        this.bossEvent.removePlayer(player);
        this.trackedBossBarPlayers.remove(player.getUUID());
        if (activeMusicListeners.remove(player.getUUID())) {
            EndersentContent.sendMusicState(player, this.getId(), (byte) 0);
        }
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.storeNullable("ArenaCenter", BlockPos.CODEC, arenaCenter);
        output.storeNullable("ArenaBounds", BoundingBox.CODEC, arenaBounds);
        output.storeNullable("LinkedSanctumId", UUIDUtil.CODEC, linkedSanctumId);
        output.putBoolean("HasArena", hasArena);
        output.putBoolean("PortalUnlocked", portalUnlocked);
        output.putBoolean("InCombat", isInCombat());
        output.putByte("Phase", phase());
        output.putBoolean("TrialTriggered", trialTriggered);
        output.putBoolean("TrialPending", trialPending);
        output.putBoolean("TrialActive", trialActive);
        output.storeNullable("TrialMinion1", UUIDUtil.CODEC, trialMinion1);
        output.storeNullable("TrialMinion2", UUIDUtil.CODEC, trialMinion2);
        output.putBoolean("TrialMinion1Defeated", trialMinion1Defeated);
        output.putBoolean("TrialMinion2Defeated", trialMinion2Defeated);
        output.storeNullable("TrialMinion1Pos", BlockPos.CODEC, trialMinion1Pos);
        output.storeNullable("TrialMinion2Pos", BlockPos.CODEC, trialMinion2Pos);
        output.putBoolean("RageTriggered", rageTriggered);
        if (!defeatContributors.isEmpty()) {
            output.store("DefeatContributors", UUIDUtil.CODEC.sizeLimitedListOf(MAX_SAVED_CONTRIBUTORS),
                java.util.List.copyOf(defeatContributors));
        }
        output.putBoolean("DyingState", dyingState);
        output.putInt("DyingTicks", dyingTicks);
        output.putBoolean("EyeDropped", eyeDropped);
        output.putInt("ShockwaveCd", shockwaveCooldown);
        output.putInt("PeakParticipants", this.entityData.get(DATA_PARTICIPANTS));
        output.putBoolean("AdditiveEncounterHealth", true);
        output.storeNullable("PendingPortalLock", BoundingBox.CODEC, pendingPortalLock);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        defeatContributors.clear();
        input.read("DefeatContributors", UUIDUtil.CODEC.sizeLimitedListOf(MAX_SAVED_CONTRIBUTORS))
            .ifPresent(defeatContributors::addAll);
        int participants = input.getIntOr("PeakParticipants", 0);
        if (participants > 0) {
            this.entityData.set(DATA_PARTICIPANTS, Math.clamp(participants, 1, MAX_SCALED_PARTICIPANTS));
            // Old saves used exponential health. Preserve the fraction remaining in that encounter.
            float savedHealth = input.getFloatOr(TAG_HEALTH, this.getHealth());
            int count = this.entityData.get(DATA_PARTICIPANTS);
            if (!input.getBooleanOr("AdditiveEncounterHealth", false) && count > 2) {
                savedHealth = Math.scalb(savedHealth * count, 1 - count);
            }
            this.setHealth(savedHealth);
        } else {
            AttributeInstance health = this.getAttribute(Attributes.MAX_HEALTH);
            if (health != null && health.getBaseValue() == 300.0) {
                float remaining = this.getHealth() / this.getMaxHealth();
                health.setBaseValue(EndersentBalance.MAX_HEALTH);
                this.setHealth(this.getMaxHealth() * remaining);
            }
        }
        this.arenaCenter = input.read("ArenaCenter", BlockPos.CODEC).orElse(null);
        this.arenaBounds = input.read("ArenaBounds", BoundingBox.CODEC).orElse(null);
        this.pendingPortalLock = input.read("PendingPortalLock", BoundingBox.CODEC).orElse(null);
        this.linkedSanctumId = input.read("LinkedSanctumId", UUIDUtil.CODEC).orElse(null);
        this.hasArena = input.getBooleanOr("HasArena", false);
        this.portalUnlocked = input.getBooleanOr("PortalUnlocked", false);
        setInCombatSynced(input.getBooleanOr("InCombat", false));

        byte savedPhase = (byte) Math.clamp(input.getByteOr("Phase", (byte) 1), 1, 3);
        setPhaseSynced(savedPhase);
        if (savedPhase == 2) applySpeedModifier(PHASE2_SPEED);
        else if (savedPhase >= 3) applySpeedModifier(PHASE3_SPEED);

        this.trialTriggered = input.getBooleanOr("TrialTriggered", false);
        this.trialPending = input.getBooleanOr("TrialPending", false);
        this.trialActive = input.getBooleanOr("TrialActive", false);
        this.trialMinion1 = input.read("TrialMinion1", UUIDUtil.CODEC).orElse(null);
        this.trialMinion2 = input.read("TrialMinion2", UUIDUtil.CODEC).orElse(null);
        this.trialMinion1Defeated = input.getBooleanOr("TrialMinion1Defeated", false);
        this.trialMinion2Defeated = input.getBooleanOr("TrialMinion2Defeated", false);
        this.trialMinion1Pos = input.read("TrialMinion1Pos", BlockPos.CODEC).orElse(null);
        this.trialMinion2Pos = input.read("TrialMinion2Pos", BlockPos.CODEC).orElse(null);
        this.rageTriggered = input.getBooleanOr("RageTriggered", false);
        this.dyingState = input.getBooleanOr("DyingState", false);
        this.dyingTicks = input.getIntOr("DyingTicks", 0);
        this.eyeDropped = input.getBooleanOr("EyeDropped", false);
        this.shockwaveCooldown = input.getIntOr("ShockwaveCd", 0);

        // Re-register active trial minions for instant AFTER_DEATH tracking after world reload
        if (trialActive) {
            if (trialMinion1 != null && !trialMinion1Defeated) {
                EndersentContent.trackTrialMinion(trialMinion1, this.getUUID());
            }
            if (trialMinion2 != null && !trialMinion2Defeated) {
                EndersentContent.trackTrialMinion(trialMinion2, this.getUUID());
            }
        }

        // Prevent stuck actions or stuck purple eye across world save/load
        setEyePurpleSynced(false);
        if (this.dyingState || this.getHealth() <= 0.0F) {
            this.dyingState = true;
            setAction(ACTION_DYING);
        } else if (this.trialPending) {
            setAction(ACTION_PHASE_ROAR);
        } else {
            setAction(ACTION_IDLE);
        }
    }

    private static final class IdleStrollGoal extends WaterAvoidingRandomStrollGoal {
        private final EndersentEntity boss;

        IdleStrollGoal(EndersentEntity boss) {
            super(boss, 0.72);
            this.boss = boss;
        }

        @Override
        public boolean canUse() {
            return !boss.isInCombat() && !boss.trialActive && !boss.trialPending && boss.currentAction() == ACTION_IDLE && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return !boss.isInCombat() && !boss.trialActive && !boss.trialPending && boss.currentAction() == ACTION_IDLE && super.canContinueToUse();
        }
    }
}
