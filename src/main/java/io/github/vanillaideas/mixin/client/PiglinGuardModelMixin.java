package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.BracerLayer;
import net.minecraft.client.model.monster.piglin.PiglinModel;
import net.minecraft.client.renderer.entity.state.PiglinRenderState;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PiglinModel.class)
abstract class PiglinGuardModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/PiglinRenderState;)V", at = @At("TAIL"))
    private void vanillaIdeas$braceLeftArm(PiglinRenderState state, CallbackInfo callback) {
        float progress = state.getDataOrDefault(BracerLayer.BRUTE_GUARD, 0.0F);
        if (progress > 0.0F) {
            var model = (PiglinModel) (Object) this;
            var arm = model.leftArm;
            float blend = progress * progress * (3.0F - 2.0F * progress);
            float targetX = -1.34F + Math.clamp(model.head.xRot * 0.55F, -0.60F, 0.30F);
            float targetY = 0.78F + Math.clamp(model.head.yRot * 0.45F, -0.25F, 0.25F);
            arm.xRot = Mth.lerp(blend, arm.xRot, targetX);
            arm.yRot = Mth.lerp(blend, arm.yRot, targetY);
            arm.zRot = Mth.lerp(blend, arm.zRot, 0.18F);
        }
    }
}
