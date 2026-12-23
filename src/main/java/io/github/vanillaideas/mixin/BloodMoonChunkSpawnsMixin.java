package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.vanillaideas.moon.BloodMoonSpawns;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ServerChunkCache.class)
abstract class BloodMoonChunkSpawnsMixin {
    @Shadow @Final private ServerLevel level;

    @WrapMethod(method = "tickChunks(Lnet/minecraft/util/profiling/ProfilerFiller;)V")
    private void vanillaIdeas$spawnWithinLevel(ProfilerFiller profiler, Operation<Void> original) {
        if (BloodMoonSpawns.isSpawning(level)) {
            BloodMoonSpawns.spawnWithin(level, () -> original.call(profiler));
        } else {
            original.call(profiler);
        }
    }
}
