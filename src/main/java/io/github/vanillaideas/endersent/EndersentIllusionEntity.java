package io.github.vanillaideas.endersent;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Lightweight Endersent illusion spawned during counterattack penalties or rage chaos.
 * Mimics boss swings, windups, flank blinks, clone position swaps, and rush-vanish feints.
 * Always displays a purple chest eye (real boss has green outside counterattack) and deals zero damage.
 */
public final class EndersentIllusionEntity extends Mob {
    public static final byte ROLE_MIMIC = 0;
    public static final byte ROLE_RUSH_VANISH = 1;
    public static final byte ROLE_FLANK_SWAP = 2;

    private static final EntityDataAccessor<Byte> DATA_ACTION = SynchedEntityData.defineId(
        EndersentIllusionEntity.class, EntityDataSerializers.BYTE
    );
    private static final EntityDataAccessor<Integer> DATA_ACTION_SEQ = SynchedEntityData.defineId(
        EndersentIllusionEntity.class, EntityDataSerializers.INT
    );

    private final BlockPos.MutableBlockPos scratchBelow = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos scratchCol = new BlockPos.MutableBlockPos();

    private @Nullable UUID ownerId;
    private @Nullable BlockPos arenaCenter;
    private byte role = ROLE_MIMIC;
    private static final byte[] FAKE_ATTACK_POOL = {
        EndersentEntity.ACTION_ATTACK_RIGHT,
        EndersentEntity.ACTION_ATTACK_LEFT,
        EndersentEntity.ACTION_ATTACK_SWEEP,
        EndersentEntity.ACTION_ATTACK_OVERHEAD,
        EndersentEntity.ACTION_FEINT
    };
    private int lifeTicks;
    private int actionTicks;
    private int actionDuration;
    private int nextActionTick = 18;
    private int nextBlinkTick = 42;
    private int strafeDir = 1;
    private byte lastMimickedBossSeq = -1;

    // Client-side action age anchor
    private int clientLastSeq = -1;
    private int clientActionStartTick;

