package io.github.vanillaideas.moon;

import io.github.vanillaideas.client.BloodMoonClient;
import java.util.Objects;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;

@SuppressWarnings("UnstableApiUsage")
public final class BloodMoonNetworkGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            var server = world.getServer();
            server.runCommand("difficulty hard");
            server.runCommand("bloodmoon start");
            server.runOnServer(minecraft -> {
                var level = minecraft.overworld();
                if (!BloodMoonSpawns.isSpawning(level) || BloodMoonSpawns.attempts(3, level, MobCategory.MONSTER) != 6) {
                    throw new AssertionError("Blood Moon does not increase monster attempts");
                }
                BloodMoonSpawns.spawnWithin(level, () -> {
                    if (BloodMoonSpawns.cap(70, MobCategory.MONSTER) != 105 || BloodMoonSpawns.cap(10, MobCategory.CREATURE) != 10) {
                        throw new AssertionError("Blood Moon altered the wrong mob caps");
                    }
                });
                var difficulty = level.getCurrentDifficultyAt(BlockPos.ZERO);
                int equipped = 0;
                for (int i = 0; i < 128; i++) {
                    var zombie = Objects.requireNonNull(EntityTypes.ZOMBIE.create(level, EntitySpawnReason.NATURAL));
                    BloodMoonSpawns.finish(zombie, level, MobCategory.MONSTER, difficulty);
                    if (!zombie.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
                        equipped++;
                    }
                }
                if (equipped < 15 || equipped > 70) {
                    throw new AssertionError("The number of upgraded zombies is outside the expected range: " + equipped);
                }
            });
            context.waitFor(client -> client.level != null && BloodMoonClient.strength(1) > 0.95F);
            server.runCommand("gamemode spectator @a");
            server.runCommand("execute as @a in minecraft:the_nether run tp @s 0 90 0");
            context.waitFor(client -> client.level != null && client.level.dimension() == Level.NETHER
                && BloodMoonClient.strength(1) == 0, 300);
            server.runCommand("execute as @a in minecraft:overworld run tp @s 0 -55 0");
            context.waitFor(client -> client.level != null && client.level.dimension() == Level.OVERWORLD
                && BloodMoonClient.strength(1) > 0.95F, 300);

            server.runOnServer(minecraft -> {
                var level = minecraft.overworld();
                var player = minecraft.getPlayerList().getPlayers().getFirst();
                var wild = Objects.requireNonNull(EntityTypes.WOLF.create(level, EntitySpawnReason.NATURAL));
                var ordinary = Objects.requireNonNull(EntityTypes.WOLF.create(level, EntitySpawnReason.NATURAL));
                var tame = Objects.requireNonNull(EntityTypes.WOLF.create(level, EntitySpawnReason.NATURAL));
                tame.tame(player);
                BloodMoonSpawns.finish(wild, level, MobCategory.MONSTER, level.getCurrentDifficultyAt(BlockPos.ZERO));
                if (!wild.isAngry() || !BloodMoonSpawns.isHostile(wild, level) || ordinary.isAngry() || tame.isAngry()) {
                    throw new AssertionError("Blood Moon changed an ordinary wolf or failed to anger an event wolf");
                }
                minecraft.getCommands().performPrefixedCommand(minecraft.createCommandSourceStack(), "difficulty peaceful");
                if (BloodMoonSpawns.isSpawning(level)) {
                    throw new AssertionError("Blood Moon bypassed Peaceful difficulty");
                }
                BloodMoonSpawns.refreshWolf(wild, level);
                if (wild.isAngry() || !tame.isTame()) {
                    throw new AssertionError("Blood Moon wolves did not return to normal in Peaceful");
                }
            });
            server.runCommand("bloodmoon stop");
            context.waitFor(client -> BloodMoonClient.strength(1) < 0.01F);
        }
    }
}
