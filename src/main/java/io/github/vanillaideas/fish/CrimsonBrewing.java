package io.github.vanillaideas.fish;

import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.alchemy.Potion;

final class CrimsonBrewing {
    private CrimsonBrewing() {}

    static void register() {
        register("strength", MobEffects.STRENGTH, 900);
        register("swiftness", MobEffects.SPEED, 900);
        register("leaping", MobEffects.JUMP_BOOST, 900);
        register("regeneration", MobEffects.REGENERATION, 220);
        register("healing", MobEffects.INSTANT_HEALTH, 1);
        register("harming", MobEffects.INSTANT_DAMAGE, 1);
        register("poison", MobEffects.POISON, 200);
        register("haste", MobEffects.HASTE, 900);
        // Resistance V would make ordinary incoming damage ineffective.
        Registry.register(BuiltInRegistries.POTION, VanillaIdeas.id("crimson_turtle_master"),
            new Potion("turtle_master", new MobEffectInstance(MobEffects.RESISTANCE, 200, 3),
                new MobEffectInstance(MobEffects.SLOWNESS, 200, 4)));
    }

    private static void register(String name, Holder<MobEffect> effect, int ticks) {
        Registry.register(BuiltInRegistries.POTION, VanillaIdeas.id("crimson_" + name),
            new Potion(name, new MobEffectInstance(effect, ticks, 2)));
    }
}
