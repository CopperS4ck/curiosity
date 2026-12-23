package io.github.vanillaideas.mixin;

import io.github.vanillaideas.arrow.ModArrows;
import io.github.vanillaideas.arrow.SpecialArrow;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes slime blocks bounce all projectiles off their hit face, matching the slime arrow's ricochet feel.
 */
@Mixin(Projectile.class)
abstract class ProjectileMixin extends Entity {
    private static final double SLIME_BOUNCE_RETENTION = 0.85;
    private static final double SLIME_MAX_BOUNCE_SPEED = 1.5;
    private static final double SLIME_MIN_SPEED_SQR = 0.04;

    @Shadow protected abstract void updateRotation();

    private ProjectileMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Inject(method = "onHit", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$bounceOffSlimeBlock(HitResult hitResult, CallbackInfo ci) {
        if (!IdeasConfig.enabled(Feature.SLIME_BLOCK_DEFLECT)) {
            return;
        }
        if (!(hitResult instanceof BlockHitResult blockHit)) {
            return;
        }
        if ((Object) this instanceof SpecialArrow special && special.getType() == ModArrows.SLIME_TYPE) {
            return;
        }
        var state = this.level().getBlockState(blockHit.getBlockPos());
        if (!state.is(Blocks.SLIME_BLOCK)) {
            return;
        }
        Vec3 velocity = this.getDeltaMovement();
        double speedSqr = velocity.lengthSqr();
        if (speedSqr < SLIME_MIN_SPEED_SQR) {
            return;
        }
        Vec3 normal = Vec3.ZERO.relative(blockHit.getDirection(), 1);
        double incoming = velocity.dot(normal);
        if (incoming >= 0.0) {
            return;
        }
        double speed = Math.sqrt(speedSqr);
        double bounceScale = Math.min(SLIME_BOUNCE_RETENTION, SLIME_MAX_BOUNCE_SPEED / speed);
        Vec3 reflected = velocity.subtract(normal.scale(2.0 * incoming)).scale(bounceScale);

        this.setPos(blockHit.getLocation().add(normal.scale(0.005)));
        if ((Object) this instanceof AbstractArrow arrow) {
            arrow.setCritArrow(false);
        }
        this.setDeltaMovement(reflected);
        this.updateRotation();

        if (this.level() instanceof ServerLevel server) {
            Vec3 point = this.position();
            server.sendParticles(ParticleTypes.ITEM_SLIME, point.x, point.y, point.z, 3, 0.06, 0.06, 0.06, 0.04);
            this.playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.35F, 1.2F);
        }
        ci.cancel();
    }
}
