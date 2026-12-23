package io.github.vanillaideas.client;

import io.github.vanillaideas.endersent.EndersentBalance;
import io.github.vanillaideas.endersent.EndersentContent;
import io.github.vanillaideas.endersent.EndersentEntity;
import io.github.vanillaideas.endersent.EndersentWaveSurface;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Emits surface-aware vanilla particles along Endersent shockwaves. */
@Environment(EnvType.CLIENT)
public final class EndersentShockwaveEffects {
    private static final int MAX_ACTIVE_RINGS = 4;
    private static final double MAX_VISIBLE_DIST_SQ = 64.0 * 64.0;
    private static final double FAR_LOD_DIST_SQ = 28.0 * 28.0;
    private static final List<ActiveRing> RINGS = new ArrayList<>(MAX_ACTIVE_RINGS);

    private static final DustParticleOptions CENTER_DUST = new DustParticleOptions(0xC2B2D4, 1.85F);
    private static final DustParticleOptions WAVE_PRIMARY = new DustParticleOptions(0xC84BFF, 1.95F);
    private static final DustParticleOptions WAVE_CORE = new DustParticleOptions(0xF0B8FF, 1.45F);
    private static final DustParticleOptions WAVE_RAGE = new DustParticleOptions(0xFF4FD8, 2.05F);
    private static final BlockPos.MutableBlockPos CURSOR = new BlockPos.MutableBlockPos();

    private static ClientLevel ringLevel;

