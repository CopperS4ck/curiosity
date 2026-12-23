package io.github.vanillaideas.client;

import io.github.vanillaideas.endersent.EndersentEntity;
import io.github.vanillaideas.endersent.EndersentBalance;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Custom jointed Endersent model matching the Minecraft Dungeons silhouette and glTF proportions
 * (~4.39 blocks tall after renderer scale). Implements multi-layer procedural animation with
 * Snapshot Pose Blending, multi-variant breathing/weight-shift idles, inertia-driven walking,
 * 6-stage weighted combat strikes, jumpable Shockwave slam, and poised Counter stance.
 */
@Environment(EnvType.CLIENT)
public final class EndersentModel extends EntityModel<EndersentRenderState> {
    private static final float BASE_BODY_PITCH = 0.28F;
    private static final float BASE_HEAD_PITCH = -0.20F;
    private static final float BASE_ARM_PITCH = -0.22F;
    private static final float BASE_FOREARM_PITCH = -0.22F;
    private static final float ARM_LENGTH = 37.0F;
    private static final float ELBOW_Y = 34.0F;
    private static final float FIST_START_Y = 26.0F;
    private static final float GROUND_Y = 24.0F;
    private final Matrix4f contactTransform = new Matrix4f();

    private final ModelPart lowerBody;
    private final ModelPart rightLeg;
    private final ModelPart leftLeg;
    private final ModelPart body;
    private final ModelPart head;
    private final ModelPart jaw;
    private final ModelPart rightArm;
    private final ModelPart rightForearm;
    private final ModelPart leftArm;
    private final ModelPart leftForearm;

