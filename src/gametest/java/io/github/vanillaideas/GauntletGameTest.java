package io.github.vanillaideas;

import io.github.vanillaideas.gauntlet.Gauntlets;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class GauntletGameTest {
    @GameTest
    public void gauntletSupportsMiningAndSilkTouch(GameTestHelper test) {
        var gauntlet = new ItemStack(Gauntlets.NETHERITE_GAUNTLET);
        for (var block : new Block[]{
            Blocks.OBSIDIAN, Blocks.OAK_LOG, Blocks.DIRT, Blocks.COBWEB
        }) {
            var state = block.defaultBlockState();
            test.assertTrue(gauntlet.isCorrectToolForDrops(state), "Correct tool for " + block);
            test.assertTrue(gauntlet.getDestroySpeed(state) > 1, "Accelerated mining for " + block);
        }
        var silkTouch = test.getLevel().registryAccess()
            .lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH);
        test.assertTrue(silkTouch.value().canEnchant(gauntlet), "Silk Touch accepts the gauntlet");
        test.succeed();
    }
}
