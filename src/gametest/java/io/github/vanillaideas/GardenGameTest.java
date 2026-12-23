package io.github.vanillaideas;

import java.util.Objects;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;

public final class GardenGameTest {
    @GameTest
    @SuppressWarnings("removal")
    public void mossyRecipesAreRegisteredAndUnlock(GameTestHelper test) {
        var server = test.getLevel().getServer();
        var player = test.makeMockServerPlayerInLevel();
        for (String color : new String[]{"pale", "red"}) {
            for (String stone : new String[]{"cobblestone", "stone_brick"}) {
                String prefix = color + "_mossy_" + stone;
                assertRecipeUnlock(test, server, player, stone.equals("stone_brick") ? prefix + "s" : prefix);
                for (String shape : new String[]{"slab", "stairs", "wall"}) {
                    assertRecipeUnlock(test, server, player, prefix + "_" + shape);
                    assertRecipeUnlock(test, server, player, prefix + "_" + shape + "_stonecutting");
                }
            }
        }
        test.succeed();
    }

    private static void assertRecipeUnlock(GameTestHelper test, MinecraftServer server, ServerPlayer player, String name) {
        var recipe = ResourceKey.create(Registries.RECIPE, VanillaIdeas.id(name));
        test.assertTrue(server.getRecipeManager().byKey(recipe).isPresent(), "Recipe exists for " + name);
        var advancement = server.getAdvancements().get(VanillaIdeas.id("recipes/building_blocks/" + name));
        test.assertTrue(advancement != null, "Unlock advancement exists for " + name);
        test.assertFalse(player.getRecipeBook().contains(recipe), "Recipe starts locked for " + name);
        player.getAdvancements().award(Objects.requireNonNull(advancement), "has_ingredient");
        test.assertTrue(player.getRecipeBook().contains(recipe), "Advancement unlocks " + name);
    }

    @GameTest
    public void mossySlabsDropTheNumberOfPlacedLayers(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(1, 1, 1));
        for (String color : new String[]{"pale", "red"}) {
            for (String material : new String[]{"cobblestone", "stone_brick"}) {
                var id = VanillaIdeas.id(color + "_mossy_" + material + "_slab");
                Block block = BuiltInRegistries.BLOCK.getOptional(id).orElseThrow();
                for (SlabType type : SlabType.values()) {
                    var state = block.defaultBlockState().setValue(SlabBlock.TYPE, type);
                    var drops = Block.getDrops(state, level, pos, null, null, ItemStack.EMPTY);
                    test.assertTrue(drops.stream().allMatch(stack -> stack.is(block.asItem())), "Drops are the slab at " + id);
                    test.assertValueEqual(drops.stream().mapToInt(ItemStack::getCount).sum(),
                        type == SlabType.DOUBLE ? 2 : 1, "Drop count for " + type + " at " + id);
                }
            }
        }
        test.succeed();
    }
}
