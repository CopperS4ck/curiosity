package io.github.vanillaideas.arrow;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Position;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

public final class SpecialArrow extends AbstractArrow {
    private static final int MAX_BOUNCES = 5;
    private static final double BOUNCE_SPEED_RETENTION = 0.85;
    private static final double MAX_BOUNCE_SPEED = 1.22;
    private static final double SLIME_ASSIST_RANGE = 12.0;
    private static final double SLIME_ASSIST_MIN_DOT = 0.848;
    private static final String FIRST_IMPACT_SPEED = "vanilla_ideas:first_impact_speed";
    private double firstImpactSpeed;
    private static final String BOUNCES = "vanilla_ideas:bounces";
    private static final EntityDataAccessor<Byte> BOUNCES_LEFT = SynchedEntityData.defineId(
        SpecialArrow.class, EntityDataSerializers.BYTE);
    private static final float GALE_LAUNCH_SPEED = 1.3F;
    private static final String FASTER_SHOT = "vanilla_ideas:faster_shot";
    private static final String MULTISHOT_COPY = "vanilla_ideas:multishot_copy";
    private static final String ORIGIN = "vanilla_ideas:origin";
    private static final String ORIGIN_DIMENSION = "vanilla_ideas:origin_dimension";
    private boolean fasterShot;
    private boolean multishotCopy;
    private @Nullable Vec3 origin;
    private @Nullable ResourceKey<Level> originDimension;

    public SpecialArrow(EntityType<? extends SpecialArrow> type, Level level) {
        super(type, level);
    }

    SpecialArrow(EntityType<SpecialArrow> type, Level level, LivingEntity owner, ItemStack ammo, @Nullable ItemStack weapon) {
        super(type, owner, level, ammo, weapon);
        initializeShot();
    }

