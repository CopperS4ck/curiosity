package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.bracer.Bracers;
import io.github.vanillaideas.bracer.BruteParry;
import io.github.vanillaideas.endersent.EndersentEntity;
import io.github.vanillaideas.mining.Stickiness;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import io.github.vanillaideas.raider.RaiderContent;
import io.github.vanillaideas.raider.RaiderEnchantments;
import io.github.vanillaideas.raider.RaiderSummons;
import io.github.vanillaideas.raider.RaiderTrades;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BiConsumer;

/** Consolidated combat, equipment, shield/bracer, and combat-loot hooks on LivingEntity. */
@Mixin(LivingEntity.class)
abstract class LivingEntityCombatMixin {
    @Shadow public float yya;
    @Unique private boolean vanillaIdeas$wisdomKill;

    @ModifyReturnValue(method = "getMaxHealth", at = @At("RETURN"))
    private float vanillaIdeas$scaleEndersentHealth(float health) {
        return (Object) this instanceof EndersentEntity boss ? boss.scaleEncounterHealth(health) : health;
    }

    @Inject(method = "getEquipmentSlotForItem", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$bannerSlot(ItemStack stack, CallbackInfoReturnable<EquipmentSlot> callback) {
        if ((Object) this instanceof Player player && player.canUseSlot(EquipmentSlot.HEAD) && RaiderTrades.isOminous(stack)) {
            callback.setReturnValue(EquipmentSlot.HEAD);
        }
    }

    @Inject(method = "isEquippableInSlot", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$bannerFits(ItemStack stack, EquipmentSlot slot, CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof Player player && RaiderTrades.isOminous(stack)) {
            if (slot == EquipmentSlot.HEAD) {
                callback.setReturnValue(player.canUseSlot(slot));
            } else if (slot == EquipmentSlot.CHEST) {
                callback.setReturnValue(false);
            }
        }
    }

    @ModifyArg(method = "dropExperience", index = 1, at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/ExperienceOrb;award(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)V"))
    private Vec3 vanillaIdeas$attractDeathXp(Vec3 position) {
        return Stickiness.deathExperience((LivingEntity) (Object) this, position);
    }

    @WrapOperation(method = "die", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/LivingEntity;dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)V"))
    private void vanillaIdeas$collectMobDrops(LivingEntity victim, ServerLevel level, DamageSource source,
                                             Operation<Void> original) {
        Stickiness.deathLoot(victim, level, source, original);
    }

    @ModifyArg(method = "dropFromShearingLootTable", index = 3, at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/LivingEntity;dropFromLootTable(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/resources/ResourceKey;Ljava/util/function/Function;Ljava/util/function/BiConsumer;)Z"))
    private BiConsumer<ServerLevel, ItemStack> vanillaIdeas$collectShearedDrops(BiConsumer<ServerLevel, ItemStack> consumer) {
        return Stickiness.shearDrops((LivingEntity) (Object) this, consumer);
    }

    @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
    private float vanillaIdeas$lastStand(float damage, ServerLevel level, DamageSource source, float originalDamage) {
        float adjusted = RaiderEnchantments.meleeDamage(source, damage);
        LivingEntity self = (LivingEntity) (Object) this;
        if (IdeasConfig.enabled(Feature.TURTLE_HELMET_FALLING_BLOCKS)
            && source.is(DamageTypeTags.DAMAGES_HELMET)
            && self.getItemBySlot(EquipmentSlot.HEAD).is(Items.TURTLE_HELMET)) {
            adjusted *= 0.5F;
        }
        return self.hasEffect(RaiderContent.RAGE_EFFECT) ? adjusted * 1.30F : adjusted;
    }

    @Inject(method = "dropAllDeathLoot", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$noSummonLoot(ServerLevel level, DamageSource source, CallbackInfo callback) {
        if (RaiderSummons.isSummon((LivingEntity) (Object) this)) {
            callback.cancel();
        }
    }

    @WrapOperation(method = "dropAllDeathLoot", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/LivingEntity;dropExperience(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)V"))
    private void vanillaIdeas$rememberKillingWeapon(LivingEntity entity, ServerLevel level, Entity killer,
                                                   Operation<Void> original, ServerLevel deathLevel, DamageSource source) {
        vanillaIdeas$wisdomKill = RaiderEnchantments.hasWisdom(source);
        try {
            original.call(entity, level, killer);
        } finally {
            vanillaIdeas$wisdomKill = false;
        }
    }

    @ModifyArg(method = "dropExperience", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/ExperienceOrb;award(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)V"), index = 2)
    private int vanillaIdeas$wisdomExperience(int amount) {
        if (!vanillaIdeas$wisdomKill || amount <= 0) {
            return amount;
        }
        long numerator = amount * 135L;
        int experience = (int) Math.min(Integer.MAX_VALUE, numerator / 100);
        return experience < Integer.MAX_VALUE
            && ((LivingEntity) (Object) this).getRandom().nextInt(100) < numerator % 100 ? experience + 1 : experience;
    }

    @Inject(method = "startUsingItem", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/LivingEntity;updatePlayersWithNewEquipment(Lnet/minecraft/server/level/ServerLevel;Ljava/util/List;)V"))
    private void vanillaIdeas$openParryWindow(InteractionHand hand, CallbackInfo callback) {
        Bracers.startUse((LivingEntity) (Object) this);
    }

    @Inject(method = "getItemBlockingWith", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$parryGuard(CallbackInfoReturnable<ItemStack> callback) {
        var defender = (LivingEntity) (Object) this;
        if (Bracers.isStunned(defender)) {
            callback.setReturnValue(null);
        } else if (defender instanceof PiglinBrute brute && BruteParry.isBlocking(brute)) {
            callback.setReturnValue(BruteParry.blockingItem());
        } else if (defender.getUseItem().is(Bracers.GOLDEN_BRACER) && Bracers.canParry(defender)) {
            callback.setReturnValue(defender.getUseItem());
        }
    }

    @ModifyExpressionValue(method = "hurtServer", at = @At(value = "INVOKE", ordinal = 0, target =
        "Lnet/minecraft/world/entity/LivingEntity;getUseItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack vanillaIdeas$recognizeBruteBlockForEffects(ItemStack itemInUse) {
        // The brute has no equipped shield. Use its natural guard for vanilla hurt feedback.
        if ((Object) this instanceof PiglinBrute brute && BruteParry.isBlocking(brute)) {
            return BruteParry.blockingItem();
        }
        return itemInUse;
    }

    @WrapWithCondition(method = "applyItemBlocking", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/item/component/BlocksAttacks;hurtBlockingItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;F)V"))
    private boolean vanillaIdeas$preserveDurabilityOnParry(BlocksAttacks blocksAttacks, Level level, ItemStack item,
                                                           LivingEntity user, InteractionHand hand, float damageBlocked) {
        return !(item.is(Bracers.GOLDEN_BRACER) && Bracers.canParry(user));
    }

    @WrapOperation(method = "hurtServer", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/LivingEntity;applyItemBlocking(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Ljava/util/Optional;"))
    private java.util.Optional<Float> vanillaIdeas$parrySuccessfulBlock(LivingEntity defender, ServerLevel level,
                                                                        DamageSource source, float damage,
                                                                        Operation<java.util.Optional<Float>> original) {
        // Take the snapshot before vanilla can break the bracer or disable it with an axe.
        boolean bruteGuard = defender instanceof PiglinBrute brute && BruteParry.isBlocking(brute);
        boolean withBracer = bruteGuard || defender.getUseItem().is(Bracers.GOLDEN_BRACER);
        boolean parrying = withBracer && Bracers.canParry(defender);
        boolean counterattack = parrying && RaiderEnchantments.has(
            defender.getUseItem(), RaiderEnchantments.COUNTERATTACK);
        ItemStack shield = defender.getUseItem();
        java.util.Optional<Float> result = original.call(defender, level, source, damage);
        float blocked = result.orElse(0.0F);
        if (blocked > 0 && shield.is(Items.SHIELD) && shield == defender.getUseItem()
            && source.getDirectEntity() instanceof EndersentEntity boss && boss.isContactStrike()) {
            BlocksAttacks guard = shield.get(DataComponents.BLOCKS_ATTACKS);
            if (guard != null) {
                guard.disable(level, defender, 5.0F, shield);
            }
        }
        if (withBracer && blocked > 0) {
            Bracers.playGuardSound(level, defender, parrying);
            if (parrying) {
                Bracers.parry(level, defender, source, counterattack);
            }
            if (bruteGuard && !source.is(DamageTypeTags.IS_PROJECTILE)
                && source.getDirectEntity() instanceof LivingEntity attacker && attacker.getSecondsToDisableBlocking() > 0) {
                BruteParry.stopGuarding((PiglinBrute) defender);
            }
        }
        return result;
    }

    @WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;isImmobile()Z"))
    private boolean vanillaIdeas$pauseVoluntaryMovement(LivingEntity entity, Operation<Boolean> original) {
        if (Bracers.isStunned(entity)) {
            yya = 0.0F;
            return true;
        }
        return original.call(entity);
    }

    @Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$preventStunnedJump(CallbackInfo callback) {
        if (Bracers.isStunned((LivingEntity) (Object) this)) {
            callback.cancel();
        }
    }

    @Inject(method = "stabAttack", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$preventStunnedStab(EquipmentSlot slot, Entity target, float damage, boolean hurt,
                                                 boolean knockback, boolean dismount, CallbackInfoReturnable<Boolean> callback) {
        if (Bracers.isStunned((LivingEntity) (Object) this)) {
            callback.setReturnValue(false);
        }
    }
}
