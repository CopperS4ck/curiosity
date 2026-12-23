package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.belt.ToolBelts;
import io.github.vanillaideas.bracer.Bracers;
import io.github.vanillaideas.client.BracerLayer;
import io.github.vanillaideas.client.EndersentEyeClient;
import io.github.vanillaideas.client.EndersentViewingLayer;
import io.github.vanillaideas.client.QuiverLayer;
import io.github.vanillaideas.client.ToolBeltLayer;
import io.github.vanillaideas.client.WornBannerLayer;
import io.github.vanillaideas.gauntlet.Gauntlets;
import io.github.vanillaideas.quiver.Quivers;
import io.github.vanillaideas.raider.RaiderTrades;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SuppressWarnings("UnstableApiUsage")
@Mixin(AvatarRenderer.class)
abstract class AvatarBracerMixin {
    @Unique private static final AttachmentType<BracerLayer.ArmGuardBlends> vanillaIdeas$GUARD_BLENDS =
        AttachmentRegistry.create(VanillaIdeas.id("client_avatar_guard_blend"));

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL"))
    private void vanillaIdeas$extractBracerArms(Avatar avatar, AvatarRenderState state, float partialTicks,
                                               CallbackInfo callback) {
        boolean banner = RaiderTrades.isOminous(avatar.getItemBySlot(EquipmentSlot.HEAD));
        vanillaIdeas$setBool(state, WornBannerLayer.WORN, banner);
        if (banner) {
            state.headItem.clear();
        }
        ItemStack belt = ToolBelts.getEquippedBelt(avatar);
        ItemStack equippedQuiver = QuiverLayer.displayQuiver(avatar, belt);
        boolean quiverWorn = !equippedQuiver.isEmpty();
        vanillaIdeas$setBool(state, QuiverLayer.WORN, quiverWorn);
        vanillaIdeas$setInt(state, QuiverLayer.ARROW_COUNT, quiverWorn ? Quivers.totalArrows(equippedQuiver) : 0);
        vanillaIdeas$setBool(state, ToolBeltLayer.WORN, !belt.isEmpty());
        var mainStack = avatar.getMainHandItem();
        var offStack = avatar.getOffhandItem();
        boolean main = mainStack.is(Bracers.GOLDEN_BRACER);
        boolean off = offStack.is(Bracers.GOLDEN_BRACER);
        boolean rightMain = state.mainArm == HumanoidArm.RIGHT;
        int arms = ((rightMain ? main : off) ? BracerLayer.RIGHT : 0) | ((rightMain ? off : main) ? BracerLayer.LEFT : 0);
        vanillaIdeas$setInt(state, BracerLayer.BRACER_ARMS, arms);
        int foilArms = (main && mainStack.hasFoil() ? (rightMain ? BracerLayer.RIGHT : BracerLayer.LEFT) : 0)
            | (off && offStack.hasFoil() ? (rightMain ? BracerLayer.LEFT : BracerLayer.RIGHT) : 0);
        vanillaIdeas$setInt(state, BracerLayer.BRACER_FOIL_ARMS, foilArms);

        boolean mainGauntlet = mainStack.is(Gauntlets.NETHERITE_GAUNTLET);
        boolean offGauntlet = offStack.is(Gauntlets.NETHERITE_GAUNTLET);
        int gauntletArms = ((rightMain ? mainGauntlet : offGauntlet) ? BracerLayer.RIGHT : 0)
            | ((rightMain ? offGauntlet : mainGauntlet) ? BracerLayer.LEFT : 0);
        vanillaIdeas$setInt(state, BracerLayer.GAUNTLET_ARMS, gauntletArms);

        boolean mainBlocking = main && avatar.isUsingItem() && avatar.getUsedItemHand() == InteractionHand.MAIN_HAND;
        boolean offBlocking = off && avatar.isUsingItem() && avatar.getUsedItemHand() == InteractionHand.OFF_HAND;
        boolean rightBlocking = rightMain ? mainBlocking : offBlocking;
        boolean leftBlocking = rightMain ? offBlocking : mainBlocking;

        float age = avatar.tickCount + partialTicks;
        BracerLayer.ArmGuardBlends blends = avatar.getAttached(vanillaIdeas$GUARD_BLENDS);
        if (blends == null && (leftBlocking || rightBlocking)) {
            blends = new BracerLayer.ArmGuardBlends(age);
            avatar.setAttached(vanillaIdeas$GUARD_BLENDS, blends);
        }
        float leftProgress = 0.0F;
        float rightProgress = 0.0F;
        if (blends != null) {
            leftProgress = blends.left.advance(age, leftBlocking, 3.0F, 4.0F);
            rightProgress = blends.right.advance(age, rightBlocking, 3.0F, 4.0F);
            if (!leftBlocking && !rightBlocking && leftProgress == 0.0F && rightProgress == 0.0F) {
                avatar.removeAttached(vanillaIdeas$GUARD_BLENDS);
            }
        }
        vanillaIdeas$setFloat(state, BracerLayer.LEFT_GUARD, leftProgress);
        vanillaIdeas$setFloat(state, BracerLayer.RIGHT_GUARD, rightProgress);
        vanillaIdeas$setFloat(state, EndersentViewingLayer.VIEWING_INTENSITY, EndersentEyeClient.getViewerEffectIntensity(avatar.getId(), partialTicks));
    }

    @Unique
    private static void vanillaIdeas$setBool(AvatarRenderState state, RenderStateDataKey<Boolean> key, boolean value) {
        if (value) {
            state.setData(key, Boolean.TRUE);
        } else if (Boolean.TRUE.equals(state.getData(key))) {
            state.setData(key, Boolean.FALSE);
        }
    }

    @Unique
    private static void vanillaIdeas$setInt(AvatarRenderState state, RenderStateDataKey<Integer> key, int value) {
        if (value != 0) {
            state.setData(key, value);
        } else {
            Integer prev = state.getData(key);
            if (prev != null && prev != 0) {
                state.setData(key, 0);
            }
        }
    }

    @Unique
    private static void vanillaIdeas$setFloat(AvatarRenderState state, RenderStateDataKey<Float> key, float value) {
        if (value != 0.0F) {
            state.setData(key, value);
        } else {
            Float prev = state.getData(key);
            if (prev != null && prev != 0.0F) {
                state.setData(key, 0.0F);
            }
        }
    }
}
