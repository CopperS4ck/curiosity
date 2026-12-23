package io.github.vanillaideas.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

final class FogMusic extends AbstractTickableSoundInstance {
    private static final int FADE_TICKS = 60;
    private final float baseVolume;
    private final float basePitch;
    private final int duration;
    private int elapsed;

    FogMusic(SoundEvent event, RandomSource random, float volume, int duration) {
        super(event, SoundSource.MUSIC, random);
        this.baseVolume = volume;
        this.basePitch = 0.59F + random.nextFloat() * 0.09F;
        this.duration = duration;
        this.pitch = basePitch;
        this.volume = 0F;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
    }

    @Override
    public void tick() {
        if (++elapsed >= duration) {
            stop();
            return;
        }
        float fade = Math.min(1F, Math.min(elapsed, duration - elapsed) / (float) FADE_TICKS);
        volume = baseVolume * fade * fade * (3F - 2F * fade);
        pitch = basePitch + 0.012F * Mth.sin(elapsed * 0.045F) + 0.006F * Mth.sin(elapsed * 0.119F);
    }
}
