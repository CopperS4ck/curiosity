package io.github.vanillaideas.arrow;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

@SuppressWarnings("removal")
public final class FletchedArrowGameTest {
    @GameTest
    public void pouchUsesTwoIndividualInventorySlots(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var menu = player.inventoryMenu;
        ItemStack pouch = new ItemStack(ModArrows.POUCH);
        test.assertValueEqual(pouch.getMaxStackSize(), 64, "Empty arrows stack");
        menu.getSlot(9).set(pouch);

        for (var forbidden : List.of(ModArrows.POUCH, Items.BUNDLE, Blocks.SHULKER_BOX.asItem())) {
            menu.setCarried(new ItemStack(forbidden));
            menu.clicked(9, 0, ContainerInput.PICKUP, player);
            test.assertTrue(menu.getCarried().is(forbidden), "Nested storage is rejected");
        }
        menu.setCarried(new ItemStack(Items.IRON_SWORD));
        menu.clicked(9, 0, ContainerInput.PICKUP, player);
        test.assertValueEqual(pouch.getMaxStackSize(), 1, "Filled arrows cannot stack");

        menu.setCarried(new ItemStack(Items.DIAMOND, 16));
        menu.clicked(9, 0, ContainerInput.PICKUP, player);
        test.assertValueEqual(menu.getCarried().getCount(), 15, "A click inserts exactly one diamond");
        menu.clicked(9, 0, ContainerInput.PICKUP, player);
        test.assertValueEqual(menu.getCarried().getCount(), 15, "A third item is rejected");
        test.assertValueEqual(PouchArrowItem.contents(pouch).size(), 2, "Two slots occupied");

        menu.getSlot(10).set(menu.getCarried());
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(9, 1, ContainerInput.PICKUP, player);
        test.assertTrue(menu.getCarried().is(Items.DIAMOND), "Right click takes the last inserted item");
        menu.getSlot(11).set(menu.getCarried());
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(9, 1, ContainerInput.PICKUP, player);
        test.assertTrue(menu.getCarried().is(Items.IRON_SWORD), "Second right click takes the remaining item");
        test.assertTrue(ItemStack.isSameItemSameComponents(pouch, new ItemStack(ModArrows.POUCH)),
            "Empty arrow merges with ordinary ammunition again");
        test.succeed();
    }

