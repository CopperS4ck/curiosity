package io.github.vanillaideas.mixin;

import com.google.common.collect.ImmutableList;
import io.github.vanillaideas.bracer.BruteParry;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.piglin.PiglinBruteAi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(PiglinBruteAi.class)
abstract class PiglinBruteAiMixin {
    @ModifyArg(method = "initFightActivity", index = 2, at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/ai/ActivityData;create(Lnet/minecraft/world/entity/schedule/Activity;ILcom/google/common/collect/ImmutableList;Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;)Lnet/minecraft/world/entity/ai/ActivityData;"))
    private static ImmutableList<? extends BehaviorControl<? super PiglinBrute>> vanillaIdeas$addDefense(
        ImmutableList<? extends BehaviorControl<? super PiglinBrute>> vanilla
    ) {
        // The guard claims the melee cooldown before the usual attack behavior can start.
        return ImmutableList.<BehaviorControl<? super PiglinBrute>>builder()
            .add(new BruteParry()).addAll(vanilla).build();
    }
}
