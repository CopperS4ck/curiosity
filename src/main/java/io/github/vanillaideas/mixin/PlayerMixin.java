package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.VenomFang;
import io.github.vanillaideas.belt.ToolBelts;
import io.github.vanillaideas.bracer.Bracers;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import io.github.vanillaideas.endersent.EndersentEyeManager;
import io.github.vanillaideas.mining.Stickiness;
import io.github.vanillaideas.quiver.Quivers;
import io.github.vanillaideas.raider.RaiderEnchantments;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

/** Consolidated Player combat, quiver ammo lookup, and Tool Belt death drop hooks. */
@Mixin(Player.class)
abstract class PlayerMixin {
    @ModifyExpressionValue(method = "stabAttack", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/player/Player;createAttackSource(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/damagesource/DamageSource;"))
    private DamageSource vanillaIdeas$useStabbingWeapon(DamageSource source, @Local(argsOnly = true) EquipmentSlot slot) {
        return Stickiness.withWeapon(source, ((Player) (Object) this).getItemBySlot(slot));
    }

    @WrapOperation(method = "interactOn", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/Entity;interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult vanillaIdeas$collectShearing(Entity entity, Player player, InteractionHand hand,
                                                           Vec3 location, Operation<InteractionResult> original) {
        if (entity instanceof Shearable && player instanceof ServerPlayer server
            && Stickiness.enchanted(player.getItemInHand(hand)) && Stickiness.active(server, server.level())) {
            return Stickiness.withShearer(entity, server, () -> original.call(entity, player, hand, location));
        }
        return original.call(entity, player, hand, location);
    }

    // Apply after the vanilla critical and enchantment calculations, before the target processes damage.
    @ModifyArg(method = "attack", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"), index = 1)
    private float vanillaIdeas$lastStandAttack(float damage) {
        Player player = (Player) (Object) this;
        return RaiderEnchantments.lastStand(player, player.getWeaponItem(), damage);
    }

    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean vanillaIdeas$counterattack(Entity target, DamageSource source, float damage, Operation<Boolean> original) {
        if ((Object) this instanceof ServerPlayer player && target instanceof LivingEntity) {
            boolean hit = original.call(target, source, Bracers.counterattackDamage(player, damage));
            if (hit && damage > 0) {
                Bracers.consumeCounterattack(player);
            }
            return hit;
        }
        return original.call(target, source, damage);
    }

    @ModifyArg(method = "doSweepAttack", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/LivingEntity;hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z"), index = 2)
    private float vanillaIdeas$lastStandSweep(float damage) {
        return vanillaIdeas$lastStandAttack(damage);
    }

    @Inject(method = "stabAttack", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$preventStunnedPlayerStab(EquipmentSlot slot, Entity target, float damage, boolean hurt,
                                                       boolean knockback, boolean dismount, CallbackInfoReturnable<Boolean> callback) {
        Player player = (Player) (Object) this;
        if (Bracers.isStunned(player) || (player instanceof ServerPlayer sp && EndersentEyeManager.isViewing(sp))) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$attackWithFang(Entity target, CallbackInfo callback) {
        Player player = (Player) (Object) this;
        if (Bracers.isStunned(player) || (player instanceof ServerPlayer sp && EndersentEyeManager.isViewing(sp))) {
            callback.cancel();
            return;
        }
        if (VenomFang.prefersOffhand(player)) {
            if (player instanceof ServerPlayer serverPlayer
                && VenomFang.strike(serverPlayer, target, InteractionHand.OFF_HAND)) {
                serverPlayer.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, false);
            }
            callback.cancel();
            return;
        }
        if (IdeasConfig.forPlayer(player, Feature.VENOM_FANG) && player.getMainHandItem().is(VanillaIdeas.VENOM_FANG)) {
            if (player instanceof ServerPlayer serverPlayer) {
                VenomFang.strike(serverPlayer, target, InteractionHand.MAIN_HAND);
            }
            callback.cancel();
        }
    }

    @Inject(method = "getProjectile", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$useEquippedQuiverAmmo(ItemStack weapon, CallbackInfoReturnable<ItemStack> cir) {
        if (!(weapon.getItem() instanceof ProjectileWeaponItem weaponItem)) {
            return;
        }
        Player player = (Player) (Object) this;
        ItemStack quiver = Quivers.findEquippedQuiver(player);
        if (quiver.isEmpty() || !Quivers.hasItems(quiver)) {
            return;
        }
        // Keep vanilla priority for arrows held directly in hand/offhand.
        Predicate<ItemStack> heldPred = weaponItem.getSupportedHeldProjectiles();
        if (!ProjectileWeaponItem.getHeldProjectile(player, heldPred).isEmpty()) {
            return;
        }
        ItemStack quiverArrow = Quivers.findMatchingArrow(quiver, weaponItem.getAllSupportedProjectiles());
        if (!quiverArrow.isEmpty()) {
            cir.setReturnValue(quiverArrow);
        }
    }

    @Inject(method = "getProjectile", at = @At("TAIL"), cancellable = true)
    private void vanillaIdeas$infinityWithoutArrow(ItemStack weapon, CallbackInfoReturnable<ItemStack> cir) {
        Player player = (Player) (Object) this;
        if (!IdeasConfig.forPlayer(player, Feature.INFINITY_NO_ARROW)
            || !(weapon.getItem() instanceof BowItem)
            || !cir.getReturnValue().isEmpty()) {
            return;
        }
        ItemStack arrow = Items.ARROW.getDefaultInstance();
        if (player.level() instanceof ServerLevel server) {
            if (EnchantmentHelper.processAmmoUse(server, weapon, arrow, 1) == 0) {
                cir.setReturnValue(arrow);
            }
        } else {
            var holder = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.INFINITY);
            if (EnchantmentHelper.getItemEnchantmentLevel(holder, weapon) > 0) {
                cir.setReturnValue(arrow);
            }
        }
    }

    @Inject(method = "dropEquipment", at = @At("TAIL"))
    private void vanillaIdeas$dropToolBeltOnDeath(ServerLevel level, CallbackInfo ci) {
        if (!level.getGameRules().get(GameRules.KEEP_INVENTORY)) {
            Player player = (Player) (Object) this;
            ItemStack belt = ToolBelts.getEquippedBelt(player);
            if (!belt.isEmpty()) {
                ToolBelts.setEquippedBelt(player, ItemStack.EMPTY);
                ItemEntity drop = player.createItemStackToDrop(belt, true, false);
                if (drop != null) {
                    level.addFreshEntity(drop);
                }
            }
        }
    }
}
