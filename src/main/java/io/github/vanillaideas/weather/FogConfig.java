package io.github.vanillaideas.weather;


public final class FogConfig {
    public double chance = 0.10;
    public int minimumSeconds = 240;
    public int maximumSeconds = 480;
    public float density = 1;
    public float ambientVolume = 0.42F;
    public float shadowChance = 0.55F;
    public boolean horror = true;
    public float mysteryFrequency = 1.0F;
    public int mysteryMinIntervalSeconds = 45;
    public int mysteryMaxIntervalSeconds = 110;
    public float redstoneTorchChance = 0.22F;
    public float mysteryItemChance = 0.14F;
    public float footstepsChance = 0.24F;
    public float breathingChance = 0.16F;
    public float mysteriousSoundChance = 0.30F;
    public float footprintTrailChance = 0.20F;

    private static final FogConfig DEFAULTS = new FogConfig();

    public void validate() {
        chance = Double.isFinite(chance) ? Math.clamp(chance, 0, 1) : DEFAULTS.chance;
        minimumSeconds = Math.clamp(minimumSeconds, 30, 3600);
        maximumSeconds = Math.clamp(maximumSeconds, minimumSeconds, 3600);
        density = clamp(density, DEFAULTS.density, 0.5F, 2F);
        ambientVolume = clamp(ambientVolume, DEFAULTS.ambientVolume, 0, 1);
        shadowChance = clamp(shadowChance, DEFAULTS.shadowChance, 0, 1);
        mysteryFrequency = clamp(mysteryFrequency, DEFAULTS.mysteryFrequency, 0, 3);
        mysteryMinIntervalSeconds = mysteryMinIntervalSeconds <= 0
            ? DEFAULTS.mysteryMinIntervalSeconds : Math.clamp(mysteryMinIntervalSeconds, 15, 600);
        mysteryMaxIntervalSeconds = mysteryMaxIntervalSeconds <= 0
            ? Math.max(DEFAULTS.mysteryMaxIntervalSeconds, mysteryMinIntervalSeconds)
            : Math.clamp(mysteryMaxIntervalSeconds, mysteryMinIntervalSeconds, 900);
        redstoneTorchChance = clamp(redstoneTorchChance, DEFAULTS.redstoneTorchChance, 0, 1);
        mysteryItemChance = clamp(mysteryItemChance, DEFAULTS.mysteryItemChance, 0, 1);
        footstepsChance = clamp(footstepsChance, DEFAULTS.footstepsChance, 0, 1);
        breathingChance = clamp(breathingChance, DEFAULTS.breathingChance, 0, 1);
        mysteriousSoundChance = clamp(mysteriousSoundChance, DEFAULTS.mysteriousSoundChance, 0, 1);
        footprintTrailChance = clamp(footprintTrailChance, DEFAULTS.footprintTrailChance, 0, 1);
    }

    private static float clamp(float value, float fallback, float min, float max) {
        return Float.isFinite(value) ? Math.clamp(value, min, max) : fallback;
    }
}
