package io.github.vanillaideas.client;

import io.github.vanillaideas.config.IdeasConfig;

import io.github.vanillaideas.moon.BloodMoon;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

public final class BloodMoonClient {
    private static final int WATER = 0xFF9C1826;
    private static final int RAIN = 0xFFDE4E57;
    private static final Predicate<BlockState> WATER_STATE = state -> state.getFluidState().is(FluidTags.WATER);
    private static final int WATER_SECTIONS_PER_TICK = 12;
    private static final Long2ObjectOpenHashMap<LevelChunk> WATER_WORLD_CHUNKS = new Long2ObjectOpenHashMap<>();
    private static final LongArrayFIFOQueue PENDING_WATER_SECTIONS = new LongArrayFIFOQueue();
    private static BloodMoon.VisualState visual = new BloodMoon.VisualState(false, 0, 0, 0);
    private static BloodMoon.VisualState palette = visual;
    private static ClientLevel level;
    private static ClientLevel trackedWaterLevel;
    private static float previous;
    private static float progress;
    private static float cachedRainTint;
    private static int cachedRainTarget = RAIN;
    private static volatile WaterTint waterTint = new WaterTint(0, WATER);

    private BloodMoonClient() {}

    public static void register() {
        ClientChunkEvents.CHUNK_LOAD.register((chunkLevel, chunk) -> {
            if (isOverworld(chunkLevel)) {
                trackWaterLevel(chunkLevel);
                WATER_WORLD_CHUNKS.put(chunk.getPos().pack(), chunk);
            }
        });
        ClientChunkEvents.CHUNK_UNLOAD.register((chunkLevel, chunk) -> {
            if (chunkLevel == trackedWaterLevel) {
                WATER_WORLD_CHUNKS.remove(chunk.getPos().pack(), chunk);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(BloodMoon.VisualState.TYPE, (payload, context) -> {
            visual = payload;
            if (payload.active()) {
                palette = payload;
            }
            updateWater(context.client());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((network, client) -> {
            visual = new BloodMoon.VisualState(false, 0, 0, 0);
            palette = visual;
            level = null;
            previous = progress = 0;
            cachedRainTint = 0F;
            cachedRainTarget = RAIN;
            waterTint = new WaterTint(0, WATER);
            trackWaterLevel(null);
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != level) {
                level = client.level;
                previous = progress = 0;
                trackWaterLevel(isOverworld(level) ? level : null);
                updateWater(client);
            }
            previous = progress;
            if (isOverworld(client.level) && visual.active()) {
                progress = Math.min(1, progress + 1 / 50F);
            } else {
                progress = Math.max(0, progress - 1 / 65F);
            }
            if (progress > 0F && IdeasConfig.client().moonVisuals) {
                float s = progress * progress * (3F - 2F * progress) * (float) IdeasConfig.client().moonIntensity;
                cachedRainTint = palette.rain() * s;
                cachedRainTarget = azure() ? 0xFF95C8E5 : RAIN;
            } else {
                cachedRainTint = 0F;
                cachedRainTarget = RAIN;
            }
            drainWaterSections(client);
        });
    }

    private static boolean isOverworld(ClientLevel level) {
        return level != null && level.dimension() == Level.OVERWORLD;
    }

    private static void updateWater(Minecraft client) {
        float strength = IdeasConfig.client().moonVisuals && visual.active() && isOverworld(client.level)
            ? visual.water() * (float) IdeasConfig.client().moonIntensity : 0;
        int color = azure() ? 0xFF59BFDA : WATER;
        var previousTint = waterTint;
        if (strength != previousTint.strength || color != previousTint.color && strength > 0) {
            waterTint = new WaterTint(strength, color);
            if (isOverworld(client.level) && client.level == trackedWaterLevel) {
                refreshWaterSections(client);
            }
        }
    }

    public static void refreshSettings(Minecraft client) {
        updateWater(client);
    }

    private static void trackWaterLevel(ClientLevel next) {
        if (trackedWaterLevel != next) {
            WATER_WORLD_CHUNKS.clear();
            PENDING_WATER_SECTIONS.clear();
            trackedWaterLevel = next;
        }
    }

    // Tint is baked into fluid vertices when shaders are off; stagger section dirtying across ticks to avoid 1% low spikes.
    private static void refreshWaterSections(Minecraft client) {
        PENDING_WATER_SECTIONS.clear();
        if (IrisBloodMoonState.isShaderPackActive()) {
            return;
        }
        for (var chunk : WATER_WORLD_CHUNKS.values()) {
            var sections = chunk.getSections();
            var pos = chunk.getPos();
            for (int i = 0; i < sections.length; i++) {
                var section = sections[i];
                if (section.hasFluid() && section.maybeHas(WATER_STATE)) {
                    PENDING_WATER_SECTIONS.enqueue(SectionPos.asLong(pos.x(), chunk.getSectionYFromSectionIndex(i), pos.z()));
                }
            }
        }
    }

    private static void drainWaterSections(Minecraft client) {
        if (PENDING_WATER_SECTIONS.isEmpty()) {
            return;
        }
        if (client.level != trackedWaterLevel || IrisBloodMoonState.isShaderPackActive()) {
            PENDING_WATER_SECTIONS.clear();
            return;
        }
        for (int i = 0; i < WATER_SECTIONS_PER_TICK && !PENDING_WATER_SECTIONS.isEmpty(); i++) {
            long packed = PENDING_WATER_SECTIONS.dequeueLong();
            client.levelExtractor.setSectionDirty(SectionPos.x(packed), SectionPos.y(packed), SectionPos.z(packed));
        }
    }

    public static float strength(float partialTick) {
        float fade = Mth.lerp(partialTick, previous, progress);
        return IdeasConfig.client().moonVisuals ? fade * fade * (3 - 2 * fade) * (float) IdeasConfig.client().moonIntensity : 0;
    }

    public static float lighting(float partialTick) {
        return strength(partialTick) * palette.lighting();
    }

    public static float waterFog(float partialTick) {
        return strength(partialTick) * palette.water();
    }

    public static boolean azure() {
        return palette.moon() == BloodMoon.Moon.AZURE_MOON;
    }

    public static boolean isVisuallyActive() {
        return (progress > 0F || previous > 0F) && IdeasConfig.client().moonVisuals;
    }

    public static boolean tintsWater() {
        return waterTint.strength > 0 && !IrisBloodMoonState.isShaderPackActive();
    }

    public static boolean tintsAnyParticles() {
        return waterTint.strength > 0 || (progress > 0 && IdeasConfig.client().moonVisuals);
    }

    public static int waterColor(int original) {
        var tint = waterTint;
        if (tint.strength == 0) {
            return original;
        }
        return ARGB.color(ARGB.alpha(original), ARGB.srgbLerp(tint.strength, ARGB.opaque(original), tint.color));
    }

    public static int rainColor(int original, float partialTick) {
        float tint = cachedRainTint;
        if (tint <= 0F) {
            return original;
        }
        return ARGB.color(ARGB.alpha(original), ARGB.srgbLerp(tint, ARGB.opaque(original), cachedRainTarget));
    }

    public interface RainParticle {
        boolean vanillaIdeas$isRain();
    }

    public interface MarkedRainParticle extends RainParticle {
        void vanillaIdeas$markRain();
    }

    public interface RainPreset {
        boolean vanillaIdeas$isRainPreset();
    }

    private record WaterTint(float strength, int color) {}
}
