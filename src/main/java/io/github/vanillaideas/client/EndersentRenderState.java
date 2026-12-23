package io.github.vanillaideas.client;

import io.github.vanillaideas.endersent.EndersentEntity;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jspecify.annotations.Nullable;

@Environment(EnvType.CLIENT)
public final class EndersentRenderState extends LivingEntityRenderState {
    public byte action = EndersentEntity.ACTION_IDLE;
    public float actionAge;
    public boolean eyePurple;
    public boolean inCombat;
    public byte phase = 1;
    public boolean isIllusion;
    public float awakeningTint;
    public float awakeningGlow;

    // Smoothed parameters & pose blending references (zero per-frame allocations)
    public float smoothedWalkSpeed;
    public float blendProgress = 1.0F;
    public float @Nullable [] snapshotPose;
    public float @Nullable [] outputPose;

    // Eye layer glow modulation (0..1)
    public float greenEyeIntensity = 1.0F;
    public float purpleEyeIntensity;
}
