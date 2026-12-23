package io.github.vanillaideas;

import io.github.vanillaideas.arrow.ModArrows;
import io.github.vanillaideas.fletching.Fletching;
import io.github.vanillaideas.fletching.FletchingMenu;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Blocks;

@SuppressWarnings("removal")
public final class FletchingGameTest {
    @GameTest
    public void recipesAndConsumption(GameTestHelper test) {
        var player = playerAtTable(test);
        var menu = new FletchingMenu(1, player.getInventory(), placeTable(test));
        checkRecipe(test, player, menu, Items.STICK, Items.FLINT, Items.ARROW, 8);
        checkRecipe(test, player, menu, Items.BREEZE_ROD, Items.FLINT, ModArrows.GALE, 4);
        checkRecipe(test, player, menu, Items.STICK, Items.TNT, ModArrows.EXPLOSIVE, 4);
        checkRecipe(test, player, menu, Items.STICK, Items.TORCH, ModArrows.TORCH, 4);
        checkRecipe(test, player, menu, Items.STICK, Items.PRISMARINE_SHARD, ModArrows.PRISMARINE, 4);
        checkRecipe(test, player, menu, Items.STICK, Items.RABBIT_HIDE, ModArrows.POUCH, 4);
        checkRecipe(test, player, menu, Items.STICK, Items.SLIME_BALL, ModArrows.SLIME, 4);
        test.assertTrue(menu.getSlot(3).getItem().isEmpty(), "Taking the last batch clears the result");

        put(menu, Items.STICK, Items.BREEZE_ROD, 1);
        test.assertTrue(menu.getSlot(3).getItem().isEmpty(), "An unmatched combination has no result");
        test.succeed();
    }

