package io.github.vanillaideas.client;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.FogAudioMode;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.weather.FogWeather;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.animal.pig.PigSoundVariants;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class FogClient {
    private static final SoundEvent PIG_GRUNT =
        SoundEvents.PIG_SOUNDS.get(PigSoundVariants.SoundSet.CLASSIC).adultSounds().ambientSound().orElseThrow().value();
    private static final SoundEvent[][] AMBIENT = {
        {PIG_GRUNT, PIG_GRUNT, SoundEvents.FOX_SNIFF, SoundEvents.HORSE_AMBIENT,
            SoundEvents.AZALEA_LEAVES.stepSound().orElseThrow().value(),
            SoundEvents.GRASS.stepSound().orElseThrow().value(),
            SoundEvents.PLAYER_SPLASH},
        {SoundEvents.PARROT_AMBIENT,
            SoundEvents.WEEPING_VINES.breakSound().orElseThrow().value(),
            SoundEvents.BAMBOO_WOOD.breakSound().orElseThrow().value(),
            SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.CLASSIC).babySounds().pantSound().orElseThrow().value()},
        {SoundEvents.BREEZE_IDLE_AIR, SoundEvents.AMBIENT_CAVE.value(), SoundEvents.ZOMBIE_AMBIENT}
    };
    private static final SoundEvent FOG_MUSIC = SoundEvent.createVariableRangeEvent(VanillaIdeas.id("fog_music"));
    private static final int MUSIC_FADE_TICKS = 80;
    private static final int[] SOUND_MIN_DELAY = {200, 700, 1800};
    private static final int[] SOUND_MAX_DELAY = {500, 1600, 3600};
    private static final int[] NEXT_SOUND = new int[AMBIENT.length];
    private static int soundCooldown;
    private static FogSound playingSound;
    private static FogMusic playingMusic;
    private static long nextMusic;
    private static float worldGain = 1F;
    private static float musicGain = 1F;
    private static float releaseStrength;
    private static float density = 1F;
    private static int releaseTicks;
    private static int audioTicks;
    private static ClientLevel fogLevel;

    private static final RandomSource RANDOM = RandomSource.create();
    private static FogWeather.Visual visual;
    private static int age;
    private static int remaining;
    private static int nextShadow;
    private static long shadowFogId = Long.MIN_VALUE;
    private static boolean shadowRolled;
    private static Shadow shadow;

    // Unified client mystery scheduler & follower footsteps state
    private static int nextMysteryTick = Integer.MAX_VALUE;
    private static int globalMysteryCooldownUntil;
    private static int footstepsCooldownUntil;
    private static int breathingCooldownUntil;
    private static int mysteriousSoundCooldownUntil;
    private static int trailCooldownUntil;
    private static int movingTicks;
    private static double lastPlayerX = Double.NaN;
    private static double lastPlayerZ = Double.NaN;
    private static int pendingStep1Tick = -1;
    private static int pendingStep2Tick = -1;
    private static double stepAngleOffset;
    private static double stepDistance;

    private FogClient() {}

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(FogWeather.Visual.TYPE, (v, context) -> {
            if (v.remaining() <= 0) {
                if (visual != null && fogLevel == context.client().level) {
                    releaseStrength = strength(0);
                    releaseTicks = Math.round(100 * releaseStrength);
                }
                stopAtmosphere(context.client());
                visual = null;
                shadow = null;
                return;
            }
            if (visual == null || visual.id() != v.id()) {
                for (int tier = 0; tier < NEXT_SOUND.length; tier++) {
                    scheduleSound(tier, v.elapsed());
                }
                stopAtmosphere(context.client());
                soundCooldown = v.elapsed();
                nextMusic = (long) v.elapsed() + RANDOM.nextIntBetweenInclusive(440, 900);
                shadow = null;
                resetMysteryScheduler(v);
            } else if (visual.horror() != v.horror() || visual.mysteryFrequency() != v.mysteryFrequency()
                || visual.mysteryMinIntervalSeconds() != v.mysteryMinIntervalSeconds()
                || visual.mysteryMaxIntervalSeconds() != v.mysteryMaxIntervalSeconds()) {
                resetMysteryScheduler(v);
            }
            if (v.shadowChance() <= 0F) shadow = null;
            if (visual != null && visual.volume() != v.volume()) stopAtmosphere(context.client());
            if (shadowFogId != v.id()) {
                shadowFogId = v.id();
                shadowRolled = false;
                long duration = (long) v.elapsed() + v.remaining();
                if (duration >= 600) {
                    int earliest = (int) Math.min(900, duration * 2 / 5);
                    int latest = (int) Math.min(1900, duration * 3 / 5);
                    nextShadow = RANDOM.nextIntBetweenInclusive(earliest, latest);
                } else {
                    nextShadow = Integer.MAX_VALUE;
                }
            }
            releaseTicks = 0;
            fogLevel = context.client().level;
            age = v.elapsed();
            remaining = v.remaining();
            density = v.density();
            visual = v;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            stopAtmosphere(client);
            reset();
            shadowFogId = Long.MIN_VALUE;
            updateAudio(client, true);
        });
        ClientTickEvents.END_CLIENT_TICK.register(FogClient::tick);
    }

    private static void stopAtmosphere(Minecraft client) {
        if (playingSound != null) {
            client.getSoundManager().stop(playingSound);
            playingSound = null;
        }
        if (playingMusic != null) {
            client.getSoundManager().stop(playingMusic);
            playingMusic = null;
        }
    }

    private static void reset() {
        visual = null;
        fogLevel = null;
        releaseTicks = 0;
        shadow = null;
        nextMysteryTick = Integer.MAX_VALUE;
        globalMysteryCooldownUntil = 0;
        footstepsCooldownUntil = 0;
        breathingCooldownUntil = 0;
        mysteriousSoundCooldownUntil = 0;
        trailCooldownUntil = 0;
        movingTicks = 0;
        lastPlayerX = Double.NaN;
        lastPlayerZ = Double.NaN;
        pendingStep1Tick = -1;
        pendingStep2Tick = -1;
    }

    private static void resetMysteryScheduler(FogWeather.Visual v) {
        globalMysteryCooldownUntil = v.elapsed() + 300;
        footstepsCooldownUntil = v.elapsed() + 400;
        breathingCooldownUntil = v.elapsed() + 600;
        mysteriousSoundCooldownUntil = v.elapsed() + 300;
        trailCooldownUntil = v.elapsed() + 500;
        movingTicks = 0;
        pendingStep1Tick = -1;
        pendingStep2Tick = -1;
        nextMysteryTick = scheduleNextMystery(v.elapsed(), v);
    }

    private static int scheduleNextMystery(int fromAge, FogWeather.Visual v) {
        if (!v.horror() || v.mysteryFrequency() <= 0F) {
            return Integer.MAX_VALUE;
        }
        int minTicks = Math.max(200, Math.round(v.mysteryMinIntervalSeconds() * 20F / v.mysteryFrequency()));
        int maxTicks = Math.max(minTicks, Math.round(v.mysteryMaxIntervalSeconds() * 20F / v.mysteryFrequency()));
        return fromAge + RANDOM.nextIntBetweenInclusive(minTicks, maxTicks);
    }

    public static float strength(float partialTick) {
        if (visual == null) {
            return releaseTicks > 0 ? Math.clamp((releaseTicks - partialTick) / 100F, 0F, releaseStrength) : 0F;
        }
        float fadeTicks = Math.min(FogWeather.FADE_TICKS, (age + (float) remaining) * 0.5F);
        return smooth(Math.min(age + partialTick, remaining - partialTick) / Math.max(1F, fadeTicks));
    }

    public static boolean isVisuallyActive() {
        return (visual != null || releaseTicks > 0) && IdeasConfig.client().fogVisuals;
    }

    public static float visualStrength(float tick) {
        return IdeasConfig.client().fogVisuals ? strength(tick) : 0F;
    }

    private static float audioIntensity() {
        var settings = IdeasConfig.client();
        return settings.fogAudio == FogAudioMode.OFF ? 0F : (float) settings.fogAudioIntensity;
    }

    public static void refreshSettings(Minecraft client) {
        stopAtmosphere(client);
        if (!IdeasConfig.client().fogVisuals) shadow = null;
        pendingStep1Tick = pendingStep2Tick = -1;
        lastPlayerX = Double.NaN;
        movingTicks = 0;
        updateAudio(client, true);
    }

    private static float smooth(float value) {
        float x = Math.clamp(value, 0F, 1F);
        return x * x * (3F - 2F * x);
    }

    public static float densityValue(float tick) {
        return density(tick);
    }

    private static float density(float tick) {
        float variation = Mth.cos((age + tick) * 0.0025F) * 0.08F;
        return density * (1F + variation);
    }

    public static float fogEnd(float horizon, float tick) {
        float currentDensity = density(tick);
        float baseEnd = Math.clamp(84F / currentDensity, 62F, 106F);
        return Math.min(horizon * 0.96F, baseEnd);
    }

    public static float fogStart(float end) {
        return Math.min(8F, end * 0.35F);
    }

    public static Shadow shadow() {
        return IdeasConfig.client().fogVisuals ? shadow : null;
    }

    public static int age() {
        return age;
    }

    public static boolean blocksMusic() {
        return visual != null && IdeasConfig.client().fogAudio == FogAudioMode.FULL && audioIntensity() >= 1F;
    }

    public static boolean musicSilent() {
        return musicGain <= 0F;
    }

    public static float adjustRange(float distance, SoundInstance sound) {
        return sound instanceof FogSound ? 40F : distance;
    }

    public static float adjustVolume(float volume, SoundInstance sound) {
        if (worldGain == 1F && musicGain == 1F) {
            return volume;
        }
        return switch (sound.getSource()) {
            case UI, VOICE -> volume;
            case MUSIC -> sound instanceof FogMusic ? volume : volume * musicGain;
            default -> sound instanceof FogSound ? volume : volume * worldGain;
        };
    }

    private static void updateAudio(Minecraft client, boolean immediate) {
        // Existing channels only need a refresh during a fade; throttle to avoid Sound Physics / OpenAL stalls.
        if (!immediate && ++audioTicks % 10 != 0) {
            return;
        }
        float intensity = IdeasConfig.client().fogAudio == FogAudioMode.FULL ? audioIntensity() : 0F;
        float newWorldGain = 1F - 0.5F * strength(0) * intensity;
        float newMusicGain = visual == null ? 1F : 1F - intensity * smooth(age / (float) MUSIC_FADE_TICKS);
        if (immediate
            ? (worldGain != newWorldGain || musicGain != newMusicGain)
            : (Math.abs(worldGain - newWorldGain) >= 0.02F || Math.abs(musicGain - newMusicGain) >= 0.02F)) {
            worldGain = newWorldGain;
            musicGain = newMusicGain;
            client.getSoundManager().refreshCategoryVolume(SoundSource.MASTER);
        }
    }

    private static void tick(Minecraft client) {
        if (visual == null && releaseTicks == 0 && fogLevel == null
            && worldGain == 1F && musicGain == 1F) {
            return;
        }
        LocalPlayer player = client.player;
        ClientLevel level = client.level;
        if (fogLevel != null && (level != fogLevel || level.dimension() != Level.OVERWORLD)) {
            stopAtmosphere(client);
            reset();
            updateAudio(client, true);
        }
        if (releaseTicks > 0 && BloodMoonClient.strength(0) > 0F) {
            reset();
            updateAudio(client, true);
        }
        if (player == null || client.isPaused()) {
            return;
        }
        if (visual == null) {
            if (releaseTicks > 0 && --releaseTicks == 0) {
                fogLevel = null;
            }
            if (worldGain != 1F || musicGain != 1F) {
                updateAudio(client, releaseTicks == 0);
            }
            return;
        }
        if (--remaining <= 0) {
            stopAtmosphere(client);
            reset();
            updateAudio(client, true);
            return;
        }

        age++;
        updateAudio(client, false);
        boolean audio = audioIntensity() > 0F && visual.volume() > 0F;
        boolean visuals = IdeasConfig.client().fogVisuals;
        float currentStrength = strength(0);
        if (audio) tickMusic(client, currentStrength);
        if (visuals) tickAmbientMist(client, level, player, currentStrength);
        if (audio && age >= soundCooldown && currentStrength > 0.25F) {
            for (int tier = visual.horror() ? NEXT_SOUND.length - 1 : 0; tier >= 0; tier--) {
                if (age >= NEXT_SOUND[tier]) {
                    scheduleSound(tier, age);
                    playNearby(client, player, tier);
                    soundCooldown = age + 110;
                    break;
                }
            }
        }
        if (shadow != null) {
            if (age >= shadow.until() || player.distanceToSqr(shadow.pos().x, shadow.pos().y, shadow.pos().z) < shadow.vanishDistanceSq()
                || shadow.vanishWhenUnseen() && lookingAway(player, shadow.pos())) {
                shadow = null;
            }
        }
        if (visuals && !shadowRolled && visual.shadowChance() > 0 && age >= nextShadow) {
            shadowRolled = true;
            if (currentStrength >= 0.85F && age >= globalMysteryCooldownUntil
                && RANDOM.nextFloat() < visual.shadowChance() * 0.15F) {
                spawnShadow(client, level, player);
                if (shadow != null) {
                    globalMysteryCooldownUntil = age + 500;
                }
            }
        }
        if ((audio || visuals) && visual.horror() && visual.mysteryFrequency() > 0F) {
            if (audio) tickFollowerFootsteps(client, level, player);
            tickMysteryScheduler(client, level, player, audio, visuals);
        }
    }

    private static boolean lookingAway(LocalPlayer player, Vec3 point) {
        double dx = point.x - player.getX();
        double dz = point.z - player.getZ();
        double angle = player.getYRot() * (Math.PI / 180.0);
        return dx * -Math.sin(angle) + dz * Math.cos(angle) < 0;
    }

    private static void tickMysteryScheduler(Minecraft client, ClientLevel level, LocalPlayer player, boolean audio, boolean visuals) {
        if (age < nextMysteryTick) {
            return;
        }
        nextMysteryTick = scheduleNextMystery(age, visual);
        if (age < globalMysteryCooldownUntil || strength(0) < 0.50F || player.isSpectator()) {
            return;
        }
        float freq = visual.mysteryFrequency();
        int choice = RANDOM.nextInt(3);
        switch (choice) {
            case 0 -> {
                if (audio && age >= breathingCooldownUntil && RANDOM.nextFloat() < visual.breathingChance() * freq) {
                    playBehindBreathing(client, player);
                    breathingCooldownUntil = age + 4200;
                    globalMysteryCooldownUntil = age + 450;
                }
            }
            case 1 -> {
                if (audio && age >= mysteriousSoundCooldownUntil && RANDOM.nextFloat() < visual.mysteriousSoundChance() * freq) {
                    playUnexplainedDistantSound(client, player);
                    mysteriousSoundCooldownUntil = age + 1800;
                    globalMysteryCooldownUntil = age + 350;
                }
            }
            case 2 -> {
                if (visuals && age >= trailCooldownUntil && RANDOM.nextFloat() < visual.footprintTrailChance() * freq) {
                    if (spawnHiddenFootprintTrail(level, player)) {
                        trailCooldownUntil = age + 3600;
                        globalMysteryCooldownUntil = age + 400;
                    }
                }
            }
            default -> {}
        }
    }

    private static void tickFollowerFootsteps(Minecraft client, ClientLevel level, LocalPlayer player) {
        if (pendingStep1Tick >= 0 && age >= pendingStep1Tick) {
            pendingStep1Tick = -1;
            playDelayedFootstep(client, level, player, 0.23F);
        }
        if (pendingStep2Tick >= 0 && age >= pendingStep2Tick) {
            pendingStep2Tick = -1;
            playDelayedFootstep(client, level, player, 0.16F);
        }

        double px = player.getX();
        double pz = player.getZ();
        if (Double.isNaN(lastPlayerX)) {
            lastPlayerX = px;
            lastPlayerZ = pz;
            return;
        }
        double dx = px - lastPlayerX;
        double dz = pz - lastPlayerZ;
        lastPlayerX = px;
        lastPlayerZ = pz;
        double speedSq = dx * dx + dz * dz;

        if (player.onGround() && !player.isInWater() && speedSq > 0.0045) {
            if (movingTicks < 40) {
                movingTicks++;
            }
            return;
        }
        if (movingTicks >= 8 && speedSq < 0.00025 && player.onGround() && !player.isInWater()) {
            movingTicks = 0;
            if (pendingStep1Tick < 0 && pendingStep2Tick < 0
                && age >= footstepsCooldownUntil && age >= globalMysteryCooldownUntil
                && strength(0) >= 0.45F
                && RANDOM.nextFloat() < visual.footstepsChance() * visual.mysteryFrequency()) {
                stepAngleOffset = Math.PI + (RANDOM.nextDouble() - 0.5) * 0.65;
                stepDistance = 1.5 + RANDOM.nextDouble() * 1.1;
                pendingStep1Tick = age + 6 + RANDOM.nextInt(4);
                pendingStep2Tick = pendingStep1Tick + 6 + RANDOM.nextInt(4);
                footstepsCooldownUntil = age + 2000;
                globalMysteryCooldownUntil = age + 300;
            }
        } else if (speedSq < 0.00025) {
            movingTicks = 0;
        }
    }

    private static void playDelayedFootstep(Minecraft client, ClientLevel level, LocalPlayer player, float baseVolume) {
        double yawRad = Math.toRadians(player.getYRot()) + stepAngleOffset;
        double sx = player.getX() - Math.sin(yawRad) * stepDistance;
        double sz = player.getZ() + Math.cos(yawRad) * stepDistance;
        BlockPos groundPos = BlockPos.containing(sx, player.getY() - 0.35, sz);
        if (!level.hasChunkAt(groundPos)) {
            return;
        }
        BlockState state = level.getBlockState(groundPos);
        if (state.isAir()) {
            groundPos = groundPos.below();
            state = level.getBlockState(groundPos);
        }
        if (state.isAir()) {
            return;
        }
        var stepOpt = state.getSounds(level).stepSound();
        if (stepOpt.isEmpty()) {
            return;
        }
        SoundEvent stepSound = stepOpt.get().value();
        float vol = baseVolume * visual.volume() * strength(0);
        float pitch = 0.86F + RANDOM.nextFloat() * 0.14F;
        client.getSoundManager().play(new FogSound(stepSound, vol, pitch, sx, player.getY(), sz));
    }

    private static void playBehindBreathing(Minecraft client, LocalPlayer player) {
        double angle = Math.toRadians(player.getYRot()) + Math.PI + (RANDOM.nextDouble() - 0.5) * 0.55;
        double dist = 0.9 + RANDOM.nextDouble() * 0.55;
        double sx = player.getX() - Math.sin(angle) * dist;
        double sz = player.getZ() + Math.cos(angle) * dist;
        double sy = player.getEyeY() - 0.12;
        float vol = 0.15F * visual.volume() * strength(0);
        float pitch = 0.72F + RANDOM.nextFloat() * 0.12F;
        client.getSoundManager().play(new FogSound(SoundEvents.PLAYER_BREATH, vol, pitch, sx, sy, sz));
    }

    private static void playUnexplainedDistantSound(Minecraft client, LocalPlayer player) {
        double angle = RANDOM.nextDouble() * Math.PI * 2.0;
        double dist = 16.0 + RANDOM.nextDouble() * 12.0;
        double sx = player.getX() + Math.cos(angle) * dist;
        double sz = player.getZ() + Math.sin(angle) * dist;
        double sy = player.getY() + (RANDOM.nextDouble() - 0.3) * 2.0;
        SoundEvent sound;
        float pitch;
        int kind = RANDOM.nextInt(4);
        switch (kind) {
            case 0 -> {
                sound = SoundEvents.WOODEN_DOOR_OPEN;
                pitch = 0.82F + RANDOM.nextFloat() * 0.14F;
            }
            case 1 -> {
                sound = switch (RANDOM.nextInt(3)) {
                    case 0 -> SoundEvents.STONE.placeSound().orElseThrow().value();
                    case 1 -> SoundEvents.WOOD.placeSound().orElseThrow().value();
                    default -> SoundEvents.GRASS.placeSound().orElseThrow().value();
                };
                pitch = 0.85F + RANDOM.nextFloat() * 0.15F;
            }
            case 2 -> {
                sound = RANDOM.nextBoolean()
                    ? SoundEvents.CROSSBOW_LOADING_START.value()
                    : SoundEvents.CROSSBOW_LOADING_MIDDLE.value();
                pitch = 0.82F + RANDOM.nextFloat() * 0.16F;
            }
            default -> {
                sound = RANDOM.nextBoolean() ? SoundEvents.BUNDLE_DROP_CONTENTS : SoundEvents.ITEM_PICKUP;
                pitch = 0.62F + RANDOM.nextFloat() * 0.14F;
            }
        }
        float vol = (0.16F + RANDOM.nextFloat() * 0.08F) * visual.volume() * strength(0);
        client.getSoundManager().play(new FogSound(sound, vol, pitch, sx, sy, sz));
    }

    private static boolean spawnHiddenFootprintTrail(ClientLevel level, LocalPlayer player) {
        if (level.players().isEmpty()) {
            return false;
        }
        double baseYaw = Math.toRadians(player.getYRot());
        var probe = new BlockPos.MutableBlockPos();
        var below = new BlockPos.MutableBlockPos();
        int playerY = Mth.floor(player.getY());

        for (int attempt = 0; attempt < 6; attempt++) {
            double angle = baseYaw + Math.PI + (RANDOM.nextDouble() * 2.0 - 1.0) * (Math.PI * 0.42);
            double dist = 10.0 + RANDOM.nextDouble() * 9.0;
            double startX = player.getX() - Math.sin(angle) * dist;
            double startZ = player.getZ() + Math.cos(angle) * dist;
            int bx = Mth.floor(startX);
            int bz = Mth.floor(startZ);
            if (!level.hasChunkAt(probe.set(bx, playerY, bz)) || !level.getWorldBorder().isWithinBounds(bx, bz)) {
                continue;
            }
            int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
            if (Math.abs(surfaceY - playerY) > 8) {
                continue;
            }
            probe.set(bx, surfaceY, bz);
            below.set(bx, surfaceY - 1, bz);
            BlockState ground = level.getBlockState(below);
            if (!level.getBlockState(probe).isAir() || !ground.isFaceSturdy(level, below, Direction.UP)) {
                continue;
            }
            // Spawn 5 subtle footprint steps along a curved tangent path.
            double walkDir = angle + (RANDOM.nextBoolean() ? Math.PI * 0.5 : -Math.PI * 0.5)
                + (RANDOM.nextDouble() - 0.5) * 0.6;
            double stepX = Math.cos(walkDir);
            double stepZ = Math.sin(walkDir);
            var blockParticle = new BlockParticleOption(ParticleTypes.BLOCK, ground);
            for (int step = 0; step < 5; step++) {
                double lateral = (step % 2 == 0 ? 0.16 : -0.16);
                double fx = startX + stepX * (step * 0.65) - stepZ * lateral;
                double fz = startZ + stepZ * (step * 0.65) + stepX * lateral;
                int sy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(fx), Mth.floor(fz));
                if (Math.abs(sy - surfaceY) > 2) {
                    continue;
                }
                level.addParticle(blockParticle, fx, sy + 0.03, fz, 0.0, 0.01, 0.0);
                level.addParticle(ParticleTypes.ASH, fx, sy + 0.04, fz, 0.0, 0.002, 0.0);
            }
            return true;
        }
        return false;
    }

    private static void tickAmbientMist(Minecraft client, ClientLevel level, LocalPlayer player, float currentStrength) {
        if (age % 5 != 0 || currentStrength < 0.45F || IrisBloodMoonState.isShaderPackActive()) {
            return;
        }
        ParticleStatus particles = client.options.particles().get();
        if (particles == ParticleStatus.MINIMAL) {
            return;
        }
        double angle = RANDOM.nextDouble() * Math.PI * 2.0;
        double dist = 6.0 + RANDOM.nextDouble() * 12.0;
        double px = player.getX() + Math.cos(angle) * dist;
        double pz = player.getZ() + Math.sin(angle) * dist;
        double py = player.getY() + 0.3 + RANDOM.nextDouble() * 4.5;
        level.addParticle(ParticleTypes.WHITE_ASH, px, py, pz,
            (RANDOM.nextDouble() - 0.5) * 0.015, 0.002, (RANDOM.nextDouble() - 0.5) * 0.015);
    }

    private static void tickMusic(Minecraft client, float currentStrength) {
        if (age < nextMusic || visual.volume() <= 0F) {
            return;
        }
        nextMusic = (long) age + RANDOM.nextIntBetweenInclusive(1500, 2600);
        if (remaining < 540 || currentStrength < 0.55F) {
            return;
        }
        var manager = client.getSoundManager();
        if (playingMusic == null || !manager.isActive(playingMusic)) {
            int duration = Math.min(remaining - 100, RANDOM.nextIntBetweenInclusive(440, 760));
            playingMusic = new FogMusic(FOG_MUSIC, RANDOM, visual.volume() * 0.65F * audioIntensity(), duration);
            manager.play(playingMusic);
        }
    }

    private static void scheduleSound(int tier, int time) {
        NEXT_SOUND[tier] = time + RANDOM.nextIntBetweenInclusive(SOUND_MIN_DELAY[tier], SOUND_MAX_DELAY[tier]);
    }

    private static void playNearby(Minecraft client, LocalPlayer player, int tier) {
        var variants = AMBIENT[tier];
        SoundEvent sound = variants[RANDOM.nextInt(variants.length)];
        double angle = RANDOM.nextDouble() * Math.PI * 2;
        double distance = 12 + RANDOM.nextDouble() * 20;
        play(client, sound, player.getX() + Math.cos(angle) * distance, player.getY() + RANDOM.nextFloat(),
            player.getZ() + Math.sin(angle) * distance, tier == 2 ? 0.30F : 0.50F);
    }

    private static void play(Minecraft client, SoundEvent sound, double x, double y, double z, float volume) {
        var manager = client.getSoundManager();
        if (playingSound == null || !manager.isActive(playingSound)) {
            playingSound = new FogSound(sound, volume * visual.volume() * strength(0),
                0.82F + RANDOM.nextFloat() * 0.25F, x, y, z);
            manager.play(playingSound);
        }
    }

    private static final class FogSound extends SimpleSoundInstance {
        FogSound(SoundEvent sound, float volume, float pitch, double x, double y, double z) {
            super(sound.location(), SoundSource.AMBIENT, volume * audioIntensity(), pitch, RANDOM, false, 0,
                SoundInstance.Attenuation.LINEAR, x, y, z, false);
        }
    }

    private static void spawnShadow(Minecraft client, ClientLevel level, LocalPlayer player) {
        var camera = client.gameRenderer.mainCamera();
        if (!camera.isInitialized() || camera.getFogType() != FogType.NONE || player.isSpectator() || !player.isAlive()) {
            return;
        }
        var origin = camera.position();
        float sky = level.getBrightness(LightLayer.SKY, camera.blockPosition()) / 15F;
        float end = fogEnd(client.options.getEffectiveRenderDistance() * 16F, 0);
        float start = fogStart(end);
        double near = Mth.lerp(0.72F, start, end);
        double far = Mth.lerp(0.94F, start, end);
        int base = Mth.floor(origin.y) - 1;
        var feet = new BlockPos.MutableBlockPos();
        var probe = new BlockPos.MutableBlockPos();
        for (int attempt = 0; attempt < 7; attempt++) {
            double angle = Math.toRadians(camera.yRot() + RANDOM.nextIntBetweenInclusive(-32, 32));
            double distance = Mth.lerp(0.78 + RANDOM.nextDouble() * 0.08, start, end);
            feet.set(origin.x - Math.sin(angle) * distance, base, origin.z + Math.cos(angle) * distance);
            if (!level.hasChunkAt(feet) || !level.getWorldBorder().isWithinBounds(feet)) {
                continue;
            }
            if (sky >= 0.6F) {
                feet.setY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ()));
                if (tryShadow(level, feet, probe, origin, near, far, angle)) {
                    return;
                }
            } else {
                // A cave ceiling can hide the surface heightmap, so check a limited band around the player.
                for (int step = 0; step <= 16; step++) {
                    int offset = (step + 1) / 2;
                    feet.setY(base + (step % 2 == 0 ? offset : -offset));
                    if (tryShadow(level, feet, probe, origin, near, far, angle)) {
                        return;
                    }
                }
            }
        }
    }

    private static boolean tryShadow(ClientLevel level, BlockPos feet, BlockPos.MutableBlockPos probe,
                                     Vec3 origin, double near, double far, double angle) {
        if (!level.getBlockState(feet).isAir()
            || !level.getBlockState(probe.setWithOffset(feet, Direction.UP)).isAir()
            || !level.getBlockState(probe.setWithOffset(feet, Direction.DOWN)).isFaceSturdy(level, probe, Direction.UP)) {
            return false;
        }
        Vec3 location = Vec3.atBottomCenterOf(feet);
        Vec3 chest = location.add(0, 1.35, 0);
        double distanceSq = origin.distanceToSqr(chest);
        if (distanceSq < near * near || distanceSq > far * far
            || level.clip(new ClipContext(origin, chest, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty())).getType() != HitResult.Type.MISS) {
            return false;
        }
        shadow = new Shadow(level, location, 180F - (float) Math.toDegrees(angle),
            age + RANDOM.nextIntBetweenInclusive(100, 160), age, near * near * 0.75,
            RANDOM.nextBoolean(), RANDOM.nextBoolean(), RANDOM.nextInt(10) == 0);
        return true;
    }

    public record Shadow(ClientLevel level, Vec3 pos, float yaw, int until, int appears, double vanishDistanceSq,
                         boolean vanishWhenUnseen,
                         boolean turns, boolean walks) {}
}
