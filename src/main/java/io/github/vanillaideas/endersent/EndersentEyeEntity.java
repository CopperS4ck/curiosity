package io.github.vanillaideas.endersent;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * Floating physical Endersent's Eye projection spawned when the player casts the artifact.
 * Zero AI, zero gravity, invulnerable, transient (never saved to disk), fast wall-blink recall.
 */
public final class EndersentEyeEntity extends Entity {
    public static final byte MODE_FLYING = 0;
    public static final byte MODE_HOVERING = 1;
    public static final byte MODE_RETURNING = 2;

    /** 32 blocks/sec = 1.6 blocks/tick outward flight speed. */
    public static final double FLY_SPEED_PER_TICK = 1.6;
    /** 48 blocks/sec = 2.4 blocks/tick recall speed (> flight speed). */
    public static final double RETURN_SPEED_PER_TICK = 2.4;
    /** Maximum cast & link radius in blocks. */
    public static final double MAX_RANGE_BLOCKS = 40.0;
    private static final double STOP_WALL_BACKOFF = 0.32;
    private static final int MAX_RETURN_TICKS = 85;
    private static final int BLINK_STEP_BLOCKS = 10;

    private static final EntityDataAccessor<Integer> DATA_OWNER_ID =
        SynchedEntityData.defineId(EndersentEyeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> DATA_STATE =
        SynchedEntityData.defineId(EndersentEyeEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> DATA_VIEW_YAW =
        SynchedEntityData.defineId(EndersentEyeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_VIEW_PITCH =
        SynchedEntityData.defineId(EndersentEyeEntity.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Boolean> DATA_SEARCHING =
        SynchedEntityData.defineId(EndersentEyeEntity.class, EntityDataSerializers.BOOLEAN);

    private @Nullable UUID ownerUuid;
    private @Nullable UUID linkToken;
    private Vec3 launchOrigin = Vec3.ZERO;
    private boolean upwardLaunch;
    private Vec3 flightVelocity = Vec3.ZERO;
    private int activeTicks;
    private float renderYaw;
    private float previousRenderYaw;
    private float renderPitch;
    private float previousRenderPitch;
    private int returnTicks;

    public EndersentEyeEntity(EntityType<? extends EndersentEyeEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public void configureLaunch(ServerPlayer owner, UUID linkToken, Vec3 origin, Vec3 direction) {
        this.ownerUuid = owner.getUUID();
        this.linkToken = linkToken;
        this.launchOrigin = origin;
        Vec3 dir = direction.lengthSqr() > 1.0E-6 ? direction.normalize() : Vec3.directionFromRotation(owner.getXRot(), owner.getYRot());
        this.upwardLaunch = dir.y >= 0.94;
        this.flightVelocity = dir.scale(FLY_SPEED_PER_TICK);
        this.setDeltaMovement(this.flightVelocity);
        this.entityData.set(DATA_OWNER_ID, owner.getId());
        this.entityData.set(DATA_STATE, MODE_FLYING);
        setViewAngles(owner.getYRot(), upwardLaunch ? 90.0F : 25.0F);
        this.setPos(origin.x, origin.y, origin.z);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OWNER_ID, -1);
        builder.define(DATA_STATE, MODE_FLYING);
        builder.define(DATA_VIEW_YAW, 0.0F);
        builder.define(DATA_VIEW_PITCH, 0.0F);
        builder.define(DATA_SEARCHING, false);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        // Transient runtime entity; never restored across restarts.
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        // Transient runtime entity; never persisted.
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean isInvulnerable() {
        return true;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith(@Nullable Entity other) {
        return false;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE_ENTITY;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSqr) {
        return distanceSqr <= 128.0 * 128.0;
    }

    public int getOwnerEntityId() {
        return this.entityData.get(DATA_OWNER_ID);
    }

    public boolean isSearching() {
        return this.entityData.get(DATA_SEARCHING);
    }

    void setSearching(boolean searching) {
        this.entityData.set(DATA_SEARCHING, searching);
    }

    public byte getMode() {
        return this.entityData.get(DATA_STATE);
    }

    public float getRenderYaw(float partialTicks) {
        return activeTicks == 0 ? getViewYaw() : Mth.rotLerp(partialTicks, previousRenderYaw, renderYaw);
    }

    public float getRenderPitch(float partialTicks) {
        return activeTicks == 0 ? getViewPitch() : Mth.lerp(partialTicks, previousRenderPitch, renderPitch);
    }

    public float getViewYaw() {
        return this.entityData.get(DATA_VIEW_YAW);
    }

    public float getViewPitch() {
        return this.entityData.get(DATA_VIEW_PITCH);
    }

    public @Nullable UUID getLinkToken() {
        return this.linkToken;
    }

    public @Nullable UUID getOwnerUuid() {
        return this.ownerUuid;
    }

    public void setViewAngles(float yaw, float pitch) {
        float wrappedYaw = Mth.wrapDegrees(yaw);
        float clampedPitch = Math.clamp(pitch, -90.0F, 90.0F);
        this.entityData.set(DATA_VIEW_YAW, wrappedYaw);
        this.entityData.set(DATA_VIEW_PITCH, clampedPitch);
        this.setYRot(wrappedYaw);
        this.setXRot(clampedPitch);
    }

    private void faceOwner(ServerPlayer owner, boolean smooth) {
        Vec3 direction = owner.getEyePosition().subtract(position());
        if (direction.lengthSqr() > 1.0E-6) {
            double horizontal = direction.horizontalDistance();
            float yaw = horizontal < 0.05 ? getViewYaw()
                : (float) (Mth.atan2(-direction.x, direction.z) * Mth.RAD_TO_DEG);
            float pitch = (float) (-Mth.atan2(direction.y, horizontal) * Mth.RAD_TO_DEG);
            setViewAngles(smooth ? Mth.rotLerp(0.35F, getViewYaw(), yaw) : yaw,
                smooth ? Mth.lerp(0.35F, getViewPitch(), pitch) : pitch);
        }
    }

    public void haltInPlace() {
        if (this.getMode() == MODE_HOVERING) {
            return;
        }
        this.flightVelocity = Vec3.ZERO;
        this.setDeltaMovement(Vec3.ZERO);
        this.entityData.set(DATA_STATE, MODE_HOVERING);
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.playSound(
                null,
                this.getX(), this.getY(), this.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS,
                0.7F,
                0.75F
            );
            serverLevel.sendParticles(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY(), this.getZ(), 10, 0.16, 0.16, 0.16, 0.04);
        }
    }

    public void beginReturn() {
        setSearching(false);
        if (this.getMode() == MODE_RETURNING) {
            return;
        }
        this.returnTicks = 0;
        this.entityData.set(DATA_STATE, MODE_RETURNING);
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.playSound(
                null,
                this.getX(), this.getY(), this.getZ(),
                SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS,
                0.5F,
                1.35F
            );
        }
    }

    @Override
    public void tick() {
        super.tick();
        this.activeTicks++;

        if (this.level().isClientSide()) {
            if (activeTicks == 1) {
                renderYaw = getViewYaw();
                renderPitch = getViewPitch();
            }
            previousRenderYaw = renderYaw;
            previousRenderPitch = renderPitch;
            renderYaw = Mth.rotLerp(0.45F, renderYaw, getViewYaw());
            renderPitch = Mth.lerp(0.45F, renderPitch, getViewPitch());
            spawnClientAmbientParticles();
            return;
        }

        ServerLevel serverLevel = (ServerLevel) this.level();
        ServerPlayer owner = resolveOwner(serverLevel);
        if (owner == null || owner.isRemoved() || !owner.isAlive()) {
            EndersentEyeManager.onEntityLost(this.ownerUuid, this.linkToken);
            this.discard();
            return;
        }

        if (this.getMode() != MODE_RETURNING && isRecallFluid(serverLevel, this.blockPosition())) {
            beginReturn();
        }
        byte mode = this.getMode();
        if (mode == MODE_FLYING) {
            tickFlying(serverLevel, owner);
        } else if (mode == MODE_RETURNING) {
            tickReturning(serverLevel, owner);
        } else {
            this.setDeltaMovement(Vec3.ZERO);
        }
    }

    private static boolean isRecallFluid(ServerLevel level, BlockPos pos) {
        var fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.WATER) || fluid.is(FluidTags.LAVA);
    }

    private void tickFlying(ServerLevel level, ServerPlayer owner) {
        Vec3 current = this.position();
        Vec3 dir = this.flightVelocity.lengthSqr() > 1.0E-6 ? this.flightVelocity.normalize() : Vec3.ZERO;
        if (dir.lengthSqr() < 1.0E-6) {
            haltInPlace();
            return;
        }

        Vec3 next = current.add(this.flightVelocity);
        double maxDistFromOrigin = MAX_RANGE_BLOCKS - 0.5;
        double distOriginAfter = next.distanceTo(this.launchOrigin);
        boolean cappedByDistance = distOriginAfter >= maxDistFromOrigin;
        if (cappedByDistance) {
            double remaining = Math.max(0.0, maxDistFromOrigin - current.distanceTo(this.launchOrigin));
            next = current.add(dir.scale(remaining));
        }

        // Check block impact before advancing so the orb never embeds inside walls.
        BlockPos checkedEnd = BlockPos.containing(next.add(dir.scale(STOP_WALL_BACKOFF)));
        if (!level.hasChunksAt(Math.min(this.getBlockX(), checkedEnd.getX()), Math.min(this.getBlockZ(), checkedEnd.getZ()),
                Math.max(this.getBlockX(), checkedEnd.getX()), Math.max(this.getBlockZ(), checkedEnd.getZ()))) {
            beginReturn();
            return;
        }
        BlockHitResult hit = level.clip(new ClipContext(
            current,
            next.add(dir.scale(STOP_WALL_BACKOFF)),
            ClipContext.Block.COLLIDER,
            ClipContext.Fluid.ANY,
            this
        ));
        if (isRecallFluid(level, BlockPos.containing(next))
                || hit.getType() != HitResult.Type.MISS && isRecallFluid(level, hit.getBlockPos())) {
            beginReturn();
            return;
        }
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 stopPos = hit.getLocation().subtract(dir.scale(STOP_WALL_BACKOFF));
            if (stopPos.distanceToSqr(current) < this.flightVelocity.lengthSqr() && dir.dot(stopPos.subtract(current)) >= 0.0) {
                stopPos = ensureClearSpot(level, current, stopPos);
                this.setPos(stopPos.x, stopPos.y, stopPos.z);
                faceOwner(owner, false);
                haltInPlace();
                return;
            }
        }

        WorldBorder border = level.getWorldBorder();
        if (!border.isWithinBounds(BlockPos.containing(next)) || next.y < level.getMinY() + 1.0 || next.y > level.getMaxY()) {
            Vec3 clamped = new Vec3(
                Math.clamp(next.x, border.getMinX() + 0.5, border.getMaxX() - 0.5),
                Math.clamp(next.y, level.getMinY() + 1.0, level.getMaxY()),
                Math.clamp(next.z, border.getMinZ() + 0.5, border.getMaxZ() - 0.5)
            );
            this.setPos(clamped.x, clamped.y, clamped.z);
            haltInPlace();
            return;
        }

        this.setPos(next.x, next.y, next.z);
        if (upwardLaunch) faceOwner(owner, true);
        this.needsSync = true;

        if (cappedByDistance) {
            haltInPlace();
        }
    }

    public void completeRemoteRecall(ServerPlayer owner) {
        EndersentEyeManager.completeReturn(owner, this.linkToken, this);
        this.discard();
    }

    private void tickReturning(ServerLevel level, ServerPlayer owner) {
        this.returnTicks++;
        Vec3 current = this.position();
        Vec3 target = owner.getEyePosition().subtract(0.0, 0.25, 0.0);
        Vec3 delta = target.subtract(current);
        double dist = delta.length();

        if (dist <= 1.75 || this.returnTicks >= MAX_RETURN_TICKS) {
            level.sendParticles(ParticleTypes.PORTAL, target.x, target.y, target.z, 10, 0.18, 0.18, 0.18, 0.08);
            EndersentEyeManager.completeReturn(owner, this.linkToken, this);
            this.discard();
            return;
        }

        Vec3 desiredDir = delta.scale(1.0 / dist);
        Vec3 curDir = this.flightVelocity.lengthSqr() > 1.0E-6 ? this.flightVelocity.normalize() : desiredDir;
        Vec3 steered = curDir.lerp(desiredDir, 0.55);
        if (steered.lengthSqr() < 1.0E-6) {
            steered = desiredDir;
        } else {
            steered = steered.normalize();
        }
        double stepDist = Math.min(RETURN_SPEED_PER_TICK, dist);
        Vec3 step = steered.scale(stepDist);
        Vec3 next = current.add(step);

        // If an obstacle blocks the return path, blink smoothly past it toward the owner instead of stalling.
        if (!level.hasChunksAt(Mth.floor(Math.min(current.x, next.x)), Mth.floor(Math.min(current.z, next.z)),
                Mth.floor(Math.max(current.x, next.x)), Mth.floor(Math.max(current.z, next.z)))) {
            this.setPos(target.x, target.y, target.z);
            return;
        }
        HitResult blockHit = level.clip(new ClipContext(current, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (blockHit.getType() != HitResult.Type.MISS) {
            Vec3 blinkPos = findBlinkThroughPosition(level, current, target, desiredDir, dist);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, current.x, current.y, current.z, 6, 0.12, 0.12, 0.12, 0.03);
            this.setPos(blinkPos.x, blinkPos.y, blinkPos.z);
            this.flightVelocity = desiredDir.scale(RETURN_SPEED_PER_TICK);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, blinkPos.x, blinkPos.y, blinkPos.z, 6, 0.12, 0.12, 0.12, 0.03);
            if ((this.returnTicks % 4) == 1) {
                level.playSound(null, blinkPos.x, blinkPos.y, blinkPos.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.4F, 1.45F);
            }
        } else {
            this.flightVelocity = step;
            this.setDeltaMovement(step);
            this.setPos(next.x, next.y, next.z);
        }

        float yaw = (float) (Mth.atan2(-desiredDir.x, desiredDir.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (-Math.asin(Math.clamp(desiredDir.y, -1.0, 1.0)) * Mth.RAD_TO_DEG);
        setViewAngles(yaw, pitch);
    }

    private Vec3 findBlinkThroughPosition(ServerLevel level, Vec3 current, Vec3 target, Vec3 dir, double dist) {
        double maxJump = Math.min(dist, BLINK_STEP_BLOCKS);
        for (double probeDist = 2.0; probeDist <= maxJump; probeDist += 1.5) {
            Vec3 candidate = current.add(dir.scale(probeDist));
            BlockPos bp = BlockPos.containing(candidate);
            if (level.hasChunkAt(bp) && level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) {
                return candidate;
            }
        }
        return target;
    }

    private Vec3 ensureClearSpot(ServerLevel level, Vec3 safeFallback, Vec3 candidate) {
        BlockPos bp = BlockPos.containing(candidate);
        if (level.hasChunkAt(bp) && level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) {
            return candidate;
        }
        return safeFallback;
    }

    private @Nullable ServerPlayer resolveOwner(ServerLevel level) {
        int ownerId = this.getOwnerEntityId();
        if (ownerId >= 0 && level.getEntity(ownerId) instanceof ServerPlayer sp) {
            return sp;
        }
        if (this.ownerUuid != null) {
            return level.getServer().getPlayerList().getPlayer(this.ownerUuid);
        }
        return null;
    }

    private void spawnClientAmbientParticles() {
        byte mode = this.getMode();
        if (mode == MODE_FLYING && (this.activeTicks & 1) == 0) {
            this.level().addParticle(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY(), this.getZ(), 0.0, 0.0, 0.0);
        } else if (mode == MODE_HOVERING && (this.activeTicks % 5) == 0) {
            this.level().addParticle(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY(), this.getZ(), 0.0, 0.015, 0.0);
        } else if (mode == MODE_RETURNING) {
            this.level().addParticle(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY(), this.getZ(), 0.0, 0.01, 0.0);
        }
    }

    @Override
    public void move(MoverType type, Vec3 movement) {
        // Ignore external gravity/push motion; position is steered directly in tick().
    }
}