    @GameTest
    public void massCraftAndBlockRemoval(GameTestHelper test) {
        var access = placeTable(test);
        var player = playerAtTable(test);
        var other = playerAtTable(test);
        var menu = new FletchingMenu(1, player.getInventory(), access);
        var separateMenu = new FletchingMenu(2, other.getInventory(), access);
        for (int slot = 0; slot < 36; slot++) {
            player.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        player.getInventory().setItem(0, new ItemStack(Items.ARROW, 60));
        put(menu, Items.STICK, Items.FLINT, 3);
        test.assertTrue(separateMenu.getSlot(3).getItem().isEmpty(), "Each player has their own inputs");
        test.assertTrue(menu.quickMoveStack(player, 3).isEmpty(), "Result cannot partially move into a full inventory");
        test.assertValueEqual(menu.getSlot(0).getItem().getCount(), 3, "A failed transfer consumes no ingredients");
        test.assertValueEqual(player.getInventory().getItem(0).getCount(), 60, "A failed transfer grants no arrows");

        player.getInventory().setItem(0, ItemStack.EMPTY);
        menu.clicked(3, 0, ContainerInput.QUICK_MOVE, player);
        test.assertValueEqual(player.getInventory().getItem(0).getCount(), 24, "Shift-click crafts all three batches");
        test.assertTrue(menu.getSlot(3).getItem().isEmpty(), "Mass crafting consumes every batch");

        player.getInventory().setItem(0, new ItemStack(Items.FEATHER, 3));
        menu.quickMoveStack(player, 31);
        test.assertValueEqual(menu.getSlot(0).getItem().getCount(), 3, "Shift-click routes feathers to the first slot");
        test.setBlock(0, 1, 0, Blocks.AIR);
        test.assertFalse(menu.stillValid(player), "Destroyed table invalidates the menu");
        menu.removed(player);
        test.assertTrue(menu.getSlot(0).getItem().isEmpty(), "Closing returns unused ingredients");
        test.assertValueEqual(player.getInventory().getItem(0).getCount(), 3, "Unused feathers return to the player");
        test.succeed();
    }

    @GameTest
    public void recipeBookPlacementUnlocksAndPreventsDuplicates(GameTestHelper test) {
        var access = placeTable(test);
        var player = playerAtTable(test);
        var menu = new FletchingMenu(1, player.getInventory(), access);
        var recipes = test.getLevel().getServer().getRecipeManager();

        var vanillaStick = recipes.byKey(ResourceKey.create(Registries.RECIPE, Identifier.withDefaultNamespace("stick"))).orElseThrow();
        test.assertValueEqual(
            menu.handlePlacement(false, false, vanillaStick, test.getLevel(), player.getInventory()),
            RecipeBookMenu.PostPlaceAction.NOTHING,
            "Workbench recipes cannot be placed in the fletching table"
        );

        String[] ids = {"arrow", "gale_arrow", "explosive_arrow", "torch_arrow", "prismarine_arrow", "pouch_arrow", "slime_arrow"};
        Item[] shafts = {Items.STICK, Items.BREEZE_ROD, Items.STICK, Items.STICK, Items.STICK, Items.STICK, Items.STICK};
        Item[] tips = {Items.FLINT, Items.FLINT, Items.TNT, Items.TORCH, Items.PRISMARINE_SHARD, Items.RABBIT_HIDE, Items.SLIME_BALL};
        Item[] outputs = {Items.ARROW, ModArrows.GALE, ModArrows.EXPLOSIVE, ModArrows.TORCH, ModArrows.PRISMARINE, ModArrows.POUCH, ModArrows.SLIME};
        int[] expectedCounts = {8, 4, 4, 4, 4, 4, 4};

        for (int i = 0; i < ids.length; i++) {
            var recipeKey = ResourceKey.create(Registries.RECIPE, VanillaIdeas.id("fletching/" + ids[i]));
            var holder = recipes.byKey(recipeKey).orElseThrow();
            test.assertValueEqual(holder.value().recipeBookCategory(), Fletching.BOOK_CATEGORY, "Fletching recipe uses dedicated category");
            test.assertTrue(!holder.value().isSpecial() && !holder.value().display().isEmpty(), "Recipe exposes display for recipe book");

            player.getInventory().clearContent();
            // Missing tip triggers ghost recipe placement without losing items.
            player.getInventory().setItem(0, new ItemStack(Items.FEATHER, 2));
            player.getInventory().setItem(1, new ItemStack(shafts[i], 2));
            test.assertValueEqual(
                menu.handlePlacement(false, false, holder, test.getLevel(), player.getInventory()),
                RecipeBookMenu.PostPlaceAction.PLACE_GHOST_RECIPE,
                "Missing ingredients request ghost preview for " + ids[i]
            );
            test.assertValueEqual(player.getInventory().countItem(Items.FEATHER), 2, "Failed placement does not consume items");

            // Give full stack + verify advancement unlocks recipe in ServerRecipeBook.
            player.getInventory().setItem(2, new ItemStack(tips[i], 3));
            player.getRecipeBook().addRecipes(java.util.List.of(holder), player);
            test.assertTrue(player.getRecipeBook().contains(recipeKey), "Recipe is tracked in player's recipe book: " + ids[i]);

            // Shift+click (useMaxItems=true) places minimum of available counts = 2.
            test.assertValueEqual(
                menu.handlePlacement(true, false, holder, test.getLevel(), player.getInventory()),
                RecipeBookMenu.PostPlaceAction.NOTHING,
                "Valid placement succeeds for " + ids[i]
            );
            test.assertValueEqual(menu.getSlot(0).getItem().getCount(), 2, "Feather slot filled with max craftable (2)");
            test.assertValueEqual(menu.getSlot(1).getItem().getCount(), 2, "Shaft slot filled with max craftable (2)");
            test.assertValueEqual(menu.getSlot(2).getItem().getCount(), 2, "Tip slot filled with max craftable (2)");
            test.assertTrue(menu.getSlot(3).getItem().is(outputs[i]), "Result matches " + ids[i]);
            test.assertValueEqual(menu.getSlot(3).getItem().getCount(), expectedCounts[i], "Batch output matches " + ids[i]);
            menu.clicked(3, 0, ContainerInput.QUICK_MOVE, player);
            test.assertValueEqual(player.getInventory().countItem(outputs[i]), expectedCounts[i] * 2, "Crafted exact batch without duplication");
        }
        test.succeed();
    }

    private static ServerPlayer playerAtTable(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var pos = test.absolutePos(new BlockPos(1, 1, 0));
        player.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        return player;
    }

    private static ContainerLevelAccess placeTable(GameTestHelper test) {
        var position = new BlockPos(0, 1, 0);
        test.setBlock(position, Blocks.FLETCHING_TABLE);
        return ContainerLevelAccess.create(test.getLevel(), test.absolutePos(position));
    }

    private static void checkRecipe(GameTestHelper test, ServerPlayer player, FletchingMenu menu, Item shaft, Item tip, Item result, int count) {
        put(menu, shaft, tip, 1);
        var preview = menu.getSlot(3).getItem();
        test.assertTrue(preview.is(result), "Recipe produces the expected item");
        test.assertValueEqual(preview.getCount(), count, "Recipe produces the expected batch size");
        var crafted = menu.getSlot(3).safeTake(count, count, player);
        test.assertTrue(crafted.is(result), "Result can be collected");
        for (int index = 0; index < 3; index++) {
            test.assertTrue(menu.getSlot(index).getItem().isEmpty(), "Exactly one ingredient was consumed");
        }
    }

    private static void put(FletchingMenu menu, Item shaft, Item tip, int count) {
        menu.getSlot(0).set(new ItemStack(Items.FEATHER, count));
        menu.getSlot(1).set(new ItemStack(shaft, count));
        menu.getSlot(2).set(new ItemStack(tip, count));
    }
}
