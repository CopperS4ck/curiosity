package io.github.vanillaideas.mixin;

import io.github.vanillaideas.block.LevethiteBlock;
import io.github.vanillaideas.endersent.EndersentEyeManager;
import io.github.vanillaideas.mining.Stickiness;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Consolidated base Entity hooks (Levethite contact, Stickiness drops, and Eye portal lock). */
@Mixin(Entity.class)
abstract class EntityMixin implements LevethiteBlock.Contact {
    @Unique private long vanillaIdeas$levethitePosition;
    @Unique private boolean vanillaIdeas$onLevethite;

    @Override
    public boolean vanillaIdeas$beginLevethiteContact(long position) {
        if (vanillaIdeas$onLevethite && vanillaIdeas$levethitePosition == position) return false;
        vanillaIdeas$onLevethite = true;
        vanillaIdeas$levethitePosition = position;
        return true;
    }

    @Inject(method = "applyEffectsFromBlocks(Ljava/util/List;Z)V", at = @At("HEAD"))
    private void vanillaIdeas$resetLevethiteContact(CallbackInfo callback) {
        if (!vanillaIdeas$onLevethite) return;
        Entity entity = (Entity) (Object) this;
        if (!entity.onGround() || entity.getOnPosLegacy().asLong() != vanillaIdeas$levethitePosition) {
            vanillaIdeas$onLevethite = false;
        }
    }

    @Inject(method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/entity/item/ItemEntity;",
        at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$collectLoot(ServerLevel level, ItemStack stack, Vec3 offset,
                                          CallbackInfoReturnable<ItemEntity> callback) {
        if (Stickiness.collectDeathDrop((Entity) (Object) this, level, stack)) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "canUsePortal", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$preventPortalWhileViewing(boolean allowPassengers, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer sp && EndersentEyeManager.isViewing(sp)) {
            cir.setReturnValue(false);
        }
    }
}
