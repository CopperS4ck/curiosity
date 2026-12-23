package io.github.vanillaideas.mixin;

import io.github.vanillaideas.fish.Crimsonfish;
import io.github.vanillaideas.lead.ScarletLeads;
import io.github.vanillaideas.moon.AzureMoon;
import io.github.vanillaideas.moon.BloodMoon;
import io.github.vanillaideas.moon.MoonHuntGoal;
import io.github.vanillaideas.raider.RaiderSummons;
import io.github.vanillaideas.raider.RaiderTrades;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Consolidated Mob goals, summon bridge, and lunar/raider targeting rules. */
@Mixin(Mob.class)
abstract class MobMixin implements RaiderSummons.SummonGoals {
    @Shadow @Final protected GoalSelector goalSelector;
    @Shadow @Final protected GoalSelector targetSelector;
    @Unique private RaiderSummons.FollowOwner vanillaIdeas$followOwner;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void vanillaIdeas$addTradeGoal(CallbackInfo callback) {
        if ((Object) this instanceof Raider raider) {
            RaiderTrades.registerTradeGoal(raider);
        }
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vanillaIdeas$registerHunting(EntityType<?> type, Level level, CallbackInfo callback) {
        Mob mob = (Mob) (Object) this;
        if (level instanceof ServerLevel && io.github.vanillaideas.config.IdeasConfig.server().passiveAggression
            && (mob instanceof Enemy || mob instanceof Wolf)
            && !goalSelector.getAvailableGoals().isEmpty()) {
            targetSelector.addGoal(9, new MoonHuntGoal(mob));
        }
    }

    @Override
    public void vanillaIdeas$installSummonGoals() {
        if (vanillaIdeas$followOwner != null) {
            return;
        }
        targetSelector.removeAllGoals(goal -> true);
        vanillaIdeas$followOwner = new RaiderSummons.FollowOwner((Mob) (Object) this);
        goalSelector.addGoal(3, vanillaIdeas$followOwner);
    }

    @Override
    public RaiderSummons.FollowOwner vanillaIdeas$getFollowOwner() {
        return vanillaIdeas$followOwner;
    }

    @Inject(method = "canAttack(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$neutralTarget(LivingEntity target, CallbackInfoReturnable<Boolean> callback) {
        if (vanillaIdeas$protectedFish(target)) {
            callback.setReturnValue(false);
            return;
        }
        Mob mob = (Mob) (Object) this;
        if (RaiderSummons.isSummon(mob)) {
            if (!RaiderSummons.mayTarget(mob, target)) {
                callback.setReturnValue(false);
            }
            return;
        }
        if (mob instanceof Raider raider && target instanceof Player player) {
            if (RaiderTrades.respectsDisguise(raider, player)) {
                callback.setReturnValue(false);
                return;
            }
            if (RaiderTrades.isAngry(raider, player)) {
                return;
            }
        }
        if (mob instanceof Wolf wolf && ScarletLeads.isScarlet(wolf) && target == wolf.getLeashHolder()) {
            callback.setReturnValue(false);
            return;
        }
        if (target != null && AzureMoon.active(mob.level()) && AzureMoon.ordinaryEnemy(mob)
            && target != mob.getLastHurtByMob()) {
            callback.setReturnValue(false);
        }
    }

    @ModifyVariable(method = "setTarget", at = @At("HEAD"), argsOnly = true)
    private LivingEntity vanillaIdeas$guardDirectTargetChange(LivingEntity target) {
        return vanillaIdeas$protectedFish(target) ? null : target;
    }

    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$forgetTargets(CallbackInfo callback) {
        Mob mob = (Mob) (Object) this;
        if (RaiderSummons.isSummon(mob)) {
            RaiderSummons.tick(mob);
            if (mob.isRemoved()) {
                callback.cancel();
            }
            return;
        }
        if (mob instanceof Raider raider && mob.getTargetUnchecked() instanceof Player player) {
            if (RaiderTrades.respectsDisguise(raider, player)) {
                mob.setTarget(null);
                mob.getNavigation().stop();
            } else if (RaiderTrades.isAngry(raider, player)) {
                return;
            }
        }
        if (!AzureMoon.active(mob.level()) || !AzureMoon.ordinaryEnemy(mob)) {
            return;
        }
        var target = mob.getTargetUnchecked();
        var brain = mob.getBrain();
        var attackMemory = brain.getMemoryInternal(MemoryModuleType.ATTACK_TARGET);
        var remembered = attackMemory == null ? null : attackMemory.orElse(null);
        if (target == null && remembered == null) {
            return;
        }
        var attacker = mob.getLastHurtByMob();
        if (target != null && target != attacker) {
            mob.setTarget(null);
            mob.getNavigation().stop();
        }
        if (remembered != null && remembered != attacker) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        }
    }

    @Unique
    private static boolean vanillaIdeas$protectedFish(LivingEntity target) {
        return target instanceof Crimsonfish fish && fish.level() instanceof ServerLevel level && BloodMoon.isActive(level);
    }
}
