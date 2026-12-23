package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.VenomFang;
import io.github.vanillaideas.client.EndersentEyeClient;
import io.github.vanillaideas.client.SoulAmuletClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftAttackMixin {
    @Shadow @Final public Options options;

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$holdAmulet(boolean attackDown, CallbackInfo callback) {
        Minecraft client = (Minecraft) (Object) this;
        if (attackDown && (EndersentEyeClient.shouldInterceptAttack(client) || SoulAmuletClient.controlsAttack(client))) {
            callback.cancel();
        }
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$castFangs(CallbackInfoReturnable<Boolean> callback) {
        Minecraft client = (Minecraft) (Object) this;
        if (EndersentEyeClient.handleAttackPress(client) || SoulAmuletClient.start(client)) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$handleEndersentEyeUse(CallbackInfo callback) {
        if (EndersentEyeClient.handleUsePress((Minecraft) (Object) this)) {
            callback.cancel();
        }
    }

    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void vanillaIdeas$suppressViewingWorldKeys(CallbackInfo callback) {
        if (EndersentEyeClient.isViewing()) {
            while (this.options.keyDrop.consumeClick()) {}
            while (this.options.keySwapOffhand.consumeClick()) {}
            while (this.options.keyPickItem.consumeClick()) {}
        }
    }

    @Inject(method = "startAttack", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;attack(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)V"),
        cancellable = true)
    private void vanillaIdeas$swingOffhandFang(CallbackInfoReturnable<Boolean> callback) {
        Minecraft client = (Minecraft) (Object) this;
        if (VenomFang.prefersOffhand(client.player) && client.hitResult instanceof EntityHitResult hit) {
            // Keep the vanilla attack packet, but skip the separate main-hand punch packet.
            client.gameMode.attack(client.player, hit.getEntity());
            client.player.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, false);
            callback.setReturnValue(false);
        }
    }
}
