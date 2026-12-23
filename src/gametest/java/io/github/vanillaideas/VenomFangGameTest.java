package io.github.vanillaideas;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.structures.JungleTemplePiece;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

@SuppressWarnings("removal")
public final class VenomFangGameTest {
    @GameTest(maxTicks = 360)
    public void mainHandDamageAndCooldown(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.getAbilities().instabuild = false;
        Vec3 origin = test.absoluteVec(new Vec3(0.5, 1, 0.5));
        player.snapTo(origin.x, origin.y, origin.z, 0, 12);
        var cow = test.spawnWithNoFreeWill(EntityTypes.COW, 0.5F, 1, 2.25F);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        cow.setHealth(40);
        cow.setNoGravity(true);
        var fang = new ItemStack(VanillaIdeas.VENOM_FANG);
        player.setItemInHand(InteractionHand.MAIN_HAND, fang);
        var advancement = test.getLevel().getServer().getAdvancements().get(VanillaIdeas.id("venom_fang"));
        player.attack(cow);
        test.assertValueEqual(cow.getHealth(), 28F, "Main hand deals 12 HP");
        test.assertValueEqual(fang.getMaxDamage(), 32, "Fang shares the durability of a golden sword");
        test.assertValueEqual(fang.getDamageValue(), 1, "One successful hit uses one durability");
        var enchantments = test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        for (var key : java.util.List.of(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING,
            net.minecraft.world.item.enchantment.Enchantments.MENDING)) {
            test.assertTrue(enchantments.getOrThrow(key).value().canEnchant(fang), "Fang accepts " + key.identifier());
        }

        var secondFang = new ItemStack(VanillaIdeas.VENOM_FANG);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        player.setItemInHand(InteractionHand.OFF_HAND, secondFang);
        test.assertTrue(player.getCooldowns().isOnCooldown(secondFang), "Cooldown is shared by both hands and stacks");
        test.assertFalse(VenomFang.strike(player, cow, InteractionHand.OFF_HAND), "Cooling down prevents another hit");

        // This embedded player has no client packets to drive its cooldown ticker.
        for (int tick = 0; tick < 299; tick++) {
            player.getCooldowns().tick();
        }
        test.assertTrue(player.getCooldowns().isOnCooldown(secondFang), "Cooldown remains active at tick 299");
        player.getCooldowns().tick();
        test.assertFalse(player.getCooldowns().isOnCooldown(secondFang), "Cooldown expires at tick 300");

        test.runAfterDelay(105, () -> {
            test.assertTrue(player.getAdvancements().getOrStartProgress(advancement).isDone(),
                "Receiving the fang grants its advancement");
            test.assertValueEqual(cow.getHealth(), 26F, "Base poison deals 2 HP total");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 360)
    public void offhandTakesPriorityUntilCooldown(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        Vec3 origin = test.absoluteVec(new Vec3(0.5, 1, 0.5));
        player.snapTo(origin.x, origin.y, origin.z, 0, 12);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        var fang = new ItemStack(VanillaIdeas.VENOM_FANG);
        player.setItemInHand(InteractionHand.OFF_HAND, fang);
        var first = test.spawnWithNoFreeWill(EntityTypes.COW, 0.5F, 1, 2.25F);
        var second = test.spawnWithNoFreeWill(EntityTypes.COW, 1.5F, 1, 2.25F);
        for (var cow : java.util.List.of(first, second)) {
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
            cow.setHealth(40);
        }

        player.attack(first);
        test.assertValueEqual(first.getHealth(), 28F, "Ready offhand fang takes priority over the sword");
        test.assertTrue(player.getCooldowns().isOnCooldown(fang), "Offhand hit starts the fang cooldown");
        player.attack(second);
        test.assertTrue(second.getHealth() < 40F && second.getHealth() > 28F,
            "During fang cooldown the iron sword deals its regular damage");
        test.succeed();
    }

    @GameTest(maxTicks = 360)
    public void offhandWithCausticWound(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        Vec3 origin = test.absoluteVec(new Vec3(0.5, 1, 0.5));
        player.snapTo(origin.x, origin.y, origin.z, 0, 12);
        var cow = test.spawnWithNoFreeWill(EntityTypes.COW, 0.5F, 1, 2.25F);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        cow.setHealth(40);
        cow.setNoGravity(true);
        var fang = new ItemStack(VanillaIdeas.VENOM_FANG);
        fang.enchant(test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            .getOrThrow(VanillaIdeas.ANCIENT_VENOM), 1);
        fang.set(DataComponents.CUSTOM_NAME, Component.literal("  нАСТОЯЩИЙ НОЖ  "));
        test.assertTrue(VenomFang.isRealKnife(fang), "Russian alias ignores case and outer whitespace");
        fang.set(DataComponents.CUSTOM_NAME, Component.literal(" Real Knife "));
        test.assertTrue(VenomFang.isRealKnife(fang), "English alias activates the same variant");
        fang.remove(DataComponents.CUSTOM_NAME);
        test.assertFalse(VenomFang.isRealKnife(fang), "Removing the alias restores the base variant");

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        player.setItemInHand(InteractionHand.OFF_HAND, fang);
        var use = fang.getItem().use(test.getLevel(), player, InteractionHand.OFF_HAND);
        var interact = fang.getItem().interactLivingEntity(fang, player, cow, InteractionHand.OFF_HAND);
        test.assertFalse(use.consumesAction() || interact.consumesAction(), "Offhand right click passes through");
        test.assertValueEqual(cow.getHealth(), 40F, "Offhand right click does not deal damage");
        test.assertFalse(player.getCooldowns().isOnCooldown(fang), "Offhand right click does not start cooldown");
        player.attack(cow);
        test.assertValueEqual(cow.getHealth(), 28F, "Offhand left click deals 12 HP");
        test.runAfterDelay(105, () -> {
            test.assertValueEqual(cow.getHealth(), 24F, "Caustic Wound I deals 4 HP total");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 150)
    public void higherPoisonLevels(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        Vec3 origin = test.absoluteVec(new Vec3(0.5, 1, 0.5));
        player.snapTo(origin.x, origin.y, origin.z, 0, 12);
        var enchantment = test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            .getOrThrow(VanillaIdeas.ANCIENT_VENOM);
        test.assertValueEqual(enchantment.value().getMaxLevel(), 3, "Caustic Wound caps at III");
        var second = test.spawnWithNoFreeWill(EntityTypes.COW, 0.5F, 1F, 1.5F);
        var third = test.spawnWithNoFreeWill(EntityTypes.COW, 1.5F, 1F, 1.5F);
        int level = 2;
        for (var target : java.util.List.of(second, third)) {
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
            target.setHealth(40);
            target.setNoGravity(true);
            player.getCooldowns().removeCooldown(FangCrafting.RECIPE.identifier());
            var weapon = new ItemStack(VanillaIdeas.VENOM_FANG);
            weapon.enchant(enchantment, level++);
            player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
            test.assertTrue(VenomFang.strike(player, target, InteractionHand.MAIN_HAND), "Fang lands a hit");
        }
        test.runAfterDelay(105, () -> {
            test.assertValueEqual(second.getHealth(), 22F, "Caustic Wound II deals 6 HP poison");
            test.assertValueEqual(third.getHealth(), 20F, "Caustic Wound III deals 8 HP poison");
            test.succeed();
        });
    }

    @GameTest
    public void hiddenTempleLoot(GameTestHelper test) {
        var level = test.getLevel();
        var tables = level.getServer().reloadableRegistries();
        var hidden = tables.getLootTable(ResourceKey.create(Registries.LOOT_TABLE,
            VanillaIdeas.id("chests/jungle_temple_hidden")));
        var vanilla = tables.getLootTable(BuiltInLootTables.JUNGLE_TEMPLE);
        var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
            .create(LootContextParamSets.CHEST);
        int fangs = 0;
        int books = 0;
        var levels = new java.util.HashSet<Integer>();
        var enchantment = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            .getOrThrow(VanillaIdeas.ANCIENT_VENOM);
        var random = new java.util.Random(0xFA09L);
        for (int i = 0; i < 512; i++) {
            long seed = random.nextLong();
            for (ItemStack stack : hidden.getRandomItems(params, seed)) {
                if (stack.is(VanillaIdeas.VENOM_FANG)) {
                    fangs++;
                }
                if (stack.is(Items.ENCHANTED_BOOK)) {
                    var stored = stack.get(DataComponents.STORED_ENCHANTMENTS);
                    if (stored != null && stored.getLevel(enchantment) > 0) {
                        books++;
                        levels.add(stored.getLevel(enchantment));
                    }
                }
            }
            test.assertFalse(vanilla.getRandomItems(params, seed).stream().anyMatch(s -> s.is(VanillaIdeas.VENOM_FANG)),
                "The ordinary temple chest has no fang");
        }
        test.assertValueInBetween(125, fangs, 215, "Hidden chest fangs over 512 seeds");
        test.assertValueInBetween(15, books, 80, "Caustic Wound books over 512 seeds");
        test.assertValueEqual(levels, java.util.Set.of(1, 2, 3), "Books drop at all three levels");
        test.succeed();
    }

    @GameTest(padding = 24)
    public void templeUsesTheHiddenLootTable(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(new BlockPos(0, 0, 0));
        var random = RandomSource.create(33);
        var temple = new JungleTemplePiece(random, origin.getX(), origin.getZ());
        temple.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
            random, BoundingBox.infinite(), ChunkPos.containing(origin), origin);
        var box = temple.getBoundingBox();
        int ordinaryChests = 0;
        int hiddenChests = 0;
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY() - 4, box.minZ(),
            box.maxX(), box.maxY(), box.maxZ())) {
            if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest && chest.getLootTable() != null) {
                if (chest.getLootTable().equals(BuiltInLootTables.JUNGLE_TEMPLE)) {
                    ordinaryChests++;
                } else if (chest.getLootTable().identifier().equals(VanillaIdeas.id("chests/jungle_temple_hidden"))) {
                    hiddenChests++;
                }
            }
        }
        test.assertValueEqual(ordinaryChests, 1, "Temple generates one ordinary chest");
        test.assertValueEqual(hiddenChests, 1, "Temple generates one chest with the fang loot table");
        test.succeed();
    }
}