    SpecialArrow(EntityType<SpecialArrow> type, Level level, Position pos, ItemStack ammo) {
        super(type, pos.x(), pos.y(), pos.z(), level, ammo, null);
        initializeShot();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BOUNCES_LEFT, (byte) MAX_BOUNCES);
    }

    public boolean ignoresWaterResistance() {
        return getType() == ModArrows.PRISMARINE_TYPE;
    }

    @Override
    public boolean isPushedByFluid() {
        return !ignoresWaterResistance() && super.isPushedByFluid();
    }

    private void initializeShot() {
        if (getType() == ModArrows.GALE_TYPE) {
            origin = position();
            originDimension = level().dimension();
        } else if (getType() == ModArrows.EXPLOSIVE_TYPE) {
            pickup = Pickup.DISALLOWED;
        }
    }

    @Override
    protected ItemStack getDefaultPickupItem() {
        if (getType() == ModArrows.GALE_TYPE) {
            return new ItemStack(ModArrows.GALE);
        }
        if (getType() == ModArrows.TORCH_TYPE) {
            return new ItemStack(ModArrows.TORCH);
        }
        if (getType() == ModArrows.PRISMARINE_TYPE) {
            return new ItemStack(ModArrows.PRISMARINE);
        }
        if (getType() == ModArrows.POUCH_TYPE) {
            return new ItemStack(ModArrows.POUCH);
        }
        if (getType() == ModArrows.SLIME_TYPE) {
            return new ItemStack(ModArrows.SLIME);
        }
        return new ItemStack(ModArrows.EXPLOSIVE);
    }

    @Override
    protected boolean tryPickup(Player player) {
        return getType() != ModArrows.EXPLOSIVE_TYPE && super.tryPickup(player);
    }

    @Override
    public void shoot(double x, double y, double z, float speed, float spread) {
        if (getType() == ModArrows.GALE_TYPE) {
            if (origin == null) {
                initializeShot();
            }
            fasterShot = true;
            speed *= GALE_LAUNCH_SPEED;
        }
        super.shoot(x, y, z, getType() == ModArrows.SLIME_TYPE ? speed * 0.92F : speed, spread);
    }

    public double vanillaImpactSpeed(double actualSpeed) {
        if (getType() == ModArrows.SLIME_TYPE && entityData.get(BOUNCES_LEFT) < MAX_BOUNCES) {
            return Math.max(actualSpeed, firstImpactSpeed);
        }
        return fasterShot ? actualSpeed / GALE_LAUNCH_SPEED : actualSpeed;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() || !isAlive() || isInGround() || isNoPhysics()
            || getDeltaMovement().lengthSqr() < 0.01) {
            return;
        }
        if (getType() == ModArrows.GALE_TYPE && tickCount % 3 != 2) {
            level().addParticle(ParticleTypes.SMALL_GUST, getX(), getY(), getZ(), 0, 0, 0);
        } else if (getType() == ModArrows.TORCH_TYPE && tickCount % 3 != 2) {
            level().addParticle(ParticleTypes.FLAME, getX(), getY(), getZ(), 0, 0.005, 0);
        }
    }

    public float scaleHitDamage(float vanillaDamage, Vec3 impact) {
        if (getType() == ModArrows.GALE_TYPE && origin != null && level().dimension().equals(originDimension)) {
            double distance = origin.distanceTo(impact);
            double multiplier = distance <= 10.0
                ? 0.5 + 0.5 * (distance / 10.0)
                : 1.0 + 0.75 * Math.min((distance - 10.0) / 54.0, 1.0);
            return (float) (vanillaDamage * multiplier);
        }
        return vanillaDamage;
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (getType() == ModArrows.EXPLOSIVE_TYPE) {
            if (level() instanceof ServerLevel level) {
                explode(level, hit.getLocation(), BlockPos.containing(hit.getLocation()), hit.getEntity());
            } else {
                discard();
            }
            return;
        }
        if (level() instanceof ServerLevel server && hasRecoverablePouch()) {
            // Vanilla can drop rejected arrows itself. Use one recovery path for a loaded pouch.
            pickup = Pickup.DISALLOWED;
            try {
                super.onHitEntity(hit);
            } finally {
                pickup = Pickup.ALLOWED;
            }
            if (isRemoved()) {
                spawnAtLocation(server, getPickupItemStackOrigin().copy(), 0.1F);
            }
            return;
        }
        super.onHitEntity(hit);
    }

    @Override
    protected void tickDespawn() {
        boolean recover = hasRecoverablePouch();
        super.tickDespawn();
        if (recover && isRemoved() && level() instanceof ServerLevel server) {
            spawnAtLocation(server, getPickupItemStackOrigin().copy(), 0.1F);
        }
    }

    private boolean hasRecoverablePouch() {
        return getType() == ModArrows.POUCH_TYPE && isAlive() && pickup == Pickup.ALLOWED
            && PouchArrowItem.hasItems(getPickupItemStackOrigin());
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        if (getType() == ModArrows.EXPLOSIVE_TYPE) {
            if (level() instanceof ServerLevel level) {
                explode(level, hit.getLocation(), hit.getBlockPos(), null);
            } else {
                discard();
            }
            return;
        }
        if (getType() == ModArrows.TORCH_TYPE && level() instanceof ServerLevel level && placeTorch(level, hit)) {
            discard();
            return;
        }
        if (getType() == ModArrows.SLIME_TYPE && bounce(hit)) {
            return;
        }
        super.onHitBlock(hit);
    }

    private boolean bounce(BlockHitResult hit) {
        byte remaining = entityData.get(BOUNCES_LEFT);
        Vec3 velocity = getDeltaMovement();
        if (remaining == 0 || velocity.lengthSqr() < 1.0E-8) {
            return false;
        }

        Vec3 normal = Vec3.ZERO.relative(hit.getDirection(), 1);
        double incoming = velocity.dot(normal);
        // Leave the collision face before the next vanilla movement step.
        setPos(hit.getLocation().add(normal.scale(0.001)));
        if (incoming >= 0) {
            return true;
        }

        // A ricochet skips vanilla's block-hit cleanup of the critical trail.
        setCritArrow(false);
        entityData.set(BOUNCES_LEFT, (byte) (remaining - 1));
        double incomingSpeed = velocity.length();
        if (remaining == MAX_BOUNCES) {
            firstImpactSpeed = incomingSpeed;
        }
        double bounceScale = Math.min(BOUNCE_SPEED_RETENTION, MAX_BOUNCE_SPEED / incomingSpeed);
        Vec3 reflected = velocity.subtract(normal.scale(2 * incoming)).scale(bounceScale);
        if (level() instanceof ServerLevel server) {
            reflected = steerSlimeRicochet(server, hit.getLocation().add(normal.scale(0.05)), reflected, normal);
        }
        setDeltaMovement(reflected);
        updateRotation();
        if (level() instanceof ServerLevel server) {
            var state = server.getBlockState(hit.getBlockPos());
            state.onProjectileHit(server, state, hit, this);
            var weapon = getWeaponItem();
            if (weapon != null) {
                hitBlockEnchantmentEffects(server, hit, weapon);
            }
            Vec3 point = position();
            server.sendParticles(ParticleTypes.ITEM_SLIME, point.x, point.y, point.z, 3, 0.06, 0.06, 0.06, 0.04);
            playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.3F, 1.25F);
        }
        return true;
    }

    private Vec3 steerSlimeRicochet(ServerLevel level, Vec3 origin, Vec3 reflected, Vec3 normal) {
        double speed = reflected.length();
        if (speed < 1.0E-4) {
            return reflected;
        }
        Vec3 dir = reflected.scale(1.0 / speed);
        Entity owner = getOwner();
        AABB box = new AABB(origin, origin).inflate(SLIME_ASSIST_RANGE);
        LivingEntity best = null;
        Vec3 bestDir = null;
        double bestDistance = SLIME_ASSIST_RANGE;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, box,
                entity -> entity.isAlive() && !entity.isSpectator() && entity.isAttackable() && entity != owner)) {
            if (owner instanceof Player shooter && candidate instanceof Player victim && !shooter.canHarmPlayer(victim)) {
                continue;
            }
            Vec3 center = candidate.getBoundingBox().getCenter();
            double dist = origin.distanceTo(center);
            if (dist < 0.25 || dist >= bestDistance) {
                continue;
            }
            Vec3 aimPoint = center.add(0.0, 0.03 * dist, 0.0);
            Vec3 toTarget = aimPoint.subtract(origin).normalize();
            double dot = dir.dot(toTarget);
            if (dot > SLIME_ASSIST_MIN_DOT && toTarget.dot(normal) >= 0.0 && level.clip(new ClipContext(origin, aimPoint,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS) {
                bestDistance = dist;
                best = candidate;
                bestDir = toTarget;
            }
        }
        return best != null ? dir.lerp(bestDir, 0.48).normalize().scale(speed) : reflected;
    }

    @Override
    protected void doPostHurtEffects(LivingEntity target) {
        super.doPostHurtEffects(target);
        if (getType() == ModArrows.TORCH_TYPE && level() instanceof ServerLevel && !target.fireImmune() && !isOnFire()) {
            target.igniteForSeconds(4);
        } else if (getType() == ModArrows.SLIME_TYPE && level() instanceof ServerLevel server) {
            boolean bounced = entityData.get(BOUNCES_LEFT) < MAX_BOUNCES;
            target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, bounced ? 80 : 50, bounced ? 1 : 0));
            Vec3 push = getDeltaMovement().multiply(1.0, 0.0, 1.0);
            if (push.lengthSqr() > 1.0E-5) {
                push = push.normalize();
                target.push(push.x * 0.35, 0.12, push.z * 0.35);
            }
            Vec3 point = target.getBoundingBox().getCenter();
            server.sendParticles(ParticleTypes.ITEM_SLIME, point.x, point.y, point.z, 8, 0.18, 0.18, 0.18, 0.06);
            playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.6F, bounced ? 1.15F : 0.95F);
        }
    }

    public void markSideProjectile() {
        if (getType() == ModArrows.TORCH_TYPE) {
            multishotCopy = true;
        }
    }

    private boolean placeTorch(ServerLevel level, BlockHitResult hit) {
        Direction face = hit.getDirection();
        if (face == Direction.DOWN || multishotCopy || !(getOwner() instanceof ServerPlayer owner) || owner.isSpectator()) {
            return false;
        }
        // Creative ammo uses the same intangible flag as Multishot copies.
        if (getPickupItemStackOrigin().has(DataComponents.INTANGIBLE_PROJECTILE) && !owner.hasInfiniteMaterials()) {
            return false;
        }

        BlockPos support = hit.getBlockPos();
        BlockPos target = support.relative(face);
        var torch = new ItemStack(Items.TORCH);
        if (!level.getWorldBorder().isWithinBounds(target) || !level.isInWorldBounds(target)
            || !level.getBlockState(target).isAir() || !owner.mayInteract(level, support)
            || !owner.mayInteract(level, target) || !owner.mayUseItemAt(target, face, torch)) {
            return false;
        }

        var context = new BlockPlaceContext(owner, InteractionHand.MAIN_HAND, torch, hit) {
            @Override
            public Direction[] getNearestLookingDirections() {
                return new Direction[] {face.getOpposite()};
            }
        };
        return context.getClickedPos().equals(target) && ((BlockItem) Items.TORCH).place(context).consumesAction();
    }

    private void explode(ServerLevel level, Vec3 impact, BlockPos center, @Nullable Entity directHit) {
        if (!isAlive()) {
            return;
        }
        discard();
        Entity owner = getOwner();
        DamageSource arrowSource = damageSources().arrow(this, owner == null ? this : owner);
        DamageSource blastSource = damageSources().explosion(this, owner);
        AABB area = new AABB(center.getX() - 1, center.getY(), center.getZ() - 1,
            center.getX() + 2, center.getY() + 2, center.getZ() + 2);

        for (Entity target : level.getEntities(this, area, entity -> entity.isAlive() && !entity.isSpectator())) {
            if (owner instanceof Player shooter && target instanceof Player victim && victim != shooter
                && !shooter.canHarmPlayer(victim)) {
                continue;
            }
            float damage = explosiveDamage(level, target, arrowSource);
            if (target.hurtServer(level, blastSource, damage)) {
                Vec3 away = target.position().subtract(impact).multiply(1, 0, 1).normalize();
                if (target instanceof LivingEntity living) {
                    living.knockback(0.3, -away.x, -away.z, blastSource, damage);
                } else {
                    target.push(away.x * 0.3, 0.1, away.z * 0.3);
                }
                if (target == directHit) {
                    if (owner instanceof LivingEntity shooter) {
                        shooter.setLastHurtMob(target);
                    }
                    EnchantmentHelper.doPostAttackEffectsWithItemSource(level, target, blastSource, getWeaponItem());
                }
            }
        }

        // Use vanilla's visual packet so client explosion mods can replace the animation.
        var effect = new ClientboundExplodePacket(impact, 1.25F, 0,
            Optional.of(ParticleTypes.EXPLOSION), Optional.empty(), WeightedList.of());
        for (ServerPlayer viewer : level.players()) {
            level.sendParticles(viewer, false, impact.x, impact.y, impact.z, effect);
        }
        level.playSound(null, impact.x, impact.y, impact.z, SoundEvents.GENERIC_EXPLODE,
            SoundSource.NEUTRAL, 0.75F, 1.2F);
    }

    private float explosiveDamage(ServerLevel level, Entity target, DamageSource arrowSource) {
        float damage = (float) ((ArrowBaseDamage) (Object) this).vanillaIdeas$getBaseDamage();
        if (getWeaponItem() != null) {
            damage = EnchantmentHelper.modifyDamage(level, getWeaponItem(), target, arrowSource, damage);
        }
        int vanillaDamage = Mth.ceil(Math.clamp((float) getDeltaMovement().length() * damage, 0.0, Integer.MAX_VALUE));
        long critical = isCritArrow() ? random.nextInt(vanillaDamage / 2 + 2) : 0;
        return Math.min(vanillaDamage + critical, Integer.MAX_VALUE) * 0.75F;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        if (getType() == ModArrows.SLIME_TYPE) {
            output.putByte(BOUNCES, entityData.get(BOUNCES_LEFT));
            if (firstImpactSpeed > 0) {
                output.putDouble(FIRST_IMPACT_SPEED, firstImpactSpeed);
            }
        }
        if (fasterShot) {
            output.putBoolean(FASTER_SHOT, true);
        }
        if (multishotCopy) {
            output.putBoolean(MULTISHOT_COPY, true);
        }
        output.storeNullable(ORIGIN, Vec3.CODEC, origin);
        output.storeNullable(ORIGIN_DIMENSION, Level.RESOURCE_KEY_CODEC, originDimension);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        if (getType() == ModArrows.SLIME_TYPE) {
            entityData.set(BOUNCES_LEFT, (byte) Math.clamp(input.getByteOr(BOUNCES, (byte) MAX_BOUNCES), 0, MAX_BOUNCES));
            double savedSpeed = input.getDoubleOr(FIRST_IMPACT_SPEED, 0.0);
            firstImpactSpeed = Double.isFinite(savedSpeed) && savedSpeed > 0 ? savedSpeed : 0.0;
        }
        fasterShot = input.getBooleanOr(FASTER_SHOT, false);
        multishotCopy = input.getBooleanOr(MULTISHOT_COPY, false);
        origin = input.read(ORIGIN, Vec3.CODEC).orElse(null);
        originDimension = input.read(ORIGIN_DIMENSION, Level.RESOURCE_KEY_CODEC).orElse(null);
    }
}
