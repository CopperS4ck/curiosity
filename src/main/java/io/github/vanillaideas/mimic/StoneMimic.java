package io.github.vanillaideas.mimic;

import java.util.HashSet;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.gauntlet.Gauntlets;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class StoneMimic extends Monster {
    private static final int HIDE_DELAY = 200;
    public static final byte HIDDEN = 0, OPENING = 1, ACTIVE = 2, CLOSING = 3;
    public static final int REVEAL_TICKS = 36;
    private static final int WAKE_DELAY = 100;
    public static final int PLANT_TICK = 21;
    private static final net.minecraft.resources.Identifier ROLL_STEP_ID = VanillaIdeas.id("mimic_roll_step");
    private static final AttributeModifier ROLL_STEP = new AttributeModifier(
        ROLL_STEP_ID, 0.65, AttributeModifier.Operation.ADD_VALUE
    );
    private static final EntityDataAccessor<Byte> MODE = SynchedEntityData.defineId(StoneMimic.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> START = SynchedEntityData.defineId(StoneMimic.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STONE = SynchedEntityData.defineId(StoneMimic.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> SOURCE_POS = SynchedEntityData.defineId(StoneMimic.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> FACE = SynchedEntityData.defineId(StoneMimic.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> EYES = SynchedEntityData.defineId(StoneMimic.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> STRIKE = SynchedEntityData.defineId(StoneMimic.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> ROLLING = SynchedEntityData.defineId(StoneMimic.class, EntityDataSerializers.BOOLEAN);
    private @Nullable BlockPos anchor;
    private int nextBlink;
    private int blinkEnds;
    private int withoutTarget;
    private float eyeSide = 1F;
    private float previousEyeSide = 1F;
    private float eyeBlink;
    private float previousEyeBlink;
    private boolean walkingBackwards;
    private int approachPlayer;
    private long approachedAt;
    private boolean carryingRock;
    private boolean plantedThisReveal;
    private int nextDisguiseCheck;
    private int chargeTicks, chargeWallTicks, recoveryTicks, nextChargeTick, nextDisguiseSearch, disguiseFailures, lastBounceSoundTick;
    private Vec3 chargeDirection = Vec3.ZERO;
    private static final EntityDataAccessor<Integer> HIT_SIDE = SynchedEntityData.defineId(StoneMimic.class, EntityDataSerializers.INT);
    private float travelSpeed;
    private float displayYaw, previousDisplayYaw, rollBlend, previousRollBlend, rollAngle, previousRollAngle;
    private @Nullable Player openingTarget;
    private final BlockPos.MutableBlockPos searchCursor = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos wallCursor = new BlockPos.MutableBlockPos();
    private boolean fastWallWasOre;

    public StoneMimic(EntityType<? extends StoneMimic> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(MODE, ACTIVE);
        data.define(START, 0);
        data.define(STONE, Block.getId(Blocks.STONE.defaultBlockState()));
        data.define(SOURCE_POS, BlockPos.ZERO);
        data.define(FACE, Direction.SOUTH.get3DDataValue());
        data.define(EYES, false);
        data.define(STRIKE, -10000);
        data.define(ROLLING, false);
        data.define(HIT_SIDE, 0);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.05, true) {
            @Override public boolean canUse() { return chargeTicks == 0 && recoveryTicks == 0 && super.canUse(); }
            @Override public boolean canContinueToUse() { return chargeTicks == 0 && recoveryTicks == 0 && super.canContinueToUse(); }
        });
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.73, 0) {
            @Override public boolean canUse() { return chargeTicks == 0 && recoveryTicks == 0 && withoutTarget < HIDE_DELAY && super.canUse(); }
            @Override public boolean canContinueToUse() { return chargeTicks == 0 && recoveryTicks == 0 && withoutTarget < HIDE_DELAY && super.canContinueToUse(); }
        });
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    public static boolean canSpawn(EntityType<StoneMimic> type, ServerLevelAccessor level, EntitySpawnReason reason,
                                   BlockPos pos, RandomSource random) {
        if (!checkMonsterSpawnRules(type, level, reason, pos, random)) return false;
        if (reason != EntitySpawnReason.NATURAL) return true;
        if (pos.getY() > 64 || level.canSeeSky(pos.above())
            || !level.getBlockState(pos.below()).isSolidRender()) return false;
        return findWall(level, pos) != null;
    }

    private static @Nullable Direction findWall(ServerLevelAccessor level, BlockPos pos) {
        Direction fallback = null;
        BlockPos.MutableBlockPos wall = new BlockPos.MutableBlockPos();
        for (Direction towardWall : Direction.Plane.HORIZONTAL) {
            wall.setWithOffset(pos, towardWall);
            if (!level.hasChunkAt(wall)) continue;
            var state = level.getBlockState(wall);
            if (state.hasBlockEntity() || MimicPassages.marked(level, wall, state)) continue;
            if (state.is(StoneMimics.ORE)) return towardWall;
            if (fallback == null && state.is(StoneMimics.ROCK)) fallback = towardWall;
        }
        return fallback;
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                                  EntitySpawnReason reason, @Nullable SpawnGroupData group) {
        if (reason == EntitySpawnReason.NATURAL || reason == EntitySpawnReason.CHUNK_GENERATION) {
            Direction wall = findWall(level, blockPosition());
            if (wall != null) {
                var pos = blockPosition().relative(wall);
                bind(pos, level.getBlockState(pos), wall.getOpposite(), HIDDEN);
            }
        }
        return super.finalizeSpawn(level, difficulty, reason, group);
    }

    public byte mode() { return entityData.get(MODE); }
    public boolean eyesOpen() { return entityData.get(EYES); }
    public Direction face() { return Direction.from3DDataValue(entityData.get(FACE)); }
    public BlockState rock() { return Block.stateById(entityData.get(STONE)); }
    public BlockPos sourcePosition() { return entityData.get(SOURCE_POS); }
    public float eyeSide(float delta) { return Mth.lerp(delta, previousEyeSide, eyeSide); }
    public float eyeBlink(float delta) { return Mth.lerp(delta, previousEyeBlink, eyeBlink); }
    public int hitSide() { return entityData.get(HIT_SIDE); }
    public float displayYaw(float delta) { return Mth.rotLerp(delta, previousDisplayYaw, displayYaw); }
    public float rollBlend(float delta) { return Mth.lerp(delta, previousRollBlend, rollBlend); }
    public float rollAngle(float delta) { return Mth.rotLerp(delta, previousRollAngle, rollAngle); }
    public float phaseAge(float delta) { return Math.max(0, (int) level().getGameTime() - entityData.get(START)) + delta; }
    public float strikeAge(float delta) { return Math.max(0, (int) level().getGameTime() - entityData.get(STRIKE)) + delta; }

    private void setMode(byte mode) {
        entityData.set(MODE, mode);
        entityData.set(START, (int) level().getGameTime());
        plantedThisReveal = false;
        setNoAi(mode != ACTIVE);
        if (mode != ACTIVE) {
            chargeTicks = recoveryTicks = 0;
            setRolling(false);
            getNavigation().stop();
            setDeltaMovement(Vec3.ZERO);
        }
    }

    private void setRolling(boolean rolling) {
        if (!level().isClientSide()) {
            var stepAttr = getAttribute(Attributes.STEP_HEIGHT);
            if (stepAttr != null) {
                if (rolling) stepAttr.addOrUpdateTransientModifier(ROLL_STEP);
                else stepAttr.removeModifier(ROLL_STEP_ID);
            }
        }
        if (entityData.get(ROLLING) == rolling) return;
        entityData.set(ROLLING, rolling);
    }

    private boolean updateCharge(ServerLevel level) {
        if (recoveryTicks > 0) {
            recoveryTicks--;
            return true;
        }
        var target = getTarget();
        if (chargeTicks == 0) {
            if (tickCount < nextChargeTick || (tickCount + getId()) % 6 != 0 || target == null || !target.isAlive()
                || !onGround()) return false;
            double distSq = distanceToSqr(target);
            if (distSq < 36.0 || distSq > 676.0) return false;
            if (!hasLineOfSight(target) && (distSq > 225.0 || Math.abs(target.getY() - getY()) > 3.5)) return false;
            double dx = target.getX() - getX();
            double dz = target.getZ() - getZ();
            double len = Math.hypot(dx, dz);
            if (len < 1.0E-4) return false;
            chargeDirection = new Vec3(dx / len, 0.0, dz / len);
            chargeTicks = 1;
            chargeWallTicks = 0;
            getNavigation().stop();
            setRolling(true);
            playSound(StoneMimics.ROLL, 0.42F, 0.65F + random.nextFloat() * 0.10F);
            return true;
        }

        int elapsed = chargeTicks++ - 11;
        if (elapsed < 0) {
            // Brief coil-up into the spinning star wheel while tracking the target
            if (target != null && target.isAlive()) {
                double dx = target.getX() - getX();
                double dz = target.getZ() - getZ();
                double len = Math.hypot(dx, dz);
                if (len > 1.0E-4) chargeDirection = new Vec3(dx / len, 0.0, dz / len);
                getLookControl().setLookAt(target, 30.0F, 30.0F);
            }
            return true;
        }
        if (elapsed == 0) {
            playSound(StoneMimics.ROLL, 0.72F, 0.74F + random.nextFloat() * 0.10F);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, rock()),
                getX(), getY() + 0.25, getZ(), 12, 0.38, 0.18, 0.38, 0.12);
        }

        // Smooth homing steering (up to 5.2 deg/tick) so the wheel chases moving players through caves
        if (target != null && target.isAlive()) {
            double dx = target.getX() - getX();
            double dz = target.getZ() - getZ();
            if (dx * dx + dz * dz > 0.25) {
                float curYaw = (float) Math.toDegrees(Math.atan2(chargeDirection.z, chargeDirection.x));
                float wantYaw = (float) Math.toDegrees(Math.atan2(dz, dx));
                float nextYaw = Mth.approachDegrees(curYaw, wantYaw, 5.2F) * Mth.DEG_TO_RAD;
                chargeDirection = new Vec3(Mth.cos(nextYaw), 0.0, Mth.sin(nextYaw));
            }
        }

        // Distinguish real 2+ block wall impacts from 1-block cave step-ups (handled by ROLL_STEP)
        double movedSq = (getX() - xo) * (getX() - xo) + (getZ() - zo) * (getZ() - zo);
        if (elapsed > 3 && horizontalCollision && movedSq < 0.015) {
            chargeWallTicks++;
        } else {
            chargeWallTicks = 0;
        }

        boolean contact = target != null && target.isAlive()
            && getBoundingBox().inflate(0.36, 0.10, 0.36).intersects(target.getBoundingBox());
        boolean arrivedClose = elapsed >= 18 && target != null && target.isAlive() && distanceToSqr(target) < 7.0;
        boolean wallImpact = chargeWallTicks >= 4;

        if (contact || wallImpact || arrivedClose || elapsed >= 62) {
            if (contact) {
                super.doHurtTarget(level, target);
                target.push(chargeDirection.x * 0.78, 0.36, chargeDirection.z * 0.78);
                if (target instanceof net.minecraft.server.level.ServerPlayer sp) {
                    sp.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(sp));
                }
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, rock()),
                    target.getX(), target.getY(0.5), target.getZ(), 14, 0.32, 0.32, 0.32, 0.14);
            } else if (wallImpact) {
                playSound(StoneMimics.CLANG, 0.55F, 0.72F + random.nextFloat() * 0.12F);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, rock()),
                    getX() + chargeDirection.x * 0.5, getY() + 0.8, getZ() + chargeDirection.z * 0.5,
                    16, 0.35, 0.45, 0.35, 0.14);
            }
            chargeTicks = 0;
            chargeWallTicks = 0;
            recoveryTicks = contact ? 14 : (wallImpact ? 12 : 6);
            nextChargeTick = tickCount + (arrivedClose ? 72 : 88);
            setRolling(false);
            var velocity = getDeltaMovement();
            setDeltaMovement(velocity.x * 0.35, velocity.y, velocity.z * 0.35);
            return true;
        }

        double ramp = Math.clamp(elapsed / 10F, 0F, 1F);
        double speed = 0.16 + 0.38 * ramp * ramp * (3.0 - 2.0 * ramp);
        setDeltaMovement(chargeDirection.x * speed, getDeltaMovement().y, chargeDirection.z * speed);
        if ((elapsed & 1) == 0 && onGround()) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, rock()),
                getX() - chargeDirection.x * 0.35, getY() + 0.12, getZ() - chargeDirection.z * 0.35,
                3, 0.24, 0.08, 0.24, 0.08);
        }
        if (elapsed > 0 && elapsed % 10 == 0) {
            playSound(StoneMimics.ROLL, 0.48F, 0.78F + random.nextFloat() * 0.14F);
        }
        return true;
    }

    private void updateClientMotion() {
        byte currentMode = mode();
        previousEyeBlink = eyeBlink;
        if (currentMode == HIDDEN) {
            boolean open = eyesOpen();
            if (!open && eyeBlink == 0F) return;
            eyeBlink = Mth.approach(eyeBlink, open ? 1F : 0F, open ? 0.30F : 0.22F);
            previousDisplayYaw = displayYaw = face().toYRot();
            walkingBackwards = false;
            previousEyeSide = eyeSide = 1F;
            previousRollBlend = rollBlend = 0F;
            previousRollAngle = rollAngle = 0F;
            return;
        }
        eyeBlink = 0F;
        previousEyeSide = eyeSide;
        previousDisplayYaw = displayYaw;
        previousRollBlend = rollBlend;
        previousRollAngle = rollAngle;
        if (currentMode == OPENING) {
            previousDisplayYaw = displayYaw = face().toYRot();
            walkingBackwards = false;
            previousEyeSide = eyeSide = 1F;
            previousRollBlend = rollBlend = 0F;
            previousRollAngle = rollAngle = 0F;
            return;
        }
        double dx = getX() - xo, dz = getZ() - zo;
        travelSpeed = Mth.lerp(0.17F, travelSpeed, (float) Math.min(0.45, Math.sqrt(dx * dx + dz * dz)));
        double travel = travelSpeed;
        boolean rolling = mode() == ACTIVE && entityData.get(ROLLING);
        if (mode() == ACTIVE) {
            float heading = rolling && dx * dx + dz * dz > 0.000324 ? (float) Math.toDegrees(Math.atan2(-dx, dz)) : getYHeadRot();
            if (!rolling && Math.abs(Mth.wrapDegrees(heading - displayYaw)) > 97F) heading += 180F;
            displayYaw = Mth.wrapDegrees(displayYaw + Math.clamp(Mth.wrapDegrees(heading - displayYaw) * 0.16F, -4F, 4F));
            float radians = displayYaw * Mth.DEG_TO_RAD;
            double motion = -dx * Mth.sin(radians) + dz * Mth.cos(radians);
            if (Math.abs(motion) > 0.012) walkingBackwards = motion < 0;
            eyeSide = Math.clamp(eyeSide + (walkingBackwards ? -0.16F : 0.16F), 0F, 1F);
        }
        rollBlend = Mth.approach(rollBlend, rolling ? 1F : 0F, rolling ? 0.085F : 0.065F);
        if (rolling) {
            rollAngle = Mth.wrapDegrees(rollAngle + (float) (travel * 49.0) * rollBlend);
        } else if (previousRollBlend > 0F) {
            // Return to upright together with the unfolding limbs, even after an interrupted roll.
            float before = previousRollBlend * previousRollBlend * (3F - 2F * previousRollBlend);
            float after = rollBlend * rollBlend * (3F - 2F * rollBlend);
            rollAngle *= after / before;
        }
    }

    private void bind(BlockPos rock, BlockState state, Direction face, byte transition) {
        anchor = rock.immutable();
        approachPlayer = 0;
        entityData.set(SOURCE_POS, anchor);
        entityData.set(STONE, Block.getId(state));
        entityData.set(FACE, face.get3DDataValue());
        setMode(transition);
        if (transition == CLOSING) playSound(StoneMimics.BURROW, 0.68F, 0.82F);
        nextBlink = tickCount + 80 + random.nextInt(170);
    }

    private Vec3 openingOrigin() {
        return Vec3.atBottomCenterOf(anchor.relative(face())).relative(face(), 0.12);
    }

    public boolean revealFromBlock(ServerLevel level, BlockPos pos, Player player) {
        return pos.equals(anchor) && player.canBeSeenAsEnemy() && wake(level, player);
    }

    private boolean wake(ServerLevel level, @Nullable Player player) {
        if (mode() != HIDDEN || anchor == null) return false;
        Vec3 to = openingOrigin();
        AABB box = getType().getDimensions().makeBoundingBox(to.x, to.y, to.z);
        if (!level.hasChunkAt(BlockPos.containing(to)) || !level.noCollision(this, box)) return false;
        BlockState disguise = rock();
        carryingRock = level.getBlockState(anchor) == disguise && level.removeBlock(anchor, false);
        setPos(to.x, to.y, to.z);
        openingTarget = player;
        entityData.set(EYES, false);
        setMode(OPENING);
        playSound(StoneMimics.REVEAL, 0.90F, 0.90F + random.nextFloat() * 0.14F);
        var burst = Vec3.atCenterOf(anchor).relative(face(), 0.45);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, disguise),
            burst.x, burst.y, burst.z, 18, 0.28, 0.30, 0.28, 0.13);
        return true;
    }

    private static boolean isPickaxeLike(ItemStack tool) {
        return tool.is(ItemTags.PICKAXES) || tool.is(Gauntlets.NETHERITE_GAUNTLET);
    }

    @Override public boolean isPickable() { return mode() != HIDDEN && super.isPickable(); }
    @Override public boolean isPushable() { return mode() == ACTIVE && super.isPushable(); }
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        var tool = source.is(DamageTypeTags.IS_PLAYER_ATTACK) && source.getDirectEntity() instanceof Player player
            ? player.getMainHandItem() : ItemStack.EMPTY;
        boolean pickaxe = isPickaxeLike(tool);
        boolean sword = !pickaxe && tool.is(ItemTags.SWORDS);
        if (!source.is(DamageTypeTags.IS_EXPLOSION)
            && !source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)
            && !pickaxe && !sword) {
            if (mode() != HIDDEN && source.getEntity() instanceof Player && tickCount - lastBounceSoundTick >= 8) {
                lastBounceSoundTick = tickCount;
                playSound(StoneMimics.CLANG, 0.36F, 0.85F + random.nextFloat() * 0.14F);
            }
            return false;
        }
        if (mode() == HIDDEN) {
            wake(level, source.getEntity() instanceof Player player ? player : null);
        }
        if (pickaxe && source.getEntity() != null) {
            float yaw = getYHeadRot() * Mth.DEG_TO_RAD;
            var attacker = source.getEntity();
            double side = (attacker.getX() - getX()) * Mth.cos(yaw) + (attacker.getZ() - getZ()) * Mth.sin(yaw);
            entityData.set(HIT_SIDE, side < 0 ? -1 : 1);
        } else entityData.set(HIT_SIDE, 0);
        boolean hurt = super.hurtServer(level, source, sword ? 2F : amount);
        if (hurt) {
            withoutTarget = 0;
            if (pickaxe) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, rock()),
                getX(), getY(0.55), getZ(), 13, 0.35, 0.42, 0.35, 0.12);
        }
        return hurt;
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide()) updateClientMotion();
        if (!(level() instanceof ServerLevel level) || !isAlive()) return;
        byte mode = mode();
        if (mode == ACTIVE && updateCharge(level)) return;
        if (mode == OPENING && !plantedThisReveal && phaseAge(0) >= PLANT_TICK) {
            plantedThisReveal = true;
            playSound(StoneMimics.ROLL, 0.56F, 0.68F + random.nextFloat() * 0.10F);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, rock()),
                getX(), getY() + 0.18, getZ(), 14, 0.42, 0.12, 0.42, 0.10);
        }
        if (mode == OPENING && phaseAge(0) >= REVEAL_TICKS) {
            setMode(ACTIVE);
            if (openingTarget != null && openingTarget.canBeSeenAsEnemy() && openingTarget.level() == level) setTarget(openingTarget);
            openingTarget = null;
        } else if (mode == CLOSING && phaseAge(0) >= REVEAL_TICKS) {
            if (anchor != null && placeCarriedRock(level)) {
                setMode(HIDDEN);
                var mouth = Vec3.atCenterOf(anchor).relative(face(), 0.52);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, rock()),
                    mouth.x, mouth.y, mouth.z, 15, 0.22, 0.23, 0.22, 0.07);
            } else setMode(ACTIVE);
        }
        if ((tickCount + getId()) % 8 != 0) return;
        if (mode == HIDDEN) {
            if (tickCount >= nextDisguiseCheck) updateDisguise(level);
        } else if (mode == ACTIVE) {
            var target = getTarget();
            if (target != null && target.isAlive() && hasLineOfSight(target)) {
                withoutTarget = 0;
                disguiseFailures = 0;
                nextDisguiseSearch = 0;
            } else if ((withoutTarget += 8) >= HIDE_DELAY) {
                seekDisguise(level);
            }
        }
    }

    private void seekDisguise(ServerLevel level) {
        if (getTarget() != null) {
            setTarget(null);
            getNavigation().stop();
        }
        BlockPos here = blockPosition();
        Direction wall = findWall(level, here);
        if (wall != null && onGround() && (level.getBlockState(here.relative(wall)).is(StoneMimics.ORE)
            || getNavigation().isDone() && withoutTarget > HIDE_DELAY)) {
            var next = Vec3.atBottomCenterOf(here).relative(wall.getOpposite(), 0.12);
            if (position().distanceToSqr(next) <= 0.64 && level.noCollision(this, getBoundingBox().move(next.subtract(position())))) {
                BlockPos candidate = here.relative(wall);
                BlockState state = level.getBlockState(candidate);
                if (!level.removeBlock(candidate, false)) return;
                if (carryingRock && !placeCarriedRock(level)) spawnAtLocation(level, new ItemStack(rock().getBlock()));
                carryingRock = true;
                setPos(next.x, next.y, next.z);
                withoutTarget = 0;
                bind(candidate, state, wall.getOpposite(), CLOSING);
                return;
            }
        }
        if (!getNavigation().isDone() || tickCount < nextDisguiseSearch) return;
        var ores = new HashSet<BlockPos>(8);
        var stones = new HashSet<BlockPos>(8);
        for (BlockPos candidate : BlockPos.withinManhattan(here, 6)) {
            var chunk = level.getChunkSource().getChunkNow(candidate.getX() >> 4, candidate.getZ() >> 4);
            if (chunk == null || !chunk.getBlockState(candidate).isAir()) continue;
            searchCursor.set(candidate.getX(), candidate.getY() - 1, candidate.getZ());
            if (!chunk.getBlockState(searchCursor).isSolidRender()) continue;
            Direction nearby = findWallFast(level, candidate);
            if (nearby != null) {
                var candidates = fastWallWasOre ? ores : stones;
                if (candidates.size() < 6) candidates.add(candidate.immutable());
            }
            if (ores.size() >= 6) break;
        }
        var path = ores.isEmpty() ? null : getNavigation().createPath(ores, 0);
        if ((path == null || !path.canReach()) && !stones.isEmpty()) path = getNavigation().createPath(stones, 0);
        if (path != null && path.canReach() && getNavigation().moveTo(path, 0.85)) {
            disguiseFailures = 0;
            nextDisguiseSearch = tickCount + 40;
        } else {
            nextDisguiseSearch = tickCount + (40 << Math.min(disguiseFailures++, 3));
        }
    }

    private @Nullable Direction findWallFast(ServerLevel level, BlockPos pos) {
        Direction fallback = null;
        fastWallWasOre = false;
        for (Direction towardWall : Direction.Plane.HORIZONTAL) {
            wallCursor.setWithOffset(pos, towardWall);
            var chunk = level.getChunkSource().getChunkNow(wallCursor.getX() >> 4, wallCursor.getZ() >> 4);
            if (chunk == null) continue;
            var state = chunk.getBlockState(wallCursor);
            if (state.hasBlockEntity() || MimicPassages.marked(level, wallCursor, state)) continue;
            if (state.is(StoneMimics.ORE)) {
                fastWallWasOre = true;
                return towardWall;
            }
            if (fallback == null && state.is(StoneMimics.ROCK)) fallback = towardWall;
        }
        return fallback;
    }

    private boolean placeCarriedRock(ServerLevel level) {
        if (!carryingRock || anchor == null || !level.hasChunkAt(anchor) || !level.getBlockState(anchor).isAir()
            || !level.isUnobstructed(rock(), anchor, net.minecraft.world.phys.shapes.CollisionContext.empty())) return false;
        if (!level.setBlockAndUpdate(anchor, rock())) return false;
        carryingRock = false;
        return true;
    }

    @Override public boolean removeWhenFarAway(double distance) {
        return !carryingRock && super.removeWhenFarAway(distance);
    }

    private void updateDisguise(ServerLevel level) {
        if (anchor == null || !level.hasChunkAt(anchor)) return;
        if (level.getBlockState(anchor) != rock()) {
            if (!wake(level, null)) {
                entityData.set(EYES, false);
                setMode(ACTIVE);
            }
            return;
        }
        Player nearest = level.getNearestPlayer(anchor.getX() + 0.5, anchor.getY() + 0.5, anchor.getZ() + 0.5, 42, entity -> entity instanceof Player player && player.canBeSeenAsEnemy());
        if (nearest == null) {
            if (eyesOpen()) entityData.set(EYES, false);
            approachPlayer = 0;
            nextDisguiseCheck = tickCount + 24;
            return;
        }
        nextDisguiseCheck = 0;
        double distance = nearest.distanceToSqr(anchor.getX() + 0.5, anchor.getY() + 0.5, anchor.getZ() + 0.5);
        if (distance < 4.5 * 4.5 && hasLineOfSight(nearest)) {
            if (approachPlayer != nearest.getId()) {
                approachPlayer = nearest.getId();
                approachedAt = level.getGameTime();
            } else if (level.getGameTime() - approachedAt >= WAKE_DELAY && wake(level, nearest)) return;
        } else {
            approachPlayer = 0;
        }
        if (mode() == HIDDEN && distance >= 625 && distance <= 1225 && tickCount >= nextBlink) {
            blinkEnds = tickCount + 24;
            nextBlink = tickCount + 160 + random.nextInt(280);
            entityData.set(EYES, true);
        }
        if (eyesOpen() && (distance < 625 || distance > 1225 || tickCount >= blinkEnds)) entityData.set(EYES, false);
        if (mode() == HIDDEN && distance <= 20.25 && random.nextInt(42) == 0) {
            playSound(StoneMimics.BREATH, 0.15F + random.nextFloat() * 0.08F, 0.78F + random.nextFloat() * 0.16F);
        }
    }

    @Override protected void playStepSound(BlockPos pos, BlockState state) {
        if (mode() == ACTIVE) playSound(StoneMimics.ROLL, 0.30F, 0.9F + random.nextFloat() * 0.14F);
    }

    @Override public boolean doHurtTarget(ServerLevel level, Entity target) {
        entityData.set(STRIKE, (int) level.getGameTime());
        playSound(StoneMimics.ATTACK, 0.72F, 0.90F + random.nextFloat() * 0.16F);
        return super.doHurtTarget(level, target);
    }

    @Override protected SoundEvent getHurtSound(DamageSource source) { return StoneMimics.HURT; }
    @Override protected void playHurtSound(DamageSource source) {
        boolean pickaxe = source.is(DamageTypeTags.IS_PLAYER_ATTACK) && source.getDirectEntity() instanceof Player player
            && isPickaxeLike(player.getMainHandItem());
        playSound(pickaxe ? getHurtSound(source) : StoneMimics.CLANG, pickaxe ? 1.15F : 0.31F,
            pickaxe ? (0.88F + random.nextFloat() * 0.14F) : (0.74F + random.nextFloat() * 0.12F));
    }

    @Override protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
        super.dropCustomDeathLoot(level, source, killedByPlayer);
        if (carryingRock) {
            carryingRock = false;
            spawnAtLocation(level, new ItemStack(rock().getBlock()));
        }
    }
    @Override protected SoundEvent getDeathSound() { return StoneMimics.DEATH; }

    @Override protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.storeNullable("Wall", BlockPos.CODEC, anchor);
        out.store("Rock", BlockState.CODEC, rock());
        out.putInt("WallFace", face().get3DDataValue());
        out.putByte("MimicMode", mode());
        out.putBoolean("CarryingRock", carryingRock);
    }

    @Override protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        anchor = in.read("Wall", BlockPos.CODEC).orElse(null);
        entityData.set(SOURCE_POS, anchor != null ? anchor : BlockPos.ZERO);
        entityData.set(STONE, Block.getId(in.read("Rock", BlockState.CODEC).orElse(Blocks.STONE.defaultBlockState())));
        int face = in.getIntOr("WallFace", Direction.SOUTH.get3DDataValue());
        entityData.set(FACE, Direction.from3DDataValue(face).getAxis().isHorizontal() ? face : Direction.SOUTH.get3DDataValue());
        byte saved = in.getByteOr("MimicMode", ACTIVE);
        carryingRock = in.getBooleanOr("CarryingRock", false);
        setMode(anchor != null && !carryingRock && (saved == HIDDEN || saved == CLOSING) ? HIDDEN : ACTIVE);
        nextBlink = tickCount + 100 + random.nextInt(160);
    }
}
