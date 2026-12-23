package io.github.vanillaideas.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.vanillaideas.bracer.Bracers;
import io.github.vanillaideas.client.BracerLayer;
import io.github.vanillaideas.client.BracerArmArmor;
import io.github.vanillaideas.gauntlet.Gauntlets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonBracerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Shadow
    protected abstract void submitPlayerArm(PoseStack pose, SubmitNodeCollector collector, int light,
                                            float inverseArmHeight, float attack, InteractionHand hand,
                                            HumanoidArm arm, PlayerRenderState player);

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$renderWornBracer(PlayerRenderState player, FirstPersonHandsAndItemsRenderState hands,
                                             float partialTicks, float xRot, InteractionHand hand, float attack,
                                             ItemStack stack, float inverseArmHeight, PoseStack pose,
                                             SubmitNodeCollector collector, int light, CallbackInfo callback) {
        boolean isBracer = stack.is(Bracers.GOLDEN_BRACER);
        boolean isGauntlet = stack.is(Gauntlets.NETHERITE_GAUNTLET);
        if (!isBracer && !isGauntlet) {
            return;
        }
        callback.cancel();
        var avatar = player.avatarRenderState;
        if (hands.isScoping || avatar == null || avatar.isInvisible) {
            return;
        }

        HumanoidArm arm = hand.asArm(avatar.mainArm);
        boolean right = arm == HumanoidArm.RIGHT;
        if (isGauntlet) {
            pose.pushPose();
            submitPlayerArm(pose, collector, light, inverseArmHeight, attack, hand, arm, player);
            var model = minecraft.getEntityRenderDispatcher().getRenderer(avatar).getModel();
            var animatedArm = right ? model.rightArm : model.leftArm;
            boolean armored = BracerArmArmor.submit(pose, collector, light, animatedArm, arm, avatar);
            BracerLayer.submitGauntletToArm(pose, collector, light, animatedArm, arm, avatar, armored);
            pose.popPose();
            return;
        }
        float sign = right ? 1.0F : -1.0F;
        pose.pushPose();
        float guard = hands.getDataOrDefault(hand == InteractionHand.MAIN_HAND ? BracerLayer.MAIN_GUARD : BracerLayer.OFF_GUARD, 0.0F);
        float raise = guard * guard * (3.0F - 2.0F * guard);
        // Apply equip/cooldown drop in camera space so raising or disabling drops straight down like a vanilla shield.
        pose.translate(0.0F, inverseArmHeight * -0.6F, 0.0F);
        // Pivot around the idle forearm bracer to swing horizontally across the lower corner without obscuring the crosshair.
        float pivotX = sign * 0.62F;
        float pivotY = -0.64F;
        float pivotZ = -0.81F;
        pose.translate(pivotX - sign * 0.18F * raise, pivotY + 0.20F * raise, pivotZ + 0.05F * raise);
        pose.rotateDegrees(Axis.ZP, sign * 66.0F * raise);
        pose.rotateDegrees(Axis.YP, sign * 48.0F * raise);
        pose.rotateDegrees(Axis.XP, 16.0F * raise);
        pose.translate(-pivotX, -pivotY, -pivotZ);
        submitPlayerArm(pose, collector, light, 0.0F, attack * (1.0F - raise), hand, arm, player);
        var model = minecraft.getEntityRenderDispatcher().getRenderer(avatar).getModel();
        var animatedArm = right ? model.rightArm : model.leftArm;
        boolean armored = BracerArmArmor.submit(pose, collector, light, animatedArm, arm, avatar);
        BracerLayer.submitToArm(pose, collector, light, animatedArm, arm, avatar, armored, stack.hasFoil());
        pose.popPose();
    }
}