    public EndersentIllusionEntity(EntityType<? extends EndersentIllusionEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
        this.strafeDir = level.getRandom().nextBoolean() ? 1 : -1;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 1.0)
            .add(Attributes.MOVEMENT_SPEED, 0.26)
            .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
            .add(Attributes.STEP_HEIGHT, 1.5);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ACTION, EndersentEntity.ACTION_IDLE);
        builder.define(DATA_ACTION_SEQ, 0);
    }

    public void bindOwner(EndersentEntity owner, BlockPos arenaCenter, byte role, int staggerTicks) {
        this.ownerId = owner.getUUID();
        this.arenaCenter = arenaCenter;
        this.role = role;
        this.nextActionTick = 10 + staggerTicks;
        this.nextBlinkTick = 32 + staggerTicks * 2;
    }

    byte role() {
        return role;
    }

    public byte currentAction() {
        return this.entityData.get(DATA_ACTION);
    }

    public int actionSequence() {
        return this.entityData.get(DATA_ACTION_SEQ);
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

    @Override
    protected void registerGoals() {
        // Deliberately empty: zero heavy pathfinding allocations.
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
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return true;
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        // Illusions never deal real damage.
        return false;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        dissipate(level);
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) {
            if (this.tickCount % 5 == 0) {
                this.level().addParticle(
                    ParticleTypes.REVERSE_PORTAL,
                    this.getRandomX(0.45), this.getY() + 0.5 + this.random.nextDouble() * 3.2, this.getRandomZ(0.45),
                    (this.random.nextDouble() - 0.5) * 0.25, -0.15, (this.random.nextDouble() - 0.5) * 0.25
                );
            }
            return;
        }

        ServerLevel server = (ServerLevel) this.level();
        lifeTicks++;
        Entity owner = ownerId == null ? null : server.getEntity(ownerId);
        if (!(owner instanceof EndersentEntity boss) || !boss.ownsIllusion(this.getUUID())
                || !boss.isAlive() || boss.isDyingState() || boss.isTrialActive()
                || boss.phase() < 3 && (!boss.isInCombat() || lifeTicks >= EndersentBalance.ILLUSION_MAX_LIFETIME_TICKS)) {
            dissipate(server);
            return;
        }

        if (!boss.isInCombat() || !(boss.getTarget() instanceof Player nearest)
                || !nearest.isAlive() || nearest.isSpectator() || nearest.isCreative() || distanceToSqr(nearest) > 784.0) {
            setDeltaMovement(0.0, getDeltaMovement().y, 0.0);
            if (currentAction() != EndersentEntity.ACTION_IDLE) {
                setAction(EndersentEntity.ACTION_IDLE, 0);
            }
            return;
        }

        this.getLookControl().setLookAt(nearest, 35.0F, 35.0F);
        double dx = nearest.getX() - this.getX();
        double dz = nearest.getZ() - this.getZ();
        double distSq = dx * dx + dz * dz;
        double dist = Math.sqrt(Math.max(0.01, distSq));

        // Update active fake swing / windup
        if (currentAction() != EndersentEntity.ACTION_IDLE) {
            actionTicks++;
            if (actionTicks >= actionDuration) {
                setAction(EndersentEntity.ACTION_IDLE, 0);
            }
        }

        // Rush-and-vanish decoy rushes directly toward player with fake windup, then vanishes right before contact
        double nx = dx / dist;
        double nz = dz / dist;
        double sx = -nz * strafeDir;
        double sz = nx * strafeDir;

        if (role == ROLE_RUSH_VANISH) {
            double forwardWeight = dist > 2.8 ? 0.21 : 0.04;
            this.setDeltaMovement(nx * forwardWeight + sx * 0.04, this.getDeltaMovement().y, nz * forwardWeight + sz * 0.04);
            if (dist < 2.65 && lifeTicks >= nextBlinkTick) {
                // Suddenly vanish right when player tries to swing/block, reappearing on another side
                tryFlankBlink(server, boss, nearest, true);
                nextBlinkTick = lifeTicks + 38 + random.nextInt(20);
                return;
            }
        } else {
            double forwardWeight = dist > 5.8 ? 0.16 : (dist < 3.0 ? -0.07 : 0.04);
            double strafeWeight = 0.12;
            this.setDeltaMovement(
                nx * forwardWeight + sx * strafeWeight,
                this.getDeltaMovement().y,
                nz * forwardWeight + sz * strafeWeight
            );
        }

        // Mimic real boss attack animations with slight stagger for authentic confusion
        if (role == ROLE_MIMIC && currentAction() == EndersentEntity.ACTION_IDLE) {
            byte bossAction = boss.currentAction();
            byte seqMod = (byte) (boss.actionSequence() & 0x7F);
            if (seqMod != lastMimickedBossSeq && isMimicableAction(bossAction)) {
                lastMimickedBossSeq = seqMod;
                startFakeAttack(bossAction);
                return;
            }
        }

        // Independent fake attack windups & decoy sounds
        if (lifeTicks >= nextActionTick && currentAction() == EndersentEntity.ACTION_IDLE) {
            nextActionTick = lifeTicks + 26 + random.nextInt(18);
            startFakeAttack(FAKE_ATTACK_POOL[random.nextInt(FAKE_ATTACK_POOL.length)]);
        }

        // Periodic clone swaps & flanking blinks
        if (lifeTicks >= nextBlinkTick) {
            nextBlinkTick = lifeTicks + 36 + random.nextInt(24);
            strafeDir = -strafeDir;
            if (role == ROLE_FLANK_SWAP && random.nextFloat() < 0.5F && trySwapWithSibling(server)) {
                return;
            }
            tryFlankBlink(server, boss, nearest, false);
        }
    }

    private static boolean isMimicableAction(byte action) {
        return action == EndersentEntity.ACTION_ATTACK_RIGHT
            || action == EndersentEntity.ACTION_ATTACK_LEFT
            || action == EndersentEntity.ACTION_ATTACK_SWEEP
            || action == EndersentEntity.ACTION_ATTACK_OVERHEAD
            || action == EndersentEntity.ACTION_FEINT;
    }

    private void startFakeAttack(byte action) {
        int dur = switch (action) {
            case EndersentEntity.ACTION_FEINT -> 10;
            case EndersentEntity.ACTION_ATTACK_SWEEP, EndersentEntity.ACTION_ATTACK_OVERHEAD -> 22;
            default -> 20;
        };
        setAction(action, dur);
        SoundEvent sound = (action == EndersentEntity.ACTION_ATTACK_SWEEP || action == EndersentEntity.ACTION_FEINT)
            ? EndersentContent.SOUND_ATTACK_ALT
            : EndersentContent.SOUND_ATTACK;
        this.playSound(sound, 0.72F, 1.04F + random.nextFloat() * 0.14F);
    }

    private boolean trySwapWithSibling(ServerLevel level) {
        BlockPos center = arenaCenter != null ? arenaCenter : this.blockPosition();
        AABB box = new AABB(center).inflate(EndersentBalance.ARENA_RADIUS + 2.0, 10.0, EndersentBalance.ARENA_RADIUS + 2.0);
        List<EndersentIllusionEntity> siblings = level.getEntitiesOfClass(
            EndersentIllusionEntity.class, box, e -> e != this && e.isAlive() && ownerId != null && ownerId.equals(e.ownerId)
        );
        if (siblings.isEmpty()) {
            return false;
        }
        EndersentIllusionEntity other = siblings.get(random.nextInt(siblings.size()));
        double ox = other.getX();
        double oy = other.getY();
        double oz = other.getZ();
        double tx = this.getX();
        double ty = this.getY();
        double tz = this.getZ();

        level.sendParticles(ParticleTypes.PORTAL, tx, ty + 1.8, tz, 12, 0.4, 1.0, 0.4, 0.25);
        level.sendParticles(ParticleTypes.PORTAL, ox, oy + 1.8, oz, 12, 0.4, 1.0, 0.4, 0.25);
        this.teleportTo(ox, oy, oz);
        other.teleportTo(tx, ty, tz);
        this.playSound(EndersentContent.SOUND_TELEPORT_SMASH, 0.65F, 1.18F);
        return true;
    }

    private void tryFlankBlink(ServerLevel level, EndersentEntity boss, LivingEntity target, boolean preferBehind) {
        BlockPos origin = arenaCenter != null ? arenaCenter : target.blockPosition();
        for (int attempt = 0; attempt < 6; attempt++) {
            double angle;
            if (preferBehind) {
                double lookYaw = Math.toRadians(target.getYRot() + 90.0F);
                angle = lookYaw + Math.PI + (random.nextDouble() - 0.5) * 1.1;
            } else {
                angle = random.nextDouble() * Math.PI * 2.0;
            }
            double radius = preferBehind ? (3.4 + random.nextDouble() * 2.5) : (4.2 + random.nextDouble() * 5.2);
            double anchorX = preferBehind ? target.getX() : origin.getX();
            double anchorZ = preferBehind ? target.getZ() : origin.getZ();
            int tx = Mth.floor(anchorX + Math.cos(angle) * radius);
            int tz = Mth.floor(anchorZ + Math.sin(angle) * radius);
            if (!boss.isInsideArena(tx + 0.5, tz + 0.5) || level.getChunkSource().getChunkNow(tx >> 4, tz >> 4) == null) continue;

            int ty = findSafeFloorY(level, tx, origin.getY(), tz);
            if (ty == Integer.MIN_VALUE) continue;
            if (Math.hypot((tx + 0.5) - target.getX(), (tz + 0.5) - target.getZ()) < 1.8) continue;

            if (canStandAt(level, tx + 0.5, ty, tz + 0.5)) {
                level.sendParticles(ParticleTypes.PORTAL, getX(), getY() + 1.8, getZ(), 12, 0.4, 1.0, 0.4, 0.25);
                this.teleportTo(tx + 0.5, ty, tz + 0.5);
                level.sendParticles(ParticleTypes.PORTAL, getX(), getY() + 1.8, getZ(), 12, 0.4, 1.0, 0.4, 0.25);
                this.playSound(EndersentContent.SOUND_TELEPORT_SMASH, 0.65F, 1.12F + random.nextFloat() * 0.1F);
                return;
            }
        }
    }

    private int findSafeFloorY(ServerLevel level, int x, int baseY, int z) {
        for (int dy = -2; dy <= 3; dy++) {
            int y = baseY + dy;
            scratchBelow.set(x, y - 1, z);
            BlockState below = level.getBlockState(scratchBelow);
            if (!below.isFaceSturdy(level, scratchBelow, Direction.UP) || !below.getFluidState().isEmpty()) {
                continue;
            }
            boolean clear = true;
            for (int h = 0; h <= 3; h++) {
                scratchCol.set(x, y + h, z);
                BlockState bs = level.getBlockState(scratchCol);
                if (!bs.getFluidState().isEmpty() || !bs.getCollisionShape(level, scratchCol).isEmpty()) {
                    clear = false;
                    break;
                }
            }
            if (clear) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private boolean canStandAt(ServerLevel level, double x, double y, double z) {
        return level.noCollision(this, this.getDimensions(Pose.STANDING).makeBoundingBox(x, y, z));
    }

    private void setAction(byte action, int duration) {
        if (this.entityData.get(DATA_ACTION) != action || action != EndersentEntity.ACTION_IDLE) {
            this.entityData.set(DATA_ACTION, action);
            this.entityData.set(DATA_ACTION_SEQ, actionSequence() + 1);
        }
        this.actionTicks = 0;
        this.actionDuration = duration;
    }

    public void dissipate(ServerLevel level) {
        if (this.isRemoved()) {
            return;
        }
        level.sendParticles(ParticleTypes.PORTAL, getX(), getY() + 2.0, getZ(), 22, 0.45, 1.1, 0.45, 0.35);
        this.playSound(EndersentContent.SOUND_TELEPORT_SMASH, 0.7F, 1.25F);
        this.discard();
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return null;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return null;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.storeNullable("OwnerId", UUIDUtil.CODEC, ownerId);
        output.storeNullable("ArenaCenter", BlockPos.CODEC, arenaCenter);
        output.putByte("Role", role);
        output.putInt("LifeTicks", lifeTicks);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.ownerId = input.read("OwnerId", UUIDUtil.CODEC).orElse(null);
        this.arenaCenter = input.read("ArenaCenter", BlockPos.CODEC).orElse(null);
        this.role = input.getByteOr("Role", ROLE_MIMIC);
        this.lifeTicks = input.getIntOr("LifeTicks", 0);
    }
}
