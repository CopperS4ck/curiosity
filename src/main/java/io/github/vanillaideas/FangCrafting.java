package io.github.vanillaideas;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

public final class FangCrafting {
    public static final ResourceKey<Recipe<?>> RECIPE =
        ResourceKey.create(Registries.RECIPE, VanillaIdeas.id("venom_fang"));

    private FangCrafting() {}

    static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> syncRecipe(handler.player));
    }

    static void syncRecipe(ServerPlayer player) {
        if (hasDiscoveredFang(player) && !player.getRecipeBook().contains(RECIPE)) {
            player.level().getServer().getRecipeManager().byKey(RECIPE)
                .ifPresent(recipe -> player.awardRecipes(java.util.List.of(recipe)));
        }
    }

    public static boolean isFangRecipe(RecipeHolder<?> recipe) {
        return RECIPE.equals(recipe.id());
    }

    public static boolean hasDiscoveredFang(ServerPlayer player) {
        var advancement = player.level().getServer().getAdvancements().get(RECIPE.identifier());
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }
}
