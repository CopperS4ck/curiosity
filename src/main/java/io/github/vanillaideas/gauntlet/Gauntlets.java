package io.github.vanillaideas.gauntlet;

import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.world.item.Item;

public final class Gauntlets {
    public static final Item NETHERITE_GAUNTLET =
        VanillaIdeas.registerItem("netherite_gauntlet", NetheriteGauntletItem::new);

    private Gauntlets() {}

    public static void register() {
        // Class loading registers NETHERITE_GAUNTLET.
    }
}
