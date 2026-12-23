package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.vanillaideas.weather.StarRain;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * Client renderer and ambient simulation for the End Star Rain weather event.
 * Renders three distinct tiers: distant End sky starflow, client-side ambient groundfall stars,
 * and bright Levethite-bearing meteors.
 */
public final class StarRainClient {
    private static final int SKY_STAR_COUNT = 220;
    private static final int AMBIENT_POOL_SIZE = 96;
    private static final int MAX_FALLING_STARS = 4;

    private static final SkyStar[] SKY = createSky();
    private static final AmbientStar[] AMBIENT = createAmbientPool();
    private static final List<StarRain.FallingStar> ACTIVE_FALLING = new ArrayList<>(MAX_FALLING_STARS);
    private static final RandomSource RANDOM = RandomSource.create();

    private static final DustParticleOptions AMBIENT_SPARK_WHITE = new DustParticleOptions(0xF0EEFF, 0.55F);
    private static final DustParticleOptions AMBIENT_SPARK_PURPLE = new DustParticleOptions(0xC99EFF, 0.60F);
    private static final DustParticleOptions LARGE_TRAIL_DUST = new DustParticleOptions(0xD8B4FF, 1.15F);

    private static ClientLevel level;
    private static long ends;
    private static long received;
    private static float ambientSpawnBudget;
    private static int ambientSoundCooldown;

