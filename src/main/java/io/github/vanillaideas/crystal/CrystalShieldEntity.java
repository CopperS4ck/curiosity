package io.github.vanillaideas.crystal;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * Orbiting physical shield panel around a Shielded End Crystal.
 * Players must hit or shoot each shield directly to shatter it before the crystal core becomes vulnerable.
 */
public final class CrystalShieldEntity extends Entity {
    public static final double ORBIT_RADIUS = 1.38;
    public static final double ORBIT_HEIGHT_OFFSET = 0.65;

    private static final EntityDataAccessor<Integer> DATA_PARENT_ID =
        SynchedEntityData.defineId(CrystalShieldEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> DATA_SLOT =
        SynchedEntityData.defineId(CrystalShieldEntity.class, EntityDataSerializers.BYTE);

    private @Nullable UUID parentUuid;
    private @Nullable EndCrystal cachedParent;

    public CrystalShieldEntity(EntityType<? extends CrystalShieldEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public void attach(EndCrystal parent, int slot) {
        this.parentUuid = parent.getUUID();
        this.cachedParent = parent;
        this.entityData.set(DATA_PARENT_ID, parent.getId());
        this.entityData.set(DATA_SLOT, (byte) slot);
        syncOrbitTransform(parent, slot);
    }

    public int getSlot() {
        return this.entityData.get(DATA_SLOT) & 0xFF;
    }

    public int getParentId() {
        return this.entityData.get(DATA_PARENT_ID);
    }

    public @Nullable UUID getParentUuid() {
        return this.parentUuid;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_PARENT_ID, -1);
        builder.define(DATA_SLOT, (byte) 0);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        this.entityData.set(DATA_SLOT, input.getByteOr("Slot", (byte) 0));
        String uuidStr = input.getStringOr("ParentUuid", "");
        if (!uuidStr.isEmpty()) {
            try {
                this.parentUuid = UUID.fromString(uuidStr);
            } catch (IllegalArgumentException ignored) {
                this.parentUuid = null;
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putByte("Slot", (byte) getSlot());
        if (this.parentUuid != null) {
            output.putString("ParentUuid", this.parentUuid.toString());
        }
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean hurtClient(DamageSource source) {
        return !(source.getEntity() instanceof EnderDragon);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (this.isRemoved() || source.getEntity() instanceof EnderDragon) {
            return false;
        }
        EndCrystal parent = resolveParent(level);
        int slot = getSlot();
        if (parent instanceof CrystalAccess access) {
            int mask = access.vanillaIdeas$getCharges() & DragonCrystals.SHIELD_FULL_MASK;
            access.vanillaIdeas$setCharges(mask & ~(1 << slot));
        }

        double cx = this.getX();
        double cy = this.getY() + this.getBbHeight() * 0.5;
        double cz = this.getZ();
        SoundEvents.GLASS.breakSound().ifPresent(s ->
            level.playSound(null, cx, cy, cz, s.value(), SoundSource.HOSTILE, 1.35F, 1.15F));
        SoundEvents.AMETHYST_CLUSTER.breakSound().ifPresent(s ->
            level.playSound(null, cx, cy, cz, s.value(), SoundSource.HOSTILE, 1.1F, 1.35F));
        level.sendParticles(ParticleTypes.END_ROD, cx, cy, cz, 10, 0.25, 0.3, 0.25, 0.08);
        level.sendParticles(ParticleTypes.WITCH, cx, cy, cz, 8, 0.25, 0.3, 0.25, 0.05);

        Entity direct = source.getDirectEntity();
        if (direct != null && direct != source.getEntity()) {
            direct.discard();
        }
        this.discard();
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel server) {
            EndCrystal parent = resolveParent(server);
            if (parent == null || parent.isRemoved() || !DragonCrystals.isEnabled()) {
                this.discard();
                return;
            }
            if (parent instanceof CrystalAccess access) {
                if (access.vanillaIdeas$getVariant() != DragonCrystals.VARIANT_SHIELDED
                    || (access.vanillaIdeas$getCharges() & (1 << getSlot())) == 0) {
                    this.discard();
                    return;
                }
            }
            if (this.entityData.get(DATA_PARENT_ID) != parent.getId()) {
                this.entityData.set(DATA_PARENT_ID, parent.getId());
            }
            syncOrbitTransform(parent, getSlot());
        }
    }

    private void syncOrbitTransform(EndCrystal parent, int slot) {
        double angle = DragonCrystals.shieldWorldAngle(parent, slot);
        double sx = parent.getX() + Math.cos(angle) * ORBIT_RADIUS;
        double sy = parent.getY() + ORBIT_HEIGHT_OFFSET;
        double sz = parent.getZ() + Math.sin(angle) * ORBIT_RADIUS;
        this.setPos(sx, sy, sz);
        float yawDeg = (float) Math.toDegrees(angle) - 90.0F;
        this.setYRot(yawDeg);
    }

    private @Nullable EndCrystal resolveParent(ServerLevel level) {
        if (this.cachedParent != null && !this.cachedParent.isRemoved()) {
            return this.cachedParent;
        }
        if (this.parentUuid != null) {
            Entity e = level.getEntity(this.parentUuid);
            if (e instanceof EndCrystal crystal) {
                this.cachedParent = crystal;
                return crystal;
            }
        }
        return null;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128.0 * 128.0;
    }
}
