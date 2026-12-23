package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.vanillaideas.moon.BloodMoonSpawns;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

// Modify the existing shore goal so it keeps vanilla navigation and target checks.
@Mixin(targets = "net.minecraft.world.entity.monster.zombie.Drowned$DrownedGoToBeachGoal")
abstract class BloodMoonDrownedBeachMixin extends MoveToBlockGoal {
    private BloodMoonDrownedBeachMixin(PathfinderMob mob, double speed, int range) {
        super(mob, speed, range);
    }

    @ModifyExpressionValue(method = "canUse", at = @At(value = "CONSTANT", args = "intValue=3"))
    private int vanillaIdeas$shoreDepth(int depth) {
        return vanillaIdeas$isBloodMoon() ? 6 : depth;
    }

    @Override
    protected int nextStartTick(PathfinderMob mob) {
        int delay = super.nextStartTick(mob);
        return mob.isInWater() && vanillaIdeas$isBloodMoon() ? delay / 2 : delay;
    }

    @Unique
    private boolean vanillaIdeas$isBloodMoon() {
        return mob.level() instanceof ServerLevel level && BloodMoonSpawns.isSpawning(level);
    }
}
