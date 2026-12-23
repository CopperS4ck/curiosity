package io.github.vanillaideas.fletching;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;

public final class Fletching {
    private static final Component TITLE = Component.translatable("block.minecraft.fletching_table");
    public static final MenuType<FletchingMenu> MENU = Registry.register(
        BuiltInRegistries.MENU, VanillaIdeas.id("fletching"),
        new MenuType<>(FletchingMenu::new, FeatureFlags.DEFAULT_FLAGS));
    public static final RecipeType<FletchingRecipe> RECIPE_TYPE = Registry.register(
        BuiltInRegistries.RECIPE_TYPE, VanillaIdeas.id("fletching"), new RecipeType<FletchingRecipe>() {
            @Override public String toString() { return "vanilla_ideas:fletching"; }
        });
    public static final RecipeSerializer<FletchingRecipe> SERIALIZER = Registry.register(
        BuiltInRegistries.RECIPE_SERIALIZER, VanillaIdeas.id("fletching"),
        new RecipeSerializer<>(FletchingRecipe.CODEC, FletchingRecipe.STREAM_CODEC));
    public static final RecipeBookCategory BOOK_CATEGORY = Registry.register(
        BuiltInRegistries.RECIPE_BOOK_CATEGORY, VanillaIdeas.id("fletching"), new RecipeBookCategory());

    private Fletching() {}

    public static void register() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            var pos = hit.getBlockPos();
            if (!IdeasConfig.forPlayer(player, Feature.FLETCHING) || player.isSpectator() || player.isSecondaryUseActive() && player.isHolding(item -> !item.isEmpty())
                || !world.getBlockState(pos).is(Blocks.FLETCHING_TABLE)) {
                return InteractionResult.PASS;
            }
            if (player instanceof ServerPlayer serverPlayer) {
                var recipes = serverPlayer.level().getServer().getRecipeManager();
                serverPlayer.awardRecipes(recipes.getLearnableRecipes().stream()
                    .filter(recipe -> recipe.value().getType() == RECIPE_TYPE)
                    .toList());
                serverPlayer.openMenu(new SimpleMenuProvider(
                    (id, inventory, owner) -> new FletchingMenu(id, inventory, ContainerLevelAccess.create(world, pos)),
                    TITLE));
            }
            return InteractionResult.SUCCESS;
        });
    }
}
