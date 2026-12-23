package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.BracerLayer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
abstract class PlayerBracerGuardMixin {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void vanillaIdeas$poseBracerGuard(HumanoidRenderState state, CallbackInfo callback) {
        if (!(state instanceof AvatarRenderState avatar) || avatar.isFallFlying || avatar.swimAmount > 0.0F) {
            return;
        }
        float left = avatar.getDataOrDefault(BracerLayer.LEFT_GUARD, 0.0F);
        float right = avatar.getDataOrDefault(BracerLayer.RIGHT_GUARD, 0.0F);
        if (left > 0.0F) {
            vanillaIdeas$applyGuard(leftArm, head, false, left, avatar.isCrouching);
        }
        if (right > 0.0F) {
            vanillaIdeas$applyGuard(rightArm, head, true, right, avatar.isCrouching);
        }
    }

    @Unique
    private static void vanillaIdeas$applyGuard(ModelPart arm, ModelPart head, boolean right, float progress, boolean crouching) {
        float blend = progress * progress * (3.0F - 2.0F * progress);
        float targetX = -1.32F + Math.clamp(head.xRot * 0.65F, -0.75F, 0.35F) + (crouching ? 0.25F : 0.0F);
        float targetY = (right ? -0.78F : 0.78F) + Math.clamp(head.yRot * 0.55F, -0.30F, 0.30F);
        float targetZ = right ? -0.18F : 0.18F;
        arm.xRot = Mth.lerp(blend, arm.xRot, targetX);
        arm.yRot = Mth.lerp(blend, arm.yRot, targetY);
        arm.zRot = Mth.lerp(blend, arm.zRot, targetZ);
    }
}
