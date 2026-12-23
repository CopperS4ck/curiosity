package io.github.vanillaideas.client;

import io.github.vanillaideas.endersent.EndersentContent;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Plays Endersent boss combat music seamlessly (Pre -> Loop -> Post), suppresses overlapping
 * vanilla background music, respects the user's Music volume slider, and handles death/pause/re-entry reliably.
 */
@Environment(EnvType.CLIENT)
public final class EndersentMusicController {
    private static final RandomSource RANDOM = RandomSource.create();

    private static int activeBossId = -1;
    private static Phase phase = Phase.IDLE;
    private static @Nullable TrackSound currentTrack;
    private static int missingBossGraceTicks;

    private EndersentMusicController() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(EndersentContent.MusicSyncPayload.TYPE, (payload, context) ->
            context.client().execute(() -> handleSync(context.client(), payload.entityId(), payload.state()))
        );
        ClientTickEvents.END_CLIENT_TICK.register(EndersentMusicController::onTick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> stopAll(client));
    }

    public static boolean blocksVanillaMusic() {
        return phase != Phase.IDLE;
    }

    private static void handleSync(Minecraft client, int entityId, byte state) {
        if (state == 1) {
            if (activeBossId == entityId && (phase == Phase.PRE || phase == Phase.LOOP)) {
                missingBossGraceTicks = 0;
                return;
            }
            activeBossId = entityId;
            missingBossGraceTicks = 0;
            stopCurrentSound(client);
            startTrack(client, EndersentContent.MUSIC_PRE, false);
            phase = Phase.PRE;
        } else if (state == 2) {
            if (activeBossId != entityId && phase == Phase.IDLE) {
                return;
            }
            activeBossId = -1;
            missingBossGraceTicks = 0;
            stopCurrentSound(client);
            startTrack(client, EndersentContent.MUSIC_POST, false);
            phase = Phase.POST;
        } else {
            if (activeBossId == entityId || state == 0) {
                stopAll(client);
            }
        }
    }

    private static void onTick(Minecraft client) {
        if (phase == Phase.IDLE) {
            return;
        }
        if (client.level == null || client.player == null || !client.player.isAlive()) {
            stopAll(client);
            return;
        }
        // Never advance track phases while paused in singleplayer
        if (client.isPaused()) {
            return;
        }

        // Guard against stray music if boss vanished from client range without disconnect packet
        if ((phase == Phase.PRE || phase == Phase.LOOP) && activeBossId != -1) {
            Entity boss = client.level.getEntity(activeBossId);
            if (boss == null || boss.isRemoved()) {
                if (++missingBossGraceTicks > 60) {
                    stopAll(client);
                    return;
                }
            } else {
                missingBossGraceTicks = 0;
            }
        }

        var soundManager = client.getSoundManager();
        if (phase == Phase.PRE) {
            if (currentTrack == null || !soundManager.isActive(currentTrack)) {
                startTrack(client, EndersentContent.MUSIC_LOOP, true);
                phase = Phase.LOOP;
            }
        } else if (phase == Phase.LOOP) {
            if (currentTrack == null || !soundManager.isActive(currentTrack)) {
                startTrack(client, EndersentContent.MUSIC_LOOP, true);
            }
        } else if (phase == Phase.POST) {
            if (currentTrack == null || !soundManager.isActive(currentTrack)) {
                phase = Phase.IDLE;
                currentTrack = null;
            }
        }
    }

    private static void startTrack(Minecraft client, SoundEvent event, boolean looping) {
        TrackSound track = new TrackSound(event, RANDOM, looping);
        currentTrack = track;
        client.getSoundManager().play(track);
    }

    private static void stopCurrentSound(Minecraft client) {
        if (currentTrack != null) {
            client.getSoundManager().stop(currentTrack);
            currentTrack = null;
        }
    }

    private static void stopAll(Minecraft client) {
        activeBossId = -1;
        missingBossGraceTicks = 0;
        phase = Phase.IDLE;
        stopCurrentSound(client);
    }

    private enum Phase {
        IDLE, PRE, LOOP, POST
    }

    private static final class TrackSound extends AbstractTickableSoundInstance {
        TrackSound(SoundEvent event, RandomSource random, boolean looping) {
            super(event, SoundSource.MUSIC, random);
            // SoundEngine multiplies volume by SoundSource.MUSIC gain natively
            this.volume = 1.0F;
            this.pitch = 1.0F;
            this.relative = true;
            this.looping = looping;
            this.attenuation = Attenuation.NONE;
        }

        @Override
        public void tick() {
            // Keep volume 1.0F so SoundEngine handles user's Music slider cleanly without double-scaling
        }
    }
}
