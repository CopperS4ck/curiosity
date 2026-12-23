package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import io.github.vanillaideas.mining.Stickiness;
import io.github.vanillaideas.moon.AzureMoon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Consolidated FishingHook bite-speed, Stickiness catch collection, and Azure Moon luck hooks. */
@Mixin(FishingHook.class)
abstract class FishingHookMixin {
    @ModifyVariable(method = "catchingFish", at = @At("LOAD"), ordinal = 0)
    private int vanillaIdeas$fasterBites(int fishingSpeed) {
        return AzureMoon.active(((FishingHook) (Object) this).level()) ? fishingSpeed * 2 : fishingSpeed;
    }

    @WrapOperation(method = "retrieve", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/player/Player;getLuck()F"))
    private float vanillaIdeas$avoidStackingEventLuck(Player player, Operation<Float> original) {
        float luck = original.call(player);
        return AzureMoon.active(player.level()) && AzureMoon.hasFishingLuck(player) ? luck - 1F : luck;
    }

    @Inject(method = "retrieve", at = @At("HEAD"))
    private void vanillaIdeas$identifyRod(ItemStack rod, CallbackInfoReturnable<Integer> callback,
                                          @Share("stickyAngler") LocalRef<ServerPlayer> angler) {
        FishingHook hook = (FishingHook) (Object) this;
        if (Stickiness.enchanted(rod) && hook.getPlayerOwner() instanceof ServerPlayer player
            && hook.level() instanceof ServerLevel level && Stickiness.active(player, level)) {
            angler.set(player);
        }
    }

    @WrapOperation(method = "retrieve", at = @At(value = "NEW",
        target = "(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/entity/item/ItemEntity;"))
    private ItemEntity vanillaIdeas$collectCatch(Level level, double x, double y, double z, ItemStack stack,
                                                 Operation<ItemEntity> original, @Share("stickyAngler") LocalRef<ServerPlayer> angler,
                                                 @Share("caughtFish") LocalBooleanRef fish) {
        if (angler.get() != null) {
            fish.set(stack.is(ItemTags.FISHES));
            Stickiness.collect(angler.get(), stack);
            if (stack.isEmpty()) {
                return null;
            }
        }
        return original.call(level, x, y, z, stack);
    }

    @WrapWithCondition(method = "retrieve", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/item/ItemEntity;setDeltaMovement(DDD)V"))
    private boolean vanillaIdeas$launchRemainder(ItemEntity entity, double x, double y, double z) {
        return entity != null;
    }

    @WrapOperation(method = "retrieve", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean vanillaIdeas$spawnRemainder(Level level, Entity entity, Operation<Boolean> original) {
        return entity != null && original.call(level, entity);
    }

    @WrapOperation(method = "retrieve", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/item/ItemStack;is(Lnet/minecraft/tags/TagKey;)Z"))
    private boolean vanillaIdeas$keepCatchStat(ItemStack stack, TagKey<Item> tag, Operation<Boolean> original,
                                               @Share("stickyAngler") LocalRef<ServerPlayer> angler, @Share("caughtFish") LocalBooleanRef fish) {
        return angler.get() == null ? original.call(stack, tag) : fish.get();
    }
}
