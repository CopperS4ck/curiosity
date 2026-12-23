package io.github.vanillaideas.mimic;

import io.github.vanillaideas.raider.RaiderContent;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

public final class StoneMimicGameTest {
    @GameTest
    public void passagePreservesBlockAndLosesMarkOnReplacement(GameTestHelper test) {
        var world = test.getLevel();
        var pos = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = world.getChunkAt(pos);
        var stone = Blocks.STONE.defaultBlockState();
        world.setBlockAndUpdate(pos, stone);
        test.assertTrue(MimicPassages.mark(chunk, pos, stone), "Stone becomes a passage");
        test.assertTrue(world.getBlockState(pos) == stone, "Original block remains intact");
        test.assertTrue(stone.getCollisionShape(world, pos).isEmpty(), "Passage is passable");
        test.assertFalse(stone.isSuffocating(world, pos), "Passage does not suffocate");
        test.assertFalse(MimicPassages.mark(chunk, pos, stone), "Cannot mark the same passage twice");
        world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        world.setBlockAndUpdate(pos, stone);
        test.assertFalse(stone.getCollisionShape(world, pos).isEmpty(), "Replacement does not inherit passage");
        test.succeed();
    }

    @GameTest
    public void rubyProvidesRegisteredArmorTrim(GameTestHelper test) {
        var material = RaiderContent.RUBY.getDefaultInstance().get(DataComponents.PROVIDES_TRIM_MATERIAL);
        test.assertTrue(material != null && material.is(RaiderContent.RUBY_TRIM), "Ruby provides ruby armor trim");
        test.succeed();
    }
}