    private EndersentShockwaveEffects() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(EndersentContent.ShockwavePayload.TYPE, (payload, context) ->
            context.client().execute(() -> spawnRing(context.client(), context.client().level, payload))
        );
        ClientTickEvents.END_CLIENT_TICK.register(EndersentShockwaveEffects::onTick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            RINGS.clear();
            ringLevel = null;
        });
    }

    private static void spawnRing(Minecraft client, ClientLevel level, EndersentContent.ShockwavePayload p) {
        if (level == null) {
            return;
        }
        if (level != ringLevel) {
            RINGS.clear();
            ringLevel = level;
        }
        if (RINGS.size() >= MAX_ACTIVE_RINGS) {
            RINGS.removeFirst();
        }
        boolean rage = level.getEntity(p.entityId()) instanceof EndersentEntity boss && boss.phase() >= 3;
        ActiveRing ring = new ActiveRing(p, rage);
        RINGS.add(ring);

        if (io.github.vanillaideas.config.IdeasConfig.client().bossEffects
            && !client.isPaused() && client.options.particles().get() != ParticleStatus.MINIMAL) {
            emitCenterImpactDust(client, level, level.getRandom(), ring);
        }
    }

    private static void onTick(Minecraft client) {
        if (client.level != ringLevel) {
            RINGS.clear();
            ringLevel = client.level;
        }
        if (RINGS.isEmpty()) {
            return;
        }
        Level level = client.level;
        if (level == null || client.isPaused()) {
            if (level == null) {
                RINGS.clear();
            }
            return;
        }

        ParticleStatus status = io.github.vanillaideas.config.IdeasConfig.client().bossEffects
            ? client.options.particles().get() : ParticleStatus.MINIMAL;
        Vec3 camPos = client.gameRenderer.mainCamera().position();
        RandomSource random = level.getRandom();
        for (int i = RINGS.size() - 1; i >= 0; i--) {
            ActiveRing ring = RINGS.get(i);
            if (level.getEntity(ring.entityId) instanceof EndersentEntity boss
                && (boss.isDyingState() || boss.isTrialActive() || boss.currentAction() == EndersentEntity.ACTION_PHASE_ROAR
                    || boss.currentAction() == EndersentEntity.ACTION_RAGE_ROAR)) {
                RINGS.remove(i);
                continue;
            }
            long age = Math.max(0L, level.getGameTime() - ring.startTick);
            if (ring.age == age) {
                continue;
            }
            if (age / 2 != ring.age / 2) {
                ring.surface.clear();
            }
            ring.age = age;
            ring.radius = EndersentBalance.shockwaveFront(age, ring.maxRadius, ring.speedPerTick);
            double dx = ring.x - camPos.x;
            double dz = ring.z - camPos.z;
            double distSq = dx * dx + dz * dz;
            if (distSq <= MAX_VISIBLE_DIST_SQ && status != ParticleStatus.MINIMAL) {
                boolean decreased = status == ParticleStatus.DECREASED || distSq > FAR_LOD_DIST_SQ;
                if (age <= 2L) {
                    emitCenterImpactDust(client, level, random, ring);
                }
                emitMainPurpleWave(client, level, random, ring, decreased);
                emitSecondaryBlockWave(level, random, ring, decreased);
            }
            if (ring.radius >= ring.maxRadius) {
                RINGS.remove(i);
            }
        }
    }

    private static void emitCenterImpactDust(Minecraft client, Level level, RandomSource random, ActiveRing ring) {
        int bx = Mth.floor(ring.x);
        int bz = Mth.floor(ring.z);
        double groundY = sampleSurface(level, ring, ring.x, ring.z);
        double baseY = groundY == Double.NEGATIVE_INFINITY ? ring.y : groundY;
        BlockState centerSurface = level.getBlockState(CURSOR.set(bx, Mth.floor(baseY - 0.001), bz));
        if (centerSurface.isAir()) {
            centerSurface = Blocks.STONE_BRICKS.defaultBlockState();
        }
        var blockOpt = new BlockParticleOption(ParticleTypes.BLOCK, centerSurface);
        for (int i = 0; i < 12; i++) {
            double ang = random.nextDouble() * Math.PI * 2.0;
            double dist = 0.6 + random.nextDouble() * 1.5;
            double dirX = Math.cos(ang);
            double dirZ = Math.sin(ang);
            double px = ring.x + dirX * dist;
            double pz = ring.z + dirZ * dist;
            level.addParticle(blockOpt, px, baseY + 0.15, pz, dirX * 0.12, 0.18 + random.nextDouble() * 0.10, dirZ * 0.12);
            if ((i & 1) == 0) {
                var p = client.particleEngine.createParticle(
                    CENTER_DUST, px, baseY + 0.25 + random.nextDouble() * 0.35, pz,
                    dirX * 0.08, 0.05 + random.nextDouble() * 0.05, dirZ * 0.08
                );
                if (p != null) {
                    p.setLifetime(10 + random.nextInt(5));
                }
            }
        }
    }

    private static void emitMainPurpleWave(Minecraft client, Level level, RandomSource random, ActiveRing ring, boolean decreased) {
        double r = ring.radius;
        if (r < 0.5 || r >= ring.maxRadius) {
            return;
        }
        double circumference = 2.0 * Math.PI * r;
        double spacing = decreased ? 0.95 : 0.48;
        int steps = Math.clamp((int) Math.ceil(circumference / spacing), 18, decreased ? 36 : 72);
        double phaseOffset = (ring.age & 1L) * (Math.PI / steps);
        DustParticleOptions outerDust = ring.rage ? WAVE_RAGE : WAVE_PRIMARY;

        for (int i = 0; i < steps; i++) {
            double ang = (Math.PI * 2.0 * i) / steps + phaseOffset;
            double dirX = Math.cos(ang);
            double dirZ = Math.sin(ang);
            double px = ring.x + dirX * r;
            double pz = ring.z + dirZ * r;
            double groundY = sampleSurface(level, ring, px, pz);
            if (groundY == Double.NEGATIVE_INFINITY) {
                continue;
            }

            // Bright crisp leading-edge ring
            var mainP = client.particleEngine.createParticle(
                outerDust, px, groundY + 0.14 + random.nextDouble() * 0.16, pz,
                dirX * 0.04, 0.025 + random.nextDouble() * 0.02, dirZ * 0.04
            );
            if (mainP != null) {
                mainP.setLifetime(5 + random.nextInt(3));
            }

            // Bright inner core + rising vanilla End/Witch accents for readability
            if ((i & 1) == 0) {
                double innerR = Math.max(0.3, r - 0.45);
                var coreP = client.particleEngine.createParticle(
                    WAVE_CORE, ring.x + dirX * innerR, groundY + 0.10, ring.z + dirZ * innerR,
                    dirX * 0.03, 0.015, dirZ * 0.03
                );
                if (coreP != null) {
                    coreP.setLifetime(4 + random.nextInt(2));
                }
            }
            if ((i % (decreased ? 4 : 3)) == 0) {
                level.addParticle(
                    ParticleTypes.WITCH,
                    px, groundY + 0.25 + random.nextDouble() * 0.35, pz,
                    dirX * 0.03, 0.05 + random.nextDouble() * 0.04, dirZ * 0.03
                );
            }
            if ((i % (decreased ? 8 : 5)) == 0) {
                level.addParticle(
                    ParticleTypes.REVERSE_PORTAL,
                    px, groundY + 0.22 + random.nextDouble() * 0.30, pz,
                    dirX * 0.05, 0.04, dirZ * 0.05
                );
            }
        }
    }

    private static void emitSecondaryBlockWave(Level level, RandomSource random, ActiveRing ring, boolean decreased) {
        double echoR = ring.radius * 0.55;
        if (echoR < 1.0 || ring.radius >= ring.maxRadius) {
            return;
        }
        int count = decreased ? 5 : 11;
        BlockState lastState = null;
        BlockParticleOption lastOption = null;
        for (int i = 0; i < count; i++) {
            double ang = random.nextDouble() * Math.PI * 2.0;
            double dirX = Math.cos(ang);
            double dirZ = Math.sin(ang);
            double px = ring.x + dirX * echoR;
            double pz = ring.z + dirZ * echoR;
            double groundY = sampleSurface(level, ring, px, pz);
            if (groundY == Double.NEGATIVE_INFINITY) {
                continue;
            }
            int bx = Mth.floor(px);
            int bz = Mth.floor(pz);
            BlockState surface = level.getBlockState(CURSOR.set(bx, Mth.floor(groundY - 0.001), bz));
            if (surface.isAir()) {
                surface = Blocks.STONE_BRICKS.defaultBlockState();
            }
            if (surface != lastState) {
                lastState = surface;
                lastOption = new BlockParticleOption(ParticleTypes.BLOCK, surface);
            }
            level.addParticle(
                lastOption,
                px, groundY + 0.12, pz,
                dirX * 0.08, 0.14 + random.nextDouble() * 0.07, dirZ * 0.08
            );
        }
    }

    private static double sampleSurface(Level level, ActiveRing ring, double px, double pz) {
        int bx = Mth.floor(px);
        int bz = Mth.floor(pz);
        long col = BlockPos.asLong(bx, 0, bz);
        double groundY = ring.surface.get(col);
        if (Double.isNaN(groundY)) {
            groundY = EndersentWaveSurface.find(level, bx, bz, ring.y, CURSOR);
            ring.surface.put(col, groundY);
        }
        return groundY;
    }

    private static final class ActiveRing {
        final double x;
        final double y;
        final double z;
        final float maxRadius;
        final float speedPerTick;
        final int entityId;
        final long startTick;
        final boolean rage;
        double radius;
        long age = Long.MIN_VALUE;
        final Long2DoubleOpenHashMap surface = new Long2DoubleOpenHashMap(64);

        ActiveRing(EndersentContent.ShockwavePayload payload, boolean rage) {
            this.x = payload.x();
            this.y = payload.y();
            this.z = payload.z();
            this.entityId = payload.entityId();
            this.startTick = payload.startTick();
            this.rage = rage;
            this.surface.defaultReturnValue(Double.NaN);
            this.maxRadius = payload.maxRadius();
            this.speedPerTick = payload.speedPerTick();
        }
    }
}
