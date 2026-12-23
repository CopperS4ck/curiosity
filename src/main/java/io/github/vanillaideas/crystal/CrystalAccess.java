package io.github.vanillaideas.crystal;

/** Exposes reworked dragon End Crystal variant state synchronized via SynchedEntityData. */
public interface CrystalAccess {
    int vanillaIdeas$getVariant();
    void vanillaIdeas$setVariant(int variant);

    int vanillaIdeas$getCharges();
    void vanillaIdeas$setCharges(int charges);

    int vanillaIdeas$getPulseTick();
    void vanillaIdeas$setPulseTick(int pulseTick);

    int vanillaIdeas$getHitCooldown();
    void vanillaIdeas$setHitCooldown(int ticks);

    boolean vanillaIdeas$isAssigned();
    void vanillaIdeas$setAssigned(boolean assigned);
}
