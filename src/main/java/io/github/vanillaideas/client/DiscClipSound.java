package io.github.vanillaideas.client;

import io.github.vanillaideas.disc.DiscClip;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.sound.sampled.AudioFormat;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

public final class DiscClipSound extends AbstractSoundInstance {
    private static final float DURATION = 0.58F;
    private static final int SEARCH_SECONDS = 6;
    private static final int SILENCE_THRESHOLD = 320;

    private DiscClipSound(DiscClip clip) {
        super(clip.sound(), SoundSource.RECORDS, RandomSource.create());
        x = clip.position().x;
        y = clip.position().y;
        z = clip.position().z;
        volume = 0.72F;
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(DiscClip.TYPE, (clip, context) ->
            context.client().getSoundManager().play(new DiscClipSound(clip)));
    }

    @Override
    public boolean resolveAndSelectSound(SoundManager manager) {
        if (!super.resolveAndSelectSound(manager)) {
            return false;
        }
        if (sound != null) {
            sound = new Sound(sound.getLocation(), sound.getVolume(), sound.getPitch(), sound.getWeight(),
                sound.getType(), true, false, 24);
        }
        return true;
    }

    public static AudioStream trim(AudioStream input) throws IOException {
        AudioFormat format = input.getFormat();
        int sampleRate = (int) format.getSampleRate();
        int channels = format.getChannels();
        if (format.getSampleSizeInBits() != 16 || channels < 1 || channels > 2
            || sampleRate < 8000 || sampleRate > 192000) throw new IOException("Unsupported disc audio format");

        ByteBuffer clip = ByteBuffer.allocateDirect((int) (sampleRate * DURATION) * 2).order(ByteOrder.nativeOrder());
        int skipped = 0;
        int skipLimit = sampleRate * SEARCH_SECONDS;
        boolean started = false;
        while (clip.hasRemaining()) {
            var audio = input.read(4096);
            if (audio == null || audio.remaining() < channels * 2) break;
            audio.order(format.isBigEndian() ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
            while (audio.remaining() >= channels * 2 && clip.hasRemaining()) {
                int sample = audio.getShort();
                if (channels == 2) sample = (sample + audio.getShort()) / 2;
                if (!started && skipped < skipLimit && Math.abs(sample) < SILENCE_THRESHOLD) {
                    skipped++;
                    continue;
                }
                started = true;
                clip.putShort((short) sample);
            }
        }

        int samples = clip.position() / 2;
        int attack = Math.max(1, sampleRate / 70);
        int release = Math.max(1, sampleRate / 8);
        for (int i = 0; i < samples; i++) {
            float gain = Math.min(1F, Math.min(i / (float) attack, (samples - 1 - i) / (float) release));
            int offset = i * 2;
            clip.putShort(offset, (short) (clip.getShort(offset) * gain));
        }
        clip.flip();
        return new ClipStream(clip, new AudioFormat(sampleRate, 16, 1, true,
            ByteOrder.nativeOrder() == ByteOrder.BIG_ENDIAN));
    }

    private static final class ClipStream implements AudioStream {
        private ByteBuffer samples;
        private final AudioFormat format;

        private ClipStream(ByteBuffer samples, AudioFormat format) {
            this.samples = samples;
            this.format = format;
        }

        @Override public AudioFormat getFormat() { return format; }

        @Override
        public ByteBuffer read(int expectedSize) {
            if (samples == null || !samples.hasRemaining()) return null;
            ByteBuffer remaining = samples.slice(0, Math.min(samples.remaining(), expectedSize));
            samples.position(samples.position() + remaining.limit());
            return remaining;
        }

        @Override public void close() { samples = null; }
    }
}