    @GameTest
    public void pouchSurvivesSaveAndAnotherPlayerPicksItUp(GameTestHelper test) {
        var shooter = test.makeMockServerPlayerInLevel();
        var receiver = test.makeMockServerPlayerInLevel();
        var ammo = loadedPouch();
        var shot = shoot(test, shooter, ammo);
        var level = test.getLevel();
        var floor = test.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        Vec3 impact = Vec3.atCenterOf(floor).add(0, 0.5, 0);
        shot.setPos(impact);
        shot.setDeltaMovement(0, -1, 0);
        shot.onHitBlock(new BlockHitResult(impact, Direction.UP, floor, false));

        var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        test.assertTrue(shot.save(saved), "Landed pouch arrow can be saved");
        var loaded = ModArrows.POUCH_TYPE.create(level, EntitySpawnReason.LOAD);
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
        loaded.shakeTime = 0;
        loaded.playerTouch(receiver);
        var pickup = receiver.getInventory().getNonEquipmentItems().stream()
            .filter(stack -> stack.is(ModArrows.POUCH)).findFirst().orElseThrow();
        test.assertTrue(ItemStack.isSameItemSameComponents(ammo, pickup), "Another player receives the full pouch");
        test.assertTrue(loaded.isRemoved(), "Pickup removes the projectile");

        Vec3 targetPos = test.absoluteVec(new Vec3(1.5, 1, 1.5));
        var target = test.spawnWithNoFreeWill(EntityTypes.COW, new Vec3(1.5, 1, 1.5));
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        target.setHealth(40);
        var impactArrow = shoot(test, shooter, ammo);
        impactArrow.setPos(targetPos);
        impactArrow.setDeltaMovement(2, 0, 0);
        var hit = new EntityHitResult(target);
        impactArrow.onHitEntity(hit);
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(targetPos, targetPos).inflate(2),
            item -> item.getItem().is(ModArrows.POUCH));
        test.assertValueEqual(target.getHealth(), 36F, "Pouch deals normal arrow damage");
        test.assertValueEqual(drops.size(), 1, "A consumed projectile drops exactly one pouch");
        test.assertTrue(ItemStack.isSameItemSameComponents(drops.getFirst().getItem(), ammo),
            "Hit drops all cargo with the arrow");
        test.succeed();
    }

    @GameTest
    public void multishotOnlyTransfersOnePouch(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var enchantment = test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            .getOrThrow(Enchantments.MULTISHOT);
        var crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.enchant(enchantment, 1);
        player.getAbilities().instabuild = true;
        player.setItemInHand(InteractionHand.MAIN_HAND, crossbow);
        player.setItemInHand(InteractionHand.OFF_HAND, loadedPouch());
        test.assertTrue(crossbow.getItem().use(test.getLevel(), player, InteractionHand.MAIN_HAND).consumesAction(),
            "Multishot crossbow starts loading the pouch");
        int elapsed = CrossbowItem.getChargeDuration(crossbow, player);
        ((CrossbowItem) crossbow.getItem()).onUseTick(test.getLevel(), player, crossbow,
            crossbow.getUseDuration(player) - elapsed);
        var projectiles = crossbow.get(DataComponents.CHARGED_PROJECTILES).items();
        test.assertValueEqual(projectiles.size(), 3, "Multishot loads three projectiles");
        test.assertTrue(player.getOffhandItem().isEmpty(), "Real cargo is consumed once, even in creative");
        test.assertTrue(PouchArrowItem.hasItems(projectiles.getFirst().create()), "The center arrow carries the cargo");
        for (var side : projectiles.subList(1, 3)) {
            var item = side.create();
            test.assertTrue(!PouchArrowItem.hasItems(item) && item.has(DataComponents.INTANGIBLE_PROJECTILE),
                "Side arrows cannot duplicate cargo");
        }
        test.succeed();
    }

    @GameTest
    public void prismarineMatchesAirFlightUnderwater(GameTestHelper test) {
        var level = test.getLevel();
        var wet = test.absoluteVec(new Vec3(0.5, 10.5, 0.5));
        var dry = wet.add(0, 0, 3);
        BlockPos water = BlockPos.containing(wet);
        for (int x = 0; x < 6; x++) {
            level.setBlockAndUpdate(water.east(x), Blocks.WATER.defaultBlockState());
        }
        var prismarine = ModArrows.PRISMARINE_TYPE.create(level, EntitySpawnReason.COMMAND);
        var normal = EntityTypes.ARROW.create(level, EntitySpawnReason.COMMAND);
        prismarine.setPos(wet);
        normal.setPos(dry);
        prismarine.setDeltaMovement(1, 0.1, 0);
        normal.setDeltaMovement(1, 0.1, 0);
        for (int tick = 0; tick < 4; tick++) {
            prismarine.tick();
            normal.tick();
        }
        test.assertTrue(prismarine.isInWater(), "Prismarine arrow remains in water during the comparison");
        test.assertTrue(prismarine.getDeltaMovement().distanceTo(normal.getDeltaMovement()) < 1.0E-6,
            "Underwater impacts use the same velocity as an ordinary arrow in air");
        test.assertTrue(prismarine.position().subtract(wet).distanceTo(normal.position().subtract(dry)) < 1.0E-6,
            "Drag and gravity do not change the underwater trajectory");
        test.succeed();
    }

    @GameTest
    public void slimeReflectsFiveTimesAcrossSave(GameTestHelper test) {
        var level = test.getLevel();
        var arrow = ModArrows.SLIME_TYPE.create(level, EntitySpawnReason.COMMAND);
        var support = test.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
        var faces = List.of(Direction.WEST, Direction.UP, Direction.DOWN, Direction.SOUTH, Direction.EAST);
        arrow.setCritArrow(true);
        for (int bounce = 0; bounce < faces.size(); bounce++) {
            Direction face = faces.get(bounce);
            Vec3 normal = Vec3.ZERO.relative(face, 1);
            Vec3 velocity = normal.scale(-2).add(face.getAxis() == Direction.Axis.X ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
            arrow.setDeltaMovement(velocity);
            var point = Vec3.atCenterOf(support).add(normal.scale(0.5));
            arrow.onHitBlock(new BlockHitResult(point, face, support, false));
            test.assertFalse(arrow.isCritArrow(), "Ricochet clears the critical particle trail");
            Vec3 expected = velocity.add(normal.scale(4)).normalize().scale(1.35);
            test.assertTrue(arrow.getDeltaMovement().distanceTo(expected) < 1.0E-6, "Reflect at a capped speed");
            test.assertTrue(arrow.position().subtract(point).dot(normal) > 0, "Bounce leaves the collision face");
            if (bounce == 2) {
                var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                test.assertTrue(arrow.save(saved), "Bouncing projectile can be saved");
                arrow = ModArrows.SLIME_TYPE.create(level, EntitySpawnReason.LOAD);
                arrow.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
            }
        }
        arrow.setDeltaMovement(0, -1, 0);
        arrow.onHitBlock(new BlockHitResult(Vec3.atCenterOf(support).add(0, 0.5, 0), Direction.UP, support, false));
        test.assertValueEqual(arrow.getDeltaMovement(), Vec3.ZERO, "The sixth collision embeds the arrow");
        test.assertValueEqual(arrow.shakeTime, 7, "The final collision uses vanilla sticking behavior");
        test.succeed();
    }

    @GameTest
    public void slimeBounceClearsWallInFlight(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos westWall = test.absolutePos(new BlockPos(0, 12, 1));
        BlockPos eastWall = westWall.east(4);
        level.setBlockAndUpdate(westWall, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(eastWall, Blocks.STONE.defaultBlockState());

        var arrow = ModArrows.SLIME_TYPE.create(level, EntitySpawnReason.COMMAND);
        arrow.setPos(Vec3.atCenterOf(westWall).add(2, 0, 0));
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(2, 0, 0);
        arrow.tick();
        test.assertTrue(Math.abs(arrow.getDeltaMovement().x + 1.3365) < 0.0001,
            "The first collision caps ricochet speed at 1.35 before air drag");
        arrow.tick();
        test.assertTrue(arrow.shakeTime == 0 && arrow.getDeltaMovement().x < 0
            && arrow.getX() < eastWall.getX() - 0.5, "The arrow moves cleanly away from the face");
        test.succeed();
    }

    @GameTest
    public void slimeAssistSteersAndSlowsOnBounce(GameTestHelper test) {
        var level = test.getLevel();
        var shooter = test.makeMockServerPlayerInLevel();
        var wall = test.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        var target = test.spawnWithNoFreeWill(EntityTypes.COW, new Vec3(0.5, 2, 3.0));
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        target.setHealth(40);

        var arrow = shoot(test, shooter, new ItemStack(ModArrows.SLIME));
        var impact = Vec3.atCenterOf(wall).add(-0.5, 0, 0);
        arrow.setPos(impact);
        arrow.setDeltaMovement(1.0, 0, 0.25);
        arrow.onHitBlock(new BlockHitResult(impact, Direction.WEST, wall, false));
        Vec3 toTarget = target.getBoundingBox().getCenter().subtract(impact).normalize();
        test.assertTrue(arrow.getDeltaMovement().normalize().dot(toTarget) > 0.94,
            "Ricochet steers toward nearby enemies inside the bounce cone");
        test.assertValueEqual(arrow.scaleHitDamage(4, target.position()), 5F,
            "Bounced slime arrows deal 25 percent bonus damage");

        arrow.onHitEntity(new EntityHitResult(target));
        test.assertTrue(target.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS),
            "Slime arrow applies slowness on hit");
        test.assertValueEqual(target.getEffect(net.minecraft.world.effect.MobEffects.SLOWNESS).getAmplifier(), 1,
            "Ricochet hit applies Slowness II");
        test.succeed();
    }

    private static ItemStack loadedPouch() {
        var pouch = new ItemStack(ModArrows.POUCH);
        pouch.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
            new ItemStackTemplate(Items.DIAMOND), new ItemStackTemplate(Items.IRON_SWORD))));
        pouch.set(DataComponents.MAX_STACK_SIZE, 1);
        return pouch;
    }

    private static SpecialArrow shoot(GameTestHelper test, ServerPlayer player, ItemStack ammo) {
        return (SpecialArrow) ((ArrowItem) ammo.getItem()).createArrow(test.getLevel(), ammo, player, new ItemStack(Items.BOW));
    }
}
