package io.github.vanillaideas.mining;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

@SuppressWarnings("removal")
public final class MiningGameTest {
    @GameTest
    public void stickinessKeepsExperienceAsOrbsNearTheMiner(GameTestHelper test) {
        var player = player(test);
        equip(test, player, Items.DIAMOND_PICKAXE, Stickiness.KEY);
        BlockPos ore = set(test, 1, 8, 1, Blocks.NETHER_QUARTZ_ORE);
        player.snapTo(ore.getX() + 4.5, ore.getY(), ore.getZ() + 0.5, 0, 0);
        test.assertTrue(player.gameMode.destroyBlock(ore), "Quartz ore was mined");
        test.assertTrue(!test.getLevel().getEntitiesOfClass(ExperienceOrb.class, player.getBoundingBox().inflate(1)).isEmpty(),
            "The experience is still a vanilla orb near the miner");
        test.assertTrue(test.getLevel().getEntitiesOfClass(ExperienceOrb.class, new AABB(ore).inflate(1)).isEmpty(),
            "The ore does not also spawn experience at the original position");
        test.succeed();
    }

    @GameTest
    public void stickinessCollectsSmeltedDropAndKeepsOverflow(GameTestHelper test) {
        var player = player(test);
        equip(test, player, Items.DIAMOND_PICKAXE, MiningEnchantments.CRUCIBLE, Stickiness.KEY);
        var inventory = player.getInventory();
        for (int slot = 1; slot < net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE; slot++) {
            inventory.setItem(slot, new ItemStack(Items.COBBLESTONE, slot == 1 ? 44 : 64));
        }
        var stack = new ItemStack(Items.COBBLESTONE, 64);
        Stickiness.collect(player, stack);
        test.assertTrue(stack.getCount() == 44 && inventory.getItem(1).getCount() == 64,
            "Only twenty items fit and forty-four remain for the original drop");
        inventory.setItem(1, ItemStack.EMPTY);
        BlockPos ore = set(test, 1, 8, 1, Blocks.IRON_ORE);
        test.assertTrue(player.gameMode.destroyBlock(ore), "Ore was mined");
        test.assertTrue(inventory.getItem(1).is(Items.IRON_INGOT) && inventory.getItem(1).getCount() == 1,
            "Stickiness collects the result of Crucible smelting");
        test.assertTrue(test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(ore).inflate(2)).isEmpty(),
            "The collected ingot was not also spawned");
        test.succeed();
    }

    @GameTest
    public void fortuneAndCrucibleUseVanillaDrops(GameTestHelper test) {
        var player = player(test);
        var tool = equip(test, player, Items.DIAMOND_PICKAXE, MiningEnchantments.VEIN_MINER, MiningEnchantments.CRUCIBLE);
        tool.enchant(test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE), 3);
        BlockPos first = set(test, 1, 8, 1, Blocks.IRON_ORE);
        BlockPos second = set(test, 2, 9, 2, Blocks.DEEPSLATE_IRON_ORE);
        BlockPos other = set(test, 3, 9, 2, Blocks.COPPER_ORE);
        test.assertTrue(player.gameMode.destroyBlock(first), "Root mine succeeds");
        test.assertTrue(test.getLevel().getBlockState(second).isAir(), "Corner connection includes the deepslate ore");
        test.assertTrue(test.getLevel().getBlockState(other).is(Blocks.COPPER_ORE), "Adjacent copper is excluded");
        var drops = test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(first).inflate(4));
        int ingots = drops.stream().filter(drop -> drop.getItem().is(Items.IRON_INGOT))
            .mapToInt(drop -> drop.getItem().getCount()).sum();
        test.assertTrue(ingots >= 2 && ingots <= 8 && drops.stream().allMatch(drop -> drop.getItem().is(Items.IRON_INGOT)),
            "Fortune-adjusted raw iron is replaced with exactly its smelted yield");
        test.assertValueEqual(tool.getDamageValue(), 2, "Both ores wear the pick once");
        test.succeed();
    }

    @GameTest
    public void crucibleSmeltsShovelDropsAcrossExcavation(GameTestHelper test) {
        var player = player(test);
        var shovel = equip(test, player, Items.DIAMOND_SHOVEL, MiningEnchantments.CRUCIBLE, MiningEnchantments.EXCAVATOR);
        var crucible = test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(MiningEnchantments.CRUCIBLE);
        test.assertTrue(crucible.value().canEnchant(shovel), "Books can apply Crucible to shovels");
        set(test, 1, 7, 1, Blocks.STONE);
        set(test, 2, 7, 1, Blocks.STONE);
        var sand = set(test, 1, 8, 1, Blocks.SAND);
        set(test, 2, 8, 1, Blocks.RED_SAND);
        set(test, 1, 8, 2, Blocks.CLAY);
        set(test, 2, 8, 2, Blocks.DIRT);
        test.assertTrue(MiningEnchantments.breakBlock(player, test.getLevel(), sand, net.minecraft.core.Direction.UP,
            player.gameMode::destroyBlock), "The shovel mines the area");
        var items = test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(sand).inflate(4))
            .stream().map(ItemEntity::getItem).toList();
        test.assertValueEqual(items.stream().filter(stack -> stack.is(Items.GLASS)).mapToInt(ItemStack::getCount).sum(),
            2, "Both kinds of sand produce glass");
        test.assertValueEqual(items.stream().filter(stack -> stack.is(Items.BRICK)).mapToInt(ItemStack::getCount).sum(),
            4, "All four clay balls are fired");
        test.assertTrue(items.stream().anyMatch(stack -> stack.is(Items.DIRT)), "Drops without a furnace recipe are preserved");
        test.succeed();
    }

    @GameTest
    public void silkShiftAndBrokenTool(GameTestHelper test) {
        var player = player(test);
        var tool = equip(test, player, Items.DIAMOND_PICKAXE, MiningEnchantments.VEIN_MINER, Enchantments.SILK_TOUCH);
        BlockPos first = set(test, 1, 8, 1, Blocks.IRON_ORE);
        BlockPos second = set(test, 2, 8, 1, Blocks.IRON_ORE);
        player.setShiftKeyDown(true);
        player.gameMode.destroyBlock(first);
        test.assertTrue(test.getLevel().getBlockState(second).is(Blocks.IRON_ORE), "Shift suspends vein mining");
        player.setShiftKeyDown(false);
        BlockPos third = set(test, 3, 8, 1, Blocks.IRON_ORE);
        tool.setDamageValue(tool.getMaxDamage() - 1);
        player.gameMode.destroyBlock(second);
        test.assertTrue(player.getMainHandItem().isEmpty() && test.getLevel().getBlockState(third).is(Blocks.IRON_ORE),
            "An exhausted tool stops the operation");
        var drops = test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(first).inflate(4));
        test.assertTrue(drops.size() == 2 && drops.stream().allMatch(drop -> drop.getItem().is(Blocks.IRON_ORE.asItem())),
            "Silk Touch yields the original ore blocks");
        test.succeed();
    }

    @GameTest(padding = 12)
    public void veinLimitAndToolTier(GameTestHelper test) {
        var player = player(test);
        equip(test, player, Items.WOODEN_PICKAXE, MiningEnchantments.VEIN_MINER);
        BlockPos first = set(test, 0, 10, 0, Blocks.DIAMOND_ORE);
        BlockPos second = set(test, 1, 10, 0, Blocks.DIAMOND_ORE);
        player.gameMode.destroyBlock(first);
        test.assertTrue(test.getLevel().getBlockState(second).is(Blocks.DIAMOND_ORE), "Incorrect tool cannot mine a vein");

        var tool = equip(test, player, Items.DIAMOND_PICKAXE, MiningEnchantments.VEIN_MINER);
        var start = test.absolutePos(new BlockPos(0, 12, 0));
        var positions = BlockPos.betweenClosedStream(start, start.offset(4, 2, 4)).map(BlockPos::immutable).toList();
        positions.forEach(pos -> test.getLevel().setBlockAndUpdate(pos, Blocks.COAL_ORE.defaultBlockState()));
        player.gameMode.destroyBlock(start);
        long mined = positions.stream().filter(pos -> test.getLevel().getBlockState(pos).isAir()).count();
        test.assertValueEqual(mined, 64L, "Vein limit includes the original block");
        test.assertValueEqual(tool.getDamageValue(), 64, "Wear is charged per mined block");
        test.succeed();
    }

    @GameTest
    public void lumberjackTwoByTwoAndPlacedLogs(GameTestHelper test) {
        var player = player(test);
        var axe = equip(test, player, Items.DIAMOND_AXE, MiningEnchantments.LUMBERJACK);
        for (int x = 1; x <= 2; x++) {
            for (int z = 1; z <= 2; z++) {
                set(test, x, 7, z, Blocks.DIRT);
                set(test, x, 8, z, Blocks.SPRUCE_LOG);
                set(test, x, 9, z, Blocks.SPRUCE_LOG);
                set(test, x, 10, z, Blocks.SPRUCE_LEAVES);
            }
        }
        var decoration = test.absolutePos(new BlockPos(0, 10, 1));
        test.getLevel().setBlockAndUpdate(decoration, Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT, true));
        var buildLog = set(test, 3, 9, 1, Blocks.SPRUCE_LOG);
        TreeHarvest.markPlaced(test.getLevel(), buildLog, Blocks.SPRUCE_LOG.defaultBlockState());
        player.gameMode.destroyBlock(test.absolutePos(new BlockPos(1, 8, 1)));
        test.assertValueEqual(axe.getDamageValue(), 8, "All eight logs of the rooted 2x2 stem are harvested");
        test.assertTrue(test.getLevel().getBlockState(buildLog).is(Blocks.SPRUCE_LOG), "Player-placed attached wood survives");
        test.assertTrue(test.getBlockState(new BlockPos(1, 10, 1)).isAir(), "Owned canopy is removed immediately");
        test.assertTrue(test.getLevel().getBlockState(decoration).is(Blocks.SPRUCE_LEAVES), "Persistent decorative leaves survive");
        test.succeed();
    }

    @GameTest
    public void touchingTreesAreNotMerged(GameTestHelper test) {
        var player = player(test);
        equip(test, player, Items.DIAMOND_AXE, MiningEnchantments.LUMBERJACK);
        var start = set(test, 1, 8, 1, Blocks.OAK_LOG);
        var other = set(test, 4, 8, 1, Blocks.OAK_LOG);
        set(test, 1, 7, 1, Blocks.DIRT);
        set(test, 4, 7, 1, Blocks.DIRT);
        for (int x = 1; x <= 4; x++) {
            set(test, x, 9, 1, Blocks.OAK_LOG);
            set(test, x, 10, 1, Blocks.OAK_LEAVES);
        }
        player.gameMode.destroyBlock(start);
        test.assertTrue(test.getLevel().getBlockState(other).is(Blocks.OAK_LOG), "Touching independent trees are not cut together");
        test.succeed();
    }

    @GameTest(padding = 12)
    public void lumberjackFindsAnUnevenTwoByTwoTrunk(GameTestHelper test) {
        var player = player(test);
        var axe = equip(test, player, Items.DIAMOND_AXE, MiningEnchantments.LUMBERJACK);
        for (int x = 1; x <= 2; x++) {
            for (int z = 1; z <= 2; z++) {
                set(test, x, x == z ? 7 : 6, z, Blocks.DIRT);
                set(test, x, 8, z, Blocks.DARK_OAK_LOG);
                set(test, x, 9, z, Blocks.DARK_OAK_LOG);
                set(test, x, 10, z, Blocks.DARK_OAK_LEAVES);
            }
        }
        player.gameMode.destroyBlock(test.absolutePos(new BlockPos(1, 8, 1)));
        test.assertValueEqual(axe.getDamageValue(), 8, "A 2x2 trunk with only two soil contacts is harvested");
        test.succeed();
    }

    @GameTest(padding = 12)
    public void lumberjackFollowsMangroveRootsAcrossAndDown(GameTestHelper test) {
        var player = player(test);
        var axe = equip(test, player, Items.DIAMOND_AXE, MiningEnchantments.LUMBERJACK);
        set(test, 1, 6, 1, Blocks.MANGROVE_ROOTS);
        set(test, 2, 5, 1, Blocks.MUDDY_MANGROVE_ROOTS);
        set(test, 2, 4, 1, Blocks.MUD);
        var start = set(test, 1, 7, 1, Blocks.MANGROVE_LOG);
        var trunk = set(test, 1, 8, 1, Blocks.MANGROVE_LOG);
        var branch = set(test, 2, 9, 1, Blocks.MANGROVE_LOG);
        set(test, 1, 9, 1, Blocks.MANGROVE_LEAVES);
        set(test, 2, 10, 1, Blocks.MANGROVE_LEAVES);
        set(test, 3, 9, 1, Blocks.MANGROVE_LEAVES);
        player.gameMode.destroyBlock(start);
        test.assertTrue(test.getLevel().getBlockState(trunk).isAir() && test.getLevel().getBlockState(branch).isAir(),
            "Sloping logs are found above the offset roots");
        test.assertValueEqual(axe.getDamageValue(), 3, "Only the three logs wear the axe");
        test.assertTrue(test.getBlockState(new BlockPos(1, 6, 1)).is(Blocks.MANGROVE_ROOTS), "Roots remain in place");
        test.succeed();
    }

    @GameTest(padding = 12)
    public void lumberjackLeavesAnUnmarkedAttachedBeamIntact(GameTestHelper test) {
        var player = player(test);
        equip(test, player, Items.DIAMOND_AXE, MiningEnchantments.LUMBERJACK);
        set(test, 1, 7, 1, Blocks.DIRT);
        var start = set(test, 1, 8, 1, Blocks.OAK_LOG);
        var trunk = set(test, 1, 9, 1, Blocks.OAK_LOG);
        set(test, 1, 10, 1, Blocks.OAK_LEAVES);
        set(test, 0, 9, 1, Blocks.OAK_LEAVES);
        set(test, 1, 9, 2, Blocks.OAK_LEAVES);
        for (int x = 2; x <= 6; x++) {
            set(test, x, 9, 1, Blocks.OAK_LOG);
        }
        player.gameMode.destroyBlock(start);
        test.assertTrue(test.getLevel().getBlockState(trunk).is(Blocks.OAK_LOG), "An ambiguous tree and beam only lose the selected log");
        test.assertTrue(test.getBlockState(new BlockPos(6, 9, 1)).is(Blocks.OAK_LOG), "The unmarked beam survives");
        test.succeed();
    }

    @GameTest(padding = 12)
    public void lumberjackKeepsTheStandingTreesSharedCanopy(GameTestHelper test) {
        var player = player(test);
        equip(test, player, Items.DIAMOND_AXE, MiningEnchantments.LUMBERJACK);
        for (int x : new int[]{1, 5}) {
            set(test, x, 7, 1, Blocks.DIRT);
            set(test, x, 8, 1, Blocks.OAK_LOG);
            set(test, x, 9, 1, Blocks.OAK_LOG);
            set(test, x, 9, 2, Blocks.OAK_LEAVES);
            set(test, x, 10, 1, Blocks.OAK_LEAVES);
        }
        var own = set(test, 2, 9, 1, Blocks.OAK_LEAVES);
        var tie = set(test, 3, 9, 1, Blocks.OAK_LEAVES);
        var other = set(test, 4, 9, 1, Blocks.OAK_LEAVES);
        player.gameMode.destroyBlock(test.absolutePos(new BlockPos(1, 8, 1)));
        test.assertTrue(test.getLevel().getBlockState(own).isAir(), "The felled tree's side of the crown is removed");
        test.assertTrue(test.getLevel().getBlockState(tie).is(Blocks.OAK_LEAVES), "Equidistant leaves survive");
        test.assertTrue(test.getLevel().getBlockState(other).is(Blocks.OAK_LEAVES), "The standing tree keeps its side");
        test.assertTrue(test.getBlockState(new BlockPos(5, 8, 1)).is(Blocks.OAK_LOG), "The standing trunk is not harvested");
        test.succeed();
    }

    @GameTest
    public void enchantmentsAreAvailableInCreativeOnly(GameTestHelper test) {
        var level = test.getLevel();
        var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var silk = enchantments.getOrThrow(Enchantments.SILK_TOUCH);
        var crucible = enchantments.getOrThrow(MiningEnchantments.CRUCIBLE);
        test.assertTrue(!Enchantment.areCompatible(silk, crucible), "Crucible conflicts with Silk Touch");
        net.minecraft.world.item.CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), true, level.registryAccess());
        for (var key : List.of(MiningEnchantments.VEIN_MINER, MiningEnchantments.CRUCIBLE, MiningEnchantments.LUMBERJACK)) {
            var holder = enchantments.getOrThrow(key);
            test.assertTrue(!holder.is(net.minecraft.tags.EnchantmentTags.IN_ENCHANTING_TABLE), "Absent from enchanting table");
            var book = net.minecraft.world.item.enchantment.EnchantmentHelper.createBook(
                new net.minecraft.world.item.enchantment.EnchantmentInstance(holder, 1));
            var tab = net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.getValue(
                io.github.vanillaideas.VanillaIdeas.id("items"));
            test.assertTrue(tab.contains(book) && tab.getDisplayItems().stream()
                .anyMatch(stack -> ItemStack.isSameItemSameComponents(stack, book)), "Book is visible in the mod tab and search");
        }
        test.succeed();
    }

    @GameTest
    public void unbreakingAndMendingKeepVanillaWearRules(GameTestHelper test) {
        var player = player(test);
        var pick = equip(test, player, Items.DIAMOND_PICKAXE, MiningEnchantments.VEIN_MINER, Enchantments.UNBREAKING);
        var enchantments = test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        pick.enchant(enchantments.getOrThrow(Enchantments.UNBREAKING), 3);
        pick.enchant(enchantments.getOrThrow(Enchantments.MENDING), 1);
        pick.setDamageValue(30);
        var first = test.absolutePos(new BlockPos(1, 8, 1));
        var positions = BlockPos.betweenClosedStream(first, first.offset(6, 1, 2)).map(BlockPos::immutable).toList();
        positions.forEach(pos -> test.getLevel().setBlockAndUpdate(pos, Blocks.IRON_ORE.defaultBlockState()));
        player.gameMode.destroyBlock(first);
        test.assertTrue(pick.getDamageValue() >= 30 && pick.getDamageValue() < 30 + positions.size(),
            "Unbreaking reduces wear without skipping blocks");
        test.assertTrue(positions.stream().allMatch(pos -> test.getLevel().getBlockState(pos).isAir()), "Entire vein was mined");
        int damaged = pick.getDamageValue();
        new net.minecraft.world.entity.ExperienceOrb(test.getLevel(), player.getX(), player.getY(), player.getZ(), 5)
            .playerTouch(player);
        test.assertValueEqual(pick.getDamageValue(), damaged - 10, "Vanilla Mending converts 5 XP into 10 durability");
        test.succeed();
    }
    @GameTest(maxTicks = 100, padding = 12)
    public void batchedVeinsPerformanceSample(GameTestHelper test) {
        var player = player(test);
        equip(test, player, Items.DIAMOND_PICKAXE, MiningEnchantments.VEIN_MINER);
        var origins = new java.util.ArrayList<BlockPos>(24);
        for (int vein = 0; vein < 24; vein++) {
            BlockPos origin = test.absolutePos(new BlockPos(0, 12 + vein * 3, 0));
            origins.add(origin);
            BlockPos.betweenClosed(origin, origin.offset(7, 0, 7)).forEach(pos ->
                test.getLevel().setBlockAndUpdate(pos, Blocks.COAL_ORE.defaultBlockState()));
        }
        long[] batchNanos = new long[6];
        for (int round = 0; round < batchNanos.length; round++) {
            final int index = round;
            test.runAfterDelay(5 + round, () -> {
                long before = System.nanoTime();
                for (int vein = 0; vein < 4; vein++) {
                    BlockPos origin = origins.get(index * 4 + vein);
                    test.assertTrue(player.gameMode.destroyBlock(origin), "The test vein activates");
                }
                batchNanos[index] = System.nanoTime() - before;
            });
        }
        test.runAfterDelay(40, () -> {
            test.assertValueEqual(player.getMainHandItem().getDamageValue(), 1536, "24 veins mined 1536 blocks");
            java.util.Arrays.sort(batchNanos);
            var server = test.getLevel().getServer();
            double mspt = server.getAverageTickTimeNanos() / 1_000_000.0;
            com.mojang.logging.LogUtils.getLogger().info(
                "Mining sample: 4x64 blocks per tick, median batch {} ms, rolling server {} MSPT, estimated {} TPS",
                batchNanos[3] / 1_000_000.0, mspt, Math.min(20.0, 1000.0 / mspt));
            test.succeed();
        });
    }
    private static ServerPlayer player(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.getAbilities().instabuild = false;
        return player;
    }

    private static ItemStack equip(GameTestHelper test, ServerPlayer player, Item item, ResourceKey<Enchantment> first) {
        return equip(test, player, item, List.of(first));
    }

    private static ItemStack equip(GameTestHelper test, ServerPlayer player, Item item, ResourceKey<Enchantment> first,
                                   ResourceKey<Enchantment> second) {
        return equip(test, player, item, List.of(first, second));
    }

    private static ItemStack equip(GameTestHelper test, ServerPlayer player, Item item, List<ResourceKey<Enchantment>> keys) {
        var stack = new ItemStack(item);
        var enchantments = test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        keys.forEach(key -> stack.enchant(enchantments.getOrThrow(key), 1));
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack;
    }

    private static BlockPos set(GameTestHelper test, int x, int y, int z, Block block) {
        BlockPos pos = test.absolutePos(new BlockPos(x, y, z));
        test.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        return pos;
    }
}