    private StarRainClient() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(StarRain.Weather.TYPE, (weather, context) -> {
            level = context.client().level;
            ends = weather.ends();
            received = level == null ? 0 : level.getGameTime();
            resetVolatileState();
        });
        ClientPlayNetworking.registerGlobalReceiver(StarRain.FallingStar.TYPE, (star, context) -> {
            if (context.client().level != level) {
                return;
            }
            if (ACTIVE_FALLING.size() >= MAX_FALLING_STARS) {
                ACTIVE_FALLING.remove(0);
            }
            ACTIVE_FALLING.add(star);
        });
        ClientTickEvents.END_CLIENT_TICK.register(StarRainClient::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ends = 0;
            level = null;
            resetVolatileState();
        });
    }

    private static void resetVolatileState() {
        ACTIVE_FALLING.clear();
        ambientSpawnBudget = 0F;
        ambientSoundCooldown = 0;
        for (AmbientStar star : AMBIENT) {
            star.active = false;
        }
    }

    private static SkyStar[] createSky() {
        RandomSource random = RandomSource.create(827390L);
        SkyStar[] stars = new SkyStar[SKY_STAR_COUNT];
        for (int i = 0; i < stars.length; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            float elevation = 0.08F + random.nextFloat() * 0.84F;
            float horizontal = Mth.sqrt(1F - elevation * elevation);
            float x = (float) Math.cos(angle) * horizontal;
            float y = elevation;
            float z = (float) Math.sin(angle) * horizontal;

            // Slight radiant cohesion around high zenith + diagonal wind, keeping trails natural
            float dx = 0.24F + x * 0.14F + (random.nextFloat() - 0.5F) * 0.10F;
            float dy = -(0.88F + random.nextFloat() * 0.22F);
            float dz = -0.18F + z * 0.14F + (random.nextFloat() - 0.5F) * 0.10F;
            float invLen = 1F / Mth.sqrt(dx * dx + dy * dy + dz * dz);
            dx *= invLen;
            dy *= invLen;
            dz *= invLen;

            float depthScale = i % 3 == 0 ? 0.78F : 1.0F;
            int period = 48 + random.nextInt(98);
            float window = 0.66F + random.nextFloat() * 0.22F;
            float length = 0.07F + random.nextFloat() * 0.16F;
            float width = (depthScale < 1F ? 1.25F : 1.0F) + random.nextFloat() * 0.65F;
            int alpha = (depthScale < 1F ? 105 : 75) + random.nextInt(115);

            int paletteRoll = random.nextInt(10);
            int r;
            int g;
            int b;
            if (paletteRoll < 4) {
                r = 246;
                g = 247;
                b = 255;
            } else if (paletteRoll < 7) {
                r = 216;
                g = 228;
                b = 255;
            } else if (paletteRoll < 9) {
                r = 228;
                g = 212;
                b = 255;
            } else {
                r = 198;
                g = 156;
                b = 255;
            }

            stars[i] = new SkyStar(x, y, z, dx, dy, dz, random.nextFloat(), period, window,
                length, depthScale, width, alpha, r, g, b);
        }
        return stars;
    }

    private static AmbientStar[] createAmbientPool() {
        AmbientStar[] pool = new AmbientStar[AMBIENT_POOL_SIZE];
        for (int i = 0; i < pool.length; i++) {
            pool[i] = new AmbientStar();
        }
        return pool;
    }

    private static void tick(Minecraft client) {
        if (ends == 0 || level == null || level != client.level || level.dimension() != Level.END) {
            if (level != null || ends != 0 || !ACTIVE_FALLING.isEmpty() || ambientSoundCooldown > 0 || ambientSpawnBudget > 0F) {
                level = null;
                ends = 0;
                resetVolatileState();
            }
            return;
        }
        if (client.isPaused()) {
            return;
        }
        long now = level.getGameTime();
        if (now >= ends) {
            resetVolatileState();
            return;
        }

        if (ambientSoundCooldown > 0) {
            ambientSoundCooldown--;
        }

        Player player = client.player;
        ParticleStatus particleStatus = client.options.particles().get();

        // Advance active Levethite meteors: prune expired and emit flight particles
        for (int i = ACTIVE_FALLING.size() - 1; i >= 0; i--) {
            StarRain.FallingStar meteor = ACTIVE_FALLING.get(i);
            if (now >= meteor.when() + 12) {
                ACTIVE_FALLING.remove(i);
                continue;
            }
            if (now < meteor.when() && particleStatus != ParticleStatus.MINIMAL) {
                float rawRem = Math.clamp((float) (meteor.when() - now) / StarRain.FALL_TICKS, 0F, 1F);
                float easedRem = rawRem * (0.72F + rawRem * 0.28F);
                double mx = meteor.position().getX() + 0.5 - easedRem * 12.0;
                double my = meteor.position().getY() + 0.2 + easedRem * 34.0;
                double mz = meteor.position().getZ() + 0.5;
                if (particleStatus == ParticleStatus.ALL || (now & 1L) == 0L) {
                    level.addParticle(ParticleTypes.END_ROD, mx, my, mz,
                        (RANDOM.nextDouble() - 0.5) * 0.03, 0.04, (RANDOM.nextDouble() - 0.5) * 0.03);
                    level.addParticle(LARGE_TRAIL_DUST,
                        mx + (RANDOM.nextDouble() - 0.5) * 0.16,
                        my + (RANDOM.nextDouble() - 0.5) * 0.16,
                        mz + (RANDOM.nextDouble() - 0.5) * 0.16,
                        0.0, 0.01, 0.0);
                }
            }
        }

        if (player == null) {
            return;
        }

        // Advance existing ambient stars and handle ground impact
        int activeCount = 0;
        for (AmbientStar star : AMBIENT) {
            if (!star.active) {
                continue;
            }
            star.prevX = star.x;
            star.prevY = star.y;
            star.prevZ = star.z;
            star.x += star.vx;
            star.y += star.vy;
            star.z += star.vz;
            star.age++;

            // Near predicted ground: do 1 heightmap check so diagonal trajectories never clip canopies/walls
            if (star.y <= star.targetGroundY + 3.5) {
                int bx = Mth.floor(star.x);
                int bz = Mth.floor(star.z);
                if (level.hasChunk(bx >> 4, bz >> 4)) {
                    int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                    if (h > level.getMinY() && star.y <= h + 0.06) {
                        star.y = h + 0.06;
                        star.active = false;
                        onAmbientImpact(level, player, star.x, star.y, star.z, particleStatus);
                        continue;
                    }
                }
            }

            if (star.y <= star.targetGroundY || star.age >= star.maxAge) {
                star.active = false;
                if (star.hasSolidGround && star.y <= star.targetGroundY + 0.25) {
                    onAmbientImpact(level, player, star.x, star.targetGroundY, star.z, particleStatus);
                }
                continue;
            }
            activeCount++;
        }

        float fade = smooth((float) (now - received) / 55F) * smooth((float) (ends - now) / 55F);
        if (fade <= 0.05F) {
            return;
        }

        int maxPool;
        float spawnsPerTick;
        if (particleStatus == ParticleStatus.ALL) {
            maxPool = AMBIENT_POOL_SIZE;
            spawnsPerTick = 2.4F * fade;
        } else if (particleStatus == ParticleStatus.DECREASED) {
            maxPool = AMBIENT_POOL_SIZE / 2;
            spawnsPerTick = 1.15F * fade;
        } else {
            maxPool = 16;
            spawnsPerTick = 0.35F * fade;
        }

        ambientSpawnBudget = Math.min(ambientSpawnBudget + spawnsPerTick, 6F);
        int toSpawn = (int) ambientSpawnBudget;
        if (toSpawn <= 0 || activeCount >= maxPool) {
            return;
        }

        int slotSearch = 0;
        for (int s = 0; s < toSpawn && activeCount < maxPool; s++) {
            AmbientStar free = null;
            while (slotSearch < AMBIENT.length) {
                if (!AMBIENT[slotSearch].active) {
                    free = AMBIENT[slotSearch];
                    slotSearch++;
                    break;
                }
                slotSearch++;
            }
            if (free == null) {
                break;
            }
            if (trySpawnAmbientStar(level, player, free)) {
                activeCount++;
                ambientSpawnBudget -= 1F;
            }
        }
    }

    private static boolean trySpawnAmbientStar(ClientLevel current, Player player, AmbientStar star) {
        double angle = RANDOM.nextDouble() * Math.PI * 2.0;
        double distance = 3.0 + RANDOM.nextDouble() * 23.0;
        double sx = player.getX() + Math.cos(angle) * distance;
        double sz = player.getZ() + Math.sin(angle) * distance;
        int bx = Mth.floor(sx);
        int bz = Mth.floor(sz);
        if (!current.hasChunk(bx >> 4, bz >> 4)) {
            return false;
        }

        int skyHeight = current.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        float vx = 0.11F + RANDOM.nextFloat() * 0.09F;
        float vy = -(0.62F + RANDOM.nextFloat() * 0.34F);
        float vz = -0.04F + RANDOM.nextFloat() * 0.08F;

        double spawnY;
        double targetGroundY;
        boolean hasSolidGround;
        if (skyHeight <= current.getMinY()) {
            spawnY = player.getY() + 14.0 + RANDOM.nextDouble() * 12.0;
            targetGroundY = Math.max(current.getMinY() - 8.0, player.getY() - 24.0);
            hasSolidGround = false;
        } else {
            // Spawn strictly above open-sky surface so enclosed rooms/canopies are never entered
            spawnY = Math.max(skyHeight + 9.0, player.getY() + 13.0) + RANDOM.nextDouble() * 10.0;
            int estX = Mth.floor(sx + vx * 22F);
            int estZ = Mth.floor(sz + vz * 22F);
            int landingHeight = current.hasChunk(estX >> 4, estZ >> 4)
                ? current.getHeight(Heightmap.Types.MOTION_BLOCKING, estX, estZ)
                : skyHeight;
            int ground = landingHeight > current.getMinY() ? landingHeight : skyHeight;
            targetGroundY = ground + 0.05;
            hasSolidGround = true;
            if (spawnY - targetGroundY < 4.5) {
                return false;
            }
        }

        star.active = true;
        star.x = sx;
        star.y = spawnY;
        star.z = sz;
        star.prevX = sx;
        star.prevY = spawnY;
        star.prevZ = sz;
        star.vx = vx;
        star.vy = vy;
        star.vz = vz;
        float speedInv = 1F / Mth.sqrt(vx * vx + vy * vy + vz * vz);
        star.dx = vx * speedInv;
        star.dy = vy * speedInv;
        star.dz = vz * speedInv;
        star.targetGroundY = targetGroundY;
        star.hasSolidGround = hasSolidGround;
        star.length = 1.35F + RANDOM.nextFloat() * 1.25F;
        star.width = 1.15F + RANDOM.nextFloat() * 0.50F;
        star.maxAlpha = 145 + RANDOM.nextInt(80);
        star.age = 0;
        star.maxAge = 44 + RANDOM.nextInt(16);

        int roll = RANDOM.nextInt(4);
        if (roll == 0) {
            star.r = 248;
            star.g = 249;
            star.b = 255;
        } else if (roll == 1) {
            star.r = 216;
            star.g = 230;
            star.b = 255;
        } else if (roll == 2) {
            star.r = 230;
            star.g = 212;
            star.b = 255;
        } else {
            star.r = 205;
            star.g = 172;
            star.b = 255;
        }
        return true;
    }

    private static void onAmbientImpact(ClientLevel current, Player player, double x, double y, double z, ParticleStatus status) {
        double distSq = player.distanceToSqr(x, y, z);
        if (status != ParticleStatus.MINIMAL && distSq <= 22.0 * 22.0) {
            int sparks = status == ParticleStatus.ALL ? 3 : 2;
            for (int i = 0; i < sparks; i++) {
                DustParticleOptions spark = (i & 1) == 0 ? AMBIENT_SPARK_WHITE : AMBIENT_SPARK_PURPLE;
                current.addParticle(spark,
                    x + (RANDOM.nextDouble() - 0.5) * 0.25,
                    y + 0.04,
                    z + (RANDOM.nextDouble() - 0.5) * 0.25,
                    (RANDOM.nextDouble() - 0.5) * 0.07,
                    0.04 + RANDOM.nextDouble() * 0.05,
                    (RANDOM.nextDouble() - 0.5) * 0.07);
            }
            if (status == ParticleStatus.ALL && RANDOM.nextFloat() < 0.30F) {
                current.addParticle(ParticleTypes.END_ROD, x, y + 0.06, z,
                    (RANDOM.nextDouble() - 0.5) * 0.03,
                    0.04 + RANDOM.nextDouble() * 0.04,
                    (RANDOM.nextDouble() - 0.5) * 0.03);
            }
        }

        // Delicate Ice-Caves-inspired crystal chime + soft icy crackle with strict cooldown
        if (ambientSoundCooldown <= 0 && distSq <= 18.0 * 18.0) {
            ambientSoundCooldown = RANDOM.nextIntBetweenInclusive(11, 22);
            float chimeVol = 0.10F + RANDOM.nextFloat() * 0.07F;
            float chimePitch = 1.42F + RANDOM.nextFloat() * 0.46F;
            current.playLocalSound(x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, chimeVol, chimePitch, false);
            if (RANDOM.nextFloat() < 0.55F) {
                float iceVol = 0.05F + RANDOM.nextFloat() * 0.04F;
                float icePitch = 1.55F + RANDOM.nextFloat() * 0.40F;
                SoundEvents.SMALL_AMETHYST_BUD.breakSound().ifPresent(s ->
                    current.playLocalSound(x, y, z, s.value(), SoundSource.AMBIENT, iceVol, icePitch, false));
            }
        }
    }

    public static boolean isActive() {
        return ends != 0 && level != null;
    }

    public static void submit(PoseStack pose, LevelRenderState state, SubmitNodeCollector collector) {
        Minecraft client = Minecraft.getInstance();
        if (ends == 0 || level == null || level != client.level || level.dimension() != Level.END) return;
        long now = level.getGameTime();
        if (now >= ends) return;

        float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double time = now + (double) partial;
        float fade = smooth((float) (time - received) / 55F) * smooth((float) (ends - time) / 55F);

        boolean hasActiveFalling = false;
        for (int i = 0; i < ACTIVE_FALLING.size(); i++) {
            if (time < ACTIVE_FALLING.get(i).when() + 10) {
                hasActiveFalling = true;
                break;
            }
        }
        if (fade == 0F && !hasActiveFalling) return;

        ParticleStatus particleStatus = client.options.particles().get();
        int skyLimit = particleStatus == ParticleStatus.ALL ? SKY.length
            : (particleStatus == ParticleStatus.DECREASED ? SKY.length * 55 / 100 : SKY.length / 4);

        float radius = Math.min(125F, client.options.getEffectiveRenderDistance() * 11F);
        var camera = state.cameraRenderState.pos;

        collector.submitCustomGeometry(pose, RenderTypes.linesTranslucentNoDepthWrite(), (matrix, vertices) -> {
            // 1. Distant starry sky streaks (2 depth layers)
            if (fade > 0F) {
                for (int i = 0; i < skyLimit; i++) {
                    SkyStar star = SKY[i];
                    double phase = time / star.period + star.offset;
                    float progress = (float) (phase - Math.floor(phase));
                    if (progress >= star.window) continue;

                    float glow = smooth(progress / 0.16F) * smooth((star.window - progress) / 0.28F);
                    int alpha = Math.round(star.alpha * glow * fade);
                    if (alpha <= 2) continue;

                    float rLayer = radius * star.depthScale;
                    float drift = (progress - star.window * 0.5F) * rLayer * 0.36F;
                    float x = star.x * rLayer + star.dx * drift;
                    float y = star.y * rLayer + star.dy * drift;
                    float z = star.z * rLayer + star.dz * drift;

                    trail(matrix, vertices, x, y, z, star.dx, star.dy, star.dz,
                        star.length * rLayer, alpha, star.width, star.r, star.g, star.b);
                }

                // 2. Client-side ambient groundfall stars around the player
                for (AmbientStar star : AMBIENT) {
                    if (!star.active) continue;
                    float x = (float) (Mth.lerp(partial, star.prevX, star.x) - camera.x);
                    float y = (float) (Mth.lerp(partial, star.prevY, star.y) - camera.y);
                    float z = (float) (Mth.lerp(partial, star.prevZ, star.z) - camera.z);

                    float lifeFade = smooth((star.age + partial) / 4F)
                        * smooth((star.maxAge - (star.age + partial)) / 6F);
                    float distAboveGround = (float) (star.y - star.targetGroundY);
                    if (star.hasSolidGround && distAboveGround < 2F) {
                        lifeFade *= smooth(distAboveGround / 2F);
                    }
                    int alpha = Math.round(star.maxAlpha * lifeFade * fade);
                    if (alpha <= 2) continue;

                    trail(matrix, vertices, x, y, z, star.dx, star.dy, star.dz,
                        star.length, alpha, star.width, star.r, star.g, star.b);
                }
            }

            // 3. Large Levethite-bearing falling stars (double halo/core trail + star spark + landing burst)
            for (int i = 0; i < ACTIVE_FALLING.size(); i++) {
                StarRain.FallingStar meteor = ACTIVE_FALLING.get(i);
                if (time >= meteor.when() + 10) continue;

                if (time < meteor.when()) {
                    float rawRem = Math.clamp((float) (meteor.when() - time) / StarRain.FALL_TICKS, 0F, 1F);
                    float opacity = smooth((1F - rawRem) / 0.18F);
                    float easedRem = rawRem * (0.72F + rawRem * 0.28F);

                    float x = (float) (meteor.position().getX() + 0.5 - camera.x) - easedRem * 12F;
                    float y = (float) (meteor.position().getY() + 0.2 - camera.y) + easedRem * 34F;
                    float z = (float) (meteor.position().getZ() + 0.5 - camera.z);

                    // Unit direction matching tangent (-12/36, +34/36, 0) inverted for forward fall
                    float dx = 0.3328F;
                    float dy = -0.9430F;
                    float len = 10.5F * (0.30F + 0.70F * opacity);

                    // Soft violet outer glow + bright silver-white core
                    trail(matrix, vertices, x, y, z, dx, dy, 0F, len, Math.round(135F * opacity), 4.4F, 198, 146, 255);
                    trail(matrix, vertices, x, y, z, dx, dy, 0F, len * 0.72F, Math.round(245F * opacity), 2.0F, 248, 248, 255);

                    // Crisp 3D crystal cross at head
                    int headAlpha = Math.round(250F * opacity);
                    sparkCross(matrix, vertices, x, y, z, 0.42F, headAlpha);
                } else {
                    float impactProgress = (float) ((time - meteor.when()) / 10.0);
                    float alphaScale = 1F - smooth(impactProgress);
                    int alpha = Math.round(220F * alphaScale);
                    if (alpha <= 2) continue;

                    float ix = (float) (meteor.position().getX() + 0.5 - camera.x);
                    float iy = (float) (meteor.position().getY() + 0.18 - camera.y);
                    float iz = (float) (meteor.position().getZ() + 0.5 - camera.z);
                    float radiusBurst = 0.5F + impactProgress * 2.4F;
                    for (int r = 0; r < 6; r++) {
                        float a = r * ((float) Math.PI / 3F) + impactProgress * 0.4F;
                        float rx = Mth.cos(a);
                        float rz = Mth.sin(a);
                        line(matrix, vertices,
                            ix + rx * (radiusBurst * 0.25F), iy, iz + rz * (radiusBurst * 0.25F),
                            ix + rx * radiusBurst, iy + 0.35F + impactProgress * 0.9F, iz + rz * radiusBurst,
                            rx * 0.7F, 0.7F, rz * 0.7F,
                            alpha, 2.4F, 232, 206, 255);
                    }
                }
            }
        });
    }

    private static float smooth(float fraction) {
        float t = Math.clamp(fraction, 0F, 1F);
        return t * t * (3F - 2F * t);
    }

    private static void trail(PoseStack.Pose matrix, VertexConsumer vertices, float x, float y, float z,
                              float dx, float dy, float dz, float length, int alpha, float width,
                              int r, int g, int b) {
        if (alpha <= 2) return;
        float tailX = x - dx * length;
        float tailY = y - dy * length;
        float tailZ = z - dz * length;
        line(matrix, vertices, tailX, tailY, tailZ, x, y, z, dx, dy, dz,
            0, alpha, width, r, g, b);

        float tipX = x - dx * 0.55F;
        float tipY = y - dy * 0.55F;
        float tipZ = z - dz * 0.55F;
        float headX = x + dx * 0.14F;
        float headY = y + dy * 0.14F;
        float headZ = z + dz * 0.14F;
        int brightR = Math.min(255, r + 24);
        int brightG = Math.min(255, g + 24);
        int brightAlpha = Math.min(255, Math.round(alpha * 1.25F));
        line(matrix, vertices, tipX, tipY, tipZ, headX, headY, headZ, dx, dy, dz,
            alpha, brightAlpha, width + 0.55F, brightR, brightG, Math.min(255, b + 8));
    }

    private static void sparkCross(PoseStack.Pose matrix, VertexConsumer vertices, float x, float y, float z,
                                   float s, int alpha) {
        line(matrix, vertices, x - s, y, z, x + s, y, z, 1F, 0F, 0F, alpha, 2.2F, 255, 252, 255);
        line(matrix, vertices, x, y - s, z, x, y + s, z, 0F, 1F, 0F, alpha, 2.2F, 255, 252, 255);
        line(matrix, vertices, x, y, z - s, x, y, z + s, 0F, 0F, 1F, alpha, 2.2F, 255, 252, 255);
    }

    private static void line(PoseStack.Pose matrix, VertexConsumer vertices,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float nx, float ny, float nz, int alpha, float width, int r, int g, int b) {
        line(matrix, vertices, x1, y1, z1, x2, y2, z2, nx, ny, nz, alpha, alpha, width, r, g, b);
    }

    private static void line(PoseStack.Pose matrix, VertexConsumer vertices,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float nx, float ny, float nz, int alpha1, int alpha2, float width, int r, int g, int b) {
        vertices.addVertex(matrix, x1, y1, z1).setColor(r, g, b, alpha1).setNormal(matrix, nx, ny, nz).setLineWidth(width);
        vertices.addVertex(matrix, x2, y2, z2).setColor(r, g, b, alpha2).setNormal(matrix, nx, ny, nz).setLineWidth(width);
    }

    private record SkyStar(
        float x, float y, float z,
        float dx, float dy, float dz,
        float offset, int period, float window,
        float length, float depthScale, float width,
        int alpha, int r, int g, int b
    ) {}

    private static final class AmbientStar {
        boolean active;
        double x, y, z;
        double prevX, prevY, prevZ;
        float vx, vy, vz;
        float dx, dy, dz;
        double targetGroundY;
        boolean hasSolidGround;
        float length, width;
        int r, g, b, maxAlpha;
        int age, maxAge;
    }
}
