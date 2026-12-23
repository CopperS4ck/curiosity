package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.EndersentMusicController;
import io.github.vanillaideas.client.FogClient;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Keep vanilla's song delay and playlist while pausing its scheduler during fog or Endersent combat.
@Mixin(MusicManager.class)
abstract class FogMusicMixin {
    @Shadow public abstract void stopPlaying();
    @Unique private boolean vanillaIdeas$stoppedForFog;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$pauseMusic(CallbackInfo callback) {
        boolean blocked = FogClient.blocksMusic() || EndersentMusicController.blocksVanillaMusic();
        if (!blocked) {
            vanillaIdeas$stoppedForFog = false;
            return;
        }
        if (!vanillaIdeas$stoppedForFog && (FogClient.musicSilent() || EndersentMusicController.blocksVanillaMusic())) {
            stopPlaying();
            vanillaIdeas$stoppedForFog = true;
        }
        callback.cancel();
    }

    @Inject(method = "startPlaying", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$preventNewMusic(CallbackInfo callback) {
        if (FogClient.blocksMusic() || EndersentMusicController.blocksVanillaMusic()) {
            callback.cancel();
        }
    }
}