    public EndersentModel(ModelPart root) {
        super(root);
        this.lowerBody = root.getChild("lower_body");
        this.rightLeg = lowerBody.getChild("right_leg");
        this.leftLeg = lowerBody.getChild("left_leg");
        this.body = root.getChild("body");
        this.head = body.getChild("head");
        this.jaw = head.getChild("jaw");
        this.rightArm = body.getChild("right_arm");
        this.rightForearm = rightArm.getChild("right_forearm");
        this.leftArm = body.getChild("left_arm");
        this.leftForearm = leftArm.getChild("left_forearm");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition lowerBody = root.addOrReplaceChild("lower_body", CubeListBuilder.create(), PartPose.offset(0.0F, -37.0F, 0.0F));
        lowerBody.addOrReplaceChild(
            "right_leg",
            CubeListBuilder.create().texOffs(30, 38).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 61.0F, 4.0F),
            PartPose.offset(-3.0F, 0.0F, 0.0F)
        );
        lowerBody.addOrReplaceChild(
            "left_leg",
            CubeListBuilder.create().texOffs(30, 38).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, 61.0F, 4.0F),
            PartPose.offset(3.0F, 0.0F, 0.0F)
        );

        PartDefinition body = root.addOrReplaceChild(
            "body",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-7.0F, -29.0F, -4.0F, 14.0F, 29.0F, 8.0F)
                .texOffs(44, 26).addBox(-4.5F, -20.0F, -4.55F, 9.0F, 9.0F, 1.0F),
            PartPose.offsetAndRotation(0.0F, -37.0F, 0.0F, BASE_BODY_PITCH, 0.0F, 0.0F)
        );

        PartDefinition head = body.addOrReplaceChild(
            "head",
            CubeListBuilder.create().texOffs(44, 0).addBox(-4.5F, -10.0F, -3.5F, 9.0F, 10.0F, 6.0F),
            PartPose.offsetAndRotation(0.0F, -28.0F, -3.0F, BASE_HEAD_PITCH, 0.0F, 0.0F)
        );
        head.addOrReplaceChild(
            "jaw",
            CubeListBuilder.create()
                .texOffs(44, 16).addBox(-4.2F, 0.0F, -3.3F, 8.4F, 4.0F, 5.6F)
                // Side jaw bridges so the head never floats when the mouth opens (like vanilla Enderman)
                .texOffs(44, 16).addBox(-4.2F, -4.5F, -1.2F, 1.2F, 4.5F, 2.6F)
                .texOffs(44, 16).addBox(3.0F, -4.5F, -1.2F, 1.2F, 4.5F, 2.6F),
            PartPose.offset(0.0F, -2.5F, 0.0F)
        );

        PartDefinition rightArm = body.addOrReplaceChild(
            "right_arm",
            CubeListBuilder.create().texOffs(96, 40).addBox(-2.0F, 0.0F, -2.0F, 4.0F, ARM_LENGTH, 4.0F),
            PartPose.offsetAndRotation(-8.5F, -26.0F, 0.0F, BASE_ARM_PITCH, 0.0F, 0.08F)
        );
        rightArm.addOrReplaceChild(
            "right_forearm",
            CubeListBuilder.create()
                .texOffs(0, 38).addBox(-2.02F, 0.0F, -2.02F, 4.04F, ARM_LENGTH, 4.04F)
                .texOffs(60, 80).addBox(-4.0F, FIST_START_Y, -10.0F, 8.0F, 11.0F, 20.0F),
            PartPose.offsetAndRotation(0.0F, ELBOW_Y, 0.0F, BASE_FOREARM_PITCH, 0.0F, 0.0F)
        );

        PartDefinition leftArm = body.addOrReplaceChild(
            "left_arm",
            CubeListBuilder.create().texOffs(96, 40).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, ARM_LENGTH, 4.0F),
            PartPose.offsetAndRotation(8.5F, -26.0F, 0.0F, BASE_ARM_PITCH, 0.0F, -0.08F)
        );
        leftArm.addOrReplaceChild(
            "left_forearm",
            CubeListBuilder.create()
                .texOffs(0, 38).mirror().addBox(-2.02F, 0.0F, -2.02F, 4.04F, ARM_LENGTH, 4.04F)
                .texOffs(60, 80).mirror().addBox(-4.0F, FIST_START_Y, -10.0F, 8.0F, 11.0F, 20.0F),
            PartPose.offsetAndRotation(0.0F, ELBOW_Y, 0.0F, BASE_FOREARM_PITCH, 0.0F, 0.0F)
        );

        return LayerDefinition.create(mesh, 128, 128);
    }

    @Override
    public void setupAnim(EndersentRenderState state) {
        super.setupAnim(state);
        resetToBindPose();

        float time = state.ageInTicks;
        float walkSpeed = Math.clamp(state.smoothedWalkSpeed, 0.0F, 1.0F);
        float walkPos = state.walkAnimationPos;
        boolean rage = state.phase >= 3;

        // 1. Living breathing & multi-variant idle posture (runs gently underneath walk/combat)
        applyBreathingAndIdleVariants(state, time, walkSpeed, rage);

        // 2. Natural head tracking damped during full-body sweeps/roars
        float lookWeight = switch (state.action) {
            case EndersentEntity.ACTION_DYING, EndersentEntity.ACTION_RAGE_ROAR, EndersentEntity.ACTION_PHASE_ROAR -> 0.15F;
            case EndersentEntity.ACTION_ATTACK_SWEEP, EndersentEntity.ACTION_SLAM_BOTH, EndersentEntity.ACTION_SHOCKWAVE_SLAM -> 0.45F;
            default -> 1.0F;
        };
        head.yRot += state.yRot * Mth.DEG_TO_RAD * 0.82F * lookWeight;
        head.xRot += state.xRot * Mth.DEG_TO_RAD * 0.72F * lookWeight;

        // 3. Inertia-driven walk cycle synced cleanly to stride distance (damped during active attacks for crisp impact)
        if (walkSpeed > 0.015F && state.action != EndersentEntity.ACTION_DYING) {
            float combatWalkScale = state.action == EndersentEntity.ACTION_IDLE ? 1.0F : 0.28F;
            applyHeavyWalkCycle(walkPos, walkSpeed * combatWalkScale, rage);
        }

        // 4. Hurt flinch reaction
        if (state.hasRedOverlay && state.action != EndersentEntity.ACTION_DYING) {
            body.xRot -= 0.10F;
            head.xRot -= 0.14F;
            jaw.y += 1.0F;
            jaw.xRot += 0.12F;
        }

        // 4.5. Vanilla Enderman-style aggressive open jaw at <= 25% HP (phase >= 3)
        if (rage && state.action != EndersentEntity.ACTION_DYING) {
            jaw.y += 3.2F;
            jaw.xRot += 0.12F;
            head.x += Mth.sin(time * 2.1F) * 0.25F;
            head.z += Mth.cos(time * 1.9F) * 0.25F;
        }

        // 5. Illusion subtle ethereal instability
        if (state.isIllusion) {
            body.zRot += Mth.sin(time * 0.85F) * 0.035F;
            head.yRot += Mth.cos(time * 0.65F) * 0.045F;
        }

        // 6. Active 6-stage FSM combat/roar/shockwave/counter/death animation
        float age = state.actionAge;
        switch (state.action) {
            case EndersentEntity.ACTION_IDLE_SMASH -> animateDualSlam(age, 13.0F, 26.0F, 0.52F);
            case EndersentEntity.ACTION_INTRO_ROAR -> animateRoar(age, 28.0F, 1.0F, -1.0F);
            case EndersentEntity.ACTION_PHASE_ROAR -> animateRoar(age, 28.0F, 1.08F, 15.0F);
            case EndersentEntity.ACTION_RAGE_ROAR -> animateRoar(age, 38.0F, 1.38F, 18.0F);
            case EndersentEntity.ACTION_ATTACK_RIGHT -> animateSixStageSingleStrike(age, true, rage);
            case EndersentEntity.ACTION_ATTACK_LEFT -> animateSixStageSingleStrike(age, false, rage);
            case EndersentEntity.ACTION_ATTACK_SWEEP -> animateSixStageSweep(age, rage);
            case EndersentEntity.ACTION_ATTACK_OVERHEAD -> animateSixStageOverhead(age, rage);
            case EndersentEntity.ACTION_SLAM_BOTH -> animateDualSlam(age, EndersentBalance.dualSlamImpact(rage), rage ? 24.0F : 28.0F, 1.0F);
            case EndersentEntity.ACTION_SHOCKWAVE_SLAM -> animateShockwaveSlam(age, rage);
            case EndersentEntity.ACTION_FEINT -> animateFeint(age);
            case EndersentEntity.ACTION_TELEPORT_STRIKE -> animateTeleportStrike(age, rage);
            case EndersentEntity.ACTION_COUNTER -> animateCounterStance(age);
            case EndersentEntity.ACTION_COUNTER_TRIGGER -> animateCounterTrigger(age);
            case EndersentEntity.ACTION_DYING -> animateDying(age);
            default -> {}
        }

        // 7. Snapshot Pose Blending for zero abrupt pops across state transitions
        if (state.blendProgress < 1.0F && state.snapshotPose != null) {
            float alpha = smooth(state.blendProgress);
            blendAllBonesFromSnapshot(state.snapshotPose, alpha);
        }

        switch (state.action) {
            case EndersentEntity.ACTION_IDLE_SMASH -> plantFists(age, 13.0F);
            case EndersentEntity.ACTION_PHASE_ROAR -> plantFists(age, 15.0F);
            case EndersentEntity.ACTION_RAGE_ROAR -> plantFists(age, 18.0F);
            case EndersentEntity.ACTION_SLAM_BOTH -> plantFists(age, EndersentBalance.dualSlamImpact(rage));
            case EndersentEntity.ACTION_SHOCKWAVE_SLAM -> plantFists(age,
                rage ? EndersentBalance.SHOCKWAVE_WINDUP_RAGE_TICKS : EndersentBalance.SHOCKWAVE_WINDUP_NORMAL_TICKS);
            default -> {}
        }

        // 8. Capture live final blended pose for seamless next-frame transitions
        if (state.outputPose != null) {
            writeAllBonesToPose(state.outputPose);
        }
    }

    private void applyBreathingAndIdleVariants(EndersentRenderState state, float time, float walkSpeed, boolean rage) {
        float breathFreq = rage ? 0.145F : 0.082F;
        float breathAmp = rage ? 1.35F : 1.0F;
        float breath = Mth.sin(time * breathFreq) * breathAmp;
        float breathLag = Mth.sin(time * breathFreq - 0.55F) * breathAmp;

        float stancePitch = state.inCombat ? -0.05F : 0.05F;
        body.xRot += stancePitch + breath * 0.032F;
        body.y += breath * 0.25F;
        head.xRot -= stancePitch * 0.65F + breath * 0.022F;

        // Shoulders & heavy arms follow chest breathing with inertial lag
        rightArm.y += breath * 0.35F;
        leftArm.y += breath * 0.35F;
        rightArm.zRot += breath * 0.028F;
        leftArm.zRot -= breath * 0.028F;
        rightForearm.xRot += breathLag * 0.032F;
        leftForearm.xRot += breathLag * 0.032F;

        if (rage) {
            // Subtle volatile muscle tension in Rage Mode
            float quiver = Mth.sin(time * 0.85F) * 0.018F;
            rightForearm.zRot += quiver;
            leftForearm.zRot -= quiver;
        }

        // Standing still idle sub-variants (fade smoothly out as walking begins)
        float standWeight = (1.0F - walkSpeed) * (state.action == EndersentEntity.ACTION_IDLE ? 1.0F : 0.25F);
        if (standWeight <= 0.02F) {
            return;
        }

        // Variant A: Slow ancient lateral weight shift from leg to leg
        float shiftWave = Mth.sin(time * 0.034F);
        float shift = shiftWave * standWeight;
        lowerBody.zRot += shift * 0.028F;
        lowerBody.x += shift * 0.45F;
        body.x += shift * 0.45F;
        body.zRot += shift * 0.022F;
        rightLeg.zRot -= shift * 0.026F;
        leftLeg.zRot -= shift * 0.026F;
        rightLeg.xRot += Math.max(0.0F, shift) * 0.04F;
        leftLeg.xRot += Math.max(0.0F, -shift) * 0.04F;

        // Variant B: Periodic curious/menacing head tilt & gaze scan (~once every 120 ticks)
        float tiltCycle = (time % 140.0F) / 140.0F;
        float tiltEnvelope = bellWindow(tiltCycle, 0.18F, 0.52F);
        if (tiltEnvelope > 0.005F) {
            float dir = ((int) (time / 140.0F) % 2 == 0) ? 1.0F : -1.0F;
            head.zRot += dir * 0.13F * tiltEnvelope * standWeight;
            head.yRot += dir * 0.14F * tiltEnvelope * standWeight;
            head.xRot -= 0.05F * tiltEnvelope * standWeight;
        }

        // Variant C: Signature MCD Idle gesture — slowly raises one heavy bent arm before its face, then lowers it
        float liftCycle = (time % 165.0F) / 165.0F;
        float liftEnv = smoothBellWindow(liftCycle, 0.56F, 0.92F);
        if (liftEnv > 0.005F) {
            boolean useRight = ((int) (time / 165.0F) % 2) == 0;
            ModelPart liftArm = useRight ? rightArm : leftArm;
            ModelPart liftForearm = useRight ? rightForearm : leftForearm;
            float s = useRight ? 1.0F : -1.0F;
            // Suppress the idle gesture before it can stack with the walking pendulum.
            float resting = 1.0F - smooth(walkSpeed / 0.32F);
            float w = liftEnv * resting * (state.action == EndersentEntity.ACTION_IDLE ? 1F : 0F);
            body.xRot += 0.10F * w;
            body.yRot -= s * 0.11F * w;
            head.yRot += s * 0.14F * w;
            head.xRot += 0.08F * w;
            liftArm.xRot -= 0.49F * w;
            liftArm.zRot += s * 0.16F * w;
            liftForearm.xRot -= 0.58F * w;
            jaw.y += 0.85F * w;
            jaw.xRot += 0.08F * w;
        }
    }

    /**
     * Minecraft Dungeons authentic heavy loping walk cycle (MCD_Endersent_Walk.gif):
     * deep hunched posture, long authoritative strides, broad sweeping double-pendulum arms
     * extending past the legs, natural hip roll, and counter-rotating shoulders.
     */
    private void applyHeavyWalkCycle(float walkPos, float walkSpeed, boolean rage) {
        // Slower, grander stride frequency matching MCD's 2.9s heavy loping gait
        float stride = walkPos * 0.44F;
        float sinS = Mth.sin(stride);
        float cosS = Mth.cos(stride);
        float legAmp = (rage ? 0.54F : 0.48F) * walkSpeed;

        // Legs: broad alternating steps with soft knee-carry lift
        rightLeg.xRot += sinS * legAmp;
        leftLeg.xRot -= sinS * legAmp;

        // Weight transfer: C2-smooth double-frequency drop (no sharp abs() kinks) & lateral hip sway
        float strideSq = sinS * sinS;
        float cosSq = cosS * cosS;
        float weightDrop = (1.0F - strideSq) * 2.3F * walkSpeed;
        float hipRoll = sinS * 0.065F * walkSpeed;
        float hipYaw = cosS * 0.082F * walkSpeed;

        lowerBody.y += weightDrop;
        lowerBody.zRot += hipRoll;
        lowerBody.yRot += hipYaw;

        // Deep predatory MCD forward hunch + fluid shoulder counter-twist
        body.y += weightDrop * 1.12F;
        body.xRot += (rage ? 0.24F : 0.19F) * walkSpeed + cosSq * 0.045F * walkSpeed;
        body.yRot -= hipYaw * 1.65F;
        body.zRot -= hipRoll * 0.85F;

        // Head stays locked forward peering from under the hunched shoulders
        head.xRot -= (rage ? 0.16F : 0.13F) * walkSpeed;
        head.yRot += hipYaw * 0.75F;
        head.zRot += hipRoll * 0.48F;

        // Iconic broad MCD arm pendulum: massive club-hands swing far forward & far back
        float armAmp = (rage ? 0.47F : 0.41F) * walkSpeed;
        float armSwing = sinS * armAmp;
        float forearmLag = Mth.sin(stride - 0.62F) * (rage ? 0.19F : 0.16F) * walkSpeed;

        rightArm.xRot -= armSwing;
        leftArm.xRot += armSwing;
        // Smooth C2 clearance past legs on peak swing
        rightArm.zRot += (0.09F + strideSq * 0.085F + cosS * 0.045F) * walkSpeed;
        leftArm.zRot -= (0.09F + strideSq * 0.085F - cosS * 0.045F) * walkSpeed;
        rightForearm.xRot += -forearmLag - 0.09F * walkSpeed;
        leftForearm.xRot += forearmLag - 0.09F * walkSpeed;
    }

    /**
     * 6-stage weighted single strike:
     * 1. Preparation -> 2. Windup -> 3. Acceleration -> 4. Impact -> 5. Follow-through -> 6. Recovery.
     */
    private void animateSixStageSingleStrike(float age, boolean right, boolean fast) {
        float prepEnd = fast ? 3.0F : 4.0F;
        float windupEnd = fast ? 5.5F : 7.5F;
        float hitTick = fast ? 8.0F : 11.0F;
        float followEnd = fast ? 11.5F : 15.0F;
        float total = fast ? 17.0F : 22.0F;

        float armSwing;
        float forearmLag;
        float torsoTwist;
        float torsoLean;
        float dip;

        if (age < prepEnd) {
            float t = smooth(age / prepEnd);
            armSwing = -0.25F * t;
            forearmLag = -0.15F * t;
            torsoTwist = -0.14F * t;
            torsoLean = -0.05F * t;
            dip = 1.6F * t;
        } else if (age < windupEnd) {
            float t = smooth((age - prepEnd) / (windupEnd - prepEnd));
            armSwing = Mth.lerp(t, -0.25F, -0.95F);
            forearmLag = Mth.lerp(t, -0.15F, -0.52F);
            torsoTwist = Mth.lerp(t, -0.14F, -0.38F);
            torsoLean = Mth.lerp(t, -0.05F, -0.20F);
            dip = Mth.lerp(t, 1.6F, 2.2F);
        } else if (age < hitTick) {
            float t = easeInQuart((age - windupEnd) / (hitTick - windupEnd));
            armSwing = Mth.lerp(t, -0.95F, 1.24F);
            forearmLag = Mth.lerp(t, -0.52F, -0.14F);
            torsoTwist = Mth.lerp(t, -0.38F, 0.42F);
            torsoLean = Mth.lerp(t, -0.20F, 0.34F);
            dip = Mth.lerp(t, 2.2F, 3.8F);
        } else if (age < followEnd) {
            float u = (age - hitTick) / (followEnd - hitTick);
            float t = easeOutCubic(u);
            float impactSnap = bellWindow(u, 0.0F, 0.45F);
            armSwing = Mth.lerp(t, 1.24F, 1.44F) + impactSnap * 0.08F; // Heavy fist punch-through
            forearmLag = Mth.lerp(t, -0.14F, 0.40F);
            torsoTwist = Mth.lerp(t, 0.42F, 0.48F);
            torsoLean = Mth.lerp(t, 0.34F, 0.38F) + impactSnap * 0.06F;
            dip = Mth.lerp(t, 3.8F, 2.5F) + impactSnap * 0.9F;
        } else {
            float t = smooth(Math.clamp((age - followEnd) / (total - followEnd), 0.0F, 1.0F));
            armSwing = Mth.lerp(t, 1.38F, 0.0F);
            forearmLag = Mth.lerp(t, 0.34F, 0.0F);
            torsoTwist = Mth.lerp(t, 0.44F, 0.0F);
            torsoLean = Mth.lerp(t, 0.34F, 0.0F);
            dip = Mth.lerp(t, 2.4F, 0.0F);
        }

        float sign = right ? 1.0F : -1.0F;
        ModelPart mainArm = right ? rightArm : leftArm;
        ModelPart mainForearm = right ? rightForearm : leftForearm;
        ModelPart offArm = right ? leftArm : rightArm;
        ModelPart offForearm = right ? leftForearm : rightForearm;

        lowerBody.y += dip;
        body.y += dip;
        rightLeg.xRot -= dip * 0.06F;
        leftLeg.xRot += dip * 0.08F;

        body.yRot += sign * torsoTwist;
        body.xRot += torsoLean * 1.28F;
        body.zRot += sign * torsoTwist * 0.22F;
        head.yRot -= sign * torsoTwist * 0.55F;

        mainArm.xRot -= armSwing * 1.18F;
        mainArm.zRot += sign * (armSwing < 0.0F ? 0.26F : -0.14F * Math.min(1.0F, armSwing));
        mainForearm.xRot += forearmLag;
        // MCD Basic Attack counterbalance: off-arm swings strongly backward/upward on impact
        offArm.xRot += armSwing * 0.62F;
        offArm.zRot -= sign * 0.16F * Math.max(0.0F, armSwing);
        offForearm.xRot -= 0.24F;
    }

    private void animateSixStageSweep(float age, boolean fast) {
        float prepEnd = fast ? 3.0F : 4.0F;
        float windupEnd = fast ? 6.0F : 8.0F;
        float hitTick = fast ? 9.0F : 12.0F;
        float followEnd = fast ? 13.0F : 17.0F;
        float total = fast ? 18.0F : 24.0F;

        float sweep;
        float dip;
        float forearmLag;
        if (age < prepEnd) {
            float t = smooth(age / prepEnd);
            sweep = -0.30F * t;
            dip = 2.0F * t;
            forearmLag = -0.25F * t;
        } else if (age < windupEnd) {
            float t = smooth((age - prepEnd) / (windupEnd - prepEnd));
            sweep = Mth.lerp(t, -0.30F, -1.0F);
            dip = Mth.lerp(t, 2.0F, 3.0F);
            forearmLag = -0.45F * t;
        } else if (age < hitTick) {
            float t = easeInQuart((age - windupEnd) / (hitTick - windupEnd));
            sweep = Mth.lerp(t, -1.0F, 0.94F);
            dip = Mth.lerp(t, 3.0F, 4.0F);
            forearmLag = Mth.lerp(t, -0.45F, 0.20F);
        } else if (age < followEnd) {
            float u = (age - hitTick) / (followEnd - hitTick);
            float t = easeOutCubic(u);
            float impactSnap = bellWindow(u, 0.0F, 0.45F);
            sweep = Mth.lerp(t, 0.94F, 1.24F) + impactSnap * 0.08F;
            dip = Mth.lerp(t, 4.0F, 2.3F) + impactSnap * 0.85F;
            forearmLag = Mth.lerp(t, 0.20F, 0.42F);
        } else {
            float t = smooth(Math.clamp((age - followEnd) / (total - followEnd), 0.0F, 1.0F));
            sweep = Mth.lerp(t, 1.15F, 0.0F);
            dip = Mth.lerp(t, 2.2F, 0.0F);
            forearmLag = Mth.lerp(t, 0.35F, 0.0F);
        }

        lowerBody.y += dip;
        body.y += dip;
        lowerBody.yRot += sweep * 0.25F;
        body.yRot += sweep * 0.62F;
        body.xRot += 0.18F * Math.abs(sweep);
        body.zRot += sweep * 0.12F;
        head.yRot -= sweep * 0.35F;

        rightArm.xRot -= 0.78F * (1.0F - Math.abs(sweep) * 0.15F);
        rightArm.yRot += sweep * 0.90F;
        rightArm.zRot += 0.52F;
        rightForearm.xRot += forearmLag - 0.25F;
        leftArm.xRot += 0.28F;
        leftArm.zRot -= 0.22F;
    }

    private void animateSixStageOverhead(float age, boolean fast) {
        float windupEnd = fast ? 6.0F : 8.0F;
        float hitTick = fast ? 9.0F : 12.0F;
        float followEnd = fast ? 13.0F : 17.0F;
        float total = fast ? 18.0F : 24.0F;

        float raise;
        float crush;
        if (age < windupEnd) {
            float t = smooth(age / windupEnd);
            raise = t;
            crush = 0.0F;
        } else if (age < hitTick) {
            float t = easeInQuart((age - windupEnd) / (hitTick - windupEnd));
            raise = 1.0F - t;
            crush = t;
        } else if (age < followEnd) {
            float u = (age - hitTick) / (followEnd - hitTick);
            float t = easeOutCubic(u);
            raise = 0.0F;
            crush = 1.0F + 0.16F * t + bellWindow(u, 0.0F, 0.42F) * 0.10F;
        } else {
            float t = smooth(Math.clamp((age - followEnd) / (total - followEnd), 0.0F, 1.0F));
            raise = 0.0F;
            crush = Mth.lerp(t, 1.12F, 0.0F);
        }

        float dip = crush * 4.6F - raise * 1.4F;
        lowerBody.y += dip;
        body.y += dip;
        rightLeg.xRot += crush * 0.24F;
        leftLeg.xRot -= crush * 0.20F;

        // MCD Basic Attack Variant (step_56.png): high vertical overhead right arm + diagonal forward left counterbalance
        body.xRot += (-0.34F * raise) + (0.52F * crush);
        body.yRot += (-0.28F * raise) + (0.24F * crush);
        head.xRot += (-0.20F * raise) + (0.18F * crush);
        rightArm.xRot += (-2.55F * raise) - (0.32F * crush);
        rightArm.zRot += (0.22F * raise) - (0.10F * crush);
        rightForearm.xRot += (-0.48F * raise) + (0.30F * crush);
        leftArm.xRot += (-0.75F * raise) + (0.58F * crush);
        leftArm.zRot -= 0.22F * (raise + crush);
        leftForearm.xRot += (-0.22F * raise) + (0.20F * crush);
    }

    private void animateDualSlam(float age, float impactTick, float totalTicks, float intensity) {
        float raiseEnd = impactTick * 0.68F;
        float followEnd = impactTick + 4.0F;

        if (age < raiseEnd) {
            float t = smooth(age / raiseEnd);
            float dip = -1.5F * t * intensity;
            lowerBody.y += dip;
            body.y += dip;
            body.xRot -= 0.34F * t * intensity;
            head.xRot -= 0.22F * t * intensity;
            rightArm.xRot -= 2.05F * t * intensity;
            leftArm.xRot -= 2.05F * t * intensity;
            rightArm.zRot += 0.24F * t * intensity;
            leftArm.zRot -= 0.24F * t * intensity;
            rightForearm.xRot -= 0.42F * t * intensity;
            leftForearm.xRot -= 0.42F * t * intensity;
        } else if (age < followEnd) {
            float t = age <= impactTick
                ? easeInCubic((age - raiseEnd) / (impactTick - raiseEnd))
                : 1.0F + 0.08F * easeOutCubic((age - impactTick) / (followEnd - impactTick));
            body.xRot += Mth.lerp(Math.min(t, 1.0F), -0.34F, 0.50F) * intensity;
            float armPose = Mth.lerp(Math.min(t, 1.0F), -2.05F, -0.28F);
            rightArm.xRot += armPose * intensity;
            leftArm.xRot += armPose * intensity;
            rightForearm.xRot += Mth.lerp(t, -0.42F, 0.22F) * intensity;
            leftForearm.xRot += Mth.lerp(t, -0.42F, 0.22F) * intensity;
            float dip = t * 5.2F * intensity;
            lowerBody.y += dip;
            body.y += dip;
            rightLeg.xRot += 0.22F * t * intensity;
            leftLeg.xRot += 0.22F * t * intensity;
        } else {
            float rec = smooth(Math.clamp((age - followEnd) / Math.max(1.0F, totalTicks - followEnd), 0.0F, 1.0F));
            float inv = (1.0F - rec) * intensity;
            body.xRot += 0.50F * inv;
            rightArm.xRot -= 0.28F * inv;
            leftArm.xRot -= 0.28F * inv;
            rightForearm.xRot += 0.22F * inv;
            leftForearm.xRot += 0.22F * inv;
            float dip = 5.2F * inv;
            lowerBody.y += dip;
            body.y += dip;
            rightLeg.xRot += 0.22F * inv;
            leftLeg.xRot += 0.22F * inv;
        }
    }

    /**
     * Shockwave Slam (§6):
     * 0..6: initial crouch; 6..hitTick: rises toweringly, arches back, lifts BOTH massive arms overhead;
     * hitTick: violent slam into floor, deep knee bend; follow..end: heavy slow heave back to stance.
     */
    private void animateShockwaveSlam(float age, boolean rage) {
        float impactTick = rage ? EndersentBalance.SHOCKWAVE_WINDUP_RAGE_TICKS : EndersentBalance.SHOCKWAVE_WINDUP_NORMAL_TICKS;
        float crouchEnd = 5.5F;
        float braceTick = impactTick - EndersentBalance.SHOCKWAVE_CUE_LEAD;
        float apexEnd = impactTick - 3.5F;
        float followEnd = impactTick + 5.0F;
        float total = rage ? EndersentBalance.SHOCKWAVE_TOTAL_RAGE_TICKS : EndersentBalance.SHOCKWAVE_TOTAL_NORMAL_TICKS;

        if (age < crouchEnd) {
            float t = smooth(age / crouchEnd);
            float dip = 3.5F * t;
            lowerBody.y += dip;
            body.y += dip;
            rightLeg.xRot += 0.16F * t;
            leftLeg.xRot += 0.16F * t;
            body.xRot += 0.12F * t;
            rightArm.xRot -= 0.45F * t;
            leftArm.xRot -= 0.45F * t;
        } else if (age < apexEnd) {
            float t = smooth(Math.clamp((age - crouchEnd) / (braceTick - crouchEnd), 0.0F, 1.0F));
            // Anticipation hold tension right before the downward smash (braceTick..apexEnd)
            float hold = age > braceTick ? smooth(Math.clamp((age - braceTick) / Math.max(0.5F, apexEnd - braceTick), 0.0F, 1.0F)) : 0.0F;
            float tremor = hold * Mth.sin(age * 2.8F) * 0.032F;
            float dip = Mth.lerp(t, 3.5F, -1.8F) - hold * 0.6F;
            lowerBody.y += dip;
            body.y += dip;
            rightLeg.xRot += Mth.lerp(t, 0.16F, 0.02F);
            leftLeg.xRot += Mth.lerp(t, 0.16F, 0.02F);
            body.xRot += Mth.lerp(t, 0.12F, -0.44F) - hold * 0.06F;
            float weightShift = Mth.sin(t * (float) Math.PI);
            lowerBody.zRot += 0.07F * weightShift;
            body.zRot -= 0.05F * weightShift;
            head.xRot -= 0.28F * t + hold * 0.08F;
            jaw.y += (1.6F * t) + hold * 0.85F;
            jaw.xRot += (0.20F * t) + hold * 0.08F;
            rightArm.xRot += Mth.lerp(t, -0.45F, -2.55F) - hold * 0.10F;
            leftArm.xRot += Mth.lerp(t, -0.45F, -2.55F) - hold * 0.10F;
            rightArm.zRot += 0.28F * t + tremor;
            leftArm.zRot -= 0.28F * t + tremor;
            rightForearm.xRot -= 0.48F * t + tremor * 1.4F;
            leftForearm.xRot -= 0.48F * t - tremor * 1.4F;
        } else if (age <= impactTick) {
            float t = easeInCubic((age - apexEnd) / (impactTick - apexEnd));
            float dip = Mth.lerp(t, -2.4F, 7.2F);
            lowerBody.y += dip;
            body.y += dip;
            rightLeg.xRot += Mth.lerp(t, 0.02F, 0.34F);
            leftLeg.xRot += Mth.lerp(t, 0.02F, 0.34F);
            body.xRot += Mth.lerp(t, -0.50F, 0.62F);
            head.xRot += Mth.lerp(t, -0.36F, 0.28F);
            rightArm.xRot += Mth.lerp(t, -2.65F, -0.18F);
            leftArm.xRot += Mth.lerp(t, -2.65F, -0.18F);
            rightArm.zRot += Mth.lerp(t, 0.28F, 0.14F);
            leftArm.zRot -= Mth.lerp(t, 0.28F, 0.14F);
            rightForearm.xRot += Mth.lerp(t, -0.48F, 0.28F);
            leftForearm.xRot += Mth.lerp(t, -0.48F, 0.28F);
        } else if (age < followEnd) {
            float t = easeOutCubic((age - impactTick) / (followEnd - impactTick));
            float recoil = Mth.sin(t * (float) Math.PI);
            float dip = 7.2F + 0.9F * recoil;
            lowerBody.y += dip;
            body.y += dip;
            rightLeg.xRot += 0.34F + 0.04F * recoil;
            leftLeg.xRot += 0.34F + 0.04F * recoil;
            body.xRot += 0.62F + 0.06F * recoil;
            head.xRot += 0.28F + 0.10F * recoil;
            rightArm.xRot -= 0.18F;
            leftArm.xRot -= 0.18F;
            rightForearm.xRot += 0.28F + 0.08F * recoil;
            leftForearm.xRot += 0.28F + 0.08F * recoil;
        } else {
            float rec = smooth(Math.clamp((age - followEnd) / (total - followEnd), 0.0F, 1.0F));
            float inv = 1.0F - rec;
            lowerBody.y += 7.2F * inv;
            body.y += 7.2F * inv;
            rightLeg.xRot += 0.34F * inv;
            leftLeg.xRot += 0.34F * inv;
            body.xRot += 0.62F * inv;
            rightArm.xRot -= 0.18F * inv;
            leftArm.xRot -= 0.18F * inv;
            rightForearm.xRot += 0.28F * inv;
            leftForearm.xRot += 0.28F * inv;
        }
    }

    // The palms move through the existing joint hierarchy. Keep their lowest corners at floor height
    // around the impact without retiming the attack or sampling terrain in the renderer.
    private void plantFists(float age, float impact) {
        float contact = smooth(1.0F - Math.abs(age - impact) / 3.0F);
        if (contact <= 0.0F) return;
        rightArm.xRot -= 0.22F * contact;
        leftArm.xRot -= 0.22F * contact;
        float bottom = Math.max(fistBottom(rightArm, rightForearm), fistBottom(leftArm, leftForearm));
        body.y += (GROUND_Y - bottom) * contact;
    }

    private float fistBottom(ModelPart arm, ModelPart forearm) {
        contactTransform.identity();
        appendPart(body);
        appendPart(arm);
        appendPart(forearm);
        return contactTransform.m31() + Math.abs(contactTransform.m01()) * 4.0F
            + Math.max(contactTransform.m11() * FIST_START_Y, contactTransform.m11() * ARM_LENGTH)
            + Math.abs(contactTransform.m21()) * 10.0F;
    }

    private void appendPart(ModelPart part) {
        contactTransform.translate(part.x, part.y, part.z).rotateZYX(part.zRot, part.yRot, part.xRot);
    }

    private void animateFeint(float age) {
        float t = smooth(Math.clamp(age / 8.5F, 0.0F, 1.0F));
        float bend = 2.3F * t;
        lowerBody.y += bend;
        body.y += bend;
        head.yRot -= 0.15F * t;
        body.yRot += 0.42F * t;
        body.xRot -= 0.20F * t;
        body.zRot += 0.08F * t;
        rightArm.xRot -= 1.35F * t;
        rightForearm.xRot -= 0.35F * t;
        leftArm.xRot += 0.28F * t;
    }

    /**
     * Seamless 5-stage teleport strike synchronized directly with server timings:
     * strikeTick = rage ? 12 : 14, finishTick = rage ? 20 : 24.
     */
    private void animateTeleportStrike(float age, boolean rage) {
        float arriveEnd = 3.5F;
        float windupEnd = rage ? 8.5F : 10.0F;
        float hitTick = rage ? 12.0F : 14.0F;
        float followEnd = rage ? 15.5F : 18.0F;
        float total = rage ? 20.0F : 24.0F;

        float sweep;
        float armLift;
        float dip;
        float lean;
        float forearmLag;

        if (age < arriveEnd) {
            float t = easeOutCubic(age / arriveEnd);
            sweep = -0.45F * t;
            armLift = -0.65F * t;
            dip = 2.8F * t;
            lean = -0.16F * t;
            forearmLag = -0.25F * t;
        } else if (age < windupEnd) {
            float t = smooth((age - arriveEnd) / (windupEnd - arriveEnd));
            sweep = Mth.lerp(t, -0.45F, -1.10F);
            armLift = Mth.lerp(t, -0.65F, -1.45F);
            dip = Mth.lerp(t, 2.8F, 2.0F);
            lean = Mth.lerp(t, -0.16F, -0.28F);
            forearmLag = Mth.lerp(t, -0.25F, -0.52F);
        } else if (age < hitTick) {
            float t = easeInCubic((age - windupEnd) / (hitTick - windupEnd));
            sweep = Mth.lerp(t, -1.10F, 0.92F);
            armLift = Mth.lerp(t, -1.45F, -0.55F);
            dip = Mth.lerp(t, 2.0F, 3.8F);
            lean = Mth.lerp(t, -0.28F, 0.30F);
            forearmLag = Mth.lerp(t, -0.52F, 0.14F);
        } else if (age < followEnd) {
            float t = easeOutCubic((age - hitTick) / (followEnd - hitTick));
            sweep = Mth.lerp(t, 0.92F, 1.24F);
            armLift = Mth.lerp(t, -0.55F, -0.35F);
            dip = Mth.lerp(t, 3.8F, 2.5F);
            lean = Mth.lerp(t, 0.30F, 0.34F);
            forearmLag = Mth.lerp(t, 0.14F, 0.38F);
        } else {
            float t = smooth(Math.clamp((age - followEnd) / (total - followEnd), 0.0F, 1.0F));
            sweep = Mth.lerp(t, 1.24F, 0.0F);
            armLift = Mth.lerp(t, -0.35F, 0.0F);
            dip = Mth.lerp(t, 2.5F, 0.0F);
            lean = Mth.lerp(t, 0.34F, 0.0F);
            forearmLag = Mth.lerp(t, 0.38F, 0.0F);
        }

        lowerBody.y += dip;
        body.y += dip;
        lowerBody.yRot += sweep * 0.24F;
        body.yRot += sweep * 0.64F;
        body.xRot += lean;
        body.zRot += sweep * 0.14F;
        head.yRot -= sweep * 0.42F;

        rightArm.xRot += armLift;
        rightArm.yRot += sweep * 0.92F;
        rightArm.zRot += 0.46F * Math.min(1.0F, Math.abs(sweep) + 0.35F);
        rightForearm.xRot += forearmLag;
        leftArm.xRot += Math.clamp(-sweep * 0.45F, -0.85F, 0.40F);
        leftArm.zRot -= 0.26F;
        leftForearm.xRot -= 0.22F;
    }

    /**
     * Reworked Void Guard / Eye Trap counter stance:
     * Coiled spring-loaded legs, chest angled proudly forward to expose the blazing Purple Eye,
     * both massive arms raised and bent inward gathering void tension with subtle forearm tremor,
     * and head tilted intently on the target.
     */
    private void animateCounterStance(float age) {
        float enter = smooth(Math.clamp(age / 11.0F, 0.0F, 1.0F));
        float exit = age > 50.0F ? 1.0F - smooth(Math.clamp((age - 50.0F) / 10.0F, 0.0F, 1.0F)) : 1.0F;
        float k = enter * exit;
        float pulse = Mth.sin(age * 0.16F);
        float tension = Mth.sin(age * 1.15F) * 0.018F * k;

        // Coiled heavy stance ready to snap
        float crouch = 2.8F * k;
        lowerBody.y += crouch;
        body.y += crouch;
        lowerBody.yRot += 0.16F * k;
        rightLeg.xRot -= 0.20F * k;
        leftLeg.xRot += 0.24F * k;

        // Chest leans slightly back to present the glowing purple chest Eye
        body.xRot -= (0.24F + 0.03F * pulse) * k;
        body.yRot -= 0.14F * k;
        head.xRot += 0.12F * k;
        head.zRot += (0.12F + 0.03F * Mth.cos(age * 0.11F)) * k;

        // Raised folded guard arms hovering around shoulders/chest gathering void energy
        rightArm.xRot -= (0.86F + 0.05F * pulse) * k;
        leftArm.xRot -= (0.86F - 0.05F * pulse) * k;
        rightArm.zRot += (0.48F + 0.04F * pulse) * k;
        leftArm.zRot -= (0.48F + 0.04F * pulse) * k;
        rightArm.yRot -= 0.22F * k;
        leftArm.yRot += 0.22F * k;
        rightForearm.xRot -= (1.02F - 0.06F * pulse) * k;
        leftForearm.xRot -= (1.02F + 0.06F * pulse) * k;
        rightForearm.zRot -= (0.34F * k) - tension;
        leftForearm.zRot += (0.34F * k) - tension;
    }

    /**
     * Counterattack triggered recoil flash:
     * Violent outward fling of both arms from the coiled guard + Enderman jaw shriek & head shake
     * right before dissolving into illusions.
     */
    private void animateCounterTrigger(float age) {
        float burst = easeOutCubic(Math.clamp(age / 6.5F, 0.0F, 1.0F));
        float shakeX = Mth.sin(age * 4.2F) * 0.65F * burst;
        float shakeZ = Mth.cos(age * 3.7F) * 0.55F * burst;
        float shakeRot = Mth.sin(age * 3.3F) * 0.11F * burst;

        body.xRot -= 0.38F * burst;
        head.xRot -= 0.28F * burst;
        head.x += shakeX;
        head.z += shakeZ;
        head.zRot += shakeRot;
        jaw.y += 3.4F * burst;
        jaw.xRot += 0.24F * burst;

        rightArm.zRot += 1.05F * burst;
        leftArm.zRot -= 1.05F * burst;
        rightArm.xRot -= 0.55F * burst;
        leftArm.xRot -= 0.55F * burst;
        rightForearm.xRot -= 0.32F * burst;
        leftForearm.xRot -= 0.32F * burst;
    }

    /**
     * Expressive Enderman-style jaw-wide shriek & tremor roar.
     * When slamTick > 0 (PHASE_ROAR at 15, RAGE_ROAR at 18), opens with a synchronized twin-fist ground slam
     * before rearing up into the violent shaking shriek.
     */
    private void animateRoar(float age, float total, float strength, float slamTick) {
        if (slamTick > 0.0F) {
            float raiseEnd = slamTick - 4.0F;
            float impactHoldEnd = slamTick + 4.5F;
            float roarEnd = total - 7.5F;
            if (age < raiseEnd) {
                float t = smooth(age / raiseEnd);
                float preShake = Mth.sin(age * 3.4F) * 0.045F * t;
                body.xRot -= 0.36F * t * strength;
                head.xRot -= 0.38F * t * strength;
                head.zRot += preShake;
                jaw.y += 2.6F * t;
                jaw.xRot += 0.18F * t;
                rightArm.xRot -= 2.20F * t;
                leftArm.xRot -= 2.20F * t;
                rightArm.zRot += 0.36F * t;
                leftArm.zRot -= 0.36F * t;
                rightForearm.xRot -= 0.48F * t;
                leftForearm.xRot -= 0.48F * t;
            } else if (age <= slamTick) {
                float t = easeInCubic((age - raiseEnd) / (slamTick - raiseEnd));
                float dip = 5.8F * t;
                lowerBody.y += dip;
                body.y += dip;
                rightLeg.xRot += 0.26F * t;
                leftLeg.xRot += 0.26F * t;
                body.xRot += Mth.lerp(t, -0.36F * strength, 0.60F);
                head.xRot += Mth.lerp(t, -0.38F * strength, 0.20F);
                jaw.y += Mth.lerp(t, 2.6F, 3.5F);
                jaw.xRot += Mth.lerp(t, 0.18F, 0.24F);
                rightArm.xRot += Mth.lerp(t, -2.20F, -0.22F);
                leftArm.xRot += Mth.lerp(t, -2.20F, -0.22F);
                rightArm.zRot += Mth.lerp(t, 0.36F, 0.16F);
                leftArm.zRot -= Mth.lerp(t, 0.36F, 0.16F);
                rightForearm.xRot += Mth.lerp(t, -0.48F, 0.26F);
                leftForearm.xRot += Mth.lerp(t, -0.48F, 0.26F);
            } else if (age < roarEnd) {
                float t = smooth(Math.clamp((age - slamTick) / Math.max(1.0F, impactHoldEnd - slamTick), 0.0F, 1.0F));
                float dip = Mth.lerp(t, 5.8F, -1.0F);
                lowerBody.y += dip;
                body.y += dip;
                rightLeg.xRot += 0.26F * (1.0F - t);
                leftLeg.xRot += 0.26F * (1.0F - t);
                // Violent Enderman-like head & jaw shriek tremor
                float tremorAmp = t * strength;
                float headShakeX = (Mth.sin(age * 4.1F) * 0.55F + Mth.cos(age * 6.3F) * 0.28F) * tremorAmp;
                float headShakeZ = (Mth.cos(age * 3.8F) * 0.50F + Mth.sin(age * 5.7F) * 0.24F) * tremorAmp;
                float headShakeRot = Mth.sin(age * 2.9F) * 0.095F * tremorAmp;
                float jawJitter = Mth.sin(age * 5.2F) * 0.28F * tremorAmp;

                body.xRot += Mth.lerp(t, 0.60F, -0.38F * strength);
                body.zRot += Mth.sin(age * 2.4F) * 0.028F * tremorAmp;
                head.xRot += Mth.lerp(t, 0.20F, -0.48F * strength);
                head.x += headShakeX;
                head.z += headShakeZ;
                head.zRot += headShakeRot;
                jaw.y += 3.55F + jawJitter;
                jaw.xRot += 0.25F + 0.04F * Mth.cos(age * 4.8F) * tremorAmp;

                rightArm.xRot += Mth.lerp(t, -0.22F, -0.62F * strength);
                leftArm.xRot += Mth.lerp(t, -0.22F, -0.62F * strength);
                rightArm.zRot += Mth.lerp(t, 0.16F, 0.62F * strength) + Mth.sin(age * 2.6F) * 0.04F * tremorAmp;
                leftArm.zRot -= Mth.lerp(t, 0.16F, 0.62F * strength) - Mth.sin(age * 2.6F) * 0.04F * tremorAmp;
                rightForearm.xRot += Mth.lerp(t, 0.26F, -0.50F * strength);
                leftForearm.xRot += Mth.lerp(t, 0.26F, -0.50F * strength);
            } else {
                float inv = 1.0F - smooth(Math.clamp((age - roarEnd) / Math.max(1.0F, total - roarEnd), 0.0F, 1.0F));
                body.xRot -= 0.38F * inv * strength;
                head.xRot -= 0.48F * inv * strength;
                head.x += Mth.sin(age * 4.1F) * 0.40F * inv;
                head.z += Mth.cos(age * 3.8F) * 0.35F * inv;
                jaw.y += 3.55F * inv;
                jaw.xRot += 0.25F * inv;
                rightArm.xRot -= 0.62F * inv * strength;
                leftArm.xRot -= 0.62F * inv * strength;
                rightArm.zRot += 0.62F * inv * strength;
                leftArm.zRot -= 0.62F * inv * strength;
                rightForearm.xRot -= 0.50F * inv * strength;
                leftForearm.xRot -= 0.50F * inv * strength;
            }
            return;
        }

        // Intro Roar: towering Enderman jaw-wide shriek with dramatic head/jaw tremor
        float up = smooth(Math.clamp(age / 7.5F, 0.0F, 1.0F));
        float down = age > total - 9.0F ? smooth(Math.clamp((total - age) / 9.0F, 0.0F, 1.0F)) : 1.0F;
        float k = Math.min(up, down);
        float headShakeX = (Mth.sin(age * 4.2F) * 0.58F + Mth.cos(age * 6.1F) * 0.25F) * k * strength;
        float headShakeZ = (Mth.cos(age * 3.9F) * 0.52F + Mth.sin(age * 5.5F) * 0.22F) * k * strength;
        float headShakeRot = Mth.sin(age * 2.8F) * 0.09F * k * strength;
        float jawJitter = Mth.sin(age * 5.0F) * 0.25F * k;

        body.xRot -= 0.38F * k * strength;
        body.zRot += Mth.sin(age * 2.2F) * 0.025F * k * strength;
        head.xRot -= 0.46F * k * strength;
        head.x += headShakeX;
        head.z += headShakeZ;
        head.zRot += headShakeRot;
        jaw.y += 3.50F * k + jawJitter;
        jaw.xRot += 0.24F * k;

        rightArm.zRot += 0.56F * k * strength;
        leftArm.zRot -= 0.56F * k * strength;
        rightArm.xRot -= 0.56F * k * strength;
        leftArm.xRot -= 0.56F * k * strength;
        rightForearm.xRot -= 0.48F * k * strength;
        leftForearm.xRot -= 0.48F * k * strength;
    }

    /** MCD Stun/Death stagger (MCD_Endersent_Stun.gif): heavy side-to-side sway, tilted head, limp dangling arms, then collapse. */
    private void animateDying(float age) {
        float stagger = smooth(Math.clamp(age / 16.0F, 0.0F, 1.0F));
        float sway = Mth.sin(age * 0.24F) * stagger * (age < 40.0F ? 1.0F : 1.0F - smooth((age - 40.0F) / 14.0F));
        float drop = smooth(Math.clamp((age - 6.0F) / 22.0F, 0.0F, 1.0F));
        float collapse = age > 40.0F ? smooth(Math.clamp((age - 40.0F) / 18.0F, 0.0F, 1.0F)) : 0.0F;

        float sink = drop * 19.0F + collapse * 13.0F;
        lowerBody.y += sink;
        body.y += sink;

        lowerBody.zRot += sway * 0.14F;
        body.zRot += sway * 0.18F;
        rightLeg.xRot += drop * 1.05F + sway * 0.16F;
        leftLeg.xRot += drop * 1.05F - sway * 0.16F;
        body.xRot += drop * 0.44F + collapse * 0.48F;
        head.xRot += drop * 0.36F + collapse * 0.24F;
        head.zRot += 0.30F * stagger + sway * 0.22F;
        jaw.y += 2.6F * stagger;
        jaw.xRot += 0.18F * stagger;

        // Limp heavy arms dangle straight down and sway out of phase
        rightArm.xRot -= drop * 0.35F - collapse * 0.45F - sway * 0.22F;
        leftArm.xRot -= drop * 0.35F - collapse * 0.45F + sway * 0.22F;
        rightArm.zRot += (drop * 0.24F) + Math.abs(sway) * 0.12F;
        leftArm.zRot -= (drop * 0.24F) + Math.abs(sway) * 0.12F;
        rightForearm.xRot += 0.16F * stagger;
        leftForearm.xRot += 0.16F * stagger;
    }

    private void resetToBindPose() {
        lowerBody.x = 0.0F; lowerBody.y = -37.0F; lowerBody.z = 0.0F;
        lowerBody.xRot = 0.0F; lowerBody.yRot = 0.0F; lowerBody.zRot = 0.0F;
        rightLeg.x = -3.0F; rightLeg.y = 0.0F; rightLeg.z = 0.0F;
        rightLeg.xRot = 0.0F; rightLeg.yRot = 0.0F; rightLeg.zRot = 0.0F;
        leftLeg.x = 3.0F; leftLeg.y = 0.0F; leftLeg.z = 0.0F;
        leftLeg.xRot = 0.0F; leftLeg.yRot = 0.0F; leftLeg.zRot = 0.0F;

        body.x = 0.0F; body.y = -37.0F; body.z = 0.0F;
        body.xRot = BASE_BODY_PITCH; body.yRot = 0.0F; body.zRot = 0.0F;

        head.x = 0.0F; head.y = -28.0F; head.z = -3.0F;
        head.xRot = BASE_HEAD_PITCH; head.yRot = 0.0F; head.zRot = 0.0F;
        jaw.x = 0.0F; jaw.y = -2.5F; jaw.z = 0.0F;
        jaw.xRot = 0.0F; jaw.yRot = 0.0F; jaw.zRot = 0.0F;

        rightArm.x = -8.5F; rightArm.y = -26.0F; rightArm.z = 0.0F;
        rightArm.xRot = BASE_ARM_PITCH; rightArm.yRot = 0.0F; rightArm.zRot = 0.08F;
        rightForearm.x = 0.0F; rightForearm.y = ELBOW_Y; rightForearm.z = 0.0F;
        rightForearm.xRot = BASE_FOREARM_PITCH; rightForearm.yRot = 0.0F; rightForearm.zRot = 0.0F;

        leftArm.x = 8.5F; leftArm.y = -26.0F; leftArm.z = 0.0F;
        leftArm.xRot = BASE_ARM_PITCH; leftArm.yRot = 0.0F; leftArm.zRot = -0.08F;
        leftForearm.x = 0.0F; leftForearm.y = ELBOW_Y; leftForearm.z = 0.0F;
        leftForearm.xRot = BASE_FOREARM_PITCH; leftForearm.yRot = 0.0F; leftForearm.zRot = 0.0F;
    }

    private void blendAllBonesFromSnapshot(float[] snap, float alpha) {
        blendPart(lowerBody, snap, 0, alpha);
        blendPart(rightLeg, snap, 6, alpha);
        blendPart(leftLeg, snap, 12, alpha);
        blendPart(body, snap, 18, alpha);
        blendPart(head, snap, 24, alpha);
        blendPart(jaw, snap, 30, alpha);
        blendPart(rightArm, snap, 36, alpha);
        blendPart(rightForearm, snap, 42, alpha);
        blendPart(leftArm, snap, 48, alpha);
        blendPart(leftForearm, snap, 54, alpha);
    }

    private void writeAllBonesToPose(float[] out) {
        writePart(lowerBody, out, 0);
        writePart(rightLeg, out, 6);
        writePart(leftLeg, out, 12);
        writePart(body, out, 18);
        writePart(head, out, 24);
        writePart(jaw, out, 30);
        writePart(rightArm, out, 36);
        writePart(rightForearm, out, 42);
        writePart(leftArm, out, 48);
        writePart(leftForearm, out, 54);
    }

    private static void blendPart(ModelPart part, float[] snap, int idx, float alpha) {
        part.x = Mth.lerp(alpha, snap[idx], part.x);
        part.y = Mth.lerp(alpha, snap[idx + 1], part.y);
        part.z = Mth.lerp(alpha, snap[idx + 2], part.z);
        part.xRot = Mth.lerp(alpha, snap[idx + 3], part.xRot);
        part.yRot = Mth.lerp(alpha, snap[idx + 4], part.yRot);
        part.zRot = Mth.lerp(alpha, snap[idx + 5], part.zRot);
    }

    private static void writePart(ModelPart part, float[] out, int idx) {
        out[idx] = part.x;
        out[idx + 1] = part.y;
        out[idx + 2] = part.z;
        out[idx + 3] = part.xRot;
        out[idx + 4] = part.yRot;
        out[idx + 5] = part.zRot;
    }

    private static float bellWindow(float cycle, float start, float end) {
        if (cycle < start || cycle > end) return 0.0F;
        float u = (cycle - start) / (end - start);
        return Mth.sin(u * (float) Math.PI);
    }

    private static float smoothBellWindow(float cycle, float start, float end) {
        if (cycle < start || cycle > end) return 0.0F;
        float u = (cycle - start) / (end - start);
        float s = Mth.sin(u * (float) Math.PI);
        return s * s;
    }

    /** C2-continuous quintic smootherstep for silky motion transitions without velocity kinks. */
    private static float smooth(float t) {
        float c = Math.clamp(t, 0.0F, 1.0F);
        return c * c * c * (c * (c * 6.0F - 15.0F) + 10.0F);
    }

    private static float easeInCubic(float t) {
        float c = Math.clamp(t, 0.0F, 1.0F);
        return c * c * c;
    }

    private static float easeInQuart(float t) {
        float c = Math.clamp(t, 0.0F, 1.0F);
        float c2 = c * c;
        return c2 * c2;
    }

    private static float easeOutCubic(float t) {
        float c = 1.0F - Math.clamp(t, 0.0F, 1.0F);
        return 1.0F - c * c * c;
    }
}
