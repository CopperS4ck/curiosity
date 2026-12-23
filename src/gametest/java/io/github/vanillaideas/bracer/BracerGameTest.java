package io.github.vanillaideas.bracer;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.util.RandomSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.piglin.PiglinBruteAi;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

@SuppressWarnings("removal")
public final class BracerGameTest {
    @GameTest(maxTicks = 50)
    public void parryWindowCooldownAndStunExpireOnTime(GameTestHelper test) {
        var defender = survivalPlayer(test);
        var attacker = test.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new Vec3(1.5, 2.0, 2.5));
        var lateAttacker = test.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(1.5, 2.0, 3.5));
        defender.setPos(test.absoluteVec(new Vec3(1.5, 2.0, 1.5)));
        defender.setNoGravity(true);
        attacker.setNoGravity(true);
        lateAttacker.setNoGravity(true);
        defender.lookAt(EntityAnchorArgument.Anchor.EYES, attacker.getEyePosition());
        var stack = equipBracer(defender);

        test.runAfterDelay(9, () -> {
            for (int tick = 0; tick < 9; tick++) {
                defender.tick();
            }
            test.assertValueEqual(stack.getDamageValue(), 0, "Holding guard without taking hits spends no durability");
            test.assertTrue(Bracers.canParry(defender), "The tenth tick is inside the parry window");
            blockHit(test, defender, attacker);
            test.assertTrue(Bracers.isStunned(attacker), "The tenth tick still parries");
            test.assertValueEqual(attacker.getEffect(Bracers.STUNNED).getDuration(), 20, "Stun begins at 20 ticks");
            test.assertValueEqual(stack.getDamageValue(), 0, "Successful parry spends no durability");
            attacker.setDeltaMovement(Vec3.ZERO);
            attacker.jumpFromGround();
            test.assertValueEqual(attacker.getDeltaMovement(), Vec3.ZERO, "Stun cancels jumping impulses");
            attacker.setPos(attacker.position().add(0.0, 5.0, 0.0));
            var before = attacker.position();
            attacker.setDeltaMovement(0.2, 0.0, 0.0);
            attacker.travel(Vec3.ZERO);
            test.assertTrue(attacker.position().distanceToSqr(before) > 0, "Stun preserves external movement");
        });
        test.runAfterDelay(10, () -> {
            blockHit(test, defender, lateAttacker);
            test.assertTrue(!Bracers.isStunned(lateAttacker), "At ten elapsed ticks bracer is an ordinary shield");
            test.assertValueEqual(stack.getDamageValue(), 7, "Ordinary block spends vanilla shield durability");
            defender.stopUsingItem();
            defender.startUsingItem(InteractionHand.OFF_HAND);
            test.assertTrue(!Bracers.canParry(defender), "Pressing use again does not bypass the cooldown");
            test.assertTrue(!defender.isBlocking(), "During cooldown the normal shield raise delay applies");
        });
        test.runAfterDelay(16, () -> {
            for (int tick = 0; tick < 6; tick++) {
                defender.tick();
            }
            blockHit(test, defender, lateAttacker);
            test.assertValueEqual(stack.getDamageValue(), 14, "Blocking after a missed parry window spends durability");
        });
        test.runAfterDelay(28, () -> test.assertTrue(Bracers.isStunned(attacker), "Stun persists for 19 elapsed ticks"));
        test.runAfterDelay(29, () -> test.assertTrue(!Bracers.isStunned(attacker), "Stun expires at 20 elapsed ticks"));
        test.runAfterDelay(40, () -> {
            defender.stopUsingItem();
            defender.startUsingItem(InteractionHand.OFF_HAND);
            defender.lookAt(EntityAnchorArgument.Anchor.EYES, lateAttacker.getEyePosition());
            blockHit(test, defender, lateAttacker);
            test.assertTrue(Bracers.isStunned(lateAttacker), "A new parry becomes available at 40 ticks");
            test.succeed();
        });
    }

    @GameTest
    public void parryHandlesProjectilesAndAxeDisabling(GameTestHelper test) {
        var defender = survivalPlayer(test);
        var shooter = survivalPlayer(test);
        defender.setPos(test.absoluteVec(new Vec3(1.5, 2.0, 1.5)));
        shooter.setPos(test.absoluteVec(new Vec3(1.5, 2.0, 3.5)));
        defender.lookAt(EntityAnchorArgument.Anchor.EYES, shooter.getEyePosition());
        var stack = equipBracer(defender);
        test.assertValueEqual(stack.getMaxStackSize(), 1, "Bracer cannot be stacked");
        test.assertValueEqual(stack.getMaxDamage(), 168, "Bracer has exactly 168 durability");
        test.assertTrue(stack.is(ItemTags.DURABILITY_ENCHANTABLE), "Bracer supports shield enchantments");
        var enchantments = test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        for (var key : java.util.List.of(Enchantments.UNBREAKING, Enchantments.MENDING, Enchantments.VANISHING_CURSE)) {
            test.assertTrue(enchantments.getOrThrow(key).value().canEnchant(stack), "Bracer accepts " + key.identifier());
        }

        var projectile = EntityTypes.ARROW.create(test.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        projectile.setPos(shooter.getEyePosition());
        projectile.setOwner(shooter);
        var arrowDamage = defender.damageSources().arrow(projectile, shooter);
        test.assertTrue(Bracers.canParry(defender) && defender.isBlocking(), "Bracer blocks immediately during parry");
        defender.hurtServer(test.getLevel(), arrowDamage, 6.0F);
        test.assertTrue(Bracers.isStunned(shooter), "A blocked arrow stuns its owning player");
        test.assertValueEqual(defender.getHealth(), defender.getMaxHealth(), "Blocked projectile does no damage");

        shooter.removeEffect(Bracers.STUNNED);
        shooter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
        blockHit(test, defender, shooter);
        test.assertTrue(!defender.isUsingItem() && defender.getCooldowns().isOnCooldown(stack),
            "An axe disables the bracer like a shield");
        test.assertTrue(Bracers.isStunned(shooter), "An axe hit during the parry window still counts as a block");
        test.succeed();
    }

    @GameTest(maxTicks = 25)
    public void lastDurabilityPointStillParries(GameTestHelper test) {
        var defender = survivalPlayer(test);
        defender.setPos(test.absoluteVec(new Vec3(1.5, 2.0, 1.5)));
        defender.setNoGravity(true);
        var attacker = test.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new Vec3(1.5, 2.0, 2.5));
        attacker.setNoGravity(true);
        defender.lookAt(EntityAnchorArgument.Anchor.EYES, attacker.getEyePosition());
        var stack = equipBracer(defender);
        stack.setDamageValue(167);
        blockHit(test, defender, attacker);
        test.assertTrue(!defender.getOffhandItem().isEmpty(), "Parry at last durability preserves the bracer");
        test.assertValueEqual(stack.getDamageValue(), 167, "Successful parry does not spend the final durability point");
        test.assertTrue(Bracers.isStunned(attacker), "Its final point still completes a parry");
        test.runAfterDelay(11, () -> {
            for (int tick = 0; tick < 11; tick++) {
                defender.tick();
            }
            blockHit(test, defender, attacker);
            test.assertTrue(defender.getOffhandItem().isEmpty(), "Ordinary blocking after the window breaks the worn bracer");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 45)
    public void bruteTelegraphsAndParriesWithItsOwnArm(GameTestHelper test) {
        var brute = test.spawnWithNoFreeWill(EntityTypes.PIGLIN_BRUTE, new Vec3(1.5, 2.0, 1.5));
        var target = survivalPlayer(test);
        target.setPos(test.absoluteVec(new Vec3(1.5, 2.0, 2.7)));
        target.setNoGravity(true);
        brute.setNoGravity(true);
        brute.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
        var fight = PiglinBruteAi.getActivities(brute).getLast();
        test.assertTrue(fight.behaviorPriorityPairs().getFirst().getSecond() instanceof BruteParry,
            "Brute defense is registered in the fight activity");
        var guard = (BruteParry) fight.behaviorPriorityPairs().getFirst().getSecond();
        long seed = 0L;
        while (RandomSource.create(seed).nextInt(4) != 0) {
            seed++;
        }
        brute.getRandom().setSeed(seed);
        test.assertTrue(guard.tryStart(test.getLevel(), brute, test.getLevel().getGameTime()),
            "A valid nearby attacker can trigger the guard");

        test.assertTrue(BruteParry.isGuarding(brute), "Fight AI can raise its arm");
        test.assertTrue(!brute.isBlocking(), "The visual windup precedes blocking");
        test.assertTrue(brute.getOffhandItem().isEmpty(), "The brute keeps its own modeled bracer");
        test.runAfterDelay(4, () -> {
            brute.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
            blockHit(test, brute, target);
            test.assertTrue(Bracers.isStunned(target), "A brute parry applies the same stun");
            target.setDeltaMovement(Vec3.ZERO);
            float health = brute.getHealth();
            target.attack(brute);
            test.assertValueEqual(brute.getHealth(), health, "Stun prevents attacks");
        });
        test.runAfterDelay(14, () -> {
            target.removeEffect(Bracers.STUNNED);
            test.assertTrue(brute.isBlocking() && !BruteParry.canParry(brute), "Guard remains after the 10-tick parry window");
            blockHit(test, brute, target);
            test.assertTrue(!Bracers.isStunned(target), "An ordinary brute block does not stun");
        });
        test.runAfterDelay(32, () -> {
            test.assertTrue(!BruteParry.isGuarding(brute) && !brute.isBlocking(), "The brute lowers its arm");
            test.succeed();
        });
    }

    @GameTest
    public void onlyBrutesDropTheBracer(GameTestHelper test) {
        var brute = test.spawnWithNoFreeWill(EntityTypes.PIGLIN_BRUTE, new Vec3(1.5, 2.0, 1.5));
        var piglin = test.spawnWithNoFreeWill(EntityTypes.PIGLIN, new Vec3(1.5, 2.0, 2.5));
        int bruteDrops = countDrops(test, brute);
        test.assertTrue(bruteDrops >= 250 && bruteDrops <= 350, "Bracer appears around 30 percent of the time: " + bruteDrops);
        test.assertValueEqual(countDrops(test, piglin), 0, "Ordinary piglins never drop a bracer");
        test.succeed();
    }

    private static Player survivalPlayer(GameTestHelper test) {
        return test.makeMockPlayer(GameType.SURVIVAL);
    }

    private static ItemStack equipBracer(LivingEntity player) {
        var stack = new ItemStack(Bracers.GOLDEN_BRACER);
        player.setItemInHand(InteractionHand.OFF_HAND, stack);
        player.startUsingItem(InteractionHand.OFF_HAND);
        return stack;
    }

    private static void blockHit(GameTestHelper test, LivingEntity defender, LivingEntity attacker) {
        defender.lookAt(EntityAnchorArgument.Anchor.EYES, attacker.getEyePosition());
        defender.setYHeadRot(defender.getYHeadRot() + 5.0F);
        float health = defender.getHealth();
        defender.hurtServer(test.getLevel(), attacker.createDamageSource(), 6.0F);
        test.assertValueEqual(defender.getHealth(), health, "A frontal blocked hit does not affect health");
    }

    private static int countDrops(GameTestHelper test, LivingEntity piglin) {
        var level = test.getLevel();
        var table = level.getServer().reloadableRegistries().getLootTable(piglin.getType().getDefaultLootTable().orElseThrow());
        var params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, piglin)
            .withParameter(LootContextParams.DAMAGE_SOURCE, piglin.damageSources().generic())
            .withParameter(LootContextParams.ORIGIN, piglin.position()).create(LootContextParamSets.ENTITY);
        int drops = 0;
        var random = RandomSource.create(42);
        for (int roll = 0; roll < 1000; roll++) {
            if (table.getRandomItems(params, random).stream().anyMatch(stack -> stack.is(Bracers.GOLDEN_BRACER))) {
                drops++;
            }
        }
        return drops;
    }
}
