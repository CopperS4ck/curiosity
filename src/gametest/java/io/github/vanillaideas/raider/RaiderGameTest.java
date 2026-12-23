package io.github.vanillaideas.raider;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import net.minecraft.world.level.GameType;

import java.util.List;

@SuppressWarnings("removal")
public final class RaiderGameTest {
    @GameTest
    public void reachUsesOnlyTheBlockInteractionAttribute(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var chestplate = Items.IRON_CHESTPLATE.getDefaultInstance();
        chestplate.enchant(test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            .getOrThrow(RaiderEnchantments.REACH), 1);
        double initialBlocks = player.blockInteractionRange();
        double initialEntities = player.entityInteractionRange();
        var mainHand = net.minecraft.world.entity.EquipmentSlot.MAINHAND;
        var chest = net.minecraft.world.entity.EquipmentSlot.CHEST;
        player.setItemSlot(mainHand, chestplate);
        player.tick();
        test.assertTrue(player.blockInteractionRange() == initialBlocks, "Holding a chestplate gives no bonus");
        player.setItemSlot(mainHand, net.minecraft.world.item.ItemStack.EMPTY);
        player.setItemSlot(chest, chestplate);
        player.tick();
        player.tick();
        test.assertTrue(player.blockInteractionRange() == initialBlocks + 2, "Reach adds two blocks once");
        test.assertTrue(player.entityInteractionRange() == initialEntities, "Entity reach stays at its original value");
        player.setItemSlot(mainHand, net.minecraft.world.item.ItemStack.EMPTY);
        player.setItemSlot(chest, net.minecraft.world.item.ItemStack.EMPTY);
        player.tick();
        test.assertTrue(player.blockInteractionRange() == initialBlocks, "Removing the chestplate removes its bonus");
        test.succeed();
    }

    @GameTest
    public void lastStandUsesAttackersHealth(GameTestHelper test) {
        var attacker = test.makeMockServerPlayerInLevel();
        var sword = Items.IRON_SWORD.getDefaultInstance();
        sword.enchant(test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            .getOrThrow(RaiderEnchantments.LAST_STAND), 1);
        float half = attacker.getMaxHealth() * 0.5F;
        attacker.setHealth(half);
        test.assertTrue(RaiderEnchantments.lastStand(attacker, sword, 10) == 10, "Exactly half health gives no bonus");
        attacker.setHealth(half - 1);
        attacker.setAbsorptionAmount(5);
        test.assertTrue(RaiderEnchantments.lastStand(attacker, sword, 10) == 13, "Absorption is not part of the health threshold");
        test.assertTrue(RaiderEnchantments.lastStand(attacker, Items.IRON_AXE.getDefaultInstance(), 10) == 10,
            "An unenchanted weapon gives no bonus");
        test.succeed();
    }

    @GameTest
    public void legacyHornMigratesWithoutRestoringUses(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var horn = RaiderContent.RAIDERS_HORN.getDefaultInstance();
        RaiderAbilityItem.setCharges(horn, 2);
        horn.inventoryTick(test.getLevel(), player, null);
        test.assertTrue(horn.getDamageValue() == 2 && horn.getMaxDamage() == 3
            && !horn.has(DataComponents.CUSTOM_MODEL_DATA), "Two previous uses are carried into damage");
        var input = CraftingInput.of(2, 1, List.of(horn, RaiderContent.RAIDERS_HORN.getDefaultInstance()));
        test.assertTrue(!RepairItemRecipe.INSTANCE.matches(input, test.getLevel()), "Two horns cannot be combined");
        test.succeed();
    }
}
