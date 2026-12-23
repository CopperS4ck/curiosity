package io.github.vanillaideas.arrow;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.Unit;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

@SuppressWarnings("removal")
public final class SpecialArrowGameTest {
    @GameTest
    public void explosionIsLocalAndSingle(GameTestHelper test) {
        var shooter = test.makeMockServerPlayerInLevel();
        shooter.snapTo(test.absoluteVec(new Vec3(-2, 1, 0)).x, test.absolutePos(new BlockPos(0, 1, 0)).getY(),
            test.absoluteVec(new Vec3(0, 1, 0)).z, 0, 0);
        var direct = cow(test, 0.5, 1, 0.5);
        var nearby = cow(test, 1.5, 1, 0.5);
        var upper = cow(test, 0.5, 2, 1.5);
        var outside = cow(test, 3.5, 1, 0.5);
        test.setBlock(0, 0, 0, Blocks.TNT);
        var arrow = arrow(test, ModArrows.EXPLOSIVE, shooter);
        arrow.setDeltaMovement(2, 0, 0);
        var hit = new EntityHitResult(direct, direct.position());
        arrow.onHitEntity(hit);
        arrow.onHitEntity(hit);
        for (var affected : java.util.List.of(direct, nearby, upper)) {
            test.assertValueEqual(affected.getHealth(), 37F, "One blast deals 75 percent of the base 4 HP");
        }
        test.assertValueEqual(outside.getHealth(), 40F, "Blast remains inside its AABB");
        test.assertBlockPresent(Blocks.TNT, 0, 0, 0);
        test.assertTrue(!arrow.isAlive() && arrow.pickup == AbstractArrow.Pickup.DISALLOWED,
            "Exploded arrow disappears and cannot be picked up");
        var blockHit = arrow(test, ModArrows.EXPLOSIVE, shooter);
        blockHit.igniteForSeconds(5);
        blockHit.setDeltaMovement(0, -2, 0);
        blockHit.onHitBlock(hit(test, new BlockPos(0, 0, 0), Direction.UP));
        test.assertBlockPresent(Blocks.TNT, 0, 0, 0);
        test.assertFalse(blockHit.isAlive(), "A block collision also explodes exactly once");
        test.succeed();
    }

    @GameTest
    public void torchPlacesAndBurns(GameTestHelper test) {
        var shooter = test.makeMockServerPlayerInLevel();
        var support = new BlockPos(0, 1, 0);
        test.setBlock(support, Blocks.STONE);
        var top = arrow(test, ModArrows.TORCH, shooter);
        top.onHitBlock(hit(test, support, Direction.UP));
        test.assertBlockPresent(Blocks.TORCH, support.above());
        test.assertFalse(top.isAlive(), "Arrow for a placed torch disappears");

        var side = arrow(test, ModArrows.TORCH, shooter);
        side.onHitBlock(hit(test, support, Direction.EAST));
        test.assertBlockPresent(Blocks.WALL_TORCH, support.east());
        test.assertBlockProperty(support.east(), WallTorchBlock.FACING, Direction.EAST);

        var tnt = support.west();
        test.setBlock(tnt, Blocks.TNT);
        var blocked = arrow(test, ModArrows.TORCH, shooter);
        blocked.onHitBlock(hit(test, support, Direction.WEST));
        test.assertBlockPresent(Blocks.TNT, tnt);
        test.assertTrue(blocked.isAlive(), "Arrow stays when the adjacent space is occupied");

        shooter.getAbilities().instabuild = false;
        var clonedAmmo = new ItemStack(ModArrows.TORCH);
        clonedAmmo.set(DataComponents.INTANGIBLE_PROJECTILE, Unit.INSTANCE);
        var clone = (SpecialArrow) ((ArrowItem) ModArrows.TORCH).createArrow(test.getLevel(), clonedAmmo, shooter,
            new ItemStack(Items.CROSSBOW));
        clone.onHitBlock(hit(test, support, Direction.SOUTH));
        test.assertBlockPresent(Blocks.AIR, support.south());

        var target = cow(test, 1.5, 1, 1.5);
        var fire = arrow(test, ModArrows.TORCH, shooter);
        fire.setDeltaMovement(2, 0, 0);
        fire.onHitEntity(new EntityHitResult(target));
        test.assertValueEqual(target.getHealth(), 36F, "Torch arrow keeps normal arrow damage");
        test.assertValueEqual(target.getRemainingFireTicks(), 80, "Torch arrow ignites for four seconds");
        test.succeed();
    }

