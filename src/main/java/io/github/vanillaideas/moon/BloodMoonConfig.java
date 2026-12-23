package io.github.vanillaideas.moon;


/** Per-server settings. Missing fields keep their defaults. */
public final class BloodMoonConfig {
    private static final BloodMoonConfig DEFAULTS = new BloodMoonConfig();

    public double nightChance = 0.05;
    public double azureChance = 0.05;
    public float azureLighting = 0.86F;
    public float azureWater = 0.38F;
    public float azureRain = 0.36F;
    public float spawnRate = 2.0F;
    public float monsterCap = 1.5F;
    public float rageChance = 0.15F;
    public float equipmentChance = 0.32F;
    public float wolfChance = 0.018F;
    public double escortedZombieChance = 0.10;
    public float lighting = 0.75F;
    public float water = 0.88F;
    public float rain = 0.9F;
    public boolean allowSleep = false;
    public boolean ambientSounds = true;

    static BloodMoonConfig get() {
        return io.github.vanillaideas.config.IdeasConfig.server().lunar;
    }

    public void validate() {
        nightChance = io.github.vanillaideas.config.IdeasConfig.range(nightChance, DEFAULTS.nightChance, 0, 1);
        azureChance = io.github.vanillaideas.config.IdeasConfig.range(azureChance, DEFAULTS.azureChance, 0, 1);
        azureLighting = range(azureLighting, DEFAULTS.azureLighting, 0, 1);
        azureWater = range(azureWater, DEFAULTS.azureWater, 0, 1);
        azureRain = range(azureRain, DEFAULTS.azureRain, 0, 1);
        spawnRate = range(spawnRate, DEFAULTS.spawnRate, 1, 4);
        monsterCap = range(monsterCap, DEFAULTS.monsterCap, 1, 3);
        rageChance = range(rageChance, DEFAULTS.rageChance, 0, 1);
        equipmentChance = range(equipmentChance, DEFAULTS.equipmentChance, 0, 1);
        wolfChance = range(wolfChance, DEFAULTS.wolfChance, 0, 1);
        escortedZombieChance = io.github.vanillaideas.config.IdeasConfig.range(escortedZombieChance, DEFAULTS.escortedZombieChance, 0, 1);
        lighting = range(lighting, DEFAULTS.lighting, 0, 1);
        water = range(water, DEFAULTS.water, 0, 1);
        rain = range(rain, DEFAULTS.rain, 0, 1);
    }

    private static float range(float value, float fallback, float min, float max) {
        return Float.isFinite(value) ? Math.clamp(value, min, max) : fallback;
    }
}
