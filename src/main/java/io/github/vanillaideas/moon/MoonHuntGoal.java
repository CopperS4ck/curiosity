package io.github.vanillaideas.moon;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.wolf.Wolf;

public final class MoonHuntGoal extends NearestAttackableTargetGoal<LivingEntity> {
    public MoonHuntGoal(Mob mob) {
        super(mob, LivingEntity.class, 24, true, false, (target, level) -> {
            var category = target.getType().getCategory();
            return target instanceof Mob && !(target instanceof io.github.vanillaideas.fish.Crimsonfish) && category != MobCategory.MONSTER && category != MobCategory.MISC
                && !(target instanceof TamableAnimal animal && animal.isTame())
                && !(target instanceof Wolf wolf && BloodMoonSpawns.isHostile(wolf, level));
        });
    }

    private boolean active() {
        return io.github.vanillaideas.config.IdeasConfig.server().passiveAggression
            && mob.level() instanceof ServerLevel level && (mob instanceof Wolf wolf
            ? BloodMoonSpawns.isHostile(wolf, level) : BloodMoonSpawns.isSpawning(level));
    }

    @Override
    public boolean canUse() {
        return active() && super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        return active() && super.canContinueToUse();
    }

    @Override
    protected double getFollowDistance() {
        return Math.min(16, super.getFollowDistance());
    }
}

