package io.github.vanillaideas.endersent;

/**
 * Centralized balance and combat timing constants for the Endersent boss.
 * Keeps all major stats, damage values, cooldowns, and shockwave geometry in one tunable place.
 */
public final class EndersentBalance {
    private EndersentBalance() {}

    // Core attributes
    public static final double MAX_HEALTH = 320.0; // 160 hearts
    public static final double BASE_ATTACK_DAMAGE = 10.0; // Standard melee hit (5 hearts raw)
    public static final double BASE_MOVEMENT_SPEED = 0.22;
    public static final double PHASE2_SPEED_BONUS = 0.045;
    public static final double PHASE3_SPEED_BONUS = 0.075;
    public static final double KNOCKBACK_RESISTANCE = 1.0;
    public static final double FOLLOW_RANGE = 42.0;
    public static final double STEP_HEIGHT = 1.5;
    public static final int XP_REWARD = 150;

    // Attack damages (all routed through vanilla armor, shield blocking, enchants, and difficulty)
    public static final float DAMAGE_MELEE = 10.0F;
    public static final float DAMAGE_SWEEP = 10.0F;
    public static final float DAMAGE_OVERHEAD = 10.0F;
    public static final float DAMAGE_DUAL_SLAM = 14.0F;
    public static final float DAMAGE_TELEPORT_STRIKE = 12.0F;
    public static final float DAMAGE_SHOCKWAVE_DIRECT = 14.0F;
    public static final float DAMAGE_SHOCKWAVE_RING = 12.0F;

    // Arena & engagement ranges
    public static final double ARENA_RADIUS = 16.5;
    public static final double ENGAGE_RADIUS = 14.5;
    public static final double DISENGAGE_RADIUS = 38.0;

    // Phase thresholds
    public static final float TRIAL_HP_RATIO = 0.50F;
    public static final float RAGE_HP_RATIO = 0.25F;

    // Timing & durations (ticks, 20 ticks = 1 second)
    public static final int COUNTER_DURATION_TICKS = 60; // Exact 3.0s counter window
    public static final int COUNTER_TRIGGER_TICKS = 10;  // 0.5s expressive counter-flash before vanishing
    public static final int DYING_DURATION_TICKS = 60;   // 3.0s collapse animation
    public static final int PROJECTILE_DODGE_COOLDOWN_NORMAL = 20;
    public static final int PROJECTILE_DODGE_COOLDOWN_RAGE = 12;
    public static final int MAX_TELEPORTS_PER_TICK = 1;

    // Shockwave attack (§6)
    public static final int SHOCKWAVE_WINDUP_NORMAL_TICKS = 24; // 1.2s preparation before smash
    public static final int SHOCKWAVE_WINDUP_RAGE_TICKS = 21;   // 1.05s preparation in rage mode
    public static final int SHOCKWAVE_TOTAL_NORMAL_TICKS = 38;
    public static final int SHOCKWAVE_TOTAL_RAGE_TICKS = 32;
    public static final int SHOCKWAVE_CUE_LEAD = 7;
    public static final int SHOCKWAVE_FINAL_RECOVERY = 20;
    public static final double SHOCKWAVE_MAX_RADIUS = 12.0;
    public static final double SHOCKWAVE_START_RADIUS = 1.6;
    public static final double SHOCKWAVE_SPEED_PER_TICK = 0.38; // 7.6 blocks/second for fair jump reaction
    public static final double SHOCKWAVE_FLOOR_TOLERANCE = 3.5;

    public static int dualSlamImpact(boolean rage) { return rage ? 13 : 16; }

    public static double shockwaveFront(long ticks, double maxRadius, double speed) {
        return Math.min(maxRadius, SHOCKWAVE_START_RADIUS + Math.max(0L, ticks) * speed);
    }
    public static final double SHOCKWAVE_CLEAR_HEIGHT = 0.62;   // Normal vanilla jump reaches ~1.25 blocks
    public static final double SHOCKWAVE_KNOCKBACK_XZ = 0.58;
    public static final double SHOCKWAVE_KNOCKBACK_Y = 0.30;
    public static final int SHOCKWAVE_COOLDOWN_NORMAL = 280;    // 14 seconds
    public static final int SHOCKWAVE_COOLDOWN_RAGE_MIN = 140;  // 7 seconds
    public static final int SHOCKWAVE_COOLDOWN_RAGE_MAX = 180;  // 9 seconds

    // Illusions (§8)
    public static final int MAX_ILLUSIONS = 3;
    public static final int ILLUSION_MAX_LIFETIME_TICKS = 160;
}
