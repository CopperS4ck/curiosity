package io.github.vanillaideas;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrafterBlock;

@SuppressWarnings("removal")
public final class FangCraftingGameTest {
    @GameTest
    public void discoveryGatesCraftingAndMigrates(GameTestHelper test) {
        var level = test.getLevel();
        var finder = test.makeMockServerPlayerInLevel();
        var other = test.makeMockServerPlayerInLevel();
        var workbench = new BlockPos(1, 1, 1);
        test.setBlock(workbench, Blocks.CRAFTING_TABLE);
        var access = ContainerLevelAccess.create(level, test.absolutePos(workbench));
        var menu = new CraftingMenu(1, finder.getInventory(), access);
        var otherMenu = new CraftingMenu(2, other.getInventory(), access);
        var strong = PotionContents.createItemStack(Items.POTION, Potions.STRONG_POISON);
        var recipe = level.getServer().getRecipeManager().byKey(FangCrafting.RECIPE).orElseThrow();
        test.assertFalse(finder.getRecipeBook().contains(FangCrafting.RECIPE), "Recipe starts locked");
        fill(menu, strong, strong);
        test.assertTrue(menu.getSlot(0).getItem().isEmpty(), "Manual craft fails while locked");
        test.assertTrue(menu.quickMoveStack(finder, 0).isEmpty(), "Shift-click fails while locked");
        test.assertTrue(CrafterBlock.getPotentialResults(level, CraftingInput.of(3, 3,
            ingredients(strong, strong))).isEmpty(),
            "An automated crafter cannot craft the fang");

        var advance = level.getServer().getAdvancements().get(FangCrafting.RECIPE.identifier());
        finder.getAdvancements().award(advance, "found_fang");
        test.assertTrue(finder.getRecipeBook().contains(FangCrafting.RECIPE), "Advancement unlocks recipe");
        finder.resetRecipes(List.of(recipe));
        FangCrafting.syncRecipe(finder);
        test.assertTrue(finder.getRecipeBook().contains(FangCrafting.RECIPE), "Existing advancement is migrated");
        test.assertFalse(other.getRecipeBook().contains(FangCrafting.RECIPE), "Progress is per player");

        fill(otherMenu, strong, strong);
        test.assertTrue(otherMenu.getSlot(0).getItem().isEmpty(), "Another player's discovery grants no craft");
        fill(menu, strong, strong);
        test.assertTrue(menu.getSlot(0).getItem().is(VanillaIdeas.VENOM_FANG), "Full grid with two Poison II potions works");

        for (Holder<Potion> potion : List.of(Potions.POISON, Potions.LONG_POISON, Potions.WATER)) {
            fill(menu, strong, PotionContents.createItemStack(Items.POTION, potion));
            test.assertTrue(menu.getSlot(0).getItem().isEmpty(), "Wrong potion is rejected");
        }
        for (var item : List.of(Items.SPLASH_POTION, Items.LINGERING_POTION)) {
            fill(menu, PotionContents.createItemStack(item, Potions.STRONG_POISON), strong);
            test.assertTrue(menu.getSlot(0).getItem().isEmpty(), "Non-drinkable Poison II is rejected");
        }
        fill(menu, strong, strong);
        test.assertTrue(menu.quickMoveStack(finder, 0).is(VanillaIdeas.VENOM_FANG), "Discovered fang can be shift-crafted");
        finder.getInventory().setItem(9, PotionContents.createItemStack(Items.POTION, Potions.POISON));
        var supplies = ingredients(strong, strong);
        for (int index = 0; index < supplies.size(); index++) {
            finder.getInventory().setItem(10 + index, supplies.get(index));
        }
        menu.handlePlacement(false, false, recipe, level, finder.getInventory());
        test.assertTrue(menu.getSlot(0).getItem().is(VanillaIdeas.VENOM_FANG),
            "Recipe book chooses Poison II even when Poison I occupies an earlier inventory slot");
        test.succeed();
    }

    private static void fill(CraftingMenu menu, ItemStack leftPotion, ItemStack rightPotion) {
        var grid = ingredients(leftPotion, rightPotion);
        for (int index = 0; index < grid.size(); index++) {
            menu.getSlot(index + 1).set(grid.get(index));
        }
    }

    private static List<ItemStack> ingredients(ItemStack leftPotion, ItemStack rightPotion) {
        return List.of(
            leftPotion.copy(), new ItemStack(Items.IRON_INGOT), rightPotion.copy(),
            new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.EMERALD), new ItemStack(Items.GOLD_INGOT),
            new ItemStack(Items.LEATHER), new ItemStack(Items.STICK), new ItemStack(Items.LEATHER));
    }

    @GameTest
    public void anvilCombinesLevels(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.getAbilities().instabuild = false;
        player.giveExperienceLevels(100);
        var level = test.getLevel();
        var enchantment = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            .getOrThrow(VanillaIdeas.ANCIENT_VENOM);
        var anvil = new BlockPos(1, 1, 1);
        test.setBlock(anvil, Blocks.ANVIL);
        var menu = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(anvil)));
        for (int rank = 1; rank <= 3; rank++) {
            menu.getSlot(0).set(book(enchantment, rank));
            menu.getSlot(1).set(book(enchantment, rank));
            var combined = menu.getSlot(2).getItem();
            test.assertValueEqual(combined.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).getLevel(enchantment),
                Math.min(3, rank + 1), "Vanilla anvil combines equal levels up to III");
        }
        menu.getSlot(0).set(new ItemStack(VanillaIdeas.VENOM_FANG));
        menu.getSlot(1).set(book(enchantment, 3));
        test.assertValueEqual(EnchantmentHelper.getItemEnchantmentLevel(enchantment, menu.getSlot(2).getItem()),
            3, "Caustic Wound III applies to the fang");
        menu.getSlot(0).set(new ItemStack(Items.IRON_SWORD));
        test.assertTrue(menu.getSlot(2).getItem().isEmpty(), "Caustic Wound cannot apply to a sword");
        test.succeed();
    }

    private static ItemStack book(Holder<Enchantment> enchantment, int level) {
        var book = new ItemStack(Items.ENCHANTED_BOOK);
        EnchantmentHelper.updateEnchantments(book, enchantments -> enchantments.set(enchantment, level));
        return book;
    }
}
