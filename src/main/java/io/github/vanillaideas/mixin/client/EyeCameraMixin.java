package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.EndersentEyeClient;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Smoothly blends camera position and orientation between the player's body and the floating Endersent's Eye
 * without touching Portal Peek panoramic captures or hiding the real player body.
 */
@Mixin(value = Camera.class, priority = 900)
abstract class EyeCameraMixin {
    @Shadow private boolean isPanoramicMode;
    @Shadow private boolean detached;
    @Shadow private Vec3 position;
    @Shadow private @Nullable Level level;
    @Shadow private @Nullable Entity entity;
    @Shadow private float xRot;
    @Shadow private float yRot;
    @Shadow @Final private Minecraft minecraft;

    @Shadow protected abstract void setPosition(Vec3 pos);

    @Shadow protected abstract void setRotation(float yRot, float xRot);

    @Shadow protected abstract float getMaxZoom(float cameraDist);

    @Shadow protected abstract void move(float forwards, float up, float left);

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void vanillaIdeas$zoomWithEye(float partialTicks, CallbackInfoReturnable<Float> callback) {
        if (!this.isPanoramicMode && EndersentEyeClient.isCameraActive()
            && this.level instanceof ClientLevel clientLevel
            && EndersentEyeClient.hasCameraTarget(clientLevel)) {
            callback.setReturnValue(callback.getReturnValue() * EndersentEyeClient.getZoom(partialTicks));
        }
    }

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void vanillaIdeas$applyEndersentEyeCamera(float partialTicks, CallbackInfo ci) {
        if (this.isPanoramicMode || this.entity == null || !(this.level instanceof ClientLevel clientLevel)) {
            return;
        }
        if (!EndersentEyeClient.isCameraActive()) {
            return;
        }
        Vec3 eyeTarget = EndersentEyeClient.getInterpolatedEyeTarget(clientLevel, partialTicks);
        if (eyeTarget == null) {
            return;
        }

        float blend = EndersentEyeClient.getSmoothedBlend(partialTicks);
        if (blend <= 0.002F) {
            return;
        }

        Vec3 bodyCamPos = this.position;
        float bodyYaw = this.yRot;
        float bodyPitch = this.xRot;

        float targetYaw = EndersentEyeClient.getCameraYaw();
        float targetPitch = EndersentEyeClient.getCameraPitch();
        boolean thirdPerson = !this.minecraft.options.getCameraType().isFirstPerson();
        if (thirdPerson && this.minecraft.options.getCameraType().isMirrored()) {
            targetYaw += 180.0F;
            targetPitch = -targetPitch;
        }

        Vec3 blendedPos = bodyCamPos.lerp(eyeTarget, blend);
        float blendedYaw = Mth.rotLerp(blend, bodyYaw, targetYaw);
        float blendedPitch = Mth.lerp(blend, bodyPitch, targetPitch);

        if (blend < 0.999F) {
            Vec3 anchor = blend < 0.5F ? bodyCamPos : eyeTarget;
            blendedPos = vanillaIdeas$clipCamera(clientLevel, anchor, blendedPos);
        }
        this.setRotation(blendedYaw, blendedPitch);
        this.setPosition(blendedPos);

        // Keep own real body rendered in the world whenever camera separates from body.
        this.detached = thirdPerson || blend > 0.04F;

        if (thirdPerson) {
            this.move(-this.getMaxZoom(3.5F * blend), 0.0F, 0.0F);
        } else if (blend > 0.7F) {
            // Prevent clipping inside an adjacent opaque block while looking near a wall.
            Vec3 look = Vec3.directionFromRotation(this.xRot, this.yRot);
            HitResult wallClip = clientLevel.clip(new ClipContext(
                blendedPos,
                blendedPos.add(look.scale(0.18)),
                ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE,
                this.entity
            ));
            if (wallClip.getType() != HitResult.Type.MISS) {
                Vec3 retreat = blendedPos.subtract(look.scale(0.14 * (blend - 0.7F) / 0.3F));
                this.setPosition(vanillaIdeas$clipCamera(clientLevel, blendedPos, retreat));
            }
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private Vec3 vanillaIdeas$clipCamera(ClientLevel level, Vec3 from, Vec3 to) {
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, this.entity));
        return hit.getType() == HitResult.Type.MISS ? to : hit.getLocation().lerp(from, 0.02);
    }
}
