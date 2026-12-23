package io.github.vanillaideas.mixin;

import io.github.vanillaideas.moon.AzureMoon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PhantomSpawner.class)
abstract class AzurePhantomSpawnerMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$preventPhantoms(ServerLevel level, boolean spawnEnemies, CallbackInfo callback) {
        if (AzureMoon.active(level)) {
            callback.cancel();
        }
    }
}
