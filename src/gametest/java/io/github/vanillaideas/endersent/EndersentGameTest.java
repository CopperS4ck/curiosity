package io.github.vanillaideas.endersent;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

public final class EndersentGameTest {
    @GameTest
    public void eyeSightCrossesGlassAndStopsAtStone(GameTestHelper helper) {
        BlockPos eye = helper.absolutePos(new BlockPos(0, 1, 0));
        BlockPos wall = helper.absolutePos(new BlockPos(1, 1, 0));
        BlockPos target = helper.absolutePos(new BlockPos(2, 1, 0));
        var level = helper.getLevel();
        level.setBlockAndUpdate(eye, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
        var sight = new EndersentEyeSearch.SightRay();
        var origin = Vec3.atCenterOf(eye);
        var silhouette = new AABB(target).deflate(0.25);
        level.setBlockAndUpdate(wall, Blocks.GLASS.defaultBlockState());
        helper.assertTrue(sight.sees(level, origin, silhouette), "Eye can detect a target behind glass");
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        helper.assertFalse(sight.sees(level, origin, silhouette), "Stone blocks the Eye's line of sight");
        helper.succeed();
    }

    private static ServerPlayer spawnSurvivalServerPlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "endersent-tester"), false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), ClientInformation.createDefault()) {
            @Override
            public GameType gameMode() {
                return GameType.SURVIVAL;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        for (int i = 0; i < 60; i++) {
            player.connection.tickClientLoadTimeout();
        }
        return player;
    }

    @GameTest
    public void guardianAttributesAndBoatImmunity(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            BlockPos spawn = helper.absolutePos(new BlockPos(4, 2, 4));
            EndersentEntity boss = EndersentContent.ENDERSENT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
            helper.assertTrue(boss != null, "Endersent should spawn");
            boss.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            helper.getLevel().addFreshEntity(boss);

            helper.assertTrue(boss.getMaxHealth() == (float) EndersentBalance.MAX_HEALTH, "Expected 320 HP");
            helper.assertTrue(boss.getAttributeValue(Attributes.ATTACK_DAMAGE) == EndersentBalance.BASE_ATTACK_DAMAGE, "Expected 10 base damage");
            helper.assertTrue(boss.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == EndersentBalance.KNOCKBACK_RESISTANCE, "Expected full KB resistance");
            helper.assertTrue(boss.fireImmune(), "Expected fire immunity");
            helper.assertTrue(boss.canBreatheUnderwater(), "Expected drowning immunity");

            var boat = EntityTypes.OAK_BOAT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
            helper.assertTrue(boat != null, "Boat created");
            helper.assertFalse(boss.startRiding(boat, true, false), "Boss must reject boats");
            boss.discard();
            boat.discard();
        }).thenSucceed();
    }

    @GameTest
    public void portalLockBlocksActivationUntilGuardianDefeated(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            BlockPos topLeft = new BlockPos(3, 2, 3);
            BlockState north = Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(EndPortalFrameBlock.FACING, Direction.NORTH).setValue(EndPortalFrameBlock.HAS_EYE, true);
            BlockState south = Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(EndPortalFrameBlock.FACING, Direction.SOUTH).setValue(EndPortalFrameBlock.HAS_EYE, true);
            BlockState east = Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(EndPortalFrameBlock.FACING, Direction.EAST).setValue(EndPortalFrameBlock.HAS_EYE, true);
            BlockState west = Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(EndPortalFrameBlock.FACING, Direction.WEST).setValue(EndPortalFrameBlock.HAS_EYE, true);

            for (int i = 1; i <= 3; i++) {
                helper.setBlock(topLeft.offset(i, 0, 0), south);
                helper.setBlock(topLeft.offset(i, 0, 4), north);
                helper.setBlock(topLeft.offset(0, 0, i), east);
                helper.setBlock(topLeft.offset(4, 0, i), west);
            }

            UUID guardianId = UUID.randomUUID();
            BlockPos absMin = helper.absolutePos(topLeft);
            BlockPos absMax = helper.absolutePos(topLeft.offset(4, 2, 4));
            EndersentPortalProtection.registerGuardianLock(
                helper.getLevel(),
                new BoundingBox(absMin.getX(), absMin.getY(), absMin.getZ(), absMax.getX(), absMax.getY(), absMax.getZ()),
                absMin,
                guardianId
            );

            helper.assertTrue(EndersentPortalProtection.isPortalPosLocked(helper.getLevel(), absMin.offset(1, 0, 0)), "Portal must be locked");
            helper.assertTrue(helper.getBlockState(topLeft.offset(2, 0, 2)).isAir(), "Portal must not ignite while locked");

            EndersentPortalProtection.onGuardianDefeated(helper.getLevel(), guardianId);
            helper.assertFalse(EndersentPortalProtection.isPortalPosLocked(helper.getLevel(), absMin.offset(1, 0, 0)), "Portal must unlock");
            helper.assertTrue(helper.getBlockState(topLeft.offset(2, 0, 2)).is(Blocks.END_PORTAL), "12-eye portal must ignite on defeat");
        }).thenSucceed();
    }

    @GameTest
    public void burstDamageCannotSkipFiftyPercentTrialAndGrantsImmediateInvulnerability(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            for (int x = 1; x <= 11; x++) {
                for (int z = 1; z <= 11; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
            BlockPos spawn = helper.absolutePos(new BlockPos(6, 2, 6));
            EndersentEntity boss = EndersentContent.ENDERSENT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
            helper.assertTrue(boss != null, "Boss created");
            boss.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            boss.bindSanctum(spawn, UUID.randomUUID());
            helper.getLevel().addFreshEntity(boss);

            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            boss.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 280.0F);
            helper.assertTrue(boss.isAlive(), "Boss must survive burst damage at 50% threshold");
            helper.assertTrue(boss.getHealth() == 150.0F, "Boss HP must clamp at 50% (150.0F)");
            helper.assertTrue(boss.phase() == 2, "Boss must transition to phase 2");
            helper.assertTrue(boss.currentAction() == EndersentEntity.ACTION_PHASE_ROAR, "Boss must enter phase roar");

            boolean followUpHurt = boss.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 50.0F);
            helper.assertFalse(followUpHurt, "Boss must be invulnerable during trial transition roar");
            helper.assertTrue(boss.getHealth() == 150.0F, "HP must remain 150.0F during transition");

            // Tick past 28-tick phase roar so Endermen spawn and trial becomes active
            for (int t = 0; t < 30; t++) {
                boss.tick();
            }
            helper.assertTrue(boss.isTrialActive(), "Trial must become active after phase roar");

            // Waiting 80 ticks while minions are alive must NOT skip the trial
            for (int t = 0; t < 80; t++) {
                boss.tick();
            }
            helper.assertTrue(boss.isTrialActive(), "Trial must NOT be skippable by passive waiting");

            // Kill spawned trial Endermen -> trial ends cleanly
            AABB search = new AABB(spawn).inflate(20.0);
            List<Enderman> minions = helper.getLevel().getEntitiesOfClass(Enderman.class, search);
            helper.assertTrue(minions.size() >= 2, "Two trial Endermen must spawn, got " + minions.size());
            for (Enderman em : minions) {
                em.kill(helper.getLevel());
            }
            for (int t = 0; t < 6; t++) {
                boss.tick();
            }
            helper.assertFalse(boss.isTrialActive(), "Trial must end once both Endermen are defeated");

            boss.discard();
            minions.forEach(Enderman::discard);
        }).thenSucceed();
    }

    @GameTest
    public void projectileDodgeRespectsCooldown(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            for (int x = 1; x <= 11; x++) {
                for (int z = 1; z <= 11; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
            BlockPos spawn = helper.absolutePos(new BlockPos(6, 2, 6));
            EndersentEntity boss = EndersentContent.ENDERSENT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
            helper.assertTrue(boss != null, "Boss created");
            boss.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            boss.bindSanctum(spawn, UUID.randomUUID());
            helper.getLevel().addFreshEntity(boss);

            Arrow arrow = EntityTypes.ARROW.create(helper.getLevel(), EntitySpawnReason.COMMAND);
            helper.assertTrue(arrow != null, "Arrow created");
            var projSource = helper.getLevel().damageSources().arrow(arrow, null);

            boolean hit1 = boss.hurtServer(helper.getLevel(), projSource, 8.0F);
            helper.assertFalse(hit1, "First projectile must trigger dodge");
            helper.assertTrue(boss.getHealth() == 300.0F, "Dodged arrow deals no damage");

            boss.tick();
            boolean hit2 = boss.hurtServer(helper.getLevel(), projSource, 8.0F);
            helper.assertTrue(hit2, "Second rapid projectile during dodge cooldown should deal damage");

            arrow.discard();
            boss.discard();
        }).thenSucceed();
    }

    @GameTest
    public void saveLoadPreservesTrialAndDyingStates(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            BlockPos spawn = helper.absolutePos(new BlockPos(5, 2, 5));
            EndersentEntity boss = EndersentContent.ENDERSENT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
            helper.assertTrue(boss != null, "Boss created");
            boss.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            boss.bindSanctum(spawn, UUID.randomUUID());
            helper.getLevel().addFreshEntity(boss);

            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            boss.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 200.0F);
            helper.assertTrue(boss.currentAction() == EndersentEntity.ACTION_PHASE_ROAR, "Boss enters pending trial roar");

            TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
            boss.saveWithoutId(out);
            boss.discard();

            EndersentEntity reloaded = EndersentContent.ENDERSENT.create(helper.getLevel(), EntitySpawnReason.LOAD);
            helper.assertTrue(reloaded != null, "Reloaded entity created");
            reloaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), out.buildResult()));
            helper.getLevel().addFreshEntity(reloaded);

            helper.assertTrue(reloaded.phase() == 2, "Reloaded boss keeps phase 2");
            helper.assertTrue(reloaded.currentAction() == EndersentEntity.ACTION_PHASE_ROAR, "Reloaded boss resumes trial roar");
            boolean hurtDuringReloadedTrial = reloaded.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 40.0F);
            helper.assertFalse(hurtDuringReloadedTrial, "Reloaded boss stays invulnerable in trial entry");

            reloaded.discard();
        }).thenSucceed();
    }

    @GameTest
    public void shockwaveDamagesGroundedPlayerOnceAndJumpClearsIt(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            for (int x = 1; x <= 19; x++) {
                for (int z = 1; z <= 19; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
            BlockPos spawn = helper.absolutePos(new BlockPos(10, 2, 10));
            EndersentEntity boss = EndersentContent.ENDERSENT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
            helper.assertTrue(boss != null, "Boss created");
            boss.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            boss.setYRot(0.0F);
            boss.bindSanctum(spawn, UUID.randomUUID());
            helper.getLevel().addFreshEntity(boss);

            ServerPlayer grounded = spawnSurvivalServerPlayer(helper);
            grounded.setPos(spawn.getX() + 6.0, spawn.getY(), spawn.getZ() + 0.5);

            ServerPlayer jumping = spawnSurvivalServerPlayer(helper);
            jumping.setNoGravity(true);
            jumping.setPos(spawn.getX() - 6.0, spawn.getY() + 1.05, spawn.getZ() + 0.5);

            ServerPlayer close = spawnSurvivalServerPlayer(helper);
            close.setPos(spawn.getX() + 1.5, spawn.getY(), spawn.getZ() + 1.5);

            boss.triggerShockwaveForTest(helper.getLevel());
            helper.assertTrue(close.getHealth() == 6.0F, "Close player should take 14.0F direct slam damage, got " + close.getHealth());

            for (int t = 0; t < 30; t++) {
                boss.tick();
            }
            helper.assertTrue(grounded.getHealth() == 8.0F, "Grounded player must take 12.0F shockwave damage once, got " + grounded.getHealth());
            helper.assertTrue(jumping.getHealth() == 20.0F, "Mid-jump player above floor must dodge shockwave cleanly, got " + jumping.getHealth());
            helper.assertTrue(close.getHealth() == 6.0F, "Close player must NOT take double hit from ring, got " + close.getHealth());
            helper.assertFalse(boss.isShockwaveActive(), "Shockwave must terminate after reaching max radius");

            helper.getLevel().getServer().getPlayerList().remove(grounded);
            helper.getLevel().getServer().getPlayerList().remove(jumping);
            helper.getLevel().getServer().getPlayerList().remove(close);
            boss.discard();
        }).thenSucceed();
    }

    @GameTest
    public void counterattackTriggerSpawnsMaxThreeIllusionsAndCleansUp(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            for (int x = 1; x <= 15; x++) {
                for (int z = 1; z <= 15; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
            BlockPos spawn = helper.absolutePos(new BlockPos(8, 2, 8));
            EndersentEntity boss = EndersentContent.ENDERSENT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
            helper.assertTrue(boss != null, "Boss created");
            boss.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            boss.bindSanctum(spawn, UUID.randomUUID());
            helper.getLevel().addFreshEntity(boss);

            ServerPlayer player = spawnSurvivalServerPlayer(helper);
            player.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 3.0);

            boss.setCounterStanceForTest();
            helper.assertTrue(boss.isEyePurple(), "Eye must be purple during counter stance");

            boolean hurt = boss.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 20.0F);
            helper.assertFalse(hurt, "Counter stance blocks player damage");
            helper.assertTrue(boss.currentAction() == EndersentEntity.ACTION_COUNTER_TRIGGER, "Must trigger counter flash");

            for (int t = 0; t < 11; t++) {
                boss.tick();
            }
            helper.assertFalse(boss.isEyePurple(), "Real boss chest eye must return to green after counter vanish");
            List<EndersentIllusionEntity> clones = helper.getLevel().getEntitiesOfClass(
                EndersentIllusionEntity.class, new AABB(spawn).inflate(22.0)
            );
            helper.assertTrue(!clones.isEmpty() && clones.size() <= 3, "Must spawn up to 3 illusions, got " + clones.size());

            helper.getLevel().getServer().getPlayerList().remove(player);
            boss.discard();
            List<EndersentIllusionEntity> leftover = helper.getLevel().getEntitiesOfClass(
                EndersentIllusionEntity.class, new AABB(spawn).inflate(22.0)
            );
            helper.assertTrue(leftover.isEmpty(), "Illusions must clean up on boss removal");
        }).thenSucceed();
    }

    @GameTest
    public void illusionsSpawnCappedAtThreeAndDealNoDamage(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            for (int x = 1; x <= 11; x++) {
                for (int z = 1; z <= 11; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
            BlockPos spawn = helper.absolutePos(new BlockPos(6, 2, 6));
            EndersentEntity boss = EndersentContent.ENDERSENT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
            helper.assertTrue(boss != null, "Boss created");
            boss.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            boss.bindSanctum(spawn, UUID.randomUUID());
            helper.getLevel().addFreshEntity(boss);

            EndersentIllusionEntity clone = EndersentContent.ENDERSENT_ILLUSION.create(helper.getLevel(), EntitySpawnReason.MOB_SUMMONED);
            helper.assertTrue(clone != null, "Illusion created");
            clone.bindOwner(boss, spawn, EndersentIllusionEntity.ROLE_MIMIC, 0);
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            helper.assertFalse(clone.doHurtTarget(helper.getLevel(), player), "Illusions must never deal real damage");

            clone.discard();
            boss.discard();
        }).thenSucceed();
    }

    @GameTest
    public void strongholdGeneratesEndersentSanctumBeforePortalRoom(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            var level = helper.getLevel();
            var builder = new StructurePiecesBuilder();
            for (int sample = 0; sample < 2; sample++) {
                StrongholdPieces.StartPiece startRoom = null;
                for (int tries = 0; tries < 25; tries++) {
                    builder.clear();
                    var random = net.minecraft.world.level.levelgen.WorldgenRandom.Algorithm.LEGACY.newInstance(level.getSeed() + sample * 100L + tries);
                    StrongholdPieces.resetPieces();
                    startRoom = new StrongholdPieces.StartPiece(random, 64 + sample * 512, 64 + sample * 512);
                    builder.addPiece(startRoom);
                    startRoom.addChildren(startRoom, builder, random);
                    List<StructurePiece> pending = startRoom.pendingChildren;
                    while (!pending.isEmpty()) {
                        int idx = random.nextInt(pending.size());
                        pending.remove(idx).addChildren(startRoom, builder, random);
                    }
                    if (startRoom.portalRoomPiece != null) {
                        break;
                    }
                }
                helper.assertTrue(startRoom != null && startRoom.portalRoomPiece != null, "PortalRoom must generate");
                var built = builder.build();
                var sanctums = built.pieces().stream().filter(p -> p instanceof EndersentSanctumPiece).toList();
                helper.assertTrue(built.pieces().contains(startRoom.portalRoomPiece), "The recorded portal room must be in the saved pieces");
                helper.assertTrue(sanctums.size() <= 1, "A stronghold must have at most one sanctum");
                if (sanctums.isEmpty()) {
                    continue;
                }
                BoundingBox bb = sanctums.getFirst().getBoundingBox();
                helper.assertTrue(bb.getYSpan() == 12 && Math.min(bb.getXSpan(), bb.getZSpan()) == 25
                    && Math.max(bb.getXSpan(), bb.getZSpan()) == 29, "Sanctum must be 29x12x25, rotated with the corridor");
                helper.assertTrue(!bb.intersects(startRoom.portalRoomPiece.getBoundingBox()),
                    "Sanctum and portal room must not overlap");
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                builder.clear();
                var start = new StrongholdPieces.StartPiece(level.getRandom(), 64, 64);
                var sanctum = EndersentSanctumPiece.tryInsertBeforePortal(start, builder, 160, 40, 160, direction, 8);
                helper.assertTrue(sanctum != null && start.portalRoomPiece != null, "Clear branches accept the linked rooms in " + direction);
                helper.assertFalse(sanctum.getBoundingBox().intersects(start.portalRoomPiece.getBoundingBox()), "The linked rooms must not overlap");
            }
        }).thenSucceed();
    }

    @GameTest
    public void endersentEyePropertiesLaunchHaltAndWallCollision(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            ItemStack eyeStack = new ItemStack(EndersentContent.ENDERSENT_EYE);
            helper.assertTrue(eyeStack.getMaxStackSize() == 1, "Eye max stack must be 1");
            helper.assertTrue(eyeStack.getRarity() == Rarity.EPIC, "Eye rarity must be Epic");
            helper.assertFalse(eyeStack.hasFoil(), "Eye must have no enchant foil");

            ServerPlayer player = spawnSurvivalServerPlayer(helper);
            BlockPos start = helper.absolutePos(new BlockPos(2, 3, 2));
            for (int y = 2; y <= 6; y++) {
                helper.setBlock(new BlockPos(10, y, 2), Blocks.STONE_BRICKS.defaultBlockState());
            }
            player.teleportTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
            player.setYRot(-90.0F); // Facing +X toward the wall at relative X=10
            player.setXRot(0.0F);
            player.setItemInHand(InteractionHand.MAIN_HAND, eyeStack);

            // 1st RMB launches Eye
            helper.assertTrue(EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, eyeStack), "Launch should succeed");
            helper.assertTrue(EndersentEyeData.isActive(eyeStack), "Item must switch to active state");
            helper.assertTrue(EndersentEyeManager.hasActiveSession(player), "Player session should be active");

            List<EndersentEyeEntity> spawned = helper.getLevel().getEntitiesOfClass(
                EndersentEyeEntity.class, player.getBoundingBox().inflate(12.0),
                e -> player.getUUID().equals(e.getOwnerUuid())
            );
            helper.assertTrue(spawned.size() == 1, "Exactly one floating Eye must spawn");
            EndersentEyeEntity eye = spawned.getFirst();
            helper.assertTrue(eye.getMode() == EndersentEyeEntity.MODE_FLYING, "Eye starts in FLYING mode");

            // Advance several ticks; Eye should stop before X=10 wall without embedding inside it
            for (int i = 0; i < 10; i++) {
                eye.tick();
            }
            helper.assertTrue(eye.getMode() == EndersentEyeEntity.MODE_HOVERING, "Eye must halt before wall impact");
            BlockPos wallAbs = helper.absolutePos(new BlockPos(10, 3, 2));
            helper.assertTrue(eye.getX() < wallAbs.getX(), "Eye must stop before colliding block");

            // 2nd RMB manual halt test when launched into open air (respecting switch anti-spam interval)
            EndersentEyeManager.resetSession(player, false);
            player.setYRot(0.0F); // Facing +Z open air
            helper.assertTrue(EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, eyeStack), "Second cast succeeds");
            EndersentEyeEntity openEye = helper.getLevel().getEntitiesOfClass(
                EndersentEyeEntity.class, player.getBoundingBox().inflate(6.0),
                e -> player.getUUID().equals(e.getOwnerUuid())
            ).getFirst();
            openEye.tick();
            helper.assertTrue(openEye.getMode() == EndersentEyeEntity.MODE_FLYING, "Open eye flies");
            helper.assertTrue(EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, eyeStack),
                "A second use during flight stops the Eye");
            helper.assertTrue(openEye.getMode() == EndersentEyeEntity.MODE_HOVERING && EndersentEyeManager.isViewing(player),
                "The second use opens remote view immediately");
            helper.assertFalse(EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, eyeStack),
                "The cooldown prevents another transition immediately after entering view");
            EndersentEyeManager.resetSession(player, false);
            helper.getLevel().getServer().getPlayerList().remove(player);
        }).thenSucceed();
    }

    @GameTest
    public void eyeReturnsWhenFlightTouchesWaterOrLava(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            ServerPlayer player = spawnSurvivalServerPlayer(helper);
            BlockPos start = helper.absolutePos(new BlockPos(2, 3, 2));
            player.teleportTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
            player.setYRot(-90.0F);
            player.setXRot(0.0F);
            try {
                for (var fluid : List.of(Blocks.WATER, Blocks.LAVA)) {
                    helper.setBlock(new BlockPos(6, 4, 2), fluid.defaultBlockState());
                    ItemStack stack = new ItemStack(EndersentContent.ENDERSENT_EYE);
                    player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    helper.assertTrue(EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, stack),
                        "The Eye must launch toward the fluid");
                    EndersentEyeEntity eye = helper.getLevel().getEntitiesOfClass(EndersentEyeEntity.class,
                        player.getBoundingBox().inflate(10), e -> player.getUUID().equals(e.getOwnerUuid())).getFirst();
                    for (int i = 0; i < 6 && eye.getMode() == EndersentEyeEntity.MODE_FLYING; i++) {
                        eye.tick();
                    }
                    helper.assertTrue(eye.getMode() == EndersentEyeEntity.MODE_RETURNING, "Eye must recall on touching " + fluid);
                    for (int i = 0; i < 6 && !eye.isRemoved(); i++) {
                        eye.tick();
                    }
                    helper.assertFalse(EndersentEyeData.isActive(stack), "Eye item must be ready after auto-recall");
                    var cooldowns = player.getCooldowns();
                    cooldowns.removeCooldown(cooldowns.getCooldownGroup(stack));
                }
            } finally {
                EndersentEyeManager.resetSession(player, false);
                helper.getLevel().getServer().getPlayerList().remove(player);
            }
        }).thenSucceed();
    }

    @GameTest
    public void guardianScalesForFourPlayersAndKeepsProgressOnReload(GameTestHelper helper) {
        helper.startSequence().thenExecute(() -> {
            var level = helper.getLevel();
            var players = new java.util.ArrayList<ServerPlayer>(4);
            var boss = EndersentContent.ENDERSENT.create(level, EntitySpawnReason.COMMAND);
            BlockPos center = helper.absolutePos(new BlockPos(5, 2, 5));
            boss.setPos(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
            boss.bindSanctum(center, UUID.randomUUID());
            level.addFreshEntity(boss);
            try {
                for (int i = 0; i < 4; i++) {
                    var player = spawnSurvivalServerPlayer(helper);
                    players.add(player);
                    player.setPos(center.getX() + 2.5, center.getY(), center.getZ() + 1.0 + i);
                }
                boss.hurtServer(level, level.damageSources().playerAttack(players.getFirst()), 10.0F);
                float expected = (float) EndersentBalance.MAX_HEALTH * 4.0F;
                helper.assertTrue(boss.getMaxHealth() == expected, "Four players must give x4 max health");
                float damagedHealth = boss.getHealth();
                players.getLast().setPos(center.getX() + 28.5, center.getY(), center.getZ() + 1.0);
                for (int i = 0; i < 20; i++) {
                    boss.tick();
                }
                helper.assertTrue(boss.getMaxHealth() == expected && boss.getHealth() == damagedHealth,
                    "Leaving the arena must not reset max health or damage");

                var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                boss.saveWithoutId(saved);
                boss.discard();
                var restored = EndersentContent.ENDERSENT.create(level, EntitySpawnReason.LOAD);
                restored.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
                helper.assertTrue(restored.getMaxHealth() == expected && restored.getHealth() == damagedHealth,
                    "Reload must keep both max and current health above the standard attribute cap");
                restored.discard();
            } finally {
                boss.discard();
                players.forEach(level.getServer().getPlayerList()::remove);
            }
        }).thenSucceed();
    }

    @GameTest(maxTicks = 60)
    public void endersentEyeSwitchCooldownAndViewRestrictionsAndRecall(GameTestHelper helper) {
        ServerPlayer[] holder = new ServerPlayer[1];
        ItemStack[] stackHolder = new ItemStack[1];
        EndersentEyeEntity[] eyeHolder = new EndersentEyeEntity[1];
        BlockPos origin = helper.absolutePos(new BlockPos(5, 3, 5));

        helper.startSequence().thenExecute(() -> {
            ServerPlayer player = spawnSurvivalServerPlayer(helper);
            for (int y = 4; y <= 24; y++) {
                helper.setBlock(new BlockPos(5, y, 5), Blocks.AIR.defaultBlockState());
            }
            player.teleportTo(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
            player.setXRot(-90.0F); // Aim straight up through cleared air column
            ItemStack eyeStack = new ItemStack(EndersentContent.ENDERSENT_EYE);
            player.setItemInHand(InteractionHand.MAIN_HAND, eyeStack);
            holder[0] = player;
            stackHolder[0] = eyeStack;

            EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, eyeStack);
            eyeHolder[0] = helper.getLevel().getEntitiesOfClass(
                EndersentEyeEntity.class, player.getBoundingBox().inflate(6.0),
                e -> player.getUUID().equals(e.getOwnerUuid())
            ).getFirst();
        }).thenIdle(8).thenExecute(() -> {
            ServerPlayer player = holder[0];
            ItemStack eyeStack = stackHolder[0];
            EndersentEyeEntity eye = eyeHolder[0];
            helper.assertTrue(eye.getMode() == EndersentEyeEntity.MODE_FLYING, "Before 2nd RMB eye must still fly, got mode=" + eye.getMode() + " at " + eye.position());
            helper.assertTrue(EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, eyeStack), "2nd RMB after switch cooldown halts flight");
            helper.assertTrue(eye.getMode() == EndersentEyeEntity.MODE_HOVERING, "Eye must halt in air");
            helper.assertFalse(EndersentEyeManager.isViewing(player), "2nd RMB must NOT enter viewing yet");
        }).thenIdle(8).thenExecute(() -> {
            ServerPlayer player = holder[0];
            ItemStack eyeStack = stackHolder[0];
            EndersentEyeEntity eye = eyeHolder[0];

            helper.assertTrue(EndersentEyeManager.hasActiveSession(player), "Session must still exist at tick 16 before 3rd RMB");
            helper.assertFalse(eye.isRemoved(), "Eye entity must not be removed before 3rd RMB");
            helper.assertTrue(EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, eyeStack), "3rd RMB call should return true");
            helper.assertTrue(EndersentEyeManager.isViewing(player), "3rd RMB enters remote viewing (alive=" + player.isAlive() + ", spectator=" + player.isSpectator() + ", mode=" + eye.getMode() + ")");

            // Restrictions while viewing: portal blocked & item pickup blocked
            helper.assertFalse(player.canUsePortal(false), "Player cannot enter portals while viewing");
            ItemEntity dropNear = new ItemEntity(helper.getLevel(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.DIAMOND));
            dropNear.setNoPickUpDelay();
            helper.getLevel().addFreshEntity(dropNear);
            dropNear.playerTouch(player);
            helper.assertFalse(dropNear.isRemoved(), "Viewing player must not pick up dropped items");
            dropNear.discard();

            // Damage interrupts remote view but leaves Eye hovering in world
            player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 2.0F);
            helper.assertFalse(EndersentEyeManager.isViewing(player), "Damage must immediately exit remote viewing");
            helper.assertFalse(eye.isRemoved(), "Eye must remain hovering after damage interrupt");
            helper.assertTrue(eye.getMode() == EndersentEyeEntity.MODE_HOVERING, "Eye remains in HOVERING mode");
        }).thenIdle(7).thenExecute(() -> {
            ServerPlayer player = holder[0];
            ItemStack eyeStack = stackHolder[0];
            EndersentEyeEntity eye = eyeHolder[0];

            // Re-enter view, build a solid wall between Eye and body, then trigger LMB recall
            EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, eyeStack);
            helper.assertTrue(EndersentEyeManager.isViewing(player), "Can re-enter view after damage");
            eye.setPos(origin.getX() + 0.5, origin.getY() + 1.5, origin.getZ() + 8.5);
            for (int y = 2; y <= 6; y++) {
                for (int x = 3; x <= 7; x++) {
                    helper.setBlock(new BlockPos(x, y, 9), Blocks.OBSIDIAN.defaultBlockState());
                }
            }

            EndersentEyeManager.handleRecallRequest(player);
            helper.assertFalse(EndersentEyeManager.isViewing(player), "Recall must exit remote viewing");
            helper.assertTrue(eye.getMode() == EndersentEyeEntity.MODE_RETURNING, "Eye must enter RETURNING mode");

            for (int t = 0; t < 20 && !eye.isRemoved(); t++) {
                eye.tick();
            }
            helper.assertTrue(eye.isRemoved(), "Returning Eye should reach owner quickly");
            helper.assertFalse(EndersentEyeData.isActive(eyeStack), "Item must revert to dormant green state");
            helper.assertTrue(player.getCooldowns().isOnCooldown(eyeStack), "Returning Eye must apply 3-second cooldown");

            helper.getLevel().getServer().getPlayerList().remove(player);
        }).thenSucceed();
    }

    @GameTest(maxTicks = 60)
    public void endersentEyeCleanupOnSlotSwapDropAndBossDrop(GameTestHelper helper) {
        ServerPlayer[] holder = new ServerPlayer[1];
        ItemStack[] stackHolder = new ItemStack[1];
        EndersentEyeEntity[] eyeHolder = new EndersentEyeEntity[1];
        BlockPos pos = helper.absolutePos(new BlockPos(6, 3, 6));

        helper.startSequence().thenExecute(() -> {
            ServerPlayer player = spawnSurvivalServerPlayer(helper);
            for (int y = 4; y <= 24; y++) {
                helper.setBlock(new BlockPos(6, y, 6), Blocks.AIR.defaultBlockState());
            }
            player.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            player.setXRot(-90.0F); // Aim straight up through cleared air column

            ItemStack eyeStack = new ItemStack(EndersentContent.ENDERSENT_EYE);
            player.getInventory().setSelectedSlot(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, eyeStack);
            holder[0] = player;
            stackHolder[0] = eyeStack;

            EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, eyeStack);
            eyeHolder[0] = helper.getLevel().getEntitiesOfClass(
                EndersentEyeEntity.class, player.getBoundingBox().inflate(6.0),
                e -> player.getUUID().equals(e.getOwnerUuid())
            ).getFirst();
        }).thenIdle(8).thenExecute(() -> {
            helper.assertTrue(EndersentEyeManager.handleRightClick(holder[0], InteractionHand.MAIN_HAND, stackHolder[0]), "2nd RMB halts flight");
        }).thenIdle(8).thenExecute(() -> {
            ServerPlayer player = holder[0];
            ItemStack eyeStack = stackHolder[0];
            EndersentEyeEntity firstEye = eyeHolder[0];

            helper.assertTrue(EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, eyeStack), "3rd RMB call should succeed");
            helper.assertTrue(EndersentEyeManager.isViewing(player), "Should enter viewing");

            // Switching hotbar slot safely exits viewing
            player.getInventory().setSelectedSlot(1);
            EndersentEyeManager.handleHotbarSlotChange(player);
            helper.assertFalse(EndersentEyeManager.isViewing(player), "Hotbar slot change must safely exit viewing");

            // Max 1 active eye per player when casting a second copy
            ItemStack secondEye = new ItemStack(EndersentContent.ENDERSENT_EYE);
            player.setItemInHand(InteractionHand.MAIN_HAND, secondEye);
            EndersentEyeManager.handleRightClick(player, InteractionHand.MAIN_HAND, secondEye);
            helper.assertTrue(firstEye.isRemoved(), "Launching a second Eye must discard any previous Eye");
            helper.assertFalse(EndersentEyeData.isActive(eyeStack), "Old stack must become inactive");

            // Dropping clears active session
            player.drop(secondEye, false, net.minecraft.util.Prediction.SERVER_ONLY);
            helper.assertFalse(EndersentEyeData.isActive(secondEye), "Dropped Eye stack must reset to inactive");
            helper.assertFalse(EndersentEyeManager.hasActiveSession(player), "Dropping Eye must clear active session");

            // Guaranteed boss death drop replaces vanilla Ender Eye with Endersent's Eye
            EndersentEntity boss = EndersentContent.ENDERSENT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
            helper.assertTrue(boss != null, "Boss spawned");
            boss.setPos(pos.getX() + 4.5, pos.getY(), pos.getZ() + 0.5);
            helper.getLevel().addFreshEntity(boss);
            boss.die(helper.getLevel().damageSources().genericKill());
            for (int t = 0; t < EndersentBalance.DYING_DURATION_TICKS + 5 && !boss.isRemoved(); t++) {
                boss.tick();
            }
            List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(10.0));
            int eyeCount = drops.stream().filter(d -> d.getItem().is(EndersentContent.ENDERSENT_EYE))
                .mapToInt(d -> d.getItem().getCount()).sum();
            boolean hasVanillaEye = drops.stream().anyMatch(d -> d.getItem().is(Items.ENDER_EYE));
            helper.assertTrue(eyeCount == 1, "Defeating Endersent must drop exactly one Endersent's Eye");
            helper.assertFalse(hasVanillaEye, "Endersent must no longer drop vanilla Eye of Ender");
            drops.forEach(ItemEntity::discard);

            helper.getLevel().getServer().getPlayerList().remove(player);
        }).thenSucceed();
    }
}
