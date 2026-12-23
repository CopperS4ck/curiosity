package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.client.DiscClipSound;
import io.github.vanillaideas.client.FogClient;
import io.github.vanillaideas.client.StoneMimicAudio;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Unified SoundEngine attenuation, volume adjustment (Fog & Stone Mimic), and custom disc audio trimming.
 */
@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    @Shadow private float calculateVolume(SoundInstance instance) { throw new AssertionError(); }
    @Unique private float vanillaIdeas$lastMimicGain = 1F;
    @Unique private int vanillaIdeas$mimicSoundTicks;

    @ModifyExpressionValue(method = "play", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F"))
    private float vanillaIdeas$initialSoundVolume(float gain, SoundInstance sound) {
        return FogClient.adjustVolume(gain, sound) * StoneMimicAudio.forSound(sound);
    }

    @ModifyExpressionValue(method = "play", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/resources/sounds/Sound;getAttenuationDistance(F)F"))
    private float vanillaIdeas$fogSoundRange(float distance, SoundInstance sound) {
        return FogClient.adjustRange(distance, sound);
    }

    @WrapOperation(method = "play", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/sounds/SoundBufferLibrary;getStream(Lnet/minecraft/resources/Identifier;Z)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<AudioStream> vanillaIdeas$trimDiscClip(SoundBufferLibrary library, Identifier path,
                                                                   boolean loop, Operation<CompletableFuture<AudioStream>> original,
                                                                   @Local(argsOnly = true) SoundInstance instance) {
        var stream = original.call(library, path, loop);
        if (!(instance instanceof DiscClipSound)) return stream;
        return stream.thenApplyAsync(input -> {
            try (input) {
                return DiscClipSound.trim(input);
            } catch (IOException error) {
                throw new CompletionException(error);
            }
        }, Util.nonCriticalIoPool());
    }

    @ModifyReturnValue(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"))
    private float vanillaIdeas$activeSoundVolume(float gain, SoundInstance sound) {
        return FogClient.adjustVolume(gain, sound) * StoneMimicAudio.forSound(sound);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void vanillaIdeas$updatePlayingSounds(boolean paused, CallbackInfo callback) {
        float gain = StoneMimicAudio.gain();
        if (gain == vanillaIdeas$lastMimicGain) {
            return;
        }
        if (gain != 1F) {
            if (++vanillaIdeas$mimicSoundTicks < 4) {
                return;
            }
            vanillaIdeas$mimicSoundTicks = 0;
            if (Math.abs(gain - vanillaIdeas$lastMimicGain) < 0.02F) {
                return;
            }
        } else {
            vanillaIdeas$mimicSoundTicks = 0;
        }
        vanillaIdeas$lastMimicGain = gain;
        for (var entry : instanceToChannel.entrySet()) {
            if (entry.getKey() instanceof TickableSoundInstance) continue;
            float volume = calculateVolume(entry.getKey());
            entry.getValue().execute(channel -> channel.setVolume(volume));
        }
    }
}
