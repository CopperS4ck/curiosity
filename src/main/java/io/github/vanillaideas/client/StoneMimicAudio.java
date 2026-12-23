package io.github.vanillaideas.client;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.mimic.StoneMimic;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

public final class StoneMimicAudio {
    private static ClientLevel level;
    private static int ticks;
    private static float target = 1F;
    private static float gain = 1F;
    private static final java.util.Set<StoneMimic> MIMICS = new java.util.HashSet<>();

    private StoneMimicAudio() {}

    static void register() {
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof StoneMimic mimic) MIMICS.add(mimic);
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof StoneMimic mimic) MIMICS.remove(mimic);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            MIMICS.clear();
            level = null;
            ticks = 0;
            target = 1F;
            gain = 1F;
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (level != client.level) {
                level = client.level;
                ticks = 0;
                target = 1F;
                MIMICS.removeIf(mimic -> mimic.level() != level);
            }
            if (MIMICS.isEmpty() && gain == 1F && target == 1F) return;
            if (client.player == null || MIMICS.isEmpty()) target = 1F;
            else if (level != null && ticks-- <= 0) {
                ticks = 5;
                double nearest = 80 * 80;
                var player = client.player;
                var pos = player.position();
                for (var mimic : MIMICS) {
                    if (!mimic.isAlive() || mimic.mode() == StoneMimic.ACTIVE) continue;
                    nearest = Math.min(nearest, mimic.distanceToSqr(pos));
                }
                float t = Math.clamp(((float) Math.sqrt(nearest) - 8) / 72, 0, 1);
                target = 0.008F + 0.992F * t * t * (3 - 2 * t);
            }
            gain = Mth.lerp(0.20F, gain, target);
            if (Math.abs(gain - target) < 0.001F) gain = target;
        });
    }

    public static float gain() { return gain; }

    public static float forSound(SoundInstance sound) {
        if (gain == 1F || sound.getSource() == SoundSource.MASTER || sound.getSource() == SoundSource.VOICE) return 1F;
        var id = sound.getIdentifier();
        return VanillaIdeas.ID.equals(id.getNamespace()) && id.getPath().startsWith("stone_mimic.") ? 1F : gain;
    }
}