    @GameTest
    public void creativeBowPlacesTorchOnRealCollision(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        Vec3 start = test.absoluteVec(new Vec3(0.5, 1, 0.5));
        player.snapTo(start.x, start.y, start.z, 0, 0);
        player.getAbilities().instabuild = true;
        var support = BlockPos.containing(start).above().south(3);
        var expected = support.north();
        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(expected, Blocks.AIR.defaultBlockState());

        var bow = new ItemStack(Items.BOW);
        player.setItemInHand(InteractionHand.MAIN_HAND, bow);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModArrows.TORCH));
        test.assertTrue(((BowItem) bow.getItem()).releaseUsing(bow, level, player, bow.getUseDuration(player) - 20),
            "Creative bow actually launches the selected torch arrow");
        test.succeedWhen(() -> test.assertTrue(level.getBlockState(expected).is(Blocks.WALL_TORCH),
            "The arrow collides with the wall and lights it"));
    }

    @GameTest
    public void creativeMultishotPlacesOnlyOneTorch(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        Vec3 start = test.absoluteVec(new Vec3(0.5, 1, 0.5));
        player.snapTo(start.x, start.y, start.z, 0, 0);
        player.getAbilities().instabuild = true;
        var ammo = new ItemStack(ModArrows.TORCH);
        ammo.set(DataComponents.INTANGIBLE_PROJECTILE, Unit.INSTANCE);
        var crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.set(DataComponents.CHARGED_PROJECTILES,
            ChargedProjectiles.ofNonEmpty(java.util.List.of(ammo, ammo.copy(), ammo.copy())));
        player.setItemInHand(InteractionHand.MAIN_HAND, crossbow);
        test.assertTrue(crossbow.getItem().use(level, player, InteractionHand.MAIN_HAND).consumesAction(),
            "Creative crossbow fires");
        var arrows = level.getEntitiesOfClass(SpecialArrow.class, new AABB(start, start).inflate(4),
            projectile -> projectile.getType() == ModArrows.TORCH_TYPE);
        test.assertValueEqual(arrows.size(), 3, "Crossbow launches three torch arrows");
        var support = new BlockPos(1, 1, 1);
        test.setBlock(support, Blocks.STONE);
        var faces = java.util.List.of(Direction.UP, Direction.WEST, Direction.EAST);
        int placed = 0;
        for (int i = 0; i < arrows.size(); i++) {
            Direction face = faces.get(i);
            arrows.get(i).onHitBlock(hit(test, support, face));
            var state = level.getBlockState(test.absolutePos(support).relative(face));
            if (state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH)) {
                placed++;
            }
        }
        test.assertValueEqual(placed, 1, "Only the center shot can place a torch");
        test.succeed();
    }

    @GameTest
    public void galeDamageAndSavedOrigin(GameTestHelper test) {
        var shooter = test.makeMockServerPlayerInLevel();
        Vec3 position = test.absoluteVec(new Vec3(0, 1, 0));
        shooter.snapTo(position.x, position.y, position.z, 0, 0);
        var arrow = arrow(test, ModArrows.GALE, shooter);
        Vec3 origin = arrow.position();
        test.assertValueEqual(arrow.scaleHitDamage(4, origin), 2F, "Gale starts at half damage");
        test.assertValueEqual(arrow.scaleHitDamage(4, origin.add(10, 0, 0)), 4F, "Gale reaches vanilla damage at ten blocks");
        test.assertValueEqual(arrow.scaleHitDamage(4, origin.add(37, 0, 0)), 5.5F, "The bonus is linear after ten blocks");
        arrow.shoot(1, 0, 0, 2, 0);
        test.assertTrue(Math.abs(arrow.getDeltaMovement().length() - 2.6) < 0.0001, "Gale launches 30 percent faster");
        test.assertValueEqual(arrow.scaleHitDamage(4, origin.add(100, 0, 0)), 7F, "Gale caps at 75 percent");
        arrow.setPos(origin.add(16, 5, 0));

        var level = test.getLevel();
        var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        test.assertTrue(arrow.save(saved), "Gale arrow can be saved");
        var loaded = ModArrows.GALE_TYPE.create(level, EntitySpawnReason.LOAD);
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
        test.assertValueEqual(loaded.scaleHitDamage(4, origin.add(64, 0, 0)), 7F, "Reload keeps the original launch point");
        test.assertTrue(loaded.getPickupItemStackOrigin().is(ModArrows.GALE), "Pickup keeps the custom ammunition");

        var target = cow(test, 1.5, 1, 1.5);
        loaded.setDeltaMovement(2.6F, 0, 0);
        loaded.onHitEntity(new EntityHitResult(target, origin.add(64, 0, 0)));
        test.assertValueEqual(target.getHealth(), 33F, "The vanilla hurt call receives the scaled damage");
        test.succeed();
    }

    @GameTest
    public void vanillaWeaponsUseCustomAmmo(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        Vec3 center = test.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.snapTo(center.x, center.y, center.z, 0, 0);
        player.getAbilities().instabuild = false;
        var bow = new ItemStack(Items.BOW);
        var infinity = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.INFINITY);
        bow.enchant(infinity, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, bow);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModArrows.GALE, 2));
        var bowItem = (BowItem) bow.getItem();
        test.assertTrue(bowItem.releaseUsing(bow, level, player, bow.getUseDuration(player) - 20), "Vanilla bow can fire gale ammo");
        test.assertValueEqual(player.getOffhandItem().getCount(), 1, "Infinity consumes a custom arrow");
        test.assertTrue(level.getEntitiesOfClass(SpecialArrow.class, new AABB(center, center).inflate(4))
            .stream().anyMatch(arrow -> arrow.getType() == ModArrows.GALE_TYPE), "Bow creates the gale projectile");

        var crossbow = new ItemStack(Items.CROSSBOW);
        var central = new ItemStack(ModArrows.EXPLOSIVE);
        var duplicate = central.copy();
        duplicate.set(DataComponents.INTANGIBLE_PROJECTILE, Unit.INSTANCE);
        crossbow.set(DataComponents.CHARGED_PROJECTILES,
            ChargedProjectiles.ofNonEmpty(java.util.List.of(central, duplicate, duplicate.copy())));
        player.setItemInHand(InteractionHand.MAIN_HAND, crossbow);
        test.assertTrue(crossbow.getItem().use(level, player, InteractionHand.MAIN_HAND).consumesAction(),
            "Vanilla crossbow can fire charged custom ammo");
        var bolts = level.getEntitiesOfClass(SpecialArrow.class, new AABB(center, center).inflate(4),
            arrow -> arrow.getType() == ModArrows.EXPLOSIVE_TYPE);
        test.assertValueEqual(bolts.size(), 3, "Multishot fires three separate explosive projectiles");
        test.assertTrue(bolts.stream().noneMatch(arrow -> arrow.tryPickup(player)), "Explosive bolts cannot be picked up");
        test.succeed();
    }

    @GameTest(maxTicks = 100, padding = 24)
    public void manyArrowsStayActive(GameTestHelper test) {
        var level = test.getLevel();
        Vec3 origin = test.absoluteVec(new Vec3(1.5, 16, 1.5));
        var projectiles = new java.util.ArrayList<SpecialArrow>();
        var types = java.util.List.of(ModArrows.GALE_TYPE, ModArrows.EXPLOSIVE_TYPE, ModArrows.TORCH_TYPE,
            ModArrows.PRISMARINE_TYPE, ModArrows.POUCH_TYPE, ModArrows.SLIME_TYPE);
        for (var type : types) {
            for (int i = 0; i < 64; i++) {
                var arrow = type.create(level, EntitySpawnReason.COMMAND);
                arrow.setPos(origin.add(i % 8 * 0.12, i / 8 * 0.12, 0));
                arrow.setNoGravity(true);
                arrow.setDeltaMovement(0, 0, 0.15);
                projectiles.add(arrow);
                test.assertTrue(level.addFreshEntity(arrow), "Stress-test projectile spawns");
            }
        }
        test.runAfterDelay(20, () -> {
            long active = projectiles.stream().filter(arrow -> arrow.isAlive() && arrow.getZ() > origin.z + 1
                && arrow.getDeltaMovement().lengthSqr() > 0.005).count();
            test.assertValueEqual(active, 384L, "All 384 arrows can fly simultaneously");
            test.succeed();
        });
    }

    private static SpecialArrow arrow(GameTestHelper test, net.minecraft.world.item.Item item, LivingEntity shooter) {
        return (SpecialArrow) ((ArrowItem) item).createArrow(test.getLevel(), new ItemStack(item), shooter, new ItemStack(Items.BOW));
    }

    private static LivingEntity cow(GameTestHelper test, double x, double y, double z) {
        var target = test.spawnWithNoFreeWill(EntityTypes.COW, new Vec3(x, y, z));
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        target.setHealth(40);
        target.setNoGravity(true);
        return target;
    }

    private static BlockHitResult hit(GameTestHelper test, BlockPos relative, Direction face) {
        BlockPos pos = test.absolutePos(relative);
        return new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
    }
}
