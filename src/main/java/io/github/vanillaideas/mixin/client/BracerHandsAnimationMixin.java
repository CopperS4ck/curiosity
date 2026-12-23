package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.bracer.Bracers;
import io.github.vanillaideas.client.BracerLayer;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItems.class)
abstract class BracerHandsAnimationMixin {
    @Unique private float vanillaIdeas$mainGuard;
    @Unique private float vanillaIdeas$offGuard;
    @Unique private float vanillaIdeas$previousMainGuard;
    @Unique private float vanillaIdeas$previousOffGuard;

    @Inject(method = "tick", at = @At("TAIL"))
    private void vanillaIdeas$animateGuard(LocalPlayer player, CallbackInfo callback) {
        vanillaIdeas$previousMainGuard = vanillaIdeas$mainGuard;
        vanillaIdeas$previousOffGuard = vanillaIdeas$offGuard;
        vanillaIdeas$mainGuard = vanillaIdeas$animateHand(player, InteractionHand.MAIN_HAND, vanillaIdeas$mainGuard);
        vanillaIdeas$offGuard = vanillaIdeas$animateHand(player, InteractionHand.OFF_HAND, vanillaIdeas$offGuard);
        BracerLayer.firstPersonMainGuard = vanillaIdeas$mainGuard;
        BracerLayer.firstPersonOffGuard = vanillaIdeas$offGuard;
    }

    @Unique
    private static float vanillaIdeas$animateHand(LocalPlayer player, InteractionHand hand, float progress) {
        if (!player.getItemInHand(hand).is(Bracers.GOLDEN_BRACER)) {
            return 0.0F;
        }
        return player.isUsingItem() && player.getUsedItemHand() == hand
            ? Math.min(1.0F, progress + 1.0F / 3.0F) : Math.max(0.0F, progress - 1.0F / 4.0F);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void vanillaIdeas$extractGuard(LocalPlayer player, float partialTicks, FirstPersonHandsAndItemsRenderState state,
                                           CallbackInfo callback) {
        vanillaIdeas$setFloat(state, BracerLayer.MAIN_GUARD, Mth.lerp(partialTicks, vanillaIdeas$previousMainGuard, vanillaIdeas$mainGuard));
        vanillaIdeas$setFloat(state, BracerLayer.OFF_GUARD, Mth.lerp(partialTicks, vanillaIdeas$previousOffGuard, vanillaIdeas$offGuard));
    }

    @Unique
    private static void vanillaIdeas$setFloat(FirstPersonHandsAndItemsRenderState state, RenderStateDataKey<Float> key, float value) {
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
