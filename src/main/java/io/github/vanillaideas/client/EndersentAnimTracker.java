package io.github.vanillaideas.client;

import io.github.vanillaideas.endersent.EndersentEntity;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.util.Mth;

/**
 * Per-entity client pose memory for FPS-independent Animation Blending and smooth walk/eye transitions.
 * Pre-allocates fixed 60-float pose buffers per visible Endersent/illusion and prunes stale entries automatically.
 */
@Environment(EnvType.CLIENT)
public final class EndersentAnimTracker {
    public static final int BONE_COUNT = 10;
    public static final int FLOATS_PER_BONE = 6; // x, y, z, xRot, yRot, zRot
    public static final int POSE_ARRAY_LEN = BONE_COUNT * FLOATS_PER_BONE;

    private final Int2ObjectOpenHashMap<PoseEntry> entries = new Int2ObjectOpenHashMap<>();
    private int frameCounter;

    public PoseEntry getOrCreate(int entityId) {
        PoseEntry entry = entries.get(entityId);
        if (entry == null) {
            entry = new PoseEntry();
            entries.put(entityId, entry);
        }
        entry.lastSeenFrame = frameCounter;
        return entry;
    }

    public void tickCleanup() {
        frameCounter++;
        if (frameCounter % 120 == 0 && !entries.isEmpty()) {
            var it = entries.int2ObjectEntrySet().fastIterator();
            while (it.hasNext()) {
                var e = it.next();
                if (frameCounter - e.getValue().lastSeenFrame > 240) {
                    it.remove();
                }
            }
        }
    }

    public void clear() {
        entries.clear();
    }

    public void populateState(
        EndersentRenderState state,
        int entityId,
        int tickCount,
        float partialTicks,
        byte action,
        int seq,
        float rawWalkSpeed,
        boolean eyePurple
    ) {
        PoseEntry entry = getOrCreate(entityId);
        double nowTicks = tickCount + partialTicks;
        float dt = entry.initialized ? Math.clamp((float) (nowTicks - entry.lastTotalTicks), 0.0F, 2.0F) : 1.0F;
        entry.lastTotalTicks = nowTicks;

        if (!entry.initialized) {
            entry.initialized = true;
            entry.lastSeq = seq;
            entry.lastAction = action;
            entry.smoothedWalkSpeed = rawWalkSpeed;
            entry.purpleBlend = eyePurple ? 1.0F : 0.0F;
            entry.blendDuration = 0.0F;
            state.blendProgress = 1.0F;
        } else {
            // Silky asymmetric walk acceleration & deceleration independently of FPS
            double walkRate = rawWalkSpeed > entry.smoothedWalkSpeed ? 0.24 : 0.17;
            float walkAlpha = 1.0F - (float) Math.exp(-walkRate * dt);
            entry.smoothedWalkSpeed += (rawWalkSpeed - entry.smoothedWalkSpeed) * walkAlpha;

            // Smooth Green <-> Purple chest eye crossfade (~0.3s transition)
            float targetPurple = eyePurple ? 1.0F : 0.0F;
            float eyeAlpha = 1.0F - (float) Math.exp(-0.42 * dt);
            entry.purpleBlend += (targetPurple - entry.purpleBlend) * eyeAlpha;

            if (seq != entry.lastSeq) {
                System.arraycopy(entry.currentPose, 0, entry.snapshotPose, 0, POSE_ARRAY_LEN);
                entry.blendStartTicks = nowTicks;
                entry.blendDuration = computeBlendDuration(entry.lastAction, action);
                entry.lastSeq = seq;
                entry.lastAction = action;
            }

            if (entry.blendDuration <= 0.01F) {
                state.blendProgress = 1.0F;
            } else {
                state.blendProgress = Math.clamp((float) ((nowTicks - entry.blendStartTicks) / entry.blendDuration), 0.0F, 1.0F);
            }
        }

        float awakeningAlpha = 1.0F - (float) Math.exp(-0.15 * dt);
        entry.awakeningTint = Mth.lerp(awakeningAlpha, entry.awakeningTint, state.awakeningTint);
        entry.awakeningGlow = Mth.lerp(awakeningAlpha, entry.awakeningGlow, state.awakeningGlow);
        state.awakeningTint = entry.awakeningTint;
        state.awakeningGlow = entry.awakeningGlow;
        state.smoothedWalkSpeed = entry.smoothedWalkSpeed;
        state.snapshotPose = entry.snapshotPose;
        state.outputPose = entry.currentPose;

        // Compute chest eye intensity & color weights (Green pulse vs Counter Purple)
        float p = Math.clamp(entry.purpleBlend, 0.0F, 1.0F);
        float basePulse;
        if (action == EndersentEntity.ACTION_SHOCKWAVE_SLAM) {
            // Builds bright emerald energy during shockwave charge (never purple!)
            float charge = Math.clamp(state.actionAge / 22.0F, 0.0F, 1.0F);
            basePulse = 0.80F + 0.20F * charge;
        } else if (state.phase >= 3 && !eyePurple && !state.isIllusion) {
            // Unstable flickering emerald intensity in Rage Mode
            basePulse = 0.66F + 0.34F * Math.abs(Mth.sin(state.ageInTicks * 0.36F));
        } else {
            // Calm ancient breathing pulse on chest Eye
            basePulse = 0.78F + 0.22F * (0.5F + 0.5F * Mth.sin(state.ageInTicks * 0.085F));
        }

        float purpleBoost;
        if (action == EndersentEntity.ACTION_COUNTER_TRIGGER) {
            purpleBoost = 1.0F;
        } else if (action == EndersentEntity.ACTION_SHOCKWAVE_SLAM) {
            float charge = Math.clamp(state.actionAge / 21.0F, 0.0F, 1.0F);
            purpleBoost = 0.80F + 0.20F * charge;
        } else {
            purpleBoost = 0.85F + 0.15F * Mth.sin(state.ageInTicks * 0.25F);
        }
        state.greenEyeIntensity = (1.0F - p) * basePulse;
        state.purpleEyeIntensity = p * purpleBoost;
    }

    private static float computeBlendDuration(byte prevAction, byte nextAction) {
        if (nextAction == EndersentEntity.ACTION_COUNTER_TRIGGER) {
            return 2.0F;
        }
        if (nextAction == EndersentEntity.ACTION_TELEPORT_STRIKE) {
            return 2.2F;
        }
        if (nextAction == EndersentEntity.ACTION_COUNTER || prevAction == EndersentEntity.ACTION_COUNTER) {
            return 8.0F;
        }
        if (nextAction == EndersentEntity.ACTION_SHOCKWAVE_SLAM) {
            return 6.0F;
        }
        if (nextAction == EndersentEntity.ACTION_IDLE) {
            return 8.0F;
        }
        if (nextAction == EndersentEntity.ACTION_DYING || nextAction == EndersentEntity.ACTION_RAGE_ROAR || nextAction == EndersentEntity.ACTION_PHASE_ROAR) {
            return 6.0F;
        }
        return 4.5F;
    }

    public static final class PoseEntry {
        final float[] snapshotPose = new float[POSE_ARRAY_LEN];
        final float[] currentPose = new float[POSE_ARRAY_LEN];
        boolean initialized;
        int lastSeq = -1;
        byte lastAction = EndersentEntity.ACTION_IDLE;
        double lastTotalTicks;
        double blendStartTicks;
        float blendDuration;
        float smoothedWalkSpeed;
        float purpleBlend;
        float awakeningTint;
        float awakeningGlow;
        int lastSeenFrame;
    }
}
