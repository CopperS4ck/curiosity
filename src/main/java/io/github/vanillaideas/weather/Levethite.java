package io.github.vanillaideas.weather;

import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.alchemy.Potion;

public final class Levethite {
    private static final ResourceKey<Item> KEY = ResourceKey.create(Registries.ITEM, VanillaIdeas.id("levethite"));
    public static final Item ITEM = Registry.register(BuiltInRegistries.ITEM, KEY, new Item(new Item.Properties()
        .setId(KEY).rarity(Rarity.UNCOMMON)));

    private Levethite() {}

    static void register() {
        potion("levitation", 160, 0);
        potion("long_levitation", 320, 0);
        potion("strong_levitation", 100, 1);
    }

    private static final ResourceKey<Potion> NORMAL = potionKey("levitation");
    private static final ResourceKey<Potion> LONG = potionKey("long_levitation");
    private static final ResourceKey<Potion> STRONG = potionKey("strong_levitation");

    private static ResourceKey<Potion> potionKey(String name) {
        return ResourceKey.create(Registries.POTION, VanillaIdeas.id(name));
    }

    public static float arrowDurationScale(net.minecraft.world.item.alchemy.PotionContents contents, float scale) {
        if (scale != 0.125F || !contents.customEffects().isEmpty() || contents.potion().isEmpty()) return scale;
        var potion = contents.potion().get();
        if (potion.is(STRONG)) return 0.20F;
        return potion.is(NORMAL) || potion.is(LONG) ? 0.25F : scale;
    }

    private static void potion(String id, int ticks, int amplifier) {
        Registry.register(BuiltInRegistries.POTION, VanillaIdeas.id(id),
            new Potion("levitation", new MobEffectInstance(MobEffects.LEVITATION, ticks, amplifier)));
    }
}
